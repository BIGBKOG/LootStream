#!/usr/bin/env python3
"""
LootStream Linux Host — Built-in IPTV / M3U8 / XMLTV / HDHomeRun & Live DVR Manager.

Handles:
  - M3U / M3U8 playlist & single-stream parsing (including EXTVLCOPT UA/Referer)
  - XMLTV EPG parsing & simple XML channel playlist parsing
  - HDHomeRun UDP discovery (port 65001) + /discover.json & /lineup.json import
  - Background DVR scheduler & multi-stream capture (FFmpeg stream-copy + Python HLS/TS fallback)
  - Local DVR storage quota, disk telemetry, auto-pruning & orphan cleanup
"""

import hashlib
import os
import re
import shutil
import socket
import struct
import subprocess
import threading
import time
import uuid
import xml.etree.ElementTree as ET
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Callable, Dict, List, Optional, Tuple
from urllib.parse import urljoin, urlparse
from urllib.request import Request as UrlRequest, urlopen

DVR_MEDIA_EXTS = (".ts", ".mp4", ".mkv", ".m4v")
_ATTR_RE = re.compile(r'([a-zA-Z0-9_-]+)="([^"]*)"')
_SAFE_NAME_RE = re.compile(r"[^A-Za-z0-9._-]+")


def default_dvr_dir() -> str:
    videos = os.path.expanduser("~/Videos")
    if os.path.isdir(videos):
        return os.path.join(videos, "LootStream DVR")
    xdg_data = os.environ.get("XDG_DATA_HOME", os.path.expanduser("~/.local/share"))
    return os.path.join(xdg_data, "lootstream-host", "dvr")


def _safe_slug(text: str, max_len: int = 48) -> str:
    cleaned = _SAFE_NAME_RE.sub("_", str(text or "").strip()).strip("._-")
    return (cleaned or "recording")[:max_len]


def _stable_id(prefix: str, key: str) -> str:
    digest = hashlib.sha256(key.encode("utf-8", errors="ignore")).hexdigest()[:14]
    return f"{prefix}_{digest}"


def _fetch_url_bytes(
    url: str,
    user_agent: str = "",
    referer: str = "",
    timeout: float = 12.0,
    max_bytes: int = 16 * 1024 * 1024,
) -> Tuple[bytes, str, str]:
    headers = {
        "User-Agent": user_agent.strip() or "LootStream/2.2 (Linux Host)",
        "Accept": "*/*",
    }
    if referer.strip():
        headers["Referer"] = referer.strip()
    req = UrlRequest(url, headers=headers)
    with urlopen(req, timeout=timeout) as resp:
        final_url = resp.geturl() or url
        ctype = str(resp.headers.get("Content-Type") or "").lower()
        chunks: List[bytes] = []
        total = 0
        while total < max_bytes:
            block = resp.read(min(65536, max_bytes - total))
            if not block:
                break
            chunks.append(block)
            total += len(block)
        return b"".join(chunks), ctype, final_url


def _crc32_hdhr(data: bytes) -> int:
    crc = 0xFFFFFFFF
    for b in data:
        x = (crc ^ b) & 0xFF
        crc >>= 8
        if x & 0x01:
            crc ^= 0x77073096
        if x & 0x02:
            crc ^= 0xEE0E612C
        if x & 0x04:
            crc ^= 0x076DC419
        if x & 0x08:
            crc ^= 0x0EDB8832
        if x & 0x10:
            crc ^= 0x1DB71064
        if x & 0x20:
            crc ^= 0x3B6E20C8
        if x & 0x40:
            crc ^= 0x76DC4190
        if x & 0x80:
            crc ^= 0xEDB88320
    return crc ^ 0xFFFFFFFF


def _build_hdhr_discover_packet() -> bytes:
    # Tag 0x01 = DeviceType (4 bytes: 0xFFFFFFFF wildcard), Tag 0x02 = DeviceID (4 bytes: 0xFFFFFFFF wildcard)
    payload = struct.pack(">BBIBBI", 0x01, 4, 0xFFFFFFFF, 0x02, 4, 0xFFFFFFFF)
    header = struct.pack(">HH", 0x0002, len(payload))
    frame = header + payload
    crc = _crc32_hdhr(frame)
    return frame + struct.pack("<I", crc)


def _parse_hdhr_reply_fields(data: bytes) -> Dict[int, bytes]:
    out: Dict[int, bytes] = {}
    if len(data) < 8:
        return out
    pkt_type, length = struct.unpack(">HH", data[:4])
    if pkt_type != 0x0003 or len(data) < 4 + length + 4:
        return out
    idx = 4
    end = 4 + length
    while idx + 2 <= end:
        tag = data[idx]
        tlen = data[idx + 1]
        idx += 2
        if idx + tlen > end:
            break
        out[tag] = data[idx : idx + tlen]
        idx += tlen
    return out


def probe_hdhomerun_host(base_url: str, timeout: float = 2.5) -> Optional[dict]:
    u = str(base_url or "").strip()
    if not u:
        return None
    if not u.startswith(("http://", "https://")):
        u = f"http://{u}"
    u = u.rstrip("/")
    try:
        raw_disc, _, _ = _fetch_url_bytes(f"{u}/discover.json", timeout=timeout, max_bytes=512 * 1024)
        import json as _json

        disc = _json.loads(raw_disc.decode("utf-8", errors="ignore"))
        if not isinstance(disc, dict) or not (disc.get("DeviceID") or disc.get("ModelNumber") or disc.get("LineupURL")):
            return None
        lineup_url = str(disc.get("LineupURL") or f"{u}/lineup.json").strip()
        channels: List[dict] = []
        try:
            raw_lineup, _, _ = _fetch_url_bytes(lineup_url, timeout=timeout + 1.5, max_bytes=4 * 1024 * 1024)
            arr = _json.loads(raw_lineup.decode("utf-8", errors="ignore"))
            if isinstance(arr, list):
                source_id = _stable_id("hdhr", str(disc.get("DeviceID") or u))
                friendly = str(disc.get("FriendlyName") or disc.get("ModelNumber") or "HDHomeRun").strip()
                for item in arr:
                    if not isinstance(item, dict):
                        continue
                    stream_url = str(item.get("URL") or "").strip()
                    guide_num = str(item.get("GuideNumber") or "").strip()
                    guide_name = str(item.get("GuideName") or f"Channel {guide_num}").strip()
                    if not stream_url:
                        continue
                    channels.append(
                        {
                            "id": _stable_id("ch", f"{source_id}|{guide_num}|{stream_url}"),
                            "sourceId": source_id,
                            "sourceName": friendly,
                            "name": guide_name,
                            "number": guide_num,
                            "groupTitle": "HDHomeRun" + (" HD" if item.get("HD") else ""),
                            "logoUrl": "",
                            "streamUrl": stream_url,
                            "tvgId": guide_num,
                            "userAgent": "",
                            "referer": "",
                            "isFavorite": bool(item.get("Favorite", False)),
                        }
                    )
        except Exception:
            pass

        dev_id = str(disc.get("DeviceID") or _stable_id("dev", u)).strip()
        return {
            "deviceId": dev_id,
            "friendlyName": str(disc.get("FriendlyName") or disc.get("ModelNumber") or "HDHomeRun Tuner").strip(),
            "modelNumber": str(disc.get("ModelNumber") or "HDHomeRun").strip(),
            "tunerCount": int(disc.get("TunerCount") or 2),
            "firmwareVersion": str(disc.get("FirmwareVersion") or "").strip(),
            "baseUrl": str(disc.get("BaseURL") or u).rstrip("/"),
            "lineupUrl": lineup_url,
            "channelCount": len(channels),
            "channels": channels,
        }
    except Exception:
        return None


