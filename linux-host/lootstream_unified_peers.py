#!/usr/bin/env python3
"""
LootStream Host-to-Host Unified Library Federation (LAN + Tailscale)
Shared module used by Linux & Windows LootStream Hosts.
"""

from __future__ import annotations

import concurrent.futures
import ipaddress
import json
import os
import re
import shutil
import socket
import ssl
import struct
import subprocess
import threading
import time
import urllib.error
import urllib.request
from typing import Any, Callable, Dict, List, Optional, Tuple
from urllib.parse import quote, unquote


DISCOVERY_PORT = 8766
DISCOVERY_MULTICAST_GROUP = "239.255.87.66"
DEFAULT_HOST_PORT = 8765


def _is_tailscale_ip(ip_str: str) -> bool:
    s = (ip_str or "").strip()
    if not s:
        return False
    try:
        addr = ipaddress.ip_address(s)
        if addr.version == 4:
            net = ipaddress.ip_network("100.64.0.0/10")
            return addr in net
    except ValueError:
        pass
    return False


def classify_route_type(url: str) -> str:
    try:
        without_scheme = url.split("://", 1)[-1]
        host_part = without_scheme.split("/", 1)[0].split(":", 1)[0].strip().lower()
        if _is_tailscale_ip(host_part) or host_part.endswith(".ts.net"):
            return "TAILSCALE"
    except Exception:
        pass
    return "LAN"


def normalize_peer_url(raw_url: str, default_port: int = DEFAULT_HOST_PORT) -> str:
    s = (raw_url or "").strip().rstrip("/")
    if not s:
        return ""
    if "://" not in s:
        s = f"http://{s}"
    scheme, rest = s.split("://", 1)
    scheme = scheme.lower() if scheme.lower() in ("http", "https") else "http"
    host_port = rest.split("/", 1)[0].strip()
    if not host_port:
        return ""
    if ":" not in host_port and not host_port.startswith("["):
        host_port = f"{host_port}:{default_port}"
    return f"{scheme}://{host_port}"


def _find_tailscale_binary() -> str:
    found = shutil.which("tailscale")
    if found:
        return found
    for cand in (
        "/usr/bin/tailscale",
        "/usr/local/bin/tailscale",
        r"C:\Program Files\Tailscale\tailscale.exe",
        r"C:\Program Files (x86)\Tailscale\tailscale.exe",
    ):
        if os.path.isfile(cand):
            return cand
    return ""


def _insecure_ssl_context() -> ssl.SSLContext:
    ctx = ssl.create_default_context()
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    return ctx


def _norm_title_key(raw: str) -> str:
    s = (raw or "").lower()
    s = re.sub(r"[^a-z0-9]+", " ", s).strip()
    return s


def canonical_media_group_key(item: dict) -> str:
    mtype = str(item.get("mediaType") or "VIDEO").upper()
    if mtype == "EPISODE":
        series = _norm_title_key(item.get("seriesName") or item.get("title") or "")
        s_num = item.get("seasonNumber")
        e_num = item.get("episodeNumber")
        if series and s_num is not None and e_num is not None:
            return f"ep::{series}::s{int(s_num):02d}e{int(e_num):02d}"
        if series:
            return f"ep::{series}::{_norm_title_key(item.get('title') or '')}"
    if mtype == "GAME":
        sys_name = str(item.get("romSystem") or "").strip().lower()
        return f"game::{sys_name}::{_norm_title_key(item.get('title') or '')}"
    if mtype == "AUDIO":
        artist = _norm_title_key(item.get("subtitle") or "")
        return f"audio::{artist}::{_norm_title_key(item.get('title') or '')}"
    imdb_id = str(item.get("imdbId") or "").strip().lower()
    if imdb_id.startswith("tt"):
        return f"imdb::{mtype.lower()}::{imdb_id}"
    yr = str(item.get("releaseYear") or "").strip()
    return f"{mtype.lower()}::{_norm_title_key(item.get('title') or '')}::{yr}"


def _rewrite_peer_url_field(raw_val: str, peer_id: str) -> str:
    s = (raw_val or "").strip()
    if not s:
        return ""
    if s.startswith("/api/"):
        return f"/api/peer/{quote(peer_id, safe='')}{s}"
    return s


