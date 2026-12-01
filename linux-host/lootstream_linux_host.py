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
import struct
import subprocess
import sys
import tempfile
import threading
import time
import uuid
import webbrowser
from datetime import datetime, timezone
from pathlib import Path
from typing import Dict, List, Optional, Tuple
from urllib.parse import parse_qs, quote, unquote, urlparse
from urllib.request import Request as UrlRequest, urlopen

APP_VERSION = "1.0.0"
DEFAULT_GITHUB_REPO = (os.environ.get("LOOTSTREAM_GITHUB_REPO") or "BIGBKOG/LootStream").strip()
UPDATE_CHECK_INTERVAL_SEC = 12 * 3600
DISCOVERY_PORT = 8766
DISCOVERY_MULTICAST_GROUP = "239.255.87.66"

VIDEO_EXTS = {".mp4", ".mkv", ".webm", ".mov", ".avi", ".m4v", ".ts", ".ogv"}
AUDIO_EXTS = {".mp3", ".flac", ".wav", ".m4a", ".aac", ".ogg", ".opus"}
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
    ".jpg": "image/jpeg",
    ".jpeg": "image/jpeg",
    ".png": "image/png",
    ".webp": "image/webp",
}

WEB_DIR = Path(__file__).resolve().parent / "web"


def get_lan_ipv4_addresses() -> List[str]:
    ips: List[str] = []
    try:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.settimeout(0.3)
        sock.connect(("10.255.255.255", 1))
        primary = sock.getsockname()[0]
        sock.close()
        if primary and not primary.startswith("127."):
            ips.append(primary)
    except Exception:
        pass

    try:
        out = subprocess.check_output(["ip", "-4", "-o", "addr", "show"], text=True, timeout=1.5)
        for line in out.splitlines():
            m = re.search(r"\binet\s+(\d+\.\d+\.\d+\.\d+)/", line)
            if m:
                ip = m.group(1)
                if not ip.startswith("127.") and ip not in ips:
                    ips.append(ip)
    except Exception:
        pass

    return ips or ["127.0.0.1"]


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


_RELEASE_TAG_RE = re.compile(
    r"(?i)\b(2160p|1080p|720p|480p|4k|uhd|hdr10\+?|hdr|dv|dolby|bluray|blu-ray|bdrip|brrip|web-dl|webdl|webrip|hdtv|dvdrip|remux|proper|repack|extended|unrated|directors?\.?cut|x264|x265|h\.?264|h\.?265|hevc|av1|aac|ac3|eac3|dts|atmos|truehd|10bit|8bit|nf|amzn|dsnp|hmax)\b.*$"
)
_SEASON_EP_RE = re.compile(r"(?i)[\s._-]*(?:S\d{1,2}\s*E\d{1,3}|\d{1,2}x\d{1,3})\b.*$")
_YEAR_RE = re.compile(r"(?:^|[\s._(\[])((?:19|20)\d{2})(?:[\s._)\]]|$)")


