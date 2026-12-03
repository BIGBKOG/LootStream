#!/usr/bin/env python3
"""
LootStream PC Host — Cross-platform stdlib media server matching LootStreamHost.exe.
Supports /api/info, /api/pair, /api/library, /api/stream/{id} (HTTP 206 Range),
and /api/items/{id}/progress|favorite|watched.
"""

import argparse
import hashlib
import http.server
import json
import os
import re
import socket
import socketserver
import sys
import threading
import time
import uuid
from pathlib import Path
from typing import Dict, List, Optional, Tuple
from urllib.parse import parse_qs, quote, unquote, urlparse
from urllib.request import Request as UrlRequest, urlopen

VIDEO_EXTS = {".mp4", ".mkv", ".webm", ".mov", ".avi", ".m4v", ".ts"}
AUDIO_EXTS = {".mp3", ".flac", ".wav", ".m4a", ".aac", ".ogg"}

MIME_MAP = {
    ".mp4": "video/mp4",
    ".m4v": "video/mp4",
    ".mkv": "video/x-matroska",
    ".webm": "video/webm",
    ".mov": "video/quicktime",
    ".avi": "video/x-msvideo",
    ".ts": "video/mp2t",
    ".mp3": "audio/mpeg",
    ".flac": "audio/flac",
    ".wav": "audio/wav",
    ".m4a": "audio/mp4",
    ".aac": "audio/mp4",
    ".ogg": "audio/ogg",
}


CONTENT_RATING_LIMITS = ["G", "PG", "PG-13", "R", "NC-17"]
CONTENT_RATING_RANKS = {
    "G": 1,
    "PG": 2,
    "PG-13": 3,
    "R": 4,
    "NC-17": 5,
}
PROFILE_AVATAR_PALETTE = [
    "#00E5FF",
    "#FF6D00",
    "#00E676",
    "#E040FB",
    "#FFD740",
    "#448AFF",
]


def normalize_content_rating(raw: Optional[str]) -> str:
    text = str(raw or "").strip().upper()
    if not text or text in ("N/A", "NONE", "UNRATED", "NOT RATED", "NR", "UNKNOWN"):
        return ""
    text = text.replace("_", "-").replace(" ", "")
    if text in ("G", "TV-Y", "TVY", "TV-Y7", "TVY7", "TV-Y7-FV", "TV-G", "TVG", "APPROVED", "PASSED"):
        return "G"
    if text in ("PG", "TV-PG", "TVPG", "GP", "M/PG"):
        return "PG"
    if text in ("PG-13", "PG13", "TV-14", "TV14"):
        return "PG-13"
    if text in ("R", "TV-MA", "TVMA", "M"):
        return "R"
    if text in ("NC-17", "NC17", "X", "AO"):
        return "NC-17"
    return ""


def normalize_profile_max_rating(raw: Optional[str]) -> str:
    norm = normalize_content_rating(raw)
    return norm if norm in CONTENT_RATING_RANKS else "NC-17"


def get_content_rating_rank(raw: Optional[str]) -> Optional[int]:
    norm = normalize_content_rating(raw)
    return CONTENT_RATING_RANKS.get(norm) if norm else None


def is_rating_allowed_for_profile(item_rating: Optional[str], max_rating: Optional[str]) -> bool:
    item_rank = get_content_rating_rank(item_rating)
    if item_rank is None:
        return True
    max_rank = CONTENT_RATING_RANKS.get(normalize_profile_max_rating(max_rating), 5)
    return item_rank <= max_rank