def discover_hdhomerun_devices(timeout_sec: float = 1.6, manual_host: str = "") -> List[dict]:
    found_urls: Dict[str, str] = {}
    if manual_host.strip():
        h = manual_host.strip()
        found_urls[h] = h if h.startswith(("http://", "https://")) else f"http://{h}"

    sock = None
    try:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.bind(("0.0.0.0", 0))
        sock.settimeout(0.25)
        pkt = _build_hdhr_discover_packet()
        sock.sendto(pkt, ("255.255.255.255", 65001))

        deadline = time.monotonic() + max(0.5, timeout_sec)
        while time.monotonic() < deadline:
            try:
                data, addr = sock.recvfrom(2048)
            except socket.timeout:
                continue
            except OSError:
                break
            fields = _parse_hdhr_reply_fields(data)
            ip = addr[0]
            base_url = ""
            if 0x2A in fields:
                try:
                    base_url = fields[0x2A].decode("utf-8", errors="ignore").strip("\x00 ").rstrip("/")
                except Exception:
                    base_url = ""
            if not base_url:
                base_url = f"http://{ip}"
            found_urls[ip] = base_url
    except Exception:
        pass
    finally:
        if sock is not None:
            try:
                sock.close()
            except Exception:
                pass

    devices: List[dict] = []
    seen_ids = set()
    for candidate_url in found_urls.values():
        dev = probe_hdhomerun_host(candidate_url, timeout=2.2)
        if dev and dev["deviceId"] not in seen_ids:
            seen_ids.add(dev["deviceId"])
            devices.append(dev)
    return devices


def parse_m3u_text(
    text: str,
    source_id: str,
    source_name: str,
    fallback_url: str = "",
) -> List[dict]:
    lines = [ln.strip() for ln in str(text or "").replace("\r\n", "\n").replace("\r", "\n").split("\n")]
    channels: List[dict] = []
    current_meta: Optional[dict] = None
    current_ua = ""
    current_ref = ""
    current_group = ""
    is_hls_playlist = False
    seq = 0

    for line in lines:
        if not line:
            continue
        upper = line.upper()
        if upper.startswith("#EXT-X-STREAM-INF") or upper.startswith("#EXT-X-TARGETDURATION") or upper.startswith("#EXT-X-MEDIA-SEQUENCE"):
            is_hls_playlist = True
        if line.startswith("#EXTINF:"):
            attrs = {k.lower(): v.strip() for k, v in _ATTR_RE.findall(line)}
            comma_idx = line.rfind(",")
            display_name = line[comma_idx + 1 :].strip() if comma_idx >= 0 else ""
            if not display_name:
                display_name = attrs.get("tvg-name") or attrs.get("tvg-id") or f"Channel {seq + 1}"
            current_meta = {
                "name": display_name,
                "tvgId": attrs.get("tvg-id") or attrs.get("channel-id") or "",
                "logoUrl": attrs.get("tvg-logo") or "",
                "number": attrs.get("tvg-chno") or attrs.get("channel-number") or "",
                "groupTitle": attrs.get("group-title") or current_group or "Live TV",
            }
            continue
        if line.startswith("#EXTGRP:"):
            current_group = line[8:].strip()
            if current_meta is not None and (not current_meta.get("groupTitle") or current_meta.get("groupTitle") == "Live TV"):
                current_meta["groupTitle"] = current_group or "Live TV"
            continue
        if line.startswith("#EXTVLCOPT:"):
            opt = line[len("#EXTVLCOPT:") :].strip()
            if opt.lower().startswith("http-user-agent="):
                current_ua = opt.split("=", 1)[1].strip()
            elif opt.lower().startswith("http-referrer=") or opt.lower().startswith("http-referer="):
                current_ref = opt.split("=", 1)[1].strip()
            continue
        if line.startswith("#"):
            continue

        if not (line.startswith(("http://", "https://", "rtsp://", "rtmp://", "udp://", "rtp://", "/")) or fallback_url):
            continue

        stream_url = line
        if not stream_url.startswith(("http://", "https://", "rtsp://", "rtmp://", "udp://", "rtp://", "/")) and fallback_url:
            stream_url = urljoin(fallback_url, stream_url)
        elif stream_url.startswith("/") and fallback_url.startswith(("http://", "https://")):
            stream_url = urljoin(fallback_url, stream_url)

        if is_hls_playlist and current_meta is None:
            # This is an HLS media/master playlist rather than an IPTV channel list.
            break

        seq += 1
        meta = current_meta or {
            "name": Path(urlparse(stream_url).path).stem or f"{source_name} {seq}",
            "tvgId": "",
            "logoUrl": "",
            "number": str(seq),
            "groupTitle": current_group or "Live TV",
        }
        ch_num = meta.get("number") or str(seq)
        ch_id = _stable_id("ch", f"{source_id}|{meta.get('name')}|{stream_url}")
        channels.append(
            {
                "id": ch_id,
                "sourceId": source_id,
                "sourceName": source_name,
                "name": meta["name"],
                "number": ch_num,
                "groupTitle": meta.get("groupTitle") or "Live TV",
                "logoUrl": meta.get("logoUrl") or "",
                "streamUrl": stream_url,
                "tvgId": meta.get("tvgId") or meta["name"],
                "userAgent": current_ua,
                "referer": current_ref,
                "isFavorite": False,
            }
        )
        current_meta = None
        current_ua = ""
        current_ref = ""

    if not channels and fallback_url and (is_hls_playlist or ".m3u8" in fallback_url.lower()):
        ch_name = source_name or Path(urlparse(fallback_url).path).stem or "M3U8 Stream"
        channels.append(
            {
                "id": _stable_id("ch", f"{source_id}|{fallback_url}"),
                "sourceId": source_id,
                "sourceName": source_name or ch_name,
                "name": ch_name,
                "number": "1",
                "groupTitle": "M3U8 Stream",
                "logoUrl": "",
                "streamUrl": fallback_url,
                "tvgId": ch_name,
                "userAgent": current_ua,
                "referer": current_ref,
                "isFavorite": False,
            }
        )
    return channels


def _parse_xmltv_time(raw: str) -> Optional[int]:
    s = str(raw or "").strip()
    if not s:
        return None
    m = re.match(r"^(\d{14})(?:\s*([+-]\d{4}))?", s)
    if not m:
        return None
    dt_str, tz_str = m.group(1), m.group(2)
    try:
        dt = datetime.strptime(dt_str, "%Y%m%d%H%M%S")
        if tz_str:
            sign = 1 if tz_str[0] == "+" else -1
            hh = int(tz_str[1:3])
            mm = int(tz_str[3:5])
            tz = timezone(timedelta(hours=sign * hh, minutes=sign * mm))
            dt = dt.replace(tzinfo=tz)
        else:
            dt = dt.replace(tzinfo=timezone.utc)
        return int(dt.timestamp() * 1000)
    except Exception:
        return None