class UnifiedPeerManager:
    """Discovers, pairs with, syncs, deduplicates, and proxies media across LAN + Tailscale LootStream Hosts."""

    def __init__(
        self,
        self_server_id_fn: Callable[[], str],
        self_server_name_fn: Callable[[], str],
        self_port_fn: Callable[[], int],
        self_scheme_fn: Callable[[], str],
        save_callback: Optional[Callable[[], None]] = None,
        log_callback: Optional[Callable[[str], None]] = None,
    ) -> None:
        self._self_id_fn = self_server_id_fn
        self._self_name_fn = self_server_name_fn
        self._self_port_fn = self_port_fn
        self._self_scheme_fn = self_scheme_fn
        self._save_callback = save_callback
        self._log_callback = log_callback

        self.lock = threading.RLock()
        self.enabled: bool = True
        self.dedupe_enabled: bool = True
        self.peers: Dict[str, dict] = {}
        self.last_discovered: List[dict] = []

        self._stop_event = threading.Event()
        self._wake_event = threading.Event()
        self._bg_thread: Optional[threading.Thread] = None

    def _log(self, msg: str) -> None:
        if self._log_callback:
            try:
                self._log_callback(msg)
            except Exception:
                pass

    def _save(self) -> None:
        if self._save_callback:
            try:
                self._save_callback()
            except Exception:
                pass

    def load_state(self, data: dict) -> None:
        with self.lock:
            if "unifiedLibraryEnabled" in data:
                self.enabled = bool(data.get("unifiedLibraryEnabled", True))
            if "unifiedDedupeEnabled" in data:
                self.dedupe_enabled = bool(data.get("unifiedDedupeEnabled", True))
            raw_peers = data.get("unifiedPeers")
            if isinstance(raw_peers, list):
                self.peers = {}
                for p in raw_peers:
                    if not isinstance(p, dict):
                        continue
                    sid = str(p.get("serverId") or "").strip()
                    if not sid or sid == self._self_id_fn():
                        continue
                    self.peers[sid] = {
                        "serverId": sid,
                        "serverName": str(p.get("serverName") or sid).strip(),
                        "platform": str(p.get("platform") or "Host").strip(),
                        "primaryUrl": normalize_peer_url(str(p.get("primaryUrl") or "")),
                        "remoteUrl": normalize_peer_url(str(p.get("remoteUrl") or "")),
                        "token": str(p.get("token") or "").strip(),
                        "enabled": bool(p.get("enabled", True)),
                        "routeType": str(p.get("routeType") or "LAN"),
                        "status": "pending",
                        "lastError": "",
                        "lastSyncAt": int(p.get("lastSyncAt") or 0),
                        "itemCount": int(p.get("itemCount") or 0),
                        "items": [],
                    }

    def export_state(self) -> dict:
        with self.lock:
            peers_out = []
            for p in self.peers.values():
                peers_out.append({
                    "serverId": p["serverId"],
                    "serverName": p["serverName"],
                    "platform": p.get("platform") or "Host",
                    "primaryUrl": p.get("primaryUrl") or "",
                    "remoteUrl": p.get("remoteUrl") or "",
                    "token": p.get("token") or "",
                    "enabled": bool(p.get("enabled", True)),
                    "routeType": p.get("routeType") or "LAN",
                    "lastSyncAt": int(p.get("lastSyncAt") or 0),
                    "itemCount": int(p.get("itemCount") or 0),
                })
            return {
                "unifiedLibraryEnabled": self.enabled,
                "unifiedDedupeEnabled": self.dedupe_enabled,
                "unifiedPeers": peers_out,
            }

    def start_background_sync(self) -> None:
        if self._bg_thread is not None and self._bg_thread.is_alive():
            return
        self._stop_event.clear()

        def worker() -> None:
            # Short initial delay so HTTP server is accepting requests first
            if self._stop_event.wait(2.0):
                return
            while not self._stop_event.is_set():
                try:
                    with self.lock:
                        has_peers = bool(self.peers) and self.enabled
                    if has_peers:
                        self.sync_all_peers()
                except Exception:
                    pass
                self._wake_event.wait(timeout=90.0)
                self._wake_event.clear()

        self._bg_thread = threading.Thread(target=worker, daemon=True, name="lootstream-peer-sync")
        self._bg_thread.start()

    def stop_background_sync(self) -> None:
        self._stop_event.set()
        self._wake_event.set()

    def get_state_payload(self) -> dict:
        with self.lock:
            peers_public = []
            total_peer_items = 0
            online_peers = 0
            for p in self.peers.values():
                cnt = len(p.get("items") or []) if p.get("enabled") else 0
                if p.get("enabled") and p.get("status") == "online":
                    online_peers += 1
                    total_peer_items += cnt
                peers_public.append({
                    "serverId": p["serverId"],
                    "serverName": p["serverName"],
                    "platform": p.get("platform") or "Host",
                    "primaryUrl": p.get("primaryUrl") or "",
                    "remoteUrl": p.get("remoteUrl") or "",
                    "enabled": bool(p.get("enabled", True)),
                    "routeType": p.get("routeType") or "LAN",
                    "status": p.get("status") or "pending",
                    "lastError": p.get("lastError") or "",
                    "lastSyncAt": int(p.get("lastSyncAt") or 0),
                    "itemCount": len(p.get("items") or []) if p.get("items") else int(p.get("itemCount") or 0),
                })
            return {
                "enabled": self.enabled,
                "dedupeEnabled": self.dedupe_enabled,
                "peerCount": len(peers_public),
                "onlinePeerCount": online_peers,
                "totalHostCount": 1 + online_peers if self.enabled else 1,
                "totalPeerItems": total_peer_items,
                "peers": peers_public,
                "discovered": list(self.last_discovered),
            }

    def set_config(
        self,
        enabled: Optional[bool] = None,
        dedupe_enabled: Optional[bool] = None,
        peer_id: Optional[str] = None,
        peer_enabled: Optional[bool] = None,
    ) -> dict:
        should_sync = False
        with self.lock:
            if enabled is not None:
                self.enabled = bool(enabled)
                if self.enabled and self.peers:
                    should_sync = True
            if dedupe_enabled is not None:
                self.dedupe_enabled = bool(dedupe_enabled)
            if peer_id and peer_id in self.peers and peer_enabled is not None:
                self.peers[peer_id]["enabled"] = bool(peer_enabled)
                if peer_enabled:
                    should_sync = True
            self._save()
        if should_sync:
            self._wake_event.set()
        return self.get_state_payload()

    def _http_json(
        self,
        url: str,
        method: str = "GET",
        payload: Optional[dict] = None,
        token: str = "",
        timeout: float = 4.0,
    ) -> Tuple[int, dict, str]:
        data_bytes = None
        headers: Dict[str, str] = {"Accept": "application/json"}
        if token:
            headers["Authorization"] = f"Bearer {token}"
        if payload is not None:
            data_bytes = json.dumps(payload).encode("utf-8")
            headers["Content-Type"] = "application/json"
        req = urllib.request.Request(url, data=data_bytes, headers=headers, method=method.upper())
        ctx = _insecure_ssl_context() if url.lower().startswith("https://") else None
        try:
            with urllib.request.urlopen(req, timeout=timeout, context=ctx) as resp:
                raw = resp.read().decode("utf-8", errors="replace")
                parsed = json.loads(raw) if raw.strip().startswith("{") else {}
                return int(getattr(resp, "status", 200)), parsed, ""
        except urllib.error.HTTPError as he:
            try:
                raw = he.read().decode("utf-8", errors="replace")
                parsed = json.loads(raw) if raw.strip().startswith("{") else {}
                err = str(parsed.get("error") or f"HTTP {he.code}")
            except Exception:
                parsed = {}
                err = f"HTTP {he.code}"
            return int(he.code), parsed, err
        except Exception as exc:
            return 0, {}, str(exc)

    def probe_host(self, url: str, timeout: float = 2.0) -> Optional[dict]:
        norm = normalize_peer_url(url, default_port=self._self_port_fn())
        if not norm:
            return None
        code, info, _ = self._http_json(f"{norm}/api/info", method="GET", timeout=timeout)
        if code != 200 or not isinstance(info, dict) or not info.get("serverId"):
            return None
        sid = str(info["serverId"])
        if sid == self._self_id_fn():
            return None
        return {
            "serverId": sid,
            "serverName": str(info.get("serverName") or sid),
            "platform": str(info.get("hostPlatform") or "Host"),
            "port": int(info.get("port") or self._self_port_fn()),
            "useHttps": bool(info.get("useHttps", False)),
            "requiresPin": bool(info.get("requiresPin", False)),
            "itemCount": int(info.get("itemCount") or 0),
            "url": norm,
            "routeType": classify_route_type(norm),
        }

    def get_tailscale_peer_ips(self) -> List[dict]:
        ts_bin = _find_tailscale_binary()
        if not ts_bin:
            return []
        try:
            proc = subprocess.run(
                [ts_bin, "status", "--json"],
                capture_output=True,
                text=True,
                timeout=3.0,
            )
            raw = (proc.stdout or "").strip()
            if not raw.startswith("{"):
                return []
            parsed = json.loads(raw)
        except Exception:
            return []

        peers_map = parsed.get("Peer") or {}
        if not isinstance(peers_map, dict):
            return []
        out: List[dict] = []
        for _, pinfo in peers_map.items():
            if not isinstance(pinfo, dict):
                continue
            ips = pinfo.get("TailscaleIPs") or []
            ipv4 = next((str(ip).strip() for ip in ips if _is_tailscale_ip(str(ip))), "")
            if not ipv4:
                continue
            out.append({
                "ip": ipv4,
                "hostName": str(pinfo.get("HostName") or "").strip(),
                "dnsName": str(pinfo.get("DNSName") or "").strip().rstrip("."),
                "os": str(pinfo.get("OS") or "").strip(),
                "online": bool(pinfo.get("Online", False)),
            })
        # Prefer online nodes first
        out.sort(key=lambda x: (0 if x.get("online") else 1, x.get("hostName") or ""))
        return out

    def _discover_lan_udp(self, timeout_sec: float = 1.4) -> List[dict]:
        results: List[dict] = []
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
            sock.settimeout(0.3)
            msg = b"LOOTSTREAM_DISCOVER_V1"
            targets = [("255.255.255.255", DISCOVERY_PORT), (DISCOVERY_MULTICAST_GROUP, DISCOVERY_PORT)]
            for tgt in targets:
                try:
                    sock.sendto(msg, tgt)
                except Exception:
                    pass
            deadline = time.monotonic() + max(0.4, timeout_sec)
            self_id = self._self_id_fn()
            while time.monotonic() < deadline:
                try:
                    data, addr = sock.recvfrom(4096)
                except socket.timeout:
                    continue
                except OSError:
                    break
                try:
                    obj = json.loads(data.decode("utf-8", errors="replace"))
                    if obj.get("service") != "lootstream-host":
                        continue
                    sid = str(obj.get("serverId") or "").strip()
                    if not sid or sid == self_id:
                        continue
                    urls = [normalize_peer_url(str(u)) for u in (obj.get("urls") or []) if str(u).strip()]
                    scheme = "https" if obj.get("https") else "http"
                    port = int(obj.get("port") or DEFAULT_HOST_PORT)
                    sender_url = normalize_peer_url(f"{scheme}://{addr[0]}:{port}")
                    primary_url = urls[0] if urls else sender_url
                    ts_url = normalize_peer_url(str(obj.get("tailscaleUrl") or ""))
                    if not ts_url and obj.get("tailscaleIp"):
                        ts_url = normalize_peer_url(f"{scheme}://{obj['tailscaleIp']}:{port}")
                    results.append({
                        "serverId": sid,
                        "serverName": str(obj.get("serverName") or sid),
                        "platform": str(obj.get("hostPlatform") or "Host"),
                        "port": port,
                        "requiresPin": bool(obj.get("requiresPin", False)),
                        "quickCodeActive": bool(obj.get("quickCodeActive", True)),
                        "primaryUrl": primary_url,
                        "remoteUrl": ts_url,
                        "routeType": "LAN & TAILSCALE" if ts_url else classify_route_type(primary_url),
                    })
                except Exception:
                    pass
        finally:
            try:
                sock.close()
            except Exception:
                pass
        return results

    def discover_peers(self, timeout_sec: float = 1.6) -> List[dict]:
        merged: Dict[str, dict] = {}
        self_port = int(self._self_port_fn() or DEFAULT_HOST_PORT)
        candidate_ports = [self_port] if self_port == DEFAULT_HOST_PORT else [self_port, DEFAULT_HOST_PORT]

        def merge_candidate(cand: dict) -> None:
            sid = cand.get("serverId") or ""
            if not sid or sid == self._self_id_fn():
                return
            existing = merged.get(sid)
            if not existing:
                merged[sid] = dict(cand)
            else:
                if not existing.get("primaryUrl") and cand.get("primaryUrl"):
                    existing["primaryUrl"] = cand["primaryUrl"]
                if not existing.get("remoteUrl") and cand.get("remoteUrl"):
                    existing["remoteUrl"] = cand["remoteUrl"]
                if cand.get("itemCount"):
                    existing["itemCount"] = cand["itemCount"]
                has_lan = bool(existing.get("primaryUrl") and classify_route_type(existing["primaryUrl"]) == "LAN")
                has_ts = bool(existing.get("remoteUrl") or (existing.get("primaryUrl") and classify_route_type(existing["primaryUrl"]) == "TAILSCALE"))
                existing["routeType"] = "LAN & TAILSCALE" if (has_lan and has_ts) else ("TAILSCALE" if has_ts else "LAN")

        # 1) UDP LAN discovery
        for c in self._discover_lan_udp(timeout_sec=min(1.5, timeout_sec)):
            merge_candidate(c)

        # 2) Tailscale node probing
        ts_peers = self.get_tailscale_peer_ips()
        probe_urls: List[str] = []
        for peer in ts_peers[:24]:
            ip = peer["ip"]
            for p in candidate_ports:
                probe_urls.append(f"http://{ip}:{p}")
                probe_urls.append(f"https://{ip}:{p}")

        if probe_urls:
            with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
                futures = {pool.submit(self.probe_host, u, 1.3): u for u in probe_urls}
                for fut in concurrent.futures.as_completed(futures):
                    try:
                        res = fut.result()
                    except Exception:
                        res = None
                    if not res:
                        continue
                    merge_candidate({
                        "serverId": res["serverId"],
                        "serverName": res["serverName"],
                        "platform": res["platform"],
                        "port": res["port"],
                        "requiresPin": res["requiresPin"],
                        "quickCodeActive": True,
                        "itemCount": res["itemCount"],
                        "primaryUrl": "",
                        "remoteUrl": res["url"],
                        "routeType": "TAILSCALE",
                    })

        with self.lock:
            out = []
            for sid, item in merged.items():
                row = dict(item)
                if not row.get("primaryUrl") and row.get("remoteUrl"):
                    row["primaryUrl"] = row["remoteUrl"]
                row["alreadyLinked"] = sid in self.peers
                out.append(row)
            out.sort(key=lambda x: (0 if x.get("alreadyLinked") else 1, str(x.get("serverName") or "").lower()))
            self.last_discovered = out
            return out

    def link_peer(
        self,
        url: str,
        quick_code: str = "",
        pin: str = "",
        remote_url: str = "",
    ) -> Tuple[bool, dict]:
        default_port = int(self._self_port_fn() or DEFAULT_HOST_PORT)
        cand_urls: List[str] = []
        for raw in (url, remote_url):
            norm = normalize_peer_url(raw, default_port=default_port)
            if norm and norm not in cand_urls:
                cand_urls.append(norm)
        if not cand_urls:
            return False, {"ok": False, "error": "Enter the peer host LAN IP or Tailscale address."}

        # Add http/https alternate fallback in case user omitted scheme
        expanded_urls: List[str] = []
        for u in cand_urls:
            expanded_urls.append(u)
            if u.startswith("http://"):
                expanded_urls.append("https://" + u[len("http://"):])
            elif u.startswith("https://"):
                expanded_urls.append("http://" + u[len("https://"):])

        probed: Optional[dict] = None
        chosen_url = ""
        for cand in expanded_urls:
            info = self.probe_host(cand, timeout=2.8)
            if info:
                probed = info
                chosen_url = cand
                break
        if not probed:
            return False, {
                "ok": False,
                "error": f"Could not reach LootStream Host at {cand_urls[0]}. Ensure it is running and reachable over LAN or Tailscale.",
            }

        pair_payload = {
            "quickCode": "".join(ch for ch in (quick_code or "") if ch.isdigit()),
            "pin": (pin or "").strip(),
            "deviceName": f"Unified Peer: {self._self_name_fn()}",
        }
        code, resp, err = self._http_json(f"{chosen_url}/api/pair", method="POST", payload=pair_payload, timeout=5.0)
        if code != 200 or not resp.get("token"):
            return False, {
                "ok": False,
                "error": err or f"Pairing rejected ({code}). Check 6-digit code or PIN on peer host.",
            }

        peer_sid = str(resp.get("serverId") or probed["serverId"])
        if peer_sid == self._self_id_fn():
            return False, {"ok": False, "error": "Cannot link a host to itself."}

        resp_remote = normalize_peer_url(str(resp.get("remoteUrl") or remote_url or ""), default_port=default_port)
        primary = chosen_url
        if classify_route_type(chosen_url) == "TAILSCALE" and not resp_remote:
            resp_remote = chosen_url
        route_type = "LAN & TAILSCALE" if (classify_route_type(primary) == "LAN" and resp_remote) else classify_route_type(primary)

        with self.lock:
            self.peers[peer_sid] = {
                "serverId": peer_sid,
                "serverName": str(resp.get("serverName") or probed["serverName"] or peer_sid),
                "platform": str(resp.get("hostPlatform") or probed["platform"] or "Host"),
                "primaryUrl": primary,
                "remoteUrl": resp_remote,
                "token": str(resp["token"]),
                "enabled": True,
                "routeType": route_type,
                "status": "online",
                "lastError": "",
                "lastSyncAt": 0,
                "itemCount": int(probed.get("itemCount") or 0),
                "items": [],
            }
            self.enabled = True
            self._save()

        self._log(f"Linked unified peer host: {self.peers[peer_sid]['serverName']} ({route_type})")
        ok_sync, sync_res = self.sync_peer(peer_sid)
        if not ok_sync:
            return True, {"ok": True, "warning": sync_res.get("error", ""), "state": self.get_state_payload()}
        return True, {"ok": True, "state": self.get_state_payload()}

    def unlink_peer(self, peer_id: str) -> Tuple[bool, dict]:
        pid = (peer_id or "").strip()
        with self.lock:
            removed = self.peers.pop(pid, None)
            if not removed:
                return False, {"ok": False, "error": "Peer host not found"}
            self._save()
        self._log(f"Unlinked unified peer host: {removed.get('serverName') or pid}")
        return True, {"ok": True, "state": self.get_state_payload()}

    def _candidate_urls_for_peer(self, peer: dict) -> List[str]:
        urls: List[str] = []
        for u in (peer.get("primaryUrl"), peer.get("remoteUrl")):
            nu = normalize_peer_url(str(u or ""))
            if nu and nu not in urls:
                urls.append(nu)
        return urls

    def sync_peer(self, peer_id: str) -> Tuple[bool, dict]:
        with self.lock:
            peer = self.peers.get(peer_id)
            if not peer:
                return False, {"ok": False, "error": "Peer host not found"}
            urls = self._candidate_urls_for_peer(peer)
            token = str(peer.get("token") or "")
            peer_name = str(peer.get("serverName") or peer_id)

        if not urls or not token:
            with self.lock:
                if peer_id in self.peers:
                    self.peers[peer_id]["status"] = "error"
                    self.peers[peer_id]["lastError"] = "Missing peer URL or auth token"
            return False, {"ok": False, "error": "Missing peer URL or auth token"}

        last_err = ""
        used_url = ""
        lib_data: Optional[dict] = None
        for base in urls:
            code, parsed, err = self._http_json(f"{base}/api/library", method="GET", token=token, timeout=7.5)
            if code == 200 and isinstance(parsed, dict) and isinstance(parsed.get("items"), list):
                lib_data = parsed
                used_url = base
                break
            if code == 401:
                last_err = "Unauthorized (re-pair peer host)"
                break
            last_err = err or f"HTTP {code}"

        if lib_data is None:
            with self.lock:
                if peer_id in self.peers:
                    self.peers[peer_id]["status"] = "offline"
                    self.peers[peer_id]["lastError"] = last_err or "Unreachable"
            return False, {"ok": False, "error": last_err or "Peer host unreachable"}

        remote_name = str(lib_data.get("serverName") or peer_name).strip()
        used_route = classify_route_type(used_url)
        normalized_items: List[dict] = []
        for raw_item in lib_data.get("items") or []:
            if not isinstance(raw_item, dict):
                continue
            # Never re-federate items that already came from another peer (prevents loops)
            if raw_item.get("isFederatedPeer"):
                continue
            orig_id = str(raw_item.get("id") or "").strip()
            if not orig_id:
                continue
            cloned = dict(raw_item)
            federated_id = f"peer::{peer_id}::{orig_id}"
            cloned["id"] = federated_id
            cloned["originItemId"] = orig_id
            cloned["originServerId"] = peer_id
            cloned["originServerName"] = remote_name
            cloned["isFederatedPeer"] = True
            cloned["peerRouteType"] = used_route
            cloned["streamUrl"] = f"/api/peer/{quote(peer_id, safe='')}/stream/{quote(orig_id, safe='')}"
            cloned["posterUrl"] = _rewrite_peer_url_field(str(raw_item.get("posterUrl") or ""), peer_id)
            cloned["backdropUrl"] = _rewrite_peer_url_field(str(raw_item.get("backdropUrl") or ""), peer_id)
            if raw_item.get("seriesPosterUrl"):
                cloned["seriesPosterUrl"] = _rewrite_peer_url_field(str(raw_item.get("seriesPosterUrl") or ""), peer_id)
            if raw_item.get("hasSubtitles"):
                cloned["subtitleUrl"] = f"/api/peer/{quote(peer_id, safe='')}/items/{quote(orig_id, safe='')}/subtitles"
            normalized_items.append(cloned)

        now_ms = int(time.time() * 1000)
        with self.lock:
            p = self.peers.get(peer_id)
            if p:
                p["serverName"] = remote_name
                p["status"] = "online"
                p["lastError"] = ""
                p["lastSyncAt"] = now_ms
                p["itemCount"] = len(normalized_items)
                p["items"] = normalized_items
                p["routeType"] = "LAN & TAILSCALE" if (p.get("primaryUrl") and p.get("remoteUrl") and classify_route_type(p["primaryUrl"]) != classify_route_type(p["remoteUrl"])) else used_route
                self._save()
        return True, {"ok": True, "itemCount": len(normalized_items), "state": self.get_state_payload()}

    def sync_all_peers(self) -> dict:
        with self.lock:
            peer_ids = [sid for sid, p in self.peers.items() if p.get("enabled", True)]
        if peer_ids:
            with concurrent.futures.ThreadPoolExecutor(max_workers=min(6, len(peer_ids))) as pool:
                list(pool.map(self.sync_peer, peer_ids))
        return self.get_state_payload()

    def build_peer_public_items(self) -> List[dict]:
        with self.lock:
            if not self.enabled:
                return []
            out: List[dict] = []
            for p in self.peers.values():
                if not p.get("enabled", True):
                    continue
                for item in p.get("items") or []:
                    out.append(dict(item))
            return out

    def deduplicate_items_for_web(self, all_items: List[dict]) -> List[dict]:
        with self.lock:
            should_dedupe = bool(self.enabled and self.dedupe_enabled)
        if not should_dedupe:
            return all_items

        grouped: Dict[str, List[dict]] = {}
        order_keys: List[str] = []
        for it in all_items:
            gkey = canonical_media_group_key(it)
            if gkey not in grouped:
                grouped[gkey] = []
                order_keys.append(gkey)
            grouped[gkey].append(it)

        result: List[dict] = []
        for gkey in order_keys:
            candidates = grouped[gkey]
            # Prefer local host copy first, then items with higher progress or subtitles
            candidates_sorted = sorted(
                candidates,
                key=lambda x: (
                    1 if x.get("isFederatedPeer") else 0,
                    0 if x.get("playbackPositionMs", 0) > 0 else 1,
                    0 if x.get("hasSubtitles") else 1,
                ),
            )
            primary = dict(candidates_sorted[0])
            if len(candidates_sorted) > 1:
                sources = []
                seen_srv = set()
                for c in candidates_sorted:
                    srv_id = str(c.get("originServerId") or self._self_id_fn())
                    if srv_id in seen_srv:
                        continue
                    seen_srv.add(srv_id)
                    sources.append({
                        "itemId": c.get("id"),
                        "originItemId": c.get("originItemId") or c.get("id"),
                        "serverId": srv_id,
                        "serverName": str(c.get("originServerName") or self._self_name_fn()),
                        "isLocal": not bool(c.get("isFederatedPeer")),
                        "routeType": str(c.get("peerRouteType") or "LOCAL"),
                        "codecBadge": str(c.get("codecBadge") or ""),
                        "fileSizeBytes": int(c.get("fileSizeBytes") or 0),
                        "streamUrl": str(c.get("streamUrl") or ""),
                        "subtitleUrl": str(c.get("subtitleUrl") or ""),
                        "hasSubtitles": bool(c.get("hasSubtitles", False)),
                    })
                primary["alternateSources"] = sources
                primary["availableHostCount"] = len(sources)
            else:
                primary["alternateSources"] = []
                primary["availableHostCount"] = 1
            result.append(primary)
        return result

    def proxy_peer_request(
        self,
        handler: Any,
        raw_path_and_query: str,
        method: str = "GET",
        body_bytes: bytes = b"",
    ) -> bool:
        """
        Proxies /api/peer/<peerId>/<upstream_subpath>[?query] to the peer LootStream Host.
        Supports Range requests (206 Partial Content), HEAD, POST progress/favorite/watched, artwork & subtitles.
        """
        if "?" in raw_path_and_query:
            path_only, query_str = raw_path_and_query.split("?", 1)
        else:
            path_only, query_str = raw_path_and_query, ""

        prefix = "/api/peer/"
        if not path_only.startswith(prefix):
            return False
        rest = path_only[len(prefix):]
        if "/" not in rest:
            handler.send_response(404)
            handler.send_header("Content-Length", "0")
            handler.end_headers()
            return True

        raw_peer_id, upstream_tail = rest.split("/", 1)
        peer_id = unquote(raw_peer_id).strip()
        upstream_path = "/api/" + upstream_tail.lstrip("/")

        # Only allow safe peer media/sync routes
        allowed_prefix = (
            upstream_path.startswith("/api/stream/")
            or upstream_path.startswith("/api/artwork/")
            or (upstream_path.startswith("/api/items/") and (
                upstream_path.endswith("/subtitles")
                or upstream_path.endswith("/progress")
                or upstream_path.endswith("/favorite")
                or upstream_path.endswith("/watched")
            ))
            or upstream_path == "/api/network/probe"
        )
        if not allowed_prefix:
            handler.send_response(403)
            handler.send_header("Content-Length", "0")
            handler.end_headers()
            return True

        with self.lock:
            peer = self.peers.get(peer_id)
            if not peer:
                handler.send_response(404)
                handler.send_header("Content-Length", "0")
                handler.end_headers()
                return True
            urls = self._candidate_urls_for_peer(peer)
            token = str(peer.get("token") or "")

        if not urls or not token:
            handler.send_response(502)
            handler.send_header("Content-Length", "0")
            handler.end_headers()
            return True

        fwd_headers: Dict[str, str] = {"Authorization": f"Bearer {token}"}
        range_hdr = handler.headers.get("Range")
        if range_hdr:
            fwd_headers["Range"] = range_hdr
        if body_bytes:
            fwd_headers["Content-Type"] = handler.headers.get("Content-Type") or "application/json"

        upstream_resp = None
        last_exc = None
        for base in urls:
            target = f"{base}{upstream_path}" + (f"?{query_str}" if query_str else "")
            req = urllib.request.Request(
                target,
                data=body_bytes if method.upper() in ("POST", "PUT") else None,
                headers=fwd_headers,
                method=method.upper(),
            )
            ctx = _insecure_ssl_context() if target.lower().startswith("https://") else None
            try:
                upstream_resp = urllib.request.urlopen(req, timeout=20.0, context=ctx)
                break
            except urllib.error.HTTPError as he:
                # 206 Partial Content can occasionally surface, or real 404/401/416
                status_code = int(he.code)
                if status_code in (200, 206):
                    upstream_resp = he
                    break
                if status_code in (401, 404, 416):
                    err_body = he.read()
                    handler.send_response(status_code)
                    handler.send_header("Content-Type", he.headers.get("Content-Type") or "application/json")
                    handler.send_header("Content-Length", str(len(err_body)))
                    handler.end_headers()
                    if method.upper() != "HEAD" and err_body:
                        handler.wfile.write(err_body)
                    return True
                last_exc = he
            except Exception as exc:
                last_exc = exc

        if upstream_resp is None:
            err_msg = json.dumps({"error": f"Peer host unreachable: {last_exc}"}).encode("utf-8")
            handler.send_response(502)
            handler.send_header("Content-Type", "application/json; charset=utf-8")
            handler.send_header("Content-Length", str(len(err_msg)))
            handler.end_headers()
            if method.upper() != "HEAD":
                handler.wfile.write(err_msg)
            return True

        try:
            status_code = int(getattr(upstream_resp, "status", None) or getattr(upstream_resp, "code", 200))
            handler.send_response(status_code)
            for hdr_name in (
                "Content-Type",
                "Content-Length",
                "Content-Range",
                "Accept-Ranges",
                "Cache-Control",
                "X-LootStream-Transcoded",
            ):
                val = upstream_resp.headers.get(hdr_name)
                if val is not None:
                    handler.send_header(hdr_name, val)
            handler.send_header("Access-Control-Allow-Origin", "*")
            handler.end_headers()

            if method.upper() != "HEAD":
                while True:
                    chunk = upstream_resp.read(65536)
                    if not chunk:
                        break
                    handler.wfile.write(chunk)
                handler.wfile.flush()
        except (BrokenPipeError, ConnectionResetError, OSError):
            pass
        finally:
            try:
                upstream_resp.close()
            except Exception:
                pass
        return True