class HostStateStore:
    def __init__(
        self,
        folders: List[str],
        server_name: str,
        pin: str,
        state_path: Optional[str] = None,
        initial_profile_name: Optional[str] = None,
        initial_profile_rating: Optional[str] = None,
    ):
        self.lock = threading.Lock()
        self.folders = [os.path.abspath(f) for f in folders if os.path.isdir(f)]
        self.server_name = server_name
        self.pin = pin.strip()
        self.server_id = hashlib.sha256(socket.gethostname().encode("utf-8")).hexdigest()[:12]
        self.tokens: set = set()
        self.progress: Dict[str, dict] = {}
        self.profiles: List[dict] = []
        self.active_profile_id: str = "main"
        self.profile_setup_completed: bool = False
        self.watch_events: List[dict] = []
        self.catalog: List[dict] = []
        self.by_id: Dict[str, dict] = {}
        self.state_path = state_path
        if self.state_path and os.path.isfile(self.state_path):
            self._load_state()
        self._ensure_profiles_initialized(initial_profile_name, initial_profile_rating)
        self.scan_library()

    def _load_state(self) -> None:
        try:
            with open(self.state_path, "r", encoding="utf-8") as f:
                data = json.load(f)
            self.tokens = set(data.get("tokens", []))
            self.progress = dict(data.get("progress", {}))
            if data.get("serverId"):
                self.server_id = data["serverId"]
            loaded_profiles = data.get("profiles")
            if isinstance(loaded_profiles, list):
                self.profiles = [p for p in loaded_profiles if isinstance(p, dict) and p.get("id") and p.get("name")]
            if data.get("activeProfileId"):
                self.active_profile_id = str(data["activeProfileId"])
            if isinstance(data.get("profileSetupCompleted"), bool):
                self.profile_setup_completed = data["profileSetupCompleted"]
            raw_events = data.get("watchEvents")
            if isinstance(raw_events, list):
                self.watch_events = [dict(ev) for ev in raw_events[-4000:] if isinstance(ev, dict) and int(ev.get("watchedMs") or 0) > 0]
        except Exception:
            pass

    def _save_state(self) -> None:
        if not self.state_path:
            return
        try:
            parent_dir = os.path.dirname(self.state_path)
            if parent_dir:
                os.makedirs(parent_dir, mode=0o700, exist_ok=True)
                try:
                    os.chmod(parent_dir, 0o700)
                except OSError:
                    pass
            with open(self.state_path, "w", encoding="utf-8") as f:
                json.dump(
                    {
                        "serverId": self.server_id,
                        "tokens": sorted(self.tokens),
                        "progress": self.progress,
                        "profiles": self.profiles,
                        "activeProfileId": self.active_profile_id,
                        "profileSetupCompleted": self.profile_setup_completed,
                        "watchEvents": self.watch_events[-4000:],
                    },
                    f,
                    indent=2,
                )
            try:
                os.chmod(self.state_path, 0o600)
            except OSError:
                pass
        except Exception:
            pass

    def _ensure_profiles_initialized(
        self,
        initial_name: Optional[str] = None,
        initial_rating: Optional[str] = None,
    ) -> None:
        now_ms = int(time.time() * 1000)
        if not self.profiles:
            clean_name = (initial_name or "").strip() or "Main"
            max_rating = normalize_profile_max_rating(initial_rating)
            self.profiles = [
                {
                    "id": "main",
                    "name": clean_name,
                    "maxRating": max_rating,
                    "avatarColorHex": PROFILE_AVATAR_PALETTE[0],
                    "isDefault": True,
                    "createdAt": now_ms,
                    "updatedAt": now_ms,
                }
            ]
            self.active_profile_id = "main"
            if initial_name or initial_rating:
                self.profile_setup_completed = True
            self._save_state()
        else:
            for idx, p in enumerate(self.profiles):
                p["maxRating"] = normalize_profile_max_rating(p.get("maxRating"))
                if not p.get("avatarColorHex"):
                    p["avatarColorHex"] = PROFILE_AVATAR_PALETTE[idx % len(PROFILE_AVATAR_PALETTE)]
                p["isDefault"] = bool(p.get("isDefault", idx == 0))
            if initial_name and not self.profile_setup_completed:
                self.profiles[0]["name"] = initial_name.strip() or self.profiles[0]["name"]
                if initial_rating:
                    self.profiles[0]["maxRating"] = normalize_profile_max_rating(initial_rating)
                self.profiles[0]["updatedAt"] = now_ms
                self.profile_setup_completed = True
                self._save_state()
            if not any(p.get("id") == self.active_profile_id for p in self.profiles):
                self.active_profile_id = self.profiles[0]["id"]

    def get_active_profile(self) -> dict:
        for p in self.profiles:
            if p.get("id") == self.active_profile_id:
                return p
        return self.profiles[0]

    def get_profiles_payload(self) -> dict:
        with self.lock:
            return {
                "serverId": self.server_id,
                "serverName": self.server_name,
                "profiles": [dict(p) for p in self.profiles],
                "activeProfileId": self.active_profile_id,
                "profileSetupCompleted": self.profile_setup_completed,
            }

    def create_profile(
        self,
        name: str,
        max_rating: str = "NC-17",
        avatar_color_hex: Optional[str] = None,
        select: bool = True,
    ) -> dict:
        clean_name = (name or "").strip()[:32]
        if not clean_name:
            raise ValueError("Profile name cannot be empty")
        now_ms = int(time.time() * 1000)
        with self.lock:
            slug = re.sub(r"[^a-z0-9]+", "-", clean_name.lower()).strip("-") or "profile"
            existing_ids = {p.get("id") for p in self.profiles}
            profile_id = slug
            suffix = 2
            while profile_id in existing_ids:
                profile_id = f"{slug}-{suffix}"
                suffix += 1
            color = (avatar_color_hex or "").strip() or PROFILE_AVATAR_PALETTE[
                len(self.profiles) % len(PROFILE_AVATAR_PALETTE)
            ]
            created = {
                "id": profile_id,
                "name": clean_name,
                "maxRating": normalize_profile_max_rating(max_rating),
                "avatarColorHex": color,
                "isDefault": False,
                "createdAt": now_ms,
                "updatedAt": now_ms,
            }
            self.profiles.append(created)
            if select:
                self.active_profile_id = profile_id
            self.profile_setup_completed = True
            self._save_state()
            return dict(created)

    def select_profile(self, profile_id: str) -> dict:
        target_id = (profile_id or "").strip()
        with self.lock:
            for p in self.profiles:
                if p.get("id") == target_id:
                    self.active_profile_id = target_id
                    self._save_state()
                    return dict(p)
        raise KeyError("Profile not found")

    def update_profile(
        self,
        profile_id: str,
        name: Optional[str] = None,
        max_rating: Optional[str] = None,
        avatar_color_hex: Optional[str] = None,
    ) -> dict:
        target_id = (profile_id or "").strip()
        now_ms = int(time.time() * 1000)
        with self.lock:
            for p in self.profiles:
                if p.get("id") == target_id:
                    if name is not None:
                        clean = name.strip()[:32]
                        if clean:
                            p["name"] = clean
                    if max_rating is not None:
                        p["maxRating"] = normalize_profile_max_rating(max_rating)
                    if avatar_color_hex:
                        p["avatarColorHex"] = avatar_color_hex.strip()
                    p["updatedAt"] = now_ms
                    self.profile_setup_completed = True
                    self._save_state()
                    return dict(p)
        raise KeyError("Profile not found")

    def delete_profile(self, profile_id: str) -> bool:
        target_id = (profile_id or "").strip()
        with self.lock:
            if len(self.profiles) <= 1:
                return False
            idx = next((i for i, p in enumerate(self.profiles) if p.get("id") == target_id), -1)
            if idx < 0:
                return False
            self.profiles.pop(idx)
            if self.active_profile_id == target_id:
                self.active_profile_id = self.profiles[0]["id"]
            self._save_state()
            return True

    def scan_library(self) -> List[dict]:
        scanned: List[dict] = []
        by_id: Dict[str, dict] = {}
        for folder in self.folders:
            for root, _, files in os.walk(folder):
                for fname in sorted(files):
                    ext = Path(fname).suffix.lower()
                    is_video = ext in VIDEO_EXTS
                    is_audio = ext in AUDIO_EXTS
                    if not (is_video or is_audio):
                        continue
                    full_path = os.path.join(root, fname)
                    item_id = hashlib.sha256(full_path.lower().encode("utf-8")).hexdigest()[:16]
                    if item_id in by_id:
                        continue
                    stat = os.stat(full_path)
                    stem = Path(fname).stem
                    year_match = re.search(r"\((\d{4})\)", stem)
                    release_year = int(year_match.group(1)) if year_match else None

                    series_name = None
                    season_num = None
                    episode_num = None
                    media_type = "AUDIO" if is_audio else "VIDEO"
                    ep_match = re.match(r"^(.*?)[.\s_-]+[Ss](\d{1,2})[Ee](\d{1,2})", stem)
                    if is_video and ep_match:
                        media_type = "EPISODE"
                        series_name = ep_match.group(1).replace(".", " ").strip()
                        season_num = int(ep_match.group(2))
                        episode_num = int(ep_match.group(3))
                    elif is_video and release_year is not None:
                        media_type = "MOVIE"

                    clean_title = re.sub(r"[._]+", " ", stem).strip()
                    parent_name = Path(root).name or "PC Host"
                    entry = {
                        "id": item_id,
                        "filePath": full_path,
                        "title": clean_title,
                        "subtitle": series_name or parent_name,
                        "overview": f"Streamed directly from {self.server_name}",
                        "mediaType": media_type,
                        "streamUrl": f"/api/stream/{item_id}",
                        "posterUrl": "",
                        "backdropUrl": "",
                        "releaseYear": release_year,
                        "genres": [series_name or parent_name],
                        "contentRating": "",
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


class LootStreamRequestHandler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, format: str, *args) -> None:
        pass

    @property
    def store(self) -> HostStateStore:
        return self.server.store  # type: ignore[attr-defined]

    def _send_json(self, status: int, payload: dict) -> None:
        body = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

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
        if self.path.startswith("/api/stream/"):
            self._serve_stream(head_only=True)
        else:
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()

    def _is_loopback(self) -> bool:
        return self.client_address[0] in ("127.0.0.1", "::1", "::ffff:127.0.0.1")

    def _is_request_authorized(self) -> bool:
        return self._is_loopback() or self.store.is_authorized(self.headers.get("Authorization"))

    def do_GET(self) -> None:
        if self.path == "/api/info":
            with self.store.lock:
                self._send_json(
                    200,
                    {
                        "serverId": self.store.server_id,
                        "serverName": self.store.server_name,
                        "version": "1.4.0",
                        "hostPlatform": sys.platform,
                        "requiresPin": bool(self.store.pin),
                        "itemCount": len(self.store.catalog),
                        "profiles": [dict(p) for p in self.store.profiles],
                        "activeProfileId": self.store.active_profile_id,
                        "profileSetupCompleted": self.store.profile_setup_completed,
                    },
                )
            return

        if self.path == "/api/profiles":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            self._send_json(200, self.store.get_profiles_payload())
            return

        if self.path == "/api/library":
            if not self.store.is_authorized(self.headers.get("Authorization")):
                self._send_json(401, {"error": "Unauthorized"})
                return
            with self.store.lock:
                items = []
                for entry in self.store.catalog:
                    prog = self.store.progress.get(entry["id"], {})
                    item_out = {k: v for k, v in entry.items() if k != "filePath"}
                    item_out["durationMs"] = prog.get("durationMs", 0)
                    item_out["playbackPositionMs"] = prog.get("playbackPositionMs", 0)
                    item_out["isFavorite"] = prog.get("isFavorite", False)
                    item_out["watchStatus"] = prog.get("watchStatus", "UNWATCHED")
                    item_out["playCount"] = prog.get("playCount", 0)
                    item_out["lastPlayedAt"] = prog.get("lastPlayedAt", 0)
                    items.append(item_out)
                self._send_json(
                    200,
                    {
                        "serverId": self.store.server_id,
                        "serverName": self.store.server_name,
                        "items": items,
                        "profiles": [dict(p) for p in self.store.profiles],
                        "activeProfileId": self.store.active_profile_id,
                        "profileSetupCompleted": self.store.profile_setup_completed,
                        "watchEvents": [dict(ev) for ev in self.store.watch_events],
                    },
                )
            return

        if self.path == "/api/stats":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            with self.store.lock:
                self._send_json(
                    200,
                    {
                        "profiles": [dict(p) for p in self.store.profiles],
                        "activeProfileId": self.store.active_profile_id,
                        "watchEvents": [dict(ev) for ev in self.store.watch_events],
                    },
                )
            return

        if self.path.startswith("/api/metadata/lookup"):
            is_local = self.client_address[0] in ("127.0.0.1", "::1", "::ffff:127.0.0.1")
            if not is_local and not self.store.is_valid_token(self.headers.get("Authorization")):
                self._send_json(401, {"error": "Unauthorized"})
                return
            parsed = urlparse(self.path)
            qs = parse_qs(parsed.query)
            title = (qs.get("title") or [""])[0].strip()
            year_raw = (qs.get("year") or [""])[0].strip()
            year_val = int(year_raw) if year_raw.isdigit() else None
            media_type = (qs.get("type") or ["movie"])[0].strip().lower()
            data_saver = (qs.get("dataSaver") or ["0"])[0] == "1"
            configured, meta = lookup_private_metadata(
                title=title,
                year=year_val,
                is_series=(media_type == "tv"),
                data_saver=data_saver,
                state_path=self.store.state_path,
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

        if self.path.startswith("/api/stream/"):
            self._serve_stream(head_only=False)
            return

        self._send_json(404, {"error": "Not found"})

    def do_POST(self) -> None:
        if self.path == "/api/pair":
            payload = self._read_json_body()
            pin = str(payload.get("pin", "")).strip()
            with self.store.lock:
                if self.store.pin and pin != self.store.pin:
                    self._send_json(401, {"error": "Incorrect pairing PIN"})
                    return
                token = uuid.uuid4().hex
                self.store.tokens.add(token)
                self.store._save_state()
                self._send_json(
                    200,
                    {
                        "token": token,
                        "serverId": self.store.server_id,
                        "serverName": self.store.server_name,
                        "version": "1.4.0",
                        "hostPlatform": sys.platform,
                    },
                )
            return

        if self.path == "/api/profiles":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            payload = self._read_json_body()
            try:
                created = self.store.create_profile(
                    name=str(payload.get("name", "")),
                    max_rating=str(payload.get("maxRating", "NC-17")),
                    avatar_color_hex=payload.get("avatarColorHex"),
                    select=bool(payload.get("select", True)),
                )
                out = self.store.get_profiles_payload()
                out["created"] = created
                self._send_json(200, out)
            except ValueError as exc:
                self._send_json(400, {"error": str(exc)})
            return

        if self.path == "/api/profiles/select":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            payload = self._read_json_body()
            try:
                self.store.select_profile(str(payload.get("profileId", "")))
                self._send_json(200, self.store.get_profiles_payload())
            except KeyError:
                self._send_json(404, {"error": "Profile not found"})
            return

        if self.path.startswith("/api/profiles/"):
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            rest = self.path[len("/api/profiles/") :]
            if "/" not in rest:
                self._send_json(404, {"error": "Invalid path"})
                return
            profile_id, action = rest.split("/", 1)
            profile_id = unquote(profile_id)
            action = action.strip("/")
            payload = self._read_json_body()
            if action == "update":
                try:
                    self.store.update_profile(
                        profile_id=profile_id,
                        name=payload.get("name"),
                        max_rating=payload.get("maxRating"),
                        avatar_color_hex=payload.get("avatarColorHex"),
                    )
                    self._send_json(200, self.store.get_profiles_payload())
                except KeyError:
                    self._send_json(404, {"error": "Profile not found"})
                return
            if action == "delete":
                if self.store.delete_profile(profile_id):
                    self._send_json(200, self.store.get_profiles_payload())
                else:
                    self._send_json(400, {"error": "Cannot delete this profile"})
                return
            self._send_json(404, {"error": "Not found"})
            return

        if self.path.startswith("/api/items/"):
            if not self.store.is_authorized(self.headers.get("Authorization")):
                self._send_json(401, {"error": "Unauthorized"})
                return
            rest = self.path[len("/api/items/") :]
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
                    delta_ms = int(payload.get("watchedDeltaMs") or 0)
                    if delta_ms > 0:
                        from datetime import datetime
                        now_dt = datetime.now()
                        now_ms = int(time.time() * 1000)
                        raw_hr = payload.get("hourOfDay")
                        raw_dow = payload.get("dayOfWeek")
                        eff_hr = int(raw_hr) if raw_hr is not None and 0 <= int(raw_hr) <= 23 else now_dt.hour
                        eff_dow = int(raw_dow) if raw_dow is not None and 0 <= int(raw_dow) <= 6 else ((now_dt.weekday() + 1) % 7)
                        pid = str(payload.get("profileId") or self.store.active_profile_id or "main").strip()
                        matched_p = next((p for p in self.store.profiles if p.get("id") == pid), None)
                        pname = str(payload.get("profileName") or (matched_p.get("name") if matched_p else "Main")).strip()
                        entry = self.store.by_id.get(item_id) or {}
                        eff_title = str(payload.get("title") or entry.get("title") or "Untitled").strip()
                        eff_type = str(payload.get("mediaType") or entry.get("mediaType") or "VIDEO").strip()
                        genres = [str(g).strip() for g in (payload.get("genres") or entry.get("genres") or []) if str(g).strip()]
                        cid = str(payload.get("clientEventId") or "").strip()
                        bucket_id = cid or f"evt_{pid}_{item_id}_{now_dt.strftime('%Y-%m-%d')}_{eff_dow}_{eff_hr}"
                        existing = next((ev for ev in reversed(self.store.watch_events) if (cid and ev.get("clientEventId") == cid) or ev.get("id") == bucket_id), None)
                        if existing is not None:
                            existing["watchedMs"] = int(existing.get("watchedMs") or 0) + delta_ms
                            existing["timestampMs"] = now_ms
                            existing["hourOfDay"] = eff_hr
                            existing["dayOfWeek"] = eff_dow
                        else:
                            self.store.watch_events.append({
                                "id": bucket_id,
                                "clientEventId": cid,
                                "profileId": pid,
                                "profileName": pname,
                                "itemId": item_id,
                                "title": eff_title,
                                "mediaType": eff_type,
                                "genres": genres,
                                "watchedMs": delta_ms,
                                "startedAtMs": max(0, now_ms - delta_ms),
                                "timestampMs": now_ms,
                                "hourOfDay": eff_hr,
                                "dayOfWeek": eff_dow,
                            })
                            if len(self.store.watch_events) > 4000:
                                self.store.watch_events = self.store.watch_events[-4000:]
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

        self._send_json(404, {"error": "Not found"})

    def _serve_stream(self, head_only: bool) -> None:
        item_id = unquote(self.path[len("/api/stream/") :])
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

        with open(file_path, "rb") as f:
            f.seek(start)
            remaining = content_len
            while remaining > 0:
                chunk = f.read(min(65536, remaining))
                if not chunk:
                    break
                self.wfile.write(chunk)
                remaining -= len(chunk)


class ThreadingHttpServer(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True


def _load_private_secrets(state_path: Optional[str]) -> Tuple[str, str]:
    tmdb = (os.environ.get("TMDB_API_KEY") or "").strip()
    omdb = (os.environ.get("OMDB_API_KEY") or "").strip()
    secrets_candidates = []
    if state_path:
        secrets_candidates.append(os.path.join(os.path.dirname(state_path), "secrets.env"))
    secrets_candidates.append(os.path.join(os.path.expanduser("~"), ".lootstream_host", "secrets.env"))
    for spath in secrets_candidates:
        if os.path.isfile(spath):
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
                        if k == "TMDB_API_KEY" and not tmdb:
                            tmdb = v
                        elif k == "OMDB_API_KEY" and not omdb:
                            omdb = v
            except OSError:
                pass
    if tmdb.endswith("_DEFAULT_VALUE"):
        tmdb = ""
    if omdb.endswith("_DEFAULT_VALUE"):
        omdb = ""
    return tmdb, omdb


def _http_get_json(url: str) -> Optional[dict]:
    try:
        req = UrlRequest(url, headers={"User-Agent": "LootStream-Host/1.0"})
        with urlopen(req, timeout=8) as resp:
            if getattr(resp, "status", 200) != 200:
                return None
            return json.loads(resp.read().decode("utf-8", errors="replace"))
    except Exception:
        return None


def _extract_tmdb_content_rating(details: dict, is_series: bool) -> str:
    if is_series:
        results = (details.get("content_ratings") or {}).get("results") or []
        us_first = sorted(results, key=lambda r: 0 if str(r.get("iso_3166_1", "")).upper() == "US" else 1)
        for entry in us_first:
            norm = normalize_content_rating(entry.get("rating"))
            if norm:
                return norm
    else:
        results = (details.get("release_dates") or {}).get("results") or []
        us_first = sorted(results, key=lambda r: 0 if str(r.get("iso_3166_1", "")).upper() == "US" else 1)
        for entry in us_first:
            for rel in entry.get("release_dates") or []:
                norm = normalize_content_rating(rel.get("certification"))
                if norm:
                    return norm
    return ""


def lookup_private_metadata(
    title: str,
    year: Optional[int],
    is_series: bool,
    data_saver: bool,
    state_path: Optional[str],
) -> Tuple[bool, Optional[dict]]:
    tmdb_key, omdb_key = _load_private_secrets(state_path)
    if not tmdb_key and not omdb_key:
        return False, None
    if not title:
        return True, None

    meta = None
    if tmdb_key:
        ep = "search/tv" if is_series else "search/movie"
        yq = f"&{'first_air_date_year' if is_series else 'year'}={year}" if year else ""
        res = _http_get_json(
            f"https://api.themoviedb.org/3/{ep}?api_key={quote(tmdb_key)}&query={quote(title)}{yq}&include_adult=false"
        )
        hits = (res or {}).get("results") or []
        if not hits and year:
            res = _http_get_json(
                f"https://api.themoviedb.org/3/{ep}?api_key={quote(tmdb_key)}&query={quote(title)}&include_adult=false"
            )
            hits = (res or {}).get("results") or []
        if hits:
            hit_id = hits[0].get("id")
            detail_kind = "tv" if is_series else "movie"
            details = _http_get_json(
                f"https://api.themoviedb.org/3/{detail_kind}/{hit_id}?api_key={quote(tmdb_key)}&append_to_response=credits,external_ids,release_dates,content_ratings"
            )
            if details:
                p_size = "w342" if data_saver else "w500"
                b_size = "w500" if data_saver else "w780"
                credits = details.get("credits") or {}
                cast = [c.get("name", "").strip() for c in (credits.get("cast") or []) if c.get("name")][:10]
                director = ""
                for cr in credits.get("crew") or []:
                    if str(cr.get("job", "")).lower() == "director":
                        director = str(cr.get("name", "")).strip()
                        break
                if not director:
                    created = details.get("created_by") or []
                    if created:
                        director = str(created[0].get("name", "")).strip()
                date_str = details.get("release_date") or details.get("first_air_date") or ""
                meta = {
                    "posterUrl": f"https://image.tmdb.org/t/p/{p_size}{details['poster_path']}" if details.get("poster_path") else "",
                    "backdropUrl": f"https://image.tmdb.org/t/p/{b_size}{details['backdrop_path']}" if details.get("backdrop_path") else "",
                    "overview": (details.get("overview") or "").strip(),
                    "releaseYear": int(date_str[:4]) if len(date_str) >= 4 and date_str[:4].isdigit() else None,
                    "communityRating": round(float(details["vote_average"]), 1) if details.get("vote_average") else None,
                    "genres": [g.get("name", "").strip() for g in (details.get("genres") or []) if g.get("name")],
                    "contentRating": _extract_tmdb_content_rating(details, is_series),
                    "cast": cast,
                    "director": director,
                    "imdbId": ((details.get("external_ids") or {}).get("imdb_id") or "").strip(),
                    "providerName": "TMDb",
                }
    if meta is None and omdb_key:
        otype = "series" if is_series else "movie"
        yq = f"&y={year}" if year else ""
        res = _http_get_json(f"https://www.omdbapi.com/?apikey={quote(omdb_key)}&t={quote(title)}&type={otype}{yq}&plot=full")
        if (not res or str(res.get("Response", "")).lower() != "true") and year:
            res = _http_get_json(f"https://www.omdbapi.com/?apikey={quote(omdb_key)}&t={quote(title)}&plot=full")
        if res and str(res.get("Response", "")).lower() == "true":
            def clean(val):
                s = str(val or "").strip()
                return "" if s.upper() == "N/A" else s
            poster = clean(res.get("Poster"))
            if poster.lower().startswith("http://"):
                poster = "https://" + poster[7:]
            yr = clean(res.get("Year"))[:4]
            rt = clean(res.get("imdbRating"))
            meta = {
                "posterUrl": poster,
                "backdropUrl": "",
                "overview": clean(res.get("Plot")),
                "releaseYear": int(yr) if yr.isdigit() else None,
                "communityRating": float(rt) if rt.replace(".", "", 1).isdigit() else None,
                "genres": [x.strip() for x in clean(res.get("Genre")).split(",") if x.strip()],
                "contentRating": normalize_content_rating(clean(res.get("Rated"))),
                "cast": [x.strip() for x in clean(res.get("Actors")).split(",") if x.strip()][:10],
                "director": clean(res.get("Director")),
                "imdbId": clean(res.get("imdbID")),
                "providerName": "OMDb",
            }
    return True, meta


def start_server(
    folders: List[str],
    host: str = "0.0.0.0",
    port: int = 8765,
    pin: str = "",
    server_name: Optional[str] = None,
    state_path: Optional[str] = None,
    initial_profile_name: Optional[str] = None,
    initial_profile_rating: Optional[str] = None,
) -> ThreadingHttpServer:
    store = HostStateStore(
        folders=folders,
        server_name=server_name or f"{socket.gethostname()} LootStream",
        pin=pin,
        state_path=state_path,
        initial_profile_name=initial_profile_name,
        initial_profile_rating=initial_profile_rating,
    )
    httpd = ThreadingHttpServer((host, port), LootStreamRequestHandler)
    httpd.store = store  # type: ignore[attr-defined]
    thread = threading.Thread(target=httpd.serve_forever, daemon=True)
    thread.start()
    return httpd


def _run_interactive_profile_setup(store: HostStateStore) -> None:
    try:
        print("\n=== LootStream Host First-Run Profile Setup ===")
        entered_name = input("Enter profile name [Main]: ").strip() or "Main"
        entered_rating = input("Max content rating (G, PG, PG-13, R, NC-17) [NC-17]: ").strip()
        max_rating = normalize_profile_max_rating(entered_rating)
        active = store.get_active_profile()
        store.update_profile(active["id"], name=entered_name, max_rating=max_rating)
        print(f"Profile '{entered_name}' saved (limit: {max_rating}). It will sync to connected Android devices.\n")
    except EOFError:
        pass


def main() -> None:
    parser = argparse.ArgumentParser(description="LootStream PC Host Server")
    parser.add_argument("--folders", nargs="+", default=[os.path.expanduser("~/Videos"), os.path.expanduser("~/Music")])
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--pin", default="")
    parser.add_argument("--name", default=f"{socket.gethostname()} LootStream")
    parser.add_argument("--profile-name", default="")
    parser.add_argument("--profile-rating", default="")
    args = parser.parse_args()

    state_file = os.path.join(os.path.expanduser("~"), ".lootstream_host", "state.json")
    srv = start_server(
        args.folders,
        host="0.0.0.0",
        port=args.port,
        pin=args.pin,
        server_name=args.name,
        state_path=state_file,
        initial_profile_name=args.profile_name or None,
        initial_profile_rating=args.profile_rating or None,
    )
    if not srv.store.profile_setup_completed and not args.profile_name and sys.stdin.isatty():
        _run_interactive_profile_setup(srv.store)
    active = srv.store.get_active_profile()
    print(
        f"LootStream PC Host listening on http://0.0.0.0:{args.port} "
        f"({len(srv.store.catalog)} items, active profile: {active['name']} [{active['maxRating']}])"
    )
    try:
        while True:
            time.sleep(1)
    except KeyboardInterrupt:
        srv.shutdown()
        srv.server_close()


if __name__ == "__main__":
    main()