def parse_xml_iptv_or_xmltv(
    xml_text: str,
    source_id: str,
    source_name: str,
) -> Tuple[List[dict], Dict[str, dict], Dict[str, List[dict]]]:
    """
    Parses XMLTV (<tv>) EPG guides and/or XML channel lists (<channels><channel>...).
    Returns: (channels, channel_meta_by_id, programs_by_channel_key)
    """
    channels: List[dict] = []
    ch_meta: Dict[str, dict] = {}
    programs: Dict[str, List[dict]] = {}

    text = str(xml_text or "").strip()
    if not text:
        return channels, ch_meta, programs

    try:
        root = ET.fromstring(text)
    except Exception:
        return channels, ch_meta, programs

    tag_lower = root.tag.split("}")[-1].lower()
    now_ms = int(time.time() * 1000)
    min_keep_ms = now_ms - (12 * 3600 * 1000)
    max_keep_ms = now_ms + (48 * 3600 * 1000)

    if tag_lower == "tv":
        for ch_el in root.findall(".//channel"):
            cid = str(ch_el.attrib.get("id") or "").strip()
            if not cid:
                continue
            dname = ""
            d_el = ch_el.find("display-name")
            if d_el is not None and d_el.text:
                dname = d_el.text.strip()
            icon_url = ""
            ic_el = ch_el.find("icon")
            if ic_el is not None:
                icon_url = str(ic_el.attrib.get("src") or "").strip()
            ch_meta[cid.lower()] = {"id": cid, "name": dname or cid, "logoUrl": icon_url}
            url_el = ch_el.find("url")
            stream_u = url_el.text.strip() if url_el is not None and url_el.text else ""
            if stream_u.startswith(("http://", "https://", "rtsp://", "rtmp://")):
                channels.append(
                    {
                        "id": _stable_id("ch", f"{source_id}|{cid}|{stream_u}"),
                        "sourceId": source_id,
                        "sourceName": source_name,
                        "name": dname or cid,
                        "number": str(len(channels) + 1),
                        "groupTitle": "XMLTV",
                        "logoUrl": icon_url,
                        "streamUrl": stream_u,
                        "tvgId": cid,
                        "userAgent": "",
                        "referer": "",
                        "isFavorite": False,
                    }
                )

        for prog_el in root.findall(".//programme"):
            ch_key = str(prog_el.attrib.get("channel") or "").strip().lower()
            if not ch_key:
                continue
            start_ms = _parse_xmltv_time(prog_el.attrib.get("start") or "")
            stop_ms = _parse_xmltv_time(prog_el.attrib.get("stop") or "")
            if start_ms is None:
                continue
            if stop_ms is None or stop_ms <= start_ms:
                stop_ms = start_ms + (30 * 60 * 1000)
            if stop_ms < min_keep_ms or start_ms > max_keep_ms:
                continue
            t_el = prog_el.find("title")
            title = t_el.text.strip() if t_el is not None and t_el.text else "Program"
            st_el = prog_el.find("sub-title")
            subtitle = st_el.text.strip() if st_el is not None and st_el.text else ""
            desc_el = prog_el.find("desc")
            desc = desc_el.text.strip() if desc_el is not None and desc_el.text else ""
            cat_el = prog_el.find("category")
            category = cat_el.text.strip() if cat_el is not None and cat_el.text else ""
            programs.setdefault(ch_key, []).append(
                {
                    "channelKey": ch_key,
                    "title": title,
                    "subtitle": subtitle,
                    "description": desc,
                    "category": category,
                    "startMs": start_ms,
                    "endMs": stop_ms,
                }
            )
    else:
        # Generic XML channel list support: <channels><channel><name/><url/><logo/><group/></channel></channels>
        seq = 0
        for el in root.iter():
            el_tag = el.tag.split("}")[-1].lower()
            if el_tag not in ("channel", "stream", "item", "entry"):
                continue
            stream_u = str(
                el.attrib.get("url")
                or el.attrib.get("src")
                or el.attrib.get("stream_url")
                or ""
            ).strip()
            name = str(el.attrib.get("name") or el.attrib.get("title") or "").strip()
            logo = str(el.attrib.get("logo") or el.attrib.get("icon") or "").strip()
            group = str(el.attrib.get("group") or el.attrib.get("category") or "XML IPTV").strip()
            num = str(el.attrib.get("number") or el.attrib.get("chno") or "").strip()
            for child in el:
                ctag = child.tag.split("}")[-1].lower()
                cval = (child.text or "").strip()
                if not cval:
                    continue
                if ctag in ("url", "stream", "stream_url", "link", "location") and not stream_u:
                    stream_u = cval
                elif ctag in ("name", "title", "display-name") and not name:
                    name = cval
                elif ctag in ("logo", "icon", "tvg-logo") and not logo:
                    logo = cval
                elif ctag in ("group", "category", "group-title") and group == "XML IPTV":
                    group = cval
                elif ctag in ("number", "chno", "guide-number") and not num:
                    num = cval
            if stream_u.startswith(("http://", "https://", "rtsp://", "rtmp://", "udp://", "rtp://")):
                seq += 1
                channels.append(
                    {
                        "id": _stable_id("ch", f"{source_id}|{name}|{stream_url_norm(stream_u)}"),
                        "sourceId": source_id,
                        "sourceName": source_name,
                        "name": name or f"Channel {seq}",
                        "number": num or str(seq),
                        "groupTitle": group or "XML IPTV",
                        "logoUrl": logo,
                        "streamUrl": stream_u,
                        "tvgId": name or str(seq),
                        "userAgent": "",
                        "referer": "",
                        "isFavorite": False,
                    }
                )

    for key, plist in programs.items():
        plist.sort(key=lambda p: p["startMs"])
    return channels, ch_meta, programs


def stream_url_norm(u: str) -> str:
    return str(u or "").strip()


