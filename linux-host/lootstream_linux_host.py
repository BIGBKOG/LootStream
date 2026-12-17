#!/usr/bin/env python3
"""
LootStream Linux Host — Self-hosted media server & desktop web app.

Serves:
  1. Ampchor-inspired dark cyber Media Center UI at `/` (Movies, TV Shows, Music,
     Folder/PIN Manager, and built-in Video & Music player with live progress sync).
  2. LootStream Android client API (`/api/info`, `/api/pair`, `/api/library`,
     `/api/stream/{id}` with HTTP 206 Range, `/api/artwork/{id}`,
     `/api/items/{id}/progress|favorite|watched`).
"""

import argparse
import difflib
import errno
import hashlib
import http.server
import json
import mimetypes
import os
import re
import secrets
import shutil
import socket
import socketserver
import ssl
import struct
import subprocess
import sys
import tempfile
import threading
import time
import unicodedata
import uuid
import webbrowser
import zipfile
from datetime import datetime, timezone
from pathlib import Path
from typing import Dict, List, Optional, Tuple
from urllib.parse import parse_qs, quote, unquote, urlparse
from urllib.request import Request as UrlRequest, urlopen

from lootstream_arcade_tv import (
    RemoteTvGameSessionManager,
    build_phone_controller_html,
    generate_qr_png,
)
from lootstream_dvr import (
    DvrManager,
    discover_hdhomerun_devices,
)
from lootstream_usb_tuner import UsbCoaxTunerManager
from lootstream_unified_peers import UnifiedPeerManager
from lootstream_netplay import NetplayRoomManager

APP_VERSION = "2.2.0"
DEFAULT_GITHUB_REPO = (os.environ.get("LOOTSTREAM_GITHUB_REPO") or "BIGBKOG/LootStream").strip()
UPDATE_CHECK_INTERVAL_SEC = 60
DISCOVERY_PORT = 8766
DISCOVERY_MULTICAST_GROUP = "239.255.87.66"

VIDEO_EXTS = {".mp4", ".mkv", ".webm", ".mov", ".avi", ".m4v", ".ts", ".ogv"}
AUDIO_EXTS = {".mp3", ".flac", ".wav", ".m4a", ".aac", ".ogg", ".opus"}
ROM_DIRECT_EXTS = {".nes", ".sfc", ".smc"}
ROM_ARCHIVE_EXTS = {".zip"}
ROM_EXTS = ROM_DIRECT_EXTS | ROM_ARCHIVE_EXTS
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".webp"}

MIME_MAP = {
    ".mp4": "video/mp4",
    ".m4v": "video/mp4",
    ".mkv": "video/x-matroska",
    ".webm": "video/webm",
    ".mov": "video/quicktime",
    ".avi": "video/x-msvideo",
    ".ts": "video/mp2t",
    ".ogv": "video/ogg",
    ".mp3": "audio/mpeg",
    ".flac": "audio/flac",
    ".wav": "audio/wav",
    ".m4a": "audio/mp4",
    ".aac": "audio/aac",
    ".ogg": "audio/ogg",
    ".opus": "audio/opus",
    ".nes": "application/octet-stream",
    ".sfc": "application/octet-stream",
    ".smc": "application/octet-stream",
    ".zip": "application/zip",
    ".js": "application/javascript",
    ".css": "text/css",
    ".json": "application/json",
    ".wasm": "application/wasm",
    ".data": "application/octet-stream",
    ".jpg": "image/jpeg",
    ".jpeg": "image/jpeg",
    ".png": "image/png",
    ".webp": "image/webp",
    ".vtt": "text/vtt; charset=utf-8",
    ".srt": "application/x-subrip; charset=utf-8",
}

SUBTITLE_EXTS = (".vtt", ".srt", ".ass", ".ssa")

CONTENT_RATING_LIMITS = ("G", "PG", "PG-13", "R", "NC-17")
CONTENT_RATING_RANKS = {
    "G": 1,
    "PG": 2,
    "PG-13": 3,
    "R": 4,
    "NC-17": 5,
}
PROFILE_AVATAR_PALETTE = (
    "#00E5FF",
    "#A855F7",
    "#FF6B6B",
    "#34D399",
    "#FBBF24",
    "#38BDF8",
    "#F472B6",
)


def normalize_content_rating(raw: object) -> str:
    s = str(raw or "").strip().upper()
    if not s or s in ("N/A", "NA", "NONE", "UNRATED", "NOT RATED", "NR", "UNKNOWN"):
        return ""
    compact = s.replace(" ", "").replace("_", "-")
    if compact in ("G", "TV-Y", "TV-Y7", "TV-Y7-FV", "TV-G", "APPROVED", "PASSED"):
        return "G"
    if compact in ("PG", "TV-PG", "GP", "M/PG"):
        return "PG"
    if compact in ("PG-13", "PG13", "TV-14", "TV14"):
        return "PG-13"
    if compact in ("R", "TV-MA", "TVMA", "M"):
        return "R"
    if compact in ("NC-17", "NC17", "X", "AO"):
        return "NC-17"
    return ""


def normalize_profile_max_rating(raw: object, default: str = "NC-17") -> str:
    norm = normalize_content_rating(raw)
    return norm if norm in CONTENT_RATING_RANKS else default


def is_rating_allowed_for_profile(item_rating: object, max_rating: object) -> bool:
    limit_norm = normalize_profile_max_rating(max_rating, default="NC-17")
    item_norm = normalize_content_rating(item_rating)
    if not item_norm:
        return True
    return CONTENT_RATING_RANKS[item_norm] <= CONTENT_RATING_RANKS[limit_norm]


def _sub_ts_norm_vtt(ts: str) -> str:
    s = str(ts or "").strip().replace(",", ".")
    parts = s.split(":")
    if len(parts) == 2:
        m, sec = parts
        return f"00:{m.zfill(2)}:{sec}"
    if len(parts) == 3:
        h, m, sec = parts
        return f"{h.zfill(2)}:{m.zfill(2)}:{sec}"
    return s


def _sub_ts_norm_srt(ts: str) -> str:
    s = _sub_ts_norm_vtt(ts).replace(".", ",")
    if "," not in s:
        s += ",000"
    else:
        head, tail = s.split(",", 1)
        s = f"{head},{tail.ljust(3, '0')[:3]}"
    return s


def _srt_to_vtt(raw_text: str) -> str:
    lines = str(raw_text or "").replace("\r\n", "\n").replace("\r", "\n").lstrip("\ufeff").split("\n")
    out = ["WEBVTT", ""]
    i = 0
    n = len(lines)
    while i < n:
        line = lines[i].strip()
        if not line:
            i += 1
            continue
        if line.isdigit() and i + 1 < n and "-->" in lines[i + 1]:
            i += 1
            line = lines[i].strip()
        if "-->" in line:
            parts = line.split("-->", 1)
            start = _sub_ts_norm_vtt(parts[0].strip().split()[0])
            end_part = parts[1].strip().split()
            end_ts = _sub_ts_norm_vtt(end_part[0]) if end_part else start
            settings = " ".join(end_part[1:]) if len(end_part) > 1 else ""
            out.append(f"{start} --> {end_ts}" + (f" {settings}" if settings else ""))
            i += 1
            cue_lines = []
            while i < n and lines[i].strip():
                cue_lines.append(lines[i].rstrip())
                i += 1
            if cue_lines:
                out.extend(cue_lines)
            out.append("")
        else:
            i += 1
    return "\n".join(out).rstrip() + "\n"


def _ass_time_to_vtt(ts: str) -> str:
    parts = str(ts or "").strip().split(":")
    if len(parts) != 3:
        return "00:00:00.000"
    h = parts[0].zfill(2)
    m = parts[1].zfill(2)
    sec_part = parts[2].replace(",", ".")
    if "." in sec_part:
        s, cs = sec_part.split(".", 1)
        ms = cs.ljust(3, "0")[:3]
        return f"{h}:{m}:{s.zfill(2)}.{ms}"
    return f"{h}:{m}:{sec_part.zfill(2)}.000"


def _ass_to_vtt(raw_text: str) -> str:
    out = ["WEBVTT", ""]
    for raw_line in str(raw_text or "").replace("\r\n", "\n").replace("\r", "\n").split("\n"):
        if not raw_line.startswith("Dialogue:"):
            continue
        body = raw_line[len("Dialogue:") :]
        cols = body.split(",", 9)
        if len(cols) < 10:
            continue
        start = _ass_time_to_vtt(cols[1])
        end = _ass_time_to_vtt(cols[2])
        txt = re.sub(r"\{[^}]*\}", "", cols[9]).replace("\\N", "\n").replace("\\n", "\n").strip()
        if txt:
            out.append(f"{start} --> {end}")
            out.append(txt)
            out.append("")
    return "\n".join(out).rstrip() + "\n"


def _vtt_to_srt(vtt_text: str) -> str:
    lines = str(vtt_text or "").replace("\r\n", "\n").replace("\r", "\n").lstrip("\ufeff").split("\n")
    out = []
    idx = 1
    i = 0
    n = len(lines)
    while i < n:
        line = lines[i].strip()
        if "-->" in line:
            parts = line.split("-->", 1)
            start = _sub_ts_norm_srt(parts[0].strip().split()[0])
            end = _sub_ts_norm_srt(parts[1].strip().split()[0])
            i += 1
            cue_lines = []
            while i < n and lines[i].strip():
                cue_lines.append(re.sub(r"</?[^>]+>", "", lines[i].rstrip()))
                i += 1
            if cue_lines:
                out.append(str(idx))
                out.append(f"{start} --> {end}")
                out.extend(cue_lines)
                out.append("")
                idx += 1
        else:
            i += 1
    return "\n".join(out).rstrip() + "\n"


def _normalize_subtitle_to_vtt_and_srt(raw_text: str, fmt_hint: str = "auto") -> Tuple[str, str, int]:
    cleaned = str(raw_text or "").replace("\r\n", "\n").replace("\r", "\n").lstrip("\ufeff")
    hint = str(fmt_hint or "auto").strip().lower()
    if not cleaned.strip():
        return "WEBVTT\n\n", "", 0
    if hint == "ass" or ("[Script Info]" in cleaned and "Dialogue:" in cleaned):
        vtt = _ass_to_vtt(cleaned)
    elif hint == "vtt" or cleaned.lstrip().upper().startswith("WEBVTT"):
        # Ensure normalized timestamps
        lines = cleaned.split("\n")
        norm_lines = ["WEBVTT", ""]
        in_body = False
        for raw_ln in lines:
            st = raw_ln.strip()
            if not in_body:
                if st.upper().startswith("WEBVTT"):
                    in_body = True
                continue
            if "-->" in st:
                parts = st.split("-->", 1)
                s_ts = _sub_ts_norm_vtt(parts[0].strip().split()[0])
                e_tokens = parts[1].strip().split()
                e_ts = _sub_ts_norm_vtt(e_tokens[0]) if e_tokens else s_ts
                extra = " ".join(e_tokens[1:]) if len(e_tokens) > 1 else ""
                norm_lines.append(f"{s_ts} --> {e_ts}" + (f" {extra}" if extra else ""))
            else:
                norm_lines.append(raw_ln.rstrip())
        vtt = "\n".join(norm_lines).rstrip() + "\n"
    else:
        vtt = _srt_to_vtt(cleaned)
    srt = _vtt_to_srt(vtt)
    cue_count = sum(1 for ln in vtt.split("\n") if "-->" in ln)
    return vtt, srt, cue_count

def inspect_rom_file(full_path: str) -> Optional[Tuple[str, str, str]]:
    """Return (romSystem, codecBadge, innerRomName) if file is a NES/SNES ROM or ZIP containing one."""
    ext = Path(full_path).suffix.lower()
    if ext == ".nes":
        return ("nes", "NES", Path(full_path).name)
    if ext in (".sfc", ".smc"):
        return ("snes", "SNES", Path(full_path).name)
    if ext == ".zip":
        try:
            with zipfile.ZipFile(full_path, "r") as zf:
                for info in zf.infolist():
                    if info.is_dir():
                        continue
                    name = info.filename or ""
                    if "__MACOSX/" in name or Path(name).name.startswith("."):
                        continue
                    inner_ext = Path(name).suffix.lower()
                    if inner_ext == ".nes":
                        return ("nes", "NES", Path(name).name)
                    if inner_ext in (".sfc", ".smc"):
                        return ("snes", "SNES", Path(name).name)
        except Exception:
            return None
    return None

def extract_rom_bytes(full_path: str) -> Optional[Tuple[bytes, str, str]]:
    """Return (romBytes, innerRomName, romSystem) for .nes/.sfc/.smc or .zip containing a ROM."""
    info = inspect_rom_file(full_path)
    if not info:
        return None
    rom_sys, _badge, inner_name = info
    ext = Path(full_path).suffix.lower()
    if ext in ROM_DIRECT_EXTS:
        return (Path(full_path).read_bytes(), inner_name, rom_sys)
    if ext == ".zip":
        try:
            with zipfile.ZipFile(full_path, "r") as zf:
                for zinfo in zf.infolist():
                    if zinfo.is_dir():
                        continue
                    zname = zinfo.filename or ""
                    if "__MACOSX/" in zname or Path(zname).name.startswith("."):
                        continue
                    zext = Path(zname).suffix.lower()
                    if zext in ROM_DIRECT_EXTS:
                        return (zf.read(zinfo), Path(zname).name, "nes" if zext == ".nes" else "snes")
        except Exception:
            return None
    return None

WEB_DIR = Path(__file__).resolve().parent / "web"


def is_tailscale_ipv4(ip: str) -> bool:
    parts = str(ip or "").strip().split(".")
    if len(parts) != 4:
        return False
    try:
        o1 = int(parts[0])
        o2 = int(parts[1])
        o3 = int(parts[2])
        o4 = int(parts[3])
    except ValueError:
        return False
    return o1 == 100 and (64 <= o2 <= 127) and (0 <= o3 <= 255) and (0 <= o4 <= 255)


def get_tailscale_ipv4_address() -> str:
    ts_bin = shutil.which("tailscale") or ("/usr/bin/tailscale" if os.path.isfile("/usr/bin/tailscale") else "")
    if not ts_bin:
        return ""
    try:
        res = subprocess.run(
            [ts_bin, "ip", "-4"],
            capture_output=True,
            text=True,
            timeout=2.5,
        )
        if res.returncode == 0:
            for line in (res.stdout or "").splitlines():
                cand = line.strip()
                if is_tailscale_ipv4(cand):
                    return cand
    except Exception:
        pass
    return ""


_VIRTUAL_IFACE_PREFIXES = (
    "lo",
    "docker",
    "veth",
    "br-",
    "virbr",
    "vmnet",
    "vboxnet",
    "tun",
    "tap",
    "wg",
    "zt",
    "tailscale",
    "cni",
    "flannel",
    "podman",
    "lxc",
    "lxd",
)


def _is_virtual_interface_name(ifname: str) -> bool:
    low = (ifname or "").strip().lower()
    if not low:
        return False
    return any(low.startswith(prefix) for prefix in _VIRTUAL_IFACE_PREFIXES)


def get_lan_ipv4_addresses() -> List[str]:
    ips: List[str] = []
    fallback_ips: List[str] = []
    default_ifaces: List[str] = []

    try:
        route_out = subprocess.check_output(["ip", "-4", "route", "show", "default"], text=True, timeout=1.0)
        for line in route_out.splitlines():
            m_dev = re.search(r"\bdev\s+(\S+)", line)
            if m_dev:
                dev = m_dev.group(1)
                if dev not in default_ifaces and not _is_virtual_interface_name(dev):
                    default_ifaces.append(dev)
    except Exception:
        pass

    try:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.settimeout(0.3)
        sock.connect(("10.255.255.255", 1))
        primary = sock.getsockname()[0]
        sock.close()
        if (
            primary
            and not primary.startswith("127.")
            and not primary.startswith("169.254.")
            and not is_tailscale_ipv4(primary)
        ):
            ips.append(primary)
    except Exception:
        pass

    try:
        out = subprocess.check_output(["ip", "-4", "-o", "addr", "show", "up"], text=True, timeout=1.5)
        default_candidates: List[str] = []
        physical_candidates: List[str] = []
        for line in out.splitlines():
            m = re.match(r"^\d+:\s+(\S+)\s+inet\s+(\d+\.\d+\.\d+\.\d+)/", line.strip())
            if not m:
                continue
            ifname = m.group(1).split("@", 1)[0]
            ip = m.group(2)
            if ip.startswith("127.") or ip.startswith("169.254.") or is_tailscale_ipv4(ip):
                continue
            if _is_virtual_interface_name(ifname):
                if ip not in fallback_ips:
                    fallback_ips.append(ip)
                continue
            if ifname in default_ifaces:
                if ip not in default_candidates:
                    default_candidates.append(ip)
            else:
                if ip not in physical_candidates:
                    physical_candidates.append(ip)
        for ip in default_candidates + physical_candidates:
            if ip not in ips:
                ips.append(ip)
    except Exception:
        pass

    if not ips and fallback_ips:
        ips.extend(fallback_ips)

    return ips or ["127.0.0.1"]


def _default_tls_paths(state_path: Optional[str]) -> Tuple[str, str]:
    base_dir = os.path.dirname(state_path) if state_path else os.path.join(
        os.environ.get("XDG_CONFIG_HOME", os.path.expanduser("~/.config")),
        "lootstream-host",
    )
    certs_dir = os.path.join(base_dir, "certs")
    return os.path.join(certs_dir, "lootstream-cert.pem"), os.path.join(certs_dir, "lootstream-key.pem")


def ensure_self_signed_tls_cert(
    state_path: Optional[str],
    cert_path: str = "",
    key_path: str = "",
    force_regenerate: bool = False,
) -> Tuple[bool, str, str, str]:
    default_cert, default_key = _default_tls_paths(state_path)
    out_cert = os.path.abspath(os.path.expanduser(cert_path.strip())) if cert_path.strip() else default_cert
    out_key = os.path.abspath(os.path.expanduser(key_path.strip())) if key_path.strip() else default_key

    if not force_regenerate and os.path.isfile(out_cert) and os.path.isfile(out_key):
        return True, out_cert, out_key, f"Using existing TLS certificate: {out_cert}"

    if not shutil.which("openssl"):
        return False, out_cert, out_key, "OpenSSL CLI (openssl) is not installed on this system. Provide custom cert/key PEM paths or install openssl."

    try:
        os.makedirs(os.path.dirname(out_cert), mode=0o700, exist_ok=True)
        os.makedirs(os.path.dirname(out_key), mode=0o700, exist_ok=True)
        lan_ips = get_lan_ipv4_addresses()
        ts_ip = get_tailscale_ipv4_address()
        hostname = socket.gethostname()
        san_entries = ["DNS:localhost", f"DNS:{hostname}", "IP:127.0.0.1", "IP:::1"]
        for ip in lan_ips + ([ts_ip] if ts_ip else []):
            entry = f"IP:{ip}"
            if entry not in san_entries:
                san_entries.append(entry)

        cfg_fd, cfg_path = tempfile.mkstemp(prefix="lootstream_openssl_", suffix=".cnf")
        try:
            with os.fdopen(cfg_fd, "w", encoding="utf-8") as cf:
                cf.write(
                    "[req]\n"
                    "default_bits = 2048\n"
                    "prompt = no\n"
                    "default_md = sha256\n"
                    "distinguished_name = dn\n"
                    "x509_extensions = v3_ext\n"
                    "[dn]\n"
                    f"CN = {hostname}\n"
                    "O = LootStream Host\n"
                    "[v3_ext]\n"
                    f"subjectAltName = {','.join(san_entries)}\n"
                    "basicConstraints = CA:FALSE\n"
                    "keyUsage = digitalSignature, keyEncipherment\n"
                    "extendedKeyUsage = serverAuth\n"
                )
            proc = subprocess.run(
                [
                    "openssl",
                    "req",
                    "-x509",
                    "-newkey",
                    "rsa:2048",
                    "-nodes",
                    "-days",
                    "825",
                    "-keyout",
                    out_key,
                    "-out",
                    out_cert,
                    "-config",
                    cfg_path,
                ],
                capture_output=True,
                text=True,
                timeout=30,
            )
            if proc.returncode != 0:
                err = (proc.stderr or proc.stdout or "openssl exited with error").strip()
                return False, out_cert, out_key, f"Failed generating TLS certificate: {err}"
        finally:
            try:
                os.remove(cfg_path)
            except OSError:
                pass

        _enforce_owner_only(out_key, is_dir=False)
        _enforce_owner_only(out_cert, is_dir=False)
        return True, out_cert, out_key, f"Generated self-signed HTTPS certificate ({out_cert})"
    except Exception as exc:
        return False, out_cert, out_key, f"TLS certificate generation failed: {exc}"


def probe_duration_ms(file_path: str) -> int:
    ffprobe = shutil.which("ffprobe")
    if not ffprobe:
        return 0
    try:
        out = subprocess.check_output(
            [
                ffprobe,
                "-v",
                "error",
                "-show_entries",
                "format=duration",
                "-of",
                "default=noprint_wrappers=1:nokey=1",
                file_path,
            ],
            stderr=subprocess.DEVNULL,
            text=True,
            timeout=2.5,
        ).strip()
        if out:
            return max(0, int(float(out) * 1000))
    except Exception:
        pass
    return 0


def find_local_artwork(file_path: str) -> Tuple[Optional[str], Optional[str]]:
    """Find matching poster/cover and backdrop artwork near a media file."""
    p = Path(file_path)
    parent = p.parent
    stem = p.stem
    poster_path: Optional[str] = None
    backdrop_path: Optional[str] = None

    poster_candidates = [
        f"{stem}.jpg",
        f"{stem}.png",
        f"{stem}-poster.jpg",
        f"{stem}-poster.png",
        "poster.jpg",
        "poster.png",
        "cover.jpg",
        "cover.png",
        "folder.jpg",
        "folder.png",
        "album.jpg",
        "front.jpg",
    ]
    backdrop_candidates = [
        f"{stem}-fanart.jpg",
        f"{stem}-backdrop.jpg",
        "backdrop.jpg",
        "backdrop.png",
        "fanart.jpg",
        "fanart.png",
    ]

    for name in poster_candidates:
        cand = parent / name
        if cand.is_file():
            poster_path = str(cand)
            break

    if not poster_path and parent.parent != parent:
        for name in ("poster.jpg", "poster.png", "cover.jpg", "folder.jpg"):
            cand = parent.parent / name
            if cand.is_file():
                poster_path = str(cand)
                break

    for name in backdrop_candidates:
        cand = parent / name
        if cand.is_file():
            backdrop_path = str(cand)
            break

    return poster_path, backdrop_path


def _enforce_owner_only(path: str, is_dir: bool = False) -> None:
    try:
        os.chmod(path, 0o700 if is_dir else 0o600)
    except OSError:
        pass


def _load_private_api_keys(state_path: Optional[str]) -> Tuple[str, str]:
    """Load TMDB_API_KEY / OMDB_API_KEY strictly from host runtime env or local 0600 secrets.env."""
    tmdb_key = (os.environ.get("TMDB_API_KEY") or "").strip()
    omdb_key = (os.environ.get("OMDB_API_KEY") or "").strip()

    candidates: List[str] = []
    if state_path:
        candidates.append(os.path.join(os.path.dirname(state_path), "secrets.env"))
    default_cfg = os.path.join(
        os.environ.get("XDG_CONFIG_HOME", os.path.expanduser("~/.config")),
        "lootstream-host",
        "secrets.env",
    )
    if default_cfg not in candidates:
        candidates.append(default_cfg)

    for spath in candidates:
        if not os.path.isfile(spath):
            continue
        _enforce_owner_only(spath, is_dir=False)
        try:
            with open(spath, "r", encoding="utf-8") as f:
                for raw in f:
                    line = raw.strip()
                    if not line or line.startswith("#") or "=" not in line:
                        continue
                    k, v = line.split("=", 1)
                    k = k.strip()
                    v = v.strip().strip('"').strip("'")
                    if not v or v.endswith("_DEFAULT_VALUE"):
                        continue
                    if k == "TMDB_API_KEY" and not tmdb_key:
                        tmdb_key = v
                    elif k == "OMDB_API_KEY" and not omdb_key:
                        omdb_key = v
        except OSError:
            pass

    if tmdb_key.endswith("_DEFAULT_VALUE"):
        tmdb_key = ""
    if omdb_key.endswith("_DEFAULT_VALUE"):
        omdb_key = ""
    return tmdb_key, omdb_key


def _secrets_file_path(state_path: Optional[str]) -> str:
    if state_path:
        return os.path.join(os.path.dirname(state_path), "secrets.env")
    return os.path.join(
        os.environ.get("XDG_CONFIG_HOME", os.path.expanduser("~/.config")),
        "lootstream-host",
        "secrets.env",
    )


def save_private_api_keys(
    state_path: Optional[str],
    tmdb_key: Optional[str] = None,
    omdb_key: Optional[str] = None,
) -> Tuple[bool, bool]:
    """Save TMDB_API_KEY / OMDB_API_KEY strictly into owner-only (0600) host secrets.env."""
    cur_tmdb, cur_omdb = _load_private_api_keys(state_path)
    next_tmdb = cur_tmdb if tmdb_key is None else tmdb_key.strip()
    next_omdb = cur_omdb if omdb_key is None else omdb_key.strip()

    spath = _secrets_file_path(state_path)
    sdir = os.path.dirname(spath)
    if sdir:
        os.makedirs(sdir, mode=0o700, exist_ok=True)
        _enforce_owner_only(sdir, is_dir=True)

    lines = [
        "# LootStream Host Private Metadata Keys (owner-only; never shared over LAN)",
        f"TMDB_API_KEY={next_tmdb}",
        f"OMDB_API_KEY={next_omdb}",
        "",
    ]
    with open(spath, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))
    _enforce_owner_only(spath, is_dir=False)
    if tmdb_key is not None:
        if next_tmdb:
            os.environ["TMDB_API_KEY"] = next_tmdb
        else:
            os.environ.pop("TMDB_API_KEY", None)
    if omdb_key is not None:
        if next_omdb:
            os.environ["OMDB_API_KEY"] = next_omdb
        else:
            os.environ.pop("OMDB_API_KEY", None)
    return bool(next_tmdb), bool(next_omdb)


_IMDB_ID_RE = re.compile(r"(?i)(?<![A-Za-z0-9])(tt\d{6,9})(?![A-Za-z0-9])")
_RELEASE_TAG_RE = re.compile(
    r"(?i)\b(2160p|1080p|1080i|720p|576p|480p|360p|4k|8k|uhd|fhd|hdr10\+?|hdr10plus|hdr|dovi|dv|hlg|sdr|bluray|blu-ray|bdrip|brrip|bdremux|web-dl|webdl|webrip|webhd|hdtv|pdtv|sdtv|dvdrip|dvdscr|dvd-r|dvdr|hdrip|hdcam|telesync|hdts|telecine|screener|workprint|remux|proper|repack|rerip|internal|extended|unrated|uncut|remastered|criterion|directors?\.?cut|x264|x265|h\.?264|h\.?265|hevc|av1|vp9|xvid|divx|mpeg2|aac2?|ac3|eac3|ddp5?|dd[25]|dts(?:-?hd)?|atmos|truehd|flac|opus|mp3|10bit|8bit|nf|amzn|dsnp|hmax|atvp|pcok|reenc|yify|yts|rarbg|ettv|eztv|galaxyrg|galaxytv|subsplease|horriblesubs|tigole|qxr|cmrg|ntb|flux|sparks|geckos|ion10|dual|multi|dubbed|subbed|korsub|readnfo|muxed|encoded|videoplayback)\b"
)
_SEASON_EP_RE = re.compile(
    r"(?i)(?:^|[\s._\-\[\(]|(?<=[a-z]))(?:S\d{1,2}[\s._-]*E\d{1,3}(?:[\s._-]*E\d{1,3})*|(?<![A-Za-z0-9])\d{1,2}x\d{1,3}|(?:Season|Series|Staffel|Temporada)[\s._-]*\d{1,2}(?:[\s._-]*(?:Episode|Ep\.?)[\s._-]*\d{1,3})?)(?![A-Za-z0-9]).*$"
)
_SEASON_EP_SEARCH_RE = re.compile(
    r"(?i)(?:^|[\s._\-\[\(]|(?<=[a-z]))S(\d{1,2})[\s._-]*E(\d{1,3})(?:[\s._-]*E\d{1,3})*(?![A-Za-z0-9])|(?<![A-Za-z0-9])(\d{1,2})[xX](\d{1,3})(?![A-Za-z0-9])"
)
_FOLDER_SEASON_EP_RE = re.compile(
    r"(?i)\b(?:Season|Series|Staffel|Temporada)[\s._-]*(\d{1,2})\b.*?\b(?:Episode|Ep\.?|E)?[\s._-]*(\d{1,3})\b"
)
_ANIME_GROUP_EP_RE = re.compile(
    r"^(?:\[[^\]]+\]\s*)+(.+?)\s+[-–—]\s+0*(\d{1,3})(?:v\d)?(?=\s*(?:\(|\[|\d{3,4}p|$))"
)
_STANDALONE_EP_RE = re.compile(r"(?i)\b(?:Episode|Ep\.?)[\s._-]*(\d{1,3})\b")
_SEASON_DIR_RE = re.compile(r"(?i)^(?:season|series|staffel|temporada|s)[\s._-]*0*(\d{1,2})$")
_GENERIC_MEDIA_DIRS = {
    "tv", "shows", "tv shows", "series", "anime", "movies", "movie", "films", "videos", "video",
    "downloads", "download", "media", "library", "files", "host", "stream", "storage"
}
_YEAR_RE = re.compile(r"(?:^|[\s._(\[-]|(?<=[A-Za-z]))((?:19|20)\d{2})(?=[\s._)\]-]|$)")
_BRACKET_YEAR_RE = re.compile(r"[\(\[]((?:19|20)\d{2})[\)\]]")
_SITE_DOMAIN_PREFIX_RE = re.compile(
    r"(?i)^(?:https?://)?(?:www\.)?[a-z0-9.-]+\.(?:com|org|net|to|tv|cc|io|me|gg|mx|sx|ws|info|club|live)\s*[-–—|_:]+\s*"
)
_CAMERA_PREFIX_RE = re.compile(
    r"(?i)^(?:VID|IMG|PXL|MOV|MVI|DSC|CLIP|REC|WA|V)[_-]?\d{6,8}(?:[_-]?\d{4,6})?[_-]*"
)
_LEADING_NOISE_RE = re.compile(
    r"(?i)^(?:copy\s+of|watch(?:\s+online)?|download|stream|new\s+folder)\s+(?=\S)"
)
_LEADING_INDEX_RE = re.compile(r"^(?:\[\d{1,3}\]|\d{1,2}[.)]|\d{1,2}\s+-\s+)\s*(?=\S)")
_LEADING_HASH_RE = re.compile(r"^(?:\[[A-Fa-f0-9]{6,10}\]\s*)+")
_TRAILING_HASH_RE = re.compile(r"(?:\s*\[[A-Fa-f0-9]{6,10}\])+$")
_ID_TAG_STRIP_RE = re.compile(
    r"(?i)(?:\{(?:imdb|tmdb|tvdb|edition)[^}]*\}|\[(?:imdb|tmdb|tvdb)[-_][^\]]*\]|(?:imdb|tmdb|tvdb)[-_]?\s*(?:tt)?\d{5,9}|\btt\d{6,9}\b)"
)
_MULTI_WORD_RELEASE_RE = re.compile(
    r"(?i)\b(?:director'?s?\s*cut|extended\s*(?:cut|edition)|special\s*edition|final\s*cut|theatrical\s*(?:cut|edition)|unrated\s*(?:cut|edition)|anniversary\s*edition|collector'?s?\s*edition|ultimate\s*edition|criterion\s*collection|dual\s*audio|dolby\s*(?:vision|atmos|digital)|web[\s.-]*dl|blu[\s.-]*ray|hdr10\s*plus|hd[\s.-]*rip|no\s*commentary)\b"
)
_PAREN_JUNK_RE = re.compile(
    r"(?i)\((?:[^)]*(?:\d{3,4}p|x26[45]|h\.?26[45]|hevc|av1|bluray|blu-ray|bdrip|brrip|web[- ]?dl|webrip|dvdrip|hdtv|remux|aac|ac3|eac3|dts|atmos|truehd|10bit|8bit|yify|yts|rarbg|dual|multi|dubbed|subbed|extended|unrated|uncut|remastered|repack|proper|cam|hdcam|ts|telesync|\b(?:19|20)\d{2}\b)[^)]*)\)"
)
_GAME_TAG_RE = re.compile(
    r"(?i)[\[(]game[\])]|\b(?:fitgirl|dodi|codex|rune|skidrow|plaza|elamigos|gog|steamrip|nsp|xci|walkthrough|longplay|playthrough)\b"
)
_KNOWN_SCENE_GROUPS = {
    "yify", "yts", "rarbg", "ettv", "eztv", "psa", "tigole", "qxr", "joy", "utr",
    "galaxyrg", "galaxytv", "sparks", "geckos", "ntb", "flux", "monolith", "fgt",
    "ion10", "evo", "vxt", "cmrg", "ethel", "syncopy", "kogi", "amiable", "subsplease",
    "horriblesubs", "erai", "judas", "ember", "dkb", "pahe", "tgx", "megusta",
    "killers", "fleet", "rovers", "blow", "dimension", "lol", "avs", "sva", "tb",
    "cakes", "ggez", "successfulcrab", "nogrp", "msd", "stuttershit"
}
_STRICT_RELEASE_TOKENS = {
    "2160p", "1080p", "1080i", "720p", "576p", "480p", "360p", "uhd", "fhd",
    "hdr10+", "hdr10plus", "hdr10", "hdr", "dovi", "dv", "hlg", "sdr",
    "bluray", "blu-ray", "bdrip", "brrip", "bdremux", "remux", "web-dl", "webdl",
    "webrip", "webhd", "hdtv", "pdtv", "sdtv", "dvdrip", "dvdscr", "dvd-r", "dvdr",
    "hdrip", "hdcam", "telesync", "hdts", "telecine", "screener", "workprint",
    "x264", "x265", "h264", "h265", "hevc", "av1", "vp9", "xvid", "divx", "mpeg2",
    "10bit", "8bit", "aac", "aac2", "ac3", "eac3", "ddp", "ddp5", "dd5", "dd2",
    "dts", "dtshd", "dts-hd", "atmos", "truehd", "flac", "opus", "mp3", "5.1", "7.1",
    "2.0", "6ch", "2ch", "proper", "repack", "rerip", "internal", "extended", "unrated",
    "uncut", "remastered", "criterion", "theatrical", "imax", "nf", "amzn", "dsnp",
    "hmax", "atvp", "pcok", "yify", "yts", "rarbg", "ettv", "eztv", "galaxyrg",
    "galaxytv", "subsplease", "horriblesubs", "tigole", "qxr", "cmrg", "ntb", "flux",
    "sparks", "geckos", "ion10", "dual", "multi", "dubbed", "subbed", "hc", "korsub",
    "readnfo", "sample", "trailer", "muxed", "reenc", "encoded", "videoplayback"
}
_LOOSE_NOISE_TOKENS = {
    "4k", "8k", "hd", "sd", "web", "cam", "ts", "tc", "r5", "scr", "retail", "real",
    "limited", "complete", "batch", "eng", "english", "spa", "spanish", "latino",
    "fre", "french", "ger", "german", "ita", "italian", "jpn", "japanese", "kor",
    "korean", "hin", "hindi", "rus", "russian", "ara", "por", "chi", "sub", "subs",
    "subtitles", "audio", "hulu", "cr", "bili", "copy", "final", "export", "render",
    "v2", "v3", "v4", "hq", "lq", "rip", "movie", "film", "video", "clip", "sync",
    "fixed", "plus", "edition", "version", "part"
}
_TECH_DIGIT_SKIP = {"x264", "x265", "h264", "h265", "ac3", "eac3", "av1", "vp9", "aac2", "ddp5", "hdr10"}


def _fold_accents(text: str) -> str:
    nfkd = unicodedata.normalize("NFD", str(text or ""))
    return "".join(ch for ch in nfkd if unicodedata.category(ch) != "Mn")


def _normalize_match_text(text: str) -> str:
    folded = _fold_accents(text).lower().replace("&", " and ")
    cleaned = re.sub(r"[^a-z0-9]+", " ", folded)
    return re.sub(r"\s+", " ", cleaned).strip()


def _split_camel_and_digits(text: str) -> str:
    out = re.sub(r"([a-z])([A-Z])", r"\1 \2", str(text or ""))
    out = re.sub(r"([A-Z]+)([A-Z][a-z])", r"\1 \2", out)
    out = re.sub(r"([A-Za-z])((?:19|20)\d{2})(?=$|\b|\s|[\(\[\.\-_])", r"\1 \2", out)
    out = re.sub(
        r"([A-Za-z]{2,})([0-9]{1,2})(?=$|\s|[\(\[\.\-_])",
        lambda m: m.group(0) if m.group(0).lower() in _TECH_DIGIT_SKIP else f"{m.group(1)} {m.group(2)}",
        out,
    )
    return out


def _clean_media_fragment_with_year(text: str, loose: bool = False) -> Tuple[str, Optional[int]]:
    work = str(text or "").strip()
    if not work:
        return "", None
    work = re.sub(
        r"(?i)\.(?:mkv|mp4|avi|mov|m4v|webm|wmv|flv|ts|m2ts|mpg|mpeg|vob|iso|ogv|3gp|mp3|flac|m4a|wav|aac|ogg)$",
        "",
        work,
    )

    for _ in range(3):
        prev = work
        work = _SITE_DOMAIN_PREFIX_RE.sub("", work)
        work = _LEADING_HASH_RE.sub("", work)
        work = _CAMERA_PREFIX_RE.sub("", work)
        work = _LEADING_NOISE_RE.sub("", work)
        work = _LEADING_INDEX_RE.sub("", work)
        work = work.strip()
        if work == prev:
            break

    # Extract year early before paren/token stripping
    extracted_year: Optional[int] = None
    m_br = _BRACKET_YEAR_RE.search(work)
    if m_br:
        extracted_year = int(m_br.group(1))
    else:
        for m_yr in _YEAR_RE.finditer(work):
            cand = int(m_yr.group(1))
            idx = m_yr.start(1)
            prefix = work[:idx].strip(" ._-[(")
            if prefix:
                extracted_year = cand

    work = _ID_TAG_STRIP_RE.sub(" ", work)
    work = _TRAILING_HASH_RE.sub("", work)
    work = re.sub(r"\[[^\]]*\]|\{[^}]*\}", " ", work)
    work = _MULTI_WORD_RELEASE_RE.sub(" ", work)
    work = re.sub(r"\([^)]*\)", " ", work) if loose else _PAREN_JUNK_RE.sub(" ", work)

    work = work.replace("_", " ").replace(".", " ")
    work = _split_camel_and_digits(work)

    # Strip trailing scene group like "-YIFY", "-RARBG", "-NTb"
    m_grp = re.match(r"^(.*?)\s*-\s*([A-Za-z0-9]{2,12})$", work.strip())
    if m_grp:
        tail = m_grp.group(2)
        if tail.lower() in _KNOWN_SCENE_GROUPS or (
            tail.isupper() and any(ch.isalpha() for ch in tail) and len(tail) <= 10
        ):
            work = m_grp.group(1)

    if extracted_year is None:
        for m_yr in _YEAR_RE.finditer(work):
            if work[: m_yr.start(1)].strip(" ._-"):
                extracted_year = int(m_yr.group(1))

    kept: List[str] = []
    for tok in work.split():
        norm = tok.strip(",;:!~|-_/")
        if not norm:
            continue
        low = norm.lower().lstrip("([{").rstrip(")]}")
        if low in _STRICT_RELEASE_TOKENS:
            continue
        if loose and low in _LOOSE_NOISE_TOKENS:
            continue
        if re.fullmatch(r"(?:19|20)\d{2}", low):
            if kept:
                continue
            kept.append(low)
            continue
        if re.fullmatch(r"\d{3,4}[pi]", low):
            continue
        if re.fullmatch(r"[hx]\.?26[45]", low):
            continue
        if extracted_year is not None and (low in _STRICT_RELEASE_TOKENS or (len(kept) >= 2 and low in _KNOWN_SCENE_GROUPS)):
            break
        kept.append(norm)

    cleaned = " ".join(kept)
    if loose:
        cleaned = re.sub(r"\([^)]*\)", " ", cleaned)
    cleaned = re.sub(r"\s+", " ", cleaned).strip(" -:|/,.")
    if len(cleaned) <= 1 and re.fullmatch(r"(?:19|20)\d{2}", text.strip()):
        cleaned = text.strip()
    return cleaned, extracted_year


def _clean_media_fragment(text: str) -> str:
    cleaned, _ = _clean_media_fragment_with_year(text, loose=False)
    return cleaned


def _build_query_candidates(
    raw_source: str,
    extracted_series: str = "",
    folder_fallback: str = "",
    clean_hint: str = "",
) -> List[str]:
    candidates: List[str] = []
    seen: set = set()

    def add_cand(val: str) -> None:
        v = re.sub(r"\s+", " ", (val or "").strip(" -:|/"))
        if not v or len(v) < 2:
            return
        key = v.lower()
        if key not in seen:
            seen.add(key)
            candidates.append(v)

    strict_clean, _ = _clean_media_fragment_with_year(raw_source, loose=False)
    loose_clean, _ = _clean_media_fragment_with_year(raw_source, loose=True)

    add_cand(strict_clean)
    add_cand(loose_clean)
    if clean_hint:
        add_cand(_clean_media_fragment(clean_hint))
    if extracted_series:
        add_cand(_clean_media_fragment(extracted_series))

    if "&" in strict_clean:
        add_cand(strict_clean.replace("&", " and "))
    elif re.search(r"(?i)\band\b", strict_clean):
        add_cand(re.sub(r"(?i)\band\b", "&", strict_clean))

    no_parens = re.sub(r"\([^)]*\)", " ", strict_clean)
    no_parens = re.sub(r"\s+", " ", no_parens).strip()
    add_cand(no_parens)

    punct_norm = re.sub(r"['’`]+", "", strict_clean)
    punct_norm = re.sub(r"[:;|/]+", " ", punct_norm)
    add_cand(punct_norm)

    if ":" in strict_clean:
        add_cand(strict_clean.split(":", 1)[0])
    if " - " in strict_clean:
        add_cand(strict_clean.split(" - ", 1)[0])

    if folder_fallback:
        add_cand(_clean_media_fragment(folder_fallback))

    words = [w for w in loose_clean.split() if w]
    if len(words) > 2:
        for drop in range(1, min(len(words) - 1, 4)):
            add_cand(" ".join(words[:-drop]))
    if len(words) >= 4:
        add_cand(" ".join(words[1:]))

    return candidates[:7]


def _score_imdb_match(
    candidate_label: str,
    candidate_qid: str,
    candidate_year: Optional[int],
    has_poster: bool,
    rank_idx: int,
    search_query: str,
    primary_query: str,
    req_kind: str,
    req_year: Optional[int],
) -> float:
    norm_label = _normalize_match_text(candidate_label)
    norm_search = _normalize_match_text(search_query)
    norm_primary = _normalize_match_text(primary_query)
    if not norm_label or (not norm_search and not norm_primary):
        return -1000.0

    label_compact = norm_label.replace(" ", "")
    search_compact = norm_search.replace(" ", "")
    primary_compact = norm_primary.replace(" ", "")

    label_tokens = set(norm_label.split())
    search_tokens = set(norm_search.split())
    primary_tokens = set(norm_primary.split())

    def token_overlap(qt: set, lt: set) -> float:
        if not qt or not lt:
            return 0.0
        inter = len(qt & lt)
        if inter == 0:
            return 0.0
        return (inter / len(qt)) * 0.65 + (inter / len(lt)) * 0.35

    if norm_label == norm_primary or (primary_compact and label_compact == primary_compact):
        title_score = 72.0
    elif norm_label == norm_search or (search_compact and label_compact == search_compact):
        title_score = 62.0
    elif (norm_primary and (norm_label.startswith(norm_primary) or norm_primary.startswith(norm_label))):
        title_score = 44.0
    elif (norm_search and (norm_label.startswith(norm_search) or norm_search.startswith(norm_label))):
        title_score = 38.0
    else:
        best_cov = max(token_overlap(primary_tokens, label_tokens), token_overlap(search_tokens, label_tokens))
        best_edit = max(
            difflib.SequenceMatcher(None, norm_primary, norm_label).ratio() if norm_primary else 0.0,
            difflib.SequenceMatcher(None, norm_search, norm_label).ratio() if norm_search else 0.0,
        )
        edit_bonus = best_edit * 36.0 if best_edit >= 0.72 else best_edit * 14.0
        title_score = max(best_cov * 48.0, edit_bonus) + min(best_cov * 14.0, edit_bonus * 0.4)

    if title_score < 16.0:
        return -100.0

    ql = str(candidate_qid or "").strip().lower()
    rk = (req_kind or "all").strip().lower()
    if rk in ("game", "videogame"):
        if "game" in ql:
            type_score = 48.0
        elif "tv" in ql:
            type_score = -18.0
        else:
            type_score = -8.0
    elif rk in ("tv", "series", "episode"):
        if ql in ("tvseries", "tvminiseries", "tv series", "tv mini series"):
            type_score = 42.0
        elif "tv" in ql:
            type_score = 24.0
        elif "game" in ql:
            type_score = -28.0
        else:
            type_score = -2.0
    else:
        if ql in ("movie", "tvmovie", "feature", "tv movie"):
            type_score = 34.0
        elif ql in ("short", "video"):
            type_score = 16.0
        elif "tv" in ql:
            type_score = 6.0
        elif "game" in ql:
            type_score = -24.0
        else:
            type_score = 4.0

    year_score = 0.0
    if req_year and candidate_year:
        diff = abs(int(req_year) - int(candidate_year))
        if diff == 0:
            year_score = 28.0
        elif diff == 1:
            year_score = 14.0
        elif diff == 2:
            year_score = 4.0
        else:
            year_score = -16.0

    poster_bonus = 8.0 if has_poster else 0.0
    return title_score + type_score + year_score + poster_bonus - (rank_idx * 0.45)


def _parse_episode_path_info(
    full_path: str,
    folder_root: str,
    stem: str,
    is_audio: bool,
) -> dict:
    clean_title_parsed, release_year = _clean_media_fragment_with_year(stem, loose=False)
    clean_stem = re.sub(r"[._]+", " ", stem).strip()

    # Inline IMDb ttID anywhere in filename or folder path
    m_imdb = _IMDB_ID_RE.search(stem) or _IMDB_ID_RE.search(full_path)
    detected_imdb = m_imdb.group(1).lower() if m_imdb else ""

    if is_audio:
        return {
            "mediaType": "AUDIO",
            "seriesName": None,
            "seasonNumber": None,
            "episodeNumber": None,
            "cleanTitle": clean_stem,
            "releaseYear": release_year,
            "imdbId": detected_imdb,
        }

    # Check explicit game folders or game release tags (excludes movie REPACKs)
    lower_parts = [p.lower() for p in Path(full_path).parts]
    if any(k in lower_parts for k in ("games", "game", "videogames", "video games", "gameplay", "roms")) or _GAME_TAG_RE.search(stem):
        title_clean = clean_title_parsed or _clean_media_fragment_with_year(stem, loose=True)[0] or clean_stem
        return {
            "mediaType": "GAME",
            "seriesName": None,
            "seasonNumber": None,
            "episodeNumber": None,
            "cleanTitle": title_clean,
            "releaseYear": release_year,
            "imdbId": detected_imdb,
        }

    # 1) Explicit SxxExx / BreakingBadS01E03 / 1x03 in filename
    m_se = re.match(r"^(.*?)(?:[.\s_\-\[\(]+|(?<=[a-z]))[Ss](\d{1,2})\s*[Ee](\d{1,3})(?:[\s._-]*[Ee]\d{1,3})*(?:[.\s_-]*(.*))?$", stem)
    if not m_se:
        m_se = re.match(r"^(.*?)[.\s_-]+(\d{1,2})[xX](\d{1,3})(?:[.\s_-]*(.*))?$", stem)
    if m_se:
        raw_series = _clean_media_fragment(m_se.group(1))
        season_num = int(m_se.group(2))
        episode_num = int(m_se.group(3))
        ep_rest = _clean_media_fragment(m_se.group(4) or "")
        if not raw_series:
            p = Path(full_path)
            parent_dir = p.parent.name
            if _SEASON_DIR_RE.match(parent_dir) and p.parent.parent != p.parent:
                raw_series = _clean_media_fragment(p.parent.parent.name)
            elif parent_dir.lower() not in _GENERIC_MEDIA_DIRS:
                raw_series = _clean_media_fragment(parent_dir)
        ep_title = ep_rest if ep_rest else f"Episode {episode_num}"
        return {
            "mediaType": "EPISODE",
            "seriesName": raw_series or clean_stem,
            "seasonNumber": season_num,
            "episodeNumber": episode_num,
            "cleanTitle": ep_title,
            "releaseYear": release_year,
            "imdbId": detected_imdb,
        }

    # 1b) Anime release style: "[SubsPlease] Show Title - 04 (1080p) [CRC].mkv"
    m_anime = _ANIME_GROUP_EP_RE.match(stem.strip())
    if m_anime:
        raw_series = _clean_media_fragment(m_anime.group(1))
        episode_num = int(m_anime.group(2))
        return {
            "mediaType": "EPISODE",
            "seriesName": raw_series or clean_stem,
            "seasonNumber": 1,
            "episodeNumber": episode_num,
            "cleanTitle": f"Episode {episode_num}",
            "releaseYear": release_year,
            "imdbId": detected_imdb,
        }

    # 1c) "Show Season 2 Episode 05" in filename
    m_fse = re.match(r"^(.*?)[\s._-]+(?:Season|Series|Staffel|Temporada)[\s._-]*(\d{1,2})[\s._-]+(?:Episode|Ep\.?|E)[\s._-]*(\d{1,3})(?:[\s._-]*(.*))?$", stem, re.IGNORECASE)
    if m_fse:
        raw_series = _clean_media_fragment(m_fse.group(1))
        season_num = int(m_fse.group(2))
        episode_num = int(m_fse.group(3))
        ep_rest = _clean_media_fragment(m_fse.group(4) or "")
        return {
            "mediaType": "EPISODE",
            "seriesName": raw_series or clean_stem,
            "seasonNumber": season_num,
            "episodeNumber": episode_num,
            "cleanTitle": ep_rest if ep_rest else f"Episode {episode_num}",
            "releaseYear": release_year,
            "imdbId": detected_imdb,
        }

    # 2) Folder-hierarchy Season folder: Show Name/Season 1/01 - Episode Name.mkv
    try:
        rel_parts = list(Path(full_path).relative_to(Path(folder_root)).parts)
    except Exception:
        rel_parts = list(Path(full_path).parts[-4:])

    for idx in range(len(rel_parts) - 2, -1, -1):
        folder_name = rel_parts[idx]
        m_dir = _SEASON_DIR_RE.match(folder_name.strip())
        if m_dir:
            season_num = int(m_dir.group(1))
            cand_series = ""
            if idx > 0:
                cand_series = _clean_media_fragment(rel_parts[idx - 1])
            elif len(Path(folder_root).parts) > 0:
                cand_series = _clean_media_fragment(Path(folder_root).name)
            if cand_series.lower() in _GENERIC_MEDIA_DIRS or not cand_series:
                cand_series = _clean_media_fragment(Path(full_path).parents[2].name) if len(Path(full_path).parents) > 2 else ""

            m_ep_num = re.match(r"^(?:[Ee](?:p(?:isode)?)?[\s._-]*)?0*(\d{1,3})(?:[\s._-]+(.*))?$", stem.strip())
            episode_num = int(m_ep_num.group(1)) if m_ep_num else None
            ep_rest = _clean_media_fragment(m_ep_num.group(2) if (m_ep_num and m_ep_num.group(2)) else "")
            if not ep_rest and episode_num is None:
                ep_rest = _clean_media_fragment(stem)
            ep_title = ep_rest if ep_rest else (f"Episode {episode_num}" if episode_num is not None else clean_stem)
            return {
                "mediaType": "EPISODE",
                "seriesName": cand_series or clean_stem,
                "seasonNumber": season_num,
                "episodeNumber": episode_num,
                "cleanTitle": ep_title,
                "releaseYear": release_year,
                "imdbId": detected_imdb,
            }

    # 3) Plain Series directory vs Movie
    if any(k in lower_parts for k in ("tv", "shows", "tv shows", "series", "anime")):
        media_type = "SERIES"
    else:
        media_type = "MOVIE"

    best_clean = clean_title_parsed or _clean_media_fragment_with_year(stem, loose=True)[0] or clean_stem
    # If filename itself became blank/junk (e.g. "videoplayback.mp4"), fall back to non-generic parent directory
    if (not clean_title_parsed and Path(full_path).parent.name.lower() not in _GENERIC_MEDIA_DIRS):
        parent_clean = _clean_media_fragment(Path(full_path).parent.name)
        if parent_clean:
            best_clean = parent_clean
            if release_year is None:
                _, p_yr = _clean_media_fragment_with_year(Path(full_path).parent.name, loose=False)
                release_year = p_yr

    return {
        "mediaType": media_type,
        "seriesName": None,
        "seasonNumber": None,
        "episodeNumber": None,
        "cleanTitle": best_clean,
        "releaseYear": release_year,
        "imdbId": detected_imdb,
    }


def _parse_media_query(entry: dict) -> Tuple[str, Optional[int], str]:
    mtype = str(entry.get("mediaType") or "MOVIE").upper()
    if mtype == "GAME":
        raw_g = str(entry.get("title") or "")
        work_g, yr_g = _clean_media_fragment_with_year(raw_g, loose=False)
        yr_final = entry.get("releaseYear") or yr_g
        return (work_g or raw_g.strip(), yr_final, "game")

    is_series = mtype in ("SERIES", "EPISODE") or bool(entry.get("seriesName"))
    raw = str(entry.get("seriesName") or "") if (mtype == "EPISODE" and entry.get("seriesName")) else str(entry.get("title") or "")
    if _SEASON_EP_RE.search(raw) or _SEASON_EP_RE.search(str(entry.get("title") or "")):
        is_series = True
    raw_before_ep = _SEASON_EP_RE.sub(" ", raw)
    work, parsed_yr = _clean_media_fragment_with_year(raw_before_ep, loose=False)
    if not work:
        work, loose_yr = _clean_media_fragment_with_year(raw_before_ep, loose=True)
        parsed_yr = parsed_yr or loose_yr
    yr = entry.get("releaseYear") or parsed_yr
    return (work or str(entry.get("seriesName") or entry.get("title") or "").strip(), yr, "tv" if is_series else "movie")


def _parse_semver_tuple(raw: str) -> Optional[Tuple[int, ...]]:
    text = (raw or "").strip()
    m = re.match(r"^[vV]?(\d+)\.(\d+)(?:\.(\d+))?", text)
    if not m:
        return None
    return (int(m.group(1)), int(m.group(2)), int(m.group(3) or 0))


def _parse_iso_utc_epoch(ts: str) -> float:
    text = (ts or "").strip()
    if not text:
        return 0.0
    try:
        if text.endswith("Z"):
            text = text[:-1] + "+00:00"
        return datetime.fromisoformat(text).astimezone(timezone.utc).timestamp()
    except Exception:
        return 0.0


def _detect_linux_install_kind() -> str:
    try:
        here = os.path.abspath(__file__)
        if here.startswith("/opt/lootstream-host"):
            res = subprocess.run(
                ["dpkg", "-s", "lootstream-host"],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                timeout=2,
            )
            if res.returncode == 0:
                return "deb"
    except Exception:
        pass
    return "run"


def _local_host_build_epoch() -> float:
    try:
        return os.path.getmtime(os.path.abspath(__file__))
    except Exception:
        return 0.0


def _http_get_json_safe(url: str) -> Optional[dict]:
    try:
        req = UrlRequest(url, headers={"User-Agent": f"LootStream-LinuxHost/{APP_VERSION}"})
        with urlopen(req, timeout=8) as resp:
            if getattr(resp, "status", 200) != 200:
                return None
            return json.loads(resp.read().decode("utf-8", errors="replace"))
    except Exception:
        return None


def _http_get_json_any_safe(url: str, extra_headers: Optional[Dict[str, str]] = None) -> Optional[object]:
    try:
        hdrs = {"User-Agent": f"LootStream-LinuxHost/{APP_VERSION}"}
        if extra_headers:
            hdrs.update(extra_headers)
        req = UrlRequest(url, headers=hdrs)
        with urlopen(req, timeout=10) as resp:
            if getattr(resp, "status", 200) != 200:
                return None
            return json.loads(resp.read().decode("utf-8", errors="replace"))
    except Exception:
        return None


def _http_get_text_safe(url: str, extra_headers: Optional[Dict[str, str]] = None) -> Optional[str]:
    try:
        hdrs = {
            "User-Agent": "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36",
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language": "en-US,en;q=0.9",
        }
        if extra_headers:
            hdrs.update(extra_headers)
        req = UrlRequest(url, headers=hdrs)
        with urlopen(req, timeout=10) as resp:
            if getattr(resp, "status", 200) != 200:
                return None
            return resp.read().decode("utf-8", errors="replace")
    except Exception:
        return None


_TRANSCODE_CAPS_LOCK = threading.Lock()
_TRANSCODE_CAPS_CACHE: Optional[dict] = None


def _normalize_transcode_vendor(raw: Optional[str]) -> str:
    val = str(raw or "").strip().lower()
    if val in ("intel", "qsv"):
        return "intel"
    if val in ("amd", "amf", "radeon"):
        return "amd"
    if val in ("sw", "software", "cpu"):
        return "software"
    if val in ("direct", "none", "off"):
        return "direct"
    return "auto"


def _normalize_transcode_codec(raw: Optional[str]) -> str:
    val = str(raw or "").strip().lower()
    if val in ("hevc", "h265", "x265"):
        return "hevc"
    if val in ("av1", "av01", "svtav1", "libsvtav1"):
        return "av1"
    return "h264"


def _normalize_idle_optimize_codec(raw: Optional[str]) -> str:
    val = str(raw or "").strip().lower()
    if val in ("av1", "av01", "svtav1", "libsvtav1"):
        return "av1"
    if val in ("hevc", "h265", "x265"):
        return "hevc"
    return "auto"


def _detect_linux_cpu_info() -> dict:
    model = ""
    flags: set = set()
    cores = os.cpu_count() or 1
    try:
        cpuinfo = Path("/proc/cpuinfo").read_text(encoding="utf-8", errors="ignore")
        for ln in cpuinfo.splitlines():
            low = ln.lower()
            if not model and (low.startswith("model name") or low.startswith("hardware")):
                parts = ln.split(":", 1)
                if len(parts) == 2 and parts[1].strip():
                    model = parts[1].strip()
            if not flags and (low.startswith("flags") or low.startswith("features")):
                parts = ln.split(":", 1)
                if len(parts) == 2:
                    flags = set(parts[1].strip().lower().split())
            if model and flags:
                break
    except Exception:
        pass
    if not model:
        try:
            import platform
            model = platform.processor() or platform.machine() or "CPU"
        except Exception:
            model = "CPU"
    return {
        "model": model,
        "cores": int(cores),
        "avx2": "avx2" in flags,
        "avx512": any(f.startswith("avx512") for f in flags),
    }


def _normalize_transcode_bitrate(raw: Optional[str]) -> str:
    val = re.sub(r"\s+", "", str(raw or "").strip())
    if re.match(r"^\d+(\.\d+)?[kKmM]$", val):
        return val
    if val.isdigit() and int(val) > 0:
        num = int(val)
        return f"{num}M" if num <= 60 else f"{num}k"
    return "8M"


def _scan_linux_drm_devices() -> Tuple[Optional[str], Optional[str], List[dict]]:
    intel_node: Optional[str] = None
    amd_node: Optional[str] = None
    devices: List[dict] = []
    lspci_lines: List[str] = []
    try:
        lspci_bin = shutil.which("lspci")
        if lspci_bin:
            out = subprocess.check_output([lspci_bin], stderr=subprocess.DEVNULL, timeout=3).decode("utf-8", errors="replace")
            for ln in out.splitlines():
                if any(tok in ln for tok in ("VGA", "Display", "3D")):
                    lspci_lines.append(ln.strip())
    except Exception:
        pass

    drm_root = Path("/sys/class/drm")
    if drm_root.is_dir():
        for entry in sorted(drm_root.iterdir()):
            if not entry.name.startswith("renderD"):
                continue
            dev_node = f"/dev/dri/{entry.name}"
            if not os.path.exists(dev_node):
                continue
            vendor_hex = ""
            try:
                vendor_hex = (entry / "device" / "vendor").read_text(encoding="utf-8", errors="ignore").strip().lower()
            except OSError:
                pass
            if vendor_hex == "0x8086":
                vendor = "intel"
                if intel_node is None:
                    intel_node = dev_node
                label = next((ln for ln in lspci_lines if "intel" in ln.lower()), "Intel GPU")
                devices.append({"vendor": "intel", "device": dev_node, "name": label})
            elif vendor_hex == "0x1002":
                vendor = "amd"
                if amd_node is None:
                    amd_node = dev_node
                label = next((ln for ln in lspci_lines if any(k in ln.lower() for k in ("amd", "ati", "radeon"))), "AMD Radeon GPU")
                devices.append({"vendor": "amd", "device": dev_node, "name": label})
    if not devices and lspci_lines:
        for ln in lspci_lines:
            low = ln.lower()
            if "intel" in low:
                devices.append({"vendor": "intel", "device": "", "name": ln})
            elif "amd" in low or "ati" in low or "radeon" in low:
                devices.append({"vendor": "amd", "device": "", "name": ln})
    return intel_node, amd_node, devices


def _probe_ffmpeg_encoder(ffmpeg_bin: str, args: List[str]) -> bool:
    try:
        proc = subprocess.run(
            [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-y"] + args + ["-f", "null", "-"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            timeout=6,
        )
        return proc.returncode == 0
    except Exception:
        return False


def detect_transcode_capabilities(force_refresh: bool = False) -> dict:
    global _TRANSCODE_CAPS_CACHE
    with _TRANSCODE_CAPS_LOCK:
        if _TRANSCODE_CAPS_CACHE is not None and not force_refresh:
            return dict(_TRANSCODE_CAPS_CACHE)

    ffmpeg_bin = shutil.which("ffmpeg")
    ffprobe_bin = shutil.which("ffprobe")
    intel_node, amd_node, gpu_devices = _scan_linux_drm_devices()
    cpu_info = _detect_linux_cpu_info()

    listed_encoders: set = set()
    if ffmpeg_bin:
        try:
            enc_out = subprocess.check_output(
                [ffmpeg_bin, "-hide_banner", "-encoders"],
                stderr=subprocess.DEVNULL,
                timeout=5,
            ).decode("utf-8", errors="replace")
            for ln in enc_out.splitlines():
                parts = ln.strip().split()
                if len(parts) >= 2 and parts[0].startswith("V"):
                    listed_encoders.add(parts[1].strip())
        except Exception:
            pass

    intel_qsv: List[str] = []
    intel_vaapi: List[str] = []
    amd_amf: List[str] = []
    amd_vaapi: List[str] = []
    software_encs: List[str] = []

    if ffmpeg_bin:
        # Probe Intel QSV
        if intel_node or any(d.get("vendor") == "intel" for d in gpu_devices):
            for enc in ("h264_qsv", "hevc_qsv", "av1_qsv"):
                if enc in listed_encoders:
                    qargs = ["-qsv_device", intel_node] if intel_node else []
                    qargs += ["-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-vf", "format=nv12", "-c:v", enc]
                    if _probe_ffmpeg_encoder(ffmpeg_bin, qargs):
                        intel_qsv.append(enc)
            if intel_node:
                for enc in ("h264_vaapi", "hevc_vaapi", "av1_vaapi"):
                    if enc in listed_encoders:
                        vargs = ["-vaapi_device", intel_node, "-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-vf", "format=nv12,hwupload", "-c:v", enc]
                        if _probe_ffmpeg_encoder(ffmpeg_bin, vargs):
                            intel_vaapi.append(enc)

        # Probe AMD AMF & VA-API
        if amd_node or any(d.get("vendor") == "amd" for d in gpu_devices):
            for enc in ("h264_amf", "hevc_amf", "av1_amf"):
                if enc in listed_encoders:
                    aargs = ["-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-vf", "format=nv12", "-c:v", enc]
                    if _probe_ffmpeg_encoder(ffmpeg_bin, aargs):
                        amd_amf.append(enc)
            if amd_node:
                for enc in ("h264_vaapi", "hevc_vaapi", "av1_vaapi"):
                    if enc in listed_encoders:
                        vargs = ["-vaapi_device", amd_node, "-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-vf", "format=nv12,hwupload", "-c:v", enc]
                        if _probe_ffmpeg_encoder(ffmpeg_bin, vargs):
                            amd_vaapi.append(enc)

        if "libx264" in listed_encoders:
            software_encs.append("libx264")
        for enc in ("libx265", "libsvtav1", "librav1e", "libaom-av1"):
            if enc in listed_encoders:
                sargs = ["-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-pix_fmt", "yuv420p", "-c:v", enc]
                if _probe_ffmpeg_encoder(ffmpeg_bin, sargs):
                    software_encs.append(enc)

    intel_encoders = intel_qsv + intel_vaapi
    amd_encoders = amd_amf + amd_vaapi
    intel_avail = len(intel_encoders) > 0
    amd_avail = len(amd_encoders) > 0

    hevc_hw = [e for e in (intel_qsv + amd_amf + intel_vaapi + amd_vaapi) if e.startswith("hevc_")]
    av1_hw = [e for e in (intel_qsv + amd_amf + intel_vaapi + amd_vaapi) if e.startswith("av1_")]
    hevc_sw = [e for e in software_encs if e == "libx265"]
    av1_sw = [e for e in software_encs if e in ("libsvtav1", "librav1e", "libaom-av1")]
    hevc_all = list(dict.fromkeys(hevc_hw + hevc_sw))
    av1_all = list(dict.fromkeys(av1_hw + av1_sw))

    supports_hevc = bool(ffmpeg_bin and ffprobe_bin and hevc_all)
    supports_av1 = bool(ffmpeg_bin and ffprobe_bin and av1_all)
    efficiency_supported = supports_hevc or supports_av1
    if not ffmpeg_bin or not ffprobe_bin:
        efficiency_disabled_reason = "FFmpeg and FFprobe must both be installed to safely convert H.264 files."
    elif not efficiency_supported:
        efficiency_disabled_reason = "No working HEVC (x265/QSV/AMF/VAAPI) or AV1 (SVT-AV1/QSV/AMF/VAAPI) encoders were detected on this CPU/GPU."
    else:
        efficiency_disabled_reason = ""

    if intel_qsv:
        default_backend = f"Intel QSV ({intel_qsv[0]})"
    elif intel_vaapi:
        default_backend = f"Intel VA-API ({intel_vaapi[0]})"
    elif amd_amf:
        default_backend = f"AMD AMF ({amd_amf[0]})"
    elif amd_vaapi:
        default_backend = f"AMD VA-API ({amd_vaapi[0]})"
    elif software_encs:
        default_backend = f"Software CPU ({software_encs[0]})"
    else:
        default_backend = "Unavailable (FFmpeg missing)"

    snap = {
        "ffmpegAvailable": ffmpeg_bin is not None,
        "ffprobeAvailable": ffprobe_bin is not None,
        "ffmpegPath": ffmpeg_bin or "",
        "ffprobePath": ffprobe_bin or "",
        "cpuModel": cpu_info["model"],
        "cpuCores": cpu_info["cores"],
        "cpuAvx2": cpu_info["avx2"],
        "intelAvailable": intel_avail,
        "amdAvailable": amd_avail,
        "intelNode": intel_node or "",
        "amdNode": amd_node or "",
        "intelQsvEncoders": intel_qsv,
        "intelVaapiEncoders": intel_vaapi,
        "intelEncoders": intel_encoders,
        "amdAmfEncoders": amd_amf,
        "amdVaapiEncoders": amd_vaapi,
        "amdEncoders": amd_encoders,
        "softwareEncoders": software_encs,
        "hevcEncoders": hevc_all,
        "av1Encoders": av1_all,
        "supportsHevc": supports_hevc,
        "supportsAv1": supports_av1,
        "supportsHevcHw": len(hevc_hw) > 0,
        "supportsAv1Hw": len(av1_hw) > 0,
        "efficiencySupported": efficiency_supported,
        "efficiencyDisabledReason": efficiency_disabled_reason,
        "gpuDevices": gpu_devices,
        "activeBackendLabel": default_backend,
    }
    with _TRANSCODE_CAPS_LOCK:
        _TRANSCODE_CAPS_CACHE = dict(snap)
    return snap


def build_transcode_candidates(
    caps: dict,
    mode: str,
    codec: str,
    max_height: int,
    bitrate: str,
    hw_decode: bool,
    preferred_vendor: str,
    input_path: str,
    start_sec: float,
    fmt: str,
) -> List[Tuple[str, List[str]]]:
    norm_mode = (mode or "auto").strip().lower()
    norm_codec = _normalize_transcode_codec(codec)
    eff_bitrate = _normalize_transcode_bitrate(bitrate)
    h_int = int(max_height) if max_height and int(max_height) >= 240 else 0
    scale_expr = f"scale=-2:min({h_int}\\,ih)" if h_int > 0 else "scale=trunc(iw/2)*2:trunc(ih/2)*2"

    intel_node = str(caps.get("intelNode") or "")
    amd_node = str(caps.get("amdNode") or "")
    intel_qsv = list(caps.get("intelQsvEncoders") or [])
    intel_vaapi = list(caps.get("intelVaapiEncoders") or [])
    amd_amf = list(caps.get("amdAmfEncoders") or [])
    amd_vaapi = list(caps.get("amdVaapiEncoders") or [])
    sw_encs = list(caps.get("softwareEncoders") or [])

    def _pick(enc_list: List[str], prefix: str, fallback: str = "") -> str:
        if norm_codec == "av1" and f"av1_{prefix}" in enc_list:
            return f"av1_{prefix}"
        if norm_codec == "hevc" and f"hevc_{prefix}" in enc_list:
            return f"hevc_{prefix}"
        if f"h264_{prefix}" in enc_list:
            return f"h264_{prefix}"
        return enc_list[0] if enc_list else fallback

    qsv_enc = _pick(intel_qsv, "qsv")
    intel_va_enc = _pick(intel_vaapi, "vaapi")
    amf_enc = _pick(amd_amf, "amf")
    amd_va_enc = _pick(amd_vaapi, "vaapi")
    if norm_codec == "av1":
        sw_enc = next((e for e in ("libsvtav1", "librav1e", "libaom-av1") if e in sw_encs), "libx264")
    elif norm_codec == "hevc" and "libx265" in sw_encs:
        sw_enc = "libx265"
    else:
        sw_enc = "libx264"

    order: List[str] = []
    if norm_mode == "intel":
        order = ["intel_qsv", "intel_vaapi", "sw"]
    elif norm_mode == "qsv":
        order = ["intel_qsv", "sw"]
    elif norm_mode == "amd":
        order = ["amd_amf", "amd_vaapi", "sw"]
    elif norm_mode == "amf":
        order = ["amd_amf", "sw"]
    elif norm_mode == "vaapi":
        order = ["intel_vaapi", "amd_vaapi", "sw"]
    elif norm_mode in ("software", "sw", "cpu"):
        order = ["sw"]
    else:
        if preferred_vendor == "intel":
            order = ["intel_qsv", "intel_vaapi", "amd_amf", "amd_vaapi", "sw"]
        elif preferred_vendor == "amd":
            order = ["amd_amf", "amd_vaapi", "intel_qsv", "intel_vaapi", "sw"]
        elif preferred_vendor == "software":
            order = ["sw"]
        else:
            order = ["intel_qsv", "amd_amf", "intel_vaapi", "amd_vaapi", "sw"]

    common_out = [
        "-map", "0:v:0",
        "-map", "0:a:0?",
        "-sn",
        "-c:a", "aac",
        "-ac", "2",
        "-b:a", "192k",
    ]
    if fmt == "ts":
        mux_out = ["-f", "mpegts", "pipe:1"]
    else:
        mux_out = ["-f", "mp4", "-movflags", "frag_keyframe+empty_moov+default_base_moof", "pipe:1"]

    seek_args = ["-ss", f"{start_sec:.3f}"] if start_sec and start_sec > 0.1 else []

    candidates: List[Tuple[str, List[str]]] = []
    for backend in order:
        if backend == "intel_qsv" and qsv_enc:
            pre = []
            if hw_decode:
                pre += ["-hwaccel", "qsv"] if not intel_node else ["-qsv_device", intel_node, "-hwaccel", "auto"]
            elif intel_node:
                pre += ["-qsv_device", intel_node]
            cmd = (
                pre
                + seek_args
                + ["-i", input_path, "-vf", f"{scale_expr},format=nv12", "-c:v", qsv_enc, "-preset", "veryfast", "-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-bufsize", eff_bitrate, "-g", "48"]
                + common_out
                + mux_out
            )
            candidates.append((f"Intel QSV ({qsv_enc})", cmd))
        elif backend == "intel_vaapi" and intel_va_enc and intel_node:
            pre = ["-vaapi_device", intel_node]
            if hw_decode:
                pre += ["-hwaccel", "vaapi", "-hwaccel_device", intel_node]
            cmd = (
                pre
                + seek_args
                + ["-i", input_path, "-vf", f"{scale_expr},format=nv12,hwupload", "-c:v", intel_va_enc, "-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-g", "48"]
                + common_out
                + mux_out
            )
            candidates.append((f"Intel VA-API ({intel_va_enc})", cmd))
        elif backend == "amd_amf" and amf_enc:
            pre = ["-hwaccel", "auto"] if hw_decode else []
            cmd = (
                pre
                + seek_args
                + ["-i", input_path, "-vf", f"{scale_expr},format=nv12", "-c:v", amf_enc, "-usage", "transcoding", "-quality", "balanced", "-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-g", "48"]
                + common_out
                + mux_out
            )
            candidates.append((f"AMD AMF ({amf_enc})", cmd))
        elif backend == "amd_vaapi" and amd_va_enc and amd_node:
            pre = ["-vaapi_device", amd_node]
            if hw_decode:
                pre += ["-hwaccel", "vaapi", "-hwaccel_device", amd_node]
            cmd = (
                pre
                + seek_args
                + ["-i", input_path, "-vf", f"{scale_expr},format=nv12,hwupload", "-c:v", amd_va_enc, "-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-g", "48"]
                + common_out
                + mux_out
            )
            candidates.append((f"AMD VA-API ({amd_va_enc})", cmd))
        elif backend == "sw":
            sw_opts = ["-preset", "8"] if sw_enc == "libsvtav1" else (["-cpu-used", "6"] if sw_enc == "libaom-av1" else (["-speed", "8"] if sw_enc == "librav1e" else ["-preset", "veryfast"]))
            cmd = (
                seek_args
                + ["-i", input_path, "-vf", f"{scale_expr},format=yuv420p", "-c:v", sw_enc]
                + sw_opts
                + ["-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-bufsize", eff_bitrate, "-g", "48"]
                + common_out
                + mux_out
            )
            candidates.append((f"Software ({sw_enc})", cmd))

    return candidates



class LinuxHostStore:
    def __init__(
        self,
        folders: List[str],
        server_name: str,
        pin: str = "",
        port: int = 8765,
        state_path: Optional[str] = None,
        enable_ffprobe: bool = True,
    ):
        self.lock = threading.RLock()
        self.state_path = state_path
        self.server_id = secrets.token_hex(6)
        self.server_name = server_name
        self.pin = pin.strip()
        self.port = port
        self.enable_ffprobe = enable_ffprobe
        self.folders: List[str] = []
        self.tokens: set = set()
        self.progress: Dict[str, dict] = {}
        self.paired_devices: List[dict] = []
        self.activity_log: List[str] = []
        self.catalog: List[dict] = []
        self.by_id: Dict[str, dict] = {}
        self.duration_cache: Dict[str, int] = {}
        self.metadata_cache: Dict[str, Optional[dict]] = {}
        self.season_episodes_cache: Dict[str, Dict[int, dict]] = {}
        self._season_fetch_locks: Dict[str, threading.Lock] = {}
        self.metadata_by_id: Dict[str, dict] = {}
        self.profiles: List[dict] = []
        self.active_profile_id: str = ""
        self.profile_setup_completed: bool = False
        self.watch_events: List[dict] = []
        self._enrich_thread: Optional[threading.Thread] = None
        self.quick_code: str = f"{secrets.randbelow(1000000):06d}"

        self.use_https: bool = False
        self.https_active: bool = False
        self.https_cert_path: str = ""
        self.https_key_path: str = ""
        self.https_last_error: str = ""
        self.udp_discovery_enabled: bool = True
        self.auto_web_fallback: bool = True
        self.prefer_web_player: bool = True
        self.retroarch_path: str = ""
        self.retroarch_cores_dir: str = ""
        self.prefer_native_retroarch: bool = False
        self.remote_access_tailscale_enabled: bool = False
        self.tailscale_installed: bool = False
        self.tailscale_logged_in: bool = False
        self.tailscale_ipv4: str = ""
        self.tailscale_auth_url: str = ""
        self.tailscale_status_message: str = "Remote access off"
        self._tailscale_lock = threading.Lock()
        self.transcode_vendor: str = "auto"
        self.transcode_codec: str = "h264"
        self.transcode_max_height: int = 1080
        self.transcode_bitrate: str = "8M"
        self.transcode_hw_decode: bool = True
        self.idle_optimize_enabled: bool = False
        self.idle_optimize_codec: str = "auto"
        self.idle_optimize_allow_cpu: bool = True
        self.idle_optimize_converted_count: int = 0
        self.idle_optimize_saved_bytes: int = 0
        self._active_streams: int = 0
        self._last_stream_ended_at: float = 0.0
        self._stream_activity_lock = threading.Lock()
        self._idle_opt_wake = threading.Event()
        self._idle_opt_stop = threading.Event()
        self._idle_opt_skip: Dict[str, str] = {}
        self._idle_opt_thread: Optional[threading.Thread] = None
        self._idle_opt_status: dict = {
            "state": "disabled",
            "currentItemId": "",
            "currentItemTitle": "",
            "currentFile": "",
            "resolvedCodec": "",
            "resolvedEncoder": "",
            "progressPct": 0,
            "processedCount": 0,
            "h264QueuedCount": 0,
            "lastMessage": "Idle optimization is turned off.",
            "lastError": "",
        }

        self.auto_check_updates: bool = True
        self.last_update_check_at: int = 0
        self.installed_update_stamp: str = ""
        self.dismissed_update_stamp: str = ""
        self.update_state: dict = {
            "status": "idle",
            "currentVersion": APP_VERSION,
            "installKind": _detect_linux_install_kind(),
            "repo": DEFAULT_GITHUB_REPO,
            "autoCheckUpdates": True,
            "updateAvailable": False,
            "latestTag": "",
            "releaseName": "",
            "releaseNotes": "",
            "releaseUrl": f"https://github.com/{DEFAULT_GITHUB_REPO}/releases",
            "assetName": "",
            "assetUrl": "",
            "assetSize": 0,
            "publishedAt": "",
            "releaseStamp": "",
            "dismissed": False,
            "lastCheckedAt": 0,
            "message": "",
            "error": "",
        }
        self._update_lock = threading.Lock()
        self._relaunch_callback = None
        self._close_window_callback = None
        self.tv_game_sessions = RemoteTvGameSessionManager()
        self.netplay = NetplayRoomManager()
        self.dvr = DvrManager(
            save_callback=self._save_state,
            log_callback=self.log_event,
            on_recording_completed=self._on_dvr_recording_completed,
        )
        self.usb_tuner = UsbCoaxTunerManager(
            storage_root_fn=lambda: self.dvr.dvr_dir,
            save_callback=self._save_state,
            log_callback=self.log_event,
        )
        self.peers = UnifiedPeerManager(
            self_server_id_fn=lambda: self.server_id,
            self_server_name_fn=lambda: self.server_name,
            self_port_fn=lambda: self.port,
            self_scheme_fn=self.active_scheme,
            save_callback=self._save_state,
            log_callback=self.log_event,
        )

        if self.state_path and os.path.isfile(self.state_path):
            _enforce_owner_only(os.path.dirname(self.state_path), is_dir=True)
            _enforce_owner_only(self.state_path, is_dir=False)
            self._load_state()
            self.update_state["autoCheckUpdates"] = self.auto_check_updates
            self.update_state["lastCheckedAt"] = self.last_update_check_at

        self._ensure_profiles_initialized()

        for f in folders:
            abs_f = os.path.abspath(os.path.expanduser(f))
            if os.path.isdir(abs_f) and abs_f not in self.folders:
                self.folders.append(abs_f)

        self.scan_library()
        if self.remote_access_tailscale_enabled:
            threading.Thread(target=lambda: self.detect_tailscale_status(trigger_up=False), daemon=True).start()

    def _on_dvr_recording_completed(self, rec: dict) -> None:
        try:
            dvr_dir = self.dvr.dvr_dir
            if self.dvr.dvr_auto_index and dvr_dir and os.path.isdir(dvr_dir):
                with self.lock:
                    if dvr_dir not in self.folders:
                        self.folders.append(dvr_dir)
                        self._save_state()
                self.scan_library()
        except Exception:
            pass

    def active_scheme(self) -> str:
        return "https" if self.https_active else "http"

    def resolve_tls_paths(self) -> Tuple[str, str]:
        default_cert, default_key = _default_tls_paths(self.state_path)
        c = os.path.abspath(os.path.expanduser(self.https_cert_path.strip())) if self.https_cert_path.strip() else default_cert
        k = os.path.abspath(os.path.expanduser(self.https_key_path.strip())) if self.https_key_path.strip() else default_key
        return c, k

    def log_event(self, message: str) -> None:
        stamp = time.strftime("%H:%M:%S")
        with self.lock:
            self.activity_log.append(f"[{stamp}] {message}")
            if len(self.activity_log) > 120:
                self.activity_log = self.activity_log[-120:]

    def _load_state(self) -> None:
        try:
            with open(self.state_path, "r", encoding="utf-8") as f:
                data = json.load(f)
            if data.get("serverId"):
                self.server_id = str(data["serverId"])
            if data.get("serverName"):
                self.server_name = str(data["serverName"])
            if "pin" in data:
                self.pin = str(data.get("pin") or "").strip()
            if isinstance(data.get("folders"), list):
                self.folders = [
                    os.path.abspath(x)
                    for x in data["folders"]
                    if isinstance(x, str) and os.path.isdir(x)
                ]
            self.tokens = set(data.get("tokens", []))
            self.progress = dict(data.get("progress", {}))
            self.paired_devices = list(data.get("pairedDevices", []))
            self.duration_cache = dict(data.get("durationCache", {}))
            raw_meta = data.get("metadataById")
            if isinstance(raw_meta, dict):
                self.metadata_by_id = {
                    str(k): dict(v) for k, v in raw_meta.items() if isinstance(v, dict)
                }
            raw_profiles = data.get("profiles")
            if isinstance(raw_profiles, list):
                cleaned_profiles = []
                for idx, p in enumerate(raw_profiles):
                    if not isinstance(p, dict):
                        continue
                    pid = str(p.get("id") or "").strip() or uuid.uuid4().hex[:10]
                    pname = str(p.get("name") or "").strip() or f"Profile {idx + 1}"
                    pcolor = str(p.get("avatarColorHex") or "").strip() or PROFILE_AVATAR_PALETTE[idx % len(PROFILE_AVATAR_PALETTE)]
                    cleaned_profiles.append({
                        "id": pid,
                        "name": pname[:32],
                        "maxRating": normalize_profile_max_rating(p.get("maxRating"), default="NC-17"),
                        "avatarColorHex": pcolor,
                        "isDefault": bool(p.get("isDefault", idx == 0)),
                        "createdAt": int(p.get("createdAt") or int(time.time() * 1000)),
                        "updatedAt": int(p.get("updatedAt") or int(time.time() * 1000)),
                    })
                self.profiles = cleaned_profiles
            self.active_profile_id = str(data.get("activeProfileId") or "").strip()
            self.profile_setup_completed = bool(data.get("profileSetupCompleted", False))
            raw_watch_events = data.get("watchEvents")
            if isinstance(raw_watch_events, list):
                cleaned_events = []
                for ev in raw_watch_events[-4000:]:
                    if isinstance(ev, dict) and int(ev.get("watchedMs") or 0) > 0:
                        cleaned_events.append(dict(ev))
                self.watch_events = cleaned_events
            if "autoCheckUpdates" in data:
                self.auto_check_updates = bool(data.get("autoCheckUpdates", True))
            self.last_update_check_at = int(data.get("lastUpdateCheckAt") or 0)
            self.installed_update_stamp = str(data.get("installedUpdateStamp") or "")
            self.dismissed_update_stamp = str(data.get("dismissedUpdateStamp") or "")
            if isinstance(data.get("port"), int) and 1024 <= data["port"] <= 65535:
                self.port = int(data["port"])
            if "useHttps" in data:
                self.use_https = bool(data.get("useHttps", False))
            self.https_cert_path = str(data.get("httpsCertPath") or "").strip()
            self.https_key_path = str(data.get("httpsKeyPath") or "").strip()
            if "udpDiscoveryEnabled" in data:
                self.udp_discovery_enabled = bool(data.get("udpDiscoveryEnabled", True))
            if "autoWebFallback" in data:
                self.auto_web_fallback = bool(data.get("autoWebFallback", True))
            if "preferWebPlayer" in data:
                self.prefer_web_player = bool(data.get("preferWebPlayer", True))
            self.retroarch_path = str(data.get("retroarchPath") or "").strip()
            self.retroarch_cores_dir = str(data.get("retroarchCoresDir") or "").strip()
            if "preferNativeRetroArch" in data:
                self.prefer_native_retroarch = bool(data.get("preferNativeRetroArch", False))
            if "remoteAccessTailscaleEnabled" in data:
                self.remote_access_tailscale_enabled = bool(data.get("remoteAccessTailscaleEnabled", False))
            if "transcodeVendor" in data:
                self.transcode_vendor = _normalize_transcode_vendor(data.get("transcodeVendor"))
            if "transcodeCodec" in data:
                self.transcode_codec = _normalize_transcode_codec(data.get("transcodeCodec"))
            if "transcodeMaxHeight" in data:
                try:
                    self.transcode_max_height = int(data.get("transcodeMaxHeight") or 0)
                except Exception:
                    pass
            if "transcodeBitrate" in data:
                self.transcode_bitrate = _normalize_transcode_bitrate(data.get("transcodeBitrate"))
            if "transcodeHwDecode" in data:
                self.transcode_hw_decode = bool(data.get("transcodeHwDecode", True))
            if "idleOptimizeEnabled" in data:
                self.idle_optimize_enabled = bool(data.get("idleOptimizeEnabled", False))
            if "idleOptimizeCodec" in data:
                self.idle_optimize_codec = _normalize_idle_optimize_codec(data.get("idleOptimizeCodec"))
            if "idleOptimizeAllowCpu" in data:
                self.idle_optimize_allow_cpu = bool(data.get("idleOptimizeAllowCpu", True))
            if "idleOptimizeConvertedCount" in data:
                try:
                    self.idle_optimize_converted_count = max(0, int(data.get("idleOptimizeConvertedCount") or 0))
                except Exception:
                    pass
            if "idleOptimizeSavedBytes" in data:
                try:
                    self.idle_optimize_saved_bytes = max(0, int(data.get("idleOptimizeSavedBytes") or 0))
                except Exception:
                    pass
            self.dvr.load_state(data)
            self.usb_tuner.load_state(data)
            self.peers.load_state(data)
        except Exception:
            pass

    def _save_state(self) -> None:
        if not self.state_path:
            return
        try:
            parent_dir = os.path.dirname(self.state_path)
            if parent_dir:
                os.makedirs(parent_dir, mode=0o700, exist_ok=True)
                _enforce_owner_only(parent_dir, is_dir=True)
            with open(self.state_path, "w", encoding="utf-8") as f:
                json.dump(
                    {
                        "serverId": self.server_id,
                        "serverName": self.server_name,
                        "port": self.port,
                        "pin": self.pin,
                        "useHttps": self.use_https,
                        "httpsCertPath": self.https_cert_path,
                        "httpsKeyPath": self.https_key_path,
                        "udpDiscoveryEnabled": self.udp_discovery_enabled,
                        "autoWebFallback": self.auto_web_fallback,
                        "preferWebPlayer": self.prefer_web_player,
                        "retroarchPath": self.retroarch_path,
                        "retroarchCoresDir": self.retroarch_cores_dir,
                        "preferNativeRetroArch": self.prefer_native_retroarch,
                        "remoteAccessTailscaleEnabled": self.remote_access_tailscale_enabled,
                        "transcodeVendor": self.transcode_vendor,
                        "transcodeCodec": self.transcode_codec,
                        "transcodeMaxHeight": self.transcode_max_height,
                        "transcodeBitrate": self.transcode_bitrate,
                        "transcodeHwDecode": self.transcode_hw_decode,
                        "idleOptimizeEnabled": self.idle_optimize_enabled,
                        "idleOptimizeCodec": self.idle_optimize_codec,
                        "idleOptimizeAllowCpu": self.idle_optimize_allow_cpu,
                        "idleOptimizeConvertedCount": self.idle_optimize_converted_count,
                        "idleOptimizeSavedBytes": self.idle_optimize_saved_bytes,
                        "folders": self.folders,
                        "tokens": sorted(self.tokens),
                        "progress": self.progress,
                        "pairedDevices": self.paired_devices[-25:],
                        "durationCache": self.duration_cache,
                        "metadataById": self.metadata_by_id,
                        "profiles": self.profiles,
                        "activeProfileId": self.active_profile_id,
                        "profileSetupCompleted": self.profile_setup_completed,
                        "watchEvents": self.watch_events[-4000:],
                        "autoCheckUpdates": self.auto_check_updates,
                        "lastUpdateCheckAt": self.last_update_check_at,
                        "installedUpdateStamp": self.installed_update_stamp,
                        "dismissedUpdateStamp": self.dismissed_update_stamp,
                        **self.dvr.export_state(),
                        **self.usb_tuner.export_state(),
                        **self.peers.export_state(),
                    },
                    f,
                    indent=2,
                )
            _enforce_owner_only(self.state_path, is_dir=False)
        except Exception:
            pass

    def begin_stream(self) -> None:
        with self._stream_activity_lock:
            self._active_streams += 1
        self._idle_opt_wake.set()

    def end_stream(self) -> None:
        with self._stream_activity_lock:
            self._active_streams = max(0, self._active_streams - 1)
            self._last_stream_ended_at = time.monotonic()

    def is_stream_busy(self, cooldown_sec: float = 25.0) -> Tuple[bool, int, int]:
        with self._stream_activity_lock:
            active = self._active_streams
            last_end = self._last_stream_ended_at
        if active > 0:
            return True, active, int(cooldown_sec)
        if last_end > 0 and cooldown_sec > 0:
            elapsed = time.monotonic() - last_end
            if elapsed < cooldown_sec:
                return True, 0, max(1, int(cooldown_sec - elapsed + 0.99))
        return False, 0, 0

    def resolve_idle_optimize_encoder(
        self,
        caps: dict,
        target_codec: Optional[str] = None,
        allow_cpu: Optional[bool] = None,
    ) -> Tuple[str, str, str]:
        if not caps.get("ffmpegAvailable") or not caps.get("ffprobeAvailable"):
            return "", "", ""
        t_codec = _normalize_idle_optimize_codec(target_codec if target_codec is not None else self.idle_optimize_codec)
        use_cpu = self.idle_optimize_allow_cpu if allow_cpu is None else bool(allow_cpu)

        intel_qsv = list(caps.get("intelQsvEncoders") or [])
        intel_va = list(caps.get("intelVaapiEncoders") or [])
        amd_amf = list(caps.get("amdAmfEncoders") or [])
        amd_va = list(caps.get("amdVaapiEncoders") or [])
        sw_encs = list(caps.get("softwareEncoders") or [])

        av1_hw = []
        for enc in intel_qsv + amd_amf + intel_va + amd_va:
            if enc.startswith("av1_") and enc not in av1_hw:
                av1_hw.append(enc)
        hevc_hw = []
        for enc in intel_qsv + amd_amf + intel_va + amd_va:
            if enc.startswith("hevc_") and enc not in hevc_hw:
                hevc_hw.append(enc)
        av1_sw = [e for e in ("libsvtav1", "librav1e", "libaom-av1") if e in sw_encs]
        hevc_sw = [e for e in ("libx265",) if e in sw_encs]

        candidates: List[Tuple[str, str, str]] = []
        if t_codec == "av1":
            for e in av1_hw:
                candidates.append(("av1", e, "GPU"))
            if use_cpu:
                for e in av1_sw:
                    candidates.append(("av1", e, "CPU"))
        elif t_codec == "hevc":
            for e in hevc_hw:
                candidates.append(("hevc", e, "GPU"))
            if use_cpu:
                for e in hevc_sw:
                    candidates.append(("hevc", e, "CPU"))
        else:
            for e in av1_hw:
                candidates.append(("av1", e, "GPU"))
            for e in hevc_hw:
                candidates.append(("hevc", e, "GPU"))
            if use_cpu:
                if "libsvtav1" in av1_sw:
                    candidates.append(("av1", "libsvtav1", "CPU"))
                for e in hevc_sw:
                    candidates.append(("hevc", e, "CPU"))
                for e in av1_sw:
                    if e != "libsvtav1":
                        candidates.append(("av1", e, "CPU"))
        return candidates[0] if candidates else ("", "", "")

    def get_idle_optimize_status(self, caps: Optional[dict] = None) -> dict:
        c = caps or detect_transcode_capabilities(force_refresh=False)
        busy, active_streams, cooldown_rem = self.is_stream_busy(cooldown_sec=25.0)
        with self.lock:
            enabled = self.idle_optimize_enabled
            target_codec = self.idle_optimize_codec
            allow_cpu = self.idle_optimize_allow_cpu
            converted = self.idle_optimize_converted_count
            saved_bytes = self.idle_optimize_saved_bytes
            status_copy = dict(self._idle_opt_status)
        r_codec, r_enc, r_kind = self.resolve_idle_optimize_encoder(c, target_codec=target_codec, allow_cpu=allow_cpu)
        supported = bool(c.get("efficiencySupported"))
        usable_for_choice = bool(r_enc)
        if not supported:
            eff_state = "unsupported"
        elif not enabled:
            eff_state = "disabled"
        elif not usable_for_choice:
            eff_state = "unsupported"
        elif status_copy.get("state") in ("transcoding", "scanning", "streaming_paused", "cooldown", "idle_complete"):
            eff_state = status_copy["state"]
        elif active_streams > 0:
            eff_state = "streaming_paused"
        elif busy:
            eff_state = "cooldown"
        else:
            eff_state = status_copy.get("state") or "idle"

        return {
            "enabled": bool(enabled and supported),
            "configuredEnabled": bool(enabled),
            "targetCodec": target_codec,
            "allowCpu": bool(allow_cpu),
            "supported": supported,
            "usableForSelection": usable_for_choice,
            "disabledReason": c.get("efficiencyDisabledReason") or ("" if usable_for_choice else "No matching encoder for selected codec/CPU-fallback setting."),
            "supportsHevc": bool(c.get("supportsHevc")),
            "supportsAv1": bool(c.get("supportsAv1")),
            "resolvedCodec": r_codec or status_copy.get("resolvedCodec") or "",
            "resolvedEncoder": r_enc or status_copy.get("resolvedEncoder") or "",
            "resolvedKind": r_kind,
            "state": eff_state,
            "activeStreams": active_streams,
            "cooldownRemainingSec": cooldown_rem if busy and active_streams == 0 else 0,
            "currentItemId": status_copy.get("currentItemId") or "",
            "currentItemTitle": status_copy.get("currentItemTitle") or "",
            "currentFile": status_copy.get("currentFile") or "",
            "progressPct": int(status_copy.get("progressPct") or 0),
            "processedCount": int(status_copy.get("processedCount") or 0),
            "h264QueuedCount": int(status_copy.get("h264QueuedCount") or 0),
            "convertedCount": int(converted),
            "savedBytes": int(saved_bytes),
            "lastMessage": status_copy.get("lastMessage") or "",
            "lastError": status_copy.get("lastError") or "",
        }

    def start_idle_optimizer(self) -> None:
        if self._idle_opt_thread is not None and self._idle_opt_thread.is_alive():
            return
        self._idle_opt_stop.clear()
        t = threading.Thread(target=self._run_idle_optimizer_loop, daemon=True, name="lootstream-idle-opt")
        self._idle_opt_thread = t
        t.start()

    def stop_idle_optimizer(self) -> None:
        self._idle_opt_stop.set()
        self._idle_opt_wake.set()

    def wake_idle_optimizer(self, clear_skip: bool = False) -> None:
        if clear_skip:
            with self.lock:
                self._idle_opt_skip.clear()
        self._idle_opt_wake.set()

    def _probe_media_streams(self, ffprobe_bin: str, file_path: str) -> Optional[dict]:
        try:
            raw = subprocess.check_output(
                [
                    ffprobe_bin,
                    "-v", "error",
                    "-show_entries", "format=duration:stream=index,codec_type,codec_name",
                    "-of", "json",
                    file_path,
                ],
                stderr=subprocess.DEVNULL,
                text=True,
                timeout=8.0,
            )
            parsed = json.loads(raw or "{}")
            streams = parsed.get("streams") or []
            fmt_info = parsed.get("format") or {}
            video_codec = ""
            audio_codecs: List[str] = []
            sub_codecs: List[str] = []
            for st in streams:
                stype = str(st.get("codec_type") or "").lower()
                cname = str(st.get("codec_name") or "").lower()
                if stype == "video" and not video_codec:
                    video_codec = cname
                elif stype == "audio":
                    audio_codecs.append(cname)
                elif stype == "subtitle":
                    sub_codecs.append(cname)
            dur_s = 0.0
            try:
                dur_s = float(fmt_info.get("duration") or 0.0)
            except Exception:
                dur_s = 0.0
            return {
                "videoCodec": video_codec,
                "durationSec": dur_s,
                "audioCodecs": audio_codecs,
                "subtitleCodecs": sub_codecs,
            }
        except Exception:
            return None

    def _migrate_item_references(self, old_id: str, new_id: str) -> None:
        if not old_id or not new_id or old_id == new_id:
            return
        with self.lock:
            if old_id in self.progress and new_id not in self.progress:
                self.progress[new_id] = self.progress.pop(old_id)
            if old_id in self.metadata_by_id and new_id not in self.metadata_by_id:
                self.metadata_by_id[new_id] = self.metadata_by_id.pop(old_id)

    def _run_idle_optimizer_loop(self) -> None:
        while not self._idle_opt_stop.is_set():
            try:
                self._idle_opt_wake.clear()
                caps = detect_transcode_capabilities(force_refresh=False)
                with self.lock:
                    enabled = self.idle_optimize_enabled
                    target_codec = self.idle_optimize_codec
                    allow_cpu = self.idle_optimize_allow_cpu
                if not enabled or not caps.get("efficiencySupported"):
                    with self.lock:
                        self._idle_opt_status.update({
                            "state": "unsupported" if not caps.get("efficiencySupported") else "disabled",
                            "currentItemId": "",
                            "currentItemTitle": "",
                            "currentFile": "",
                            "progressPct": 0,
                            "lastMessage": (
                                caps.get("efficiencyDisabledReason")
                                if not caps.get("efficiencySupported")
                                else "Idle optimization is turned off."
                            ),
                        })
                    self._idle_opt_wake.wait(timeout=15.0)
                    continue

                r_codec, r_enc, r_kind = self.resolve_idle_optimize_encoder(caps, target_codec=target_codec, allow_cpu=allow_cpu)
                if not r_enc:
                    with self.lock:
                        self._idle_opt_status.update({
                            "state": "unsupported",
                            "currentItemId": "",
                            "currentItemTitle": "",
                            "currentFile": "",
                            "progressPct": 0,
                            "lastMessage": "No supported encoder available for selected codec/CPU settings.",
                        })
                    self._idle_opt_wake.wait(timeout=15.0)
                    continue

                busy, active_streams, cooldown_rem = self.is_stream_busy(cooldown_sec=25.0)
                if busy:
                    with self.lock:
                        self._idle_opt_status.update({
                            "state": "streaming_paused" if active_streams > 0 else "cooldown",
                            "currentItemId": "",
                            "currentItemTitle": "",
                            "currentFile": "",
                            "progressPct": 0,
                            "lastMessage": (
                                f"Paused while {active_streams} stream(s) are active."
                                if active_streams > 0
                                else f"Waiting {cooldown_rem}s cooldown after stream ended..."
                            ),
                        })
                    self._idle_opt_wake.wait(timeout=min(5.0, max(1.5, float(cooldown_rem))))
                    continue

                ffprobe_bin = caps.get("ffprobePath") or ""
                ffmpeg_bin = caps.get("ffmpegPath") or ""
                if not ffprobe_bin or not ffmpeg_bin:
                    self._idle_opt_wake.wait(timeout=15.0)
                    continue

                with self.lock:
                    self._idle_opt_status.update({
                        "state": "scanning",
                        "resolvedCodec": r_codec,
                        "resolvedEncoder": r_enc,
                        "progressPct": 0,
                        "lastMessage": "Scanning library for H.264 videos...",
                    })
                    catalog_snap = [dict(e) for e in self.catalog]
                    skip_snap = dict(self._idle_opt_skip)

                candidates = [
                    e for e in catalog_snap
                    if str(e.get("mediaType") or "").upper() not in ("AUDIO", "GAME")
                    and Path(str(e.get("filePath") or "")).suffix.lower() in VIDEO_EXTS
                ]

                chosen_entry: Optional[dict] = None
                chosen_probe: Optional[dict] = None
                h264_queued = 0
                checked = 0

                for entry in candidates:
                    if self._idle_opt_stop.is_set():
                        break
                    with self.lock:
                        if not self.idle_optimize_enabled:
                            break
                    b_now, _, _ = self.is_stream_busy(cooldown_sec=25.0)
                    if b_now:
                        break
                    fpath = str(entry.get("filePath") or "")
                    if not fpath or not os.path.isfile(fpath):
                        continue
                    try:
                        st = os.stat(fpath)
                    except OSError:
                        continue
                    sig = f"{fpath}:{int(st.st_mtime)}:{st.st_size}:{r_codec}"
                    if sig in skip_snap:
                        continue
                    checked += 1
                    pinfo = self._probe_media_streams(ffprobe_bin, fpath)
                    if not pinfo:
                        continue
                    vcodec = str(pinfo.get("videoCodec") or "").lower()
                    if vcodec in ("h264", "avc", "avc1"):
                        h264_queued += 1
                        if chosen_entry is None:
                            chosen_entry = entry
                            chosen_probe = pinfo
                            chosen_probe["sig"] = sig
                            chosen_probe["origSize"] = st.st_size

                if self._idle_opt_stop.is_set():
                    break
                b_after, _, _ = self.is_stream_busy(cooldown_sec=25.0)
                if b_after or not self.idle_optimize_enabled:
                    continue

                if chosen_entry is None or chosen_probe is None:
                    with self.lock:
                        self._idle_opt_status.update({
                            "state": "idle_complete",
                            "currentItemId": "",
                            "currentItemTitle": "",
                            "currentFile": "",
                            "progressPct": 0,
                            "processedCount": checked,
                            "h264QueuedCount": 0,
                            "lastMessage": "All eligible videos are already optimized (HEVC/AV1) or skipped.",
                        })
                    self._idle_opt_wake.wait(timeout=30.0)
                    continue

                src_path = str(chosen_entry["filePath"])
                src_p = Path(src_path)
                orig_ext = src_p.suffix.lower()
                audio_codecs = list(chosen_probe.get("audioCodecs") or [])
                sub_codecs = list(chosen_probe.get("subtitleCodecs") or [])
                mp4_audio_ok = all(ac in ("aac", "mp3", "ac3", "eac3", "flac", "opus", "alac", "mp2", "") for ac in audio_codecs)
                mp4_subs_ok = all(sc in ("mov_text", "tx3g", "") for sc in sub_codecs)
                if orig_ext in (".mp4", ".m4v", ".mov") and mp4_audio_ok and (not sub_codecs or mp4_subs_ok):
                    out_ext = ".mp4"
                else:
                    out_ext = ".mkv"

                tmp_path = str(src_p.parent / f".{src_p.stem}.lootstream_opt.tmp{out_ext}")
                final_path = src_path if out_ext == orig_ext else str(src_p.with_suffix(out_ext))

                pre_args: List[str] = []
                vf_args: List[str] = []
                enc_args: List[str] = []
                intel_node = str(caps.get("intelNode") or "")
                amd_node = str(caps.get("amdNode") or "")

                if r_enc.endswith("_qsv"):
                    if intel_node:
                        pre_args = ["-qsv_device", intel_node]
                    vf_args = ["-vf", "format=nv12"]
                    qual = "27" if r_codec == "av1" else "23"
                    enc_args = ["-c:v", r_enc, "-preset", "medium", "-global_quality", qual]
                elif r_enc.endswith("_vaapi"):
                    vnode = intel_node or amd_node
                    if vnode:
                        pre_args = ["-vaapi_device", vnode]
                    vf_args = ["-vf", "format=nv12,hwupload"]
                    qp = "28" if r_codec == "av1" else "23"
                    enc_args = ["-c:v", r_enc, "-qp", qp]
                elif r_enc.endswith("_amf"):
                    vf_args = ["-vf", "format=nv12"]
                    qp_i, qp_p = ("26", "28") if r_codec == "av1" else ("22", "24")
                    enc_args = ["-c:v", r_enc, "-quality", "balanced", "-rc", "cqp", "-qp_i", qp_i, "-qp_p", qp_p]
                elif r_enc == "libsvtav1":
                    vf_args = ["-pix_fmt", "yuv420p"]
                    enc_args = ["-c:v", "libsvtav1", "-preset", "6", "-crf", "30"]
                elif r_enc == "librav1e":
                    vf_args = ["-pix_fmt", "yuv420p"]
                    enc_args = ["-c:v", "librav1e", "-speed", "6", "-qp", "100"]
                elif r_enc == "libaom-av1":
                    vf_args = ["-pix_fmt", "yuv420p"]
                    enc_args = ["-c:v", "libaom-av1", "-cpu-used", "6", "-crf", "32", "-b:v", "0"]
                else:
                    vf_args = ["-pix_fmt", "yuv420p"]
                    enc_args = ["-c:v", "libx265", "-preset", "medium", "-crf", "22"]

                if out_ext == ".mp4":
                    tag_args = ["-tag:v", "hvc1"] if r_codec == "hevc" else []
                    map_args = ["-map", "0:v:0", "-map", "0:a?", "-c:a", "copy"]
                    if sub_codecs and mp4_subs_ok:
                        map_args += ["-map", "0:s?", "-c:s", "copy"]
                    else:
                        map_args += ["-sn"]
                    mux_args = tag_args + ["-movflags", "+faststart"]
                else:
                    map_args = ["-map", "0:v:0", "-map", "0:a?", "-map", "0:s?", "-c:a", "copy", "-c:s", "copy"]
                    mux_args = []

                cmd = (
                    [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-y", "-progress", "pipe:1", "-nostats"]
                    + pre_args
                    + ["-i", src_path]
                    + vf_args
                    + enc_args
                    + map_args
                    + mux_args
                    + [tmp_path]
                )

                dur_sec = float(chosen_probe.get("durationSec") or 0.0)
                with self.lock:
                    self._idle_opt_status.update({
                        "state": "transcoding",
                        "currentItemId": chosen_entry.get("id") or "",
                        "currentItemTitle": chosen_entry.get("title") or src_p.name,
                        "currentFile": src_p.name,
                        "resolvedCodec": r_codec,
                        "resolvedEncoder": r_enc,
                        "progressPct": 0,
                        "processedCount": checked,
                        "h264QueuedCount": h264_queued,
                        "lastMessage": f"Converting {chosen_entry.get('title') or src_p.name} ({r_enc})...",
                        "lastError": "",
                    })
                self.log_event(f"Idle optimizer started: {src_p.name} -> {r_codec.upper()} ({r_enc})")

                proc = None
                aborted_reason = ""
                try:
                    try:
                        if os.path.exists(tmp_path):
                            os.remove(tmp_path)
                    except OSError:
                        pass

                    proc = subprocess.Popen(
                        cmd,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.PIPE,
                        text=True,
                        bufsize=1,
                    )

                    def _progress_reader() -> None:
                        if not proc or not proc.stdout:
                            return
                        try:
                            for line in proc.stdout:
                                ln = line.strip()
                                if dur_sec > 0 and (ln.startswith("out_time_us=") or ln.startswith("out_time_ms=")):
                                    raw_val = ln.split("=", 1)[1].strip()
                                    try:
                                        us = float(raw_val)
                                        pct = max(0, min(99, int((us / 1_000_000.0) / dur_sec * 100.0)))
                                        with self.lock:
                                            self._idle_opt_status["progressPct"] = pct
                                    except Exception:
                                        pass
                        except Exception:
                            pass

                    reader_t = threading.Thread(target=_progress_reader, daemon=True)
                    reader_t.start()

                    while proc.poll() is None:
                        if self._idle_opt_stop.is_set():
                            aborted_reason = "Host shutting down."
                            break
                        with self.lock:
                            still_enabled = self.idle_optimize_enabled
                        if not still_enabled:
                            aborted_reason = "Idle optimizer was disabled."
                            break
                        b_live, a_cnt, _ = self.is_stream_busy(cooldown_sec=0.0)
                        if b_live and a_cnt > 0:
                            aborted_reason = "Paused because a client stream started."
                            break
                        time.sleep(0.25)

                    if aborted_reason:
                        try:
                            proc.terminate()
                            proc.wait(timeout=2.0)
                        except Exception:
                            try:
                                proc.kill()
                            except Exception:
                                pass
                        try:
                            if os.path.exists(tmp_path):
                                os.remove(tmp_path)
                        except OSError:
                            pass
                        with self.lock:
                            self._idle_opt_status.update({
                                "state": "streaming_paused" if "stream" in aborted_reason else "disabled",
                                "progressPct": 0,
                                "lastMessage": aborted_reason,
                            })
                        self.log_event(f"Idle optimizer aborted ({src_p.name}): {aborted_reason}")
                        continue

                    rc = proc.wait(timeout=5.0)
                    stderr_txt = ""
                    try:
                        if proc.stderr:
                            stderr_txt = (proc.stderr.read() or "").strip()
                    except Exception:
                        pass

                    if rc != 0 or not os.path.isfile(tmp_path):
                        try:
                            if os.path.exists(tmp_path):
                                os.remove(tmp_path)
                        except OSError:
                            pass
                        with self.lock:
                            self._idle_opt_skip[chosen_probe["sig"]] = "encode_failed"
                            self._idle_opt_status.update({
                                "state": "idle",
                                "progressPct": 0,
                                "lastError": stderr_txt[:240] or f"FFmpeg exited with code {rc}",
                                "lastMessage": f"Skipped {src_p.name} after encoder error.",
                            })
                        self.log_event(f"Idle optimizer failed on {src_p.name}: rc={rc}")
                        continue

                    new_size = os.path.getsize(tmp_path)
                    orig_size = int(chosen_probe["origSize"])
                    verify_probe = self._probe_media_streams(ffprobe_bin, tmp_path)
                    v_codec_out = str((verify_probe or {}).get("videoCodec") or "").lower()
                    out_dur = float((verify_probe or {}).get("durationSec") or 0.0)
                    expected_ok = v_codec_out in (("av1", "av01") if r_codec == "av1" else ("hevc", "h265"))
                    dur_ok = True
                    if dur_sec > 2.0 and out_dur > 0:
                        dur_ok = abs(out_dur - dur_sec) <= max(5.0, dur_sec * 0.06)

                    if not verify_probe or not expected_ok or not dur_ok or new_size < 4096:
                        try:
                            os.remove(tmp_path)
                        except OSError:
                            pass
                        with self.lock:
                            self._idle_opt_skip[chosen_probe["sig"]] = "verify_failed"
                            self._idle_opt_status.update({
                                "state": "idle",
                                "progressPct": 0,
                                "lastError": "Output failed ffprobe verification; kept original H.264 file.",
                                "lastMessage": f"Kept original {src_p.name} (verification failed).",
                            })
                        self.log_event(f"Idle optimizer discarded unverified output for {src_p.name}")
                        continue

                    if new_size >= orig_size:
                        try:
                            os.remove(tmp_path)
                        except OSError:
                            pass
                        with self.lock:
                            self._idle_opt_skip[chosen_probe["sig"]] = "not_smaller"
                            self._idle_opt_status.update({
                                "state": "idle",
                                "progressPct": 0,
                                "lastMessage": f"Skipped {src_p.name}: original H.264 was already smaller.",
                            })
                        self.log_event(f"Idle optimizer skipped {src_p.name}: output ({new_size}) >= original ({orig_size})")
                        continue

                    # Safe replacement
                    b_swap, a_swap, _ = self.is_stream_busy(cooldown_sec=0.0)
                    if b_swap and a_swap > 0:
                        try:
                            os.remove(tmp_path)
                        except OSError:
                            pass
                        with self.lock:
                            self._idle_opt_status.update({
                                "state": "streaming_paused",
                                "progressPct": 0,
                                "lastMessage": "Paused before replacing file because a stream started.",
                            })
                        continue

                    if final_path == src_path:
                        os.replace(tmp_path, final_path)
                    else:
                        new_id = hashlib.sha256(final_path.encode("utf-8")).hexdigest()[:16]
                        self._migrate_item_references(str(chosen_entry["id"]), new_id)
                        os.replace(tmp_path, final_path)
                        try:
                            os.remove(src_path)
                        except OSError:
                            pass

                    saved_delta = max(0, orig_size - new_size)
                    with self.lock:
                        self.idle_optimize_converted_count += 1
                        self.idle_optimize_saved_bytes += saved_delta
                        self._idle_opt_status.update({
                            "progressPct": 100,
                            "lastError": "",
                            "lastMessage": f"Optimized {src_p.name} -> {r_codec.upper()} (saved {saved_delta / (1024 * 1024):.1f} MB)",
                        })
                        self._save_state()
                    self.log_event(
                        f"Idle optimizer converted {src_p.name} -> {r_codec.upper()} ({r_enc}), saved {saved_delta / (1024 * 1024):.1f} MB"
                    )
                    self.scan_library()
                except Exception as exc:
                    try:
                        if proc is not None and proc.poll() is None:
                            proc.kill()
                    except Exception:
                        pass
                    try:
                        if os.path.exists(tmp_path):
                            os.remove(tmp_path)
                    except OSError:
                        pass
                    with self.lock:
                        if chosen_probe and "sig" in chosen_probe:
                            self._idle_opt_skip[chosen_probe["sig"]] = "exception"
                        self._idle_opt_status.update({
                            "state": "idle",
                            "progressPct": 0,
                            "lastError": str(exc)[:240],
                            "lastMessage": f"Optimizer error on {src_p.name}",
                        })
                    time.sleep(3.0)
            except Exception:
                time.sleep(5.0)

    def get_transcode_payload(self, refresh: bool = False) -> dict:
        caps = detect_transcode_capabilities(force_refresh=refresh)
        idle_info = self.get_idle_optimize_status(caps=caps)
        with self.lock:
            out = dict(caps)
            out["preferredVendor"] = self.transcode_vendor
            out["preferredCodec"] = self.transcode_codec
            out["defaultMaxHeight"] = self.transcode_max_height
            out["defaultBitrate"] = self.transcode_bitrate
            out["hwDecode"] = self.transcode_hw_decode
            out["idleOptimize"] = idle_info
        return out

    def _ensure_profiles_initialized(self) -> None:
        with self.lock:
            now_ms = int(time.time() * 1000)
            if not self.profiles:
                self.profiles = [
                    {
                        "id": "main",
                        "name": "Main",
                        "maxRating": "NC-17",
                        "avatarColorHex": PROFILE_AVATAR_PALETTE[0],
                        "isDefault": True,
                        "createdAt": now_ms,
                        "updatedAt": now_ms,
                    }
                ]
                self.active_profile_id = "main"
            else:
                if not any(p.get("isDefault") for p in self.profiles):
                    self.profiles[0]["isDefault"] = True
                if not any(p.get("id") == self.active_profile_id for p in self.profiles):
                    self.active_profile_id = self.profiles[0]["id"]

    def get_profiles_payload(self) -> dict:
        with self.lock:
            self._ensure_profiles_initialized()
            return {
                "profiles": [dict(p) for p in self.profiles],
                "activeProfileId": self.active_profile_id,
                "profileSetupCompleted": self.profile_setup_completed,
            }

    def get_active_profile(self) -> dict:
        with self.lock:
            self._ensure_profiles_initialized()
            for p in self.profiles:
                if p.get("id") == self.active_profile_id:
                    return dict(p)
            return dict(self.profiles[0])

    def create_profile(
        self,
        name: str,
        max_rating: str = "NC-17",
        avatar_color_hex: str = "",
        select: bool = True,
    ) -> Tuple[bool, dict]:
        clean_name = str(name or "").strip()[:32]
        if not clean_name:
            return False, {"ok": False, "error": "Profile name is required"}
        norm_rating = normalize_profile_max_rating(max_rating, default="NC-17")
        with self.lock:
            self._ensure_profiles_initialized()
            now_ms = int(time.time() * 1000)
            slug_base = re.sub(r"[^a-z0-9]+", "-", clean_name.lower()).strip("-") or "profile"
            pid = f"{slug_base[:16]}-{uuid.uuid4().hex[:6]}"
            color = str(avatar_color_hex or "").strip() or PROFILE_AVATAR_PALETTE[len(self.profiles) % len(PROFILE_AVATAR_PALETTE)]
            prof = {
                "id": pid,
                "name": clean_name,
                "maxRating": norm_rating,
                "avatarColorHex": color,
                "isDefault": False,
                "createdAt": now_ms,
                "updatedAt": now_ms,
            }
            self.profiles.append(prof)
            if select:
                self.active_profile_id = pid
            self.profile_setup_completed = True
            self._save_state()
            payload = {
                "ok": True,
                "profile": dict(prof),
                "profiles": [dict(p) for p in self.profiles],
                "activeProfileId": self.active_profile_id,
                "profileSetupCompleted": self.profile_setup_completed,
            }
        self.log_event(f"Created profile '{clean_name}' (max {norm_rating})")
        return True, payload

    def select_profile(self, profile_id: str) -> Tuple[bool, dict]:
        pid = str(profile_id or "").strip()
        with self.lock:
            self._ensure_profiles_initialized()
            match = next((p for p in self.profiles if p.get("id") == pid), None)
            if not match:
                return False, {"ok": False, "error": "Profile not found"}
            self.active_profile_id = pid
            self.profile_setup_completed = True
            self._save_state()
            payload = {
                "ok": True,
                "profile": dict(match),
                "profiles": [dict(p) for p in self.profiles],
                "activeProfileId": self.active_profile_id,
                "profileSetupCompleted": self.profile_setup_completed,
            }
        self.log_event(f"Switched active profile to '{match['name']}' (max {match['maxRating']})")
        return True, payload

    def update_profile(
        self,
        profile_id: str,
        name: Optional[str] = None,
        max_rating: Optional[str] = None,
        avatar_color_hex: Optional[str] = None,
        mark_setup_complete: bool = True,
    ) -> Tuple[bool, dict]:
        pid = str(profile_id or "").strip()
        with self.lock:
            self._ensure_profiles_initialized()
            match = next((p for p in self.profiles if p.get("id") == pid), None)
            if not match:
                return False, {"ok": False, "error": "Profile not found"}
            if name is not None:
                clean_name = str(name).strip()[:32]
                if not clean_name:
                    return False, {"ok": False, "error": "Profile name cannot be empty"}
                match["name"] = clean_name
            if max_rating is not None:
                match["maxRating"] = normalize_profile_max_rating(max_rating, default=match.get("maxRating", "NC-17"))
            if avatar_color_hex is not None and str(avatar_color_hex).strip():
                match["avatarColorHex"] = str(avatar_color_hex).strip()
            match["updatedAt"] = int(time.time() * 1000)
            if mark_setup_complete:
                self.profile_setup_completed = True
            self._save_state()
            payload = {
                "ok": True,
                "profile": dict(match),
                "profiles": [dict(p) for p in self.profiles],
                "activeProfileId": self.active_profile_id,
                "profileSetupCompleted": self.profile_setup_completed,
            }
        self.log_event(f"Updated profile '{match['name']}' (max {match['maxRating']})")
        return True, payload

    def delete_profile(self, profile_id: str) -> Tuple[bool, dict]:
        pid = str(profile_id or "").strip()
        with self.lock:
            self._ensure_profiles_initialized()
            if len(self.profiles) <= 1:
                return False, {"ok": False, "error": "At least one profile must remain on the host"}
            remaining = [p for p in self.profiles if p.get("id") != pid]
            if len(remaining) == len(self.profiles):
                return False, {"ok": False, "error": "Profile not found"}
            self.profiles = remaining
            if not any(p.get("isDefault") for p in self.profiles):
                self.profiles[0]["isDefault"] = True
            if self.active_profile_id == pid:
                self.active_profile_id = self.profiles[0]["id"]
            self._save_state()
            payload = {
                "ok": True,
                "profiles": [dict(p) for p in self.profiles],
                "activeProfileId": self.active_profile_id,
                "profileSetupCompleted": self.profile_setup_completed,
            }
        self.log_event(f"Deleted profile '{pid}'")
        return True, payload

    def record_watch_event(
        self,
        item_id: str,
        watched_delta_ms: int,
        profile_id: str = "",
        profile_name: str = "",
        hour_of_day: Optional[int] = None,
        day_of_week: Optional[int] = None,
        client_event_id: str = "",
        genres: Optional[List[str]] = None,
        title: str = "",
        media_type: str = "",
    ) -> None:
        delta = max(0, int(watched_delta_ms or 0))
        if delta <= 0:
            return
        with self.lock:
            self._ensure_profiles_initialized()
            now_dt = datetime.now()
            now_ms = int(time.time() * 1000)
            date_bucket = now_dt.strftime("%Y-%m-%d")
            eff_hour = int(hour_of_day) if hour_of_day is not None and 0 <= int(hour_of_day) <= 23 else now_dt.hour
            eff_dow = int(day_of_week) if day_of_week is not None and 0 <= int(day_of_week) <= 6 else ((now_dt.weekday() + 1) % 7)

            pid = str(profile_id or "").strip()
            pname = str(profile_name or "").strip()
            matched_prof = next((p for p in self.profiles if p.get("id") == pid), None) if pid else None
            if matched_prof is None:
                matched_prof = next((p for p in self.profiles if p.get("id") == self.active_profile_id), None) or self.profiles[0]
            if not pid:
                pid = str(matched_prof.get("id") or "main")
            if not pname:
                pname = str(matched_prof.get("name") or "Main")

            entry = self.by_id.get(item_id) or {}
            meta = self.metadata_by_id.get(item_id) or {}
            eff_title = str(title or "").strip() or str(meta.get("title") or entry.get("title") or "Untitled")
            eff_mtype = str(media_type or "").strip() or str(meta.get("mediaType") or entry.get("mediaType") or "VIDEO")
            eff_genres: List[str] = []
            if isinstance(genres, list):
                eff_genres = [str(g).strip() for g in genres if str(g).strip()]
            if not eff_genres:
                raw_meta_genres = meta.get("genres") or entry.get("genres") or []
                if isinstance(raw_meta_genres, list):
                    eff_genres = [str(g).strip() for g in raw_meta_genres if str(g).strip()]

            clean_client_id = str(client_event_id or "").strip()
            bucket_id = clean_client_id or f"evt_{pid}_{item_id}_{date_bucket}_{eff_dow}_{eff_hour}"

            existing = None
            for ev in reversed(self.watch_events):
                if clean_client_id and ev.get("clientEventId") == clean_client_id:
                    existing = ev
                    break
                if ev.get("id") == bucket_id:
                    existing = ev
                    break

            if existing is not None:
                existing["watchedMs"] = int(existing.get("watchedMs") or 0) + delta
                existing["timestampMs"] = now_ms
                existing["hourOfDay"] = eff_hour
                existing["dayOfWeek"] = eff_dow
                if eff_genres and not existing.get("genres"):
                    existing["genres"] = eff_genres
            else:
                self.watch_events.append(
                    {
                        "id": bucket_id,
                        "clientEventId": clean_client_id,
                        "profileId": pid,
                        "profileName": pname,
                        "itemId": item_id,
                        "title": eff_title,
                        "mediaType": eff_mtype,
                        "genres": eff_genres,
                        "watchedMs": delta,
                        "startedAtMs": max(0, now_ms - delta),
                        "timestampMs": now_ms,
                        "hourOfDay": eff_hour,
                        "dayOfWeek": eff_dow,
                    }
                )
                if len(self.watch_events) > 4000:
                    self.watch_events = self.watch_events[-4000:]

    def add_folder(self, folder_path: str) -> Tuple[bool, str]:
        expanded = os.path.abspath(os.path.expanduser(folder_path.strip()))
        if not os.path.isdir(expanded):
            return False, f"Directory does not exist: {expanded}"
        with self.lock:
            if expanded not in self.folders:
                self.folders.append(expanded)
            self._save_state()
        self.scan_library()
        self.log_event(f"Added media folder: {expanded}")
        return True, expanded

    def remove_folder(self, folder_path: str) -> None:
        expanded = os.path.abspath(os.path.expanduser(folder_path.strip()))
        with self.lock:
            self.folders = [f for f in self.folders if f != expanded]
            self._save_state()
        self.scan_library()
        self.log_event(f"Removed media folder: {expanded}")

    def update_config(
        self,
        server_name: Optional[str] = None,
        pin: Optional[str] = None,
        clear_pin: bool = False,
        port: Optional[int] = None,
        use_https: Optional[bool] = None,
        https_cert_path: Optional[str] = None,
        https_key_path: Optional[str] = None,
        udp_discovery_enabled: Optional[bool] = None,
        auto_web_fallback: Optional[bool] = None,
        prefer_web_player: Optional[bool] = None,
        auto_check_updates: Optional[bool] = None,
        retroarch_path: Optional[str] = None,
        retroarch_cores_dir: Optional[str] = None,
        prefer_native_retroarch: Optional[bool] = None,
        remote_access_tailscale_enabled: Optional[bool] = None,
        transcode_vendor: Optional[str] = None,
        transcode_codec: Optional[str] = None,
        transcode_max_height: Optional[int] = None,
        transcode_bitrate: Optional[str] = None,
        transcode_hw_decode: Optional[bool] = None,
        idle_optimize_enabled: Optional[bool] = None,
        idle_optimize_codec: Optional[str] = None,
        idle_optimize_allow_cpu: Optional[bool] = None,
    ) -> dict:
        restart_needed = False
        cert_msg = ""
        ts_turned_on = False
        wake_opt = False
        if idle_optimize_enabled is True:
            caps_chk = detect_transcode_capabilities(force_refresh=False)
            if not caps_chk.get("efficiencySupported"):
                return {
                    "ok": False,
                    "error": caps_chk.get("efficiencyDisabledReason") or "This PC does not support HEVC or AV1 encoding.",
                }
        with self.lock:
            if server_name is not None and server_name.strip():
                self.server_name = server_name.strip()
            if clear_pin:
                self.pin = ""
            elif pin is not None and pin.strip():
                self.pin = pin.strip()
            if port is not None and 1024 <= int(port) <= 65535 and int(port) != self.port:
                self.port = int(port)
                restart_needed = True
            if https_cert_path is not None:
                new_cp = str(https_cert_path).strip()
                if new_cp != self.https_cert_path:
                    self.https_cert_path = new_cp
                    if self.use_https:
                        restart_needed = True
            if https_key_path is not None:
                new_kp = str(https_key_path).strip()
                if new_kp != self.https_key_path:
                    self.https_key_path = new_kp
                    if self.use_https:
                        restart_needed = True
            if use_https is not None and bool(use_https) != self.use_https:
                self.use_https = bool(use_https)
                restart_needed = True
            if udp_discovery_enabled is not None:
                self.udp_discovery_enabled = bool(udp_discovery_enabled)
            if auto_web_fallback is not None:
                self.auto_web_fallback = bool(auto_web_fallback)
            if prefer_web_player is not None:
                self.prefer_web_player = bool(prefer_web_player)
            if auto_check_updates is not None:
                self.auto_check_updates = bool(auto_check_updates)
                self.update_state["autoCheckUpdates"] = self.auto_check_updates
            if retroarch_path is not None:
                self.retroarch_path = str(retroarch_path).strip()
            if retroarch_cores_dir is not None:
                self.retroarch_cores_dir = str(retroarch_cores_dir).strip()
            if prefer_native_retroarch is not None:
                self.prefer_native_retroarch = bool(prefer_native_retroarch)
            if remote_access_tailscale_enabled is not None:
                new_ts = bool(remote_access_tailscale_enabled)
                if new_ts and not self.remote_access_tailscale_enabled:
                    ts_turned_on = True
                self.remote_access_tailscale_enabled = new_ts
                if not new_ts:
                    self.tailscale_status_message = "Remote access off"
            if transcode_vendor is not None:
                self.transcode_vendor = _normalize_transcode_vendor(transcode_vendor)
            if transcode_codec is not None:
                self.transcode_codec = _normalize_transcode_codec(transcode_codec)
            if transcode_max_height is not None:
                try:
                    self.transcode_max_height = int(transcode_max_height)
                except Exception:
                    pass
            if transcode_bitrate is not None:
                self.transcode_bitrate = _normalize_transcode_bitrate(transcode_bitrate)
            if transcode_hw_decode is not None:
                self.transcode_hw_decode = bool(transcode_hw_decode)
            if idle_optimize_enabled is not None:
                self.idle_optimize_enabled = bool(idle_optimize_enabled)
                wake_opt = True
            if idle_optimize_codec is not None:
                self.idle_optimize_codec = _normalize_idle_optimize_codec(idle_optimize_codec)
                wake_opt = True
            if idle_optimize_allow_cpu is not None:
                self.idle_optimize_allow_cpu = bool(idle_optimize_allow_cpu)
                wake_opt = True
            self._save_state()
        if wake_opt:
            self.wake_idle_optimizer(clear_skip=False)
        if ts_turned_on:
            self.detect_tailscale_status(trigger_up=False)

        if self.use_https:
            ok_cert, c_out, k_out, c_msg = ensure_self_signed_tls_cert(
                self.state_path,
                self.https_cert_path,
                self.https_key_path,
                force_regenerate=False,
            )
            cert_msg = c_msg
            if not ok_cert:
                with self.lock:
                    self.use_https = False
                    self.https_last_error = c_msg
                    self._save_state()
                restart_needed = False
                self.log_event(c_msg)
                return {"ok": False, "restartRequired": False, "message": c_msg}

        self.log_event("Updated host settings" + (f" ({cert_msg})" if cert_msg else ""))
        return {
            "ok": True,
            "restartRequired": restart_needed,
            "useHttps": self.use_https,
            "port": self.port,
            "message": cert_msg or "Saved host settings.",
        }

    def discover_retroarch_setup(self) -> dict:
        exe_cmd: List[str] = []
        exe_display = ""
        custom_exe = os.path.expanduser(self.retroarch_path.strip()) if self.retroarch_path else ""
        if custom_exe and os.path.isfile(custom_exe):
            exe_cmd = [custom_exe]
            exe_display = custom_exe
        else:
            which_ra = shutil.which("retroarch")
            if which_ra:
                exe_cmd = [which_ra]
                exe_display = which_ra
            else:
                for cand in ("/usr/bin/retroarch", "/usr/local/bin/retroarch", "/snap/bin/retroarch"):
                    if os.path.isfile(cand):
                        exe_cmd = [cand]
                        exe_display = cand
                        break
            if not exe_cmd and shutil.which("flatpak"):
                try:
                    fp = subprocess.run(
                        ["flatpak", "info", "org.libretro.RetroArch"],
                        capture_output=True,
                        timeout=2,
                    )
                    if fp.returncode == 0:
                        exe_cmd = ["flatpak", "run", "org.libretro.RetroArch"]
                        exe_display = "flatpak:org.libretro.RetroArch"
                except Exception:
                    pass

        core_dirs: List[str] = []
        if self.retroarch_cores_dir:
            expanded_c = os.path.abspath(os.path.expanduser(self.retroarch_cores_dir))
            if os.path.isdir(expanded_c):
                core_dirs.append(expanded_c)
        for cand_dir in (
            os.path.expanduser("~/.config/retroarch/cores"),
            os.path.expanduser("~/.var/app/org.libretro.RetroArch/config/retroarch/cores"),
            "/usr/lib/libretro",
            "/usr/lib64/libretro",
            "/usr/lib/x86_64-linux-gnu/libretro",
            "/usr/lib/aarch64-linux-gnu/libretro",
            "/usr/local/lib/libretro",
        ):
            if os.path.isdir(cand_dir) and cand_dir not in core_dirs:
                core_dirs.append(cand_dir)

        cores_found: List[dict] = []
        seen_ids = set()
        nes_tags = ("fceumm", "nestopia", "mesen", "quicknes", "bnes")
        snes_tags = ("snes9x", "bsnes", "mednafen_snes", "higan", "faust")
        friendly = {
            "fceumm": "FCEUmm Libretro",
            "nestopia": "Nestopia UE Libretro",
            "mesen": "Mesen Libretro",
            "quicknes": "QuickNES Libretro",
            "snes9x": "Snes9x Libretro",
            "snes9x2010": "Snes9x 2010 Libretro",
            "snes9x2005": "Snes9x 2005 Libretro",
            "bsnes": "bsnes Libretro",
            "bsnes_hd_beta": "bsnes-hd Libretro",
            "bsnes_mercury_balanced": "bsnes Mercury Balanced",
            "mednafen_snes": "Beetle SNES Libretro",
        }

        for cdir in core_dirs:
            try:
                for fname in sorted(os.listdir(cdir)):
                    if not fname.lower().endswith("_libretro.so"):
                        continue
                    core_id = fname[:-len("_libretro.so")].lower()
                    full_c = os.path.join(cdir, fname)
                    if not os.path.isfile(full_c) or core_id in seen_ids:
                        continue
                    sys_kind = "other"
                    if any(tag in core_id for tag in nes_tags):
                        sys_kind = "nes"
                    elif any(tag in core_id for tag in snes_tags):
                        sys_kind = "snes"
                    else:
                        continue
                    seen_ids.add(core_id)
                    cores_found.append({
                        "id": core_id,
                        "name": friendly.get(core_id, f"{core_id} Libretro"),
                        "system": sys_kind,
                        "path": full_c,
                    })
            except OSError:
                continue

        return {
            "installed": bool(exe_cmd),
            "exeCommand": exe_cmd,
            "exePath": exe_display,
            "coresDir": core_dirs[0] if core_dirs else "",
            "searchDirs": core_dirs,
            "cores": cores_found,
            "preferNative": bool(self.prefer_native_retroarch),
        }

    def launch_native_retroarch(self, item_id: str, core_id: str = "", core_path: str = "") -> Tuple[bool, str]:
        setup = self.discover_retroarch_setup()
        if not setup["installed"]:
            return False, "RetroArch desktop app was not found. Install RetroArch or set its executable path in Settings."
        with self.lock:
            entry = self.by_id.get(item_id)
        if not entry or not os.path.isfile(entry.get("filePath") or ""):
            return False, "ROM file was not found on disk."
        file_path = entry["filePath"]
        rom_sys = (entry.get("romSystem") or "").lower()
        if not rom_sys:
            info = inspect_rom_file(file_path)
            if info:
                rom_sys = info[0]
        if rom_sys not in ("nes", "snes"):
            return False, "Selected item is not a NES/SNES ROM."

        chosen_core = ""
        chosen_name = ""
        if core_path and os.path.isfile(core_path):
            chosen_core = core_path
            chosen_name = os.path.basename(core_path)
        else:
            req_id = (core_id or "").strip().lower()
            matching = [c for c in setup["cores"] if c["system"] == rom_sys]
            if req_id:
                for c in setup["cores"]:
                    if c["id"] == req_id:
                        chosen_core = c["path"]
                        chosen_name = c["name"]
                        break
            if not chosen_core and matching:
                preferred_order = ("nestopia", "fceumm", "mesen", "quicknes") if rom_sys == "nes" else ("snes9x", "bsnes", "snes9x2010", "mednafen_snes")
                for pref in preferred_order:
                    for c in matching:
                        if c["id"] == pref:
                            chosen_core = c["path"]
                            chosen_name = c["name"]
                            break
                    if chosen_core:
                        break
                if not chosen_core:
                    chosen_core = matching[0]["path"]
                    chosen_name = matching[0]["name"]

        if not chosen_core:
            return False, f"RetroArch is installed, but no {rom_sys.upper()} Libretro core (*_libretro.so) was found in {', '.join(setup['searchDirs']) or 'cores directory'}."

        launch_rom = file_path
        if Path(file_path).suffix.lower() == ".zip":
            extracted = extract_rom_bytes(file_path)
            if not extracted:
                return False, "Failed to extract NES/SNES ROM from ZIP archive."
            rom_bytes, inner_name, _sys = extracted
            tmp_dir = os.path.join(tempfile.gettempdir(), "lootstream_retroarch")
            os.makedirs(tmp_dir, exist_ok=True)
            safe_inner = re.sub(r"[^A-Za-z0-9._-]+", "_", inner_name or f"game.{rom_sys}")
            tmp_rom = os.path.join(tmp_dir, f"{item_id[:8]}_{safe_inner}")
            with open(tmp_rom, "wb") as rf:
                rf.write(rom_bytes)
            launch_rom = tmp_rom

        try:
            cache_dir = self.get_game_cache_dir()
            append_cfg = os.path.join(cache_dir, "retroarch_autosave.cfg")
            with open(append_cfg, "w", encoding="utf-8") as cf:
                cf.write(
                    'savestate_auto_save = "true"\n'
                    'savestate_auto_load = "true"\n'
                    f'savestate_directory = "{cache_dir}"\n'
                    f'savefile_directory = "{cache_dir}"\n'
                )
            cmd = list(setup["exeCommand"]) + ["-L", chosen_core, "--appendconfig", append_cfg, launch_rom]
            subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
            self.log_event(f"Launched RetroArch ({chosen_name}): {entry.get('title') or os.path.basename(file_path)} (auto-save cached)")
            return True, f"Launched {entry.get('title')} via {chosen_name}"
        except Exception as exc:
            return False, f"Failed to launch RetroArch: {exc}"

    def get_game_cache_dir(self) -> str:
        cache_root = os.environ.get("XDG_CACHE_HOME", "").strip() or os.path.expanduser("~/.cache")
        cache_dir = os.path.abspath(os.path.join(cache_root, "lootstream-host", "game-saves"))
        os.makedirs(cache_dir, exist_ok=True)
        _enforce_owner_only(cache_dir, is_dir=True)
        return cache_dir

    def _sanitize_game_cache_key(self, item_id: str) -> str:
        cleaned = re.sub(r"[^A-Za-z0-9_-]+", "_", (item_id or "").strip()).strip("_")
        return (cleaned[:80] if cleaned else "game")

    def _compute_game_sync_key(self, title: str, system: str) -> str:
        sys_clean = re.sub(r"[^a-z0-9]", "", (system or "nes").strip().lower())
        sys_norm = "snes" if sys_clean == "snes" else "nes"
        ascii_title = unicodedata.normalize("NFKD", str(title or "")).encode("ascii", "ignore").decode("ascii").lower()
        stripped = re.sub(r"(\([^)]*\)|\[[^\]]*\])", " ", ascii_title)
        slug = re.sub(r"[^a-z0-9]+", "_", stripped).strip("_")[:64] or "game"
        return f"{sys_norm}_{slug}"

    def _resolve_game_cache_keys(self, item_id: str, sync_key: str = "") -> List[str]:
        keys: List[str] = []
        clean_sk = (sync_key or "").strip()
        if not clean_sk:
            with self.lock:
                entry = self.by_id.get(item_id)
            if entry:
                clean_sk = self._compute_game_sync_key(
                    entry.get("title") or "",
                    entry.get("romSystem") or "nes",
                )
        if clean_sk:
            sk_key = f"sk_{self._sanitize_game_cache_key(clean_sk)}"
            keys.append(sk_key)
        item_key = self._sanitize_game_cache_key(item_id)
        if item_key and item_key not in keys:
            keys.append(item_key)
        return keys

    def _read_game_cache_for_key(self, cache_dir: str, key: str) -> dict:
        meta_path = os.path.join(cache_dir, f"{key}.meta.json")
        meta: dict = {}
        if os.path.isfile(meta_path):
            try:
                with open(meta_path, "r", encoding="utf-8") as mf:
                    meta = json.loads(mf.read()) or {}
            except Exception:
                meta = {}
        top_ts = int(meta.get("updatedAt") or 0)
        state_path = os.path.join(cache_dir, f"{key}.state")
        sram_path = os.path.join(cache_dir, f"{key}.srm")

        state_b64 = ""
        state_ts = int(meta.get("stateUpdatedAt") or 0)
        if os.path.isfile(state_path):
            with open(state_path, "rb") as sf:
                sb = sf.read()
            if sb:
                state_b64 = base64.b64encode(sb).decode("ascii")
                if state_ts <= 0:
                    state_ts = top_ts or int(os.path.getmtime(state_path) * 1000)

        sram_b64 = ""
        sram_ts = int(meta.get("sramUpdatedAt") or 0)
        if os.path.isfile(sram_path):
            with open(sram_path, "rb") as rf:
                rb = rf.read()
            if rb:
                sram_b64 = base64.b64encode(rb).decode("ascii")
                if sram_ts <= 0:
                    sram_ts = top_ts or int(os.path.getmtime(sram_path) * 1000)

        slot_ts_map = meta.get("slotUpdatedAt") if isinstance(meta.get("slotUpdatedAt"), dict) else {}
        slots: dict = {}
        for slot in range(4):
            sp = os.path.join(cache_dir, f"{key}.slot{slot}.state")
            if os.path.isfile(sp):
                with open(sp, "rb") as slf:
                    slb = slf.read()
                if slb:
                    sts = int(slot_ts_map.get(str(slot)) or 0)
                    if sts <= 0:
                        sts = top_ts or int(os.path.getmtime(sp) * 1000)
                    slots[str(slot)] = {
                        "slot": slot,
                        "stateBase64": base64.b64encode(slb).decode("ascii"),
                        "updatedAt": sts,
                        "size": len(slb),
                    }
        return {
            "title": str(meta.get("title") or ""),
            "system": str(meta.get("system") or ""),
            "coreId": str(meta.get("coreId") or ""),
            "syncKey": str(meta.get("syncKey") or ""),
            "updatedAt": max([top_ts, state_ts, sram_ts] + [v["updatedAt"] for v in slots.values()]),
            "stateBase64": state_b64,
            "stateUpdatedAt": state_ts,
            "sramBase64": sram_b64,
            "sramUpdatedAt": sram_ts,
            "slots": slots,
        }

    def load_game_saves_bundle(self, item_id: str, sync_key: str = "") -> dict:
        result: dict = {"ok": True, "itemId": item_id, "exists": False}
        try:
            cache_dir = self.get_game_cache_dir()
            keys = self._resolve_game_cache_keys(item_id, sync_key)
            best_title = ""
            best_sys = ""
            best_core = ""
            best_sk = sync_key
            best_state_b64 = ""
            best_state_ts = 0
            best_sram_b64 = ""
            best_sram_ts = 0
            merged_slots: dict = {}

            for k in keys:
                snap = self._read_game_cache_for_key(cache_dir, k)
                if snap["title"] and not best_title:
                    best_title = snap["title"]
                if snap["system"] and not best_sys:
                    best_sys = snap["system"]
                if snap["coreId"] and not best_core:
                    best_core = snap["coreId"]
                if snap["syncKey"] and not best_sk:
                    best_sk = snap["syncKey"]
                if snap["stateBase64"] and snap["stateUpdatedAt"] >= best_state_ts:
                    best_state_b64 = snap["stateBase64"]
                    best_state_ts = snap["stateUpdatedAt"]
                if snap["sramBase64"] and snap["sramUpdatedAt"] >= best_sram_ts:
                    best_sram_b64 = snap["sramBase64"]
                    best_sram_ts = snap["sramUpdatedAt"]
                for s_str, s_obj in snap["slots"].items():
                    prev = merged_slots.get(s_str)
                    if prev is None or s_obj["updatedAt"] >= prev["updatedAt"]:
                        merged_slots[s_str] = s_obj

            if not best_state_b64 and not best_sram_b64 and not merged_slots:
                return result

            top_ts = max([best_state_ts, best_sram_ts] + [v["updatedAt"] for v in merged_slots.values()])
            result.update(
                {
                    "exists": True,
                    "title": best_title,
                    "system": best_sys,
                    "coreId": best_core,
                    "syncKey": best_sk,
                    "updatedAt": top_ts,
                    "stateUpdatedAt": best_state_ts,
                    "sramUpdatedAt": best_sram_ts,
                    "stateBase64": best_state_b64,
                    "sramBase64": best_sram_b64,
                    "slots": merged_slots,
                }
            )
            return result
        except Exception as exc:
            self.log_event(f"Failed to read multi-slot game cache: {exc}")
            return result

    def save_game_saves_bundle(self, item_id: str, payload: dict) -> Tuple[bool, dict]:
        max_bytes = 24 * 1024 * 1024
        try:
            title = str(payload.get("title") or "").strip()
            system_name = str(payload.get("system") or "").strip()
            core_id = str(payload.get("coreId") or "").strip()
            sync_key = str(payload.get("syncKey") or "").strip()
            if not title or not system_name or not sync_key:
                with self.lock:
                    entry = self.by_id.get(item_id)
                if entry:
                    if not title:
                        title = str(entry.get("title") or "")
                    if not system_name:
                        system_name = str(entry.get("romSystem") or "nes")
                if not sync_key and title:
                    sync_key = self._compute_game_sync_key(title, system_name or "nes")

            now_ms = int(time.time() * 1000)
            req_top_ts = int(payload.get("updatedAt") or now_ms)
            req_state_ts = int(payload.get("stateUpdatedAt") or req_top_ts)
            req_sram_ts = int(payload.get("sramUpdatedAt") or req_top_ts)

            state_b64 = str(payload.get("stateBase64") or "").strip()
            sram_b64 = str(payload.get("sramBase64") or "").strip()
            state_bytes = base64.b64decode(state_b64) if state_b64 else b""
            sram_bytes = base64.b64decode(sram_b64) if sram_b64 else b""
            if len(state_bytes) > max_bytes or len(sram_bytes) > max_bytes:
                return False, {"ok": False, "error": "Save data exceeds cache size limit."}

            raw_slots = payload.get("slots") if isinstance(payload.get("slots"), dict) else {}
            parsed_slots: Dict[int, Tuple[bytes, int]] = {}
            for slot in range(4):
                sobj = raw_slots.get(str(slot))
                if isinstance(sobj, dict):
                    sb64 = str(sobj.get("stateBase64") or "").strip()
                    if sb64:
                        sbytes = base64.b64decode(sb64)
                        if len(sbytes) > max_bytes:
                            return False, {"ok": False, "error": f"Slot {slot + 1} exceeds cache size limit."}
                        sts = int(sobj.get("updatedAt") or req_top_ts)
                        parsed_slots[slot] = (sbytes, sts)

            if not state_bytes and not sram_bytes and not parsed_slots:
                return False, {"ok": False, "error": "No save data provided."}

            cache_dir = self.get_game_cache_dir()
            keys = self._resolve_game_cache_keys(item_id, sync_key)

            for key in keys:
                meta_path = os.path.join(cache_dir, f"{key}.meta.json")
                existing_meta: dict = {}
                if os.path.isfile(meta_path):
                    try:
                        with open(meta_path, "r", encoding="utf-8") as mf:
                            existing_meta = json.loads(mf.read()) or {}
                    except Exception:
                        existing_meta = {}

                ex_state_ts = int(existing_meta.get("stateUpdatedAt") or existing_meta.get("updatedAt") or 0)
                ex_sram_ts = int(existing_meta.get("sramUpdatedAt") or existing_meta.get("updatedAt") or 0)
                ex_slot_ts = existing_meta.get("slotUpdatedAt") if isinstance(existing_meta.get("slotUpdatedAt"), dict) else {}

                state_path = os.path.join(cache_dir, f"{key}.state")
                sram_path = os.path.join(cache_dir, f"{key}.srm")

                if state_bytes and (req_state_ts >= ex_state_ts or not os.path.isfile(state_path)):
                    with open(state_path, "wb") as sf:
                        sf.write(state_bytes)
                    _enforce_owner_only(state_path, is_dir=False)
                    ex_state_ts = req_state_ts

                if sram_bytes and (req_sram_ts >= ex_sram_ts or not os.path.isfile(sram_path)):
                    with open(sram_path, "wb") as rf:
                        rf.write(sram_bytes)
                    _enforce_owner_only(sram_path, is_dir=False)
                    ex_sram_ts = req_sram_ts

                for slot, (sbytes, sts) in parsed_slots.items():
                    sp = os.path.join(cache_dir, f"{key}.slot{slot}.state")
                    prev_sts = int(ex_slot_ts.get(str(slot)) or 0)
                    if sts >= prev_sts or not os.path.isfile(sp):
                        with open(sp, "wb") as slf:
                            slf.write(sbytes)
                        _enforce_owner_only(sp, is_dir=False)
                        ex_slot_ts[str(slot)] = sts

                final_state_size = os.path.getsize(state_path) if os.path.isfile(state_path) else 0
                final_sram_size = os.path.getsize(sram_path) if os.path.isfile(sram_path) else 0
                best_updated = max([ex_state_ts, ex_sram_ts] + [int(v) for v in ex_slot_ts.values() if v])
                new_meta = {
                    "itemId": item_id,
                    "title": title or str(existing_meta.get("title") or ""),
                    "system": system_name or str(existing_meta.get("system") or ""),
                    "coreId": core_id or str(existing_meta.get("coreId") or ""),
                    "syncKey": sync_key or str(existing_meta.get("syncKey") or ""),
                    "updatedAt": best_updated or now_ms,
                    "stateUpdatedAt": ex_state_ts,
                    "sramUpdatedAt": ex_sram_ts,
                    "slotUpdatedAt": ex_slot_ts,
                    "hasState": final_state_size > 0,
                    "hasSram": final_sram_size > 0,
                    "stateSize": final_state_size,
                    "sramSize": final_sram_size,
                }
                with open(meta_path, "w", encoding="utf-8") as mf:
                    json.dump(new_meta, mf)
                _enforce_owner_only(meta_path, is_dir=False)

            self.log_event(f"Synced game saves for {title or sync_key or item_id}")
            return True, {
                "ok": True,
                "itemId": item_id,
                "syncKey": sync_key,
                "updatedAt": max(req_state_ts, req_sram_ts, max([v[1] for v in parsed_slots.values()] or [0])),
                "cacheDir": cache_dir,
            }
        except Exception as exc:
            return False, {"ok": False, "error": str(exc)}

    def start_tv_game_session(self, item_id: str, host_header: str = "") -> Tuple[bool, dict]:
        with self.lock:
            entry = self.by_id.get(item_id)
        if not entry or entry.get("mediaType") != "GAME":
            return False, {"ok": False, "error": "Game item not found."}
        file_path = entry.get("filePath") or ""
        if not file_path or not os.path.isfile(file_path):
            return False, {"ok": False, "error": "ROM file missing on disk."}

        rom_sys = (entry.get("romSystem") or "nes").lower()
        rom_bytes = b""
        rom_name = os.path.basename(file_path)
        if Path(file_path).suffix.lower() == ".zip":
            extracted = extract_rom_bytes(file_path)
            if not extracted:
                return False, {"ok": False, "error": "No NES/SNES ROM found inside ZIP archive."}
            rom_bytes, inner_name, _det_sys = extracted
            rom_name = inner_name or rom_name
        else:
            with open(file_path, "rb") as rf:
                rom_bytes = rf.read()

        title = str(entry.get("title") or rom_name)
        sync_key = self._compute_game_sync_key(title, rom_sys)
        bundle = self.load_game_saves_bundle(item_id, sync_key=sync_key)
        initial_state = base64.b64decode(bundle["stateBase64"]) if bundle.get("stateBase64") else b""
        initial_sram = base64.b64decode(bundle["sramBase64"]) if bundle.get("sramBase64") else b""

        setup = self.discover_retroarch_setup()
        sess = self.tv_game_sessions.start_session(
            item_id=item_id,
            title=title,
            system=rom_sys,
            sync_key=sync_key,
            rom_bytes=rom_bytes,
            rom_name=rom_name,
            cores=setup.get("cores", []),
            cache_dir=self.get_game_cache_dir(),
            initial_state=initial_state,
            initial_sram=initial_sram,
            save_callback=self.save_game_saves_bundle,
        )

        lan_ips = get_lan_ipv4_addresses()
        public_host = ""
        cleaned_hdr = (host_header or "").strip()
        hdr_hostname = cleaned_hdr.split(":")[0].lower()
        if cleaned_hdr and hdr_hostname not in ("127.0.0.1", "localhost", "::1", "[::1]"):
            public_host = cleaned_hdr if ":" in cleaned_hdr else f"{cleaned_hdr}:{self.port}"
        elif lan_ips:
            public_host = f"{lan_ips[0]}:{self.port}"
        else:
            public_host = f"127.0.0.1:{self.port}"

        scheme = self.active_scheme()
        gamepad_url = f"{scheme}://{public_host}/gamepad?s={sess.session_id}"
        self.log_event(f"Started TV Arcade session for {title} ({sess.backend_label})")
        return True, {
            "ok": True,
            "sessionId": sess.session_id,
            "backend": sess.backend_label,
            "note": sess.note,
            "title": title,
            "system": rom_sys,
            "syncKey": sync_key,
            "gamepadUrl": gamepad_url,
            "qrPngUrl": f"/api/gamepad/qr.png?s={sess.session_id}",
            "frameUrl": f"/api/games/session/{sess.session_id}/frame.png",
            "statusUrl": f"/api/games/session/{sess.session_id}/status",
        }

    def load_game_autosave(self, item_id: str, sync_key: str = "") -> dict:
        bundle = self.load_game_saves_bundle(item_id, sync_key=sync_key)
        if not bundle.get("exists"):
            return {"ok": True, "itemId": item_id, "exists": False}
        st_b64 = bundle.get("stateBase64") or ""
        sr_b64 = bundle.get("sramBase64") or ""
        if not st_b64 and not sr_b64:
            return {"ok": True, "itemId": item_id, "exists": False}
        return {
            "ok": True,
            "itemId": item_id,
            "exists": True,
            "title": bundle.get("title", ""),
            "system": bundle.get("system", ""),
            "coreId": bundle.get("coreId", ""),
            "syncKey": bundle.get("syncKey", ""),
            "updatedAt": int(bundle.get("updatedAt") or 0),
            "stateUpdatedAt": int(bundle.get("stateUpdatedAt") or 0),
            "sramUpdatedAt": int(bundle.get("sramUpdatedAt") or 0),
            "stateBase64": st_b64,
            "sramBase64": sr_b64,
        }

    def save_game_autosave(self, item_id: str, payload: dict) -> Tuple[bool, dict]:
        return self.save_game_saves_bundle(item_id, payload)

    def get_subtitle_cache_dir(self) -> str:
        cache_dir = os.path.join(os.path.dirname(self.state_path), "subtitles")
        os.makedirs(cache_dir, exist_ok=True)
        _enforce_owner_only(cache_dir, is_dir=True)
        return cache_dir

    def _find_subtitle_for_item(self, item_id: str, file_path: str) -> Optional[Tuple[str, str]]:
        """Return (subtitle_file_path, label) checking cache first then sidecar files."""
        cache_dir = self.get_subtitle_cache_dir()
        key = self._sanitize_game_cache_key(item_id)
        for ext, lbl in ((".vtt", "Created Subtitles (VTT)"), (".srt", "Created Subtitles (SRT)")):
            cand = os.path.join(cache_dir, f"{key}{ext}")
            if os.path.isfile(cand) and os.path.getsize(cand) > 8:
                return cand, lbl
        if file_path:
            p = Path(file_path)
            parent = p.parent
            stem = p.stem
            for ext in SUBTITLE_EXTS:
                cand = parent / f"{stem}{ext}"
                if cand.is_file() and cand.stat().st_size > 8:
                    return str(cand), f"Sidecar ({ext.lstrip('.').upper()})"
            try:
                prefix = stem.lower() + "."
                for sib in sorted(parent.iterdir(), key=lambda x: x.name.lower()):
                    if not sib.is_file():
                        continue
                    low_name = sib.name.lower()
                    if low_name.startswith(prefix) and sib.suffix.lower() in SUBTITLE_EXTS and sib.stat().st_size > 8:
                        lang_part = sib.stem[len(stem) :].strip("._- ")
                        lbl = f"{lang_part.upper()} ({sib.suffix.lstrip('.').upper()})" if lang_part else f"Sidecar ({sib.suffix.lstrip('.').upper()})"
                        return str(sib), lbl
            except OSError:
                pass
        return None

    def get_item_subtitles(self, item_id: str, fmt: str = "vtt") -> Optional[Tuple[str, str, str]]:
        with self.lock:
            entry = self.by_id.get(item_id)
        if not entry:
            return None
        found = self._find_subtitle_for_item(item_id, entry.get("filePath", ""))
        if not found:
            return None
        sub_path, label = found
        try:
            raw = Path(sub_path).read_text(encoding="utf-8", errors="replace")
        except OSError:
            return None
        src_ext = Path(sub_path).suffix.lower().lstrip(".")
        vtt, srt, _cnt = _normalize_subtitle_to_vtt_and_srt(raw, fmt_hint=src_ext or "auto")
        if str(fmt or "vtt").lower() == "srt":
            return srt, "application/x-subrip; charset=utf-8", label
        return vtt, "text/vtt; charset=utf-8", label

    def save_item_subtitles(self, item_id: str, raw_content: str, fmt: str = "auto", label: str = "") -> Tuple[bool, dict]:
        with self.lock:
            entry = self.by_id.get(item_id)
        if not entry:
            return False, {"ok": False, "error": "Media item not found."}
        vtt, srt, cue_count = _normalize_subtitle_to_vtt_and_srt(raw_content, fmt_hint=fmt)
        if cue_count <= 0:
            return False, {"ok": False, "error": "No valid subtitle cues found. Add at least one timestamped line."}
        cache_dir = self.get_subtitle_cache_dir()
        key = self._sanitize_game_cache_key(item_id)
        vtt_cache = os.path.join(cache_dir, f"{key}.vtt")
        srt_cache = os.path.join(cache_dir, f"{key}.srt")
        try:
            Path(vtt_cache).write_text(vtt, encoding="utf-8")
            _enforce_owner_only(vtt_cache, is_dir=False)
            Path(srt_cache).write_text(srt, encoding="utf-8")
            _enforce_owner_only(srt_cache, is_dir=False)
        except OSError as exc:
            return False, {"ok": False, "error": f"Failed to write subtitle cache: {exc}"}

        sidecar_saved = False
        file_path = entry.get("filePath", "")
        if file_path:
            try:
                p = Path(file_path)
                if p.parent.is_dir():
                    Path(p.parent / f"{p.stem}.vtt").write_text(vtt, encoding="utf-8")
                    sidecar_saved = True
            except OSError:
                pass
        self.log_event(f"Saved {cue_count} subtitle cues for {entry.get('title', item_id)}")
        return True, {
            "ok": True,
            "hasSubtitles": True,
            "subtitleUrl": f"/api/items/{quote(item_id, safe='')}/subtitles",
            "subtitleLabel": label or "Created Subtitles (VTT)",
            "cueCount": cue_count,
            "sidecarSaved": sidecar_saved,
            "vttContent": vtt,
        }

    def delete_item_subtitles(self, item_id: str) -> dict:
        cache_dir = self.get_subtitle_cache_dir()
        key = self._sanitize_game_cache_key(item_id)
        removed = False
        for ext in (".vtt", ".srt"):
            p = os.path.join(cache_dir, f"{key}{ext}")
            if os.path.isfile(p):
                try:
                    os.remove(p)
                    removed = True
                except OSError:
                    pass
        return {"ok": True, "removed": removed}

    def generate_item_subtitles(self, item_id: str) -> Tuple[bool, dict]:
        with self.lock:
            entry = self.by_id.get(item_id)
        if not entry or not os.path.isfile(entry.get("filePath", "")):
            return False, {"ok": False, "error": "Video file not found on host."}
        video_path = entry["filePath"]
        ffmpeg_bin = shutil.which("ffmpeg")
        whisper_bin = shutil.which("whisper") or shutil.which("whisper-ctranslate2")

        # 1. Try extracting embedded subtitle track via ffmpeg (-map 0:s:0)
        if ffmpeg_bin:
            try:
                with tempfile.TemporaryDirectory() as tmpd:
                    tmp_vtt = os.path.join(tmpd, "extracted.vtt")
                    proc = subprocess.run(
                        [ffmpeg_bin, "-y", "-i", video_path, "-map", "0:s:0", "-f", "webvtt", tmp_vtt],
                        capture_output=True,
                        text=True,
                        timeout=90,
                    )
                    if proc.returncode == 0 and os.path.isfile(tmp_vtt):
                        raw = Path(tmp_vtt).read_text(encoding="utf-8", errors="replace")
                        ok, res = self.save_item_subtitles(item_id, raw, fmt="vtt", label="Extracted Track (VTT)")
                        if ok:
                            res["method"] = "embedded_track"
                            res["message"] = f"Extracted {res['cueCount']} embedded subtitle cues from video."
                            return True, res
            except Exception:
                pass

        # 2. Try faster-whisper Python module
        try:
            import faster_whisper  # type: ignore
            model_name = os.environ.get("LOOTSTREAM_WHISPER_MODEL", "base")
            model = faster_whisper.WhisperModel(model_name, device="cpu", compute_type="int8")
            segments, _info = model.transcribe(video_path, beam_size=1)
            lines = ["WEBVTT", ""]
            for seg in segments:
                txt = (seg.text or "").strip()
                if not txt:
                    continue
                def _fmt_sec(sec_val: float) -> str:
                    ms_tot = max(0, int(round(sec_val * 1000)))
                    hh, rem = divmod(ms_tot, 3600000)
                    mm, rem = divmod(rem, 60000)
                    ss, ms = divmod(rem, 1000)
                    return f"{hh:02d}:{mm:02d}:{ss:02d}.{ms:03d}"
                lines.append(f"{_fmt_sec(seg.start)} --> {_fmt_sec(seg.end)}")
                lines.append(txt)
                lines.append("")
            raw_vtt = "\n".join(lines)
            ok, res = self.save_item_subtitles(item_id, raw_vtt, fmt="vtt", label="Transcribed (Whisper)")
            if ok:
                res["method"] = "faster_whisper"
                res["message"] = f"Transcribed {res['cueCount']} cues using faster-whisper."
                return True, res
        except ImportError:
            pass
        except Exception:
            pass

        # 3. Try whisper CLI
        if whisper_bin:
            try:
                with tempfile.TemporaryDirectory() as tmpd:
                    proc = subprocess.run(
                        [whisper_bin, video_path, "--model", "base", "--output_format", "vtt", "--output_dir", tmpd],
                        capture_output=True,
                        text=True,
                        timeout=600,
                    )
                    if proc.returncode == 0:
                        vtts = list(Path(tmpd).glob("*.vtt"))
                        if vtts:
                            raw = vtts[0].read_text(encoding="utf-8", errors="replace")
                            ok, res = self.save_item_subtitles(item_id, raw, fmt="vtt", label="Transcribed (Whisper)")
                            if ok:
                                res["method"] = "whisper_cli"
                                res["message"] = f"Transcribed {res['cueCount']} cues using Whisper CLI."
                                return True, res
            except Exception:
                pass

        return False, {
            "ok": False,
            "hasFfmpeg": bool(ffmpeg_bin),
            "hasWhisper": bool(whisper_bin),
            "canUseManualEditor": True,
            "error": (
                "No embedded subtitle track was found in this video, and no local Whisper speech-to-text tool "
                "(faster-whisper or whisper CLI) is installed on the host. Use Voice Dictate, Cue Builder, or Import .SRT/.VTT."
            ),
        }

    def get_tailscale_url(self) -> str:
        with self.lock:
            ts_ip = self.tailscale_ipv4
            port = self.port
            scheme = self.active_scheme()
        return f"{scheme}://{ts_ip}:{port}" if ts_ip else ""

    def get_tailscale_snapshot(self) -> dict:
        with self.lock:
            enabled = bool(self.remote_access_tailscale_enabled)
            installed = bool(self.tailscale_installed)
            logged_in = bool(self.tailscale_logged_in)
            ts_ip = self.tailscale_ipv4
            auth_url = self.tailscale_auth_url
            status = self.tailscale_status_message or ("Remote access off" if not enabled else "Checking Tailscale...")
            ts_url = f"{self.active_scheme()}://{ts_ip}:{self.port}" if ts_ip else ""
        return {
            "enabled": enabled,
            "installed": installed,
            "loggedIn": logged_in,
            "tailscaleIp": ts_ip,
            "tailscaleUrl": ts_url,
            "authUrl": auth_url,
            "status": status,
            "downloadUrl": "https://tailscale.com/download/linux",
        }

    def detect_tailscale_status(self, trigger_up: bool = False) -> dict:
        with self._tailscale_lock:
            ts_bin = shutil.which("tailscale") or ("/usr/bin/tailscale" if os.path.isfile("/usr/bin/tailscale") else "")
            if not ts_bin:
                with self.lock:
                    self.tailscale_installed = False
                    self.tailscale_logged_in = False
                    self.tailscale_ipv4 = ""
                    self.tailscale_auth_url = ""
                    self.tailscale_status_message = (
                        "Tailscale is not installed — install it from https://tailscale.com/download/linux"
                        if self.remote_access_tailscale_enabled
                        else "Remote access off"
                    )
                return self.get_tailscale_snapshot()

            found_ip = ""
            try:
                ip_res = subprocess.run(
                    [ts_bin, "ip", "-4"],
                    capture_output=True,
                    text=True,
                    timeout=2.5,
                )
                if ip_res.returncode == 0:
                    for line in (ip_res.stdout or "").splitlines():
                        cand = line.strip()
                        if is_tailscale_ipv4(cand):
                            found_ip = cand
                            break
            except Exception:
                found_ip = ""

            if found_ip:
                with self.lock:
                    prev_ip = self.tailscale_ipv4
                    self.tailscale_installed = True
                    self.tailscale_logged_in = True
                    self.tailscale_ipv4 = found_ip
                    self.tailscale_auth_url = ""
                    self.tailscale_status_message = f"Connected ({found_ip})"
                if prev_ip != found_ip:
                    self.log_event(f"Tailscale ready at {found_ip}")
                return self.get_tailscale_snapshot()

            auth_url = ""
            backend_state = ""
            try:
                st_res = subprocess.run(
                    [ts_bin, "status", "--json"],
                    capture_output=True,
                    text=True,
                    timeout=3.0,
                )
                raw_json = (st_res.stdout or "").strip()
                if raw_json.startswith("{"):
                    parsed_st = json.loads(raw_json)
                    backend_state = str(parsed_st.get("BackendState") or "")
                    auth_url = str(parsed_st.get("AuthURL") or "").strip()
            except Exception:
                pass

            if trigger_up and not auth_url:
                try:
                    up_res = subprocess.run(
                        [ts_bin, "up", "--timeout=2s"],
                        capture_output=True,
                        text=True,
                        stdin=subprocess.DEVNULL,
                        timeout=3.5,
                    )
                    combined = f"{up_res.stdout or ''}\n{up_res.stderr or ''}"
                    m_url = re.search(r"https://[^\s\"'<>]+", combined)
                    if m_url:
                        auth_url = m_url.group(0).rstrip(".,);")
                    if up_res.returncode == 0:
                        recheck_ip = get_tailscale_ipv4_address()
                        if recheck_ip:
                            with self.lock:
                                self.tailscale_installed = True
                                self.tailscale_logged_in = True
                                self.tailscale_ipv4 = recheck_ip
                                self.tailscale_auth_url = ""
                                self.tailscale_status_message = f"Connected ({recheck_ip})"
                            self.log_event(f"Tailscale connected at {recheck_ip}")
                            return self.get_tailscale_snapshot()
                except subprocess.TimeoutExpired as exc:
                    partial = f"{exc.stdout or ''}\n{exc.stderr or ''}"
                    if isinstance(partial, bytes):
                        partial = partial.decode("utf-8", errors="replace")
                    m_url = re.search(r"https://[^\s\"'<>]+", partial)
                    if m_url:
                        auth_url = m_url.group(0).rstrip(".,);")
                except Exception:
                    pass

            if auth_url and (os.environ.get("DISPLAY") or os.environ.get("WAYLAND_DISPLAY")) and trigger_up:
                try:
                    webbrowser.open(auth_url)
                except Exception:
                    pass

            if auth_url:
                msg = f"Tailscale login required — sign in at {auth_url} or run: sudo tailscale up"
            elif backend_state == "Stopped":
                msg = "Tailscale is stopped — run: sudo tailscale up"
            else:
                msg = "Tailscale is not logged in — run: sudo tailscale up"

            with self.lock:
                self.tailscale_installed = True
                self.tailscale_logged_in = False
                self.tailscale_ipv4 = ""
                self.tailscale_auth_url = auth_url
                self.tailscale_status_message = msg
            self.log_event(msg)
            return self.get_tailscale_snapshot()

    def build_quick_pair_uri(
        self,
        primary_url: Optional[str] = None,
        local_ip: Optional[str] = None,
    ) -> str:
        lan_ips = get_lan_ipv4_addresses()
        eff_local_ip = (local_ip or (lan_ips[0] if lan_ips else "127.0.0.1")).strip()
        scheme = self.active_scheme()
        eff_url = (primary_url or f"{scheme}://{eff_local_ip}:{self.port}").strip()
        with self.lock:
            code = self.quick_code
            name = self.server_name
            port = self.port
            ts_enabled = bool(self.remote_access_tailscale_enabled)
            ts_ip = self.tailscale_ipv4
        payload = {
            "url": eff_url,
            "localIp": eff_local_ip,
            "port": port,
            "code": code,
            "name": name,
        }
        if ts_enabled and ts_ip:
            payload["tailscaleIp"] = ts_ip
            payload["remoteIp"] = ts_ip
            payload["remoteUrl"] = f"{scheme}://{ts_ip}:{port}"
        return json.dumps(payload, separators=(",", ":"))

    def refresh_quick_code(self) -> str:
        with self.lock:
            self.quick_code = f"{secrets.randbelow(1000000):06d}"
            code = self.quick_code
        self.log_event("Generated new 6-digit Quick Connect code")
        return code

    def scan_library(self) -> List[dict]:
        with self.lock:
            folders_snapshot = list(self.folders)
            duration_cache = dict(self.duration_cache)
            server_name = self.server_name

        scanned: List[dict] = []
        by_id: Dict[str, dict] = {}
        new_durations: Dict[str, int] = {}

        for folder in folders_snapshot:
            if not os.path.isdir(folder):
                continue
            for root, dirs, files in os.walk(folder):
                dirs[:] = sorted(d for d in dirs if not d.startswith("."))
                for fname in sorted(files):
                    if fname.startswith("."):
                        continue
                    ext = Path(fname).suffix.lower()
                    is_video = ext in VIDEO_EXTS
                    is_audio = ext in AUDIO_EXTS
                    is_rom = ext in ROM_EXTS
                    if not (is_video or is_audio or is_rom):
                        continue

                    full_path = os.path.join(root, fname)
                    rom_info = inspect_rom_file(full_path) if is_rom else None
                    if is_rom and rom_info is None:
                        continue

                    item_id = hashlib.sha256(full_path.encode("utf-8")).hexdigest()[:16]
                    if item_id in by_id:
                        continue

                    try:
                        stat = os.stat(full_path)
                    except OSError:
                        continue

                    stem = Path(fname).stem
                    detected_imdb_id = ""
                    if rom_info is not None:
                        rom_sys, rom_badge, _rom_entry = rom_info
                        clean_title = _clean_media_fragment(stem) or re.sub(r"[._]+", " ", stem).strip()
                        year_match = _YEAR_RE.search(stem)
                        release_year = int(year_match.group(1)) if year_match else None
                        series_name = None
                        season_num = None
                        episode_num = None
                        media_type = "GAME"
                        subtitle_val = "Nintendo NES" if rom_sys == "nes" else "Super Nintendo SNES"
                        codec_badge = rom_badge
                    else:
                        parsed_info = _parse_episode_path_info(full_path, folder, stem, is_audio)
                        release_year = parsed_info["releaseYear"]
                        series_name = parsed_info["seriesName"]
                        season_num = parsed_info["seasonNumber"]
                        episode_num = parsed_info["episodeNumber"]
                        media_type = parsed_info["mediaType"]
                        clean_title = parsed_info["cleanTitle"]
                        detected_imdb_id = parsed_info.get("imdbId") or ""
                        rom_sys = ""
                        subtitle_val = ""
                        codec_badge = ext.lstrip(".").upper()

                    parent_name = Path(root).name or "Linux Host"
                    poster_path, backdrop_path = find_local_artwork(full_path)

                    cache_key = f"{item_id}:{int(stat.st_mtime)}"
                    dur_ms = 0 if rom_info is not None else duration_cache.get(cache_key, 0)
                    if dur_ms == 0 and self.enable_ffprobe and rom_info is None:
                        dur_ms = probe_duration_ms(full_path)
                        if dur_ms > 0:
                            new_durations[cache_key] = dur_ms

                    entry = {
                        "id": item_id,
                        "filePath": full_path,
                        "folderRoot": folder,
                        "posterPath": poster_path or "",
                        "backdropPath": backdrop_path or "",
                        "title": clean_title,
                        "subtitle": subtitle_val or series_name or parent_name,
                        "overview": (
                            f"{'Nintendo Entertainment System (NES)' if rom_sys == 'nes' else 'Super Nintendo (SNES)'} ROM · Playable on Desktop & Android"
                            if rom_info is not None
                            else f"Hosted from {server_name} ({Path(full_path).parent.name})"
                        ),
                        "mediaType": media_type,
                        "romSystem": rom_sys,
                        "streamUrl": f"/api/stream/{item_id}",
                        "posterUrl": f"/api/artwork/{item_id}?kind=poster" if poster_path else "",
                        "backdropUrl": f"/api/artwork/{item_id}?kind=backdrop" if backdrop_path else "",
                        "durationMs": dur_ms,
                        "releaseYear": release_year,
                        "imdbId": detected_imdb_id,
                        "genres": [subtitle_val or series_name or parent_name],
                        "codecBadge": codec_badge,
                        "seriesName": series_name,
                        "seasonNumber": season_num,
                        "episodeNumber": episode_num,
                        "addedAt": int(stat.st_mtime * 1000),
                        "fileSizeBytes": stat.st_size,
                    }
                    scanned.append(entry)
                    by_id[item_id] = entry

        with self.lock:
            self.catalog = scanned
            self.by_id = by_id
            if new_durations:
                self.duration_cache.update(new_durations)
                self._save_state()
        self.log_event(f"Indexed {len(scanned)} playable files across {len(folders_snapshot)} folders")
        self.trigger_background_enrichment(force=False)
        return scanned

    @staticmethod
    def extract_token(auth_header: Optional[str], token_param: Optional[str] = None) -> str:
        if auth_header and auth_header.lower().startswith("bearer "):
            tok = auth_header[7:].strip()
            if tok:
                return tok
        if token_param:
            tok = str(token_param).strip()
            if tok:
                return tok
        return ""

    def is_valid_token(self, auth_header: Optional[str], token_param: Optional[str] = None) -> bool:
        token = self.extract_token(auth_header, token_param)
        if not token:
            return False
        with self.lock:
            return token in self.tokens

    def is_authorized(self, auth_header: Optional[str], token_param: Optional[str] = None) -> bool:
        token = self.extract_token(auth_header, token_param)
        with self.lock:
            if token and token in self.tokens:
                return True
            if self.remote_access_tailscale_enabled:
                return False
            return (not self.pin) and (len(self.tokens) == 0)

    def has_metadata_keys(self) -> bool:
        tmdb_key, omdb_key = _load_private_api_keys(self.state_path)
        return bool(tmdb_key or omdb_key)

    def get_metadata_provider_status(self) -> Tuple[bool, bool]:
        tmdb_key, omdb_key = _load_private_api_keys(self.state_path)
        return bool(tmdb_key), bool(omdb_key)

    @staticmethod
    def _resize_imdb_image(url: str, data_saver: bool = False) -> str:
        u = str(url or "").strip()
        if not u:
            return ""
        if u.lower().startswith("http://"):
            u = "https://" + u[7:]
        target_w = "UX320" if data_saver else "UX480"
        return re.sub(r"\._V1_[^/]*?(\.\w+)$", f"._V1_{target_w}_\\1", u)

    @staticmethod
    def _imdb_qid_to_media_type(qid: str) -> Optional[str]:
        q = str(qid or "").strip().lower()
        if q in ("tvseries", "tvminiseries", "tvspecial"):
            return "SERIES"
        if q in ("videogame", "game"):
            return "GAME"
        if q == "tvepisode":
            return "EPISODE"
        if q in ("movie", "tvmovie", "short", "video"):
            return "MOVIE"
        return None

    def _query_imdb_find_html(
        self,
        search_text: str,
        primary_query: str,
        req_kind: str = "all",
        req_year: Optional[int] = None,
        data_saver: bool = False,
    ) -> List[Tuple[float, dict]]:
        clean = re.sub(r"\s+", " ", _fold_accents(search_text)).strip()
        if not clean:
            return []
        html_text = _http_get_text_safe(f"https://www.imdb.com/find/?q={quote(clean)}&s=tt")
        if not html_text:
            return []
        m_nd = re.search(r'<script[^>]*id=["\']__NEXT_DATA__["\'][^>]*>(.*?)</script>', html_text, re.DOTALL | re.IGNORECASE)
        if not m_nd:
            return []
        try:
            nd = json.loads(m_nd.group(1).strip())
        except Exception:
            return []
        results = (
            nd.get("props", {})
            .get("pageProps", {})
            .get("titleResults", {})
            .get("results")
            or []
        )
        scored: List[Tuple[float, dict]] = []
        for idx, item in enumerate(results):
            if not isinstance(item, dict):
                continue
            iid = str(item.get("id") or "").strip()
            if not iid.startswith("tt"):
                continue
            label = str(item.get("titleNameText") or "").strip()
            if not label:
                continue
            raw_yr = str(item.get("titleReleaseText") or "")
            m_y = re.search(r"((?:19|20)\d{2})", raw_yr)
            yr_int = int(m_y.group(1)) if m_y else None
            raw_type = str(item.get("titleTypeText") or item.get("imageType") or "").lower()
            if "series" in raw_type or "tv mini" in raw_type:
                mapped_type, qid_hint = "SERIES", "tvSeries"
            elif "game" in raw_type:
                mapped_type, qid_hint = "GAME", "videoGame"
            else:
                mapped_type, qid_hint = "MOVIE", "movie"
            img_obj = item.get("titlePosterImageModel") or {}
            img = self._resize_imdb_image(str(img_obj.get("url") or ""), data_saver=data_saver)
            sc = _score_imdb_match(
                label, qid_hint, yr_int, bool(img), idx, clean, primary_query, req_kind, req_year
            )
            if sc < 0:
                continue
            cast_list = [x.strip() for x in str(item.get("topCredits") or "").split(",") if x.strip()][:8]
            cand = {
                "tmdbId": "",
                "imdbId": iid,
                "title": label,
                "releaseYear": yr_int,
                "mediaType": mapped_type,
                "overview": "",
                "posterUrl": img,
                "backdropUrl": "",
                "genres": [],
                "cast": cast_list,
                "director": "",
                "communityRating": None,
                "providerName": "IMDb",
            }
            scored.append((sc, cand))
        return scored

    def _search_imdb_suggestions(
        self,
        title: str,
        media_type: str = "all",
        year: Optional[int] = None,
        data_saver: bool = False,
    ) -> List[dict]:
        candidates_to_try = _build_query_candidates(title)
        if not candidates_to_try:
            return []
        primary_query = candidates_to_try[0]
        req_kind = (media_type or "all").strip().lower()
        scored_by_id: Dict[str, Tuple[float, dict]] = {}
        best_overall = -1000.0

        for cand_query in candidates_to_try:
            folded = re.sub(r"\s+", " ", _fold_accents(cand_query)).strip()
            if not folded:
                continue
            first_ch = next((c.lower() for c in folded if c.isalnum()), "x")
            url = f"https://v3.sg.media-imdb.com/suggestion/{first_ch}/{quote(folded)}.json"
            res = _http_get_json_safe(url)
            rows = (res or {}).get("d") or []
            for idx, item in enumerate(rows):
                if not isinstance(item, dict):
                    continue
                iid = str(item.get("id") or "").strip()
                if not iid.startswith("tt"):
                    continue
                qid = str(item.get("qid") or item.get("q") or "")
                mapped_type = self._imdb_qid_to_media_type(qid)
                if not mapped_type:
                    continue
                yr_val = item.get("y")
                yr_int = int(yr_val) if isinstance(yr_val, int) or (isinstance(yr_val, str) and yr_val.isdigit()) else None
                img = self._resize_imdb_image(str(((item.get("i") or {}).get("imageUrl")) or ""), data_saver=data_saver)
                label = str(item.get("l") or "").strip()
                sc = _score_imdb_match(
                    label, qid or mapped_type, yr_int, bool(img), idx, folded, primary_query, req_kind, year
                )
                if sc < 0:
                    continue
                cast_raw = str(item.get("s") or "")
                cast_list = [x.strip() for x in cast_raw.split(",") if x.strip()][:8]
                cand = {
                    "tmdbId": "",
                    "imdbId": iid,
                    "title": label,
                    "releaseYear": yr_int,
                    "mediaType": mapped_type,
                    "overview": "",
                    "posterUrl": img,
                    "backdropUrl": "",
                    "genres": [],
                    "cast": cast_list,
                    "director": "",
                    "communityRating": None,
                    "providerName": "IMDb",
                }
                prev = scored_by_id.get(iid)
                if prev is None or sc > prev[0]:
                    scored_by_id[iid] = (sc, cand)
                if sc > best_overall:
                    best_overall = sc
            if best_overall >= 54.0 and cand_query == primary_query:
                break
            if best_overall >= 60.0:
                break

        # Fallback to IMDb HTML /find/ search if suggestions yielded weak or empty hits
        if not scored_by_id or best_overall < 46.0:
            for cand_query in candidates_to_try[:2]:
                for sc, cand in self._query_imdb_find_html(
                    cand_query, primary_query, req_kind=req_kind, req_year=year, data_saver=data_saver
                ):
                    iid = cand["imdbId"]
                    prev = scored_by_id.get(iid)
                    if prev is None or sc > prev[0]:
                        scored_by_id[iid] = (sc, cand)
                if scored_by_id:
                    break

        ranked = sorted(scored_by_id.values(), key=lambda x: x[0], reverse=True)
        return [item for _, item in ranked[:10]]

    def _fetch_imdb_title_page_details(self, imdb_id: str, data_saver: bool = False) -> Optional[dict]:
        iid = (imdb_id or "").strip()
        if not iid.startswith("tt"):
            return None
        html_text = _http_get_text_safe(f"https://www.imdb.com/title/{quote(iid)}/")
        if not html_text:
            return None

        ld_match = re.search(
            r'<script[^>]*type=["\']application/ld\+json["\'][^>]*>(.*?)</script>',
            html_text,
            re.DOTALL | re.IGNORECASE,
        )
        if not ld_match:
            return None
        try:
            ld = json.loads(ld_match.group(1).strip())
        except Exception:
            return None
        if not isinstance(ld, dict):
            return None

        at_type = str(ld.get("@type") or "").lower()
        if at_type == "tvseries":
            mtype = "SERIES"
        elif at_type == "videogame":
            mtype = "GAME"
        elif at_type == "tvepisode":
            mtype = "EPISODE"
        else:
            mtype = "MOVIE"

        def _names_from_people(val: object) -> List[str]:
            if isinstance(val, dict):
                val = [val]
            out: List[str] = []
            if isinstance(val, list):
                for p in val:
                    if isinstance(p, dict) and p.get("name"):
                        out.append(str(p["name"]).strip())
            return out

        genres_raw = ld.get("genre")
        if isinstance(genres_raw, str):
            genres = [genres_raw.strip()]
        elif isinstance(genres_raw, list):
            genres = [str(g).strip() for g in genres_raw if str(g).strip()]
        else:
            genres = []

        rating_val = None
        agg = ld.get("aggregateRating") or {}
        if isinstance(agg, dict) and agg.get("ratingValue") is not None:
            try:
                rating_val = round(float(agg["ratingValue"]), 1)
            except Exception:
                rating_val = None

        date_pub = str(ld.get("datePublished") or "")
        yr = int(date_pub[:4]) if len(date_pub) >= 4 and date_pub[:4].isdigit() else None
        directors = _names_from_people(ld.get("director") or ld.get("creator"))
        raw_ld_img = ld.get("image")
        if isinstance(raw_ld_img, dict):
            raw_ld_img = raw_ld_img.get("url") or raw_ld_img.get("contentUrl") or ""
        return {
            "imdbId": iid,
            "tmdbId": "",
            "title": str(ld.get("name") or "").strip(),
            "mediaType": mtype,
            "posterUrl": self._resize_imdb_image(str(raw_ld_img or ""), data_saver=data_saver),
            "backdropUrl": "",
            "overview": str(ld.get("description") or "").strip(),
            "releaseYear": yr,
            "communityRating": rating_val,
            "genres": genres,
            "cast": _names_from_people(ld.get("actor"))[:10],
            "director": directors[0] if directors else "",
            "contentRating": normalize_content_rating(ld.get("contentRating")),
            "providerName": "IMDb",
        }

    @staticmethod
    def _find_imdb_episodes_array(node: object) -> Optional[list]:
        if isinstance(node, dict):
            eps = node.get("episodes")
            if isinstance(eps, dict) and isinstance(eps.get("items"), list) and eps.get("items"):
                return eps["items"]
            for v in node.values():
                found = LinuxHostStore._find_imdb_episodes_array(v)
                if found:
                    return found
        elif isinstance(node, list):
            if node and isinstance(node[0], dict) and "episode" in node[0] and any(
                k in node[0] for k in ("titleText", "plot", "image", "primaryImage")
            ):
                return node
            for child in node:
                found = LinuxHostStore._find_imdb_episodes_array(child)
                if found:
                    return found
        return None

    def _get_season_lock(self, key: str) -> threading.Lock:
        with self.lock:
            lk = self._season_fetch_locks.get(key)
            if lk is None:
                lk = threading.Lock()
                self._season_fetch_locks[key] = lk
            return lk

    def _fetch_tvmaze_season_episodes(self, series_imdb_id: str, season: int) -> Dict[int, dict]:
        out_map: Dict[int, dict] = {}
        try:
            iid = (series_imdb_id or "").strip()
            if not iid.startswith("tt"):
                return out_map
            tv_key = f"tvmaze:{iid.lower()}:s{int(season)}"
            with self.lock:
                if tv_key in self.season_episodes_cache:
                    return self.season_episodes_cache[tv_key]
            with self._get_season_lock(tv_key):
                with self.lock:
                    if tv_key in self.season_episodes_cache:
                        return self.season_episodes_cache[tv_key]
                show = _http_get_json_safe(f"https://api.tvmaze.com/lookup/shows?imdb={quote(iid)}")
            if not isinstance(show, dict) or not show.get("id"):
                return out_map
            ep_list = _http_get_json_any_safe(f"https://api.tvmaze.com/shows/{quote(str(show['id']))}/episodes")
            if not isinstance(ep_list, list):
                return out_map
            for ep in ep_list:
                if not isinstance(ep, dict):
                    continue
                try:
                    s_num = int(ep.get("season"))
                    e_num = int(ep.get("number"))
                except Exception:
                    continue
                if s_num != int(season):
                    continue
                img_obj = ep.get("image") or {}
                img_url = ""
                if isinstance(img_obj, dict):
                    img_url = str(img_obj.get("original") or img_obj.get("medium") or "").strip()
                if img_url.lower().startswith("http://"):
                    img_url = "https://" + img_url[7:]
                raw_sum = re.sub(r"<[^>]+>", "", str(ep.get("summary") or "")).strip()
                airdate = str(ep.get("airdate") or "")
                rel_yr = int(airdate[:4]) if len(airdate) >= 4 and airdate[:4].isdigit() else None
                out_map[e_num] = {
                    "title": str(ep.get("name") or "").strip(),
                    "overview": raw_sum,
                    "backdropUrl": img_url,
                    "imdbId": "",
                    "communityRating": None,
                    "releaseYear": rel_yr,
                    "providerName": "TVmaze",
                }
                if out_map:
                    with self.lock:
                        self.season_episodes_cache[tv_key] = out_map
        except Exception:
            pass
        return out_map

    def _fetch_imdb_season_episodes(self, series_imdb_id: str, season: int) -> Dict[int, dict]:
        iid = (series_imdb_id or "").strip()
        if not iid.startswith("tt") or season < 0:
            return {}
        ckey = f"{iid}:s{season}"
        with self.lock:
            if ckey in self.season_episodes_cache:
                return self.season_episodes_cache[ckey]

        with self._get_season_lock(ckey):
            with self.lock:
                if ckey in self.season_episodes_cache:
                    return self.season_episodes_cache[ckey]

            ep_map: Dict[int, dict] = {}
            html_text = _http_get_text_safe(f"https://www.imdb.com/title/{quote(iid)}/episodes/?season={int(season)}")
            if html_text:
                m_next = re.search(
                    r'<script[^>]*id=["\']__NEXT_DATA__["\'][^>]*>(.*?)</script>',
                    html_text,
                    re.DOTALL | re.IGNORECASE,
                )
                if m_next:
                    try:
                        data = json.loads(m_next.group(1).strip())
                        items = (
                            data.get("props", {})
                            .get("pageProps", {})
                            .get("contentData", {})
                            .get("section", {})
                            .get("episodes", {})
                            .get("items", [])
                        )
                        if not items:
                            items = self._find_imdb_episodes_array(data) or []
                        for item in items:
                            if not isinstance(item, dict):
                                continue
                            raw_ep = item.get("episode")
                            try:
                                ep_num = int(str(raw_ep).strip())
                            except Exception:
                                continue
                            agg_raw = item.get("aggregateRating")
                            vote_raw = agg_raw.get("voteAverage") if isinstance(agg_raw, dict) else agg_raw
                            try:
                                vote_val = round(float(vote_raw), 1) if vote_raw is not None and float(vote_raw) > 0 else None
                            except Exception:
                                vote_val = None
                            ep_imdb_id = str(item.get("id") or "").strip()
                            img_obj = item.get("image") or item.get("primaryImage") or {}
                            img_url = self._resize_imdb_image(
                                str(img_obj.get("url") or "") if isinstance(img_obj, dict) else "",
                                data_saver=False,
                            )
                            ep_map[ep_num] = {
                                "title": str(item.get("titleText") or "").strip(),
                                "overview": str(item.get("plot") or "").strip(),
                                "backdropUrl": img_url,
                                "imdbId": ep_imdb_id,
                                "communityRating": vote_val,
                                "releaseYear": item.get("releaseYear") if isinstance(item.get("releaseYear"), int) else (
                                    (item.get("releaseYear") or {}).get("year") if isinstance(item.get("releaseYear"), dict) else None
                                ),
                                "providerName": "IMDb",
                            }
                    except Exception:
                        pass

            if not ep_map or any(not (v.get("backdropUrl") or "").strip() for v in ep_map.values()):
                tv_map = self._fetch_tvmaze_season_episodes(iid, season)
                for ep_num, tv_ep in tv_map.items():
                    if ep_num not in ep_map:
                        ep_map[ep_num] = tv_ep
                    else:
                        ep_map[ep_num] = self._merge_meta_fields(ep_map[ep_num], tv_ep) or ep_map[ep_num]

                missing_ep_ids = [
                    (ep_num, str(v.get("imdbId") or "").strip())
                    for ep_num, v in ep_map.items()
                    if not (v.get("backdropUrl") or "").strip() and str(v.get("imdbId") or "").strip().startswith("tt")
                ][:6]
                if missing_ep_ids:
                    from concurrent.futures import ThreadPoolExecutor
                    with ThreadPoolExecutor(max_workers=4) as ex:
                        futs = {
                            ep_num: ex.submit(self._fetch_imdb_title_page_details, eid, False)
                            for ep_num, eid in missing_ep_ids
                        }
                        for ep_num, fut in futs.items():
                            try:
                                ep_page = fut.result(timeout=8)
                                if ep_page and ep_page.get("posterUrl"):
                                    ep_map[ep_num]["backdropUrl"] = str(ep_page["posterUrl"]).strip()
                            except Exception:
                                pass

            if ep_map:
                with self.lock:
                    self.season_episodes_cache[ckey] = ep_map
            return ep_map

    def _fetch_tmdb_episode_details(
        self,
        tmdb_key: str,
        tv_id: str,
        season: int,
        episode: int,
        data_saver: bool = False,
    ) -> Optional[dict]:
        details = _http_get_json_safe(
            f"https://api.themoviedb.org/3/tv/{quote(str(tv_id))}/season/{int(season)}/episode/{int(episode)}?api_key={quote(tmdb_key)}"
        )
        if not details or not details.get("name"):
            return None
        still_size = "w500" if data_saver else "w780"
        vote_avg = details.get("vote_average")
        air_date = str(details.get("air_date") or "")
        return {
            "title": str(details.get("name") or "").strip(),
            "overview": str(details.get("overview") or "").strip(),
            "backdropUrl": f"https://image.tmdb.org/t/p/{still_size}{details['still_path']}" if details.get("still_path") else "",
            "releaseYear": int(air_date[:4]) if len(air_date) >= 4 and air_date[:4].isdigit() else None,
            "communityRating": round(float(vote_avg), 1) if vote_avg else None,
            "providerName": "TMDb",
        }

    def _lookup_omdb_episode(
        self,
        omdb_key: str,
        series_title: str,
        series_imdb_id: str,
        season: int,
        episode: int,
    ) -> Optional[dict]:
        base = f"i={quote(series_imdb_id)}" if series_imdb_id.startswith("tt") else f"t={quote(series_title)}"
        res = _http_get_json_safe(
            f"https://www.omdbapi.com/?apikey={quote(omdb_key)}&{base}&Season={int(season)}&Episode={int(episode)}&plot=full"
        )
        parsed = self._parse_omdb_response(res)
        if parsed and parsed.get("title"):
            parsed["mediaType"] = "EPISODE"
            return parsed
        return None

    def _merge_meta_fields(self, primary: Optional[dict], secondary: Optional[dict]) -> Optional[dict]:
        if not primary:
            return secondary
        if not secondary:
            return primary
        out = dict(primary)
        for fld in ("posterUrl", "backdropUrl", "overview", "director", "imdbId", "tmdbId", "releaseYear", "communityRating", "title"):
            if not out.get(fld) and secondary.get(fld):
                out[fld] = secondary[fld]
        if not out.get("cast") and secondary.get("cast"):
            out["cast"] = list(secondary["cast"])
        if not out.get("genres") and secondary.get("genres"):
            out["genres"] = list(secondary["genres"])
        return out

    def lookup_metadata(
        self,
        title: str,
        year: Optional[int],
        media_type: str,
        data_saver: bool = False,
        tmdb_id: Optional[str] = None,
        imdb_id: Optional[str] = None,
        season: Optional[int] = None,
        episode: Optional[int] = None,
    ) -> Tuple[bool, Optional[dict]]:
        tmdb_key, omdb_key = _load_private_api_keys(self.state_path)
        raw_title = (title or "").strip()
        clean_imdb = (imdb_id or "").strip()
        if not clean_imdb and raw_title:
            m_inline_imdb = _IMDB_ID_RE.search(raw_title)
            if m_inline_imdb:
                clean_imdb = m_inline_imdb.group(1).lower()
        clean_title_parsed, parsed_yr = _clean_media_fragment_with_year(raw_title, loose=False)
        clean_title = clean_title_parsed or raw_title
        effective_year = year or parsed_yr
        clean_tmdb = (str(tmdb_id or "")).strip()
        if not clean_title and not clean_imdb and not clean_tmdb:
            return True, None

        mlower = (media_type or "movie").strip().lower()
        is_game = (mlower in ("game", "videogame")) or bool(_GAME_TAG_RE.search(raw_title))
        is_series = (not is_game) and (
            mlower in ("tv", "series", "episode")
            or (season is not None)
            or bool(_SEASON_EP_SEARCH_RE.search(raw_title))
        )
        kind_tag = "gm" if is_game else ("tv" if is_series else "mv")
        cache_key = (
            f"{kind_tag}:{clean_title.lower()}:{effective_year or ''}:"
            f"{clean_tmdb}:{clean_imdb}:s{season or ''}:e{episode or ''}:{'1' if data_saver else '0'}"
        )
        with self.lock:
            if cache_key in self.metadata_cache:
                return True, self.metadata_cache[cache_key]

        meta: Optional[dict] = None

        # 1) Direct ID lookup (TMDb ID or IMDb ID)
        if clean_tmdb and tmdb_key and not is_game:
            meta = self._fetch_tmdb_details(tmdb_key, "tv" if is_series else "movie", clean_tmdb, data_saver)
            if meta is None:
                meta = self._fetch_tmdb_details(tmdb_key, "movie" if is_series else "tv", clean_tmdb, data_saver)
        elif clean_imdb:
            if tmdb_key and not is_game:
                find_res = _http_get_json_safe(
                    f"https://api.themoviedb.org/3/find/{quote(clean_imdb)}?api_key={quote(tmdb_key)}&external_source=imdb_id"
                ) or {}
                mv_hits = find_res.get("movie_results") or []
                tv_hits = find_res.get("tv_results") or []
                if mv_hits and not (is_series and tv_hits):
                    meta = self._fetch_tmdb_details(tmdb_key, "movie", str(mv_hits[0].get("id")), data_saver)
                elif tv_hits:
                    meta = self._fetch_tmdb_details(tmdb_key, "tv", str(tv_hits[0].get("id")), data_saver)
            if omdb_key and (not meta or not meta.get("overview") or not meta.get("cast")):
                meta = self._merge_meta_fields(meta, self._lookup_omdb_by_id(omdb_key, clean_imdb))
            if not meta or not meta.get("posterUrl") or not meta.get("overview"):
                meta = self._merge_meta_fields(meta, self._fetch_imdb_title_page_details(clean_imdb, data_saver=data_saver))

        # 2) Title-based search across IMDb (zero-key default) + private TMDb/OMDb
        if meta is None and clean_title:
            if is_game:
                imdb_cands = self._search_imdb_suggestions(raw_title or clean_title, media_type="game", year=effective_year, data_saver=data_saver)
                if imdb_cands:
                    first_g = imdb_cands[0]
                    detail_g = self._fetch_imdb_title_page_details(first_g["imdbId"], data_saver=data_saver)
                    meta = self._merge_meta_fields(detail_g, first_g)
                if omdb_key and (not meta or not meta.get("overview")):
                    omdb_g = self._lookup_omdb(omdb_key, clean_title, effective_year, False, media_kind="game")
                    meta = self._merge_meta_fields(meta, omdb_g)
            else:
                if tmdb_key:
                    meta = self._lookup_tmdb(tmdb_key, clean_title, effective_year, is_series, data_saver)
                if omdb_key and (not meta or not meta.get("posterUrl") or not meta.get("cast") or not meta.get("overview")):
                    omdb_gap = self._lookup_omdb(omdb_key, clean_title, effective_year, is_series)
                    meta = self._merge_meta_fields(meta, omdb_gap)

                # Zero-key IMDb fallback & poster/imdbId enrichment (prefer IMDb Suggestion API)
                if not meta or not meta.get("posterUrl") or not meta.get("imdbId"):
                    imdb_hits = self._search_imdb_suggestions(
                        raw_title or clean_title,
                        media_type="tv" if is_series else "movie",
                        year=effective_year,
                        data_saver=data_saver,
                    )
                    if imdb_hits:
                        best_hit = imdb_hits[0]
                        if meta is None:
                            detail = self._fetch_imdb_title_page_details(best_hit["imdbId"], data_saver=data_saver)
                            meta = self._merge_meta_fields(detail, best_hit)
                        else:
                            meta = self._merge_meta_fields(meta, best_hit)

        # 3) If Series resolved AND season/episode provided, fetch official episode title + plot
        if meta is not None and season is not None and episode is not None:
            ep_detail: Optional[dict] = None
            series_poster = str(meta.get("posterUrl") or "")
            series_overview = str(meta.get("overview") or "")
            series_imdb = str(meta.get("imdbId") or "")
            series_tmdb = str(meta.get("tmdbId") or "")

            if not series_imdb and clean_title:
                # Resolve series IMDb ID via Suggestion endpoint so IMDb season scraping works even when TMDb matched!
                imdb_hits = self._search_imdb_suggestions(raw_title or clean_title, media_type="tv", year=effective_year, data_saver=data_saver)
                if imdb_hits:
                    series_imdb = str(imdb_hits[0].get("imdbId") or "")
                    if not series_poster and imdb_hits[0].get("posterUrl"):
                        series_poster = str(imdb_hits[0]["posterUrl"])

            if series_imdb:
                ep_map = self._fetch_imdb_season_episodes(series_imdb, season)
                if episode in ep_map:
                    ep_detail = dict(ep_map[episode])
            if (not ep_detail or not ep_detail.get("backdropUrl")) and tmdb_key and series_tmdb:
                ep_detail = self._merge_meta_fields(
                    ep_detail,
                    self._fetch_tmdb_episode_details(tmdb_key, series_tmdb, season, episode, data_saver=data_saver),
                )
            if (not ep_detail or not ep_detail.get("title") or not ep_detail.get("backdropUrl")) and omdb_key:
                ep_detail = self._merge_meta_fields(
                    ep_detail,
                    self._lookup_omdb_episode(omdb_key, clean_title or str(meta.get("title") or ""), series_imdb, season, episode),
                )

            out_ep = dict(meta)
            out_ep["seriesPosterUrl"] = series_poster
            out_ep["seriesOverview"] = series_overview
            out_ep["mediaType"] = "EPISODE"
            # Clear series-level backdropUrl so the show's backdrop never leaks onto episodes
            out_ep["backdropUrl"] = ""
            if ep_detail:
                if ep_detail.get("title"):
                    out_ep["title"] = ep_detail["title"]
                if ep_detail.get("overview"):
                    out_ep["overview"] = ep_detail["overview"]
                ep_backdrop = str(ep_detail.get("backdropUrl") or "").strip()
                if not ep_backdrop:
                    cand_ep_poster = str(ep_detail.get("posterUrl") or "").strip()
                    if cand_ep_poster and cand_ep_poster.lower() != series_poster.lower():
                        ep_backdrop = cand_ep_poster
                if ep_backdrop and ep_backdrop.lower() != series_poster.lower():
                    out_ep["backdropUrl"] = ep_backdrop
                if ep_detail.get("imdbId"):
                    out_ep["imdbId"] = ep_detail["imdbId"]
                if ep_detail.get("communityRating") is not None:
                    out_ep["communityRating"] = ep_detail["communityRating"]
                if ep_detail.get("releaseYear"):
                    out_ep["releaseYear"] = ep_detail["releaseYear"]
                if ep_detail.get("providerName"):
                    out_ep["providerName"] = ep_detail["providerName"]
            meta = out_ep

        with self.lock:
            self.metadata_cache[cache_key] = meta
        return True, meta

    def search_metadata_candidates(
        self,
        title: str,
        year: Optional[int] = None,
        media_type: str = "movie",
        imdb_id: str = "",
        tmdb_id: str = "",
    ) -> Tuple[bool, List[dict]]:
        tmdb_key, omdb_key = _load_private_api_keys(self.state_path)
        clean_title = (title or "").strip()
        clean_imdb = (imdb_id or "").strip()
        clean_tmdb = (tmdb_id or "").strip()
        mlower = media_type.lower()
        is_game = mlower in ("game", "videogame")
        is_series = (not is_game) and (mlower in ("tv", "series", "episode"))
        results: List[dict] = []
        seen_keys: set = set()

        if clean_tmdb and tmdb_key:
            ok, exact = self.lookup_metadata(clean_title, year, media_type, tmdb_id=clean_tmdb)
            if ok and exact:
                results.append(exact)
                return True, results

        if clean_imdb:
            ok, exact = self.lookup_metadata(clean_title, year, media_type, imdb_id=clean_imdb)
            if ok and exact:
                results.append(exact)
                return True, results

        if not clean_title:
            return True, []

        # Always include zero-key IMDb matches first/alongside private providers
        imdb_cands = self._search_imdb_suggestions(
            clean_title,
            media_type="game" if is_game else ("tv" if is_series else "movie"),
            year=year,
        )
        for ic in imdb_cands:
            iid = str(ic.get("imdbId") or "")
            if iid and f"imdb:{iid}" not in seen_keys:
                seen_keys.add(f"imdb:{iid}")
                results.append(ic)

        if tmdb_key and not is_game:
            ep = "search/tv" if is_series else "search/movie"
            yq = f"&{'first_air_date_year' if is_series else 'year'}={year}" if year else ""
            res = _http_get_json_safe(
                f"https://api.themoviedb.org/3/{ep}?api_key={quote(tmdb_key)}&query={quote(clean_title)}{yq}&include_adult=false"
            )
            hits = (res or {}).get("results") or []
            if not hits and year:
                res = _http_get_json_safe(
                    f"https://api.themoviedb.org/3/{ep}?api_key={quote(tmdb_key)}&query={quote(clean_title)}&include_adult=false"
                )
                hits = (res or {}).get("results") or []
            if not hits:
                multi = _http_get_json_safe(
                    f"https://api.themoviedb.org/3/search/multi?api_key={quote(tmdb_key)}&query={quote(clean_title)}&include_adult=false"
                )
                hits = [c for c in ((multi or {}).get("results") or []) if c.get("media_type") in ("movie", "tv")]

            for cand in hits[:8]:
                cid = str(cand.get("id") or "")
                kind = cand.get("media_type") or ("tv" if is_series else "movie")
                dedupe = f"tmdb:{kind}:{cid}"
                if not cid or dedupe in seen_keys:
                    continue
                seen_keys.add(dedupe)
                date_str = str(cand.get("release_date") or cand.get("first_air_date") or "")
                yr_val = int(date_str[:4]) if len(date_str) >= 4 and date_str[:4].isdigit() else None
                vote = cand.get("vote_average")
                results.append(
                    {
                        "tmdbId": cid,
                        "imdbId": "",
                        "title": str(cand.get("title") or cand.get("name") or "").strip(),
                        "releaseYear": yr_val,
                        "mediaType": "SERIES" if kind == "tv" else "MOVIE",
                        "overview": str(cand.get("overview") or "").strip(),
                        "posterUrl": f"https://image.tmdb.org/t/p/w342{cand['poster_path']}" if cand.get("poster_path") else "",
                        "backdropUrl": f"https://image.tmdb.org/t/p/w780{cand['backdrop_path']}" if cand.get("backdrop_path") else "",
                        "communityRating": round(float(vote), 1) if vote else None,
                        "providerName": "TMDb",
                    }
                )

        if omdb_key:
            otype = "game" if is_game else ("series" if is_series else "movie")
            yq = f"&y={year}" if year else ""
            search_res = _http_get_json_safe(
                f"https://www.omdbapi.com/?apikey={quote(omdb_key)}&s={quote(clean_title)}&type={otype}{yq}"
            )
            if not ((search_res or {}).get("Search")) and year:
                search_res = _http_get_json_safe(
                    f"https://www.omdbapi.com/?apikey={quote(omdb_key)}&s={quote(clean_title)}"
                )
            for cand in ((search_res or {}).get("Search") or [])[:6]:
                iid = str(cand.get("imdbID") or "").strip()
                if not iid or f"imdb:{iid}" in seen_keys:
                    continue
                seen_keys.add(f"imdb:{iid}")
                poster = str(cand.get("Poster") or "").strip()
                if poster.upper() == "N/A":
                    poster = ""
                elif poster.lower().startswith("http://"):
                    poster = "https://" + poster[7:]
                yr_raw = str(cand.get("Year") or "")[:4]
                raw_t = str(cand.get("Type", "")).lower()
                mapped_omdb_t = "GAME" if raw_t == "game" else ("SERIES" if raw_t == "series" else "MOVIE")
                results.append(
                    {
                        "tmdbId": "",
                        "imdbId": iid,
                        "title": str(cand.get("Title") or "").strip(),
                        "releaseYear": int(yr_raw) if yr_raw.isdigit() else None,
                        "mediaType": mapped_omdb_t,
                        "overview": "",
                        "posterUrl": poster,
                        "backdropUrl": "",
                        "communityRating": None,
                        "providerName": "OMDb",
                    }
                )

        return True, results

    def _fetch_tmdb_details(self, tmdb_key: str, kind: str, hit_id: str, data_saver: bool = False) -> Optional[dict]:
        details = _http_get_json_safe(
            f"https://api.themoviedb.org/3/{kind}/{quote(str(hit_id))}?api_key={quote(tmdb_key)}&append_to_response=credits,external_ids,release_dates,content_ratings"
        )
        if not details or not details.get("id"):
            return None

        p_size = "w342" if data_saver else "w500"
        b_size = "w500" if data_saver else "w780"
        credits = details.get("credits") or {}
        cast = [str(c.get("name", "")).strip() for c in (credits.get("cast") or []) if c.get("name")][:10]
        director = ""
        for cr in credits.get("crew") or []:
            if str(cr.get("job", "")).lower() == "director":
                director = str(cr.get("name", "")).strip()
                break
        if not director:
            created = details.get("created_by") or []
            if created:
                director = str(created[0].get("name", "")).strip()
        date_str = str(details.get("release_date") or details.get("first_air_date") or "")
        vote_avg = details.get("vote_average")

        content_rating = ""
        if kind == "tv":
            cr_list = (details.get("content_ratings") or {}).get("results") or []
            for entry_cr in cr_list:
                if str(entry_cr.get("iso_3166_1") or "").upper() == "US":
                    content_rating = normalize_content_rating(entry_cr.get("rating"))
                    if content_rating:
                        break
            if not content_rating:
                for entry_cr in cr_list:
                    content_rating = normalize_content_rating(entry_cr.get("rating"))
                    if content_rating:
                        break
        else:
            rd_list = (details.get("release_dates") or {}).get("results") or []
            us_rd = next((r for r in rd_list if str(r.get("iso_3166_1") or "").upper() == "US"), None)
            ordered_rd = ([us_rd] if us_rd else []) + rd_list
            for r_country in ordered_rd:
                for rel in (r_country or {}).get("release_dates") or []:
                    content_rating = normalize_content_rating(rel.get("certification"))
                    if content_rating:
                        break
                if content_rating:
                    break

        return {
            "tmdbId": str(details.get("id") or hit_id),
            "title": str(details.get("title") or details.get("name") or "").strip(),
            "mediaType": "SERIES" if kind == "tv" else "MOVIE",
            "posterUrl": f"https://image.tmdb.org/t/p/{p_size}{details['poster_path']}" if details.get("poster_path") else "",
            "backdropUrl": f"https://image.tmdb.org/t/p/{b_size}{details['backdrop_path']}" if details.get("backdrop_path") else "",
            "overview": str(details.get("overview") or "").strip(),
            "releaseYear": int(date_str[:4]) if len(date_str) >= 4 and date_str[:4].isdigit() else None,
            "communityRating": round(float(vote_avg), 1) if vote_avg else None,
            "genres": [str(g.get("name", "")).strip() for g in (details.get("genres") or []) if g.get("name")],
            "cast": cast,
            "director": director,
            "imdbId": str((details.get("external_ids") or {}).get("imdb_id") or "").strip(),
            "contentRating": content_rating,
            "providerName": "TMDb",
        }

    def _lookup_tmdb(
        self,
        tmdb_key: str,
        title: str,
        year: Optional[int],
        is_series: bool,
        data_saver: bool,
    ) -> Optional[dict]:
        ep = "search/tv" if is_series else "search/movie"
        yq = f"&{'first_air_date_year' if is_series else 'year'}={year}" if year else ""
        res = _http_get_json_safe(
            f"https://api.themoviedb.org/3/{ep}?api_key={quote(tmdb_key)}&query={quote(title)}{yq}&include_adult=false"
        )
        hits = (res or {}).get("results") or []
        kind = "tv" if is_series else "movie"
        if not hits and year:
            res = _http_get_json_safe(
                f"https://api.themoviedb.org/3/{ep}?api_key={quote(tmdb_key)}&query={quote(title)}&include_adult=false"
            )
            hits = (res or {}).get("results") or []
        if not hits:
            multi = _http_get_json_safe(
                f"https://api.themoviedb.org/3/search/multi?api_key={quote(tmdb_key)}&query={quote(title)}&include_adult=false"
            )
            for cand in (multi or {}).get("results") or []:
                if cand.get("media_type") in ("movie", "tv"):
                    hits = [cand]
                    kind = cand["media_type"]
                    break
        if not hits:
            return None

        hit_id = hits[0].get("id")
        if not hit_id:
            return None
        return self._fetch_tmdb_details(tmdb_key, kind, str(hit_id), data_saver=data_saver)

    def _parse_omdb_response(self, res: Optional[dict]) -> Optional[dict]:
        if not res or str(res.get("Response", "")).lower() != "true":
            return None

        def clean(val: object) -> str:
            s = str(val or "").strip()
            return "" if s.upper() == "N/A" else s

        poster = clean(res.get("Poster"))
        if poster.lower().startswith("http://"):
            poster = "https://" + poster[7:]
        yr = clean(res.get("Year"))[:4]
        rt = clean(res.get("imdbRating"))
        raw_type = clean(res.get("Type")).lower()
        mapped_t = "GAME" if raw_type == "game" else ("SERIES" if raw_type == "series" else ("EPISODE" if raw_type == "episode" else "MOVIE"))
        return {
            "title": clean(res.get("Title")),
            "mediaType": mapped_t,
            "posterUrl": poster,
            "backdropUrl": "",
            "overview": clean(res.get("Plot")),
            "releaseYear": int(yr) if yr.isdigit() else None,
            "communityRating": float(rt) if rt.replace(".", "", 1).isdigit() else None,
            "genres": [x.strip() for x in clean(res.get("Genre")).split(",") if x.strip()],
            "cast": [x.strip() for x in clean(res.get("Actors")).split(",") if x.strip()][:10],
            "director": clean(res.get("Director")),
            "imdbId": clean(res.get("imdbID")),
            "contentRating": normalize_content_rating(clean(res.get("Rated"))),
            "providerName": "OMDb",
        }

    def _lookup_omdb_by_id(self, omdb_key: str, imdb_id: str) -> Optional[dict]:
        res = _http_get_json_safe(
            f"https://www.omdbapi.com/?apikey={quote(omdb_key)}&i={quote(imdb_id)}&plot=full"
        )
        return self._parse_omdb_response(res)

    def _lookup_omdb(
        self,
        omdb_key: str,
        title: str,
        year: Optional[int],
        is_series: bool,
        media_kind: Optional[str] = None,
    ) -> Optional[dict]:
        otype = media_kind if media_kind else ("series" if is_series else "movie")
        yq = f"&y={year}" if year else ""
        res = _http_get_json_safe(
            f"https://www.omdbapi.com/?apikey={quote(omdb_key)}&t={quote(title)}&type={otype}{yq}&plot=full"
        )
        if (not res or str(res.get("Response", "")).lower() != "true") and year:
            res = _http_get_json_safe(
                f"https://www.omdbapi.com/?apikey={quote(omdb_key)}&t={quote(title)}&plot=full"
            )
        if not res or str(res.get("Response", "")).lower() != "true":
            search_res = _http_get_json_safe(
                f"https://www.omdbapi.com/?apikey={quote(omdb_key)}&s={quote(title)}{yq}"
            )
            hits = (search_res or {}).get("Search") or []
            if hits and hits[0].get("imdbID"):
                res = _http_get_json_safe(
                    f"https://www.omdbapi.com/?apikey={quote(omdb_key)}&i={quote(str(hits[0]['imdbID']))}&plot=full"
                )
        return self._parse_omdb_response(res)

    def enrich_item_metadata(self, item_id: str, force: bool = False) -> Tuple[bool, Optional[dict]]:
        with self.lock:
            entry = self.by_id.get(item_id)
            existing = dict(self.metadata_by_id.get(item_id) or {})
        if not entry or entry.get("mediaType") == "AUDIO":
            return False, None
        if not force and existing.get("isManualOverride"):
            return True, existing

        query_title, query_year, query_kind = _parse_media_query(entry)
        configured, meta = self.lookup_metadata(
            query_title,
            query_year,
            query_kind,
            imdb_id=entry.get("imdbId") or None,
            season=entry.get("seasonNumber"),
            episode=entry.get("episodeNumber"),
        )
        if not configured:
            return False, None
        if not meta:
            return True, None

        saved = dict(meta)
        if entry.get("mediaType") == "EPISODE":
            saved["mediaType"] = "EPISODE"
            if not saved.get("title"):
                saved["title"] = entry.get("title", "")
        saved["isManualOverride"] = False
        saved["updatedAt"] = int(time.time() * 1000)

        with self.lock:
            self.metadata_by_id[item_id] = saved
            self._save_state()
        return True, saved

    def trigger_background_enrichment(self, force: bool = False) -> None:
        with self.lock:
            if self._enrich_thread is not None and self._enrich_thread.is_alive():
                return
            items_snapshot = list(self.catalog)
            meta_snapshot = dict(self.metadata_by_id)

        def worker() -> None:
            updated_count = 0
            for entry in items_snapshot:
                if entry.get("mediaType") == "AUDIO":
                    continue
                iid = entry["id"]
                existing = meta_snapshot.get(iid) or {}
                if existing.get("isManualOverride"):
                    continue
                needs_ep_img = entry.get("mediaType") == "EPISODE" and (
                    not existing.get("backdropUrl")
                    or (
                        existing.get("seriesPosterUrl")
                        and str(existing.get("backdropUrl") or "").lower() == str(existing.get("seriesPosterUrl") or "").lower()
                    )
                )
                if not force and not needs_ep_img and (existing.get("posterUrl") and (entry.get("mediaType") != "EPISODE" or existing.get("title"))):
                    continue
                configured, matched = self.enrich_item_metadata(iid, force=force)
                if not configured:
                    break
                if matched:
                    updated_count += 1
                time.sleep(0.15)
            if updated_count > 0:
                self.log_event(f"Auto-matched IMDb/TMDb/OMDb metadata for {updated_count} titles")

        t = threading.Thread(target=worker, daemon=True)
        with self.lock:
            self._enrich_thread = t
        t.start()

    def apply_item_metadata(self, item_id: str, payload: dict, manual: bool = True) -> Optional[dict]:
        with self.lock:
            entry = self.by_id.get(item_id)
            if not entry:
                return None
            existing = dict(self.metadata_by_id.get(item_id) or {})

        # If candidate only has tmdbId / imdbId (from search preview), fetch full details first
        if payload.get("fetchFullDetails") and (payload.get("tmdbId") or payload.get("imdbId")):
            mtype = str(payload.get("mediaType") or entry.get("mediaType") or "MOVIE")
            kind_str = "game" if mtype.upper() == "GAME" else ("tv" if mtype.upper() in ("SERIES", "EPISODE", "TV") else "movie")
            ok, full = self.lookup_metadata(
                str(payload.get("title") or entry.get("title") or ""),
                payload.get("releaseYear"),
                kind_str,
                tmdb_id=str(payload.get("tmdbId") or ""),
                imdb_id=str(payload.get("imdbId") or ""),
                season=entry.get("seasonNumber"),
                episode=entry.get("episodeNumber"),
            )
            if ok and full:
                merged_payload = dict(full)
                if entry.get("mediaType") == "EPISODE":
                    merged_payload["mediaType"] = "EPISODE"
                    if not merged_payload.get("title"):
                        merged_payload["title"] = entry.get("title", "")
                payload = merged_payload

        def as_str_list(val: object) -> List[str]:
            if isinstance(val, list):
                return [str(x).strip() for x in val if str(x).strip()]
            if isinstance(val, str):
                return [x.strip() for x in val.split(",") if x.strip()]
            return []

        yr_raw = payload.get("releaseYear")
        yr_val: Optional[int] = None
        if yr_raw is not None and str(yr_raw).strip().isdigit():
            yr_val = int(str(yr_raw).strip())

        rt_raw = payload.get("communityRating")
        rt_val: Optional[float] = None
        try:
            if rt_raw is not None and str(rt_raw).strip():
                rt_val = round(float(rt_raw), 1)
        except Exception:
            rt_val = None

        next_meta = {
            "title": str(payload.get("title") if "title" in payload else existing.get("title") or "").strip(),
            "mediaType": str(payload.get("mediaType") or existing.get("mediaType") or entry.get("mediaType") or "").strip(),
            "posterUrl": str(payload.get("posterUrl") if "posterUrl" in payload else existing.get("posterUrl") or "").strip(),
            "backdropUrl": str(payload.get("backdropUrl") if "backdropUrl" in payload else existing.get("backdropUrl") or "").strip(),
            "seriesPosterUrl": str(payload.get("seriesPosterUrl") if "seriesPosterUrl" in payload else existing.get("seriesPosterUrl") or "").strip(),
            "seriesOverview": str(payload.get("seriesOverview") if "seriesOverview" in payload else existing.get("seriesOverview") or "").strip(),
            "overview": str(payload.get("overview") if "overview" in payload else existing.get("overview") or "").strip(),
            "releaseYear": yr_val if yr_val is not None else existing.get("releaseYear"),
            "communityRating": rt_val if rt_val is not None else existing.get("communityRating"),
            "genres": as_str_list(payload.get("genres")) if "genres" in payload else existing.get("genres", []),
            "cast": as_str_list(payload.get("cast"))[:12] if "cast" in payload else existing.get("cast", []),
            "director": str(payload.get("director") if "director" in payload else existing.get("director") or "").strip(),
            "imdbId": str(payload.get("imdbId") if "imdbId" in payload else existing.get("imdbId") or "").strip(),
            "tmdbId": str(payload.get("tmdbId") if "tmdbId" in payload else existing.get("tmdbId") or "").strip(),
            "contentRating": normalize_content_rating(payload.get("contentRating") if "contentRating" in payload else existing.get("contentRating")),
            "providerName": str(payload.get("providerName") or ("Manual Edit" if manual else "Auto")).strip(),
            "isManualOverride": bool(manual),
            "updatedAt": int(time.time() * 1000),
        }

        with self.lock:
            self.metadata_by_id[item_id] = next_meta
            self._save_state()
        self.log_event(f"Updated metadata for '{entry['title']}' ({next_meta.get('providerName', 'Manual')})")
        return next_meta

    def reset_item_metadata(self, item_id: str) -> Optional[dict]:
        with self.lock:
            entry = self.by_id.get(item_id)
            if not entry:
                return None
            self.metadata_by_id.pop(item_id, None)
            self._save_state()
        if entry.get("mediaType") != "AUDIO":
            _, fresh = self.enrich_item_metadata(item_id, force=True)
            return fresh
        return None

    def build_public_items(self, include_peers: bool = True, dedupe: bool = False) -> List[dict]:
        with self.lock:
            # Map seriesName -> shared show poster / overview so episodes share show art seamlessly
            series_poster_map: Dict[str, str] = {}
            series_overview_map: Dict[str, str] = {}
            series_rating_map: Dict[str, str] = {}
            for e in self.catalog:
                sn = (e.get("seriesName") or "").strip().lower()
                if not sn:
                    continue
                m = self.metadata_by_id.get(e["id"], {})
                sp = (m.get("seriesPosterUrl") or m.get("posterUrl") or e.get("posterUrl") or "").strip()
                so = (m.get("seriesOverview") or "").strip()
                sr = normalize_content_rating(m.get("contentRating"))
                if sp and sn not in series_poster_map:
                    series_poster_map[sn] = sp
                if so and sn not in series_overview_map:
                    series_overview_map[sn] = so
                if sr and sn not in series_rating_map:
                    series_rating_map[sn] = sr

            items = []
            for entry in self.catalog:
                prog = self.progress.get(entry["id"], {})
                meta = self.metadata_by_id.get(entry["id"], {})
                item_out = {
                    k: v
                    for k, v in entry.items()
                    if k not in ("filePath", "folderRoot", "posterPath", "backdropPath")
                }
                if meta:
                    if meta.get("title"):
                        item_out["title"] = meta["title"]
                    if meta.get("mediaType") and meta["mediaType"] in ("MOVIE", "SERIES", "EPISODE", "VIDEO", "GAME"):
                        item_out["mediaType"] = meta["mediaType"]
                    if meta.get("posterUrl"):
                        item_out["posterUrl"] = meta["posterUrl"]
                    if meta.get("backdropUrl"):
                        item_out["backdropUrl"] = meta["backdropUrl"]
                    if meta.get("overview"):
                        item_out["overview"] = meta["overview"]
                    if meta.get("releaseYear"):
                        item_out["releaseYear"] = meta["releaseYear"]
                    if meta.get("communityRating") is not None:
                        item_out["communityRating"] = meta["communityRating"]
                    if meta.get("genres"):
                        item_out["genres"] = list(meta["genres"])
                    if meta.get("cast"):
                        item_out["cast"] = list(meta["cast"])
                    if meta.get("director"):
                        item_out["director"] = meta["director"]
                    if meta.get("imdbId"):
                        item_out["imdbId"] = meta["imdbId"]
                    item_out["contentRating"] = normalize_content_rating(meta.get("contentRating"))
                    item_out["metadataProvider"] = meta.get("providerName", "")
                    item_out["isMetadataManual"] = bool(meta.get("isManualOverride", False))
                    item_out["metadataUpdatedAt"] = meta.get("updatedAt", 0)
                else:
                    item_out["cast"] = []
                    item_out["director"] = ""
                    item_out["imdbId"] = entry.get("imdbId") or ""
                    item_out["communityRating"] = None
                    item_out["contentRating"] = normalize_content_rating(entry.get("contentRating"))
                    item_out["metadataProvider"] = ""
                    item_out["isMetadataManual"] = False
                    item_out["metadataUpdatedAt"] = 0

                sn_key = (entry.get("seriesName") or "").strip().lower()
                if sn_key:
                    if not item_out.get("contentRating") and series_rating_map.get(sn_key):
                        item_out["contentRating"] = series_rating_map[sn_key]
                    item_out["seriesPosterUrl"] = (
                        (meta.get("seriesPosterUrl") if meta else "")
                        or series_poster_map.get(sn_key, "")
                        or item_out.get("posterUrl", "")
                    )
                    if not item_out.get("posterUrl") and item_out["seriesPosterUrl"]:
                        item_out["posterUrl"] = item_out["seriesPosterUrl"]
                    if (meta and meta.get("seriesOverview")) or series_overview_map.get(sn_key):
                        item_out["seriesOverview"] = (meta.get("seriesOverview") if meta else "") or series_overview_map.get(sn_key, "")
                    if item_out.get("mediaType") == "EPISODE":
                        s_ref = (item_out.get("seriesPosterUrl") or "").strip().lower()
                        ep_bd = (item_out.get("backdropUrl") or "").strip()
                        if s_ref and ep_bd.lower() == s_ref:
                            item_out["backdropUrl"] = f"/api/artwork/{entry['id']}?kind=backdrop" if entry.get("backdropPath") else ""

                sub_found = self._find_subtitle_for_item(entry["id"], entry.get("filePath", ""))
                item_out["hasSubtitles"] = sub_found is not None
                item_out["subtitleUrl"] = f"/api/items/{quote(entry['id'], safe='')}/subtitles" if sub_found else ""
                item_out["subtitleLabel"] = sub_found[1] if sub_found else ""

                item_out["originalTitle"] = entry.get("title", "")
                if item_out.get("mediaType") == "GAME":
                    item_out["syncKey"] = self._compute_game_sync_key(
                        item_out.get("title") or entry.get("title") or "",
                        item_out.get("romSystem") or "nes",
                    )
                item_out["durationMs"] = prog.get("durationMs") or entry.get("durationMs", 0)
                item_out["playbackPositionMs"] = prog.get("playbackPositionMs", 0)
                item_out["isFavorite"] = prog.get("isFavorite", False)
                item_out["watchStatus"] = prog.get("watchStatus", "UNWATCHED")
                item_out["playCount"] = prog.get("playCount", 0)
                item_out["lastPlayedAt"] = prog.get("lastPlayedAt", 0)
                item_out["originServerId"] = self.server_id
                item_out["originServerName"] = self.server_name
                item_out["originItemId"] = entry["id"]
                item_out["isFederatedPeer"] = False
                items.append(item_out)
        if include_peers:
            items.extend(self.peers.build_peer_public_items())
        if dedupe:
            items = self.peers.deduplicate_items_for_web(items)
        return items

    def get_public_items(self) -> List[dict]:
        return self.build_public_items()

    def update_progress(
        self,
        item_id: str,
        position_ms: Optional[int] = None,
        duration_ms: Optional[int] = None,
        watch_status: Optional[str] = None,
    ) -> None:
        with self.lock:
            prog = self.progress.setdefault(item_id, {})
            if position_ms is not None:
                prog["playbackPositionMs"] = int(position_ms)
            if duration_ms is not None and duration_ms > 0:
                prog["durationMs"] = int(duration_ms)
            if watch_status is not None:
                prog["watchStatus"] = str(watch_status)
            prog["lastPlayedAt"] = int(time.time() * 1000)
            self._save_state()

    def toggle_favorite(self, item_id: str, is_favorite: bool) -> None:
        with self.lock:
            prog = self.progress.setdefault(item_id, {})
            prog["isFavorite"] = bool(is_favorite)
            self._save_state()

    def set_watched(self, item_id: str, watch_status: str) -> None:
        with self.lock:
            prog = self.progress.setdefault(item_id, {})
            prog["watchStatus"] = str(watch_status)
            if prog.get("watchStatus") == "WATCHED":
                prog["playCount"] = int(prog.get("playCount", 0)) + 1
            self._save_state()

    def get_update_status(self) -> dict:
        with self.lock:
            out = dict(self.update_state)
            out["currentVersion"] = APP_VERSION
            out["autoCheckUpdates"] = self.auto_check_updates
            out["lastCheckedAt"] = self.last_update_check_at
            out["dismissed"] = bool(out.get("releaseStamp")) and (out.get("releaseStamp") == self.dismissed_update_stamp)
            return out

    def set_update_preferences(
        self,
        auto_check: Optional[bool] = None,
        dismiss_stamp: Optional[str] = None,
    ) -> dict:
        with self.lock:
            if auto_check is not None:
                self.auto_check_updates = bool(auto_check)
            if dismiss_stamp is not None:
                self.dismissed_update_stamp = str(dismiss_stamp).strip()
            self._save_state()
        return self.get_update_status()

    def check_github_updates(self, manual: bool = False) -> dict:
        if not self._update_lock.acquire(blocking=manual):
            return self.get_update_status()
        try:
            with self.lock:
                self.update_state["status"] = "checking"
                self.update_state["error"] = ""
                if manual:
                    self.dismissed_update_stamp = ""
            api_url = f"https://api.github.com/repos/{DEFAULT_GITHUB_REPO}/releases?per_page=8"
            raw = _http_get_json_any_safe(api_url, {"Accept": "application/vnd.github+json"})
            if not isinstance(raw, list) or not raw:
                latest_rel = _http_get_json_any_safe(
                    f"https://api.github.com/repos/{DEFAULT_GITHUB_REPO}/releases/latest",
                    {"Accept": "application/vnd.github+json"},
                )
                if isinstance(latest_rel, dict):
                    raw = [latest_rel]
            if not isinstance(raw, list):
                with self.lock:
                    self.update_state["status"] = "error"
                    self.update_state["error"] = "Unable to reach GitHub Releases API."
                    self.update_state["message"] = "Could not reach GitHub API (you can still click Download & Install Latest)."
                return self.get_update_status()

            install_kind = _detect_linux_install_kind()
            preferred_asset = "LootStreamHost-Linux.deb" if install_kind == "deb" else "LootStreamHost-Linux.run"
            fallback_asset = "LootStreamHost-Linux.run" if install_kind == "deb" else "LootStreamHost-Linux.deb"
            local_sem = _parse_semver_tuple(APP_VERSION) or (1, 4, 0)
            local_epoch = _local_host_build_epoch()

            chosen_rel = None
            chosen_asset = None
            for rel in raw:
                if not isinstance(rel, dict) or rel.get("draft") or rel.get("prerelease"):
                    continue
                assets = rel.get("assets") or []
                asset_map = {
                    str(a.get("name") or ""): a
                    for a in assets
                    if isinstance(a, dict) and a.get("browser_download_url")
                }
                cand_asset = asset_map.get(preferred_asset) or asset_map.get(fallback_asset)
                if cand_asset is not None:
                    chosen_rel = rel
                    chosen_asset = cand_asset
                    break
                if chosen_rel is None:
                    chosen_rel = rel

            now_sec = int(time.time())
            if chosen_rel is None:
                with self.lock:
                    self.last_update_check_at = now_sec
                    self.update_state.update(
                        {
                            "status": "up_to_date",
                            "installKind": install_kind,
                            "updateAvailable": False,
                            "lastCheckedAt": now_sec,
                            "message": f"You are running LootStream v{APP_VERSION}.",
                            "error": "",
                        }
                    )
                    self._save_state()
                return self.get_update_status()

            tag = str(chosen_rel.get("tag_name") or "").strip()
            rel_name = str(chosen_rel.get("name") or tag or "Latest Release").strip()
            rel_notes = str(chosen_rel.get("body") or "").strip()
            rel_url = str(chosen_rel.get("html_url") or f"https://github.com/{DEFAULT_GITHUB_REPO}/releases").strip()
            published_at = str(chosen_rel.get("published_at") or "").strip()
            asset_name = str(chosen_asset.get("name") or "") if chosen_asset else ""
            asset_url = str(chosen_asset.get("browser_download_url") or "") if chosen_asset else ""
            asset_size = int(chosen_asset.get("size") or 0) if chosen_asset else 0
            asset_updated = str((chosen_asset or {}).get("updated_at") or published_at or chosen_rel.get("id") or "")

            remote_sem = _parse_semver_tuple(tag)
            with self.lock:
                installed_stamp = self.installed_update_stamp
            if remote_sem is not None:
                release_stamp = tag
                is_newer = (remote_sem > local_sem) and (release_stamp != installed_stamp)
            else:
                release_stamp = f"{tag}:{asset_updated}"
                remote_epoch = _parse_iso_utc_epoch(asset_updated or published_at)
                is_newer = bool(asset_url) and (remote_epoch > local_epoch + 300.0) and (release_stamp != installed_stamp)

            msg = (
                f"Update available: {rel_name} ({asset_name or tag})"
                if is_newer
                else f"LootStream Linux Host v{APP_VERSION} is up to date."
            )
            with self.lock:
                self.last_update_check_at = now_sec
                self.update_state.update(
                    {
                        "status": "update_available" if is_newer else "up_to_date",
                        "installKind": install_kind,
                        "autoCheckUpdates": self.auto_check_updates,
                        "updateAvailable": is_newer,
                        "latestTag": tag,
                        "releaseName": rel_name,
                        "releaseNotes": rel_notes[:2000],
                        "releaseUrl": rel_url,
                        "assetName": asset_name,
                        "assetUrl": asset_url,
                        "assetSize": asset_size,
                        "publishedAt": published_at,
                        "releaseStamp": release_stamp,
                        "lastCheckedAt": now_sec,
                        "message": msg,
                        "error": "",
                    }
                )
                self._save_state()
            if is_newer:
                self.log_event(f"GitHub update available: {rel_name}")
            elif manual:
                self.log_event(f"Checked GitHub Releases: up to date (v{APP_VERSION})")
            return self.get_update_status()
        finally:
            self._update_lock.release()

    def trigger_background_update_check(self, delay_sec: float = 2.0, force: bool = False) -> None:
        with self.lock:
            if not force and not self.auto_check_updates:
                return
            if not force and self.last_update_check_at > 0 and (time.time() - self.last_update_check_at) < UPDATE_CHECK_INTERVAL_SEC:
                return

        def worker() -> None:
            if delay_sec > 0:
                time.sleep(delay_sec)
            self.check_github_updates(manual=False)

        threading.Thread(target=worker, daemon=True).start()

    def install_github_update(self) -> Tuple[bool, dict]:
        status = self.get_update_status()
        if not status.get("assetUrl"):
            status = self.check_github_updates(manual=True)
        install_kind = str(status.get("installKind") or _detect_linux_install_kind())
        preferred_asset = "LootStreamHost-Linux.deb" if install_kind == "deb" else "LootStreamHost-Linux.run"
        asset_url = str(status.get("assetUrl") or "")
        asset_name = str(status.get("assetName") or "")
        release_url = str(status.get("releaseUrl") or f"https://github.com/{DEFAULT_GITHUB_REPO}/releases")
        release_stamp = str(status.get("releaseStamp") or "")
        if not asset_url:
            asset_url = f"https://github.com/{DEFAULT_GITHUB_REPO}/releases/latest/download/{preferred_asset}"
            asset_name = preferred_asset
            if not release_stamp:
                release_stamp = "latest-direct"
        if not (
            asset_url.startswith("https://github.com/")
            or asset_url.startswith("https://objects.githubusercontent.com/")
        ):
            return False, {"ok": False, "error": "No Linux installer asset URL found on GitHub Release.", "releaseUrl": release_url}

        with self.lock:
            self.update_state["status"] = "installing"
            self.update_state["message"] = f"Downloading {asset_name}..."

        suffix = ".deb" if asset_name.endswith(".deb") else ".run"
        fd, tmp_path = tempfile.mkstemp(prefix="LootStreamHost-Update-", suffix=suffix)
        os.close(fd)
        try:
            req = UrlRequest(asset_url, headers={"User-Agent": f"LootStream-LinuxHost/{APP_VERSION}"})
            with urlopen(req, timeout=90) as resp, open(tmp_path, "wb") as out_f:
                while True:
                    chunk = resp.read(65536)
                    if not chunk:
                        break
                    out_f.write(chunk)
            with open(tmp_path, "rb") as chk:
                head = chk.read(16)
            if suffix == ".deb" and not head.startswith(b"!<arch>"):
                raise ValueError("Downloaded file is not a valid .deb package.")
            if suffix == ".run" and not head.startswith(b"#!"):
                raise ValueError("Downloaded file is not a valid .run installer.")
        except Exception as exc:
            try:
                os.remove(tmp_path)
            except OSError:
                pass
            with self.lock:
                self.update_state["status"] = "error"
                self.update_state["error"] = f"Download failed: {exc}"
            return False, {"ok": False, "error": f"Download failed: {exc}", "releaseUrl": release_url}

        if suffix == ".run":
            try:
                os.chmod(tmp_path, 0o755)
                res = subprocess.run(
                    [tmp_path, "--install-only", "--silent", "--skip-deps"],
                    capture_output=True,
                    text=True,
                    timeout=180,
                )
                try:
                    os.remove(tmp_path)
                except OSError:
                    pass
                if res.returncode != 0:
                    err_msg = (res.stderr or res.stdout or "Installer returned an error").strip()[:300]
                    with self.lock:
                        self.update_state["status"] = "error"
                        self.update_state["error"] = err_msg
                    return False, {"ok": False, "error": err_msg, "releaseUrl": release_url}

                with self.lock:
                    self.installed_update_stamp = release_stamp
                    self.update_state["status"] = "up_to_date"
                    self.update_state["updateAvailable"] = False
                    self.update_state["error"] = ""
                    self.update_state["message"] = "Updated cleanly! Restarting LootStream Host..."
                    self._save_state()

                self.log_event(f"Installed GitHub update ({status.get('releaseName') or status.get('latestTag')})")
                if shutil.which("systemctl"):
                    try:
                        svc = subprocess.run(
                            ["systemctl", "--user", "is-active", "lootstream-host.service"],
                            capture_output=True,
                            text=True,
                            timeout=3,
                        )
                        if svc.returncode == 0:
                            subprocess.Popen(
                                ["bash", "-c", "sleep 1 && systemctl --user restart lootstream-host.service"],
                                stdout=subprocess.DEVNULL,
                                stderr=subprocess.DEVNULL,
                                start_new_session=True,
                            )
                    except Exception:
                        pass

                relaunch_cb = self._relaunch_callback
                if relaunch_cb is not None:
                    threading.Timer(0.8, relaunch_cb).start()
                return True, {
                    "ok": True,
                    "restarting": relaunch_cb is not None,
                    "message": "LootStream Host updated! Reloading application..." if relaunch_cb else "LootStream Host updated cleanly! Relaunch to use the latest build.",
                }
            except Exception as exc:
                return False, {"ok": False, "error": str(exc), "releaseUrl": release_url}

        # .deb install requires elevated privileges (pkexec in GUI session)
        if (os.environ.get("DISPLAY") or os.environ.get("WAYLAND_DISPLAY")) and shutil.which("pkexec"):
            try:
                res = subprocess.run(
                    ["pkexec", "apt-get", "install", "-y", tmp_path],
                    capture_output=True,
                    text=True,
                    timeout=180,
                )
                try:
                    os.remove(tmp_path)
                except OSError:
                    pass
                if res.returncode == 0:
                    with self.lock:
                        self.installed_update_stamp = release_stamp
                        self.update_state["status"] = "up_to_date"
                        self.update_state["updateAvailable"] = False
                        self.update_state["error"] = ""
                        self.update_state["message"] = "Debian package updated! Restarting LootStream Host..."
                        self._save_state()
                    self.log_event("Installed updated .deb package from GitHub Releases")
                    relaunch_cb = self._relaunch_callback
                    if relaunch_cb is not None:
                        threading.Timer(0.8, relaunch_cb).start()
                    return True, {
                        "ok": True,
                        "restarting": relaunch_cb is not None,
                        "message": "Updated Debian package cleanly! Relaunching..." if relaunch_cb else "Updated cleanly! Please restart LootStream Host.",
                    }
            except Exception:
                pass

        return True, {
            "ok": True,
            "manualRequired": True,
            "downloadedPath": tmp_path,
            "releaseUrl": release_url,
            "message": f"Downloaded {asset_name} to {tmp_path}. Run: sudo apt install -y {tmp_path}",
        }


class LootStreamLinuxHandler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, format: str, *args) -> None:
        pass

    @property
    def store(self) -> LinuxHostStore:
        return self.server.store  # type: ignore[attr-defined]

    def _is_local_loopback(self) -> bool:
        return self.client_address[0] in ("127.0.0.1", "::1", "::ffff:127.0.0.1")

    def _send_json(self, status: int, payload: dict) -> None:
        body = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def _send_raw_bytes(self, status: int, content_type: str, data: bytes) -> None:
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(data)

    def _send_static_file(self, file_path: Path) -> None:
        if not file_path.is_file():
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        ext = file_path.suffix.lower()
        mime = MIME_MAP.get(ext) or mimetypes.guess_type(str(file_path))[0] or "application/octet-stream"
        content_type = f"{mime}; charset=utf-8" if mime.startswith("text/") or ext in (".js", ".json") else mime
        data = file_path.read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def _read_raw_body(self) -> bytes:
        length = int(self.headers.get("Content-Length", "0") or "0")
        if length <= 0:
            return b""
        return self.rfile.read(length)

    def _read_json_body(self) -> dict:
        raw_bytes = self._read_raw_body()
        if not raw_bytes:
            return {}
        raw = raw_bytes.decode("utf-8", errors="replace")
        try:
            return json.loads(raw) if raw.strip() else {}
        except Exception:
            return {}

    def _query_token(self, parsed) -> str:
        qs = parse_qs(parsed.query)
        return (qs.get("token") or [""])[0].strip()

    def _is_request_authorized(self, parsed) -> bool:
        return self.store.is_authorized(self.headers.get("Authorization"), self._query_token(parsed))

    def _is_request_token_valid(self, parsed) -> bool:
        return self.store.is_valid_token(self.headers.get("Authorization"), self._query_token(parsed))

    def do_HEAD(self) -> None:
        parsed = urlparse(self.path)
        if parsed.path.startswith("/api/peer/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self.send_response(401)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            self.store.peers.proxy_peer_request(self, self.path, method="HEAD")
            return
        if parsed.path.startswith("/api/iptv/stream/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self.send_response(401)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            ch_id = unquote(parsed.path[len("/api/iptv/stream/") :]).strip("/")
            ch = self.store.dvr.get_channel(ch_id)
            if not ch or not ch.get("streamUrl"):
                self.send_response(404)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            self.send_response(200)
            self.send_header("Content-Type", "video/mp4")
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            return
        if parsed.path.startswith("/api/dvr/recordings/") and parsed.path.endswith("/stream"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self.send_response(401)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            rec_id = unquote(parsed.path[len("/api/dvr/recordings/") : -len("/stream")]).strip("/")
            rec = self.store.dvr.get_recording(rec_id)
            if not rec or not rec.get("filePath") or not os.path.isfile(str(rec.get("filePath"))):
                self.send_response(404)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            qs = parse_qs(parsed.query)
            fake_entry = {
                "id": rec["id"],
                "title": rec.get("title") or "DVR Recording",
                "mediaType": "VIDEO",
                "filePath": rec["filePath"],
            }
            self._serve_file_entry(fake_entry, head_only=True, extract_rom=False, query=qs)
            return
        if parsed.path.startswith("/api/stream/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self.send_response(401)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            qs = parse_qs(parsed.query)
            extract_rom = (qs.get("extract") or [""])[0].lower() == "rom"
            self._serve_stream(parsed.path, head_only=True, extract_rom=extract_rom, query=qs)
        else:
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()

    def do_GET(self) -> None:
        parsed = urlparse(self.path)
        path = parsed.path

        # Desktop Web UI assets
        if path in ("/", "/index.html"):
            self._send_static_file(WEB_DIR / "index.html")
            return
        if path == "/styles.css":
            self._send_static_file(WEB_DIR / "styles.css")
            return
        if path == "/app.js":
            self._send_static_file(WEB_DIR / "app.js")
            return
        if path == "/d3.v7.min.js":
            self._send_static_file(WEB_DIR / "d3.v7.min.js")
            return
        if path.startswith("/emulator/"):
            rel_sub = unquote(path[len("/emulator/") :]).lstrip("/")
            emu_root = (WEB_DIR / "emulator").resolve()
            try:
                candidate = (emu_root / rel_sub).resolve()
                candidate.relative_to(emu_root)
            except Exception:
                self.send_response(403)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            self._send_static_file(candidate)
            return
        if path in ("/lootstream-host.svg", "/favicon.ico"):
            self._send_static_file(APP_DIR / "lootstream-host.svg")
            return
        if path == "/lootstream-host.png":
            self._send_static_file(APP_DIR / "lootstream-host.png")
            return

        # Android + Host Shared API
        if path == "/api/info":
            profiles_payload = self.store.get_profiles_payload()
            transcode_payload = self.store.get_transcode_payload(refresh=False)
            peers_payload = self.store.peers.get_state_payload()
            with self.store.lock:
                self._send_json(
                    200,
                    {
                        "serverId": self.store.server_id,
                        "serverName": self.store.server_name,
                        "version": APP_VERSION,
                        "hostPlatform": "Linux",
                        "port": self.store.port,
                        "useHttps": self.store.https_active,
                        "requiresPin": bool(self.store.pin),
                        "itemCount": len(self.store.catalog),
                        "unifiedHostCount": peers_payload.get("totalHostCount", 1),
                        "profiles": profiles_payload["profiles"],
                        "activeProfileId": profiles_payload["activeProfileId"],
                        "profileSetupCompleted": profiles_payload["profileSetupCompleted"],
                        "transcode": transcode_payload,
                    },
                )
            return

        if path == "/api/network/probe":
            qs = parse_qs(parsed.query)
            raw_bytes = (qs.get("bytes") or ["0"])[0]
            try:
                probe_bytes = max(0, min(2 * 1024 * 1024, int(raw_bytes)))
            except Exception:
                probe_bytes = 0
            if probe_bytes > 0 and not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            if probe_bytes <= 0:
                _, active_streams, _ = self.store.is_stream_busy(cooldown_sec=0.0)
                self._send_json(
                    200,
                    {
                        "ok": True,
                        "serverId": self.store.server_id,
                        "serverTimeMs": int(time.time() * 1000),
                        "activeStreams": active_streams,
                    },
                )
                return
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Content-Length", str(probe_bytes))
            self.send_header("Cache-Control", "no-store, no-cache, must-revalidate")
            self.send_header("X-LootStream-Probe-Bytes", str(probe_bytes))
            self.end_headers()
            chunk = b"\x55\xAA" * 32768  # 64 KiB incompressible-ish alternating pattern
            remaining = probe_bytes
            try:
                while remaining > 0:
                    to_send = chunk if remaining >= len(chunk) else chunk[:remaining]
                    self.wfile.write(to_send)
                    remaining -= len(to_send)
                self.wfile.flush()
            except Exception:
                pass
            return

        if path == "/api/transcode/capabilities":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            qs = parse_qs(parsed.query)
            do_refresh = (qs.get("refresh") or ["0"])[0] in ("1", "true", "yes")
            self._send_json(200, self.store.get_transcode_payload(refresh=do_refresh))
            return

        if path == "/api/library":
            if not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            qs = parse_qs(parsed.query)
            local_only = (qs.get("localOnly") or ["0"])[0] in ("1", "true", "yes")
            items = self.store.build_public_items(include_peers=not local_only, dedupe=False)
            profiles_payload = self.store.get_profiles_payload()
            peers_payload = self.store.peers.get_state_payload()
            with self.store.lock:
                watch_events = [dict(e) for e in self.store.watch_events]
            self._send_json(
                200,
                {
                    "serverId": self.store.server_id,
                    "serverName": self.store.server_name,
                    "profiles": profiles_payload["profiles"],
                    "activeProfileId": profiles_payload["activeProfileId"],
                    "profileSetupCompleted": profiles_payload["profileSetupCompleted"],
                    "watchEvents": watch_events,
                    "unified": peers_payload,
                    "items": items,
                },
            )
            return

        if path == "/api/peers/state":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            self._send_json(200, {"ok": True, **self.store.peers.get_state_payload()})
            return

        if path == "/api/peers/discover":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            discovered = self.store.peers.discover_peers(timeout_sec=1.6)
            self._send_json(200, {"ok": True, "discovered": discovered, "state": self.store.peers.get_state_payload()})
            return

        if path.startswith("/api/peer/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            self.store.peers.proxy_peer_request(self, self.path, method="GET")
            return

        if path == "/api/stats":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            profiles_payload = self.store.get_profiles_payload()
            items = self.store.build_public_items()
            with self.store.lock:
                watch_events = [dict(e) for e in self.store.watch_events]
            self._send_json(
                200,
                {
                    "profiles": profiles_payload["profiles"],
                    "activeProfileId": profiles_payload["activeProfileId"],
                    "watchEvents": watch_events,
                    "items": items,
                },
            )
            return

        if path == "/api/profiles":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            self._send_json(200, self.store.get_profiles_payload())
            return

        if path.startswith("/api/stream/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            qs = parse_qs(parsed.query)
            extract_rom = (qs.get("extract") or [""])[0].lower() == "rom"
            self._serve_stream(path, head_only=False, extract_rom=extract_rom, query=qs)
            return

        if path == "/api/dvr/state":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            state_out = self.store.dvr.get_state_payload()
            state_out["usbTuner"] = self.store.usb_tuner.get_state_payload()
            self._send_json(200, state_out)
            return

        if path == "/api/dvr/usb-tuner/state":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            self._send_json(200, {"ok": True, **self.store.usb_tuner.get_state_payload()})
            return

        if path == "/api/dvr/usb-tuner/detect":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            self._send_json(200, self.store.usb_tuner.detect_usb_tuners())
            return

        if path == "/api/arcade/netplay/rooms":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            self._send_json(200, {"ok": True, "rooms": self.store.netplay.list_rooms()})
            return

        if path == "/api/arcade/netplay/frame":
            qs = parse_qs(parsed.query)
            room_code = (qs.get("room") or [""])[0]
            try:
                since_seq = int((qs.get("since") or ["0"])[0] or "0")
            except ValueError:
                since_seq = 0
            status_code, frame_bytes, frame_seq = self.store.netplay.get_frame(room_code, since_seq=since_seq)
            if status_code == 200 and frame_bytes:
                self.send_response(200)
                self.send_header("Content-Type", "image/jpeg")
                self.send_header("Content-Length", str(len(frame_bytes)))
                self.send_header("Cache-Control", "no-store")
                self.send_header("X-Frame-Seq", str(frame_seq))
                self.send_header("Access-Control-Allow-Origin", "*")
                self.send_header("Access-Control-Expose-Headers", "X-Frame-Seq")
                self.end_headers()
                self.wfile.write(frame_bytes)
            elif status_code == 204:
                self.send_response(204)
                self.send_header("Cache-Control", "no-store")
                self.send_header("X-Frame-Seq", str(frame_seq))
                self.send_header("Access-Control-Allow-Origin", "*")
                self.send_header("Access-Control-Expose-Headers", "X-Frame-Seq")
                self.end_headers()
            else:
                self._send_json(status_code, {"ok": False, "error": "Room not found"})
            return

        if path == "/api/arcade/netplay/poll":
            qs = parse_qs(parsed.query)
            room_code = (qs.get("room") or [""])[0]
            room_token = (qs.get("roomToken") or qs.get("token") or [""])[0]
            try:
                since_seq = int((qs.get("since") or ["0"])[0] or "0")
            except ValueError:
                since_seq = 0
            status_code, res = self.store.netplay.poll(room_code, room_token, since_seq=since_seq)
            self._send_json(status_code, res)
            return

        if path == "/api/dvr/usb-tuner/playlist.m3u":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            qs = parse_qs(parsed.query)
            pid = (qs.get("id") or [""])[0].strip()
            host_hdr = (self.headers.get("Host") or "").strip()
            req_base = f"{self.store.active_scheme()}://{host_hdr}" if host_hdr else ""
            m3u_text, fname = self.store.usb_tuner.get_playlist_text(playlist_id=pid, base_url=req_base)
            if not m3u_text:
                self._send_json(404, {"error": "No generated USB coax .m3u playlist found yet."})
                return
            data = m3u_text.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "audio/x-mpegurl; charset=utf-8")
            self.send_header("Content-Disposition", f'attachment; filename="{fname or "usb_coax_antenna.m3u"}"')
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return

        if path == "/api/dvr/usb-tuner/stream":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            qs = parse_qs(parsed.query)
            self.store.usb_tuner.serve_tuner_stream(
                self,
                qs,
                store_begin_cb=self.store.begin_stream,
                store_end_cb=self.store.end_stream,
            )
            return

        if path.startswith("/api/iptv/stream/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            ch_id = unquote(path[len("/api/iptv/stream/") :]).strip("/")
            qs = parse_qs(parsed.query)
            compat_mode = (qs.get("compat") or [""])[0].strip().lower()
            force_tc = (qs.get("transcode") or ["0"])[0].strip().lower() in ("1", "true", "yes")
            self._serve_iptv_channel_stream(ch_id, compat_roku=(compat_mode == "roku"), force_transcode=force_tc)
            return

        if path.startswith("/api/dvr/recordings/") and path.endswith("/stream"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            rec_id = unquote(path[len("/api/dvr/recordings/") : -len("/stream")]).strip("/")
            rec = self.store.dvr.get_recording(rec_id)
            if not rec or not rec.get("filePath") or not os.path.isfile(str(rec.get("filePath"))):
                self.send_response(404)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            qs = parse_qs(parsed.query)
            fake_entry = {
                "id": rec["id"],
                "title": rec.get("title") or "DVR Recording",
                "mediaType": "VIDEO",
                "filePath": rec["filePath"],
            }
            self._serve_file_entry(fake_entry, head_only=False, extract_rom=False, query=qs)
            return

        if path.startswith("/api/artwork/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            item_id = unquote(path[len("/api/artwork/") :])
            qs = parse_qs(parsed.query)
            kind = (qs.get("kind") or ["poster"])[0]
            with self.store.lock:
                entry = self.store.by_id.get(item_id)
            if not entry:
                self.send_response(404)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            art_path = entry.get("backdropPath") if kind == "backdrop" else entry.get("posterPath")
            if not art_path:
                art_path = entry.get("posterPath") or entry.get("backdropPath")
            if not art_path or not os.path.isfile(art_path):
                self.send_response(404)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            ext = Path(art_path).suffix.lower()
            data = Path(art_path).read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", MIME_MAP.get(ext, "image/jpeg"))
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return

        if path.startswith("/api/items/") and path.endswith("/subtitles"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            raw_id = path[len("/api/items/") : -len("/subtitles")].strip("/")
            item_id = unquote(raw_id)
            qs = parse_qs(parsed.query)
            fmt = (qs.get("format") or ["vtt"])[0]
            as_json = (qs.get("json") or ["0"])[0] == "1"
            sub_res = self.store.get_item_subtitles(item_id, fmt=fmt)
            if sub_res is None:
                if as_json:
                    self._send_json(200, {"exists": False, "content": "", "label": ""})
                else:
                    self.send_response(404)
                    self.send_header("Content-Length", "0")
                    self.send_header("Access-Control-Allow-Origin", "*")
                    self.end_headers()
                return
            sub_text, sub_mime, sub_label = sub_res
            if as_json:
                self._send_json(200, {"exists": True, "content": sub_text, "label": sub_label})
                return
            data = sub_text.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", sub_mime)
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Cache-Control", "no-cache")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return

        if path == "/gamepad":
            qs = parse_qs(parsed.query)
            sid = (qs.get("s") or [""])[0].strip()
            sess = self.store.tv_game_sessions.get(sid)
            if not sess:
                self._send_raw_bytes(
                    404,
                    "text/html; charset=utf-8",
                    b"<html><body style='background:#070B16;color:#F8FAFC;font-family:sans-serif;padding:24px;'><h2>Game Session Expired</h2><p>Launch a retro game on your TV to get a fresh controller QR code.</p></body></html>",
                )
                return
            html = build_phone_controller_html(sess.title, sess.system, sess.session_id)
            self._send_raw_bytes(200, "text/html; charset=utf-8", html.encode("utf-8"))
            return

        if path == "/api/gamepad/qr.png":
            qs = parse_qs(parsed.query)
            sid = (qs.get("s") or [""])[0].strip()
            sess = self.store.tv_game_sessions.get(sid)
            if not sess:
                self._send_json(404, {"error": "Session not found"})
                return
            lan_ips = get_lan_ipv4_addresses()
            hdr = str(self.headers.get("Host") or "").strip()
            hdr_host = hdr.split(":")[0].lower()
            if hdr and hdr_host not in ("127.0.0.1", "localhost", "::1", "[::1]"):
                pub_host = hdr if ":" in hdr else f"{hdr}:{self.store.port}"
            elif lan_ips:
                pub_host = f"{lan_ips[0]}:{self.store.port}"
            else:
                pub_host = f"127.0.0.1:{self.store.port}"
            target_url = f"{self.store.active_scheme()}://{pub_host}/gamepad?s={sess.session_id}"
            png_bytes = generate_qr_png(target_url, module_px=8, border_modules=2)
            self._send_raw_bytes(200, "image/png", png_bytes)
            return

        if path.startswith("/api/gamepad/") and path.endswith("/status"):
            sid = unquote(path[len("/api/gamepad/") : -len("/status")].strip("/"))
            sess = self.store.tv_game_sessions.get(sid)
            if not sess:
                self._send_json(404, {"ok": False, "error": "Session not found"})
                return
            qs = parse_qs(parsed.query)
            cid = (qs.get("cid") or [""])[0].strip()
            if cid:
                sess.mark_client(cid)
            self._send_json(
                200,
                {
                    "ok": True,
                    "title": sess.title,
                    "system": sess.system,
                    "clients": sess.client_count(),
                },
            )
            return

        if path.startswith("/api/games/session/"):
            rest = path[len("/api/games/session/") :]
            if "/" in rest:
                sid, sub = rest.split("/", 1)
                sid = unquote(sid)
                sub = sub.strip("/")
                sess = self.store.tv_game_sessions.get(sid)
                if sub == "frame.png":
                    if not sess:
                        self._send_json(404, {"error": "Session not found"})
                        return
                    self._send_raw_bytes(200, "image/png", sess.get_frame_png())
                    return
                if sub == "status":
                    if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                        self._send_json(401, {"error": "Unauthorized"})
                        return
                    if not sess:
                        self._send_json(404, {"ok": False, "running": False, "error": "Session ended"})
                        return
                    self._send_json(
                        200,
                        {
                            "ok": True,
                            "running": not sess.closed,
                            "backend": sess.backend_label,
                            "clients": sess.client_count(),
                            "frameSeq": sess.runner.frame_seq if sess.runner else 0,
                            "lastSaveAt": sess.last_save_epoch_ms,
                            "note": sess.note,
                        },
                    )
                    return

        if path.startswith("/api/games/") and (path.endswith("/saves") or path.endswith("/autosave")):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            is_bundle = path.endswith("/saves")
            suffix = "/saves" if is_bundle else "/autosave"
            raw_id = path[len("/api/games/") : -len(suffix)].strip("/")
            item_id = unquote(raw_id)
            if not item_id:
                self._send_json(400, {"ok": False, "error": "Missing game itemId"})
                return
            qs = parse_qs(parsed.query)
            sync_key = (qs.get("syncKey") or [""])[0].strip()
            if is_bundle:
                self._send_json(200, self.store.load_game_saves_bundle(item_id, sync_key=sync_key))
            else:
                self._send_json(200, self.store.load_game_autosave(item_id, sync_key=sync_key))
            return

        if path == "/api/metadata/lookup":
            if not self._is_local_loopback() and not self._is_request_token_valid(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            qs = parse_qs(parsed.query)
            title = (qs.get("title") or [""])[0].strip()
            year_raw = (qs.get("year") or [""])[0].strip()
            year_val = int(year_raw) if year_raw.isdigit() else None
            mtype = (qs.get("type") or ["movie"])[0].strip()
            data_saver = (qs.get("dataSaver") or ["0"])[0] == "1"
            tmdb_id = (qs.get("tmdbId") or [""])[0].strip()
            imdb_id = (qs.get("imdbId") or [""])[0].strip()
            season_raw = (qs.get("season") or [""])[0].strip()
            ep_raw = (qs.get("episode") or [""])[0].strip()
            season_val = int(season_raw) if season_raw.isdigit() else None
            ep_val = int(ep_raw) if ep_raw.isdigit() else None
            configured, meta = self.store.lookup_metadata(
                title,
                year_val,
                mtype,
                data_saver=data_saver,
                tmdb_id=tmdb_id or None,
                imdb_id=imdb_id or None,
                season=season_val,
                episode=ep_val,
            )
            self._send_json(
                200,
                {
                    "providerConfigured": configured,
                    "matched": meta is not None,
                    "metadata": meta,
                },
            )
            return

        if path == "/api/metadata/search":
            if not self._is_local_loopback() and not self._is_request_token_valid(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            qs = parse_qs(parsed.query)
            title = (qs.get("title") or [""])[0].strip()
            year_raw = (qs.get("year") or [""])[0].strip()
            year_val = int(year_raw) if year_raw.isdigit() else None
            mtype = (qs.get("type") or ["movie"])[0].strip()
            tmdb_id = (qs.get("tmdbId") or [""])[0].strip()
            imdb_id = (qs.get("imdbId") or [""])[0].strip()
            configured, candidates = self.store.search_metadata_candidates(
                title,
                year=year_val,
                media_type=mtype,
                imdb_id=imdb_id,
                tmdb_id=tmdb_id,
            )
            self._send_json(
                200,
                {
                    "providerConfigured": configured,
                    "candidates": candidates,
                },
            )
            return

        # Host UI Dashboard Endpoints (restricted strictly to localhost loopback)
        if path.startswith("/api/host/"):
            if not self._is_local_loopback():
                self._send_json(403, {"error": "Host management is restricted to localhost"})
                return

        if path == "/api/host/state":
            items = self.store.build_public_items(include_peers=True, dedupe=True)
            lan_ips = get_lan_ipv4_addresses()
            scheme = self.store.active_scheme()
            lan_urls = [f"{scheme}://{ip}:{self.store.port}" for ip in lan_ips]
            primary_url = lan_urls[0] if lan_urls else f"{scheme}://127.0.0.1:{self.store.port}"
            local_ip = lan_ips[0] if lan_ips else "127.0.0.1"
            tmdb_set, omdb_set = self.store.get_metadata_provider_status()
            upd_info = self.store.get_update_status()
            cert_resolved, key_resolved = self.store.resolve_tls_paths()
            profiles_payload = self.store.get_profiles_payload()
            ts_snap = self.store.get_tailscale_snapshot()
            quick_pair_uri = self.store.build_quick_pair_uri(primary_url, local_ip)
            unified_payload = self.store.peers.get_state_payload()
            with self.store.lock:
                quick_code = self.store.quick_code
                self._send_json(
                    200,
                    {
                        "serverId": self.store.server_id,
                        "serverName": self.store.server_name,
                        "version": APP_VERSION,
                        "hostPlatform": "Linux",
                        "port": self.store.port,
                        "scheme": scheme,
                        "useHttps": self.store.use_https,
                        "httpsActive": self.store.https_active,
                        "httpsCertPath": self.store.https_cert_path,
                        "httpsKeyPath": self.store.https_key_path,
                        "resolvedCertPath": cert_resolved,
                        "resolvedKeyPath": key_resolved,
                        "httpsCertExists": os.path.isfile(cert_resolved) and os.path.isfile(key_resolved),
                        "httpsLastError": self.store.https_last_error,
                        "udpDiscoveryEnabled": self.store.udp_discovery_enabled,
                        "autoWebFallback": self.store.auto_web_fallback,
                        "preferWebPlayer": self.store.prefer_web_player,
                        "retroarchPath": self.store.retroarch_path,
                        "retroarchCoresDir": self.store.retroarch_cores_dir,
                        "preferNativeRetroArch": self.store.prefer_native_retroarch,
                        "remoteAccessTailscaleEnabled": ts_snap["enabled"],
                        "tailscaleInstalled": ts_snap["installed"],
                        "tailscaleLoggedIn": ts_snap["loggedIn"],
                        "tailscaleIp": ts_snap["tailscaleIp"],
                        "tailscaleUrl": ts_snap["tailscaleUrl"],
                        "tailscaleStatus": ts_snap["status"],
                        "tailscaleAuthUrl": ts_snap["authUrl"],
                        "tailscaleDownloadUrl": ts_snap["downloadUrl"],
                        "requiresPin": bool(self.store.pin),
                        "metadataProvidersConfigured": True,
                        "imdbEnabled": True,
                        "tmdbConfigured": tmdb_set,
                        "omdbConfigured": omdb_set,
                        "quickCode": quick_code,
                        "quickPairUri": quick_pair_uri,
                        "lanUrls": lan_urls,
                        "folders": list(self.store.folders),
                        "pairedDevices": list(self.store.paired_devices),
                        "activityLog": list(self.store.activity_log[-30:]),
                        "ffprobeAvailable": shutil.which("ffprobe") is not None,
                        "transcode": self.store.get_transcode_payload(refresh=False),
                        "dvrSummary": self.store.dvr.get_summary_counts(),
                        "unified": unified_payload,
                        "updateInfo": upd_info,
                        "profiles": profiles_payload["profiles"],
                        "activeProfileId": profiles_payload["activeProfileId"],
                        "profileSetupCompleted": profiles_payload["profileSetupCompleted"],
                        "watchEvents": [dict(e) for e in self.store.watch_events],
                        "items": items,
                    },
                )
            return

        if path == "/api/host/tailscale":
            qs = parse_qs(parsed.query)
            do_refresh = (qs.get("refresh") or ["0"])[0] in ("1", "true", "yes")
            if do_refresh:
                ts_snap = self.store.detect_tailscale_status(trigger_up=False)
            else:
                ts_snap = self.store.get_tailscale_snapshot()
            self._send_json(
                200,
                {
                    "ok": True,
                    **ts_snap,
                    "quickPairUri": self.store.build_quick_pair_uri(),
                },
            )
            return

        if path == "/api/retroarch/cores":
            if not self._is_local_loopback():
                self._send_json(403, {"error": "RetroArch native inspection is restricted to localhost"})
                return
            self._send_json(200, self.store.discover_retroarch_setup())
            return

        if path == "/api/host/updates":
            self._send_json(200, self.store.get_update_status())
            return

        if path == "/api/host/browse-dirs":
            qs = parse_qs(parsed.query)
            raw_dir = (qs.get("path") or [os.path.expanduser("~")])[0]
            target = os.path.abspath(os.path.expanduser(raw_dir or os.path.expanduser("~")))
            if not os.path.isdir(target):
                target = os.path.expanduser("~")
            subdirs = []
            try:
                for entry in sorted(os.scandir(target), key=lambda e: e.name.lower()):
                    if entry.is_dir() and not entry.name.startswith("."):
                        subdirs.append({"name": entry.name, "path": entry.path})
            except OSError:
                pass
            parent = str(Path(target).parent)
            self._send_json(
                200,
                {
                    "currentPath": target,
                    "parentPath": parent if parent != target else None,
                    "directories": subdirs[:150],
                },
            )
            return

        self._send_json(404, {"error": "Not found"})

    def do_POST(self) -> None:
        parsed = urlparse(self.path)
        path = parsed.path

        if path == "/api/pair":
            payload = self._read_json_body()
            pin = str(payload.get("pin", "")).strip()
            quick_code = str(payload.get("quickCode", "")).strip()
            device_name = str(payload.get("deviceName", "Android")).strip() or "Android"
            with self.store.lock:
                if quick_code:
                    invalid_reason = "Incorrect 6-digit code" if quick_code != self.store.quick_code else ""
                elif self.store.pin and pin != self.store.pin:
                    invalid_reason = "Incorrect pairing PIN"
                else:
                    invalid_reason = ""
            if invalid_reason:
                self.store.log_event(f"Rejected pairing from {device_name} ({invalid_reason})")
                self._send_json(401, {"error": invalid_reason})
                return
            with self.store.lock:
                token = uuid.uuid4().hex
                self.store.tokens.add(token)
                self.store.paired_devices.append(
                    {"deviceName": device_name, "pairedAt": int(time.time() * 1000)}
                )
                self.store._save_state()
                ts_enabled = bool(self.store.remote_access_tailscale_enabled)
                ts_ip = self.store.tailscale_ipv4
                scheme = self.store.active_scheme()
                port = self.store.port
                resp = {
                    "token": token,
                    "serverId": self.store.server_id,
                    "serverName": self.store.server_name,
                    "version": APP_VERSION,
                    "hostPlatform": "Linux",
                }
                if ts_enabled and ts_ip:
                    resp["tailscaleIp"] = ts_ip
                    resp["remoteUrl"] = f"{scheme}://{ts_ip}:{port}"
            self.store.log_event(f"Paired Android device: {device_name}")
            self._send_json(200, resp)
            return

        if path.startswith("/api/peer/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            raw_body = self._read_raw_body()
            self.store.peers.proxy_peer_request(self, self.path, method="POST", body_bytes=raw_body)
            return

        if path.startswith("/api/peers/"):
            if path in ("/api/peers/discover", "/api/peers/sync"):
                if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                    self._send_json(401, {"error": "Unauthorized"})
                    return
            elif not self._is_local_loopback():
                self._send_json(403, {"error": "Peer linking settings are restricted to localhost"})
                return
            payload = self._read_json_body()
            if path == "/api/peers/discover":
                discovered = self.store.peers.discover_peers(timeout_sec=1.6)
                self._send_json(200, {"ok": True, "discovered": discovered, "state": self.store.peers.get_state_payload()})
                return
            if path == "/api/peers/link":
                ok, res = self.store.peers.link_peer(
                    url=str(payload.get("url") or ""),
                    quick_code=str(payload.get("quickCode") or ""),
                    pin=str(payload.get("pin") or ""),
                    remote_url=str(payload.get("remoteUrl") or ""),
                )
                self._send_json(200 if ok else 400, res)
                return
            if path == "/api/peers/unlink":
                ok, res = self.store.peers.unlink_peer(str(payload.get("serverId") or payload.get("peerId") or ""))
                self._send_json(200 if ok else 404, res)
                return
            if path == "/api/peers/sync":
                pid = str(payload.get("serverId") or payload.get("peerId") or "").strip()
                if pid:
                    ok, res = self.store.peers.sync_peer(pid)
                    self._send_json(200 if ok else 400, res)
                else:
                    st = self.store.peers.sync_all_peers()
                    self._send_json(200, {"ok": True, "state": st})
                return
            if path == "/api/peers/config":
                st = self.store.peers.set_config(
                    enabled=payload.get("enabled") if "enabled" in payload else None,
                    dedupe_enabled=payload.get("dedupeEnabled") if "dedupeEnabled" in payload else None,
                    peer_id=str(payload.get("serverId") or payload.get("peerId") or "").strip() or None,
                    peer_enabled=payload.get("peerEnabled") if "peerEnabled" in payload else None,
                )
                self._send_json(200, {"ok": True, "state": st})
                return
            self._send_json(404, {"error": "Unknown peer endpoint"})
            return

        if path.startswith("/api/items/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            rest = path[len("/api/items/") :]
            if "/" not in rest:
                self._send_json(404, {"error": "Invalid path"})
                return
            item_id, action = rest.split("/", 1)
            item_id = unquote(item_id)
            action = action.strip("/")
            payload = self._read_json_body()
            if action == "subtitles/generate":
                ok, res = self.store.generate_item_subtitles(item_id)
                self._send_json(200, res)
                return
            if action == "subtitles/save":
                raw_content = str(payload.get("content") or "")
                fmt = str(payload.get("format") or "auto")
                label = str(payload.get("label") or "")
                ok, res = self.store.save_item_subtitles(item_id, raw_content, fmt=fmt, label=label)
                self._send_json(200 if ok else 400, res)
                return
            if action == "subtitles/delete":
                self._send_json(200, self.store.delete_item_subtitles(item_id))
                return
            with self.store.lock:
                prog = self.store.progress.setdefault(item_id, {})
                if action == "progress":
                    if "positionMs" in payload:
                        prog["playbackPositionMs"] = int(payload["positionMs"])
                    if "durationMs" in payload:
                        prog["durationMs"] = int(payload["durationMs"])
                    if "watchStatus" in payload:
                        prog["watchStatus"] = str(payload["watchStatus"])
                    prog["lastPlayedAt"] = int(time.time() * 1000)
                    delta_ms = int(payload.get("watchedDeltaMs") or 0)
                    if delta_ms > 0:
                        raw_hr = payload.get("hourOfDay")
                        raw_dow = payload.get("dayOfWeek")
                        self.store.record_watch_event(
                            item_id=item_id,
                            watched_delta_ms=delta_ms,
                            profile_id=str(payload.get("profileId") or ""),
                            profile_name=str(payload.get("profileName") or ""),
                            hour_of_day=int(raw_hr) if raw_hr is not None else None,
                            day_of_week=int(raw_dow) if raw_dow is not None else None,
                            client_event_id=str(payload.get("clientEventId") or ""),
                            genres=payload.get("genres") if isinstance(payload.get("genres"), list) else None,
                            title=str(payload.get("title") or ""),
                            media_type=str(payload.get("mediaType") or ""),
                        )
                elif action == "favorite":
                    if "isFavorite" in payload:
                        prog["isFavorite"] = bool(payload["isFavorite"])
                elif action == "watched":
                    if "watchStatus" in payload:
                        prog["watchStatus"] = str(payload["watchStatus"])
                    if prog.get("watchStatus") == "WATCHED":
                        prog["playCount"] = int(prog.get("playCount", 0)) + 1
                self.store._save_state()
            self._send_json(200, {"ok": True})
            return

        if path.startswith("/api/gamepad/") and path.endswith("/input"):
            sid = unquote(path[len("/api/gamepad/") : -len("/input")].strip("/"))
            sess = self.store.tv_game_sessions.get(sid)
            if not sess:
                self._send_json(404, {"ok": False, "error": "Session expired"})
                return
            payload = self._read_json_body()
            btn_id = int(payload.get("btn") if payload.get("btn") is not None else -1)
            down = bool(payload.get("down", False))
            cid = str(payload.get("cid") or "")
            sess.set_button(btn_id, down, cid)
            self._send_json(200, {"ok": True})
            return

        if path.startswith("/api/games/session/"):
            rest = path[len("/api/games/session/") :]
            if "/" in rest:
                sid, sub = rest.split("/", 1)
                sid = unquote(sid)
                sub = sub.strip("/")
                sess = self.store.tv_game_sessions.get(sid)
                if sub == "save":
                    if not sess:
                        self._send_json(404, {"ok": False, "error": "Session expired"})
                        return
                    saved = sess.save_now()
                    self._send_json(200, {"ok": True, "saved": saved, "lastSaveAt": sess.last_save_epoch_ms})
                    return
                if sub == "stop":
                    if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                        self._send_json(401, {"error": "Unauthorized"})
                        return
                    stopped = self.store.tv_game_sessions.stop_session(sid)
                    self._send_json(200, {"ok": True, "stopped": stopped})
                    return

        if path.startswith("/api/games/") and path.endswith("/session/start"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            raw_id = path[len("/api/games/") : -len("/session/start")].strip("/")
            item_id = unquote(raw_id)
            ok, result = self.store.start_tv_game_session(item_id, host_header=str(self.headers.get("Host") or ""))
            self._send_json(200 if ok else 400, result)
            return

        if path.startswith("/api/games/") and (path.endswith("/saves") or path.endswith("/autosave")):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            suffix = "/saves" if path.endswith("/saves") else "/autosave"
            raw_id = path[len("/api/games/") : -len(suffix)].strip("/")
            item_id = unquote(raw_id)
            if not item_id:
                self._send_json(400, {"ok": False, "error": "Missing game itemId"})
                return
            payload = self._read_json_body()
            ok, result = self.store.save_game_saves_bundle(item_id, payload)
            self._send_json(200 if ok else 400, result)
            return

        if path == "/api/profiles":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            payload = self._read_json_body()
            ok, res = self.store.create_profile(
                name=str(payload.get("name") or ""),
                max_rating=str(payload.get("maxRating") or "NC-17"),
                avatar_color_hex=str(payload.get("avatarColorHex") or ""),
                select=bool(payload.get("select", True)),
            )
            self._send_json(200 if ok else 400, res)
            return

        if path == "/api/profiles/select":
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            payload = self._read_json_body()
            ok, res = self.store.select_profile(str(payload.get("profileId") or ""))
            self._send_json(200 if ok else 404, res)
            return

        if path.startswith("/api/profiles/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            rest = path[len("/api/profiles/") :]
            if "/" not in rest:
                self._send_json(404, {"error": "Invalid profile action"})
                return
            profile_id, action = rest.split("/", 1)
            profile_id = unquote(profile_id).strip()
            action = action.strip("/")
            payload = self._read_json_body()
            if action == "update":
                ok, res = self.store.update_profile(
                    profile_id,
                    name=payload.get("name") if "name" in payload else None,
                    max_rating=payload.get("maxRating") if "maxRating" in payload else None,
                    avatar_color_hex=payload.get("avatarColorHex") if "avatarColorHex" in payload else None,
                )
                self._send_json(200 if ok else 400, res)
                return
            if action == "delete":
                ok, res = self.store.delete_profile(profile_id)
                self._send_json(200 if ok else 400, res)
                return
            self._send_json(404, {"error": "Unknown profile action"})
            return

        if path.startswith("/api/arcade/netplay/"):
            qs = parse_qs(parsed.query)
            if path == "/api/arcade/netplay/create":
                if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                    self._send_json(401, {"error": "Unauthorized"})
                    return
                payload = self._read_json_body()
                res = self.store.netplay.create_room(
                    item_id=str(payload.get("itemId") or ""),
                    title=str(payload.get("title") or "Retro Game"),
                    system=str(payload.get("system") or "nes"),
                    core_id=str(payload.get("coreId") or ""),
                    host_name=str(payload.get("hostName") or "Player 1"),
                )
                self._send_json(200, res)
                return
            if path == "/api/arcade/netplay/join":
                payload = self._read_json_body()
                status_code, res = self.store.netplay.join_room(
                    raw_code=str(payload.get("roomCode") or ""),
                    guest_name=str(payload.get("guestName") or "Player 2"),
                )
                self._send_json(status_code, res)
                return
            if path == "/api/arcade/netplay/frame":
                ctype = (self.headers.get("Content-Type") or "").lower()
                if "image/" in ctype or "application/octet-stream" in ctype:
                    room_code = (qs.get("room") or [""])[0]
                    room_token = (qs.get("roomToken") or qs.get("token") or [""])[0]
                    try:
                        since_seq = int((qs.get("since") or ["0"])[0] or "0")
                    except ValueError:
                        since_seq = 0
                    length = int(self.headers.get("Content-Length", "0") or "0")
                    raw_bytes = self.rfile.read(min(length, 524288)) if length > 0 else b""
                    status_code, res = self.store.netplay.push_frame(
                        room_code, room_token, raw_bytes, since_seq=since_seq
                    )
                    self._send_json(status_code, res)
                    return
                payload = self._read_json_body()
                try:
                    since_seq = int(payload.get("sinceSeq") or 0)
                except (TypeError, ValueError):
                    since_seq = 0
                status_code, res = self.store.netplay.push_frame_base64(
                    raw_code=str(payload.get("roomCode") or ""),
                    token=str(payload.get("token") or payload.get("roomToken") or ""),
                    frame_base64=str(payload.get("frameBase64") or ""),
                    since_seq=since_seq,
                )
                self._send_json(status_code, res)
                return
            if path == "/api/arcade/netplay/input":
                payload = self._read_json_body()
                events = payload.get("events")
                if not isinstance(events, list):
                    events = [{"btn": payload.get("btn", -1), "down": bool(payload.get("down", False))}]
                status_code, res = self.store.netplay.push_inputs(
                    raw_code=str(payload.get("roomCode") or ""),
                    token=str(payload.get("token") or payload.get("roomToken") or ""),
                    events=events,
                )
                self._send_json(status_code, res)
                return
            if path == "/api/arcade/netplay/leave":
                payload = self._read_json_body()
                status_code, res = self.store.netplay.leave_room(
                    raw_code=str(payload.get("roomCode") or ""),
                    token=str(payload.get("token") or payload.get("roomToken") or ""),
                )
                self._send_json(status_code, res)
                return
            self._send_json(404, {"ok": False, "error": "Unknown netplay route"})
            return

        if path.startswith("/api/dvr/"):
            if not self._is_local_loopback() and not self._is_request_authorized(parsed):
                self._send_json(401, {"error": "Unauthorized"})
                return
            payload = self._read_json_body()
            if path == "/api/dvr/iptv/import":
                ok, res = self.store.dvr.import_source(
                    name=str(payload.get("name") or ""),
                    m3u_url=str(payload.get("m3uUrl") or ""),
                    xmltv_url=str(payload.get("xmltvUrl") or ""),
                    raw_content=str(payload.get("content") or payload.get("rawContent") or ""),
                    file_name=str(payload.get("fileName") or ""),
                    xmltv_content=str(payload.get("xmltvContent") or ""),
                    kind_override=str(payload.get("kindOverride") or ""),
                )
                self._send_json(200 if ok else 400, res)
                return
            if path == "/api/dvr/iptv/discover":
                manual_host = str(payload.get("manualHost") or "").strip()
                devices = discover_hdhomerun_devices(timeout_sec=1.6, manual_host=manual_host)
                self._send_json(200, {"ok": True, "devices": devices})
                return
            if path == "/api/dvr/iptv/hdhr/add":
                ok, res = self.store.dvr.add_hdhomerun_device(payload.get("device") or payload)
                self._send_json(200 if ok else 400, res)
                return
            if path == "/api/dvr/iptv/source/delete":
                ok, res = self.store.dvr.delete_source(str(payload.get("sourceId") or ""))
                self._send_json(200 if ok else 404, res)
                return
            if path == "/api/dvr/iptv/channel/favorite":
                ok, res = self.store.dvr.toggle_channel_favorite(
                    str(payload.get("channelId") or ""),
                    is_fav=payload.get("isFavorite") if "isFavorite" in payload else None,
                )
                self._send_json(200 if ok else 404, res)
                return
            if path == "/api/dvr/record":
                ok, res = self.store.dvr.start_instant_recording(
                    channel_id=str(payload.get("channelId") or ""),
                    title=str(payload.get("title") or ""),
                    subtitle=str(payload.get("subtitle") or ""),
                    duration_minutes=int(payload.get("durationMinutes") or 60),
                )
                self._send_json(200 if ok else 400, res)
                return
            if path == "/api/dvr/schedule":
                ok, res = self.store.dvr.schedule_recording(
                    channel_id=str(payload.get("channelId") or ""),
                    title=str(payload.get("title") or ""),
                    subtitle=str(payload.get("subtitle") or ""),
                    start_ms=int(payload["startMs"]) if payload.get("startMs") else None,
                    end_ms=int(payload["endMs"]) if payload.get("endMs") else None,
                )
                self._send_json(200 if ok else 400, res)
                return
            if path == "/api/dvr/stop":
                ok, res = self.store.dvr.stop_recording(str(payload.get("recordingId") or ""))
                self._send_json(200 if ok else 404, res)
                return
            if path == "/api/dvr/cancel":
                ok, res = self.store.dvr.cancel_recording(str(payload.get("recordingId") or ""))
                self._send_json(200 if ok else 404, res)
                return
            if path == "/api/dvr/delete":
                ok, res = self.store.dvr.delete_recording(str(payload.get("recordingId") or ""))
                self._send_json(200 if ok else 404, res)
                return
            if path == "/api/dvr/storage":
                if not self._is_local_loopback():
                    self._send_json(403, {"error": "DVR local storage settings are restricted to localhost"})
                    return
                action = str(payload.get("action") or "save").strip().lower()
                if action == "prune":
                    res = self.store.dvr.prune_oldest(int(payload.get("count") or 1))
                    self._send_json(200, res)
                    return
                if action == "cleanup":
                    res = self.store.dvr.cleanup_orphans()
                    self._send_json(200, res)
                    return
                if action == "addtolibrary":
                    dvr_dir = self.store.dvr.dvr_dir
                    if dvr_dir:
                        os.makedirs(dvr_dir, exist_ok=True)
                        ok, msg = self.store.add_folder(dvr_dir)
                        self._send_json(200 if ok else 400, {"ok": ok, "message": msg, "storage": self.store.dvr.get_storage_status()})
                    else:
                        self._send_json(400, {"ok": False, "error": "DVR directory not set"})
                    return
                ok, res = self.store.dvr.update_storage_settings(
                    dvr_dir=payload.get("dvrDir") if "dvrDir" in payload else None,
                    max_storage_gb=payload.get("maxStorageGb") if "maxStorageGb" in payload else None,
                    auto_prune=payload.get("autoPrune") if "autoPrune" in payload else None,
                    auto_index=payload.get("autoIndex") if "autoIndex" in payload else None,
                )
                self._send_json(200 if ok else 400, res)
                return
            if path == "/api/dvr/usb-tuner/detect":
                self._send_json(200, self.store.usb_tuner.detect_usb_tuners())
                return
            if path in ("/api/dvr/usb-tuner/scan", "/api/dvr/usb-tuner/convert"):
                host_hdr = (self.headers.get("Host") or "").strip()
                explicit_base = str(payload.get("baseUrl") or "").strip()
                req_base = explicit_base or (f"{self.store.active_scheme()}://{host_hdr}" if host_hdr else "")
                ok, res = self.store.usb_tuner.scan_and_generate_m3u(
                    device_id=str(payload.get("deviceId") or ""),
                    standard=str(payload.get("standard") or "ATSC"),
                    country=str(payload.get("country") or "US"),
                    base_url=req_base,
                    filename=str(payload.get("fileName") or ""),
                    playlist_name=str(payload.get("name") or ""),
                    custom_freq_mhz=str(payload.get("freqMhz") or ""),
                    custom_channel_name=str(payload.get("channelName") or ""),
                    analog_video_device=str(payload.get("videoDevice") or ""),
                    analog_audio_device=str(payload.get("audioDevice") or ""),
                    tv_standard=str(payload.get("tvStandard") or "NTSC"),
                    scan_output_text=str(payload.get("scanOutput") or payload.get("channelsConf") or ""),
                    scan_output_format=str(payload.get("scanFormat") or "auto"),
                )
                if ok and bool(payload.get("autoImport", True)):
                    pl = res.get("playlist") or {}
                    ok_imp, imp_res = self.store.dvr.import_source(
                        name=str(pl.get("name") or "USB Coax Antenna"),
                        raw_content=str(res.get("m3uContent") or ""),
                        file_name=str(pl.get("fileName") or "usb_coax_antenna.m3u"),
                        kind_override="USB_COAX",
                    )
                    res["imported"] = ok_imp
                    res["importResult"] = imp_res
                self._send_json(200 if ok else 400, res)
                return
            self._send_json(404, {"error": "Unknown DVR endpoint"})
            return

        if path.startswith("/api/host/") and not self._is_local_loopback():
            self._send_json(403, {"error": "Host management is restricted to localhost"})
            return

        if path == "/api/host/folders":
            payload = self._read_json_body()
            folder = str(payload.get("path", "")).strip()
            ok, msg = self.store.add_folder(folder)
            self._send_json(200 if ok else 400, {"ok": ok, "message": msg})
            return

        if path == "/api/host/folders/remove":
            payload = self._read_json_body()
            folder = str(payload.get("path", "")).strip()
            self.store.remove_folder(folder)
            self._send_json(200, {"ok": True})
            return

        if path == "/api/host/rescan":
            items = self.store.scan_library()
            self._send_json(200, {"ok": True, "itemCount": len(items)})
            return

        if path in ("/api/host/config", "/api/host/settings"):
            payload = self._read_json_body()
            raw_port = payload.get("port")
            parsed_port = None
            if raw_port is not None and str(raw_port).strip().isdigit():
                parsed_port = int(str(raw_port).strip())
            res = self.store.update_config(
                server_name=payload.get("serverName"),
                pin=payload.get("pin"),
                clear_pin=bool(payload.get("clearPin", False)),
                port=parsed_port,
                use_https=payload.get("useHttps") if "useHttps" in payload else None,
                https_cert_path=payload.get("httpsCertPath") if "httpsCertPath" in payload else None,
                https_key_path=payload.get("httpsKeyPath") if "httpsKeyPath" in payload else None,
                udp_discovery_enabled=payload.get("udpDiscoveryEnabled") if "udpDiscoveryEnabled" in payload else None,
                auto_web_fallback=payload.get("autoWebFallback") if "autoWebFallback" in payload else None,
                prefer_web_player=payload.get("preferWebPlayer") if "preferWebPlayer" in payload else None,
                auto_check_updates=payload.get("autoCheckUpdates") if "autoCheckUpdates" in payload else None,
                retroarch_path=payload.get("retroarchPath") if "retroarchPath" in payload else None,
                retroarch_cores_dir=payload.get("retroarchCoresDir") if "retroarchCoresDir" in payload else None,
                prefer_native_retroarch=payload.get("preferNativeRetroArch") if "preferNativeRetroArch" in payload else None,
                remote_access_tailscale_enabled=(
                    payload.get("remoteAccessTailscaleEnabled")
                    if "remoteAccessTailscaleEnabled" in payload
                    else None
                ),
                transcode_vendor=payload.get("transcodeVendor") if "transcodeVendor" in payload else None,
                transcode_codec=payload.get("transcodeCodec") if "transcodeCodec" in payload else None,
                transcode_max_height=payload.get("transcodeMaxHeight") if "transcodeMaxHeight" in payload else None,
                transcode_bitrate=payload.get("transcodeBitrate") if "transcodeBitrate" in payload else None,
                transcode_hw_decode=payload.get("transcodeHwDecode") if "transcodeHwDecode" in payload else None,
                idle_optimize_enabled=payload.get("idleOptimizeEnabled") if "idleOptimizeEnabled" in payload else None,
                idle_optimize_codec=payload.get("idleOptimizeCodec") if "idleOptimizeCodec" in payload else None,
                idle_optimize_allow_cpu=payload.get("idleOptimizeAllowCpu") if "idleOptimizeAllowCpu" in payload else None,
            )
            apply_restart = bool(payload.get("applyRestart", False)) and bool(res.get("restartRequired"))
            if apply_restart and self.store._relaunch_callback is not None:
                res["restarting"] = True
                threading.Timer(0.6, self.store._relaunch_callback).start()
            else:
                res["restarting"] = False
            self._send_json(200 if res.get("ok") else 400, res)
            return

        if path == "/api/host/transcode/settings":
            payload = self._read_json_body()
            res = self.store.update_config(
                transcode_vendor=payload.get("preferredVendor") if "preferredVendor" in payload else payload.get("transcodeVendor"),
                transcode_codec=payload.get("preferredCodec") if "preferredCodec" in payload else payload.get("transcodeCodec"),
                transcode_max_height=payload.get("defaultMaxHeight") if "defaultMaxHeight" in payload else payload.get("transcodeMaxHeight"),
                transcode_bitrate=payload.get("defaultBitrate") if "defaultBitrate" in payload else payload.get("transcodeBitrate"),
                transcode_hw_decode=payload.get("hwDecode") if "hwDecode" in payload else payload.get("transcodeHwDecode"),
                idle_optimize_enabled=payload.get("idleOptimizeEnabled") if "idleOptimizeEnabled" in payload else None,
                idle_optimize_codec=payload.get("idleOptimizeCodec") if "idleOptimizeCodec" in payload else None,
                idle_optimize_allow_cpu=payload.get("idleOptimizeAllowCpu") if "idleOptimizeAllowCpu" in payload else None,
            )
            res["transcode"] = self.store.get_transcode_payload(refresh=bool(payload.get("refresh")))
            self._send_json(200 if res.get("ok") else 400, res)
            return

        if path == "/api/host/transcode/optimize":
            payload = self._read_json_body()
            action = str(payload.get("action") or "rescan").strip().lower()
            if action == "stop":
                self.store.update_config(idle_optimize_enabled=False)
            else:
                self.store.wake_idle_optimizer(clear_skip=(action == "rescan"))
            self._send_json(200, {"ok": True, "transcode": self.store.get_transcode_payload(refresh=False)})
            return

        if path == "/api/host/tailscale":
            payload = self._read_json_body()
            trigger_login = bool(payload.get("login", False))
            if "enabled" in payload:
                next_enabled = bool(payload.get("enabled"))
                with self.store.lock:
                    self.store.remote_access_tailscale_enabled = next_enabled
                    if not next_enabled:
                        self.store.tailscale_status_message = "Remote access off"
                    self.store._save_state()
                self.store.log_event(
                    "Enabled Tailscale Remote Access" if next_enabled else "Disabled Tailscale Remote Access"
                )
            with self.store.lock:
                is_enabled = bool(self.store.remote_access_tailscale_enabled)
            if is_enabled or trigger_login:
                ts_snap = self.store.detect_tailscale_status(trigger_up=trigger_login)
            else:
                ts_snap = self.store.get_tailscale_snapshot()
            self._send_json(
                200,
                {
                    "ok": True,
                    **ts_snap,
                    "quickPairUri": self.store.build_quick_pair_uri(),
                },
            )
            return

        if path == "/api/retroarch/launch":
            if not self._is_local_loopback():
                self._send_json(403, {"error": "Native RetroArch launcher is restricted to localhost"})
                return
            payload = self._read_json_body()
            ok, msg = self.store.launch_native_retroarch(
                str(payload.get("itemId") or "").strip(),
                core_id=str(payload.get("coreId") or "").strip(),
                core_path=str(payload.get("corePath") or "").strip(),
            )
            self._send_json(200 if ok else 400, {"ok": ok, "message": msg})
            return

        if path == "/api/host/https/generate-cert":
            payload = self._read_json_body()
            c_in = str(payload.get("httpsCertPath") or self.store.https_cert_path or "").strip()
            k_in = str(payload.get("httpsKeyPath") or self.store.https_key_path or "").strip()
            ok, c_out, k_out, msg = ensure_self_signed_tls_cert(
                self.store.state_path,
                c_in,
                k_in,
                force_regenerate=True,
            )
            self.store.log_event(msg)
            self._send_json(200 if ok else 500, {"ok": ok, "certPath": c_out, "keyPath": k_out, "message": msg})
            return

        if path == "/api/host/quick-code/refresh":
            new_code = self.store.refresh_quick_code()
            lan_ips = get_lan_ipv4_addresses()
            scheme = self.store.active_scheme()
            local_ip = lan_ips[0] if lan_ips else "127.0.0.1"
            primary_url = f"{scheme}://{local_ip}:{self.store.port}"
            quick_pair_uri = self.store.build_quick_pair_uri(primary_url, local_ip)
            self._send_json(200, {"ok": True, "quickCode": new_code, "quickPairUri": quick_pair_uri})
            return

        if path == "/api/host/pick-folder":
            picked = pick_native_linux_folder()
            if picked:
                ok, msg = self.store.add_folder(picked)
                self._send_json(200 if ok else 400, {"ok": ok, "path": picked, "message": msg})
            else:
                self._send_json(200, {"ok": False, "cancelled": True})
            return

        if path == "/api/host/metadata-keys":
            payload = self._read_json_body()
            tmdb_in = payload["tmdbApiKey"] if "tmdbApiKey" in payload else None
            omdb_in = payload["omdbApiKey"] if "omdbApiKey" in payload else None
            tmdb_ok, omdb_ok = save_private_api_keys(
                self.store.state_path,
                tmdb_key=str(tmdb_in) if tmdb_in is not None else None,
                omdb_key=str(omdb_in) if omdb_in is not None else None,
            )
            with self.store.lock:
                self.store.metadata_cache.clear()
            if tmdb_ok or omdb_ok:
                self.store.trigger_background_enrichment(force=False)
            self.store.log_event("Updated private host metadata keys in secrets.env")
            self._send_json(
                200,
                {
                    "ok": True,
                    "metadataProvidersConfigured": tmdb_ok or omdb_ok,
                    "tmdbConfigured": tmdb_ok,
                    "omdbConfigured": omdb_ok,
                },
            )
            return

        if path == "/api/host/metadata/enrich-all":
            payload = self._read_json_body()
            force = bool(payload.get("force", False))
            self.store.trigger_background_enrichment(force=force)
            self._send_json(200, {"ok": True, "started": True})
            return

        if path.startswith("/api/host/items/") and path.endswith("/metadata"):
            item_id = unquote(path[len("/api/host/items/") : -len("/metadata")]).strip("/")
            payload = self._read_json_body()
            action = str(payload.get("action") or "save").lower()
            if action == "reset":
                fresh = self.store.reset_item_metadata(item_id)
                self._send_json(200, {"ok": True, "metadata": fresh})
                return
            if action == "auto":
                configured, fresh = self.store.enrich_item_metadata(item_id, force=True)
                self._send_json(
                    200,
                    {"ok": configured and fresh is not None, "providerConfigured": configured, "metadata": fresh},
                )
                return
            saved = self.store.apply_item_metadata(item_id, payload, manual=bool(payload.get("manual", True)))
            if saved is None:
                self._send_json(404, {"error": "Item not found"})
                return
            self._send_json(200, {"ok": True, "metadata": saved})
            return

        if path == "/api/host/updates/check":
            res = self.store.check_github_updates(manual=True)
            self._send_json(200, res)
            return

        if path == "/api/host/updates/prefs":
            payload = self._read_json_body()
            auto_chk = payload["autoCheckUpdates"] if "autoCheckUpdates" in payload else None
            dismiss_st = payload["dismissStamp"] if "dismissStamp" in payload else None
            res = self.store.set_update_preferences(auto_check=auto_chk, dismiss_stamp=dismiss_st)
            self._send_json(200, res)
            return

        if path == "/api/host/updates/install":
            ok, res = self.store.install_github_update()
            self._send_json(200 if ok else 500, res)
            return

        self._send_json(404, {"error": "Not found"})

    def _serve_iptv_channel_stream(self, channel_id: str, compat_roku: bool = False, force_transcode: bool = False) -> None:
        ch = self.store.dvr.get_channel(channel_id)
        if not ch or not ch.get("streamUrl"):
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        stream_url = str(ch["streamUrl"])
        parsed_su = urlparse(stream_url)
        if parsed_su.path == "/api/dvr/usb-tuner/stream":
            tuner_qs = parse_qs(parsed_su.query)
            if "format" not in tuner_qs:
                tuner_qs["format"] = ["mp4"]
            self.store.usb_tuner.serve_tuner_stream(
                self,
                tuner_qs,
                store_begin_cb=self.store.begin_stream,
                store_end_cb=self.store.end_stream,
            )
            return
        ua = str(ch.get("userAgent") or "").strip()
        ref = str(ch.get("referer") or "").strip()
        ffmpeg_bin = shutil.which("ffmpeg")
        self.store.begin_stream()
        try:
            if ffmpeg_bin:
                hdr_lines = []
                if ua:
                    hdr_lines.append(f"User-Agent: {ua}")
                if ref:
                    hdr_lines.append(f"Referer: {ref}")
                base_in = [ffmpeg_bin, "-hide_banner", "-loglevel", "error"]
                if hdr_lines:
                    base_in += ["-headers", "\r\n".join(hdr_lines) + "\r\n"]
                if stream_url.lower().startswith(("http://", "https://")):
                    base_in += ["-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "4"]
                base_in += ["-i", stream_url]
                copy_profile = base_in + [
                    "-c:v", "copy", "-c:a", "aac", "-ac", "2", "-b:a", "192k",
                    "-f", "mp4", "-movflags", "frag_keyframe+empty_moov+default_base_moof", "pipe:1",
                ]
                h264_profile = base_in + [
                    "-c:v", "libx264", "-preset", "veryfast", "-tune", "zerolatency",
                    "-pix_fmt", "yuv420p", "-c:a", "aac", "-ac", "2", "-b:a", "160k",
                    "-f", "mp4", "-movflags", "frag_keyframe+empty_moov+default_base_moof", "pipe:1",
                ]
                is_hdhr = (
                    ":5004/" in stream_url.lower()
                    or "hdhomerun" in str(ch.get("groupTitle") or "").lower()
                    or "hdhomerun" in str(ch.get("sourceName") or "").lower()
                )
                # Roku cannot decode MPEG-2 (e.g. HDHomeRun ATSC OTA) inside MP4, so encode H.264 first when requested
                if force_transcode or (compat_roku and is_hdhr):
                    profiles = [h264_profile, copy_profile]
                else:
                    profiles = [copy_profile, h264_profile]
                for cmd in profiles:
                    proc = None
                    try:
                        proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, bufsize=65536)
                        first = proc.stdout.read(32768) if proc.stdout else b""
                        if not first:
                            proc.wait(timeout=2)
                            continue
                        self.send_response(200)
                        self.send_header("Content-Type", "video/mp4")
                        self.send_header("Access-Control-Allow-Origin", "*")
                        self.send_header("Cache-Control", "no-store")
                        self.send_header("Connection", "close")
                        self.end_headers()
                        self.wfile.write(first)
                        while True:
                            chunk = proc.stdout.read(65536)
                            if not chunk:
                                break
                            self.wfile.write(chunk)
                        return
                    except (BrokenPipeError, ConnectionResetError):
                        return
                    except Exception:
                        continue
                    finally:
                        if proc is not None and proc.poll() is None:
                            try:
                                proc.terminate()
                                proc.wait(timeout=1.5)
                            except Exception:
                                try:
                                    proc.kill()
                                except Exception:
                                    pass
            # Fallback direct proxy for MP4/audio or when ffmpeg is missing
            if stream_url.lower().startswith(("http://", "https://")):
                try:
                    headers = {"User-Agent": ua or "LootStream/2.2"}
                    if ref:
                        headers["Referer"] = ref
                    req = UrlRequest(stream_url, headers=headers)
                    with urlopen(req, timeout=12.0) as resp:
                        ctype = resp.headers.get("Content-Type") or "application/octet-stream"
                        self.send_response(200)
                        self.send_header("Content-Type", ctype)
                        self.send_header("Access-Control-Allow-Origin", "*")
                        self.send_header("Cache-Control", "no-store")
                        self.end_headers()
                        while True:
                            blk = resp.read(65536)
                            if not blk:
                                break
                            self.wfile.write(blk)
                        return
                except Exception:
                    pass
            self.send_response(502)
            self.send_header("Content-Length", "0")
            self.end_headers()
        finally:
            self.store.end_stream()

    def _serve_stream(
        self,
        path: str,
        head_only: bool,
        extract_rom: bool = False,
        query: Optional[dict] = None,
    ) -> None:
        item_id = unquote(path[len("/api/stream/") :])
        with self.store.lock:
            entry = self.store.by_id.get(item_id)
        if not entry or not os.path.isfile(entry["filePath"]):
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        self._serve_file_entry(entry, head_only=head_only, extract_rom=extract_rom, query=query)

    def _serve_file_entry(
        self,
        entry: dict,
        head_only: bool,
        extract_rom: bool = False,
        query: Optional[dict] = None,
    ) -> None:
        file_path = entry["filePath"]
        if extract_rom:
            extracted = extract_rom_bytes(file_path)
            if extracted is not None:
                rom_bytes, rom_name, rom_sys = extracted
                self.send_response(200)
                self.send_header("Content-Type", "application/octet-stream")
                self.send_header("Access-Control-Allow-Origin", "*")
                self.send_header("Access-Control-Expose-Headers", "X-LootStream-Rom-Name, X-LootStream-Rom-System")
                self.send_header("X-LootStream-Rom-Name", rom_name)
                self.send_header("X-LootStream-Rom-System", rom_sys)
                self.send_header("Content-Length", str(len(rom_bytes)))
                self.end_headers()
                if not head_only:
                    self.wfile.write(rom_bytes)
                return

        qs = query or {}
        tc_flag = (qs.get("transcode") or ["0"])[0].strip().lower()
        tc_mode_raw = (qs.get("mode") or [""])[0].strip().lower()
        want_transcode = (
            (tc_flag in ("1", "true", "yes") or (tc_mode_raw and tc_mode_raw not in ("direct", "none", "off")))
            and str(entry.get("mediaType") or "").upper() not in ("AUDIO", "GAME")
        )
        if want_transcode:
            caps = detect_transcode_capabilities(force_refresh=False)
            ffmpeg_bin = caps.get("ffmpegPath") or ""
            if ffmpeg_bin:
                with self.store.lock:
                    pref_vendor = self.store.transcode_vendor
                    def_codec = self.store.transcode_codec
                    def_height = self.store.transcode_max_height
                    def_bitrate = self.store.transcode_bitrate
                    hw_decode = self.store.transcode_hw_decode

                req_mode = tc_mode_raw or pref_vendor or "auto"
                if req_mode in ("direct", "none", "off"):
                    req_mode = "auto"
                req_codec = (qs.get("codec") or [def_codec])[0].strip().lower()
                raw_height = (qs.get("maxHeight") or [str(def_height)])[0].strip()
                try:
                    req_height = int(raw_height)
                except Exception:
                    req_height = def_height
                req_bitrate = (qs.get("bitrate") or [def_bitrate])[0].strip()
                raw_start = (qs.get("start") or ["0"])[0].strip()
                try:
                    req_start = max(0.0, float(raw_start))
                except Exception:
                    req_start = 0.0
                req_fmt = (qs.get("fmt") or ["mp4"])[0].strip().lower()
                if req_fmt not in ("mp4", "ts"):
                    req_fmt = "mp4"
                out_mime = "video/mp2t" if req_fmt == "ts" else "video/mp4"

                candidates = build_transcode_candidates(
                    caps=caps,
                    mode=req_mode,
                    codec=req_codec,
                    max_height=req_height,
                    bitrate=req_bitrate,
                    hw_decode=hw_decode,
                    preferred_vendor=pref_vendor,
                    input_path=file_path,
                    start_sec=req_start,
                    fmt=req_fmt,
                )
                if head_only and candidates:
                    self.send_response(200)
                    self.send_header("Content-Type", out_mime)
                    self.send_header("Access-Control-Allow-Origin", "*")
                    self.send_header("Access-Control-Expose-Headers", "X-LootStream-Transcoded, X-LootStream-Transcode-Backend")
                    self.send_header("X-LootStream-Transcoded", "1")
                    self.send_header("X-LootStream-Transcode-Backend", candidates[0][0])
                    self.send_header("Cache-Control", "no-store")
                    self.send_header("Connection", "close")
                    self.end_headers()
                    return

                self.store.begin_stream()
                try:
                    for backend_label, ff_args in candidates:
                        proc = None
                        try:
                            proc = subprocess.Popen(
                                [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-y"] + ff_args,
                                stdout=subprocess.PIPE,
                                stderr=subprocess.DEVNULL,
                                bufsize=65536,
                            )
                            first_chunk = proc.stdout.read(65536) if proc.stdout else b""
                            if not first_chunk:
                                proc.wait(timeout=2)
                                continue
                            self.store.log_event(f"Hardware/FFmpeg transcode started: {entry.get('title')} via {backend_label}")
                            self.send_response(200)
                            self.send_header("Content-Type", out_mime)
                            self.send_header("Access-Control-Allow-Origin", "*")
                            self.send_header("Access-Control-Expose-Headers", "X-LootStream-Transcoded, X-LootStream-Transcode-Backend")
                            self.send_header("X-LootStream-Transcoded", "1")
                            self.send_header("X-LootStream-Transcode-Backend", backend_label)
                            self.send_header("Cache-Control", "no-store")
                            self.send_header("Connection", "close")
                            self.end_headers()
                            self.wfile.write(first_chunk)
                            while True:
                                chunk = proc.stdout.read(65536)
                                if not chunk:
                                    break
                                self.wfile.write(chunk)
                            return
                        except (BrokenPipeError, ConnectionResetError):
                            return
                        except Exception:
                            continue
                        finally:
                            if proc is not None and proc.poll() is None:
                                try:
                                    proc.terminate()
                                    proc.wait(timeout=1.5)
                                except Exception:
                                    try:
                                        proc.kill()
                                    except Exception:
                                        pass
                    self.send_response(500)
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                    return
                finally:
                    self.store.end_stream()

        total_len = os.path.getsize(file_path)
        ext = Path(file_path).suffix.lower()
        mime = MIME_MAP.get(ext, "application/octet-stream")

        start = 0
        end = total_len - 1
        partial = False
        range_hdr = self.headers.get("Range")
        if range_hdr and range_hdr.lower().startswith("bytes="):
            spec = range_hdr[6:].strip()
            if "-" in spec:
                s_part, e_part = spec.split("-", 1)
                if s_part.strip().isdigit():
                    start = int(s_part.strip())
                    end = int(e_part.strip()) if e_part.strip().isdigit() else total_len - 1
                    partial = True
                elif e_part.strip().isdigit():
                    start = max(0, total_len - int(e_part.strip()))
                    end = total_len - 1
                    partial = True

        end = min(end, total_len - 1)
        if start > end or start >= total_len:
            self.send_response(416)
            self.send_header("Content-Range", f"bytes */{total_len}")
            self.send_header("Content-Length", "0")
            self.end_headers()
            return

        content_len = (end - start) + 1
        self.send_response(206 if partial else 200)
        self.send_header("Content-Type", mime)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(content_len))
        if partial:
            self.send_header("Content-Range", f"bytes {start}-{end}/{total_len}")
        self.end_headers()

        if head_only:
            return

        self.store.begin_stream()
        try:
            with open(file_path, "rb") as f:
                f.seek(start)
                remaining = content_len
                while remaining > 0:
                    chunk = f.read(min(65536, remaining))
                    if not chunk:
                        break
                    self.wfile.write(chunk)
                    remaining -= len(chunk)
        except (BrokenPipeError, ConnectionResetError):
            pass
        finally:
            self.store.end_stream()


def pick_native_linux_folder() -> Optional[str]:
    if not (os.environ.get("DISPLAY") or os.environ.get("WAYLAND_DISPLAY")):
        return None
    if shutil.which("zenity"):
        try:
            res = subprocess.check_output(
                ["zenity", "--file-selection", "--directory", "--title=Select Media Folder"],
                stderr=subprocess.DEVNULL,
                text=True,
                timeout=60,
            ).strip()
            if res and os.path.isdir(res):
                return res
        except Exception:
            return None
    if shutil.which("kdialog"):
        try:
            res = subprocess.check_output(
                ["kdialog", "--getexistingdirectory", os.path.expanduser("~")],
                stderr=subprocess.DEVNULL,
                text=True,
                timeout=60,
            ).strip()
            if res and os.path.isdir(res):
                return res
        except Exception:
            return None
    return None


class ThreadingHttpServer(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True
    request_queue_size = 128

    def handle_error(self, request, client_address) -> None:
        exc = sys.exc_info()[1]
        if isinstance(exc, (ssl.SSLError, BrokenPipeError, ConnectionResetError, OSError)):
            return
        super().handle_error(request, client_address)


def start_udp_discovery_responder(
    store: LinuxHostStore,
    stop_event: threading.Event,
    discovery_port: int = DISCOVERY_PORT,
) -> Optional[socket.socket]:
    try:
        udp_sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        udp_sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        if hasattr(socket, "SO_REUSEPORT"):
            try:
                udp_sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEPORT, 1)
            except Exception:
                pass
        udp_sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        udp_sock.bind(("0.0.0.0", discovery_port))
        udp_sock.settimeout(0.6)
        group_bytes = socket.inet_aton(DISCOVERY_MULTICAST_GROUP)
        try:
            mreq = struct.pack("4sl", group_bytes, socket.INADDR_ANY)
            udp_sock.setsockopt(socket.IPPROTO_IP, socket.IP_ADD_MEMBERSHIP, mreq)
        except Exception:
            pass
        for lan_ip in get_lan_ipv4_addresses():
            if lan_ip == "127.0.0.1":
                continue
            try:
                if_mreq = group_bytes + socket.inet_aton(lan_ip)
                udp_sock.setsockopt(socket.IPPROTO_IP, socket.IP_ADD_MEMBERSHIP, if_mreq)
            except Exception:
                pass
    except Exception:
        return None

    def loop() -> None:
        while not stop_event.is_set():
            try:
                data, addr = udp_sock.recvfrom(1024)
            except socket.timeout:
                continue
            except OSError:
                break
            try:
                if not store.udp_discovery_enabled:
                    continue
                msg = data.decode("utf-8", errors="ignore").strip()
                if not msg.startswith("LOOTSTREAM_DISCOVER"):
                    continue
                lan_ips = [ip for ip in get_lan_ipv4_addresses() if ip != "127.0.0.1"] or ["127.0.0.1"]
                scheme = store.active_scheme()
                ts_ip = get_tailscale_ipv4_address() if store.remote_access_tailscale_enabled else ""
                with store.lock:
                    payload = {
                        "service": "lootstream-host",
                        "serverId": store.server_id,
                        "serverName": store.server_name,
                        "hostPlatform": "Linux",
                        "port": store.port,
                        "https": store.https_active,
                        "urls": [f"{scheme}://{ip}:{store.port}" for ip in lan_ips],
                        "requiresPin": bool(store.pin),
                        "quickCodeActive": True,
                    }
                    if ts_ip:
                        payload["tailscaleIp"] = ts_ip
                        payload["tailscaleUrl"] = f"{scheme}://{ts_ip}:{store.port}"
                    resp = json.dumps(payload).encode("utf-8")
                udp_sock.sendto(resp, addr)
            except Exception:
                pass

    threading.Thread(target=loop, daemon=True).start()
    return udp_sock


def start_linux_host(
    folders: List[str],
    host: str = "0.0.0.0",
    port: Optional[int] = 8765,
    pin: str = "",
    server_name: Optional[str] = None,
    state_path: Optional[str] = None,
    enable_ffprobe: bool = True,
    discovery_port: int = DISCOVERY_PORT,
    enable_update_autocheck: bool = True,
) -> ThreadingHttpServer:
    store = LinuxHostStore(
        folders=folders,
        server_name=server_name or f"{socket.gethostname()} Linux Host",
        pin=pin,
        port=port if port is not None else 8765,
        state_path=state_path,
        enable_ffprobe=enable_ffprobe,
    )
    if port is not None:
        store.port = int(port)
    bind_port = store.port

    httpd: Optional[ThreadingHttpServer] = None
    for attempt in range(6):
        try:
            httpd = ThreadingHttpServer((host, bind_port), LootStreamLinuxHandler)
            break
        except OSError as exc:
            if exc.errno == errno.EADDRINUSE and attempt < 5:
                time.sleep(0.3)
                continue
            raise
    assert httpd is not None
    actual_port = httpd.server_address[1]
    store.port = actual_port

    if store.use_https:
        ok_cert, cert_f, key_f, cert_msg = ensure_self_signed_tls_cert(
            store.state_path,
            store.https_cert_path,
            store.https_key_path,
            force_regenerate=False,
        )
        if ok_cert and os.path.isfile(cert_f) and os.path.isfile(key_f):
            try:
                ssl_ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
                ssl_ctx.load_cert_chain(certfile=cert_f, keyfile=key_f)
                httpd.socket = ssl_ctx.wrap_socket(httpd.socket, server_side=True)
                store.https_active = True
                store.https_last_error = ""
                store.log_event(f"HTTPS/TLS active using {cert_f}")
            except Exception as exc:
                store.https_active = False
                store.https_last_error = f"SSL wrap failed ({exc}); fell back to HTTP"
                store.log_event(store.https_last_error)
        else:
            store.https_active = False
            store.https_last_error = cert_msg
            store.log_event(f"HTTPS disabled ({cert_msg}); using HTTP")
    else:
        store.https_active = False

    httpd.store = store  # type: ignore[attr-defined]
    stop_event = threading.Event()
    udp_sock = start_udp_discovery_responder(store, stop_event, discovery_port=discovery_port)
    store.start_idle_optimizer()
    store.dvr.start_scheduler()
    store.peers.start_background_sync()
    orig_close = httpd.server_close

    def close_all() -> None:
        stop_event.set()
        store.stop_idle_optimizer()
        store.dvr.stop_scheduler()
        store.peers.stop_background_sync()
        if udp_sock is not None:
            try:
                udp_sock.close()
            except Exception:
                pass
        orig_close()

    httpd.server_close = close_all  # type: ignore[method-assign]
    thread = threading.Thread(target=httpd.serve_forever, daemon=True)
    thread.start()
    if enable_update_autocheck:
        store.trigger_background_update_check(delay_sec=2.0, force=False)
    return httpd


def launch_desktop_window(
    url: str,
    store: Optional[LinuxHostStore] = None,
    lan_urls: Optional[List[str]] = None,
    force_browser: bool = False,
) -> bool:
    """
    Launch LootStream as an actual standalone Linux desktop application.
    Returns True if a desktop app window was opened and closed (meaning the
    foreground app session finished cleanly), or False to stay running in
    background/headless server mode.
    """
    if not (os.environ.get("DISPLAY") or os.environ.get("WAYLAND_DISPLAY")):
        return False

    if force_browser:
        try:
            webbrowser.open(url)
        except Exception:
            pass
        return False

    try:
        from lootstream_desktop_app import launch_native_desktop_app

        launched = launch_native_desktop_app(url, store=store, lan_urls=lan_urls)
        if launched:
            return True
    except Exception as exc:
        print(f"[LootStream] Native desktop GUI unavailable ({exc}); continuing in server mode.")

    print(
        "[LootStream] Native desktop GUI library (GTK WebKit2 or Tkinter) is missing. "
        "Install python3-gi + gir1.2-webkit2-4.1 (or python3-tk) to display the desktop app window."
    )
    return False


def default_media_folders() -> List[str]:
    candidates = [
        os.path.expanduser("~/Videos"),
        os.path.expanduser("~/Movies"),
        os.path.expanduser("~/Music"),
        os.path.expanduser("~/Downloads"),
    ]
    found = [d for d in candidates if os.path.isdir(d)]
    return found or [os.path.expanduser("~")]


def main() -> None:
    parser = argparse.ArgumentParser(description="LootStream Linux Desktop App & Media Host")
    parser.add_argument("--folders", nargs="*", default=None, help="Initial media directories to scan")
    parser.add_argument("--port", type=int, default=None, help="HTTP/HTTPS server port (default: saved or 8765)")
    parser.add_argument("--pin", default="", help="Optional pairing PIN")
    parser.add_argument("--name", default=f"{socket.gethostname()} Linux Host", help="Display name for this host")
    parser.add_argument("--profile-name", default=None, help="Create or update the initial host profile name")
    parser.add_argument(
        "--profile-rating",
        default=None,
        choices=list(CONTENT_RATING_LIMITS),
        help="Content rating limit for the initial host profile (G, PG, PG-13, R, NC-17)",
    )
    parser.add_argument("--no-open", action="store_true", help="Run headless server without opening desktop app window")
    parser.add_argument("--open-browser", action="store_true", help="Explicitly open URL in web browser instead of native app")
    args = parser.parse_args()

    config_dir = os.path.join(
        os.environ.get("XDG_CONFIG_HOME", os.path.expanduser("~/.config")),
        "lootstream-host",
    )
    state_file = os.path.join(config_dir, "state.json")
    folders = args.folders if args.folders is not None else default_media_folders()

    srv = start_linux_host(
        folders=folders,
        host="0.0.0.0",
        port=args.port,
        pin=args.pin,
        server_name=args.name,
        state_path=state_file,
    )
    store_ref: LinuxHostStore = srv.store  # type: ignore[attr-defined]
    if args.profile_name or args.profile_rating:
        active_prof = store_ref.get_active_profile()
        if args.profile_name and args.profile_name.strip().lower() != active_prof.get("name", "").lower() and store_ref.profile_setup_completed:
            store_ref.create_profile(
                name=args.profile_name.strip(),
                max_rating=args.profile_rating or "NC-17",
                select=True,
            )
        else:
            store_ref.update_profile(
                active_prof["id"],
                name=args.profile_name.strip() if args.profile_name else None,
                max_rating=args.profile_rating if args.profile_rating else None,
            )
    elif args.no_open and not store_ref.profile_setup_completed and sys.stdin.isatty():
        try:
            print("\n=== Initial Host Profile Setup ===")
            entered_name = input("Profile name [Main]: ").strip() or "Main"
            print("Content rating limit options: G, PG, PG-13, R, NC-17")
            entered_rating = input("Max content rating [NC-17]: ").strip() or "NC-17"
            active_prof = store_ref.get_active_profile()
            store_ref.update_profile(
                active_prof["id"],
                name=entered_name,
                max_rating=entered_rating,
            )
            print(f"Saved host profile '{entered_name}' (limit: {normalize_profile_max_rating(entered_rating)}).\n")
        except (EOFError, KeyboardInterrupt):
            pass

    actual_port = store_ref.port
    scheme = store_ref.active_scheme()
    lan_ips = get_lan_ipv4_addresses()
    lan_urls = [f"{scheme}://{ip}:{actual_port}" for ip in lan_ips]
    local_url = f"{scheme}://127.0.0.1:{actual_port}/"
    print(f"LootStream Linux Host running at {local_url}")
    for u in lan_urls:
        print(f"  Android LAN URL: {u}")
    if store_ref.remote_access_tailscale_enabled:
        ts_info = store_ref.detect_tailscale_status(trigger_up=False)
        if ts_info.get("tailscaleUrl"):
            print(f"  Tailscale Remote URL: {ts_info['tailscaleUrl']}")
        else:
            print(f"  Tailscale Remote: {ts_info.get('status') or 'Run: sudo tailscale up'}")
    print(f"  Indexed items: {len(store_ref.catalog)}")
    active_p = store_ref.get_active_profile()
    print(f"  Active Profile: {active_p['name']} (Max Rating: {active_p['maxRating']})")

    relaunch_event = threading.Event()

    def request_relaunch() -> None:
        relaunch_event.set()
        close_cb = getattr(srv.store, "_close_window_callback", None)  # type: ignore[attr-defined]
        if close_cb is not None:
            try:
                close_cb()
            except Exception:
                pass

    srv.store._relaunch_callback = request_relaunch  # type: ignore[attr-defined]

    if not args.no_open:
        closed_from_app = launch_desktop_window(
            local_url,
            store=srv.store,  # type: ignore[attr-defined]
            lan_urls=lan_urls,
            force_browser=args.open_browser,
        )
        if closed_from_app:
            print("LootStream desktop app closed. Stopping server...")
            srv.shutdown()
            srv.server_close()
            if relaunch_event.is_set():
                time.sleep(0.25)
                os.execv(sys.executable, [sys.executable, str(Path(__file__).resolve()), *sys.argv[1:]])
            return

    try:
        while not relaunch_event.is_set():
            time.sleep(0.5)
    except KeyboardInterrupt:
        print("\nShutting down LootStream Linux Host...")
        srv.shutdown()
        srv.server_close()
        return

    srv.shutdown()
    srv.server_close()
    if relaunch_event.is_set():
        time.sleep(0.25)
        os.execv(sys.executable, [sys.executable, str(Path(__file__).resolve()), *sys.argv[1:]])


if __name__ == "__main__":
    main()
