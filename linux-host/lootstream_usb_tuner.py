#!/usr/bin/env python3
"""
LootStream USB-to-Coaxial Antenna Tuner Detector, Signal/Channel Scanner & .M3U Generator.

Works on both Linux and Windows hosts:
- Detects USB DVB/ATSC/ClearQAM digital antenna tuners (/dev/dvb/adapter*, Windows BDA PnP)
  and USB Analog RF/Composite coax capture dongles (/dev/video* + ALSA, Windows DirectShow).
- Scans OTA / Cable RF frequencies ("raw static") via w_scan2 / w_scan / dvbv5-scan or
  probes analog/FM coax capture inputs, converts scan output -> portable #EXTM3U playlist
  usable by both the Linux and Windows LootStream Host apps (and Android Live TV / VLC).
- Tunes and streams live MPEG-TS / fMP4 from physical USB coax hardware over HTTP.
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Callable, Dict, List, Optional, Tuple
from urllib.parse import urlencode


SUPPORTED_STANDARDS = [
    {"id": "ATSC", "label": "ATSC Digital Antenna (US / CA / MX)"},
    {"id": "QAM", "label": "ClearQAM Digital Cable (Coax)"},
    {"id": "DVBT", "label": "DVB-T / DVB-T2 Antenna (EU / UK / AU)"},
    {"id": "DVBC", "label": "DVB-C Cable (Coax)"},
    {"id": "ISDBT", "label": "ISDB-T Antenna (JP / BR / LATAM)"},
    {"id": "ANALOG_RF", "label": "Analog Coax / RF Capture (Ch 3/4 / Composite)"},
    {"id": "FM_RADIO", "label": "Wideband FM Coax Radio (RTL-SDR)"},
]

KNOWN_USB_TV_HINTS = (
    "hauppauge",
    "wintv",
    "hvr-",
    "dualhd",
    "avermedia",
    "mygica",
    "hdhomerun",
    "rtl2832",
    "rtl2838",
    "astrometa",
    "sundtek",
    "tbs",
    "technisat",
    "pctv",
    "pinnacle",
    "em28xx",
    "cx231xx",
    "au0828",
    "dvb",
    "atsc",
    "tv tuner",
    "bda",
    "easycap",
    "usbtv",
    "macrosilicon",
    "av to usb",
    "usb video",
    "capture",
)

# Standard US ATSC VHF-Lo / VHF-Hi / UHF center frequencies (Hz) for fallback dvbv5 initial scan
US_ATSC_CHAN_FREQS_HZ: List[Tuple[int, int]] = (
    [(2, 57000000), (3, 63000000), (4, 69000000), (5, 79000000), (6, 85000000)]
    + [(ch, 177000000 + (ch - 7) * 6000000) for ch in range(7, 14)]
    + [(ch, 473000000 + (ch - 14) * 6000000) for ch in range(14, 37)]
)


def _slugify(value: str, fallback: str = "usb_antenna") -> str:
    cleaned = re.sub(r"[^a-zA-Z0-9_-]+", "_", str(value or "").strip()).strip("_").lower()
    return cleaned[:48] or fallback


def _safe_filename_m3u(raw_name: str) -> str:
    base = os.path.basename(str(raw_name or "").strip())
    if not base:
        base = f"usb_coax_antenna_{time.strftime('%Y%m%d_%H%M%S')}"
    if not base.lower().endswith((".m3u", ".m3u8")):
        base = base + ".m3u"
    cleaned = re.sub(r"[^a-zA-Z0-9._-]+", "_", base).strip("._")
    if not cleaned.lower().endswith((".m3u", ".m3u8")):
        cleaned = "usb_coax_antenna.m3u"
    return cleaned


def _channel_hash(seed: str) -> str:
    return hashlib.sha256(seed.encode("utf-8", errors="ignore")).hexdigest()[:12]


def parse_dshow_devices_output(raw_text: str) -> Tuple[List[str], List[str]]:
    """Parse `ffmpeg -hide_banner -list_devices true -f dshow -i dummy` stderr output."""
    videos: List[str] = []
    audios: List[str] = []
    mode = ""
    for line in str(raw_text or "").splitlines():
        low = line.lower()
        if "directshow video devices" in low:
            mode = "video"
            continue
        if "directshow audio devices" in low:
            mode = "audio"
            continue
        if "(video)" in low and '"' in line:
            m = re.search(r'"([^"]+)"', line)
            if m and m.group(1) not in videos:
                videos.append(m.group(1))
            continue
        if "(audio)" in low and '"' in line:
            m = re.search(r'"([^"]+)"', line)
            if m and m.group(1) not in audios:
                audios.append(m.group(1))
            continue
        if "alternative name" in low:
            continue
        m = re.search(r'"([^"]+)"', line)
        if m:
            name = m.group(1).strip()
            if not name:
                continue
            if mode == "video" and name not in videos:
                videos.append(name)
            elif mode == "audio" and name not in audios:
                audios.append(name)
    return videos, audios


def parse_alsa_capture_output(raw_text: str) -> List[dict]:
    """Parse `arecord -l` into ALSA hw:X,Y capture devices."""
    out: List[dict] = []
    for line in str(raw_text or "").splitlines():
        m = re.match(r"card\s+(\d+):\s*[^\[]*\[([^\]]+)\],\s*device\s+(\d+):\s*([^\[]*)\[([^\]]*)\]", line.strip(), re.I)
        if m:
            card = m.group(1)
            card_name = m.group(2).strip()
            dev = m.group(3)
            dev_name = m.group(5).strip() or m.group(4).strip()
            out.append({
                "alsaId": f"hw:{card},{dev}",
                "card": int(card),
                "device": int(dev),
                "name": f"{card_name} ({dev_name})".strip(),
            })
    return out


def parse_dvbv5_channels_text(raw_text: str, adapter: int = 0, frontend: int = 0) -> List[dict]:
    """Parse dvbv5 INI channels.conf format (`[CHANNEL_NAME]\\n key = value`)."""
    channels: List[dict] = []
    cur_name = ""
    cur_props: Dict[str, str] = {}

    def _flush() -> None:
        if not cur_name:
            return
        freq = cur_props.get("FREQUENCY") or cur_props.get("FREQ") or ""
        service_id = cur_props.get("SERVICE_ID") or cur_props.get("PROGRAM") or ""
        vchannel = cur_props.get("VCHANNEL") or cur_props.get("CHANNEL") or cur_props.get("LCN") or ""
        deliv = cur_props.get("DELIVERY_SYSTEM") or ""
        mod = cur_props.get("MODULATION") or ""
        if not freq and not service_id:
            return
        ch_num = str(vchannel or (len(channels) + 1)).strip()
        channels.append({
            "id": _channel_hash(f"dvbv5|{adapter}|{cur_name}|{freq}|{service_id}"),
            "channelNumber": ch_num,
            "name": cur_name.strip(),
            "frequencyHz": str(freq).strip(),
            "serviceId": str(service_id).strip(),
            "deliverySystem": deliv.strip(),
            "modulation": mod.strip(),
            "adapter": adapter,
            "frontend": frontend,
            "zapMode": "dvbv5",
            "zapKey": cur_name.strip(),
        })

    for raw_line in str(raw_text or "").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or line.startswith(";"):
            continue
        if line.startswith("[") and line.endswith("]") and len(line) > 2:
            _flush()
            cur_name = line[1:-1].strip()
            cur_props = {}
        elif "=" in line and cur_name:
            k, v = line.split("=", 1)
            cur_props[k.strip().upper()] = v.strip()
    _flush()
    return channels


def parse_zap_channels_conf(raw_text: str, adapter: int = 0, frontend: int = 0, standard: str = "ATSC") -> List[dict]:
    """Parse classic zap channels.conf (`Name:Freq:Mod:...[:VPID:APID]:SID`)."""
    channels: List[dict] = []
    for idx, raw_line in enumerate(str(raw_text or "").splitlines(), start=1):
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.split(":")
        if len(parts) < 4:
            continue
        name_raw = parts[0].strip()
        freq = parts[1].strip()
        if not name_raw or not freq.isdigit():
            continue
        sid = parts[-1].strip()
        mod = parts[2].strip() if len(parts) > 2 else ""
        # Extract channel number prefix if present like "5.1 KTLA" or "WABC(4.1)"
        m_num = re.match(r"^(\d+(?:\.\d+)?)\s+(.+)$", name_raw)
        if m_num:
            ch_num, clean_name = m_num.group(1), m_num.group(2).strip()
        else:
            m_paren = re.search(r"\((\d+(?:\.\d+)?)\)\s*$", name_raw)
            ch_num = m_paren.group(1) if m_paren else str(idx)
            clean_name = name_raw
        channels.append({
            "id": _channel_hash(f"zap|{adapter}|{name_raw}|{freq}|{sid}"),
            "channelNumber": ch_num,
            "name": clean_name,
            "frequencyHz": freq,
            "serviceId": sid,
            "deliverySystem": standard.upper(),
            "modulation": mod,
            "adapter": adapter,
            "frontend": frontend,
            "zapMode": "zap",
            "zapKey": name_raw,
        })
    return channels


def parse_xspf_channels_text(raw_text: str, adapter: int = 0, frontend: int = 0, standard: str = "ATSC") -> List[dict]:
    """Parse w_scan/w_scan2 `-L` VLC XSPF playlist into channel list."""
    channels: List[dict] = []
    if not raw_text or "<track" not in raw_text.lower():
        return channels
    try:
        root = ET.fromstring(raw_text)
    except Exception:
        return channels
    for idx, elem in enumerate(root.iter(), start=1):
        tag = elem.tag.split("}")[-1].lower()
        if tag != "track":
            continue
        title = ""
        location = ""
        for ch in elem:
            ctag = ch.tag.split("}")[-1].lower()
            if ctag == "title" and ch.text:
                title = ch.text.strip()
            elif ctag == "location" and ch.text:
                location = ch.text.strip()
        if not title and not location:
            continue
        # Parse frequency/program hints from location like dvb-t://frequency=473000000:program=3
        freq_m = re.search(r"frequency=(\d+)", location)
        prog_m = re.search(r"program=(\d+)", location)
        freq = freq_m.group(1) if freq_m else ""
        sid = prog_m.group(1) if prog_m else ""
        m_num = re.match(r"^(\d+(?:\.\d+)?)\s*[-.:]?\s+(.+)$", title)
        ch_num = m_num.group(1) if m_num else str(idx)
        clean_name = m_num.group(2).strip() if m_num else (title or f"Channel {idx}")
        channels.append({
            "id": _channel_hash(f"xspf|{adapter}|{clean_name}|{freq}|{sid}"),
            "channelNumber": ch_num,
            "name": clean_name,
            "frequencyHz": freq,
            "serviceId": sid,
            "deliverySystem": standard.upper(),
            "modulation": "",
            "adapter": adapter,
            "frontend": frontend,
            "zapMode": "xspf",
            "zapKey": clean_name,
            "dvbUri": location,
        })
    return channels


def build_m3u_playlist_text(
    channels: List[dict],
    base_url: str = "",
    playlist_title: str = "LootStream USB Coax Antenna",
) -> str:
    """
    Build a portable #EXTM3U file usable by Linux Host, Windows Host, Android Live TV, and VLC.
    Each channel's URL resolves to `/api/dvr/usb-tuner/stream?...` on this host (or explicit streamUrl).
    """
    lines = [f'#EXTM3U x-tvg-name="{playlist_title}"']
    clean_base = str(base_url or "").strip().rstrip("/")
    for idx, ch in enumerate(channels or [], start=1):
        ch_num = str(ch.get("channelNumber") or idx).strip()
        name = str(ch.get("name") or f"Antenna Ch {ch_num}").replace("\n", " ").replace(",", " ").strip()
        tvg_id = str(ch.get("tvgId") or ch.get("id") or f"usbcoax.{ch_num}").strip()
        group = str(ch.get("groupTitle") or "USB Coax Antenna").replace('"', "'").strip()
        explicit_url = str(ch.get("streamUrl") or "").strip()
        if not explicit_url:
            params: Dict[str, str] = {}
            mode = str(ch.get("mode") or ("analog" if ch.get("deliverySystem") == "ANALOG_RF" else ("rtl_fm" if ch.get("deliverySystem") == "FM_RADIO" else "dvb"))).strip()
            params["mode"] = mode
            if ch.get("deviceId"):
                params["device"] = str(ch["deviceId"])
            if mode == "dvb":
                params["adapter"] = str(ch.get("adapter", 0))
                params["frontend"] = str(ch.get("frontend", 0))
                if ch.get("zapKey"):
                    params["channel"] = str(ch["zapKey"])
                if ch.get("confId"):
                    params["conf"] = str(ch["confId"])
                if ch.get("frequencyHz"):
                    params["freq"] = str(ch["frequencyHz"])
                if ch.get("serviceId"):
                    params["program"] = str(ch["serviceId"])
            elif mode == "analog":
                if ch.get("videoDevice"):
                    params["video"] = str(ch["videoDevice"])
                if ch.get("audioDevice"):
                    params["audio"] = str(ch["audioDevice"])
                if ch.get("tvStandard"):
                    params["tvstd"] = str(ch["tvStandard"])
                if ch.get("analogInput"):
                    params["input"] = str(ch["analogInput"])
            elif mode == "rtl_fm":
                params["freq"] = str(ch.get("frequencyHz") or "98.1M")
                params["mod"] = str(ch.get("modulation") or "wbfm")
            path = f"/api/dvr/usb-tuner/stream?{urlencode(params)}"
            explicit_url = f"{clean_base}{path}" if clean_base else path
        extinf = (
            f'#EXTINF:-1 tvg-id="{tvg_id}" tvg-chno="{ch_num}" '
            f'tvg-name="{name}" group-title="{group}",{ch_num} {name}'
        )
        lines.append(extinf)
        lines.append(explicit_url)
    return "\n".join(lines) + "\n"


def _create_initial_atsc_dvbv5_file(dest_path: str) -> str:
    """Create a standard US/CA ATSC 8VSB initial tuning table for dvbv5-scan when distro tables are absent."""
    rows: List[str] = []
    for ch, freq_hz in US_ATSC_CHAN_FREQS_HZ:
        rows.append(f"[CH_{ch}]")
        rows.append("\tDELIVERY_SYSTEM = ATSC")
        rows.append(f"\tFREQUENCY = {freq_hz}")
        rows.append("\tMODULATION = VSB/8")
        rows.append("")
    Path(dest_path).write_text("\n".join(rows), encoding="utf-8")
    return dest_path


class UsbCoaxTunerManager:
    """Manages physical USB coaxial antenna detection, RF scanning into .m3u, and live tuning."""

    def __init__(
        self,
        storage_root_fn: Callable[[], str],
        save_callback: Optional[Callable[[], None]] = None,
        log_callback: Optional[Callable[[str], None]] = None,
    ) -> None:
        self.lock = threading.Lock()
        self.storage_root_fn = storage_root_fn
        self.save_callback = save_callback
        self.log_callback = log_callback
        self.detected_tuners: List[dict] = []
        self.generated_playlists: List[dict] = []
        self.last_scan_log: str = ""
        self.last_scan_at_ms: int = 0
        self.last_scan_status: str = "idle"
        self.last_error: str = ""
        self._active_tune_lock = threading.Lock()

    def _log(self, msg: str) -> None:
        if self.log_callback:
            try:
                self.log_callback(msg)
            except Exception:
                pass

    def _playlists_dir(self) -> Path:
        root = str(self.storage_root_fn() or "").strip()
        if not root:
            root = os.path.join(os.path.expanduser("~"), "LootStream_DVR")
        p = Path(root) / "playlists"
        p.mkdir(parents=True, exist_ok=True)
        return p

    def export_state(self) -> dict:
        with self.lock:
            return {
                "usbTunerPlaylists": list(self.generated_playlists[-25:]),
                "usbTunerLastScanAt": self.last_scan_at_ms,
                "usbTunerLastStatus": self.last_scan_status,
            }

    def load_state(self, data: dict) -> None:
        if not isinstance(data, dict):
            return
        with self.lock:
            raw_pl = data.get("usbTunerPlaylists")
            if isinstance(raw_pl, list):
                self.generated_playlists = [dict(p) for p in raw_pl if isinstance(p, dict) and p.get("id")][-25:]
            self.last_scan_at_ms = int(data.get("usbTunerLastScanAt") or 0)
            self.last_scan_status = str(data.get("usbTunerLastStatus") or "idle")

    def get_tool_availability(self) -> dict:
        ffmpeg_bin = shutil.which("ffmpeg")
        if not ffmpeg_bin and os.name == "nt":
            for cand in (r"C:\ffmpeg\bin\ffmpeg.exe", r"C:\Program Files\ffmpeg\bin\ffmpeg.exe"):
                if os.path.isfile(cand):
                    ffmpeg_bin = cand
                    break
        return {
            "platform": sys.platform,
            "ffmpeg": ffmpeg_bin or "",
            "w_scan2": shutil.which("w_scan2") or "",
            "w_scan": shutil.which("w_scan") or "",
            "dvbv5Scan": shutil.which("dvbv5-scan") or "",
            "dvbv5Zap": shutil.which("dvbv5-zap") or "",
            "azap": shutil.which("azap") or "",
            "tzap": shutil.which("tzap") or "",
            "czap": shutil.which("czap") or "",
            "v4l2Ctl": shutil.which("v4l2-ctl") or "",
            "arecord": shutil.which("arecord") or "",
            "rtlFm": shutil.which("rtl_fm") or "",
        }

    def detect_usb_tuners(self) -> dict:
        tools = self.get_tool_availability()
        found: List[dict] = []

        if os.name == "nt":
            found.extend(self._detect_windows_usb_tuners(tools))
        else:
            found.extend(self._detect_linux_usb_tuners(tools))

        with self.lock:
            self.detected_tuners = found
        return {
            "ok": True,
            "platform": sys.platform,
            "tuners": found,
            "hasDigitalTuner": any(t.get("kind") == "digital_dvb" for t in found),
            "hasAnalogCapture": any(t.get("kind") == "analog_capture" for t in found),
            "tools": tools,
        }

    def _detect_linux_usb_tuners(self, tools: dict) -> List[dict]:
        devices: List[dict] = []

        # 1. Digital DVB / ATSC / QAM USB Adapters (/dev/dvb/adapter*/frontend*)
        dvb_root = Path("/dev/dvb")
        if dvb_root.is_dir():
            for ad_dir in sorted(dvb_root.iterdir()):
                m_ad = re.match(r"adapter(\d+)$", ad_dir.name)
                if not m_ad:
                    continue
                ad_num = int(m_ad.group(1))
                for fe_node in sorted(ad_dir.glob("frontend*")):
                    m_fe = re.match(r"frontend(\d+)$", fe_node.name)
                    if not m_fe:
                        continue
                    fe_num = int(m_fe.group(1))
                    fe_name = f"DVB/ATSC USB Adapter {ad_num}.{fe_num}"
                    driver_name = ""
                    usb_product = ""
                    sys_fe = Path(f"/sys/class/dvb/dvb{ad_num}.frontend{fe_num}")
                    if (sys_fe / "device").exists():
                        try:
                            drv_link = (sys_fe / "device" / "driver")
                            if drv_link.exists():
                                driver_name = drv_link.resolve().name
                            prod_path = (sys_fe / "device" / "product")
                            if prod_path.is_file():
                                usb_product = prod_path.read_text(encoding="utf-8", errors="ignore").strip()
                        except Exception:
                            pass
                    if shutil.which("dvb-fe-tool"):
                        try:
                            out = subprocess.check_output(
                                ["dvb-fe-tool", "-a", str(ad_num), "-f", str(fe_num)],
                                stderr=subprocess.STDOUT,
                                timeout=3,
                            ).decode("utf-8", errors="replace")
                            m_name = re.search(r"Device\s+([^\n\r]+)", out)
                            if m_name:
                                fe_name = m_name.group(1).strip()
                        except Exception:
                            pass
                    label = usb_product or fe_name
                    devices.append({
                        "id": f"dvb:{ad_num}:{fe_num}",
                        "kind": "digital_dvb",
                        "name": label,
                        "detail": f"/dev/dvb/adapter{ad_num}/frontend{fe_num}" + (f" ({driver_name})" if driver_name else ""),
                        "adapter": ad_num,
                        "frontend": fe_num,
                        "deviceNode": str(fe_node),
                        "driver": driver_name,
                        "supportedStandards": ["ATSC", "QAM", "DVBT", "DVBC", "ISDBT"],
                        "canAutoScan": bool(tools.get("w_scan2") or tools.get("w_scan") or tools.get("dvbv5Scan")),
                    })

        # 2. Analog / RF Coaxial Video Capture USB Dongles (/dev/video*)
        alsa_inputs: List[dict] = []
        if tools.get("arecord"):
            try:
                alsa_out = subprocess.check_output(
                    [tools["arecord"], "-l"],
                    stderr=subprocess.DEVNULL,
                    timeout=3,
                ).decode("utf-8", errors="replace")
                alsa_inputs = parse_alsa_capture_output(alsa_out)
            except Exception:
                pass
        default_alsa = alsa_inputs[0]["alsaId"] if alsa_inputs else ""

        v4l_sys = Path("/sys/class/video4linux")
        seen_bus: set = set()
        if v4l_sys.is_dir():
            for v_entry in sorted(v4l_sys.iterdir()):
                v_name = v_entry.name
                dev_path = f"/dev/{v_name}"
                if not os.path.exists(dev_path):
                    continue
                card_name = ""
                try:
                    card_name = (v_entry / "name").read_text(encoding="utf-8", errors="ignore").strip()
                except OSError:
                    pass
                # Skip loopback/metadata secondary nodes where index != 0 if duplicate
                idx_str = ""
                try:
                    idx_str = (v_entry / "index").read_text(encoding="utf-8", errors="ignore").strip()
                except OSError:
                    pass
                if idx_str and idx_str != "0":
                    continue
                # Check if USB parent
                is_usb = False
                try:
                    resolved = str((v_entry / "device").resolve())
                    is_usb = "/usb" in resolved
                    bus_key = f"{card_name}|{resolved}"
                    if bus_key in seen_bus:
                        continue
                    seen_bus.add(bus_key)
                except Exception:
                    pass
                low = card_name.lower()
                # Skip pure metadata/codec virtual nodes
                if any(skip in low for skip in ("bcm2835-codec", "v4l2loopback", "rpi-hevc")):
                    continue
                if not is_usb and not any(h in low for h in KNOWN_USB_TV_HINTS):
                    continue
                devices.append({
                    "id": f"v4l2:{dev_path}",
                    "kind": "analog_capture",
                    "name": card_name or f"USB Video Coax Capture ({v_name})",
                    "detail": f"{dev_path}" + (f" • Audio {default_alsa}" if default_alsa else ""),
                    "videoDevice": dev_path,
                    "audioDevice": default_alsa,
                    "alsaChoices": alsa_inputs,
                    "supportedStandards": ["ANALOG_RF"],
                    "canAutoScan": bool(tools.get("ffmpeg")),
                })

        # 3. USB RTL-SDR / Tuner sticks via lsusb that aren't already bound to DVB
        if shutil.which("lsusb"):
            try:
                ls_out = subprocess.check_output(["lsusb"], stderr=subprocess.DEVNULL, timeout=3).decode("utf-8", errors="replace")
                for ln in ls_out.splitlines():
                    low = ln.lower()
                    if ("0bda:2832" in low or "0bda:2838" in low) and not any(d.get("kind") == "digital_dvb" for d in devices):
                        desc = re.sub(r"^Bus\s+\d+\s+Device\s+\d+:\s+ID\s+\S+\s*", "", ln).strip()
                        devices.append({
                            "id": "rtlsdr:0",
                            "kind": "sdr_coax",
                            "name": desc or "RTL2832U USB Coax SDR Dongle",
                            "detail": "USB Coax SDR / DVB-T / FM Receiver",
                            "supportedStandards": ["FM_RADIO", "DVBT"],
                            "canAutoScan": bool(tools.get("rtlFm") or tools.get("w_scan2")),
                        })
            except Exception:
                pass

        return devices

    def _detect_windows_usb_tuners(self, tools: dict) -> List[dict]:
        devices: List[dict] = []
        ffmpeg_bin = tools.get("ffmpeg") or ""
        audio_choices: List[str] = []

        if ffmpeg_bin:
            try:
                proc = subprocess.run(
                    [ffmpeg_bin, "-hide_banner", "-list_devices", "true", "-f", "dshow", "-i", "dummy"],
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    text=True,
                    timeout=6,
                )
                dshow_out = (proc.stderr or "") + "\n" + (proc.stdout or "")
                videos, audios = parse_dshow_devices_output(dshow_out)
                audio_choices = audios
                default_aud = ""
                for a in audios:
                    alow = a.lower()
                    if any(k in alow for k in ("usb", "av", "capture", "line", "wintv", "tuner", "digital audio")):
                        default_aud = a
                        break
                if not default_aud and audios:
                    default_aud = audios[0]
                for v in videos:
                    devices.append({
                        "id": f"dshow:{v}",
                        "kind": "analog_capture",
                        "name": v,
                        "detail": f"DirectShow USB Coax / Capture ({v})",
                        "videoDevice": v,
                        "audioDevice": default_aud,
                        "alsaChoices": [{"alsaId": a, "name": a} for a in audios],
                        "supportedStandards": ["ANALOG_RF"],
                        "canAutoScan": True,
                    })
            except Exception:
                pass

        # Also query Windows PnP BDA/USB TV Tuners via PowerShell
        try:
            ps_cmd = (
                "Get-CimInstance Win32_PnPEntity | Where-Object { "
                "$_.Name -match 'TV|Tuner|BDA|Hauppauge|WinTV|AVerMedia|MyGica|ATSC|DVB|RTL283|Coax|Capture' -and $_.Status -eq 'OK' "
                "} | Select-Object Name,PNPDeviceID,Manufacturer | ConvertTo-Json -Compress"
            )
            ps_out = subprocess.check_output(
                ["powershell", "-NoProfile", "-Command", ps_cmd],
                stderr=subprocess.DEVNULL,
                timeout=6,
            ).decode("utf-8", errors="replace").strip()
            if ps_out:
                parsed = json.loads(ps_out)
                rows = parsed if isinstance(parsed, list) else ([parsed] if isinstance(parsed, dict) else [])
                existing_names = {d["name"].lower() for d in devices}
                for row in rows:
                    if not isinstance(row, dict):
                        continue
                    pname = str(row.get("Name") or "").strip()
                    pnp_id = str(row.get("PNPDeviceID") or "").strip()
                    if not pname or pname.lower() in existing_names:
                        continue
                    low = pname.lower()
                    is_bda = any(k in low for k in ("tuner", "bda", "atsc", "dvb", "wintv", "hauppauge", "mygica", "avermedia"))
                    if not is_bda:
                        continue
                    devices.append({
                        "id": f"winbda:{_channel_hash(pnp_id or pname)}",
                        "kind": "digital_bda",
                        "name": pname,
                        "detail": f"Windows BDA Tuner ({row.get('Manufacturer') or 'USB'})",
                        "pnpDeviceId": pnp_id,
                        "audioChoices": audio_choices,
                        "supportedStandards": ["ATSC", "QAM", "DVBT", "ANALOG_RF"],
                        "canAutoScan": bool(ffmpeg_bin),
                    })
        except Exception:
            pass

        return devices

    def scan_and_generate_m3u(
        self,
        device_id: str = "",
        standard: str = "ATSC",
        country: str = "US",
        base_url: str = "",
        filename: str = "",
        playlist_name: str = "",
        custom_freq_mhz: str = "",
        custom_channel_name: str = "",
        analog_video_device: str = "",
        analog_audio_device: str = "",
        tv_standard: str = "NTSC",
        scan_output_text: str = "",
        scan_output_format: str = "auto",
    ) -> Tuple[bool, dict]:
        """
        Scan plugged USB coaxial antenna from raw static/RF (or convert uploaded scan output)
        into a real `.m3u` playlist file usable by Linux and Windows LootStream hosts.
        """
        std = str(standard or "ATSC").strip().upper()
        cc = (str(country or "US").strip().upper() or "US")[:4]
        tools = self.get_tool_availability()
        detect_res = self.detect_usb_tuners()
        tuners = detect_res.get("tuners") or []
        selected_tuner = next((t for t in tuners if t.get("id") == device_id), None)
        if not selected_tuner and tuners:
            if std == "ANALOG_RF":
                selected_tuner = next((t for t in tuners if t.get("kind") == "analog_capture"), tuners[0])
            else:
                selected_tuner = next((t for t in tuners if t.get("kind") in ("digital_dvb", "digital_bda")), tuners[0])

        logs: List[str] = []
        channels: List[dict] = []
        pl_dir = self._playlists_dir()
        target_m3u_name = _safe_filename_m3u(filename or playlist_name or f"usb_antenna_{std.lower()}")
        pl_id = _channel_hash(f"{target_m3u_name}|{time.time()}")
        m3u_path = pl_dir / target_m3u_name
        conf_path = pl_dir / f"{m3u_path.stem}.channels.conf"

        # Path A: Convert uploaded/pasted w_scan / dvbv5 / channels.conf output directly to .m3u
        if scan_output_text and scan_output_text.strip():
            adapter_num = int((selected_tuner or {}).get("adapter") or 0)
            frontend_num = int((selected_tuner or {}).get("frontend") or 0)
            channels = self._parse_any_scan_text(
                raw_text=scan_output_text,
                fmt=scan_output_format,
                adapter=adapter_num,
                frontend=frontend_num,
                standard=std,
            )
            if not channels:
                return False, {
                    "ok": False,
                    "error": "Could not parse any channels from the provided scan output (supports dvbv5 INI, w_scan channels.conf, and VLC XSPF).",
                }
            try:
                conf_path.write_text(scan_output_text.strip() + "\n", encoding="utf-8")
            except OSError:
                pass
            for ch in channels:
                ch["confId"] = conf_path.name
                ch["deviceId"] = (selected_tuner or {}).get("id") or f"dvb:{adapter_num}:{frontend_num}"
            logs.append(f"Converted {len(channels)} scanned channels from tuner scan table -> {target_m3u_name}")

        # Path B: Analog Coax / RF Demodulator / Composite USB Capture Stick
        elif std == "ANALOG_RF":
            vdev = str(analog_video_device or (selected_tuner or {}).get("videoDevice") or "").strip()
            adev = str(analog_audio_device or (selected_tuner or {}).get("audioDevice") or "").strip()
            if not vdev:
                return False, {
                    "ok": False,
                    "error": "No USB analog video/coax capture device detected or specified.",
                    "tuners": tuners,
                }
            probe_ok, probe_msg = self._probe_analog_capture_signal(vdev, adev, tv_standard, tools)
            logs.append(probe_msg)
            ch_label = str(custom_channel_name or "").strip() or f"Coax Analog ({os.path.basename(vdev)})"
            ch_num = re.sub(r"[^0-9.]", "", custom_freq_mhz or "") or "3"
            channels = [{
                "id": _channel_hash(f"analog|{vdev}|{adev}|{ch_label}"),
                "channelNumber": ch_num,
                "name": ch_label,
                "mode": "analog",
                "deviceId": (selected_tuner or {}).get("id") or vdev,
                "videoDevice": vdev,
                "audioDevice": adev,
                "tvStandard": str(tv_standard or "NTSC").upper(),
                "deliverySystem": "ANALOG_RF",
                "groupTitle": "USB Coax Analog",
            }]
            if not probe_ok:
                logs.append("Saved .m3u channel entry despite idle/static probe (signal starts when tuner/RF box outputs video).")

        # Path C: Wideband FM Coax Radio via RTL-SDR (rtl_fm)
        elif std == "FM_RADIO":
            freq_txt = str(custom_freq_mhz or "").strip()
            if not freq_txt:
                return False, {"ok": False, "error": "Enter a frequency in MHz (e.g. 98.1) to tune FM coax radio."}
            if not re.match(r"^\d+(?:\.\d+)?$", freq_txt):
                return False, {"ok": False, "error": "Invalid FM frequency MHz value."}
            ch_label = str(custom_channel_name or "").strip() or f"{freq_txt} FM Coax"
            channels = [{
                "id": _channel_hash(f"rtl_fm|{freq_txt}"),
                "channelNumber": freq_txt,
                "name": ch_label,
                "mode": "rtl_fm",
                "deviceId": (selected_tuner or {}).get("id") or "rtlsdr:0",
                "frequencyHz": f"{freq_txt}M",
                "modulation": "wbfm",
                "deliverySystem": "FM_RADIO",
                "groupTitle": "USB Coax Radio",
            }]
            logs.append(f"Created RTL-SDR coax FM entry at {freq_txt} MHz.")

        # Path D: Real Digital OTA/Cable RF Frequency Scan (w_scan2 / w_scan / dvbv5-scan)
        else:
            if not selected_tuner or selected_tuner.get("kind") not in ("digital_dvb", "digital_bda"):
                msg = (
                    "No USB coaxial digital tuner detected on this host. "
                    "Plug in an ATSC / DVB-T2 / ClearQAM USB stick, or switch standard to Analog Coax Capture "
                    "or convert an existing channels.conf scan file."
                )
                return False, {"ok": False, "error": msg, "tuners": tuners, "tools": tools}

            if os.name == "nt":
                return False, {
                    "ok": False,
                    "error": (
                        f"Detected Windows tuner '{selected_tuner.get('name')}'. "
                        "Windows BDA raw RF blind-scan requires exporting channels.conf/scan output or selecting "
                        "Analog/DirectShow Capture mode on Windows."
                    ),
                    "tuners": tuners,
                }

            adapter_num = int(selected_tuner.get("adapter") or 0)
            frontend_num = int(selected_tuner.get("frontend") or 0)
            ok_scan, scanned_channels, raw_conf_txt, scan_logs = self._run_linux_digital_scan(
                adapter=adapter_num,
                frontend=frontend_num,
                standard=std,
                country=cc,
                tools=tools,
                work_dir=pl_dir,
                custom_freq_mhz=custom_freq_mhz,
                custom_channel_name=custom_channel_name,
            )
            logs.extend(scan_logs)
            if raw_conf_txt.strip():
                try:
                    conf_path.write_text(raw_conf_txt, encoding="utf-8")
                except OSError:
                    pass
            if not ok_scan or not scanned_channels:
                with self.lock:
                    self.last_scan_log = "\n".join(logs)
                    self.last_scan_at_ms = int(time.time() * 1000)
                    self.last_scan_status = "no_lock"
                    self.last_error = logs[-1] if logs else "No channels locked during coax RF scan."
                return False, {
                    "ok": False,
                    "error": self.last_error,
                    "scanLog": self.last_scan_log,
                    "tuners": tuners,
                    "channels": [],
                }
            for ch in scanned_channels:
                ch["confId"] = conf_path.name
                ch["deviceId"] = selected_tuner.get("id")
            channels = scanned_channels

        m3u_title = str(playlist_name or m3u_path.stem.replace("_", " ").title()).strip()
        m3u_content = build_m3u_playlist_text(channels=channels, base_url=base_url, playlist_title=m3u_title)
        m3u_path.write_text(m3u_content, encoding="utf-8")

        meta_record = {
            "id": pl_id,
            "name": m3u_title,
            "fileName": target_m3u_name,
            "m3uPath": str(m3u_path),
            "confPath": str(conf_path) if conf_path.is_file() else "",
            "standard": std,
            "country": cc,
            "deviceId": (selected_tuner or {}).get("id") or "",
            "deviceName": (selected_tuner or {}).get("name") or "USB Coax Tuner",
            "channelCount": len(channels),
            "channels": channels,
            "downloadUrl": f"/api/dvr/usb-tuner/playlist.m3u?id={pl_id}",
            "createdAtMs": int(time.time() * 1000),
        }
        with self.lock:
            self.generated_playlists = [p for p in self.generated_playlists if p.get("fileName") != target_m3u_name]
            self.generated_playlists.insert(0, meta_record)
            self.generated_playlists = self.generated_playlists[:25]
            self.last_scan_log = "\n".join(logs)
            self.last_scan_at_ms = int(time.time() * 1000)
            self.last_scan_status = "completed"
            self.last_error = ""
        if self.save_callback:
            self.save_callback()
        self._log(f"USB Coax scan generated {target_m3u_name} ({len(channels)} channels)")

        return True, {
            "ok": True,
            "playlist": meta_record,
            "m3uPath": str(m3u_path),
            "m3uContent": m3u_content,
            "downloadUrl": meta_record["downloadUrl"],
            "channels": channels,
            "channelCount": len(channels),
            "scanLog": self.last_scan_log,
        }

    def _parse_any_scan_text(
        self,
        raw_text: str,
        fmt: str = "auto",
        adapter: int = 0,
        frontend: int = 0,
        standard: str = "ATSC",
    ) -> List[dict]:
        txt = str(raw_text or "").strip()
        if not txt:
            return []
        f_low = str(fmt or "auto").strip().lower()
        if f_low == "xspf" or (f_low == "auto" and "<track" in txt.lower() and "<?xml" in txt.lower()):
            res = parse_xspf_channels_text(txt, adapter=adapter, frontend=frontend, standard=standard)
            if res:
                return res
        if f_low == "dvbv5" or (f_low == "auto" and re.search(r"^\s*\[.+\]\s*$", txt, re.M) and "FREQUENCY" in txt.upper()):
            res = parse_dvbv5_channels_text(txt, adapter=adapter, frontend=frontend)
            if res:
                return res
        return parse_zap_channels_conf(txt, adapter=adapter, frontend=frontend, standard=standard)

    def _probe_analog_capture_signal(self, vdev: str, adev: str, tv_std: str, tools: dict) -> Tuple[bool, str]:
        if os.name != "nt" and tools.get("v4l2Ctl") and os.path.exists(vdev):
            try:
                if tv_std.upper() in ("NTSC", "PAL", "SECAM"):
                    subprocess.run(
                        [tools["v4l2Ctl"], "-d", vdev, "--set-standard", tv_std.lower()],
                        stdout=subprocess.DEVNULL,
                        stderr=subprocess.DEVNULL,
                        timeout=3,
                    )
                info = subprocess.check_output(
                    [tools["v4l2Ctl"], "-d", vdev, "--all"],
                    stderr=subprocess.STDOUT,
                    timeout=3,
                ).decode("utf-8", errors="replace")
                m_sig = re.search(r"(Signal\s+detected\s*:\s*\S+|Card\s+type\s*:\s*[^\n]+)", info, re.I)
                if m_sig:
                    return True, f"V4L2 probe on {vdev}: {m_sig.group(1).strip()}"
                return True, f"V4L2 capture node {vdev} ready."
            except Exception as exc:
                return False, f"V4L2 probe warning on {vdev}: {exc}"

        ffmpeg_bin = tools.get("ffmpeg") or ""
        if ffmpeg_bin:
            fmt = "dshow" if os.name == "nt" else "v4l2"
            inp = f"video={vdev}" if os.name == "nt" else vdev
            try:
                proc = subprocess.run(
                    [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-f", fmt, "-i", inp, "-t", "1", "-f", "null", "-"],
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    text=True,
                    timeout=6,
                )
                if proc.returncode == 0:
                    return True, f"Capture stream locked cleanly on {vdev} ({fmt})."
                return False, f"Capture probe output ({vdev}): {(proc.stderr or '')[:180]}"
            except Exception as exc:
                return False, f"Capture probe warning ({vdev}): {exc}"
        return True, f"Configured analog coax capture node {vdev} (FFmpeg not installed to pre-probe)."

    def _run_linux_digital_scan(
        self,
        adapter: int,
        frontend: int,
        standard: str,
        country: str,
        tools: dict,
        work_dir: Path,
        custom_freq_mhz: str = "",
        custom_channel_name: str = "",
    ) -> Tuple[bool, List[dict], str, List[str]]:
        logs: List[str] = []
        scanner_w2 = tools.get("w_scan2") or tools.get("w_scan") or ""
        scanner_dvbv5 = tools.get("dvbv5Scan") or ""

        # If manual frequency lock was requested with dvbv5-scan
        if custom_freq_mhz.strip() and scanner_dvbv5:
            try:
                freq_hz = int(float(custom_freq_mhz.strip()) * 1_000_000)
                init_file = work_dir / f"manual_{adapter}_{freq_hz}.init"
                out_conf = work_dir / f"manual_{adapter}_{freq_hz}.conf"
                mod = "QAM/256" if standard in ("QAM", "DVBC") else ("QAM/64" if standard == "DVBT" else "VSB/8")
                dsys = "ATSC" if standard == "ATSC" else ("DVBC/ANNEX_B" if standard == "QAM" else ("DVBT" if standard == "DVBT" else "ATSC"))
                init_file.write_text(
                    f"[{custom_channel_name.strip() or 'CH'}]\n\tDELIVERY_SYSTEM = {dsys}\n\tFREQUENCY = {freq_hz}\n\tMODULATION = {mod}\n",
                    encoding="utf-8",
                )
                proc = subprocess.run(
                    [scanner_dvbv5, "-a", str(adapter), "-f", str(frontend), "-o", str(out_conf), str(init_file)],
                    stdout=subprocess.PIPE,
                    stderr=subprocess.STDOUT,
                    text=True,
                    timeout=35,
                )
                logs.append(f"dvbv5-scan {freq_hz} Hz exited {proc.returncode}")
                if out_conf.is_file():
                    raw_txt = out_conf.read_text(encoding="utf-8", errors="ignore")
                    parsed = parse_dvbv5_channels_text(raw_txt, adapter=adapter, frontend=frontend)
                    if parsed:
                        return True, parsed, raw_txt, logs
            except Exception as exc:
                logs.append(f"Manual frequency scan failed: {exc}")

        if scanner_w2:
            f_flag = "a"
            if standard in ("QAM", "DVBC"):
                f_flag = "c"
            elif standard == "DVBT":
                f_flag = "t"
            cmd = [scanner_w2, f"-f{f_flag}", "-a", str(adapter), "-c", country, "-X"]
            logs.append(f"Running {' '.join(cmd)} (scanning coax RF spectrum...)")
            try:
                proc = subprocess.run(
                    cmd,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    text=True,
                    timeout=180,
                )
                raw_out = (proc.stdout or "").strip()
                err_tail = "\n".join((proc.stderr or "").splitlines()[-12:])
                if err_tail:
                    logs.append(err_tail)
                parsed = parse_zap_channels_conf(raw_out, adapter=adapter, frontend=frontend, standard=standard)
                if parsed:
                    return True, parsed, raw_out + "\n", logs
                logs.append("w_scan finished with 0 locked stations (check coax antenna connection/orientation).")
            except subprocess.TimeoutExpired:
                logs.append("w_scan timed out after 180s.")
            except Exception as exc:
                logs.append(f"w_scan error: {exc}")

        if scanner_dvbv5 and standard == "ATSC":
            try:
                init_table = "/usr/share/dvb/atsc/us-ATSC-center-frequencies-8VSB"
                if not os.path.isfile(init_table):
                    init_table = _create_initial_atsc_dvbv5_file(str(work_dir / "us_atsc_initial.txt"))
                out_conf = work_dir / f"dvbv5_scan_{adapter}.conf"
                cmd = [scanner_dvbv5, "-a", str(adapter), "-f", str(frontend), "-o", str(out_conf), init_table]
                logs.append(f"Running {' '.join(cmd)}")
                proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=180)
                if out_conf.is_file():
                    raw_txt = out_conf.read_text(encoding="utf-8", errors="ignore")
                    parsed = parse_dvbv5_channels_text(raw_txt, adapter=adapter, frontend=frontend)
                    if parsed:
                        return True, parsed, raw_txt, logs
                logs.append(f"dvbv5-scan finished (rc={proc.returncode}) with 0 locked channels.")
            except Exception as exc:
                logs.append(f"dvbv5-scan error: {exc}")

        if not scanner_w2 and not scanner_dvbv5:
            logs.append("Install w_scan2 or dvb-tools (dvbv5-scan) on Linux to scan OTA digital RF frequencies, or paste/upload a channels.conf file.")
        return False, [], "", logs

    def get_playlist_text(self, playlist_id: str = "", base_url: str = "") -> Tuple[Optional[str], Optional[str]]:
        with self.lock:
            target = None
            if playlist_id:
                target = next((p for p in self.generated_playlists if p.get("id") == playlist_id), None)
            elif self.generated_playlists:
                target = self.generated_playlists[0]
        if not target:
            return None, None
        m3u_path = str(target.get("m3uPath") or "")
        fname = str(target.get("fileName") or "usb_coax_antenna.m3u")
        channels = target.get("channels") or []
        if base_url:
            return build_m3u_playlist_text(channels, base_url=base_url, playlist_title=target.get("name") or fname), fname
        if m3u_path and os.path.isfile(m3u_path):
            try:
                return Path(m3u_path).read_text(encoding="utf-8", errors="replace"), fname
            except OSError:
                pass
        return build_m3u_playlist_text(channels, base_url="", playlist_title=target.get("name") or fname), fname

    def get_state_payload(self) -> dict:
        with self.lock:
            playlists = list(self.generated_playlists)
            tuners = list(self.detected_tuners)
            last_log = self.last_scan_log
            last_at = self.last_scan_at_ms
            last_status = self.last_scan_status
            last_err = self.last_error
        return {
            "tuners": tuners,
            "playlists": playlists,
            "standards": list(SUPPORTED_STANDARDS),
            "tools": self.get_tool_availability(),
            "lastScanLog": last_log,
            "lastScanAtMs": last_at,
            "lastScanStatus": last_status,
            "lastError": last_err,
        }

    def serve_tuner_stream(self, handler, query: dict, store_begin_cb=None, store_end_cb=None) -> None:
        """
        Stream live video/audio from physical USB coaxial tuner or capture stick over HTTP.
        query keys: mode (dvb|analog|rtl_fm), adapter, frontend, channel, conf, video, audio, tvstd, format (ts|mp4)
        """
        mode = ((query.get("mode") or ["dvb"])[0] or "dvb").strip().lower()
        out_fmt = ((query.get("format") or ["ts"])[0] or "ts").strip().lower()
        tools = self.get_tool_availability()
        ffmpeg_bin = tools.get("ffmpeg") or ""

        if store_begin_cb:
            store_begin_cb()
        zap_proc = None
        main_proc = None
        try:
            if mode == "analog":
                if not ffmpeg_bin:
                    handler.send_response(500)
                    handler.end_headers()
                    return
                vdev = ((query.get("video") or [""])[0] or "").strip()
                adev = ((query.get("audio") or [""])[0] or "").strip()
                if not vdev:
                    handler.send_response(400)
                    handler.end_headers()
                    return
                if os.name == "nt":
                    inp_spec = f"video={vdev}" + (f":audio={adev}" if adev else "")
                    in_args = [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-f", "dshow", "-rtbufsize", "64M", "-i", inp_spec]
                else:
                    in_args = [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-f", "v4l2", "-i", vdev]
                    if adev:
                        in_args += ["-f", "alsa", "-i", adev]
                mux = (
                    ["-f", "mp4", "-movflags", "frag_keyframe+empty_moov+default_base_moof", "pipe:1"]
                    if out_fmt == "mp4"
                    else ["-f", "mpegts", "pipe:1"]
                )
                enc = [
                    "-c:v", "libx264", "-preset", "veryfast", "-tune", "zerolatency",
                    "-pix_fmt", "yuv420p", "-b:v", "4500k",
                    "-c:a", "aac", "-ac", "2", "-b:a", "160k",
                ]
                main_proc = subprocess.Popen(in_args + enc + mux, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, bufsize=65536)
                ctype = "video/mp4" if out_fmt == "mp4" else "video/mp2t"
            elif mode == "rtl_fm":
                rtl_bin = tools.get("rtlFm") or ""
                if not rtl_bin or not ffmpeg_bin:
                    handler.send_response(500)
                    handler.end_headers()
                    return
                freq = ((query.get("freq") or ["98.1M"])[0] or "98.1M").strip()
                mod = ((query.get("mod") or ["wbfm"])[0] or "wbfm").strip()
                zap_proc = subprocess.Popen(
                    [rtl_bin, "-f", freq, "-M", mod, "-s", "170000", "-r", "48000", "-A", "fast", "-l", "0", "-"],
                    stdout=subprocess.PIPE,
                    stderr=subprocess.DEVNULL,
                )
                main_proc = subprocess.Popen(
                    [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-f", "s16le", "-ar", "48000", "-ac", "1", "-i", "pipe:0", "-c:a", "aac", "-b:a", "128k", "-f", "adts", "pipe:1"],
                    stdin=zap_proc.stdout,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.DEVNULL,
                    bufsize=32768,
                )
                ctype = "audio/aac"
            else:
                # Digital DVB / ATSC / QAM hardware tuning
                adapter = int(((query.get("adapter") or ["0"])[0] or "0"))
                frontend = int(((query.get("frontend") or ["0"])[0] or "0"))
                ch_name = ((query.get("channel") or [""])[0] or "").strip()
                conf_name = ((query.get("conf") or [""])[0] or "").strip()
                conf_file = self._playlists_dir() / os.path.basename(conf_name) if conf_name else None
                dvbv5_zap = tools.get("dvbv5Zap") or ""
                azap = tools.get("azap") or ""
                tzap = tools.get("tzap") or ""

                if not ch_name or not conf_file or not conf_file.is_file():
                    handler.send_response(404)
                    handler.end_headers()
                    return

                if dvbv5_zap:
                    zap_cmd = [dvbv5_zap, "-a", str(adapter), "-f", str(frontend), "-c", str(conf_file), "-r", "-P", "-o", "-", ch_name]
                    zap_proc = subprocess.Popen(zap_cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, bufsize=65536)
                    if out_fmt == "mp4" and ffmpeg_bin:
                        main_proc = subprocess.Popen(
                            [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-i", "pipe:0", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-f", "mp4", "-movflags", "frag_keyframe+empty_moov+default_base_moof", "pipe:1"],
                            stdin=zap_proc.stdout,
                            stdout=subprocess.PIPE,
                            stderr=subprocess.DEVNULL,
                            bufsize=65536,
                        )
                        ctype = "video/mp4"
                    else:
                        main_proc = zap_proc
                        ctype = "video/mp2t"
                elif azap or tzap:
                    zbin = azap or tzap
                    zap_proc = subprocess.Popen([zbin, "-a", str(adapter), "-f", str(frontend), "-c", str(conf_file), "-r", ch_name], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    time.sleep(0.6)
                    dvr_node = f"/dev/dvb/adapter{adapter}/dvr0"
                    if not os.path.exists(dvr_node):
                        handler.send_response(503)
                        handler.end_headers()
                        return
                    if out_fmt == "mp4" and ffmpeg_bin:
                        main_proc = subprocess.Popen(
                            [ffmpeg_bin, "-hide_banner", "-loglevel", "error", "-i", dvr_node, "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-f", "mp4", "-movflags", "frag_keyframe+empty_moov+default_base_moof", "pipe:1"],
                            stdout=subprocess.PIPE,
                            stderr=subprocess.DEVNULL,
                            bufsize=65536,
                        )
                        ctype = "video/mp4"
                    else:
                        # Direct read from /dev/dvb/adapterX/dvr0
                        with open(dvr_node, "rb") as dvr_f:
                            first = dvr_f.read(32768)
                            if not first:
                                handler.send_response(503)
                                handler.end_headers()
                                return
                            handler.send_response(200)
                            handler.send_header("Content-Type", "video/mp2t")
                            handler.send_header("Access-Control-Allow-Origin", "*")
                            handler.send_header("Cache-Control", "no-store")
                            handler.send_header("Connection", "close")
                            handler.end_headers()
                            handler.wfile.write(first)
                            while True:
                                chunk = dvr_f.read(65536)
                                if not chunk:
                                    break
                                handler.wfile.write(chunk)
                        return
                else:
                    handler.send_response(501)
                    handler.end_headers()
                    return

            first = main_proc.stdout.read(16384) if (main_proc and main_proc.stdout) else b""
            if not first:
                handler.send_response(503)
                handler.end_headers()
                return
            handler.send_response(200)
            handler.send_header("Content-Type", ctype)
            handler.send_header("Access-Control-Allow-Origin", "*")
            handler.send_header("Cache-Control", "no-store")
            handler.send_header("Connection", "close")
            handler.end_headers()
            handler.wfile.write(first)
            while True:
                chunk = main_proc.stdout.read(65536)
                if not chunk:
                    break
                handler.wfile.write(chunk)
        except (BrokenPipeError, ConnectionResetError, OSError):
            pass
        finally:
            for p in (main_proc, zap_proc):
                if p is not None and p.poll() is None:
                    try:
                        p.terminate()
                        p.wait(timeout=1.5)
                    except Exception:
                        try:
                            p.kill()
                        except Exception:
                            pass
            if store_end_cb:
                store_end_cb()