class DvrManager:
    """Thread-safe IPTV source catalog, EPG cache, DVR scheduler/recorder & local storage manager."""

    def __init__(
        self,
        save_callback: Callable[[], None],
        log_callback: Callable[[str], None],
        on_recording_completed: Optional[Callable[[dict], None]] = None,
    ):
        self.lock = threading.RLock()
        self._save_callback = save_callback or (lambda: None)
        self._log_callback = log_callback or (lambda _msg: None)
        self._on_recording_completed = on_recording_completed

        self.dvr_dir: str = default_dvr_dir()
        self.dvr_max_storage_gb: float = 0.0  # 0 = Unlimited
        self.dvr_auto_prune: bool = True
        self.dvr_auto_index: bool = True

        self.iptv_sources: List[dict] = []
        self.iptv_channels: List[dict] = []
        self.epg_programs: Dict[str, List[dict]] = {}
        self.dvr_recordings: List[dict] = []

        self._active_workers: Dict[str, dict] = {}
        self._scheduler_stop = threading.Event()
        self._scheduler_wake = threading.Event()
        self._scheduler_thread: Optional[threading.Thread] = None

    def export_state(self) -> dict:
        with self.lock:
            return {
                "dvrDir": self.dvr_dir,
                "dvrMaxStorageGb": self.dvr_max_storage_gb,
                "dvrAutoPrune": self.dvr_auto_prune,
                "dvrAutoIndex": self.dvr_auto_index,
                "iptvSources": list(self.iptv_sources),
                "iptvChannels": list(self.iptv_channels),
                "epgPrograms": dict(self.epg_programs),
                "dvrRecordings": list(self.dvr_recordings[-300:]),
            }

    def load_state(self, data: dict) -> None:
        with self.lock:
            raw_dir = str(data.get("dvrDir") or "").strip()
            if raw_dir:
                self.dvr_dir = os.path.abspath(os.path.expanduser(raw_dir))
            if "dvrMaxStorageGb" in data:
                try:
                    self.dvr_max_storage_gb = max(0.0, float(data.get("dvrMaxStorageGb") or 0.0))
                except Exception:
                    pass
            if "dvrAutoPrune" in data:
                self.dvr_auto_prune = bool(data.get("dvrAutoPrune", True))
            if "dvrAutoIndex" in data:
                self.dvr_auto_index = bool(data.get("dvrAutoIndex", True))
            if isinstance(data.get("iptvSources"), list):
                self.iptv_sources = [dict(s) for s in data["iptvSources"] if isinstance(s, dict)]
            if isinstance(data.get("iptvChannels"), list):
                self.iptv_channels = [dict(c) for c in data["iptvChannels"] if isinstance(c, dict)]
            if isinstance(data.get("epgPrograms"), dict):
                self.epg_programs = {
                    str(k): list(v) for k, v in data["epgPrograms"].items() if isinstance(v, list)
                }
            if isinstance(data.get("dvrRecordings"), list):
                self.dvr_recordings = [dict(r) for r in data["dvrRecordings"] if isinstance(r, dict)]
        self._recover_interrupted_recordings()

    def _recover_interrupted_recordings(self) -> None:
        now_ms = int(time.time() * 1000)
        changed = False
        with self.lock:
            for rec in self.dvr_recordings:
                st = str(rec.get("status") or "").upper()
                fpath = str(rec.get("filePath") or "")
                if st == "RECORDING":
                    if fpath and os.path.isfile(fpath) and os.path.getsize(fpath) > 4096:
                        rec["status"] = "COMPLETED"
                        rec["fileSizeBytes"] = os.path.getsize(fpath)
                        rec["actualEndMs"] = rec.get("actualEndMs") or now_ms
                        rec["errorMessage"] = ""
                    else:
                        rec["status"] = "FAILED"
                        rec["actualEndMs"] = now_ms
                        rec["errorMessage"] = "Host restarted while recording"
                    changed = True
                elif st == "SCHEDULED":
                    if int(rec.get("scheduledEndMs") or 0) <= now_ms:
                        rec["status"] = "FAILED"
                        rec["errorMessage"] = "Scheduled recording window passed while host was offline"
                        changed = True
                elif st == "COMPLETED" and fpath and os.path.isfile(fpath):
                    rec["fileSizeBytes"] = os.path.getsize(fpath)
        if changed:
            self._save_callback()

    def start_scheduler(self) -> None:
        if self._scheduler_thread is not None and self._scheduler_thread.is_alive():
            return
        self._scheduler_stop.clear()
        self._scheduler_thread = threading.Thread(target=self._scheduler_loop, daemon=True)
        self._scheduler_thread.start()

    def stop_scheduler(self) -> None:
        self._scheduler_stop.set()
        self._scheduler_wake.set()
        with self.lock:
            worker_ids = list(self._active_workers.keys())
        for rid in worker_ids:
            self.stop_recording(rid, graceful=True)

    def _scheduler_loop(self) -> None:
        while not self._scheduler_stop.is_set():
            now_ms = int(time.time() * 1000)
            due_ids: List[str] = []
            with self.lock:
                for rec in self.dvr_recordings:
                    rid = str(rec.get("id") or "")
                    st = str(rec.get("status") or "").upper()
                    if st == "SCHEDULED":
                        s_ms = int(rec.get("scheduledStartMs") or 0)
                        e_ms = int(rec.get("scheduledEndMs") or 0)
                        if e_ms <= now_ms:
                            rec["status"] = "FAILED"
                            rec["errorMessage"] = "Scheduled recording window expired"
                            self._save_callback()
                        elif s_ms <= now_ms and rid not in self._active_workers:
                            due_ids.append(rid)
                    elif st == "RECORDING":
                        fpath = str(rec.get("filePath") or "")
                        if fpath and os.path.isfile(fpath):
                            try:
                                rec["fileSizeBytes"] = os.path.getsize(fpath)
                            except OSError:
                                pass
            for rid in due_ids:
                self._launch_recording_worker(rid)
            self._scheduler_wake.wait(timeout=2.0)
            self._scheduler_wake.clear()

    def get_channel(self, channel_id: str) -> Optional[dict]:
        with self.lock:
            for ch in self.iptv_channels:
                if ch.get("id") == channel_id:
                    return dict(ch)
        return None

    def get_recording(self, recording_id: str) -> Optional[dict]:
        with self.lock:
            for rec in self.dvr_recordings:
                if rec.get("id") == recording_id:
                    return dict(rec)
        return None

    def _build_channel_epg(self, ch: dict, now_ms: int) -> Tuple[Optional[dict], List[dict]]:
        keys = []
        tvg = str(ch.get("tvgId") or "").strip().lower()
        name = str(ch.get("name") or "").strip().lower()
        if tvg:
            keys.append(tvg)
        if name and name not in keys:
            keys.append(name)
        progs: List[dict] = []
        for k in keys:
            if k in self.epg_programs:
                progs = self.epg_programs[k]
                break
        now_prog = None
        upcoming: List[dict] = []
        for p in progs:
            if p["startMs"] <= now_ms < p["endMs"]:
                now_prog = p
            elif p["endMs"] > now_ms and len(upcoming) < 8:
                upcoming.append(p)
        return now_prog, upcoming

    def get_state_payload(self) -> dict:
        now_ms = int(time.time() * 1000)
        with self.lock:
            channels_out = []
            active_by_channel = {
                r.get("channelId"): r
                for r in self.dvr_recordings
                if r.get("status") == "RECORDING"
            }
            for ch in self.iptv_channels:
                now_p, up_p = self._build_channel_epg(ch, now_ms)
                act_rec = active_by_channel.get(ch.get("id"))
                c_copy = dict(ch)
                c_copy["nowPlaying"] = now_p
                c_copy["upcomingPrograms"] = up_p
                c_copy["isRecording"] = act_rec is not None
                c_copy["activeRecordingId"] = act_rec.get("id") if act_rec else ""
                channels_out.append(c_copy)

            recs_out = sorted(
                [dict(r) for r in self.dvr_recordings],
                key=lambda r: (
                    0 if r.get("status") == "RECORDING" else (1 if r.get("status") == "SCHEDULED" else 2),
                    -(int(r.get("actualStartMs") or r.get("scheduledStartMs") or r.get("createdAt") or 0)),
                ),
            )
            sources_out = [dict(s) for s in self.iptv_sources]

        storage = self.get_storage_status()
        return {
            "sources": sources_out,
            "channels": channels_out,
            "recordings": recs_out,
            "storage": storage,
            "activeRecordingCount": sum(1 for r in recs_out if r.get("status") == "RECORDING"),
            "scheduledCount": sum(1 for r in recs_out if r.get("status") == "SCHEDULED"),
            "ffmpegAvailable": shutil.which("ffmpeg") is not None,
        }

    def get_summary_counts(self) -> dict:
        with self.lock:
            ch_count = len(self.iptv_channels)
            rec_count = sum(1 for r in self.dvr_recordings if r.get("status") == "RECORDING")
            sched_count = sum(1 for r in self.dvr_recordings if r.get("status") == "SCHEDULED")
            comp_count = sum(1 for r in self.dvr_recordings if r.get("status") == "COMPLETED")
        return {
            "iptvChannelCount": ch_count,
            "activeDvrCount": rec_count,
            "scheduledDvrCount": sched_count,
            "completedDvrCount": comp_count,
            "dvrStorage": self.get_storage_status(),
        }

    def import_source(
        self,
        name: str = "",
        m3u_url: str = "",
        xmltv_url: str = "",
        raw_content: str = "",
        file_name: str = "",
        xmltv_content: str = "",
        kind_override: str = "",
    ) -> Tuple[bool, dict]:
        name_clean = str(name or "").strip()
        m3u_url = str(m3u_url or "").strip()
        xmltv_url = str(xmltv_url or "").strip()
        raw_content = str(raw_content or "")
        xmltv_content = str(xmltv_content or "")

        if not m3u_url and not raw_content.strip() and not xmltv_url and not xmltv_content.strip():
            return False, {"ok": False, "error": "Provide an M3U/M3U8/XML URL or playlist file content."}

        source_key = m3u_url or xmltv_url or f"file:{file_name or name_clean or uuid.uuid4().hex[:8]}"
        source_id = _stable_id("src", source_key)
        inferred_name = (
            name_clean
            or (Path(file_name).stem if file_name else "")
            or (urlparse(m3u_url).netloc if m3u_url else "")
            or (urlparse(xmltv_url).netloc if xmltv_url else "")
            or "IPTV Playlist"
        )

        fetched_text = raw_content
        fetched_kind = str(kind_override or "").strip().upper() or (
            "M3U_FILE" if raw_content.strip() else ("M3U_URL" if m3u_url else "XMLTV")
        )
        if m3u_url and not fetched_text.strip():
            try:
                raw_bytes, _, final_u = _fetch_url_bytes(m3u_url, timeout=15.0)
                fetched_text = raw_bytes.decode("utf-8", errors="ignore")
                m3u_url = final_u or m3u_url
            except Exception as exc:
                return False, {"ok": False, "error": f"Failed to fetch playlist URL: {exc}"}

        if xmltv_url and not xmltv_content.strip():
            try:
                xbytes, _, _ = _fetch_url_bytes(xmltv_url, timeout=18.0, max_bytes=32 * 1024 * 1024)
                xmltv_content = xbytes.decode("utf-8", errors="ignore")
            except Exception as exc:
                self._log_callback(f"XMLTV download warning ({xmltv_url}): {exc}")

        parsed_channels: List[dict] = []
        epg_map: Dict[str, List[dict]] = {}
        ch_meta_map: Dict[str, dict] = {}

        trimmed = fetched_text.lstrip()
        if trimmed.startswith("<"):
            xml_channels, xml_meta, xml_progs = parse_xml_iptv_or_xmltv(fetched_text, source_id, inferred_name)
            parsed_channels.extend(xml_channels)
            ch_meta_map.update(xml_meta)
            epg_map.update(xml_progs)
            if not xml_channels and xml_progs:
                fetched_kind = "XMLTV"
            else:
                fetched_kind = "XML_URL" if m3u_url else "XML_FILE"
        elif trimmed:
            parsed_channels.extend(
                parse_m3u_text(
                    fetched_text,
                    source_id=source_id,
                    source_name=inferred_name,
                    fallback_url=m3u_url,
                )
            )

        if xmltv_content.strip():
            x_chs, x_meta, x_progs = parse_xml_iptv_or_xmltv(xmltv_content, source_id, inferred_name)
            ch_meta_map.update(x_meta)
            for k, v in x_progs.items():
                epg_map.setdefault(k, []).extend(v)
            if not parsed_channels and x_chs:
                parsed_channels.extend(x_chs)

        if not parsed_channels and not epg_map:
            return False, {"ok": False, "error": "No valid IPTV channels, M3U8 streams, or XMLTV programs found."}

        # Apply XMLTV logo/display-name enrichment if missing
        for ch in parsed_channels:
            meta = ch_meta_map.get(str(ch.get("tvgId") or "").lower()) or ch_meta_map.get(str(ch.get("name") or "").lower())
            if meta:
                if not ch.get("logoUrl") and meta.get("logoUrl"):
                    ch["logoUrl"] = meta["logoUrl"]

        now_ms = int(time.time() * 1000)
        source_entry = {
            "id": source_id,
            "name": inferred_name,
            "kind": fetched_kind,
            "url": m3u_url,
            "xmltvUrl": xmltv_url,
            "hdhrDeviceId": "",
            "hdhrModel": "",
            "channelCount": len(parsed_channels),
            "epgChannelsCount": len(epg_map),
            "updatedAt": now_ms,
        }

        with self.lock:
            # Preserve existing favorite states if updating same source
            fav_urls = {c.get("streamUrl") for c in self.iptv_channels if c.get("isFavorite")}
            for ch in parsed_channels:
                if ch.get("streamUrl") in fav_urls:
                    ch["isFavorite"] = True
            self.iptv_sources = [s for s in self.iptv_sources if s.get("id") != source_id]
            self.iptv_sources.append(source_entry)
            if parsed_channels:
                self.iptv_channels = [c for c in self.iptv_channels if c.get("sourceId") != source_id]
                self.iptv_channels.extend(parsed_channels)
            for k, plist in epg_map.items():
                plist.sort(key=lambda p: p["startMs"])
                self.epg_programs[k] = plist
            self._save_callback()

        self._log_callback(
            f"Imported IPTV source '{inferred_name}': {len(parsed_channels)} channels, {sum(len(v) for v in epg_map.values())} EPG slots"
        )
        return True, {"ok": True, "source": source_entry, "channelCount": len(parsed_channels)}

    def add_hdhomerun_device(self, device_url_or_dict: object) -> Tuple[bool, dict]:
        dev: Optional[dict] = None
        if isinstance(device_url_or_dict, dict) and device_url_or_dict.get("channels"):
            dev = dict(device_url_or_dict)
        else:
            base = (
                device_url_or_dict.get("baseUrl")
                if isinstance(device_url_or_dict, dict)
                else str(device_url_or_dict or "")
            )
            dev = probe_hdhomerun_host(str(base or ""))
        if not dev:
            return False, {"ok": False, "error": "Could not reach HDHomeRun tuner (/discover.json)."}
        channels = list(dev.get("channels") or [])
        if not channels:
            return False, {"ok": False, "error": f"{dev.get('friendlyName')} returned 0 scanned channels."}

        source_id = _stable_id("hdhr", dev["deviceId"])
        now_ms = int(time.time() * 1000)
        source_entry = {
            "id": source_id,
            "name": dev.get("friendlyName") or "HDHomeRun",
            "kind": "HDHOMERUN",
            "url": dev.get("baseUrl") or "",
            "xmltvUrl": "",
            "hdhrDeviceId": dev.get("deviceId") or "",
            "hdhrModel": dev.get("modelNumber") or "",
            "channelCount": len(channels),
            "epgChannelsCount": 0,
            "updatedAt": now_ms,
        }
        with self.lock:
            fav_urls = {c.get("streamUrl") for c in self.iptv_channels if c.get("isFavorite")}
            for ch in channels:
                ch["sourceId"] = source_id
                if ch.get("streamUrl") in fav_urls:
                    ch["isFavorite"] = True
            self.iptv_sources = [s for s in self.iptv_sources if s.get("id") != source_id]
            self.iptv_sources.append(source_entry)
            self.iptv_channels = [c for c in self.iptv_channels if c.get("sourceId") != source_id]
            self.iptv_channels.extend(channels)
            self._save_callback()

        self._log_callback(f"Added HDHomeRun '{source_entry['name']}' ({len(channels)} channels)")
        return True, {"ok": True, "source": source_entry, "channelCount": len(channels)}

    def delete_source(self, source_id: str) -> Tuple[bool, dict]:
        sid = str(source_id or "").strip()
        with self.lock:
            before = len(self.iptv_sources)
            self.iptv_sources = [s for s in self.iptv_sources if s.get("id") != sid]
            self.iptv_channels = [c for c in self.iptv_channels if c.get("sourceId") != sid]
            if len(self.iptv_sources) == before:
                return False, {"ok": False, "error": "Source not found"}
            self._save_callback()
        self._log_callback(f"Removed IPTV source {sid}")
        return True, {"ok": True}

    def toggle_channel_favorite(self, channel_id: str, is_fav: Optional[bool] = None) -> Tuple[bool, dict]:
        with self.lock:
            for ch in self.iptv_channels:
                if ch.get("id") == channel_id:
                    next_val = (not bool(ch.get("isFavorite"))) if is_fav is None else bool(is_fav)
                    ch["isFavorite"] = next_val
                    self._save_callback()
                    return True, {"ok": True, "isFavorite": next_val, "channel": dict(ch)}
        return False, {"ok": False, "error": "Channel not found"}

    def start_instant_recording(
        self,
        channel_id: str,
        title: str = "",
        subtitle: str = "",
        duration_minutes: int = 60,
    ) -> Tuple[bool, dict]:
        ch = self.get_channel(channel_id)
        if not ch:
            return False, {"ok": False, "error": "IPTV channel not found"}
        now_ms = int(time.time() * 1000)
        dur_min = max(1, min(720, int(duration_minutes or 60)))
        end_ms = now_ms + (dur_min * 60 * 1000)
        return self.schedule_recording(
            channel_id=channel_id,
            title=title or f"{ch['name']} Live",
            subtitle=subtitle,
            start_ms=now_ms,
            end_ms=end_ms,
        )

    def schedule_recording(
        self,
        channel_id: str,
        title: str = "",
        subtitle: str = "",
        start_ms: Optional[int] = None,
        end_ms: Optional[int] = None,
    ) -> Tuple[bool, dict]:
        ch = self.get_channel(channel_id)
        if not ch:
            return False, {"ok": False, "error": "IPTV channel not found"}
        now_ms = int(time.time() * 1000)
        s_ms = int(start_ms) if start_ms else now_ms
        e_ms = int(end_ms) if end_ms and int(end_ms) > s_ms else (s_ms + 60 * 60 * 1000)
        if e_ms <= now_ms:
            return False, {"ok": False, "error": "End time must be in the future."}

        rec_id = f"dvr_{uuid.uuid4().hex[:12]}"
        should_start_now = s_ms <= now_ms + 3000
        rec = {
            "id": rec_id,
            "channelId": ch["id"],
            "channelName": ch["name"],
            "channelNumber": ch.get("number") or "",
            "logoUrl": ch.get("logoUrl") or "",
            "streamUrl": ch["streamUrl"],
            "userAgent": ch.get("userAgent") or "",
            "referer": ch.get("referer") or "",
            "title": str(title or "").strip() or f"{ch['name']} Recording",
            "subtitle": str(subtitle or "").strip(),
            "status": "RECORDING" if should_start_now else "SCHEDULED",
            "scheduledStartMs": s_ms,
            "scheduledEndMs": e_ms,
            "actualStartMs": now_ms if should_start_now else 0,
            "actualEndMs": 0,
            "filePath": "",
            "fileSizeBytes": 0,
            "format": "ts",
            "errorMessage": "",
            "createdAt": now_ms,
        }
        with self.lock:
            self.dvr_recordings.append(rec)
            self._save_callback()

        if should_start_now:
            self._launch_recording_worker(rec_id)
            self._log_callback(f"Started DVR recording '{rec['title']}' ({ch['name']})")
        else:
            self._scheduler_wake.set()
            self._log_callback(f"Scheduled DVR recording '{rec['title']}' ({ch['name']})")
        return True, {"ok": True, "recording": dict(rec)}

    def stop_recording(self, recording_id: str, graceful: bool = True) -> Tuple[bool, dict]:
        with self.lock:
            worker = self._active_workers.get(recording_id)
            rec = next((r for r in self.dvr_recordings if r.get("id") == recording_id), None)
        if not rec:
            return False, {"ok": False, "error": "Recording not found"}
        if worker:
            worker["manualStop"] = True
            worker["stopEvent"].set()
            proc = worker.get("proc")
            if proc is not None and proc.poll() is None:
                try:
                    proc.terminate()
                except Exception:
                    pass
            return True, {"ok": True, "stopping": True}
        if rec.get("status") == "SCHEDULED":
            return self.cancel_recording(recording_id)
        return True, {"ok": True, "recording": dict(rec)}

    def cancel_recording(self, recording_id: str) -> Tuple[bool, dict]:
        with self.lock:
            rec = next((r for r in self.dvr_recordings if r.get("id") == recording_id), None)
            if not rec:
                return False, {"ok": False, "error": "Recording not found"}
            if rec.get("status") == "RECORDING":
                return self.stop_recording(recording_id)
            if rec.get("status") == "SCHEDULED":
                rec["status"] = "CANCELLED"
                rec["actualEndMs"] = int(time.time() * 1000)
                self._save_callback()
                self._log_callback(f"Cancelled scheduled DVR '{rec.get('title')}'")
                return True, {"ok": True, "recording": dict(rec)}
        return True, {"ok": True, "recording": dict(rec)}

    def delete_recording(self, recording_id: str) -> Tuple[bool, dict]:
        with self.lock:
            worker = self._active_workers.get(recording_id)
        if worker:
            self.stop_recording(recording_id)
            time.sleep(0.25)

        removed_bytes = 0
        with self.lock:
            rec = next((r for r in self.dvr_recordings if r.get("id") == recording_id), None)
            if not rec:
                return False, {"ok": False, "error": "Recording not found"}
            fpath = str(rec.get("filePath") or "")
            if fpath and os.path.isfile(fpath):
                try:
                    removed_bytes = os.path.getsize(fpath)
                    os.remove(fpath)
                except OSError:
                    pass
            self.dvr_recordings = [r for r in self.dvr_recordings if r.get("id") != recording_id]
            self._save_callback()
        self._log_callback(f"Deleted DVR recording '{rec.get('title')}' ({removed_bytes} bytes freed)")
        return True, {"ok": True, "freedBytes": removed_bytes}

    def _launch_recording_worker(self, recording_id: str) -> None:
        with self.lock:
            if recording_id in self._active_workers:
                return
            rec = next((r for r in self.dvr_recordings if r.get("id") == recording_id), None)
            if not rec:
                return
            stop_ev = threading.Event()
            worker_state = {"stopEvent": stop_ev, "proc": None, "manualStop": False}
            self._active_workers[recording_id] = worker_state

        t = threading.Thread(
            target=self._record_worker_thread,
            args=(recording_id, worker_state),
            daemon=True,
        )
        t.start()

    def _record_worker_thread(self, recording_id: str, worker_state: dict) -> None:
        stop_ev: threading.Event = worker_state["stopEvent"]
        with self.lock:
            rec = next((r for r in self.dvr_recordings if r.get("id") == recording_id), None)
            if not rec:
                self._active_workers.pop(recording_id, None)
                return
            dvr_folder = self.dvr_dir or default_dvr_dir()
            stream_url = str(rec.get("streamUrl") or "")
            ua = str(rec.get("userAgent") or "")
            ref = str(rec.get("referer") or "")
            title = str(rec.get("title") or "DVR")
            ch_name = str(rec.get("channelName") or "Channel")
            end_ms = int(rec.get("scheduledEndMs") or (int(time.time() * 1000) + 3600000))

        try:
            os.makedirs(dvr_folder, exist_ok=True)
        except OSError as exc:
            self._finalize_recording(recording_id, "", "FAILED", f"Cannot create DVR folder: {exc}", worker_state)
            return

        if self.dvr_auto_prune:
            self.enforce_storage_quota()

        stamp = time.strftime("%Y%m%d_%H%M%S")
        fname = f"{stamp}_{_safe_slug(title, 36)}_{_safe_slug(ch_name, 20)}_{recording_id[-6:]}.ts"
        out_path = os.path.join(dvr_folder, fname)

        with self.lock:
            rec = next((r for r in self.dvr_recordings if r.get("id") == recording_id), None)
            if rec:
                rec["status"] = "RECORDING"
                rec["actualStartMs"] = rec.get("actualStartMs") or int(time.time() * 1000)
                rec["filePath"] = out_path
                self._save_callback()

        err_msg = ""
        ffmpeg_bin = shutil.which("ffmpeg")
        captured_bytes = 0

        if ffmpeg_bin:
            captured_bytes, err_msg = self._capture_with_ffmpeg(
                ffmpeg_bin=ffmpeg_bin,
                stream_url=stream_url,
                out_path=out_path,
                user_agent=ua,
                referer=ref,
                end_ms=end_ms,
                stop_ev=stop_ev,
                worker_state=worker_state,
            )
        if captured_bytes <= 4096 and not stop_ev.is_set() and not worker_state.get("manualStop"):
            # Pure-Python fallback for HLS (.m3u8) or continuous MPEG-TS streams
            py_bytes, py_err = self._capture_with_python(
                stream_url=stream_url,
                out_path=out_path,
                user_agent=ua,
                referer=ref,
                end_ms=end_ms,
                stop_ev=stop_ev,
            )
            if py_bytes > captured_bytes:
                captured_bytes = py_bytes
                err_msg = py_err

        if os.path.isfile(out_path):
            captured_bytes = os.path.getsize(out_path)

        was_manual = bool(worker_state.get("manualStop"))
        if captured_bytes > 4096:
            final_status = "COMPLETED"
            final_err = ""
        elif was_manual:
            final_status = "CANCELLED"
            final_err = "Stopped before capturing playable data"
            try:
                if os.path.isfile(out_path):
                    os.remove(out_path)
            except OSError:
                pass
            out_path = ""
        else:
            final_status = "FAILED"
            final_err = err_msg or "No stream data received"
            try:
                if os.path.isfile(out_path):
                    os.remove(out_path)
            except OSError:
                pass
            out_path = ""

        self._finalize_recording(recording_id, out_path, final_status, final_err, worker_state)

    def _capture_with_ffmpeg(
        self,
        ffmpeg_bin: str,
        stream_url: str,
        out_path: str,
        user_agent: str,
        referer: str,
        end_ms: int,
        stop_ev: threading.Event,
        worker_state: dict,
    ) -> Tuple[int, str]:
        dur_sec = max(5.0, (end_ms - int(time.time() * 1000)) / 1000.0)
        cmd = [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-y"]
        hdr_lines: List[str] = []
        if user_agent.strip():
            hdr_lines.append(f"User-Agent: {user_agent.strip()}")
        if referer.strip():
            hdr_lines.append(f"Referer: {referer.strip()}")
        if hdr_lines:
            cmd += ["-headers", "\r\n".join(hdr_lines) + "\r\n"]
        if stream_url.lower().startswith(("http://", "https://")):
            cmd += ["-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "4"]
        cmd += ["-i", stream_url, "-t", f"{dur_sec:.1f}", "-c", "copy", "-f", "mpegts", out_path]

        proc = None
        try:
            proc = subprocess.Popen(
                cmd,
                stdin=subprocess.PIPE,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.PIPE,
            )
            worker_state["proc"] = proc
            while proc.poll() is None:
                if stop_ev.is_set() or int(time.time() * 1000) >= end_ms:
                    try:
                        if proc.stdin:
                            proc.stdin.write(b"q\n")
                            proc.stdin.flush()
                    except Exception:
                        pass
                    try:
                        proc.wait(timeout=3.0)
                    except Exception:
                        proc.terminate()
                        try:
                            proc.wait(timeout=2.0)
                        except Exception:
                            proc.kill()
                    break
                time.sleep(0.5)
            stderr_txt = ""
            if proc.stderr:
                try:
                    stderr_txt = proc.stderr.read().decode("utf-8", errors="ignore").strip()
                except Exception:
                    pass
            sz = os.path.getsize(out_path) if os.path.isfile(out_path) else 0
            return sz, stderr_txt
        except Exception as exc:
            return 0, str(exc)
        finally:
            worker_state["proc"] = None

    def _capture_with_python(
        self,
        stream_url: str,
        out_path: str,
        user_agent: str,
        referer: str,
        end_ms: int,
        stop_ev: threading.Event,
    ) -> Tuple[int, str]:
        if not stream_url.lower().startswith(("http://", "https://")):
            return 0, "FFmpeg is required for non-HTTP streams"

        # Probe whether URL is HLS (.m3u8) or direct MPEG-TS
        try:
            probe_bytes, ctype, final_u = _fetch_url_bytes(
                stream_url, user_agent=user_agent, referer=referer, timeout=10.0, max_bytes=256 * 1024
            )
        except Exception as exc:
            return 0, f"Stream connection failed: {exc}"

        probe_txt = probe_bytes.decode("utf-8", errors="ignore")
        is_hls = (
            ".m3u8" in stream_url.lower()
            or "mpegurl" in ctype
            or probe_txt.lstrip().startswith("#EXTM3U")
        )
        if not is_hls:
            # Continuous HTTP MPEG-TS stream
            total = 0
            try:
                headers = {"User-Agent": user_agent or "LootStream/2.2"}
                if referer:
                    headers["Referer"] = referer
                req = UrlRequest(final_u or stream_url, headers=headers)
                with urlopen(req, timeout=12.0) as resp, open(out_path, "wb") as out_f:
                    while not stop_ev.is_set() and int(time.time() * 1000) < end_ms:
                        blk = resp.read(65536)
                        if not blk:
                            break
                        out_f.write(blk)
                        total += len(blk)
                return total, ""
            except Exception as exc:
                return total, str(exc)

        # HLS segment capture loop
        media_url = final_u or stream_url
        seen_segments: List[str] = []
        seen_set = set()
        init_written = False
        total = 0
        try:
            with open(out_path, "wb") as out_f:
                while not stop_ev.is_set() and int(time.time() * 1000) < end_ms:
                    pl_bytes, _, resolved_u = _fetch_url_bytes(
                        media_url, user_agent=user_agent, referer=referer, timeout=10.0, max_bytes=2 * 1024 * 1024
                    )
                    pl_text = pl_bytes.decode("utf-8", errors="ignore")
                    media_url = resolved_u or media_url
                    lines = [ln.strip() for ln in pl_text.splitlines() if ln.strip()]

                    # If master playlist, select highest bandwidth variant
                    best_variant = None
                    best_bw = -1
                    pending_bw = -1
                    for ln in lines:
                        if ln.startswith("#EXT-X-STREAM-INF:"):
                            m_bw = re.search(r"BANDWIDTH=(\d+)", ln)
                            pending_bw = int(m_bw.group(1)) if m_bw else 0
                        elif not ln.startswith("#") and pending_bw >= 0:
                            if pending_bw > best_bw:
                                best_bw = pending_bw
                                best_variant = urljoin(media_url, ln)
                            pending_bw = -1
                    if best_variant:
                        media_url = best_variant
                        continue

                    target_dur = 4.0
                    seg_urls: List[str] = []
                    for ln in lines:
                        if ln.startswith("#EXT-X-TARGETDURATION:"):
                            try:
                                target_dur = max(2.0, min(12.0, float(ln.split(":", 1)[1])))
                            except Exception:
                                pass
                        elif ln.startswith("#EXT-X-MAP:") and not init_written:
                            m_uri = re.search(r'URI="([^"]+)"', ln)
                            if m_uri:
                                try:
                                    init_b, _, _ = _fetch_url_bytes(
                                        urljoin(media_url, m_uri.group(1)),
                                        user_agent=user_agent,
                                        referer=referer,
                                        timeout=8.0,
                                    )
                                    out_f.write(init_b)
                                    total += len(init_b)
                                    init_written = True
                                except Exception:
                                    pass
                        elif not ln.startswith("#"):
                            seg_urls.append(urljoin(media_url, ln))

                    new_count = 0
                    for su in seg_urls:
                        if stop_ev.is_set() or int(time.time() * 1000) >= end_ms:
                            break
                        if su in seen_set:
                            continue
                        try:
                            seg_b, _, _ = _fetch_url_bytes(
                                su, user_agent=user_agent, referer=referer, timeout=10.0, max_bytes=16 * 1024 * 1024
                            )
                            out_f.write(seg_b)
                            out_f.flush()
                            total += len(seg_b)
                            seen_set.add(su)
                            seen_segments.append(su)
                            if len(seen_segments) > 400:
                                old = seen_segments.pop(0)
                                seen_set.discard(old)
                            new_count += 1
                        except Exception:
                            pass
                    if "#EXT-X-ENDLIST" in pl_text and new_count == 0:
                        break
                    wait_sec = max(1.0, target_dur * 0.5) if new_count == 0 else 1.0
                    stop_ev.wait(timeout=wait_sec)
            return total, ""
        except Exception as exc:
            return total, str(exc)

    def _finalize_recording(
        self,
        recording_id: str,
        file_path: str,
        status: str,
        error_msg: str,
        worker_state: dict,
    ) -> None:
        now_ms = int(time.time() * 1000)
        fsize = os.path.getsize(file_path) if file_path and os.path.isfile(file_path) else 0
        rec_snapshot = None
        with self.lock:
            self._active_workers.pop(recording_id, None)
            rec = next((r for r in self.dvr_recordings if r.get("id") == recording_id), None)
            if rec:
                rec["status"] = status
                rec["filePath"] = file_path
                rec["fileSizeBytes"] = fsize
                rec["actualEndMs"] = now_ms
                rec["errorMessage"] = error_msg
                rec_snapshot = dict(rec)
            self._save_callback()

        if status == "COMPLETED" and rec_snapshot:
            self._log_callback(f"Completed DVR recording '{rec_snapshot['title']}' ({fsize // 1024} KB)")
            if self.dvr_auto_prune:
                self.enforce_storage_quota()
            if self._on_recording_completed is not None:
                try:
                    self._on_recording_completed(rec_snapshot)
                except Exception:
                    pass
        elif rec_snapshot:
            self._log_callback(f"DVR '{rec_snapshot['title']}' ended ({status}): {error_msg or 'stopped'}")

    def get_storage_status(self) -> dict:
        with self.lock:
            dvr_dir = self.dvr_dir or default_dvr_dir()
            max_gb = float(self.dvr_max_storage_gb or 0.0)
            auto_prune = bool(self.dvr_auto_prune)
            auto_index = bool(self.dvr_auto_index)
            tracked_paths = {
                os.path.abspath(str(r.get("filePath") or ""))
                for r in self.dvr_recordings
                if r.get("filePath")
            }
            rec_count = sum(1 for r in self.dvr_recordings if r.get("status") == "RECORDING")
            sched_count = sum(1 for r in self.dvr_recordings if r.get("status") == "SCHEDULED")
            comp_count = sum(1 for r in self.dvr_recordings if r.get("status") == "COMPLETED")

        dir_exists = os.path.isdir(dvr_dir)
        probe_path = dvr_dir if dir_exists else str(Path(dvr_dir).parent)
        while probe_path and not os.path.exists(probe_path):
            parent = str(Path(probe_path).parent)
            if parent == probe_path:
                break
            probe_path = parent

        disk_total = 0
        disk_used = 0
        disk_free = 0
        try:
            du = shutil.disk_usage(probe_path or "/")
            disk_total = int(du.total)
            disk_used = int(du.used)
            disk_free = int(du.free)
        except Exception:
            pass

        dvr_used = 0
        dvr_files = 0
        orphan_count = 0
        orphan_bytes = 0
        if dir_exists:
            try:
                for entry in os.scandir(dvr_dir):
                    if not entry.is_file():
                        continue
                    ext = Path(entry.name).suffix.lower()
                    if ext in DVR_MEDIA_EXTS or entry.name.endswith(".part"):
                        try:
                            sz = entry.stat().st_size
                        except OSError:
                            sz = 0
                        dvr_used += sz
                        dvr_files += 1
                        if os.path.abspath(entry.path) not in tracked_paths:
                            orphan_count += 1
                            orphan_bytes += sz
            except OSError:
                pass

        max_bytes = int(max_gb * 1024 * 1024 * 1024) if max_gb > 0 else 0
        quota_pct = round(min(100.0, (dvr_used / max_bytes) * 100.0), 1) if max_bytes > 0 else 0.0
        disk_free_pct = round((disk_free / disk_total) * 100.0, 1) if disk_total > 0 else 0.0

        return {
            "dvrDir": dvr_dir,
            "dirExists": dir_exists,
            "diskTotalBytes": disk_total,
            "diskUsedBytes": disk_used,
            "diskFreeBytes": disk_free,
            "diskFreePct": disk_free_pct,
            "dvrUsedBytes": dvr_used,
            "dvrFileCount": dvr_files,
            "maxStorageGb": max_gb,
            "maxStorageBytes": max_bytes,
            "usagePctOfQuota": quota_pct,
            "autoPrune": auto_prune,
            "autoIndex": auto_index,
            "orphanFileCount": orphan_count,
            "orphanBytes": orphan_bytes,
            "recordingCount": rec_count,
            "scheduledCount": sched_count,
            "completedCount": comp_count,
        }

    def update_storage_settings(
        self,
        dvr_dir: Optional[str] = None,
        max_storage_gb: Optional[float] = None,
        auto_prune: Optional[bool] = None,
        auto_index: Optional[bool] = None,
    ) -> Tuple[bool, dict]:
        if dvr_dir is not None:
            candidate = os.path.abspath(os.path.expanduser(str(dvr_dir).strip() or default_dvr_dir()))
            try:
                os.makedirs(candidate, exist_ok=True)
            except OSError as exc:
                return False, {"ok": False, "error": f"Invalid DVR directory: {exc}"}
            with self.lock:
                self.dvr_dir = candidate
        if max_storage_gb is not None:
            try:
                val = max(0.0, float(max_storage_gb))
            except Exception:
                return False, {"ok": False, "error": "Invalid storage quota"}
            with self.lock:
                self.dvr_max_storage_gb = val
        if auto_prune is not None:
            with self.lock:
                self.dvr_auto_prune = bool(auto_prune)
        if auto_index is not None:
            with self.lock:
                self.dvr_auto_index = bool(auto_index)

        with self.lock:
            self._save_callback()
        if self.dvr_auto_prune:
            self.enforce_storage_quota()
        self._log_callback(f"Updated DVR storage settings ({self.dvr_dir}, cap={self.dvr_max_storage_gb or 'Unlimited'} GB)")
        return True, {"ok": True, "storage": self.get_storage_status()}

    def enforce_storage_quota(self) -> dict:
        status = self.get_storage_status()
        max_bytes = int(status.get("maxStorageBytes") or 0)
        dvr_used = int(status.get("dvrUsedBytes") or 0)
        disk_free = int(status.get("diskFreeBytes") or 0)
        low_disk_threshold = 512 * 1024 * 1024  # 512 MiB safety floor

        need_prune = (max_bytes > 0 and dvr_used > max_bytes) or (disk_free > 0 and disk_free < low_disk_threshold)
        if not need_prune:
            return {"prunedCount": 0, "freedBytes": 0}

        freed = 0
        pruned = 0
        with self.lock:
            completed = [
                r
                for r in self.dvr_recordings
                if r.get("status") == "COMPLETED" and r.get("filePath") and os.path.isfile(str(r.get("filePath")))
            ]
            completed.sort(key=lambda r: int(r.get("actualEndMs") or r.get("createdAt") or 0))
            for rec in completed:
                if (max_bytes == 0 or dvr_used <= max_bytes) and (disk_free == 0 or disk_free >= low_disk_threshold):
                    break
                fp = str(rec.get("filePath") or "")
                try:
                    sz = os.path.getsize(fp)
                    os.remove(fp)
                    dvr_used = max(0, dvr_used - sz)
                    if disk_free > 0:
                        disk_free += sz
                    freed += sz
                    pruned += 1
                    rec["status"] = "CANCELLED"
                    rec["filePath"] = ""
                    rec["fileSizeBytes"] = 0
                    rec["errorMessage"] = "Auto-pruned to stay within DVR storage limit"
                except OSError:
                    pass
            if pruned > 0:
                self._save_callback()
        if pruned > 0:
            self._log_callback(f"Auto-pruned {pruned} old DVR recordings ({freed // (1024 * 1024)} MB freed)")
        return {"prunedCount": pruned, "freedBytes": freed}

    def prune_oldest(self, count: int = 1) -> dict:
        target = max(1, int(count or 1))
        freed = 0
        pruned = 0
        with self.lock:
            completed = [
                r
                for r in self.dvr_recordings
                if r.get("status") == "COMPLETED"
            ]
            completed.sort(key=lambda r: int(r.get("actualEndMs") or r.get("createdAt") or 0))
            to_remove_ids = set()
            for rec in completed[:target]:
                fp = str(rec.get("filePath") or "")
                if fp and os.path.isfile(fp):
                    try:
                        freed += os.path.getsize(fp)
                        os.remove(fp)
                    except OSError:
                        pass
                to_remove_ids.add(rec.get("id"))
                pruned += 1
            if to_remove_ids:
                self.dvr_recordings = [r for r in self.dvr_recordings if r.get("id") not in to_remove_ids]
                self._save_callback()
        self._log_callback(f"Manually pruned {pruned} oldest DVR recordings")
        return {"ok": True, "prunedCount": pruned, "freedBytes": freed, "storage": self.get_storage_status()}

    def cleanup_orphans(self) -> dict:
        status = self.get_storage_status()
        dvr_dir = status["dvrDir"]
        removed = 0
        freed = 0
        if os.path.isdir(dvr_dir):
            with self.lock:
                tracked = {
                    os.path.abspath(str(r.get("filePath") or ""))
                    for r in self.dvr_recordings
                    if r.get("filePath")
                }
            try:
                for entry in os.scandir(dvr_dir):
                    if not entry.is_file():
                        continue
                    ext = Path(entry.name).suffix.lower()
                    if ext in DVR_MEDIA_EXTS or entry.name.endswith(".part"):
                        ap = os.path.abspath(entry.path)
                        if ap not in tracked:
                            try:
                                sz = entry.stat().st_size
                                os.remove(ap)
                                removed += 1
                                freed += sz
                            except OSError:
                                pass
            except OSError:
                pass
        self._log_callback(f"Cleaned {removed} orphan DVR files ({freed // (1024 * 1024)} MB freed)")
        return {"ok": True, "removedCount": removed, "freedBytes": freed, "storage": self.get_storage_status()}
