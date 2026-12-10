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
import shutil
import socket
import socketserver
import subprocess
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
    return "hevc" if str(raw or "").strip().lower() in ("hevc", "h265", "x265") else "h264"


def _normalize_transcode_bitrate(raw: Optional[str]) -> str:
    val = re.sub(r"\s+", "", str(raw or "").strip())
    if re.match(r"^\d+(\.\d+)?[kKmM]$", val):
        return val
    if val.isdigit() and int(val) > 0:
        num = int(val)
        return f"{num}M" if num <= 60 else f"{num}k"
    return "8M"


def _find_ffmpeg_exe() -> Tuple[Optional[str], Optional[str]]:
    ff = shutil.which("ffmpeg")
    fp = shutil.which("ffprobe")
    if not ff and os.name == "nt":
        for base in (
            r"C:\ffmpeg\bin",
            r"C:\Program Files\ffmpeg\bin",
            r"C:\ProgramData\chocolatey\bin",
            os.path.join(os.path.expanduser("~"), "scoop", "shims"),
        ):
            cand_ff = os.path.join(base, "ffmpeg.exe")
            cand_fp = os.path.join(base, "ffprobe.exe")
            if not ff and os.path.isfile(cand_ff):
                ff = cand_ff
            if not fp and os.path.isfile(cand_fp):
                fp = cand_fp
    return ff, fp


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

    ffmpeg_bin, ffprobe_bin = _find_ffmpeg_exe()
    intel_node = ""
    amd_node = ""
    gpu_devices: List[dict] = []

    if os.name == "nt":
        try:
            ps_out = subprocess.check_output(
                ["powershell", "-NoProfile", "-Command", "Get-CimInstance Win32_VideoController | Select-Object -ExpandProperty Name"],
                stderr=subprocess.DEVNULL,
                timeout=4,
            ).decode("utf-8", errors="replace")
            for ln in ps_out.splitlines():
                name = ln.strip()
                if not name:
                    continue
                low = name.lower()
                if "intel" in low:
                    gpu_devices.append({"vendor": "intel", "device": "dxva", "name": name})
                elif "amd" in low or "radeon" in low or "ati" in low:
                    gpu_devices.append({"vendor": "amd", "device": "dxva", "name": name})
        except Exception:
            pass
    else:
        drm_root = Path("/sys/class/drm")
        if drm_root.is_dir():
            for entry in sorted(drm_root.iterdir()):
                if not entry.name.startswith("renderD"):
                    continue
                dev_node = f"/dev/dri/{entry.name}"
                if not os.path.exists(dev_node):
                    continue
                try:
                    vendor_hex = (entry / "device" / "vendor").read_text(encoding="utf-8", errors="ignore").strip().lower()
                except OSError:
                    vendor_hex = ""
                if vendor_hex == "0x8086":
                    if not intel_node:
                        intel_node = dev_node
                    gpu_devices.append({"vendor": "intel", "device": dev_node, "name": "Intel GPU"})
                elif vendor_hex == "0x1002":
                    if not amd_node:
                        amd_node = dev_node
                    gpu_devices.append({"vendor": "amd", "device": dev_node, "name": "AMD Radeon GPU"})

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
        for enc in ("h264_qsv", "hevc_qsv"):
            if enc in listed_encoders:
                qargs = (["-qsv_device", intel_node] if intel_node else []) + [
                    "-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-vf", "format=nv12", "-c:v", enc
                ]
                if _probe_ffmpeg_encoder(ffmpeg_bin, qargs):
                    intel_qsv.append(enc)
        if intel_node:
            for enc in ("h264_vaapi", "hevc_vaapi"):
                if enc in listed_encoders:
                    vargs = ["-vaapi_device", intel_node, "-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-vf", "format=nv12,hwupload", "-c:v", enc]
                    if _probe_ffmpeg_encoder(ffmpeg_bin, vargs):
                        intel_vaapi.append(enc)
        for enc in ("h264_amf", "hevc_amf"):
            if enc in listed_encoders:
                aargs = ["-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-vf", "format=nv12", "-c:v", enc]
                if _probe_ffmpeg_encoder(ffmpeg_bin, aargs):
                    amd_amf.append(enc)
        if amd_node:
            for enc in ("h264_vaapi", "hevc_vaapi"):
                if enc in listed_encoders:
                    vargs = ["-vaapi_device", amd_node, "-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-vf", "format=nv12,hwupload", "-c:v", enc]
                    if _probe_ffmpeg_encoder(ffmpeg_bin, vargs):
                        amd_vaapi.append(enc)
        for enc in ("libx264", "libx265"):
            if enc in listed_encoders:
                software_encs.append(enc)

    intel_encs = intel_qsv + intel_vaapi
    amd_encs = amd_amf + amd_vaapi
    if intel_qsv:
        backend = f"Intel QSV ({intel_qsv[0]})"
    elif intel_vaapi:
        backend = f"Intel VA-API ({intel_vaapi[0]})"
    elif amd_amf:
        backend = f"AMD AMF ({amd_amf[0]})"
    elif amd_vaapi:
        backend = f"AMD VA-API ({amd_vaapi[0]})"
    elif software_encs:
        backend = f"Software CPU ({software_encs[0]})"
    else:
        backend = "Unavailable (FFmpeg missing)"

    snap = {
        "ffmpegAvailable": ffmpeg_bin is not None,
        "ffprobeAvailable": ffprobe_bin is not None,
        "ffmpegPath": ffmpeg_bin or "",
        "intelAvailable": len(intel_encs) > 0,
        "amdAvailable": len(amd_encs) > 0,
        "intelNode": intel_node,
        "amdNode": amd_node,
        "intelQsvEncoders": intel_qsv,
        "intelVaapiEncoders": intel_vaapi,
        "intelEncoders": intel_encs,
        "amdAmfEncoders": amd_amf,
        "amdVaapiEncoders": amd_vaapi,
        "amdEncoders": amd_encs,
        "softwareEncoders": software_encs,
        "gpuDevices": gpu_devices,
        "activeBackendLabel": backend,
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

    qsv_enc = ("hevc_qsv" if (norm_codec == "hevc" and "hevc_qsv" in intel_qsv) else ("h264_qsv" if "h264_qsv" in intel_qsv else (intel_qsv[0] if intel_qsv else "")))
    intel_va_enc = ("hevc_vaapi" if (norm_codec == "hevc" and "hevc_vaapi" in intel_vaapi) else ("h264_vaapi" if "h264_vaapi" in intel_vaapi else (intel_vaapi[0] if intel_vaapi else "")))
    amf_enc = ("hevc_amf" if (norm_codec == "hevc" and "hevc_amf" in amd_amf) else ("h264_amf" if "h264_amf" in amd_amf else (amd_amf[0] if amd_amf else "")))
    amd_va_enc = ("hevc_vaapi" if (norm_codec == "hevc" and "hevc_vaapi" in amd_vaapi) else ("h264_vaapi" if "h264_vaapi" in amd_vaapi else (amd_vaapi[0] if amd_vaapi else "")))
    sw_enc = ("libx265" if (norm_codec == "hevc" and "libx265" in sw_encs) else "libx264")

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
    elif preferred_vendor == "intel":
        order = ["intel_qsv", "intel_vaapi", "amd_amf", "amd_vaapi", "sw"]
    elif preferred_vendor == "amd":
        order = ["amd_amf", "amd_vaapi", "intel_qsv", "intel_vaapi", "sw"]
    elif preferred_vendor == "software":
        order = ["sw"]
    else:
        order = ["intel_qsv", "amd_amf", "intel_vaapi", "amd_vaapi", "sw"]

    common_out = ["-map", "0:v:0", "-map", "0:a:0?", "-sn", "-c:a", "aac", "-ac", "2", "-b:a", "192k"]
    mux_out = ["-f", "mpegts", "pipe:1"] if fmt == "ts" else ["-f", "mp4", "-movflags", "frag_keyframe+empty_moov+default_base_moof", "pipe:1"]
    seek_args = ["-ss", f"{start_sec:.3f}"] if start_sec and start_sec > 0.1 else []

    candidates: List[Tuple[str, List[str]]] = []
    for backend in order:
        if backend == "intel_qsv" and qsv_enc:
            pre = (["-qsv_device", intel_node] if intel_node else []) + (["-hwaccel", "auto"] if hw_decode else [])
            candidates.append((f"Intel QSV ({qsv_enc})", pre + seek_args + ["-i", input_path, "-vf", f"{scale_expr},format=nv12", "-c:v", qsv_enc, "-preset", "veryfast", "-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-bufsize", eff_bitrate, "-g", "48"] + common_out + mux_out))
        elif backend == "intel_vaapi" and intel_va_enc and intel_node:
            pre = ["-vaapi_device", intel_node] + (["-hwaccel", "vaapi", "-hwaccel_device", intel_node] if hw_decode else [])
            candidates.append((f"Intel VA-API ({intel_va_enc})", pre + seek_args + ["-i", input_path, "-vf", f"{scale_expr},format=nv12,hwupload", "-c:v", intel_va_enc, "-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-g", "48"] + common_out + mux_out))
        elif backend == "amd_amf" and amf_enc:
            pre = ["-hwaccel", "auto"] if hw_decode else []
            candidates.append((f"AMD AMF ({amf_enc})", pre + seek_args + ["-i", input_path, "-vf", f"{scale_expr},format=nv12", "-c:v", amf_enc, "-usage", "transcoding", "-quality", "balanced", "-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-g", "48"] + common_out + mux_out))
        elif backend == "amd_vaapi" and amd_va_enc and amd_node:
            pre = ["-vaapi_device", amd_node] + (["-hwaccel", "vaapi", "-hwaccel_device", amd_node] if hw_decode else [])
            candidates.append((f"AMD VA-API ({amd_va_enc})", pre + seek_args + ["-i", input_path, "-vf", f"{scale_expr},format=nv12,hwupload", "-c:v", amd_va_enc, "-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-g", "48"] + common_out + mux_out))
        elif backend == "sw":
            candidates.append((f"Software ({sw_enc})", seek_args + ["-i", input_path, "-vf", f"{scale_expr},format=yuv420p", "-c:v", sw_enc, "-preset", "veryfast", "-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-bufsize", eff_bitrate, "-g", "48"] + common_out + mux_out))
    return candidates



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
        self.transcode_vendor: str = "auto"
        self.transcode_codec: str = "h264"
        self.transcode_max_height: int = 1080
        self.transcode_bitrate: str = "8M"
        self.transcode_hw_decode: bool = True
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
                        "transcodeVendor": self.transcode_vendor,
                        "transcodeCodec": self.transcode_codec,
                        "transcodeMaxHeight": self.transcode_max_height,
                        "transcodeBitrate": self.transcode_bitrate,
                        "transcodeHwDecode": self.transcode_hw_decode,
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

    def get_transcode_payload(self, refresh: bool = False) -> dict:
        caps = detect_transcode_capabilities(force_refresh=refresh)
        with self.lock:
            out = dict(caps)
            out["preferredVendor"] = self.transcode_vendor
            out["preferredCodec"] = self.transcode_codec
            out["defaultMaxHeight"] = self.transcode_max_height
            out["defaultBitrate"] = self.transcode_bitrate
            out["hwDecode"] = self.transcode_hw_decode
        return out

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
        parsed = urlparse(self.path)
        if parsed.path.startswith("/api/stream/"):
            self._serve_stream(head_only=True, parsed=parsed)
        else:
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()

    def _is_loopback(self) -> bool:
        return self.client_address[0] in ("127.0.0.1", "::1", "::ffff:127.0.0.1")

    def _is_request_authorized(self) -> bool:
        return self._is_loopback() or self.store.is_authorized(self.headers.get("Authorization"))

    def do_GET(self) -> None:
        parsed = urlparse(self.path)
        req_path = parsed.path
        if req_path == "/api/info":
            tc_payload = self.store.get_transcode_payload(refresh=False)
            with self.store.lock:
                self._send_json(
                    200,
                    {
                        "serverId": self.store.server_id,
                        "serverName": self.store.server_name,
                        "version": "2.1.0",
                        "hostPlatform": sys.platform,
                        "requiresPin": bool(self.store.pin),
                        "itemCount": len(self.store.catalog),
                        "profiles": [dict(p) for p in self.store.profiles],
                        "activeProfileId": self.store.active_profile_id,
                        "profileSetupCompleted": self.store.profile_setup_completed,
                        "transcode": tc_payload,
                    },
                )
            return

        if req_path == "/api/transcode/capabilities":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            qs = parse_qs(parsed.query)
            do_refresh = (qs.get("refresh") or ["0"])[0] in ("1", "true", "yes")
            self._send_json(200, self.store.get_transcode_payload(refresh=do_refresh))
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

        if req_path.startswith("/api/stream/"):
            self._serve_stream(head_only=False, parsed=parsed)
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
                        "version": "2.1.0",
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

        if self.path == "/api/host/transcode/settings":
            if not self._is_loopback():
                self._send_json(403, {"error": "Host management is restricted to localhost"})
                return
            payload = self._read_json_body()
            with self.store.lock:
                if "preferredVendor" in payload or "transcodeVendor" in payload:
                    self.store.transcode_vendor = _normalize_transcode_vendor(payload.get("preferredVendor") or payload.get("transcodeVendor"))
                if "preferredCodec" in payload or "transcodeCodec" in payload:
                    self.store.transcode_codec = _normalize_transcode_codec(payload.get("preferredCodec") or payload.get("transcodeCodec"))
                if "defaultMaxHeight" in payload or "transcodeMaxHeight" in payload:
                    try:
                        self.store.transcode_max_height = int(payload.get("defaultMaxHeight") if "defaultMaxHeight" in payload else payload.get("transcodeMaxHeight") or 0)
                    except Exception:
                        pass
                if "defaultBitrate" in payload or "transcodeBitrate" in payload:
                    self.store.transcode_bitrate = _normalize_transcode_bitrate(payload.get("defaultBitrate") or payload.get("transcodeBitrate"))
                if "hwDecode" in payload or "transcodeHwDecode" in payload:
                    self.store.transcode_hw_decode = bool(payload.get("hwDecode") if "hwDecode" in payload else payload.get("transcodeHwDecode"))
                self.store._save_state()
            self._send_json(200, {"ok": True, "transcode": self.store.get_transcode_payload(refresh=bool(payload.get("refresh")))})
            return

        self._send_json(404, {"error": "Not found"})

    def _serve_stream(self, head_only: bool, parsed=None) -> None:
        parsed_url = parsed or urlparse(self.path)
        item_id = unquote(parsed_url.path[len("/api/stream/") :])
        with self.store.lock:
            entry = self.store.by_id.get(item_id)
        if not entry or not os.path.isfile(entry["filePath"]):
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return

        file_path = entry["filePath"]
        qs = parse_qs(parsed_url.query)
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