def _parse_media_query(entry: dict) -> Tuple[str, Optional[int], bool]:
    mtype = str(entry.get("mediaType") or "MOVIE").upper()
    is_series = mtype in ("SERIES", "EPISODE") or bool(entry.get("seriesName"))
    raw = str(entry.get("seriesName") or "") if (mtype == "EPISODE" and entry.get("seriesName")) else str(entry.get("title") or "")
    if _SEASON_EP_RE.search(raw) or _SEASON_EP_RE.search(str(entry.get("title") or "")):
        is_series = True
    work = _SEASON_EP_RE.sub(" ", raw).replace(".", " ").replace("_", " ")
    yr = entry.get("releaseYear")
    if yr is None:
        ym = _YEAR_RE.search(work)
        if ym and ym.group(1).isdigit():
            yr = int(ym.group(1))
    work = _RELEASE_TAG_RE.sub(" ", work)
    if yr:
        work = re.sub(rf"[\[(\s]*{yr}[\])\s]*", " ", work)
    work = re.sub(r"\[[^\]]*\]|\([^)]*\)", " ", work)
    work = re.sub(r"\s+", " ", work).strip(" -:|")
    return (work or str(entry.get("seriesName") or entry.get("title") or "").strip(), yr, is_series)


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
        self.server_id = hashlib.sha256(socket.gethostname().encode("utf-8")).hexdigest()[:12]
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
        self.metadata_by_id: Dict[str, dict] = {}
        self._enrich_thread: Optional[threading.Thread] = None
        self.quick_code: str = f"{secrets.randbelow(1000000):06d}"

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

        if self.state_path and os.path.isfile(self.state_path):
            _enforce_owner_only(os.path.dirname(self.state_path), is_dir=True)
            _enforce_owner_only(self.state_path, is_dir=False)
            self._load_state()
            self.update_state["autoCheckUpdates"] = self.auto_check_updates
            self.update_state["lastCheckedAt"] = self.last_update_check_at

        for f in folders:
            abs_f = os.path.abspath(os.path.expanduser(f))
            if os.path.isdir(abs_f) and abs_f not in self.folders:
                self.folders.append(abs_f)

        self.scan_library()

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
            if "autoCheckUpdates" in data:
                self.auto_check_updates = bool(data.get("autoCheckUpdates", True))
            self.last_update_check_at = int(data.get("lastUpdateCheckAt") or 0)
            self.installed_update_stamp = str(data.get("installedUpdateStamp") or "")
            self.dismissed_update_stamp = str(data.get("dismissedUpdateStamp") or "")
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
                        "pin": self.pin,
                        "folders": self.folders,
                        "tokens": sorted(self.tokens),
                        "progress": self.progress,
                        "pairedDevices": self.paired_devices[-25:],
                        "durationCache": self.duration_cache,
                        "metadataById": self.metadata_by_id,
                        "autoCheckUpdates": self.auto_check_updates,
                        "lastUpdateCheckAt": self.last_update_check_at,
                        "installedUpdateStamp": self.installed_update_stamp,
                        "dismissedUpdateStamp": self.dismissed_update_stamp,
                    },
                    f,
                    indent=2,
                )
            _enforce_owner_only(self.state_path, is_dir=False)
        except Exception:
            pass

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
    ) -> None:
        with self.lock:
            if server_name is not None and server_name.strip():
                self.server_name = server_name.strip()
            if clear_pin:
                self.pin = ""
            elif pin is not None and pin.strip():
                self.pin = pin.strip()
            self._save_state()
        self.log_event("Updated host configuration")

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
                    if not (is_video or is_audio):
                        continue

                    full_path = os.path.join(root, fname)
                    item_id = hashlib.sha256(full_path.encode("utf-8")).hexdigest()[:16]
                    if item_id in by_id:
                        continue

                    try:
                        stat = os.stat(full_path)
                    except OSError:
                        continue

                    stem = Path(fname).stem
                    year_match = re.search(r"\((\d{4})\)", stem)
                    release_year = int(year_match.group(1)) if year_match else None

                    series_name = None
                    season_num = None
                    episode_num = None
                    media_type = "AUDIO" if is_audio else "VIDEO"

                    ep_match = re.match(r"^(.*?)[.\s_-]+[Ss](\d{1,2})[Ee](\d{1,2})(?:[.\s_-]*(.*))?$", stem)
                    if is_video and ep_match:
                        media_type = "EPISODE"
                        series_name = re.sub(r"[._]+", " ", ep_match.group(1)).strip(" -")
                        season_num = int(ep_match.group(2))
                        episode_num = int(ep_match.group(3))
                    elif is_video:
                        lower_parts = [p.lower() for p in Path(full_path).parts]
                        if any(k in lower_parts for k in ("tv", "shows", "series", "anime")):
                            media_type = "SERIES"
                        else:
                            media_type = "MOVIE"

                    clean_title = re.sub(r"[._]+", " ", stem).strip()
                    parent_name = Path(root).name or "Linux Host"
                    poster_path, backdrop_path = find_local_artwork(full_path)

                    cache_key = f"{item_id}:{int(stat.st_mtime)}"
                    dur_ms = duration_cache.get(cache_key, 0)
                    if dur_ms == 0 and self.enable_ffprobe:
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
                        "subtitle": series_name or parent_name,
                        "overview": f"Hosted from {server_name} ({Path(full_path).parent.name})",
                        "mediaType": media_type,
                        "streamUrl": f"/api/stream/{item_id}",
                        "posterUrl": f"/api/artwork/{item_id}?kind=poster" if poster_path else "",
                        "backdropUrl": f"/api/artwork/{item_id}?kind=backdrop" if backdrop_path else "",
                        "durationMs": dur_ms,
                        "releaseYear": release_year,
                        "genres": [series_name or parent_name],
                        "codecBadge": ext.lstrip(".").upper(),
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

    def is_valid_token(self, auth_header: Optional[str]) -> bool:
        with self.lock:
            if auth_header and auth_header.lower().startswith("bearer "):
                token = auth_header[7:].strip()
                return bool(token) and token in self.tokens
            return False

    def is_authorized(self, auth_header: Optional[str]) -> bool:
        with self.lock:
            if auth_header and auth_header.lower().startswith("bearer "):
                token = auth_header[7:].strip()
                if token and token in self.tokens:
                    return True
            return (not self.pin) and (len(self.tokens) == 0)

    def has_metadata_keys(self) -> bool:
        tmdb_key, omdb_key = _load_private_api_keys(self.state_path)
        return bool(tmdb_key or omdb_key)

    def get_metadata_provider_status(self) -> Tuple[bool, bool]:
        tmdb_key, omdb_key = _load_private_api_keys(self.state_path)
        return bool(tmdb_key), bool(omdb_key)

    def lookup_metadata(
        self,
        title: str,
        year: Optional[int],
        media_type: str,
        data_saver: bool = False,
        tmdb_id: Optional[str] = None,
        imdb_id: Optional[str] = None,
    ) -> Tuple[bool, Optional[dict]]:
        tmdb_key, omdb_key = _load_private_api_keys(self.state_path)
        if not tmdb_key and not omdb_key:
            return False, None

        clean_title = (title or "").strip()
        clean_imdb = (imdb_id or "").strip()
        clean_tmdb = (str(tmdb_id or "")).strip()
        if not clean_title and not clean_imdb and not clean_tmdb:
            return True, None

        is_series = media_type.lower() in ("tv", "series", "episode")
        cache_key = (
            f"{'tv' if is_series else 'mv'}:{clean_title.lower()}:{year or ''}:"
            f"{clean_tmdb}:{clean_imdb}:{'1' if data_saver else '0'}"
        )
        with self.lock:
            if cache_key in self.metadata_cache:
                return True, self.metadata_cache[cache_key]

        meta: Optional[dict] = None
        if clean_tmdb and tmdb_key:
            meta = self._fetch_tmdb_details(tmdb_key, "tv" if is_series else "movie", clean_tmdb, data_saver)
            if meta is None:
                meta = self._fetch_tmdb_details(tmdb_key, "movie" if is_series else "tv", clean_tmdb, data_saver)
        elif clean_imdb:
            if tmdb_key:
                find_res = _http_get_json_safe(
                    f"https://api.themoviedb.org/3/find/{quote(clean_imdb)}?api_key={quote(tmdb_key)}&external_source=imdb_id"
                ) or {}
                mv_hits = find_res.get("movie_results") or []
                tv_hits = find_res.get("tv_results") or []
                if mv_hits and not (is_series and tv_hits):
                    meta = self._fetch_tmdb_details(tmdb_key, "movie", str(mv_hits[0].get("id")), data_saver)
                elif tv_hits:
                    meta = self._fetch_tmdb_details(tmdb_key, "tv", str(tv_hits[0].get("id")), data_saver)
            if meta is None and omdb_key:
                meta = self._lookup_omdb_by_id(omdb_key, clean_imdb)

        if meta is None and clean_title:
            if tmdb_key:
                meta = self._lookup_tmdb(tmdb_key, clean_title, year, is_series, data_saver)
            if meta is None and omdb_key:
                meta = self._lookup_omdb(omdb_key, clean_title, year, is_series)
            elif meta is not None and omdb_key and (not meta.get("posterUrl") or not meta.get("cast") or not meta.get("overview")):
                gap = self._lookup_omdb(omdb_key, clean_title, year, is_series)
                if gap:
                    for fld in ("posterUrl", "overview", "director", "imdbId", "releaseYear", "communityRating"):
                        if not meta.get(fld) and gap.get(fld):
                            meta[fld] = gap[fld]
                    if not meta.get("cast") and gap.get("cast"):
                        meta["cast"] = gap["cast"]
                    if not meta.get("genres") and gap.get("genres"):
                        meta["genres"] = gap["genres"]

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
        if not tmdb_key and not omdb_key:
            return False, []

        clean_title = (title or "").strip()
        clean_imdb = (imdb_id or "").strip()
        clean_tmdb = (tmdb_id or "").strip()
        is_series = media_type.lower() in ("tv", "series", "episode")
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

        if tmdb_key:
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
            otype = "series" if is_series else "movie"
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
                results.append(
                    {
                        "tmdbId": "",
                        "imdbId": iid,
                        "title": str(cand.get("Title") or "").strip(),
                        "releaseYear": int(yr_raw) if yr_raw.isdigit() else None,
                        "mediaType": "SERIES" if str(cand.get("Type", "")).lower() == "series" else "MOVIE",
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
            f"https://api.themoviedb.org/3/{kind}/{quote(str(hit_id))}?api_key={quote(tmdb_key)}&append_to_response=credits,external_ids"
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
        return {
            "title": clean(res.get("Title")),
            "mediaType": "SERIES" if raw_type == "series" else "MOVIE",
            "posterUrl": poster,
            "backdropUrl": "",
            "overview": clean(res.get("Plot")),
            "releaseYear": int(yr) if yr.isdigit() else None,
            "communityRating": float(rt) if rt.replace(".", "", 1).isdigit() else None,
            "genres": [x.strip() for x in clean(res.get("Genre")).split(",") if x.strip()],
            "cast": [x.strip() for x in clean(res.get("Actors")).split(",") if x.strip()][:10],
            "director": clean(res.get("Director")),
            "imdbId": clean(res.get("imdbID")),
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
    ) -> Optional[dict]:
        otype = "series" if is_series else "movie"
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

        query_title, query_year, is_series = _parse_media_query(entry)
        configured, meta = self.lookup_metadata(
            query_title,
            query_year,
            "tv" if is_series else "movie",
        )
        if not configured:
            return False, None
        if not meta:
            return True, None

        saved = dict(meta)
        # Keep episode title when item is an episode (override mostly affects series/movie info)
        if entry.get("mediaType") == "EPISODE":
            saved["title"] = entry.get("title", "")
            saved["mediaType"] = "EPISODE"
        saved["isManualOverride"] = False
        saved["updatedAt"] = int(time.time() * 1000)

        with self.lock:
            self.metadata_by_id[item_id] = saved
            self._save_state()
        return True, saved

    def trigger_background_enrichment(self, force: bool = False) -> None:
        if not self.has_metadata_keys():
            return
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
                if not force and (existing.get("posterUrl") or existing.get("overview")):
                    continue
                configured, matched = self.enrich_item_metadata(iid, force=force)
                if not configured:
                    break
                if matched:
                    updated_count += 1
                time.sleep(0.18)
            if updated_count > 0:
                self.log_event(f"Auto-matched TMDb/OMDb metadata for {updated_count} titles")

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
            ok, full = self.lookup_metadata(
                str(payload.get("title") or entry.get("title") or ""),
                payload.get("releaseYear"),
                "tv" if mtype.upper() in ("SERIES", "EPISODE", "TV") else "movie",
                tmdb_id=str(payload.get("tmdbId") or ""),
                imdb_id=str(payload.get("imdbId") or ""),
            )
            if ok and full:
                merged_payload = dict(full)
                # Preserve user type if EPISODE
                if entry.get("mediaType") == "EPISODE":
                    merged_payload["title"] = entry.get("title", "")
                    merged_payload["mediaType"] = "EPISODE"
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
            "overview": str(payload.get("overview") if "overview" in payload else existing.get("overview") or "").strip(),
            "releaseYear": yr_val if yr_val is not None else existing.get("releaseYear"),
            "communityRating": rt_val if rt_val is not None else existing.get("communityRating"),
            "genres": as_str_list(payload.get("genres")) if "genres" in payload else existing.get("genres", []),
            "cast": as_str_list(payload.get("cast"))[:12] if "cast" in payload else existing.get("cast", []),
            "director": str(payload.get("director") if "director" in payload else existing.get("director") or "").strip(),
            "imdbId": str(payload.get("imdbId") if "imdbId" in payload else existing.get("imdbId") or "").strip(),
            "tmdbId": str(payload.get("tmdbId") if "tmdbId" in payload else existing.get("tmdbId") or "").strip(),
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
        if self.has_metadata_keys() and entry.get("mediaType") != "AUDIO":
            _, fresh = self.enrich_item_metadata(item_id, force=True)
            return fresh
        return None

    def build_public_items(self) -> List[dict]:
        with self.lock:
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
                    if meta.get("mediaType") and meta["mediaType"] in ("MOVIE", "SERIES", "EPISODE", "VIDEO"):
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
                    item_out["metadataProvider"] = meta.get("providerName", "")
                    item_out["isMetadataManual"] = bool(meta.get("isManualOverride", False))
                    item_out["metadataUpdatedAt"] = meta.get("updatedAt", 0)
                else:
                    item_out["cast"] = []
                    item_out["director"] = ""
                    item_out["imdbId"] = ""
                    item_out["communityRating"] = None
                    item_out["metadataProvider"] = ""
                    item_out["isMetadataManual"] = False
                    item_out["metadataUpdatedAt"] = 0

                item_out["originalTitle"] = entry.get("title", "")
                item_out["durationMs"] = prog.get("durationMs") or entry.get("durationMs", 0)
                item_out["playbackPositionMs"] = prog.get("playbackPositionMs", 0)
                item_out["isFavorite"] = prog.get("isFavorite", False)
                item_out["watchStatus"] = prog.get("watchStatus", "UNWATCHED")
                item_out["playCount"] = prog.get("playCount", 0)
                item_out["lastPlayedAt"] = prog.get("lastPlayedAt", 0)
                items.append(item_out)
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
            api_url = f"https://api.github.com/repos/{DEFAULT_GITHUB_REPO}/releases?per_page=8"
            raw = _http_get_json_any_safe(api_url, {"Accept": "application/vnd.github+json"})
            if not isinstance(raw, list):
                with self.lock:
                    self.update_state["status"] = "error"
                    self.update_state["error"] = "Unable to reach GitHub Releases API."
                    self.update_state["message"] = "Could not check GitHub Releases."
                return self.get_update_status()

            install_kind = _detect_linux_install_kind()
            preferred_asset = "LootStreamHost-Linux.deb" if install_kind == "deb" else "LootStreamHost-Linux.run"
            fallback_asset = "LootStreamHost-Linux.run" if install_kind == "deb" else "LootStreamHost-Linux.deb"
            local_sem = _parse_semver_tuple(APP_VERSION) or (1, 0, 0)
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
        asset_url = str(status.get("assetUrl") or "")
        asset_name = str(status.get("assetName") or "")
        release_url = str(status.get("releaseUrl") or f"https://github.com/{DEFAULT_GITHUB_REPO}/releases")
        release_stamp = str(status.get("releaseStamp") or "")
        if not asset_url or not (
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

    def _send_static_file(self, file_path: Path) -> None:
        if not file_path.is_file():
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        mime, _ = mimetypes.guess_type(str(file_path))
        data = file_path.read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", f"{mime or 'application/octet-stream'}; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def _read_json_body(self) -> dict:
        length = int(self.headers.get("Content-Length", "0") or "0")
        if length <= 0:
            return {}
        raw = self.rfile.read(length).decode("utf-8", errors="replace")
        try:
            return json.loads(raw) if raw.strip() else {}
        except Exception:
            return {}

    def do_HEAD(self) -> None:
        parsed = urlparse(self.path)
        if parsed.path.startswith("/api/stream/"):
            self._serve_stream(parsed.path, head_only=True)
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

        # Android + Host Shared API
        if path == "/api/info":
            with self.store.lock:
                self._send_json(
                    200,
                    {
                        "serverId": self.store.server_id,
                        "serverName": self.store.server_name,
                        "version": APP_VERSION,
                        "hostPlatform": "Linux",
                        "requiresPin": bool(self.store.pin),
                        "itemCount": len(self.store.catalog),
                    },
                )
            return

        if path == "/api/library":
            if not self.store.is_authorized(self.headers.get("Authorization")):
                self._send_json(401, {"error": "Unauthorized"})
                return
            items = self.store.build_public_items()
            self._send_json(
                200,
                {
                    "serverId": self.store.server_id,
                    "serverName": self.store.server_name,
                    "items": items,
                },
            )
            return

        if path.startswith("/api/stream/"):
            self._serve_stream(path, head_only=False)
            return

        if path.startswith("/api/artwork/"):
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

        if path == "/api/metadata/lookup":
            if not self._is_local_loopback() and not self.store.is_valid_token(self.headers.get("Authorization")):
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
            configured, meta = self.store.lookup_metadata(
                title,
                year_val,
                mtype,
                data_saver=data_saver,
                tmdb_id=tmdb_id or None,
                imdb_id=imdb_id or None,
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
            if not self._is_local_loopback() and not self.store.is_valid_token(self.headers.get("Authorization")):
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
            items = self.store.build_public_items()
            lan_ips = get_lan_ipv4_addresses()
            lan_urls = [f"http://{ip}:{self.store.port}" for ip in lan_ips]
            primary_url = lan_urls[0] if lan_urls else f"http://127.0.0.1:{self.store.port}"
            providers_configured = self.store.has_metadata_keys()
            tmdb_set, omdb_set = self.store.get_metadata_provider_status()
            upd_info = self.store.get_update_status()
            with self.store.lock:
                quick_code = self.store.quick_code
                quick_pair_uri = (
                    f"lootstream://pair?url={quote(primary_url, safe='')}"
                    f"&code={quote(quick_code, safe='')}"
                    f"&name={quote(self.store.server_name, safe='')}"
                )
                self._send_json(
                    200,
                    {
                        "serverId": self.store.server_id,
                        "serverName": self.store.server_name,
                        "version": APP_VERSION,
                        "hostPlatform": "Linux",
                        "port": self.store.port,
                        "requiresPin": bool(self.store.pin),
                        "metadataProvidersConfigured": providers_configured,
                        "tmdbConfigured": tmdb_set,
                        "omdbConfigured": omdb_set,
                        "quickCode": quick_code,
                        "quickPairUri": quick_pair_uri,
                        "lanUrls": lan_urls,
                        "folders": list(self.store.folders),
                        "pairedDevices": list(self.store.paired_devices),
                        "activityLog": list(self.store.activity_log[-30:]),
                        "ffprobeAvailable": shutil.which("ffprobe") is not None,
                        "updateInfo": upd_info,
                        "items": items,
                    },
                )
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
                resp = {
                    "token": token,
                    "serverId": self.store.server_id,
                    "serverName": self.store.server_name,
                    "version": APP_VERSION,
                    "hostPlatform": "Linux",
                }
            self.store.log_event(f"Paired Android device: {device_name}")
            self._send_json(200, resp)
            return

        if path.startswith("/api/items/"):
            is_local_loopback = self.client_address[0] in ("127.0.0.1", "::1")
            if not is_local_loopback and not self.store.is_authorized(self.headers.get("Authorization")):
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

        if path == "/api/host/config":
            payload = self._read_json_body()
            self.store.update_config(
                server_name=payload.get("serverName"),
                pin=payload.get("pin"),
                clear_pin=bool(payload.get("clearPin", False)),
            )
            self._send_json(200, {"ok": True})
            return

        if path == "/api/host/quick-code/refresh":
            new_code = self.store.refresh_quick_code()
            lan_ips = get_lan_ipv4_addresses()
            primary_url = f"http://{lan_ips[0]}:{self.store.port}" if lan_ips else f"http://127.0.0.1:{self.store.port}"
            with self.store.lock:
                quick_pair_uri = (
                    f"lootstream://pair?url={quote(primary_url, safe='')}"
                    f"&code={quote(new_code, safe='')}"
                    f"&name={quote(self.store.server_name, safe='')}"
                )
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
            if not self.store.has_metadata_keys():
                self._send_json(400, {"ok": False, "error": "No TMDB/OMDb key configured in secrets.env"})
                return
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

    def _serve_stream(self, path: str, head_only: bool) -> None:
        item_id = unquote(path[len("/api/stream/") :])
        with self.store.lock:
            entry = self.store.by_id.get(item_id)
        if not entry or not os.path.isfile(entry["filePath"]):
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return

        file_path = entry["filePath"]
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
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(content_len))
        if partial:
            self.send_header("Content-Range", f"bytes {start}-{end}/{total_len}")
        self.end_headers()

        if head_only:
            return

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


def start_udp_discovery_responder(
    store: LinuxHostStore,
    stop_event: threading.Event,
    discovery_port: int = DISCOVERY_PORT,
) -> Optional[socket.socket]:
    try:
        udp_sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        udp_sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        udp_sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        udp_sock.bind(("0.0.0.0", discovery_port))
        udp_sock.settimeout(0.6)
        try:
            mreq = struct.pack("4sl", socket.inet_aton(DISCOVERY_MULTICAST_GROUP), socket.INADDR_ANY)
            udp_sock.setsockopt(socket.IPPROTO_IP, socket.IP_ADD_MEMBERSHIP, mreq)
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
                msg = data.decode("utf-8", errors="ignore").strip()
                if not msg.startswith("LOOTSTREAM_DISCOVER"):
                    continue
                lan_ips = get_lan_ipv4_addresses()
                with store.lock:
                    resp = json.dumps(
                        {
                            "service": "lootstream-host",
                            "serverId": store.server_id,
                            "serverName": store.server_name,
                            "hostPlatform": "Linux",
                            "port": store.port,
                            "urls": [f"http://{ip}:{store.port}" for ip in lan_ips],
                            "requiresPin": bool(store.pin),
                            "quickCodeActive": True,
                        }
                    ).encode("utf-8")
                udp_sock.sendto(resp, addr)
            except Exception:
                pass

    threading.Thread(target=loop, daemon=True).start()
    return udp_sock


def start_linux_host(
    folders: List[str],
    host: str = "0.0.0.0",
    port: int = 8765,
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
        port=port,
        state_path=state_path,
        enable_ffprobe=enable_ffprobe,
    )
    httpd = ThreadingHttpServer((host, port), LootStreamLinuxHandler)
    actual_port = httpd.server_address[1]
    store.port = actual_port
    httpd.store = store  # type: ignore[attr-defined]
    stop_event = threading.Event()
    udp_sock = start_udp_discovery_responder(store, stop_event, discovery_port=discovery_port)
    orig_close = httpd.server_close

    def close_all() -> None:
        stop_event.set()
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
    parser.add_argument("--port", type=int, default=8765, help="HTTP server port (default: 8765)")
    parser.add_argument("--pin", default="", help="Optional pairing PIN")
    parser.add_argument("--name", default=f"{socket.gethostname()} Linux Host", help="Display name for this host")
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
    lan_ips = get_lan_ipv4_addresses()
    lan_urls = [f"http://{ip}:{args.port}" for ip in lan_ips]
    local_url = f"http://127.0.0.1:{args.port}/"
    print(f"LootStream Linux Host running at {local_url}")
    for u in lan_urls:
        print(f"  Android LAN URL: {u}")
    print(f"  Indexed items: {len(srv.store.catalog)}")  # type: ignore[attr-defined]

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
