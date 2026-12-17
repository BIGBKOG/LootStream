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
import struct
import subprocess
import sys
import threading
import time
import uuid
from pathlib import Path
from typing import Dict, List, Optional, Tuple
from urllib.parse import parse_qs, quote, unquote, urlparse
from urllib.request import Request as UrlRequest, urlopen

_THIS_DIR = os.path.dirname(os.path.abspath(__file__))
_LINUX_HOST_DIR = os.path.abspath(os.path.join(_THIS_DIR, "..", "linux-host"))
if os.path.isdir(_LINUX_HOST_DIR) and _LINUX_HOST_DIR not in sys.path:
    sys.path.insert(0, _LINUX_HOST_DIR)
from lootstream_dvr import (  # noqa: E402
    DvrManager,
    discover_hdhomerun_devices,
)
from lootstream_usb_tuner import UsbCoaxTunerManager  # noqa: E402
from lootstream_unified_peers import (  # noqa: E402
    DISCOVERY_MULTICAST_GROUP,
    DISCOVERY_PORT,
    UnifiedPeerManager,
)
from lootstream_netplay import NetplayRoomManager  # noqa: E402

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


def _detect_host_cpu_info() -> dict:
    model = ""
    cores = os.cpu_count() or 1
    if os.name == "nt":
        try:
            import winreg
            with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, r"HARDWARE\DESCRIPTION\System\CentralProcessor\0") as k:
                val, _ = winreg.QueryValueEx(k, "ProcessorNameString")
                if val:
                    model = str(val).strip()
        except Exception:
            pass
    if not model and os.path.isfile("/proc/cpuinfo"):
        try:
            for ln in Path("/proc/cpuinfo").read_text(encoding="utf-8", errors="ignore").splitlines():
                if ln.lower().startswith("model name"):
                    parts = ln.split(":", 1)
                    if len(parts) == 2 and parts[1].strip():
                        model = parts[1].strip()
                        break
        except Exception:
            pass
    if not model:
        import platform
        model = platform.processor() or os.environ.get("PROCESSOR_IDENTIFIER") or platform.machine() or "CPU"
    return {"model": model, "cores": int(cores)}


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
    cpu_info = _detect_host_cpu_info()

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
        for enc in ("h264_qsv", "hevc_qsv", "av1_qsv"):
            if enc in listed_encoders:
                qargs = (["-qsv_device", intel_node] if intel_node else []) + [
                    "-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-vf", "format=nv12", "-c:v", enc
                ]
                if _probe_ffmpeg_encoder(ffmpeg_bin, qargs):
                    intel_qsv.append(enc)
        if intel_node:
            for enc in ("h264_vaapi", "hevc_vaapi", "av1_vaapi"):
                if enc in listed_encoders:
                    vargs = ["-vaapi_device", intel_node, "-f", "lavfi", "-i", "color=c=black:s=256x144:r=24", "-frames:v", "1", "-vf", "format=nv12,hwupload", "-c:v", enc]
                    if _probe_ffmpeg_encoder(ffmpeg_bin, vargs):
                        intel_vaapi.append(enc)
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

    intel_encs = intel_qsv + intel_vaapi
    amd_encs = amd_amf + amd_vaapi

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
        "ffprobePath": ffprobe_bin or "",
        "cpuModel": cpu_info["model"],
        "cpuCores": cpu_info["cores"],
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
        "hevcEncoders": hevc_all,
        "av1Encoders": av1_all,
        "supportsHevc": supports_hevc,
        "supportsAv1": supports_av1,
        "supportsHevcHw": len(hevc_hw) > 0,
        "supportsAv1Hw": len(av1_hw) > 0,
        "efficiencySupported": efficiency_supported,
        "efficiencyDisabledReason": efficiency_disabled_reason,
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
            sw_opts = ["-preset", "8"] if sw_enc == "libsvtav1" else (["-cpu-used", "6"] if sw_enc == "libaom-av1" else (["-speed", "8"] if sw_enc == "librav1e" else ["-preset", "veryfast"]))
            candidates.append((f"Software ({sw_enc})", seek_args + ["-i", input_path, "-vf", f"{scale_expr},format=yuv420p", "-c:v", sw_enc] + sw_opts + ["-b:v", eff_bitrate, "-maxrate", eff_bitrate, "-bufsize", eff_bitrate, "-g", "48"] + common_out + mux_out))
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
        self.port: int = 8765
        self.server_id = uuid.uuid4().hex[:12]
        self.tokens: set = set()
        self.progress: Dict[str, dict] = {}
        self.profiles: List[dict] = []
        self.active_profile_id: str = "main"
        self.profile_setup_completed: bool = False
        self.watch_events: List[dict] = []
        self.catalog: List[dict] = []
        self.by_id: Dict[str, dict] = {}
        self.dvr = DvrManager(
            save_callback=self._save_state,
            log_callback=None,
            on_recording_completed=None,
        )
        self.usb_tuner = UsbCoaxTunerManager(
            storage_root_fn=lambda: self.dvr.dvr_dir,
            save_callback=self._save_state,
            log_callback=None,
        )
        self.peers = UnifiedPeerManager(
            self_server_id_fn=lambda: self.server_id,
            self_server_name_fn=lambda: self.server_name,
            self_port_fn=lambda: self.port,
            self_scheme_fn=lambda: "http",
            save_callback=self._save_state,
            log_callback=None,
        )
        self.netplay = NetplayRoomManager()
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
                        "idleOptimizeEnabled": self.idle_optimize_enabled,
                        "idleOptimizeCodec": self.idle_optimize_codec,
                        "idleOptimizeAllowCpu": self.idle_optimize_allow_cpu,
                        "idleOptimizeConvertedCount": self.idle_optimize_converted_count,
                        "idleOptimizeSavedBytes": self.idle_optimize_saved_bytes,
                        **self.dvr.export_state(),
                        **self.usb_tuner.export_state(),
                        **self.peers.export_state(),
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

        av1_hw = [e for e in intel_qsv + amd_amf + intel_va + amd_va if e.startswith("av1_")]
        hevc_hw = [e for e in intel_qsv + amd_amf + intel_va + amd_va if e.startswith("hevc_")]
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
        usable = bool(r_enc)
        if not supported:
            eff_state = "unsupported"
        elif not enabled:
            eff_state = "disabled"
        elif not usable:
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
            "usableForSelection": usable,
            "disabledReason": c.get("efficiencyDisabledReason") or ("" if usable else "No matching encoder for selected codec/CPU-fallback setting."),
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
                [ffprobe_bin, "-v", "error", "-show_entries", "format=duration:stream=index,codec_type,codec_name", "-of", "json", file_path],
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
            return {"videoCodec": video_codec, "durationSec": dur_s, "audioCodecs": audio_codecs, "subtitleCodecs": sub_codecs}
        except Exception:
            return None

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
                            "lastMessage": caps.get("efficiencyDisabledReason") if not caps.get("efficiencySupported") else "Idle optimization is turned off.",
                        })
                    self._idle_opt_wake.wait(timeout=15.0)
                    continue

                r_codec, r_enc, _ = self.resolve_idle_optimize_encoder(caps, target_codec=target_codec, allow_cpu=allow_cpu)
                if not r_enc:
                    with self.lock:
                        self._idle_opt_status.update({"state": "unsupported", "progressPct": 0, "lastMessage": "No supported encoder available for selected codec/CPU settings."})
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
                            "lastMessage": f"Paused while {active_streams} stream(s) are active." if active_streams > 0 else f"Waiting {cooldown_rem}s cooldown after stream ended...",
                        })
                    self._idle_opt_wake.wait(timeout=min(5.0, max(1.5, float(cooldown_rem))))
                    continue

                ffprobe_bin = caps.get("ffprobePath") or ""
                ffmpeg_bin = caps.get("ffmpegPath") or ""
                if not ffprobe_bin or not ffmpeg_bin:
                    self._idle_opt_wake.wait(timeout=15.0)
                    continue

                with self.lock:
                    self._idle_opt_status.update({"state": "scanning", "resolvedCodec": r_codec, "resolvedEncoder": r_enc, "progressPct": 0, "lastMessage": "Scanning library for H.264 videos..."})
                    catalog_snap = [dict(e) for e in self.catalog]
                    skip_snap = dict(self._idle_opt_skip)

                chosen_entry: Optional[dict] = None
                chosen_probe: Optional[dict] = None
                h264_queued = 0
                checked = 0
                for entry in catalog_snap:
                    if self._idle_opt_stop.is_set() or not self.idle_optimize_enabled or self.is_stream_busy(cooldown_sec=25.0)[0]:
                        break
                    if str(entry.get("mediaType") or "").upper() in ("AUDIO", "GAME"):
                        continue
                    fpath = str(entry.get("filePath") or "")
                    if not fpath or Path(fpath).suffix.lower() not in VIDEO_EXTS or not os.path.isfile(fpath):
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
                    if str(pinfo.get("videoCodec") or "").lower() in ("h264", "avc", "avc1"):
                        h264_queued += 1
                        if chosen_entry is None:
                            chosen_entry = entry
                            chosen_probe = pinfo
                            chosen_probe["sig"] = sig
                            chosen_probe["origSize"] = st.st_size

                if self._idle_opt_stop.is_set() or self.is_stream_busy(cooldown_sec=25.0)[0] or not self.idle_optimize_enabled:
                    continue

                if chosen_entry is None or chosen_probe is None:
                    with self.lock:
                        self._idle_opt_status.update({"state": "idle_complete", "currentItemId": "", "currentItemTitle": "", "currentFile": "", "progressPct": 0, "processedCount": checked, "h264QueuedCount": 0, "lastMessage": "All eligible videos are already optimized (HEVC/AV1) or skipped."})
                    self._idle_opt_wake.wait(timeout=30.0)
                    continue

                src_path = str(chosen_entry["filePath"])
                src_p = Path(src_path)
                orig_ext = src_p.suffix.lower()
                audio_codecs = list(chosen_probe.get("audioCodecs") or [])
                sub_codecs = list(chosen_probe.get("subtitleCodecs") or [])
                mp4_audio_ok = all(ac in ("aac", "mp3", "ac3", "eac3", "flac", "opus", "alac", "mp2", "") for ac in audio_codecs)
                mp4_subs_ok = all(sc in ("mov_text", "tx3g", "") for sc in sub_codecs)
                out_ext = ".mp4" if (orig_ext in (".mp4", ".m4v", ".mov") and mp4_audio_ok and (not sub_codecs or mp4_subs_ok)) else ".mkv"
                tmp_path = str(src_p.parent / f".{src_p.stem}.lootstream_opt.tmp{out_ext}")
                final_path = src_path if out_ext == orig_ext else str(src_p.with_suffix(out_ext))

                pre_args: List[str] = []
                vf_args: List[str] = []
                enc_args: List[str] = []
                if r_enc.endswith("_qsv"):
                    vf_args = ["-vf", "format=nv12"]
                    enc_args = ["-c:v", r_enc, "-preset", "medium", "-global_quality", "27" if r_codec == "av1" else "23"]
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
                    map_args = ["-map", "0:v:0", "-map", "0:a?", "-c:a", "copy"] + (["-map", "0:s?", "-c:s", "copy"] if (sub_codecs and mp4_subs_ok) else ["-sn"])
                    mux_args = tag_args + ["-movflags", "+faststart"]
                else:
                    map_args = ["-map", "0:v:0", "-map", "0:a?", "-map", "0:s?", "-c:a", "copy", "-c:s", "copy"]
                    mux_args = []

                cmd = [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-y", "-progress", "pipe:1", "-nostats"] + pre_args + ["-i", src_path] + vf_args + enc_args + map_args + mux_args + [tmp_path]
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

                proc = None
                aborted_reason = ""
                try:
                    if os.path.exists(tmp_path):
                        os.remove(tmp_path)
                    proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, bufsize=1)

                    def _preader() -> None:
                        if not proc or not proc.stdout:
                            return
                        try:
                            for line in proc.stdout:
                                ln = line.strip()
                                if dur_sec > 0 and (ln.startswith("out_time_us=") or ln.startswith("out_time_ms=")):
                                    try:
                                        us = float(ln.split("=", 1)[1].strip())
                                        pct = max(0, min(99, int((us / 1_000_000.0) / dur_sec * 100.0)))
                                        with self.lock:
                                            self._idle_opt_status["progressPct"] = pct
                                    except Exception:
                                        pass
                        except Exception:
                            pass

                    threading.Thread(target=_preader, daemon=True).start()
                    while proc.poll() is None:
                        if self._idle_opt_stop.is_set() or not self.idle_optimize_enabled:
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
                            self._idle_opt_status.update({"state": "streaming_paused" if "stream" in aborted_reason else "disabled", "progressPct": 0, "lastMessage": aborted_reason})
                        continue

                    rc = proc.wait(timeout=5.0)
                    err_s = (proc.stderr.read() or "").strip() if proc.stderr else ""
                    if rc != 0 or not os.path.isfile(tmp_path):
                        try:
                            if os.path.exists(tmp_path):
                                os.remove(tmp_path)
                        except OSError:
                            pass
                        with self.lock:
                            self._idle_opt_skip[chosen_probe["sig"]] = "encode_failed"
                            self._idle_opt_status.update({"state": "idle", "progressPct": 0, "lastError": err_s[:240], "lastMessage": f"Skipped {src_p.name} after encoder error."})
                        continue

                    new_size = os.path.getsize(tmp_path)
                    orig_size = int(chosen_probe["origSize"])
                    verify_p = self._probe_media_streams(ffprobe_bin, tmp_path)
                    vc_out = str((verify_p or {}).get("videoCodec") or "").lower()
                    out_dur = float((verify_p or {}).get("durationSec") or 0.0)
                    expected_ok = vc_out in (("av1", "av01") if r_codec == "av1" else ("hevc", "h265"))
                    dur_ok = True if (dur_sec <= 2.0 or out_dur <= 0) else (abs(out_dur - dur_sec) <= max(5.0, dur_sec * 0.06))
                    if not verify_p or not expected_ok or not dur_ok or new_size < 4096 or new_size >= orig_size:
                        try:
                            os.remove(tmp_path)
                        except OSError:
                            pass
                        with self.lock:
                            self._idle_opt_skip[chosen_probe["sig"]] = "not_smaller" if new_size >= orig_size else "verify_failed"
                            self._idle_opt_status.update({"state": "idle", "progressPct": 0, "lastMessage": f"Kept original {src_p.name}."})
                        continue

                    if final_path == src_path:
                        os.replace(tmp_path, final_path)
                    else:
                        new_id = hashlib.sha256(final_path.encode("utf-8")).hexdigest()[:16]
                        with self.lock:
                            if str(chosen_entry["id"]) in self.progress and new_id not in self.progress:
                                self.progress[new_id] = self.progress.pop(str(chosen_entry["id"]))
                        os.replace(tmp_path, final_path)
                        try:
                            os.remove(src_path)
                        except OSError:
                            pass

                    saved_delta = max(0, orig_size - new_size)
                    with self.lock:
                        self.idle_optimize_converted_count += 1
                        self.idle_optimize_saved_bytes += saved_delta
                        self._idle_opt_status.update({"progressPct": 100, "lastError": "", "lastMessage": f"Optimized {src_p.name} -> {r_codec.upper()} (saved {saved_delta / (1024 * 1024):.1f} MB)"})
                        self._save_state()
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
                        self._idle_opt_status.update({"state": "idle", "progressPct": 0, "lastError": str(exc)[:240]})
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

    def is_authorized(self, auth_header: Optional[str], token_param: Optional[str] = None) -> bool:
        with self.lock:
            if auth_header and auth_header.lower().startswith("bearer "):
                token = auth_header[7:].strip()
                if token and token in self.tokens:
                    return True
            if token_param:
                qtok = token_param.strip()
                if qtok and qtok in self.tokens:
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

    def do_HEAD(self) -> None:
        parsed = urlparse(self.path)
        if parsed.path.startswith("/api/peer/"):
            if not self._is_request_authorized():
                self.send_response(401)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            self.store.peers.proxy_peer_request(self, self.path, method="HEAD")
            return
        if parsed.path.startswith("/api/iptv/stream/"):
            if not self._is_request_authorized():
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
            if not self._is_request_authorized():
                self.send_response(401)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            rec_id = unquote(parsed.path[len("/api/dvr/recordings/") : -len("/stream")]).strip("/")
            self._serve_dvr_recording_stream(rec_id, head_only=True)
            return
        if parsed.path.startswith("/api/stream/"):
            self._serve_stream(head_only=True, parsed=parsed)
        else:
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()

    def _is_loopback(self) -> bool:
        return self.client_address[0] in ("127.0.0.1", "::1", "::ffff:127.0.0.1")

    def _is_request_authorized(self) -> bool:
        if self._is_loopback():
            return True
        parsed = urlparse(self.path)
        qs = parse_qs(parsed.query)
        qtok = (qs.get("token") or [""])[0].strip()
        return self.store.is_authorized(self.headers.get("Authorization"), token_param=qtok)

    def do_GET(self) -> None:
        parsed = urlparse(self.path)
        req_path = parsed.path
        if req_path == "/api/info":
            tc_payload = self.store.get_transcode_payload(refresh=False)
            peers_payload = self.store.peers.get_state_payload()
            with self.store.lock:
                self._send_json(
                    200,
                    {
                        "serverId": self.store.server_id,
                        "serverName": self.store.server_name,
                        "version": "2.2.0",
                        "hostPlatform": sys.platform,
                        "port": self.store.port,
                        "requiresPin": bool(self.store.pin),
                        "itemCount": len(self.store.catalog),
                        "unifiedHostCount": peers_payload.get("totalHostCount", 1),
                        "profiles": [dict(p) for p in self.store.profiles],
                        "activeProfileId": self.store.active_profile_id,
                        "profileSetupCompleted": self.store.profile_setup_completed,
                        "transcode": tc_payload,
                    },
                )
            return

        if req_path == "/api/network/probe":
            qs = parse_qs(parsed.query)
            raw_bytes = (qs.get("bytes") or ["0"])[0]
            try:
                probe_bytes = max(0, min(2 * 1024 * 1024, int(raw_bytes)))
            except Exception:
                probe_bytes = 0
            if probe_bytes > 0 and not self._is_request_authorized():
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
            chunk = b"\x55\xAA" * 32768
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

        if req_path == "/api/library":
            if not self.store.is_authorized(self.headers.get("Authorization")):
                self._send_json(401, {"error": "Unauthorized"})
                return
            qs = parse_qs(parsed.query)
            local_only = (qs.get("localOnly") or ["0"])[0] in ("1", "true", "yes")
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
                    item_out["originServerId"] = self.store.server_id
                    item_out["originServerName"] = self.store.server_name
                    item_out["originItemId"] = entry["id"]
                    item_out["isFederatedPeer"] = False
                    items.append(item_out)
                profiles_snap = [dict(p) for p in self.store.profiles]
                active_pid = self.store.active_profile_id
                setup_done = self.store.profile_setup_completed
                events_snap = [dict(ev) for ev in self.store.watch_events]
                srv_id = self.store.server_id
                srv_name = self.store.server_name
            if not local_only:
                items.extend(self.store.peers.build_peer_public_items())
            self._send_json(
                200,
                {
                    "serverId": srv_id,
                    "serverName": srv_name,
                    "items": items,
                    "unified": self.store.peers.get_state_payload(),
                    "profiles": profiles_snap,
                    "activeProfileId": active_pid,
                    "profileSetupCompleted": setup_done,
                    "watchEvents": events_snap,
                },
            )
            return

        if req_path == "/api/peers/state":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            self._send_json(200, {"ok": True, **self.store.peers.get_state_payload()})
            return

        if req_path == "/api/peers/discover":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            discovered = self.store.peers.discover_peers(timeout_sec=1.6)
            self._send_json(200, {"ok": True, "discovered": discovered, "state": self.store.peers.get_state_payload()})
            return

        if req_path.startswith("/api/peer/"):
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            self.store.peers.proxy_peer_request(self, self.path, method="GET")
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

        if req_path == "/api/dvr/state":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            state_out = self.store.dvr.get_state_payload()
            state_out["usbTuner"] = self.store.usb_tuner.get_state_payload()
            self._send_json(200, state_out)
            return

        if req_path == "/api/dvr/usb-tuner/state":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            self._send_json(200, {"ok": True, **self.store.usb_tuner.get_state_payload()})
            return

        if req_path == "/api/dvr/usb-tuner/detect":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            self._send_json(200, self.store.usb_tuner.detect_usb_tuners())
            return

        if req_path == "/api/arcade/netplay/rooms":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            self._send_json(200, {"ok": True, "rooms": self.store.netplay.list_rooms()})
            return

        if req_path == "/api/arcade/netplay/frame":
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

        if req_path == "/api/arcade/netplay/poll":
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

        if req_path == "/api/dvr/usb-tuner/playlist.m3u":
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            qs = parse_qs(parsed.query)
            pid = (qs.get("id") or [""])[0].strip()
            host_hdr = (self.headers.get("Host") or "").strip()
            req_base = f"http://{host_hdr}" if host_hdr else ""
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

        if req_path == "/api/dvr/usb-tuner/stream":
            if not self._is_request_authorized():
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

        if req_path.startswith("/api/iptv/stream/"):
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            ch_id = unquote(req_path[len("/api/iptv/stream/") :]).strip("/")
            qs = parse_qs(parsed.query)
            compat_mode = (qs.get("compat") or [""])[0].strip().lower()
            force_tc = (qs.get("transcode") or ["0"])[0].strip().lower() in ("1", "true", "yes")
            self._serve_iptv_channel_stream(ch_id, compat_roku=(compat_mode == "roku"), force_transcode=force_tc)
            return

        if req_path.startswith("/api/dvr/recordings/") and req_path.endswith("/stream"):
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            rec_id = unquote(req_path[len("/api/dvr/recordings/") : -len("/stream")]).strip("/")
            self._serve_dvr_recording_stream(rec_id, head_only=False)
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
                        "version": "2.2.0",
                        "hostPlatform": sys.platform,
                    },
                )
            return

        if self.path.startswith("/api/peer/"):
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            raw_body = self._read_raw_body()
            self.store.peers.proxy_peer_request(self, self.path, method="POST", body_bytes=raw_body)
            return

        if self.path.startswith("/api/peers/"):
            if self.path in ("/api/peers/discover", "/api/peers/sync"):
                if not self._is_request_authorized():
                    self._send_json(401, {"error": "Unauthorized"})
                    return
            elif not self._is_loopback():
                self._send_json(403, {"error": "Peer linking settings are restricted to localhost"})
                return
            payload = self._read_json_body()
            if self.path == "/api/peers/discover":
                discovered = self.store.peers.discover_peers(timeout_sec=1.6)
                self._send_json(200, {"ok": True, "discovered": discovered, "state": self.store.peers.get_state_payload()})
                return
            if self.path == "/api/peers/link":
                ok, res = self.store.peers.link_peer(
                    url=str(payload.get("url") or ""),
                    quick_code=str(payload.get("quickCode") or ""),
                    pin=str(payload.get("pin") or ""),
                    remote_url=str(payload.get("remoteUrl") or ""),
                )
                self._send_json(200 if ok else 400, res)
                return
            if self.path == "/api/peers/unlink":
                ok, res = self.store.peers.unlink_peer(str(payload.get("serverId") or payload.get("peerId") or ""))
                self._send_json(200 if ok else 404, res)
                return
            if self.path == "/api/peers/sync":
                pid = str(payload.get("serverId") or payload.get("peerId") or "").strip()
                if pid:
                    ok, res = self.store.peers.sync_peer(pid)
                    self._send_json(200 if ok else 400, res)
                else:
                    st = self.store.peers.sync_all_peers()
                    self._send_json(200, {"ok": True, "state": st})
                return
            if self.path == "/api/peers/config":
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
            if payload.get("idleOptimizeEnabled") is True:
                caps_chk = detect_transcode_capabilities(force_refresh=False)
                if not caps_chk.get("efficiencySupported"):
                    self._send_json(
                        400,
                        {
                            "ok": False,
                            "error": caps_chk.get("efficiencyDisabledReason") or "CPU/GPU does not support HEVC or AV1 encoding.",
                            "transcode": self.store.get_transcode_payload(refresh=False),
                        },
                    )
                    return
            wake_opt = False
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
                if "idleOptimizeEnabled" in payload:
                    self.store.idle_optimize_enabled = bool(payload.get("idleOptimizeEnabled"))
                    wake_opt = True
                if "idleOptimizeCodec" in payload:
                    self.store.idle_optimize_codec = _normalize_idle_optimize_codec(payload.get("idleOptimizeCodec"))
                    wake_opt = True
                if "idleOptimizeAllowCpu" in payload:
                    self.store.idle_optimize_allow_cpu = bool(payload.get("idleOptimizeAllowCpu"))
                    wake_opt = True
                self.store._save_state()
            if wake_opt:
                self.store.wake_idle_optimizer(clear_skip=False)
            self._send_json(200, {"ok": True, "transcode": self.store.get_transcode_payload(refresh=bool(payload.get("refresh")))})
            return

        if self.path == "/api/host/transcode/optimize":
            if not self._is_loopback():
                self._send_json(403, {"error": "Host management is restricted to localhost"})
                return
            payload = self._read_json_body()
            action = str(payload.get("action") or "rescan").strip().lower()
            if action == "stop":
                with self.store.lock:
                    self.store.idle_optimize_enabled = False
                    self.store._save_state()
                self.store.wake_idle_optimizer(clear_skip=False)
            else:
                self.store.wake_idle_optimizer(clear_skip=(action == "rescan"))
            self._send_json(200, {"ok": True, "transcode": self.store.get_transcode_payload(refresh=False)})
            return

        parsed_np = urlparse(self.path)
        if parsed_np.path.startswith("/api/arcade/netplay/"):
            np_path = parsed_np.path
            qs = parse_qs(parsed_np.query)
            if np_path == "/api/arcade/netplay/create":
                if not self._is_request_authorized():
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
            if np_path == "/api/arcade/netplay/join":
                payload = self._read_json_body()
                status_code, res = self.store.netplay.join_room(
                    raw_code=str(payload.get("roomCode") or ""),
                    guest_name=str(payload.get("guestName") or "Player 2"),
                )
                self._send_json(status_code, res)
                return
            if np_path == "/api/arcade/netplay/frame":
                ctype = (self.headers.get("Content-Type") or "").lower()
                if "image/" in ctype or "application/octet-stream" in ctype:
                    room_code = (qs.get("room") or [""])[0]
                    room_token = (qs.get("roomToken") or qs.get("token") or [""])[0]
                    try:
                        since_seq = int((qs.get("since") or ["0"])[0] or "0")
                    except ValueError:
                        since_seq = 0
                    raw_bytes = self._read_raw_body()[:524288]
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
            if np_path == "/api/arcade/netplay/input":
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
            if np_path == "/api/arcade/netplay/leave":
                payload = self._read_json_body()
                status_code, res = self.store.netplay.leave_room(
                    raw_code=str(payload.get("roomCode") or ""),
                    token=str(payload.get("token") or payload.get("roomToken") or ""),
                )
                self._send_json(status_code, res)
                return
            self._send_json(404, {"ok": False, "error": "Unknown netplay route"})
            return

        if self.path.startswith("/api/dvr/"):
            if not self._is_request_authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            payload = self._read_json_body()
            if self.path == "/api/dvr/iptv/import":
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
            if self.path == "/api/dvr/iptv/discover":
                manual_host = str(payload.get("manualHost") or "").strip()
                devices = discover_hdhomerun_devices(timeout_sec=1.6, manual_host=manual_host)
                self._send_json(200, {"ok": True, "devices": devices})
                return
            if self.path == "/api/dvr/iptv/hdhr/add":
                ok, res = self.store.dvr.add_hdhomerun_device(payload.get("device") or payload)
                self._send_json(200 if ok else 400, res)
                return
            if self.path == "/api/dvr/iptv/source/delete":
                ok, res = self.store.dvr.delete_source(str(payload.get("sourceId") or ""))
                self._send_json(200 if ok else 404, res)
                return
            if self.path == "/api/dvr/iptv/channel/favorite":
                ok, res = self.store.dvr.toggle_channel_favorite(
                    str(payload.get("channelId") or ""),
                    is_fav=payload.get("isFavorite") if "isFavorite" in payload else None,
                )
                self._send_json(200 if ok else 404, res)
                return
            if self.path == "/api/dvr/record":
                ok, res = self.store.dvr.start_instant_recording(
                    channel_id=str(payload.get("channelId") or ""),
                    title=str(payload.get("title") or ""),
                    subtitle=str(payload.get("subtitle") or ""),
                    duration_minutes=int(payload.get("durationMinutes") or 60),
                )
                self._send_json(200 if ok else 400, res)
                return
            if self.path == "/api/dvr/schedule":
                ok, res = self.store.dvr.schedule_recording(
                    channel_id=str(payload.get("channelId") or ""),
                    title=str(payload.get("title") or ""),
                    subtitle=str(payload.get("subtitle") or ""),
                    start_ms=int(payload["startMs"]) if payload.get("startMs") else None,
                    end_ms=int(payload["endMs"]) if payload.get("endMs") else None,
                )
                self._send_json(200 if ok else 400, res)
                return
            if self.path == "/api/dvr/stop":
                ok, res = self.store.dvr.stop_recording(str(payload.get("recordingId") or ""))
                self._send_json(200 if ok else 404, res)
                return
            if self.path == "/api/dvr/cancel":
                ok, res = self.store.dvr.cancel_recording(str(payload.get("recordingId") or ""))
                self._send_json(200 if ok else 404, res)
                return
            if self.path == "/api/dvr/delete":
                ok, res = self.store.dvr.delete_recording(str(payload.get("recordingId") or ""))
                self._send_json(200 if ok else 404, res)
                return
            if self.path == "/api/dvr/storage":
                if not self._is_loopback():
                    self._send_json(403, {"error": "DVR local storage settings are restricted to localhost"})
                    return
                action = str(payload.get("action") or "save").strip().lower()
                if action == "prune":
                    self._send_json(200, self.store.dvr.prune_oldest(int(payload.get("count") or 1)))
                    return
                if action == "cleanup":
                    self._send_json(200, self.store.dvr.cleanup_orphans())
                    return
                ok, res = self.store.dvr.update_storage_settings(
                    dvr_dir=payload.get("dvrDir") if "dvrDir" in payload else None,
                    max_storage_gb=payload.get("maxStorageGb") if "maxStorageGb" in payload else None,
                    auto_prune=payload.get("autoPrune") if "autoPrune" in payload else None,
                    auto_index=payload.get("autoIndex") if "autoIndex" in payload else None,
                )
                self._send_json(200 if ok else 400, res)
                return
            if self.path == "/api/dvr/usb-tuner/detect":
                self._send_json(200, self.store.usb_tuner.detect_usb_tuners())
                return
            if self.path in ("/api/dvr/usb-tuner/scan", "/api/dvr/usb-tuner/convert"):
                host_hdr = (self.headers.get("Host") or "").strip()
                explicit_base = str(payload.get("baseUrl") or "").strip()
                req_base = explicit_base or (f"http://{host_hdr}" if host_hdr else "")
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

        self._send_json(404, {"error": "Not found"})

    def _serve_dvr_recording_stream(self, recording_id: str, head_only: bool = False) -> None:
        rec = self.store.dvr.get_recording(recording_id)
        file_path = str(rec.get("filePath") or "") if rec else ""
        if not file_path or not os.path.isfile(file_path):
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        total_len = os.path.getsize(file_path)
        ext = Path(file_path).suffix.lower()
        mime = MIME_MAP.get(ext, "video/mp4")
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
        self.send_header("Access-Control-Allow-Origin", "*")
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
        ffmpeg_bin, _ = _find_ffmpeg_exe()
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
        except (BrokenPipeError, ConnectionResetError):
            pass
        finally:
            self.store.end_stream()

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
        finally:
            self.store.end_stream()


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


def _start_udp_discovery_responder(store: HostStateStore, stop_event: threading.Event, discovery_port: int = DISCOVERY_PORT) -> Optional[socket.socket]:
    try:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        sock.bind(("0.0.0.0", discovery_port))
        sock.settimeout(0.6)
        try:
            mreq = struct.pack("4sl", socket.inet_aton(DISCOVERY_MULTICAST_GROUP), socket.INADDR_ANY)
            sock.setsockopt(socket.IPPROTO_IP, socket.IP_ADD_MEMBERSHIP, mreq)
        except Exception:
            pass
    except Exception:
        return None

    def _loop() -> None:
        while not stop_event.is_set():
            try:
                data, addr = sock.recvfrom(1024)
            except socket.timeout:
                continue
            except OSError:
                break
            try:
                msg = data.decode("utf-8", errors="ignore").strip()
                if not msg.startswith("LOOTSTREAM_DISCOVER"):
                    continue
                ip_cand = "127.0.0.1"
                try:
                    probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
                    probe.connect((addr[0], 9))
                    ip_cand = probe.getsockname()[0]
                    probe.close()
                except Exception:
                    pass
                with store.lock:
                    payload = {
                        "service": "lootstream-host",
                        "serverId": store.server_id,
                        "serverName": store.server_name,
                        "hostPlatform": sys.platform,
                        "port": store.port,
                        "https": False,
                        "urls": [f"http://{ip_cand}:{store.port}"],
                        "requiresPin": bool(store.pin),
                        "quickCodeActive": False,
                    }
                    resp = json.dumps(payload).encode("utf-8")
                sock.sendto(resp, addr)
            except Exception:
                pass

    threading.Thread(target=_loop, daemon=True).start()
    return sock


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
    store.port = httpd.server_address[1]
    httpd.store = store  # type: ignore[attr-defined]
    udp_stop = threading.Event()
    udp_sock = _start_udp_discovery_responder(store, udp_stop)
    store.start_idle_optimizer()
    store.peers.start_background_sync()
    orig_close = httpd.server_close

    def close_all() -> None:
        udp_stop.set()
        store.stop_idle_optimizer()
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
