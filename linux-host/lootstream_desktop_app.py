#!/usr/bin/env python3
"""
LootStream Linux Native Desktop Application

Runs LootStream as a genuine standalone Linux desktop application window:
  1. Primary: Native GTK3 + WebKit2GTK embedded desktop app window (with app icon,
     WM_CLASS, local media playback, zero browser chrome/URL bar, and clean
     shutdown on window close).
  2. Fallback: Native Tkinter cyber desktop app window (`LootStreamTkApp`) with
     built-in Canvas QR code renderer, 6-digit Easy Login, Movies/TV/Music
     browsing, Search, Favorites/Watched toggles, Folder/PIN settings, and native
     desktop media playback (mpv / vlc / celluloid / ffplay / xdg-open).
"""

import math
import os
import shutil
import subprocess
import threading
import time
from pathlib import Path
from typing import Callable, Dict, List, Optional, Tuple


# ---------------------------------------------------------------------------
# Pure-Python QR Encoder (Versions 1..9, Byte Mode, ECC Level M)
# Used by the native Tkinter desktop UI so zero external QR deps are needed.
# ---------------------------------------------------------------------------
_QR_SPECS_M = [
    None,
    (21, 16, 10, 1, 16, 0, 0, ()),
    (25, 28, 16, 1, 28, 0, 0, (6, 18)),
    (29, 44, 26, 1, 44, 0, 0, (6, 22)),
    (33, 64, 18, 2, 32, 0, 0, (6, 26)),
    (37, 86, 24, 2, 43, 0, 0, (6, 30)),
    (41, 108, 16, 4, 27, 0, 0, (6, 34)),
    (45, 124, 18, 4, 31, 0, 0, (6, 22, 38)),
    (49, 154, 22, 2, 38, 2, 39, (6, 24, 42)),
    (53, 182, 22, 3, 36, 2, 37, (6, 26, 46)),
]

_GF_EXP = [0] * 512
_GF_LOG = [0] * 256
_x = 1
for _i in range(255):
    _GF_EXP[_i] = _x
    _GF_LOG[_x] = _i
    _x <<= 1
    if _x & 0x100:
        _x ^= 0x11D
for _i in range(255, 512):
    _GF_EXP[_i] = _GF_EXP[_i - 255]


def _gf_mul(a: int, b: int) -> int:
    if a == 0 or b == 0:
        return 0
    return _GF_EXP[_GF_LOG[a] + _GF_LOG[b]]


def _rs_remainder(data: List[int], ecc_len: int) -> List[int]:
    poly = [1]
    for i in range(ecc_len):
        nxt = [0] * (len(poly) + 1)
        factor = _GF_EXP[i]
        for j, c in enumerate(poly):
            nxt[j] ^= c
            nxt[j + 1] ^= _gf_mul(c, factor)
        poly = nxt
    res = list(data) + [0] * ecc_len
    for i in range(len(data)):
        coef = res[i]
        if coef != 0:
            for j, g in enumerate(poly):
                res[i + j] ^= _gf_mul(g, coef)
    return res[len(data) :]


def build_qr_matrix(text: str) -> List[List[bool]]:
    raw = (text or "").encode("utf-8")
    ver = 1
    while ver < len(_QR_SPECS_M) and len(raw) + 2 > _QR_SPECS_M[ver][1]:
        ver += 1
    if ver >= len(_QR_SPECS_M):
        ver = len(_QR_SPECS_M) - 1
    n, data_cw_count, ecc_per_block, g1_blocks, g1_data, g2_blocks, g2_data, align = _QR_SPECS_M[ver]
    payload = raw[: max(0, data_cw_count - 2)]

    bits: List[int] = []

    def push_bits(val: int, length: int) -> None:
        for shift in range(length - 1, -1, -1):
            bits.append((val >> shift) & 1)

    push_bits(0x4, 4)
    push_bits(len(payload), 8)
    for b in payload:
        push_bits(b, 8)
    cap_bits = data_cw_count * 8
    push_bits(0, min(4, cap_bits - len(bits)))
    while len(bits) % 8 != 0:
        bits.append(0)

    data_cw: List[int] = []
    for i in range(0, len(bits), 8):
        v = 0
        for j in range(8):
            v = (v << 1) | bits[i + j]
        data_cw.append(v)

    pads = (0xEC, 0x11)
    pi = 0
    while len(data_cw) < data_cw_count:
        data_cw.append(pads[pi % 2])
        pi += 1

    blocks: List[List[int]] = []
    ecc_blocks: List[List[int]] = []
    offset = 0
    for _ in range(g1_blocks):
        sl = data_cw[offset : offset + g1_data]
        offset += g1_data
        blocks.append(sl)
        ecc_blocks.append(_rs_remainder(sl, ecc_per_block))
    for _ in range(g2_blocks):
        sl = data_cw[offset : offset + g2_data]
        offset += g2_data
        blocks.append(sl)
        ecc_blocks.append(_rs_remainder(sl, ecc_per_block))

    interleaved: List[int] = []
    max_data_len = max(g1_data, g2_data)
    for i in range(max_data_len):
        for blk in blocks:
            if i < len(blk):
                interleaved.append(blk[i])
    for i in range(ecc_per_block):
        for ecc_blk in ecc_blocks:
            if i < len(ecc_blk):
                interleaved.append(ecc_blk[i])

    mod = [[False] * n for _ in range(n)]
    is_func = [[False] * n for _ in range(n)]

    def set_fn(r: int, c: int, val: bool) -> None:
        if 0 <= r < n and 0 <= c < n:
            mod[r][c] = val
            is_func[r][c] = True

    def draw_finder(top: int, left: int) -> None:
        for dr in range(-1, 8):
            for dc in range(-1, 8):
                r, c = top + dr, left + dc
                if 0 <= r < n and 0 <= c < n:
                    on = (
                        0 <= dr <= 6
                        and 0 <= dc <= 6
                        and (dr in (0, 6) or dc in (0, 6) or (2 <= dr <= 4 and 2 <= dc <= 4))
                    )
                    set_fn(r, c, on)

    draw_finder(0, 0)
    draw_finder(0, n - 7)
    draw_finder(n - 7, 0)

    for i in range(8, n - 8):
        set_fn(6, i, i % 2 == 0)
        set_fn(i, 6, i % 2 == 0)

    for r0 in align:
        for c0 in align:
            if is_func[r0][c0]:
                continue
            for dr in range(-2, 3):
                for dc in range(-2, 3):
                    set_fn(r0 + dr, c0 + dc, max(abs(dr), abs(dc)) != 1)

    for i in range(9):
        if i != 6:
            is_func[8][i] = True
            is_func[i][8] = True
    for i in range(8):
        is_func[8][n - 1 - i] = True
        is_func[n - 1 - i][8] = True
    set_fn(n - 8, 8, True)

    if ver >= 7:
        rem = ver
        for _ in range(12):
            rem = (rem << 1) ^ ((rem >> 11) * 0x1F25)
        ver_bits = (ver << 12) | rem
        for i in range(18):
            bit = ((ver_bits >> i) & 1) == 1
            a = i // 3
            b = (n - 11) + (i % 3)
            set_fn(a, b, bit)
            set_fn(b, a, bit)

    code_bits: List[bool] = []
    for cw in interleaved:
        for b in range(7, -1, -1):
            code_bits.append(((cw >> b) & 1) == 1)

    bit_idx = 0
    right = n - 1
    while right >= 1:
        if right == 6:
            right = 5
        for vert in range(n):
            for j in range(2):
                c = right - j
                upward = ((right + 1) & 2) == 0
                r = n - 1 - vert if upward else vert
                if not is_func[r][c] and bit_idx < len(code_bits):
                    mod[r][c] = code_bits[bit_idx]
                    bit_idx += 1
        right -= 2

    def mask_match(mask_id: int, r: int, c: int) -> bool:
        if mask_id == 0:
            return (r + c) % 2 == 0
        if mask_id == 1:
            return r % 2 == 0
        if mask_id == 2:
            return c % 3 == 0
        if mask_id == 3:
            return (r + c) % 3 == 0
        if mask_id == 4:
            return ((r // 2) + (c // 3)) % 2 == 0
        if mask_id == 5:
            return ((r * c) % 2) + ((r * c) % 3) == 0
        if mask_id == 6:
            return (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
        return (((r + c) % 2) + ((r * c) % 3)) % 2 == 0

    def apply_mask_and_format(mask_id: int) -> List[List[bool]]:
        m = [[False] * n for _ in range(n)]
        for r in range(n):
            for c in range(n):
                v = mod[r][c]
                if not is_func[r][c] and mask_match(mask_id, r, c):
                    v = not v
                m[r][c] = v
        rem = mask_id
        for _ in range(10):
            rem = (rem << 1) ^ ((rem >> 9) * 0x537)
        fmt = ((mask_id << 10) | rem) ^ 0x5412
        for i in range(6):
            m[8][i] = ((fmt >> (14 - i)) & 1) == 1
        m[8][7] = ((fmt >> 8) & 1) == 1
        m[8][8] = ((fmt >> 7) & 1) == 1
        m[7][8] = ((fmt >> 6) & 1) == 1
        for i in range(6):
            m[i][8] = ((fmt >> i) & 1) == 1
        for i in range(8):
            m[8][n - 1 - i] = ((fmt >> i) & 1) == 1
        for i in range(8, 15):
            m[n - 15 + i][8] = ((fmt >> i) & 1) == 1
        return m

    def score_penalty(m: List[List[bool]]) -> int:
        pen = 0
        for r in range(n):
            run = 1
            for c in range(1, n):
                if m[r][c] == m[r][c - 1]:
                    run += 1
                else:
                    if run >= 5:
                        pen += run - 2
                    run = 1
            if run >= 5:
                pen += run - 2
        for c in range(n):
            run = 1
            for r in range(1, n):
                if m[r][c] == m[r - 1][c]:
                    run += 1
                else:
                    if run >= 5:
                        pen += run - 2
                    run = 1
            if run >= 5:
                pen += run - 2
        for r in range(n - 1):
            for c in range(n - 1):
                if m[r][c] == m[r][c + 1] == m[r + 1][c] == m[r + 1][c + 1]:
                    pen += 3
        return pen

    best = apply_mask_and_format(0)
    best_pen = score_penalty(best)
    for mid in range(1, 8):
        cand = apply_mask_and_format(mid)
        pen = score_penalty(cand)
        if pen < best_pen:
            best_pen = pen
            best = cand
    return best


def _find_icon_path() -> Optional[str]:
    here = Path(__file__).resolve().parent
    candidates = [
        here / "lootstream-host.png",
        here / "lootstream-host.svg",
        Path("/usr/share/icons/hicolor/256x256/apps/lootstream-host.png"),
        Path("/usr/share/icons/hicolor/scalable/apps/lootstream-host.svg"),
        Path.home() / ".local/share/icons/hicolor/256x256/apps/lootstream-host.png",
        Path.home() / ".local/share/icons/hicolor/scalable/apps/lootstream-host.svg",
    ]
    for p in candidates:
        if p.is_file():
            return str(p)
    return None


def _find_png_icon_path() -> Optional[str]:
    here = Path(__file__).resolve().parent
    candidates = [
        here / "lootstream-host.png",
        Path("/usr/share/icons/hicolor/256x256/apps/lootstream-host.png"),
        Path.home() / ".local/share/icons/hicolor/256x256/apps/lootstream-host.png",
    ]
    for p in candidates:
        if p.is_file():
            return str(p)
    return None


# ---------------------------------------------------------------------------
# Tier 1: Native GTK3 + WebKit2GTK Desktop App Window (Real Desktop App)
# ---------------------------------------------------------------------------
def _try_launch_gtk_webkit(url: str, app_title: str = "LootStream", store=None) -> Optional[bool]:
    try:
        import gi  # type: ignore

        gi.require_version("Gtk", "3.0")
        for wk_ver in ("4.1", "4.0"):
            try:
                gi.require_version("WebKit2", wk_ver)
                break
            except ValueError:
                continue
        else:
            return None

        from gi.repository import Gdk, GLib, Gtk, WebKit2  # type: ignore
    except Exception:
        return None

    GLib.set_prgname("lootstream-host")
    GLib.set_application_name(app_title)

    window = Gtk.Window(title=app_title)
    window.set_default_size(1280, 820)
    window.set_size_request(920, 620)
    window.set_position(Gtk.WindowPosition.CENTER)
    try:
        window.set_wmclass("lootstream-host", "LootStream")
    except Exception:
        pass

    icon_path = _find_icon_path()
    if icon_path:
        try:
            window.set_icon_from_file(icon_path)
        except Exception:
            pass

    bg_rgba = Gdk.RGBA()
    bg_rgba.parse("#080c15")
    try:
        window.override_background_color(Gtk.StateFlags.NORMAL, bg_rgba)
    except Exception:
        pass

    try:
        WebKit2.WebContext.get_default().set_tls_errors_policy(WebKit2.TLSErrorsPolicy.IGNORE)
    except Exception:
        pass

    webview = WebKit2.WebView()
    try:
        webview.get_context().set_tls_errors_policy(WebKit2.TLSErrorsPolicy.IGNORE)
    except Exception:
        pass
    try:
        webview.set_background_color(bg_rgba)
    except Exception:
        pass

    settings = webview.get_settings()
    try:
        settings.set_enable_developer_extras(False)
        settings.set_javascript_can_access_clipboard(True)
        settings.set_enable_media_stream(True)
        settings.set_enable_webaudio(True)
        settings.set_enable_smooth_scrolling(True)
        settings.set_media_playback_requires_user_gesture(False)
        settings.set_user_agent("LootStreamDesktopApp/1.1 Linux")
    except Exception:
        pass

    # Disable browser context menu so it behaves strictly as a native desktop app
    webview.connect("context-menu", lambda *args: True)

    def on_decide_policy(view, decision, decision_type):
        if decision_type == WebKit2.PolicyDecisionType.NEW_WINDOW_ACTION:
            decision.ignore()
            return True
        return False

    webview.connect("decide-policy", on_decide_policy)
    webview.load_uri(url)

    window.add(webview)
    if store is not None:
        store._close_window_callback = lambda: GLib.idle_add(window.destroy)
    window.connect("destroy", lambda *_: Gtk.main_quit())
    window.show_all()
    Gtk.main()
    return True


def _try_launch_pywebview(url: str, app_title: str = "LootStream") -> Optional[bool]:
    try:
        import webview  # type: ignore
    except Exception:
        return None

    try:
        webview.create_window(
            app_title,
            url,
            width=1280,
            height=820,
            min_size=(920, 620),
            background_color="#080c15",
        )
        webview.start()
        return True
    except Exception:
        return None


# ---------------------------------------------------------------------------
# Tier 2: Native Tkinter Cyber Desktop App (Fallback if WebKit2 unavailable)
# ---------------------------------------------------------------------------
def _format_bytes(num_bytes: int) -> str:
    if not num_bytes or num_bytes <= 0:
        return ""
    units = ("B", "KB", "MB", "GB", "TB")
    val = float(num_bytes)
    idx = 0
    while val >= 1024.0 and idx < len(units) - 1:
        val /= 1024.0
        idx += 1
    return f"{val:.1f} {units[idx]}" if idx >= 2 else f"{int(val)} {units[idx]}"


def _format_ms(ms: int) -> str:
    if not ms or ms <= 0:
        return "--:--"
    total_sec = int(ms // 1000)
    h = total_sec // 3600
    m = (total_sec % 3600) // 60
    s = total_sec % 60
    if h > 0:
        return f"{h}:{m:02d}:{s:02d}"
    return f"{m}:{s:02d}"


def _launch_native_media_player(file_path: str) -> Tuple[Optional[subprocess.Popen], str]:
    """Play local media in an external native Linux media player window (never a browser)."""
    if not file_path or not os.path.isfile(file_path):
        return None, "File not found"
    for candidate, args in (
        ("mpv", ["--force-window=yes", "--keep-open=no"]),
        ("vlc", ["--play-and-exit"]),
        ("celluloid", []),
        ("totem", []),
        ("ffplay", ["-autoexit", "-window_title", f"LootStream — {os.path.basename(file_path)}"]),
        ("xdg-open", []),
    ):
        exe = shutil.which(candidate)
        if exe:
            try:
                proc = subprocess.Popen(
                    [exe, *args, file_path],
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                )
                return proc, candidate
            except Exception:
                continue
    return None, "No Linux desktop media player found (install mpv or vlc)"


def _try_launch_tk_desktop_app(store, lan_urls: List[str]) -> Optional[bool]:
    try:
        import tkinter as tk
        from tkinter import filedialog, messagebox
    except Exception:
        return None

    from lootstream_linux_host import ensure_self_signed_tls_cert, save_private_api_keys

    BG = "#080C15"
    SIDEBAR_BG = "#0B101C"
    SURFACE = "#111829"
    SURFACE_CARD = "#141C30"
    SURFACE_ALT = "#1B2640"
    SURFACE_HOVER = "#233154"
    CYAN = "#00D8FF"
    SKY = "#38BDF8"
    GREEN = "#10F59E"
    PURPLE = "#A78BFA"
    GOLD = "#FBBF24"
    CORAL = "#FB7185"
    TEXT = "#F8FAFC"
    MUTED = "#9FB0CC"
    SUBTLE = "#64748B"
    BORDER = "#22304D"
    BORDER_STRONG = "#33476E"

    SURFACE_TINT_CYAN = "#11243E"
    SURFACE_TINT_PURPLE = "#1C1838"
    SURFACE_TINT_GOLD = "#282114"
    SURFACE_TINT_GREEN = "#0E2924"
    SURFACE_TINT_CORAL = "#2D1628"

    root = tk.Tk()
    root.title("LootStream — Obsidian Cinema Studio")
    root.geometry("1280x820")
    root.minsize(960, 640)
    root.configure(bg=BG)

    png_icon = _find_png_icon_path()
    if png_icon:
        try:
            _tk_icon_img = tk.PhotoImage(file=png_icon)
            root.iconphoto(True, _tk_icon_img)
            root._app_icon_img = _tk_icon_img  # keep reference
        except Exception:
            pass

    def draw_round_rect(canvas: tk.Canvas, x1: float, y1: float, x2: float, y2: float, r: float, **kwargs) -> int:
        r = max(1.0, min(r, (x2 - x1) / 2.0, (y2 - y1) / 2.0))
        pts = [
            x1 + r, y1,
            x2 - r, y1,
            x2, y1,
            x2, y1 + r,
            x2, y2 - r,
            x2, y2,
            x2 - r, y2,
            x1 + r, y2,
            x1, y2,
            x1, y2 - r,
            x1, y1 + r,
            x1, y1,
        ]
        return canvas.create_polygon(pts, smooth=True, splinesteps=24, **kwargs)

    class PillButton(tk.Canvas):
        def __init__(
            self,
            parent,
            text: str,
            command: Callable[[], None],
            bg_color: str = SURFACE_ALT,
            fg_color: str = TEXT,
            parent_bg: str = SURFACE,
            border_color: str = BORDER,
            width: int = 128,
            height: int = 34,
            radius: int = 17,
            anchor: str = "center",
            font: Tuple = ("Sans", 9, "bold"),
        ):
            super().__init__(
                parent,
                width=width,
                height=height,
                bg=parent_bg,
                highlightthickness=0,
                bd=0,
                cursor="hand2",
            )
            self._text = text
            self._command = command
            self._bg_color = bg_color
            self._fg_color = fg_color
            self._border_color = border_color
            self._width = width
            self._height = height
            self._radius = radius
            self._anchor = anchor
            self._font = font
            self._hovered = False
            self._draw()
            self.bind("<Enter>", lambda _e: self._set_hover(True))
            self.bind("<Leave>", lambda _e: self._set_hover(False))
            self.bind("<Button-1>", lambda _e: self._command and self._command())

        def _set_hover(self, hovering: bool) -> None:
            self._hovered = hovering
            self._draw()

        def set_style(
            self,
            bg_color: Optional[str] = None,
            fg_color: Optional[str] = None,
            border_color: Optional[str] = None,
            text: Optional[str] = None,
        ) -> None:
            if bg_color is not None:
                self._bg_color = bg_color
            if fg_color is not None:
                self._fg_color = fg_color
            if border_color is not None:
                self._border_color = border_color
            if text is not None:
                self._text = text
            self._draw()

        def _draw(self) -> None:
            self.delete("all")
            fill = self._bg_color
            outline = self._border_color
            border_w = 1
            if self._hovered:
                if fill in (SIDEBAR_BG, SURFACE, SURFACE_CARD, SURFACE_ALT):
                    fill = SURFACE_HOVER
                if outline in (SIDEBAR_BG, SURFACE, BORDER):
                    outline = BORDER_STRONG
                border_w = 1
            draw_round_rect(
                self,
                1,
                1,
                self._width - 2,
                self._height - 2,
                self._radius,
                fill=fill,
                outline=outline,
                width=border_w,
            )
            if self._anchor == "w":
                tx, anchor_opt = 16, "w"
            else:
                tx, anchor_opt = self._width // 2, "center"
            self.create_text(
                tx,
                self._height // 2,
                text=self._text,
                fill=self._fg_color,
                font=self._font,
                anchor=anchor_opt,
            )

    state_ui = {
        "tab": "home",
        "selected_show": None,
        "selected_season": None,
        "selected_item": None,
        "search": tk.StringVar(),
        "server_name": tk.StringVar(value=store.server_name),
        "port": tk.StringVar(value=str(store.port)),
        "pin": tk.StringVar(value=""),
        "use_https": tk.BooleanVar(value=bool(store.use_https)),
        "https_cert_path": tk.StringVar(value=str(getattr(store, "https_cert_path", "") or "")),
        "https_key_path": tk.StringVar(value=str(getattr(store, "https_key_path", "") or "")),
        "udp_discovery": tk.BooleanVar(value=bool(getattr(store, "udp_discovery_enabled", True))),
        "auto_web_fallback": tk.BooleanVar(value=bool(getattr(store, "auto_web_fallback", True))),
        "prefer_web_player": tk.BooleanVar(value=bool(getattr(store, "prefer_web_player", True))),
        "retroarch_path": tk.StringVar(value=str(getattr(store, "retroarch_path", "") or "")),
        "retroarch_cores_dir": tk.StringVar(value=str(getattr(store, "retroarch_cores_dir", "") or "")),
        "prefer_native_retroarch": tk.BooleanVar(value=bool(getattr(store, "prefer_native_retroarch", False))),
        "remote_access_tailscale": tk.BooleanVar(value=bool(getattr(store, "remote_access_tailscale_enabled", False))),
        "idle_optimize_enabled": tk.BooleanVar(value=bool(getattr(store, "idle_optimize_enabled", False))),
        "idle_optimize_codec": tk.StringVar(value=str(getattr(store, "idle_optimize_codec", "auto") or "auto")),
        "idle_optimize_allow_cpu": tk.BooleanVar(value=bool(getattr(store, "idle_optimize_allow_cpu", True))),
        "tmdb_key": tk.StringVar(value=""),
        "omdb_key": tk.StringVar(value=""),
        "now_playing_proc": None,
        "now_playing_item": None,
    }

    # Main Split Layout: Sleek Left Sidebar + Topbar + Content
    main_shell = tk.Frame(root, bg=BG)
    main_shell.pack(side=tk.TOP, fill=tk.BOTH, expand=True)

    sidebar = tk.Frame(main_shell, bg=SIDEBAR_BG, width=232, highlightthickness=1, highlightbackground=BORDER)
    sidebar.pack(side=tk.LEFT, fill=tk.Y)
    sidebar.pack_propagate(False)

    brand_row = tk.Frame(sidebar, bg=SIDEBAR_BG, padx=14, pady=16)
    brand_row.pack(fill=tk.X)
    logo_badge = tk.Canvas(brand_row, width=38, height=38, bg=SIDEBAR_BG, highlightthickness=0)
    logo_badge.pack(side=tk.LEFT, padx=(0, 10))
    draw_round_rect(logo_badge, 2, 2, 36, 36, 9, fill="#0D172B", outline="#1F4A6E", width=1)
    logo_badge.create_arc(16, 10, 30, 28, start=-42, extent=84, style=tk.ARC, outline=GREEN, width=2.2)
    logo_badge.create_polygon(12, 10, 25, 19, 12, 28, fill=CYAN, outline="")

    brand_txt = tk.Frame(brand_row, bg=SIDEBAR_BG)
    brand_txt.pack(side=tk.LEFT, fill=tk.X)
    tk.Label(brand_txt, text="LootStream", bg=SIDEBAR_BG, fg=TEXT, font=("Sans", 13, "bold")).pack(anchor="w")
    tk.Label(brand_txt, text="MEDIA STUDIO", bg=SIDEBAR_BG, fg=CYAN, font=("Sans", 8, "bold")).pack(anchor="w")

    scheme_hdr = store.active_scheme() if hasattr(store, "active_scheme") else "http"
    lan_primary = lan_urls[0] if lan_urls else f"{scheme_hdr}://127.0.0.1:{store.port}"
    status_pill = tk.Frame(sidebar, bg="#0C2621", highlightthickness=1, highlightbackground="#1B5B4B", padx=10, pady=4)
    status_pill.pack(anchor="w", padx=16, pady=(0, 10))
    tk.Label(status_pill, text=f"● LIVE  {scheme_hdr.upper()}", bg="#0C2621", fg=GREEN, font=("Sans", 8, "bold")).pack()

    right_col = tk.Frame(main_shell, bg=BG)
    right_col.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)

    # Minimal Glass Top Bar
    header = tk.Frame(right_col, bg=SIDEBAR_BG, height=58, highlightthickness=1, highlightbackground=BORDER)
    header.pack(side=tk.TOP, fill=tk.X)
    header.pack_propagate(False)

    search_pill = tk.Frame(header, bg=SURFACE_CARD, highlightthickness=1, highlightbackground=BORDER)
    search_pill.pack(side=tk.LEFT, padx=(20, 10), pady=11)
    tk.Label(search_pill, text="Search", bg=SURFACE_CARD, fg=SUBTLE, font=("Sans", 8, "bold")).pack(side=tk.LEFT, padx=(10, 4))
    search_entry = tk.Entry(
        search_pill,
        textvariable=state_ui["search"],
        bg=SURFACE_CARD,
        fg=TEXT,
        insertbackground=CYAN,
        relief=tk.FLAT,
        font=("Sans", 10),
        width=28,
    )
    search_entry.pack(side=tk.LEFT, padx=(0, 10), ipady=4)

    def open_browser_theater(url_target: Optional[str] = None) -> None:
        target = url_target or f"{scheme_hdr}://127.0.0.1:{store.port}/"
        if shutil.which("xdg-open"):
            subprocess.Popen(["xdg-open", target], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def run_auto_match_all() -> None:
        store.trigger_background_enrichment(force=False)
        lbl_now_playing.configure(text="Matching IMDb / TMDb artwork in the background...", fg=CYAN)
        root.after(2200, refresh_current_tab)

    PillButton(
        header,
        text="+ Add Folder",
        command=lambda: add_folder_via_dialog(),
        bg_color=CYAN,
        fg_color=BG,
        parent_bg=SIDEBAR_BG,
        border_color=CYAN,
        width=114,
        height=32,
        radius=16,
    ).pack(side=tk.RIGHT, padx=(6, 18))

    PillButton(
        header,
        text="Web Player",
        command=open_browser_theater,
        bg_color=SURFACE_ALT,
        fg_color=TEXT,
        parent_bg=SIDEBAR_BG,
        border_color=BORDER,
        width=100,
        height=32,
        radius=16,
    ).pack(side=tk.RIGHT, padx=4)

    PillButton(
        header,
        text="Match Art",
        command=run_auto_match_all,
        bg_color=SURFACE_ALT,
        fg_color=MUTED,
        parent_bg=SIDEBAR_BG,
        border_color=BORDER,
        width=92,
        height=32,
        radius=16,
    ).pack(side=tk.RIGHT, padx=4)

    PillButton(
        header,
        text="Rescan",
        command=lambda: (store.scan_library(), refresh_current_tab()),
        bg_color=SURFACE_ALT,
        fg_color=MUTED,
        parent_bg=SIDEBAR_BG,
        border_color=BORDER,
        width=82,
        height=32,
        radius=16,
    ).pack(side=tk.RIGHT, padx=4)

    def get_active_profile() -> dict:
        if hasattr(store, "get_active_profile"):
            return store.get_active_profile()
        return {"id": "main", "name": "Main", "maxRating": "NC-17"}

    def get_profile_filtered_items() -> List[dict]:
        all_items = store.get_public_items()
        prof = get_active_profile()
        max_r = str(prof.get("maxRating") or "NC-17").upper()
        ranks = {"G": 1, "PG": 2, "PG-13": 3, "R": 4, "NC-17": 5}
        lim = ranks.get(max_r, 5)
        if lim >= 5:
            return all_items

        def norm_r(raw: object) -> str:
            s = str(raw or "").strip().upper().replace(" ", "").replace("_", "-")
            if s in ("G", "TV-Y", "TV-Y7", "TV-Y7-FV", "TV-G", "APPROVED", "PASSED"):
                return "G"
            if s in ("PG", "TV-PG", "GP", "M/PG"):
                return "PG"
            if s in ("PG-13", "PG13", "TV-14", "TV14"):
                return "PG-13"
            if s in ("R", "TV-MA", "TVMA", "M"):
                return "R"
            if s in ("NC-17", "NC17", "X", "AO"):
                return "NC-17"
            return ""

        return [
            it for it in all_items
            if (not norm_r(it.get("contentRating"))) or ranks.get(norm_r(it.get("contentRating")), 0) <= lim
        ]

    def update_profile_header_button() -> None:
        prof = get_active_profile()
        lim = prof.get("maxRating") or "NC-17"
        btn_profile_hdr.set_style(
            text=f"{prof.get('name', 'Main')} ({lim})",
            border_color=GOLD if lim != "NC-17" else BORDER,
            fg_color=GOLD if lim != "NC-17" else CYAN,
        )

    def open_profiles_dialog(first_run: bool = False) -> None:
        dlg = tk.Toplevel(root)
        dlg.title("Set Up Computer Profile" if first_run else "Host Profiles & Content Ratings")
        dlg.geometry("680x540")
        dlg.minsize(580, 460)
        dlg.configure(bg=BG)
        dlg.transient(root)

        hdr_box = tk.Frame(dlg, bg=SURFACE, padx=16, pady=12, highlightthickness=1, highlightbackground=BORDER)
        hdr_box.pack(fill=tk.X, padx=14, pady=(14, 10))
        tk.Label(
            hdr_box,
            text="Initial Computer Profile Setup" if first_run else "Host Profiles & Content Rating Limits",
            bg=SURFACE,
            fg=TEXT,
            font=("Sans", 13, "bold"),
        ).pack(anchor="w")
        tk.Label(
            hdr_box,
            text="Profiles created on this PC sync down to your Android phone. Limit any profile to G, PG, PG-13, R, or NC-17.",
            bg=SURFACE,
            fg=MUTED,
            font=("Sans", 9),
        ).pack(anchor="w", pady=(3, 0))

        list_frame = tk.Frame(dlg, bg=SURFACE, padx=14, pady=10, highlightthickness=1, highlightbackground=BORDER)
        list_frame.pack(fill=tk.BOTH, expand=True, padx=14, pady=(0, 10))

        def rebuild_rows() -> None:
            for child in list_frame.winfo_children():
                child.destroy()
            payload = store.get_profiles_payload() if hasattr(store, "get_profiles_payload") else {"profiles": [], "activeProfileId": "main"}
            profiles = payload.get("profiles") or []
            active_id = payload.get("activeProfileId") or ""
            for p in profiles:
                pid = p["id"]
                is_act = pid == active_id
                cur_lim = p.get("maxRating") or "NC-17"
                row = tk.Frame(list_frame, bg=SURFACE_TINT_CYAN if is_act else SURFACE_ALT, padx=12, pady=8, highlightthickness=1, highlightbackground=CYAN if is_act else BORDER)
                row.pack(fill=tk.X, pady=4)
                left = tk.Frame(row, bg=row["bg"])
                left.pack(side=tk.LEFT, fill=tk.X, expand=True)
                tk.Label(
                    left,
                    text=f"{p.get('name', 'Profile')}  {'[ACTIVE]  ' if is_act else ''}·  Max {cur_lim}",
                    bg=row["bg"],
                    fg=TEXT,
                    font=("Sans", 10, "bold"),
                ).pack(anchor="w")

                btns = tk.Frame(row, bg=row["bg"])
                btns.pack(side=tk.RIGHT)
                if not is_act:
                    PillButton(
                        btns,
                        text="Switch",
                        command=lambda target_id=pid: (store.select_profile(target_id), update_profile_header_button(), rebuild_rows(), refresh_current_tab()),
                        bg_color=CYAN,
                        fg_color=BG,
                        parent_bg=row["bg"],
                        width=76,
                        height=28,
                        radius=14,
                    ).pack(side=tk.LEFT, padx=(0, 6))
                PillButton(
                    btns,
                    text="PG-13",
                    command=lambda target_id=pid: (store.update_profile(target_id, max_rating="PG-13"), update_profile_header_button(), rebuild_rows(), refresh_current_tab()),
                    bg_color=GOLD if cur_lim == "PG-13" else SURFACE,
                    fg_color=BG if cur_lim == "PG-13" else GOLD,
                    parent_bg=row["bg"],
                    border_color=GOLD,
                    width=68,
                    height=28,
                    radius=14,
                ).pack(side=tk.LEFT, padx=(0, 6))
                lim_var = tk.StringVar(value=cur_lim)
                om = tk.OptionMenu(
                    btns,
                    lim_var,
                    "G",
                    "PG",
                    "PG-13",
                    "R",
                    "NC-17",
                    command=lambda val, target_id=pid: (store.update_profile(target_id, max_rating=val), update_profile_header_button(), rebuild_rows(), refresh_current_tab()),
                )
                om.configure(bg=SURFACE, fg=TEXT, highlightthickness=0)
                om.pack(side=tk.LEFT, padx=(0, 6))
                if len(profiles) > 1:
                    PillButton(
                        btns,
                        text="Delete",
                        command=lambda target_id=pid: (store.delete_profile(target_id), update_profile_header_button(), rebuild_rows(), refresh_current_tab()),
                        bg_color=SURFACE,
                        fg_color=CORAL,
                        parent_bg=row["bg"],
                        border_color=CORAL,
                        width=68,
                        height=28,
                        radius=14,
                    ).pack(side=tk.LEFT)

        rebuild_rows()

        add_box = tk.Frame(dlg, bg=SURFACE, padx=14, pady=12, highlightthickness=1, highlightbackground=BORDER)
        add_box.pack(fill=tk.X, padx=14, pady=(0, 14))
        tk.Label(add_box, text="Add & Sync New Profile", bg=SURFACE, fg=CYAN, font=("Sans", 10, "bold")).pack(anchor="w", pady=(0, 8))
        add_row = tk.Frame(add_box, bg=SURFACE)
        add_row.pack(fill=tk.X)
        new_name = tk.StringVar()
        new_rating = tk.StringVar(value="PG-13")
        tk.Label(add_row, text="Name:", bg=SURFACE, fg=MUTED).pack(side=tk.LEFT, padx=(0, 6))
        tk.Entry(add_row, textvariable=new_name, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=22).pack(side=tk.LEFT, padx=(0, 10), ipady=4)
        tk.Label(add_row, text="Max Rating:", bg=SURFACE, fg=MUTED).pack(side=tk.LEFT, padx=(0, 6))
        om_new = tk.OptionMenu(add_row, new_rating, "G", "PG", "PG-13", "R", "NC-17")
        om_new.configure(bg=SURFACE_ALT, fg=TEXT, highlightthickness=0)
        om_new.pack(side=tk.LEFT, padx=(0, 10))

        def do_create() -> None:
            nm = new_name.get().strip()
            if not nm:
                messagebox.showinfo("Host Profiles", "Enter a profile name first.")
                return
            store.create_profile(nm, max_rating=new_rating.get(), select=True)
            new_name.set("")
            update_profile_header_button()
            rebuild_rows()
            refresh_current_tab()

        PillButton(add_row, text="+ Create & Switch", command=do_create, bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, width=148, height=32, radius=16).pack(side=tk.LEFT)
        PillButton(add_row, text="Done", command=dlg.destroy, bg_color=SURFACE_ALT, fg_color=TEXT, parent_bg=SURFACE, width=84, height=32, radius=16).pack(side=tk.RIGHT)

    btn_updates_hdr = PillButton(
        header,
        text="Updates",
        command=lambda: (switch_tab("settings"), do_check_updates(True)),
        bg_color=SURFACE_ALT,
        fg_color=MUTED,
        parent_bg=SIDEBAR_BG,
        border_color=BORDER,
        width=96,
        height=32,
        radius=16,
    )
    btn_updates_hdr.pack(side=tk.RIGHT, padx=4)

    btn_idle_opt_hdr = PillButton(
        header,
        text="BG AV1/HEVC: Off",
        command=lambda: switch_tab("settings"),
        bg_color=SURFACE_ALT,
        fg_color=MUTED,
        parent_bg=SIDEBAR_BG,
        border_color=BORDER,
        width=154,
        height=32,
        radius=16,
    )
    btn_idle_opt_hdr.pack(side=tk.RIGHT, padx=4)

    btn_profile_hdr = PillButton(
        header,
        text="Main (NC-17)",
        command=lambda: open_profiles_dialog(False),
        bg_color=SURFACE_ALT,
        fg_color=CYAN,
        parent_bg=SIDEBAR_BG,
        border_color=BORDER,
        width=136,
        height=32,
        radius=16,
    )
    btn_profile_hdr.pack(side=tk.RIGHT, padx=4)
    update_profile_header_button()

    def refresh_idle_opt_header_pill(schedule_next: bool = False) -> None:
        try:
            opt = store.get_idle_optimize_status() if hasattr(store, "get_idle_optimize_status") else {}
            st = str(opt.get("state") or "disabled")
            enc_name = str(opt.get("resolvedEncoder") or "").lower()
            r_kind = str(opt.get("resolvedKind") or "").upper()
            is_cpu = (
                r_kind == "CPU"
                or enc_name.startswith("libx265")
                or "svtav1" in enc_name
                or "rav1e" in enc_name
                or "libaom" in enc_name
            )
            kind_lbl = "CPU" if is_cpu else (r_kind or "GPU")
            r_codec = str(opt.get("resolvedCodec") or "").upper()
            if not r_codec:
                tc_choice = str(opt.get("targetCodec") or "auto").upper()
                r_codec = tc_choice if tc_choice in ("AV1", "HEVC") else "AV1/HEVC"
            pct = int(opt.get("progressPct") or 0)
            if st == "transcoding":
                btn_idle_opt_hdr.set_style(
                    text=f"{kind_lbl}->{r_codec} {pct}%",
                    bg_color=SURFACE_TINT_GREEN,
                    fg_color=GREEN,
                    border_color=GREEN,
                )
            elif st == "streaming_paused":
                btn_idle_opt_hdr.set_style(
                    text="BG Paused",
                    bg_color=SURFACE_TINT_GOLD,
                    fg_color=GOLD,
                    border_color=GOLD,
                )
            elif st == "cooldown":
                rem = int(opt.get("cooldownRemainingSec") or 0)
                btn_idle_opt_hdr.set_style(
                    text=f"Cooldown {rem}s" if rem > 0 else "BG Cooldown",
                    bg_color=SURFACE_TINT_GOLD,
                    fg_color=GOLD,
                    border_color=GOLD,
                )
            elif st == "scanning":
                btn_idle_opt_hdr.set_style(
                    text="Scanning H.264",
                    bg_color=SURFACE_TINT_CYAN,
                    fg_color=CYAN,
                    border_color=CYAN,
                )
            elif st == "unsupported" or not opt.get("supported", True):
                btn_idle_opt_hdr.set_style(
                    text="AV1/HEVC N/A",
                    bg_color=SURFACE_TINT_CORAL,
                    fg_color=CORAL,
                    border_color=BORDER,
                )
            elif opt.get("configuredEnabled") or opt.get("enabled"):
                btn_idle_opt_hdr.set_style(
                    text=f"{kind_lbl} {r_codec}: Idle",
                    bg_color=SURFACE_TINT_CYAN,
                    fg_color=CYAN,
                    border_color=CYAN,
                )
            else:
                btn_idle_opt_hdr.set_style(
                    text="BG AV1/HEVC: Off",
                    bg_color=SURFACE_ALT,
                    fg_color=MUTED,
                    border_color=BORDER,
                )
        except Exception:
            pass
        if schedule_next:
            root.after(2500, lambda: refresh_idle_opt_header_pill(True))

    # Dismissible GitHub Update Banner Strip
    update_banner_outer = tk.Frame(right_col, bg=BG, padx=20, pady=(10, 0))
    update_banner = tk.Frame(update_banner_outer, bg=SURFACE_TINT_GREEN, padx=14, pady=9, highlightthickness=1, highlightbackground="#1E6B56")
    update_banner.pack(fill=tk.X)
    lbl_upd_banner = tk.Label(update_banner, text="", bg=SURFACE_TINT_GREEN, fg=GREEN, font=("Sans", 9, "bold"))
    lbl_upd_banner.pack(side=tk.LEFT)

    def open_release_url(url_val: str) -> None:
        if not url_val:
            return
        if shutil.which("xdg-open"):
            subprocess.Popen(["xdg-open", url_val], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def do_install_update() -> None:
        lbl_now_playing.configure(text="Downloading & installing GitHub release update...", fg=CYAN)

        def worker() -> None:
            ok, res = store.install_github_update()

            def finish() -> None:
                refresh_update_ui()
                if state_ui["tab"] in ("folders", "settings"):
                    refresh_current_tab()
                msg = res.get("message") or res.get("error") or ("Update complete!" if ok else "Update failed.")
                lbl_now_playing.configure(text=msg, fg=GREEN if ok else GOLD)
                if not ok or res.get("manualRequired"):
                    messagebox.showinfo("LootStream Auto-Updater", msg)

            root.after(0, finish)

        threading.Thread(target=worker, daemon=True).start()

    def do_check_updates(manual: bool = True) -> None:
        lbl_now_playing.configure(text="Checking GitHub Releases for updates...", fg=CYAN)

        def worker() -> None:
            res = store.check_github_updates(manual=manual)

            def finish() -> None:
                refresh_update_ui()
                if state_ui["tab"] in ("folders", "settings"):
                    refresh_current_tab()
                lbl_now_playing.configure(text=res.get("message") or "Update check finished", fg=GREEN if res.get("updateAvailable") else MUTED)

            root.after(0, finish)

        threading.Thread(target=worker, daemon=True).start()

    def do_dismiss_update() -> None:
        st = store.get_update_status()
        stamp = st.get("releaseStamp") or ""
        if stamp:
            store.set_update_preferences(dismiss_stamp=stamp)
        refresh_update_ui()

    PillButton(
        update_banner,
        text="Dismiss",
        command=do_dismiss_update,
        bg_color=SURFACE_ALT,
        fg_color=MUTED,
        parent_bg=SURFACE_TINT_GREEN,
        width=80,
        height=28,
        radius=14,
    ).pack(side=tk.RIGHT, padx=(6, 0))
    PillButton(
        update_banner,
        text="View Release",
        command=lambda: open_release_url(store.get_update_status().get("releaseUrl", "")),
        bg_color=SURFACE_ALT,
        fg_color=TEXT,
        parent_bg=SURFACE_TINT_GREEN,
        width=104,
        height=28,
        radius=14,
    ).pack(side=tk.RIGHT, padx=(6, 0))
    PillButton(
        update_banner,
        text="Install Update",
        command=do_install_update,
        bg_color=GREEN,
        fg_color=BG,
        parent_bg=SURFACE_TINT_GREEN,
        border_color=GREEN,
        width=114,
        height=28,
        radius=14,
    ).pack(side=tk.RIGHT)

    def refresh_update_ui() -> None:
        st = store.get_update_status()
        avail = bool(st.get("updateAvailable"))
        if avail:
            btn_updates_hdr.set_style(text="Update Ready", bg_color=SURFACE_TINT_GREEN, fg_color=GREEN, border_color=GREEN)
        else:
            btn_updates_hdr.set_style(text="Updates", bg_color=SURFACE_ALT, fg_color=MUTED, border_color=BORDER)
        if avail and not st.get("dismissed"):
            rel_name = st.get("releaseName") or st.get("latestTag") or "New Release"
            lbl_upd_banner.configure(text=f"GitHub Update Available: {rel_name}  ({st.get('assetName') or 'Linux Host'})")
            if not update_banner_outer.winfo_ismapped():
                update_banner_outer.pack(side=tk.TOP, fill=tk.X, before=body)
        else:
            if update_banner_outer.winfo_ismapped():
                update_banner_outer.pack_forget()

    body = tk.Frame(right_col, bg=BG, padx=20, pady=14)
    body.pack(side=tk.TOP, fill=tk.BOTH, expand=True)

    content = tk.Frame(body, bg=BG)
    content.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)

    # Bottom Glass Playback Dock
    player_bar = tk.Frame(right_col, bg=SIDEBAR_BG, height=48, highlightthickness=1, highlightbackground=BORDER)
    player_bar.pack(side=tk.BOTTOM, fill=tk.X)
    player_bar.pack_propagate(False)

    lbl_now_playing = tk.Label(
        player_bar,
        text=f"Live on {lan_primary}  —  Select any card to inspect or double-click to play",
        bg=SIDEBAR_BG,
        fg=MUTED,
        font=("Sans", 9),
    )
    lbl_now_playing.pack(side=tk.LEFT, padx=20)

    def stop_local_player() -> None:
        proc = state_ui.get("now_playing_proc")
        if proc is not None and proc.poll() is None:
            try:
                proc.terminate()
            except Exception:
                pass
        state_ui["now_playing_proc"] = None
        lbl_now_playing.configure(text="Playback stopped", fg=MUTED)

    PillButton(
        player_bar,
        text="Stop Player",
        command=stop_local_player,
        bg_color=SURFACE_ALT,
        fg_color=TEXT,
        parent_bg=SIDEBAR_BG,
        border_color=BORDER,
        width=100,
        height=28,
        radius=14,
    ).pack(side=tk.RIGHT, padx=18, pady=9)

    def current_pair_uri() -> str:
        scheme_cur = store.active_scheme() if hasattr(store, "active_scheme") else "http"
        base_url = lan_urls[0] if lan_urls else f"{scheme_cur}://127.0.0.1:{store.port}"
        local_ip = base_url.split("://", 1)[-1].split(":", 1)[0]
        if hasattr(store, "build_quick_pair_uri"):
            return store.build_quick_pair_uri(base_url, local_ip)
        with store.lock:
            code = store.quick_code
            name = store.server_name
        from urllib.parse import quote
        return (
            f"lootstream://pair?url={quote(base_url, safe='')}"
            f"&code={quote(code, safe='')}"
            f"&name={quote(name, safe='')}"
        )

    def copy_to_clipboard(text_val: str, label_name: str = "Value") -> None:
        if not text_val:
            return
        try:
            root.clipboard_clear()
            root.clipboard_append(text_val)
            lbl_now_playing.configure(text=f"Copied {label_name}: {text_val}", fg=CYAN)
        except Exception:
            pass

    def refresh_tailscale_ui_async(trigger_up: bool = False) -> None:
        def worker() -> None:
            if hasattr(store, "detect_tailscale_status"):
                res = store.detect_tailscale_status(trigger_up=trigger_up)
            else:
                res = {}

            def finish() -> None:
                refresh_sidebar_tailscale_label()
                if state_ui["tab"] in ("home", "folders", "settings"):
                    refresh_current_tab()
                if trigger_up and not res.get("tailscaleIp"):
                    msg = res.get("status") or "Run: sudo tailscale up"
                    messagebox.showinfo("Tailscale Remote Access", msg)

            root.after(0, finish)

        threading.Thread(target=worker, daemon=True).start()

    def draw_qr_on_canvas(canvas: tk.Canvas, uri: str) -> None:
        canvas.delete("all")
        matrix = build_qr_matrix(uri)
        n = len(matrix)
        w = int(canvas["width"])
        quiet = 2
        cell = max(3, w // (n + quiet * 2))
        offset = max(2, (w - n * cell) // 2)
        canvas.create_rectangle(0, 0, w, w, fill="#FFFFFF", outline="")
        for r in range(n):
            for c in range(n):
                if matrix[r][c]:
                    x0 = offset + c * cell
                    y0 = offset + r * cell
                    canvas.create_rectangle(x0, y0, x0 + cell, y0 + cell, fill="#080C15", outline="")

    def clear_content() -> None:
        for w in content.winfo_children():
            w.destroy()

    def play_item(item: dict) -> None:
        file_path = item.get("filePath") or ""
        if not file_path:
            with store.lock:
                raw = store.by_id.get(item.get("id", ""))
                if raw:
                    file_path = raw.get("filePath", "")
        is_rom = bool(item.get("romSystem")) or str(item.get("codecBadge") or "").upper() in ("NES", "SNES") or (
            Path(file_path).suffix.lower() in (".nes", ".sfc", ".smc", ".zip") if file_path else False
        )
        if is_rom and getattr(store, "prefer_native_retroarch", False):
            ok_ra, ra_msg = store.launch_native_retroarch(item["id"])
            if ok_ra:
                lbl_now_playing.configure(text=ra_msg, fg=GOLD)
                return
        if is_rom or getattr(store, "prefer_web_player", False):
            open_browser_theater(f"{scheme_hdr}://127.0.0.1:{store.port}/#play={item['id']}")
            lbl_now_playing.configure(
                text=f"Launched {'Web Arcade Emulator (RetroArch Libretro)' if is_rom else 'Web Theater'}: {item['title']}",
                fg=GREEN,
            )
            return
        stop_local_player()
        proc, info = _launch_native_media_player(file_path)
        if proc is None:
            if getattr(store, "auto_web_fallback", True):
                open_browser_theater(f"{scheme_hdr}://127.0.0.1:{store.port}/#play={item['id']}")
                lbl_now_playing.configure(text=f"Switched to Web Theater for {item['title']}", fg=CYAN)
                return
            messagebox.showwarning("LootStream Player", info)
            return
        state_ui["now_playing_proc"] = proc
        state_ui["now_playing_item"] = item
        store.update_progress(
            item["id"],
            position_ms=item.get("playbackPositionMs", 0),
            duration_ms=item.get("durationMs", 0),
            watch_status="IN_PROGRESS",
        )
        lbl_now_playing.configure(
            text=f"Playing ({info}): {item['title']}  ·  {item.get('subtitle', '')}",
            fg=GREEN,
        )

    def open_fix_metadata_dialog(item: dict) -> None:
        dlg = tk.Toplevel(root)
        dlg.title(f"Details & Fix Match — {item.get('title', '')}")
        dlg.geometry("820x680")
        dlg.minsize(720, 580)
        dlg.configure(bg=BG)
        dlg.transient(root)

        top_info = tk.Frame(dlg, bg=SURFACE, padx=16, pady=12, highlightthickness=1, highlightbackground=BORDER)
        top_info.pack(fill=tk.X, padx=14, pady=(14, 10))
        tk.Label(
            top_info,
            text=item.get("title") or "Untitled",
            bg=SURFACE,
            fg=TEXT,
            font=("Sans", 14, "bold"),
        ).pack(anchor="w")
        meta_bits = []
        if item.get("releaseYear"):
            meta_bits.append(str(item["releaseYear"]))
        if item.get("communityRating") is not None:
            meta_bits.append(f"★ {float(item['communityRating']):.1f}")
        if item.get("genres"):
            meta_bits.append(" • ".join(item["genres"][:4]))
        if item.get("metadataProvider"):
            meta_bits.append(f"Source: {item['metadataProvider']}")
        if item.get("isMetadataManual"):
            meta_bits.append("[Manual Edit]")
        tk.Label(
            top_info,
            text="  |  ".join(meta_bits) if meta_bits else "No external metadata matched yet.",
            bg=SURFACE,
            fg=CYAN,
            font=("Sans", 9),
        ).pack(anchor="w", pady=(4, 0))
        tk.Label(
            top_info,
            text=f"Original filename: {item.get('originalTitle') or item.get('title') or ''}",
            bg=SURFACE,
            fg=MUTED,
            font=("Sans", 8),
        ).pack(anchor="w", pady=(2, 0))

        # Section 1: Search TMDb / OMDb Candidate Picker
        search_box = tk.Frame(dlg, bg=SURFACE, padx=14, pady=10, highlightthickness=1, highlightbackground=BORDER)
        search_box.pack(fill=tk.BOTH, expand=True, padx=14, pady=(0, 10))

        tk.Label(
            search_box,
            text="1. Search TMDb / OMDb & Pick Correct Match",
            bg=SURFACE,
            fg=CYAN,
            font=("Sans", 10, "bold"),
        ).pack(anchor="w", pady=(0, 8))

        query_row = tk.Frame(search_box, bg=SURFACE)
        query_row.pack(fill=tk.X, pady=(0, 8))

        q_title = tk.StringVar(value=item.get("seriesName") or item.get("title") or "")
        q_year = tk.StringVar(value=str(item.get("releaseYear") or ""))
        init_t = "GAME" if item.get("mediaType") == "GAME" else ("SERIES" if item.get("mediaType") in ("SERIES", "EPISODE") else "MOVIE")
        q_type = tk.StringVar(value=init_t)
        q_ext_id = tk.StringVar(value=item.get("imdbId") or "")

        tk.Label(query_row, text="Title:", bg=SURFACE, fg=MUTED).pack(side=tk.LEFT, padx=(0, 4))
        tk.Entry(query_row, textvariable=q_title, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=22).pack(
            side=tk.LEFT, padx=(0, 8), ipady=4
        )
        tk.Label(query_row, text="Year:", bg=SURFACE, fg=MUTED).pack(side=tk.LEFT, padx=(0, 4))
        tk.Entry(query_row, textvariable=q_year, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=6).pack(
            side=tk.LEFT, padx=(0, 8), ipady=4
        )
        tk.Label(query_row, text="Type:", bg=SURFACE, fg=MUTED).pack(side=tk.LEFT, padx=(0, 4))
        tk.OptionMenu(query_row, q_type, "MOVIE", "SERIES", "GAME").pack(side=tk.LEFT, padx=(0, 8))
        tk.Label(query_row, text="IMDb/TMDb ID:", bg=SURFACE, fg=MUTED).pack(side=tk.LEFT, padx=(0, 4))
        tk.Entry(query_row, textvariable=q_ext_id, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=12).pack(
            side=tk.LEFT, padx=(0, 8), ipady=4
        )

        candidates_data: List[dict] = []
        lb_cand = tk.Listbox(
            search_box,
            bg=SURFACE_ALT,
            fg=TEXT,
            selectbackground="#1E3A5F",
            selectforeground=CYAN,
            relief=tk.FLAT,
            height=6,
            font=("Sans", 9),
        )
        lb_cand.pack(fill=tk.BOTH, expand=True, pady=(4, 6))

        lbl_cand_status = tk.Label(search_box, text="Click Search to find IMDb/TMDb/OMDb matches.", bg=SURFACE, fg=MUTED, font=("Sans", 8))
        lbl_cand_status.pack(anchor="w")

        def run_search() -> None:
            lbl_cand_status.configure(text="Searching IMDb / TMDb / OMDb...", fg=CYAN)
            ext_val = q_ext_id.get().strip()
            imdb_val = ext_val if ext_val.lower().startswith("tt") else ""
            tmdb_val = ext_val if ext_val.isdigit() else ""
            yr_txt = q_year.get().strip()
            yr_val = int(yr_txt) if yr_txt.isdigit() else None

            def worker() -> None:
                configured, cands = store.search_metadata_candidates(
                    q_title.get().strip(),
                    year=yr_val,
                    media_type=q_type.get(),
                    imdb_id=imdb_val,
                    tmdb_id=tmdb_val,
                )

                def finish() -> None:
                    candidates_data.clear()
                    lb_cand.delete(0, tk.END)
                    if not configured:
                        lbl_cand_status.configure(text="No metadata API keys saved yet.", fg=GOLD)
                        return
                    if not cands:
                        lbl_cand_status.configure(text="No matching titles found. Try removing Year or entering an IMDb ID (tt...).", fg=GOLD)
                        return
                    for c in cands:
                        candidates_data.append(c)
                        yr_s = f" ({c.get('releaseYear')})" if c.get("releaseYear") else ""
                        rat_s = f" ★{float(c['communityRating']):.1f}" if c.get("communityRating") else ""
                        lb_cand.insert(
                            tk.END,
                            f"[{c.get('providerName', 'API')}] {c.get('title', '')}{yr_s}{rat_s} — {(c.get('overview') or '')[:90]}",
                        )
                    lbl_cand_status.configure(text=f"Found {len(cands)} matches. Select one and click Apply Selected Match.", fg=GREEN)

                root.after(0, finish)

            threading.Thread(target=worker, daemon=True).start()

        def apply_selected_candidate() -> None:
            sel = lb_cand.curselection()
            if not sel:
                messagebox.showinfo("Fix Match", "Select a match from the list first.")
                return
            cand = candidates_data[sel[0]]
            payload = {
                "title": cand.get("title") or item.get("title"),
                "mediaType": cand.get("mediaType") or item.get("mediaType"),
                "releaseYear": cand.get("releaseYear"),
                "posterUrl": cand.get("posterUrl") or "",
                "overview": cand.get("overview") or "",
                "communityRating": cand.get("communityRating"),
                "providerName": cand.get("providerName") or "",
                "tmdbId": cand.get("tmdbId") or "",
                "imdbId": cand.get("imdbId") or "",
                "fetchFullDetails": True,
            }
            store.apply_item_metadata(item["id"], payload, manual=True)
            refresh_current_tab()
            dlg.destroy()

        cand_btns = tk.Frame(query_row, bg=SURFACE)
        cand_btns.pack(side=tk.RIGHT)
        PillButton(cand_btns, text="Search", command=run_search, bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, width=82, height=30, radius=15).pack(side=tk.LEFT, padx=4)
        PillButton(cand_btns, text="Apply Match", command=apply_selected_candidate, bg_color=GREEN, fg_color=BG, parent_bg=SURFACE, width=108, height=30, radius=15).pack(side=tk.LEFT)

        # Section 2: Manual Edit Form
        manual_box = tk.Frame(dlg, bg=SURFACE, padx=14, pady=10, highlightthickness=1, highlightbackground=BORDER)
        manual_box.pack(fill=tk.X, padx=14, pady=(0, 14))
        tk.Label(
            manual_box,
            text="2. Manual Metadata Override",
            bg=SURFACE,
            fg=PURPLE,
            font=("Sans", 10, "bold"),
        ).grid(row=0, column=0, columnspan=4, sticky="w", pady=(0, 8))

        ed_title = tk.StringVar(value=item.get("title") or "")
        ed_year = tk.StringVar(value=str(item.get("releaseYear") or ""))
        ed_rating = tk.StringVar(value=str(item.get("communityRating") if item.get("communityRating") is not None else ""))
        ed_director = tk.StringVar(value=item.get("director") or "")
        ed_content_rating = tk.StringVar(value=item.get("contentRating") or "")
        ed_genres = tk.StringVar(value=", ".join(item.get("genres") or []))
        ed_cast = tk.StringVar(value=", ".join(item.get("cast") or []))
        is_ep_edit = item.get("mediaType") == "EPISODE"
        ed_poster = tk.StringVar(value=(item.get("backdropUrl") or "") if is_ep_edit else (item.get("posterUrl") or ""))

        tk.Label(manual_box, text="Title:", bg=SURFACE, fg=MUTED).grid(row=1, column=0, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_title, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=32).grid(row=1, column=1, sticky="ew", padx=(4, 14), ipady=3)
        tk.Label(manual_box, text="Year:", bg=SURFACE, fg=MUTED).grid(row=1, column=2, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_year, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=18).grid(row=1, column=3, sticky="ew", padx=4, ipady=3)

        tk.Label(manual_box, text="IMDb (0-10):", bg=SURFACE, fg=MUTED).grid(row=2, column=0, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_rating, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=32).grid(row=2, column=1, sticky="ew", padx=(4, 14), ipady=3)
        tk.Label(manual_box, text="Director:", bg=SURFACE, fg=MUTED).grid(row=2, column=2, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_director, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=18).grid(row=2, column=3, sticky="ew", padx=4, ipady=3)

        tk.Label(manual_box, text="Genres:", bg=SURFACE, fg=MUTED).grid(row=3, column=0, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_genres, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=32).grid(row=3, column=1, sticky="ew", padx=(4, 14), ipady=3)
        tk.Label(manual_box, text="Content Rating:", bg=SURFACE, fg=MUTED).grid(row=3, column=2, sticky="w", pady=3)
        om_cr = tk.OptionMenu(manual_box, ed_content_rating, "", "G", "PG", "PG-13", "R", "NC-17")
        om_cr.configure(bg=SURFACE_ALT, fg=TEXT, highlightthickness=0)
        om_cr.grid(row=3, column=3, sticky="ew", padx=4)

        tk.Label(manual_box, text="Cast:", bg=SURFACE, fg=MUTED).grid(row=4, column=0, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_cast, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=32).grid(row=4, column=1, sticky="ew", padx=(4, 14), ipady=3)
        tk.Label(manual_box, text=("Episode Pic URL:" if is_ep_edit else "Poster URL:"), bg=SURFACE, fg=MUTED).grid(row=4, column=2, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_poster, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=18).grid(row=4, column=3, sticky="ew", padx=4, ipady=3)

        tk.Label(manual_box, text="Plot Overview:", bg=SURFACE, fg=MUTED).grid(row=5, column=0, sticky="nw", pady=4)
        ed_overview = tk.Text(manual_box, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, height=3, font=("Sans", 9), wrap=tk.WORD)
        ed_overview.grid(row=5, column=1, columnspan=3, sticky="ew", padx=4, pady=4)
        ed_overview.insert("1.0", item.get("overview") or "")
        manual_box.columnconfigure(1, weight=1)
        manual_box.columnconfigure(3, weight=1)

        def save_manual_meta() -> None:
            yr_s = ed_year.get().strip()
            rat_s = ed_rating.get().strip()
            entered_img = ed_poster.get().strip()
            payload = {
                "title": ed_title.get().strip() or item.get("title"),
                "releaseYear": int(yr_s) if yr_s.isdigit() else None,
                "communityRating": float(rat_s) if rat_s else None,
                "contentRating": ed_content_rating.get().strip(),
                "director": ed_director.get().strip(),
                "genres": [x.strip() for x in ed_genres.get().split(",") if x.strip()],
                "cast": [x.strip() for x in ed_cast.get().split(",") if x.strip()],
                "posterUrl": (item.get("posterUrl") or "") if is_ep_edit else entered_img,
                "backdropUrl": entered_img if is_ep_edit else (item.get("backdropUrl") or ""),
                "overview": ed_overview.get("1.0", tk.END).strip(),
                "providerName": "Manual Edit",
            }
            store.apply_item_metadata(item["id"], payload, manual=True)
            refresh_current_tab()
            dlg.destroy()

        def reset_to_auto() -> None:
            store.reset_item_metadata(item["id"])
            refresh_current_tab()
            dlg.destroy()

        btn_row = tk.Frame(manual_box, bg=SURFACE)
        btn_row.grid(row=6, column=0, columnspan=4, sticky="e", pady=(8, 0))
        PillButton(btn_row, text="Reset to Auto", command=reset_to_auto, bg_color=SURFACE_ALT, fg_color=MUTED, parent_bg=SURFACE, width=124, height=32, radius=16).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(btn_row, text="Save Metadata", command=save_manual_meta, bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, width=132, height=32, radius=16).pack(side=tk.LEFT)

    def open_subtitle_creator_dialog(item: dict) -> None:
        if not item:
            return
        dlg = tk.Toplevel(root)
        dlg.title(f"Create & Manage Subtitles — {item.get('title', '')}")
        dlg.geometry("780x620")
        dlg.minsize(680, 520)
        dlg.configure(bg=BG)
        dlg.transient(root)

        sub_res = store.get_item_subtitles(item["id"], fmt="vtt")
        has_subs = sub_res is not None
        init_txt = sub_res[0] if sub_res else "WEBVTT\n\n"
        lbl_hdr = tk.Label(
            dlg,
            text=(f"Active Subtitles: {sub_res[2]}" if sub_res else "No Subtitles Found — Create, Auto-Generate, or Import (.SRT / .VTT)"),
            bg=BG,
            fg=GREEN if has_subs else PURPLE,
            font=("Sans", 11, "bold"),
        )
        lbl_hdr.pack(anchor="w", padx=16, pady=(14, 8))

        cue_bar = tk.Frame(dlg, bg=SURFACE, padx=12, pady=10, highlightthickness=1, highlightbackground=BORDER)
        cue_bar.pack(fill=tk.X, padx=16, pady=(0, 10))
        var_st = tk.StringVar(value="00:00:00.000")
        var_en = tk.StringVar(value="00:00:04.000")
        var_line = tk.StringVar(value="")
        tk.Label(cue_bar, text="Start:", bg=SURFACE, fg=MUTED).pack(side=tk.LEFT)
        tk.Entry(cue_bar, textvariable=var_st, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=13).pack(side=tk.LEFT, padx=(4, 10), ipady=4)
        tk.Label(cue_bar, text="End:", bg=SURFACE, fg=MUTED).pack(side=tk.LEFT)
        tk.Entry(cue_bar, textvariable=var_en, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=13).pack(side=tk.LEFT, padx=(4, 10), ipady=4)
        tk.Entry(cue_bar, textvariable=var_line, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT).pack(side=tk.LEFT, fill=tk.X, expand=True, padx=(0, 10), ipady=4)

        txt_ed = tk.Text(dlg, bg=SURFACE, fg=TEXT, insertbackground=CYAN, relief=tk.FLAT, font=("Monospace", 10), padx=12, pady=10)
        txt_ed.pack(fill=tk.BOTH, expand=True, padx=16, pady=(0, 8))
        txt_ed.insert("1.0", init_txt)

        lbl_status = tk.Label(dlg, text="Edit WebVTT/SRT cues, Auto-Generate, or import an .SRT / .VTT file.", bg=BG, fg=MUTED, font=("Sans", 9))
        lbl_status.pack(anchor="w", padx=16, pady=(0, 8))

        def add_cue() -> None:
            line = var_line.get().strip()
            if not line:
                return
            st = var_st.get().strip() or "00:00:00.000"
            en = var_en.get().strip() or "00:00:04.000"
            cur = txt_ed.get("1.0", tk.END).rstrip()
            if not cur.upper().startswith("WEBVTT"):
                cur = "WEBVTT\n\n" + cur
            txt_ed.delete("1.0", tk.END)
            txt_ed.insert("1.0", f"{cur}\n\n{st} --> {en}\n{line}\n")
            var_line.set("")
            lbl_status.configure(text=f"Added cue at {st}", fg=CYAN)

        PillButton(cue_bar, text="+ Add Cue", command=add_cue, bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, width=96, height=30, radius=15).pack(side=tk.RIGHT)

        def auto_gen() -> None:
            lbl_status.configure(text="Inspecting embedded subtitle tracks & speech-to-text...", fg=CYAN)

            def worker() -> None:
                ok, res = store.generate_item_subtitles(item["id"])

                def finish() -> None:
                    if ok and res.get("vttContent"):
                        txt_ed.delete("1.0", tk.END)
                        txt_ed.insert("1.0", res["vttContent"])
                        lbl_hdr.configure(text=f"Active Subtitles: {res.get('subtitleLabel', 'Generated')}", fg=GREEN)
                        lbl_status.configure(text=res.get("message") or "Generated subtitles!", fg=GREEN)
                        refresh_current_tab()
                    else:
                        lbl_status.configure(text=res.get("error") or "Auto-generation unavailable.", fg=GOLD)

                root.after(0, finish)

            threading.Thread(target=worker, daemon=True).start()

        def import_file() -> None:
            from tkinter import filedialog
            picked = filedialog.askopenfilename(
                parent=dlg,
                title="Import .SRT or .VTT Subtitles",
                filetypes=[("Subtitle Files", "*.srt *.vtt *.ass *.ssa *.txt"), ("All Files", "*.*")],
            )
            if not picked:
                return
            try:
                raw = Path(picked).read_text(encoding="utf-8", errors="replace")
                txt_ed.delete("1.0", tk.END)
                txt_ed.insert("1.0", raw)
                lbl_status.configure(text=f"Loaded {Path(picked).name}. Click Save Subtitles.", fg=CYAN)
            except Exception as exc:
                lbl_status.configure(text=f"Import failed: {exc}", fg=GOLD)

        def save_subs() -> None:
            ok, res = store.save_item_subtitles(item["id"], txt_ed.get("1.0", tk.END), fmt="auto", label="Created Subtitles (VTT)")
            if ok:
                refresh_current_tab()
                dlg.destroy()
            else:
                lbl_status.configure(text=res.get("error") or "Failed to save subtitles.", fg=GOLD)

        foot = tk.Frame(dlg, bg=BG)
        foot.pack(fill=tk.X, padx=16, pady=(0, 14))
        PillButton(foot, text="Auto-Generate", command=auto_gen, bg_color=PURPLE, fg_color=TEXT, parent_bg=BG, width=132, height=34, radius=17).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(foot, text="Import .SRT/.VTT", command=import_file, bg_color=SURFACE_ALT, fg_color=TEXT, parent_bg=BG, border_color=BORDER, width=136, height=34, radius=17).pack(side=tk.LEFT)
        PillButton(foot, text="Close", command=dlg.destroy, bg_color=SURFACE_ALT, fg_color=MUTED, parent_bg=BG, border_color=BORDER, width=88, height=34, radius=17).pack(side=tk.RIGHT, padx=(8, 0))
        PillButton(foot, text="Save Subtitles", command=save_subs, bg_color=GREEN, fg_color=BG, parent_bg=BG, width=134, height=34, radius=17).pack(side=tk.RIGHT)

    def draw_cinema_card_canvas(
        parent,
        title: str,
        subtitle: str,
        badge_left: str = "",
        badge_right: str = "",
        rating: Optional[float] = None,
        progress_pct: float = 0.0,
        watched: bool = False,
        media_kind: str = "MOVIE",
        accent: str = CYAN,
        selected: bool = False,
        on_click: Optional[Callable[[], None]] = None,
        on_double_click: Optional[Callable[[], None]] = None,
        width: int = 166,
        poster_h: int = 212,
    ) -> tk.Canvas:
        total_h = poster_h + 52
        cv = tk.Canvas(parent, width=width, height=total_h, bg=BG, highlightthickness=0, bd=0, cursor="hand2")
        art_fill = SURFACE_CARD
        border_c = accent if selected else BORDER
        draw_round_rect(cv, 2, 2, width - 2, poster_h - 2, 12, fill=art_fill, outline=border_c, width=2 if selected else 1)

        # Subtle top glow arc & studio vector glyph
        cx, cy = width // 2, (poster_h // 2) - 8
        cv.create_oval(cx - 32, cy - 32, cx + 32, cy + 32, fill="#19243D", outline="#28385C", width=1)
        if media_kind in ("SERIES", "EPISODE"):
            cv.create_rectangle(cx - 14, cy - 8, cx + 14, cy + 12, outline=PURPLE, width=2)
            cv.create_line(cx - 8, cy - 15, cx, cy - 8, cx + 8, cy - 15, fill=PURPLE, width=2)
        elif media_kind == "GAME":
            cv.create_rectangle(cx - 15, cy - 8, cx + 15, cy + 10, outline=GOLD, width=2)
            cv.create_line(cx - 8, cy - 2, cx - 8, cy + 4, fill=GOLD, width=2)
            cv.create_line(cx - 11, cy + 1, cx - 5, cy + 1, fill=GOLD, width=2)
            cv.create_oval(cx + 5, cy - 2, cx + 9, cy + 2, fill=GOLD, outline="")
        elif media_kind == "AUDIO":
            cv.create_line(cx - 6, cy + 10, cx - 6, cy - 10, cx + 10, cy - 13, cx + 10, cy + 7, fill=GREEN, width=2)
            cv.create_oval(cx - 12, cy + 6, cx - 4, cy + 14, fill=GREEN, outline="")
            cv.create_oval(cx + 4, cy + 3, cx + 12, cy + 11, fill=GREEN, outline="")
        else:
            cv.create_rectangle(cx - 14, cy - 12, cx + 14, cy + 12, outline=CYAN, width=2)
            cv.create_polygon(cx - 5, cy - 6, cx + 7, cy, cx - 5, cy + 6, fill=CYAN, outline="")

        cv.create_text(
            width // 2,
            cy + 48,
            text=(title[:20] + "...") if len(title) > 22 else title,
            fill=MUTED,
            font=("Sans", 8, "bold"),
            width=width - 20,
            justify="center",
        )

        if watched:
            draw_round_rect(cv, 10, 10, 32, 32, 11, fill=GREEN, outline="")
            cv.create_text(21, 21, text="✓", fill=BG, font=("Sans", 9, "bold"))
        elif badge_left:
            draw_round_rect(cv, 10, 10, min(width - 14, 18 + len(badge_left) * 6), 30, 10, fill="#0B101C", outline=BORDER)
            cv.create_text(16, 20, text=badge_left, fill=TEXT, font=("Sans", 7, "bold"), anchor="w")

        if rating is not None:
            rt = f"★ {float(rating):.1f}"
            draw_round_rect(cv, 10, poster_h - 30, 62, poster_h - 10, 10, fill="#0B101C", outline=BORDER)
            cv.create_text(36, poster_h - 20, text=rt, fill=GOLD, font=("Sans", 8, "bold"))
        elif badge_right:
            bw = min(width - 20, 18 + len(badge_right) * 6)
            draw_round_rect(cv, width - bw - 10, poster_h - 30, width - 10, poster_h - 10, 10, fill="#2A1E4D", outline=PURPLE)
            cv.create_text(width - 10 - bw // 2, poster_h - 20, text=badge_right, fill=TEXT, font=("Sans", 7, "bold"))

        if progress_pct > 1:
            fill_w = int((width - 20) * min(1.0, progress_pct / 100.0))
            cv.create_rectangle(10, poster_h - 8, width - 10, poster_h - 4, fill="#26334D", outline="")
            if fill_w > 2:
                cv.create_rectangle(10, poster_h - 8, 10 + fill_w, poster_h - 4, fill=CYAN, outline="")

        cv.create_text(
            4,
            poster_h + 14,
            text=(title[:21] + "...") if len(title) > 23 else title,
            fill=accent if selected else TEXT,
            font=("Sans", 9, "bold"),
            anchor="w",
        )
        cv.create_text(
            4,
            poster_h + 33,
            text=(subtitle[:24] + "...") if len(subtitle) > 26 else subtitle,
            fill=MUTED,
            font=("Sans", 8),
            anchor="w",
        )

        if on_click:
            cv.bind("<Button-1>", lambda _e: on_click())
        if on_double_click:
            cv.bind("<Double-Button-1>", lambda _e: on_double_click())
        return cv

    def render_cinema_cards(items: List[dict], accent: str = CYAN) -> None:
        query = state_ui["search"].get().strip().lower()
        if query:
            items = [
                x
                for x in items
                if query in x["title"].lower()
                or query in (x.get("subtitle") or "").lower()
                or query in (x.get("seriesName") or "").lower()
                or query in (x.get("overview") or "").lower()
            ]

        split = tk.Frame(content, bg=BG)
        split.pack(fill=tk.BOTH, expand=True)

        grid_shell = tk.Frame(split, bg=BG)
        grid_shell.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)

        preview = tk.Frame(split, bg=SURFACE, width=292, highlightthickness=1, highlightbackground=BORDER)
        preview.pack(side=tk.RIGHT, fill=tk.Y, padx=(14, 0))
        preview.pack_propagate(False)
        preview_inner = tk.Frame(preview, bg=SURFACE, padx=16, pady=14)
        preview_inner.pack(fill=tk.BOTH, expand=True)

        lbl_prev_kicker = tk.Label(preview_inner, text="DETAILS INSPECTOR", bg=SURFACE, fg=accent, font=("Sans", 8, "bold"))
        lbl_prev_kicker.pack(anchor="w")
        lbl_prev_title = tk.Label(preview_inner, text="Select a poster", bg=SURFACE, fg=TEXT, font=("Sans", 13, "bold"), wraplength=256, justify="left")
        lbl_prev_title.pack(anchor="w", pady=(6, 4))
        lbl_prev_meta = tk.Label(preview_inner, text="Click any card to inspect IMDb metadata or double-click to play.", bg=SURFACE, fg=MUTED, font=("Sans", 9), wraplength=256, justify="left")
        lbl_prev_meta.pack(anchor="w", pady=(0, 10))
        lbl_prev_plot = tk.Label(preview_inner, text="", bg=SURFACE, fg="#CBD5E1", font=("Sans", 9), wraplength=256, justify="left")
        lbl_prev_plot.pack(anchor="w", pady=(0, 10))
        lbl_prev_credits = tk.Label(preview_inner, text="", bg=SURFACE, fg=SKY, font=("Sans", 8, "bold"), wraplength=256, justify="left")
        lbl_prev_credits.pack(anchor="w")

        prev_actions = tk.Frame(preview_inner, bg=SURFACE)
        prev_actions.pack(side=tk.BOTTOM, fill=tk.X, pady=(10, 0))

        def get_selected() -> Optional[dict]:
            sel_id = state_ui.get("selected_item")
            if sel_id:
                for it in items:
                    if it.get("id") == sel_id:
                        return it
            return items[0] if items else None

        def update_inspector(it: Optional[dict]) -> None:
            if not it:
                return
            state_ui["selected_item"] = it.get("id")
            lbl_prev_title.configure(text=it.get("title") or "Untitled")
            bits = [it.get("mediaType", "")]
            if it.get("releaseYear"):
                bits.append(str(it["releaseYear"]))
            if it.get("communityRating") is not None:
                bits.append(f"★ {float(it['communityRating']):.1f}")
            if it.get("durationMs"):
                bits.append(_format_ms(it["durationMs"]))
            lbl_prev_meta.configure(text=" · ".join([b for b in bits if b]), fg=CYAN)
            lbl_prev_plot.configure(text=(it.get("overview") or "No plot synopsis matched yet. Click Fix Match to pull IMDb/TMDb info.")[:360])
            cr_parts = []
            if it.get("director"):
                cr_parts.append(f"Director: {it['director']}")
            if it.get("cast"):
                cr_parts.append(f"Cast: {', '.join(it['cast'][:5])}")
            lbl_prev_credits.configure(text="\n".join(cr_parts))

        PillButton(
            prev_actions,
            text="▶  Play Media",
            command=lambda: get_selected() and play_item(get_selected()),
            bg_color=CYAN,
            fg_color=BG,
            parent_bg=SURFACE,
            border_color=CYAN,
            width=256,
            height=36,
            radius=18,
        ).pack(pady=(0, 8))

        sub_btn_row1 = tk.Frame(prev_actions, bg=SURFACE)
        sub_btn_row1.pack(fill=tk.X, pady=(0, 6))
        PillButton(
            sub_btn_row1,
            text="Fix Match",
            command=lambda: get_selected() and open_fix_metadata_dialog(get_selected()),
            bg_color=SURFACE_ALT,
            fg_color=TEXT,
            parent_bg=SURFACE,
            border_color=BORDER,
            width=124,
            height=30,
            radius=15,
        ).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(
            sub_btn_row1,
            text="Web Player",
            command=lambda: get_selected() and open_browser_theater(f"{scheme_hdr}://127.0.0.1:{store.port}/#play={get_selected()['id']}"),
            bg_color=SURFACE_ALT,
            fg_color=CYAN,
            parent_bg=SURFACE,
            border_color=BORDER,
            width=124,
            height=30,
            radius=15,
        ).pack(side=tk.LEFT)

        sub_btn_row2 = tk.Frame(prev_actions, bg=SURFACE)
        sub_btn_row2.pack(fill=tk.X, pady=(0, 6))
        PillButton(
            sub_btn_row2,
            text="Favorite",
            command=lambda: (
                get_selected()
                and (
                    store.toggle_favorite(get_selected()["id"], not get_selected().get("isFavorite")),
                    refresh_current_tab(),
                )
            ),
            bg_color=SURFACE_ALT,
            fg_color=GOLD,
            parent_bg=SURFACE,
            border_color=BORDER,
            width=124,
            height=30,
            radius=15,
        ).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(
            sub_btn_row2,
            text="Watched",
            command=lambda: (
                get_selected()
                and (
                    store.set_watched(
                        get_selected()["id"],
                        "UNWATCHED" if get_selected().get("watchStatus") == "WATCHED" else "WATCHED",
                    ),
                    refresh_current_tab(),
                )
            ),
            bg_color=SURFACE_ALT,
            fg_color=GREEN,
            parent_bg=SURFACE,
            border_color=BORDER,
            width=124,
            height=30,
            radius=15,
        ).pack(side=tk.LEFT)

        btn_subs_insp = PillButton(
            prev_actions,
            text="Create / Manage Subtitles",
            command=lambda: get_selected() and open_subtitle_creator_dialog(get_selected()),
            bg_color=SURFACE_ALT,
            fg_color=PURPLE,
            parent_bg=SURFACE,
            border_color=PURPLE,
            width=256,
            height=30,
            radius=15,
        )
        btn_subs_insp.pack(fill=tk.X)

        if not items:
            empty_box = tk.Frame(grid_shell, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER, padx=24, pady=36)
            empty_box.pack(fill=tk.X, pady=10)
            tk.Label(
                empty_box,
                text="No matching media files found. Add a media folder or adjust your search.",
                bg=SURFACE,
                fg=MUTED,
                font=("Sans", 10),
            ).pack()
            return

        grid_canvas = tk.Canvas(grid_shell, bg=BG, highlightthickness=0, bd=0)
        sb = tk.Scrollbar(grid_shell, orient="vertical", command=grid_canvas.yview)
        grid_inner = tk.Frame(grid_canvas, bg=BG)
        grid_canvas.configure(yscrollcommand=sb.set)
        sb.pack(side=tk.RIGHT, fill=tk.Y)
        grid_canvas.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)
        win_id = grid_canvas.create_window((0, 0), window=grid_inner, anchor="nw")

        card_widgets: List[Tuple[str, tk.Canvas]] = []

        def layout_cards(event_width: int) -> None:
            cols = max(2, (max(380, event_width) - 16) // 180)
            for idx, (_cid, w) in enumerate(card_widgets):
                r, c = divmod(idx, cols)
                w.grid(row=r, column=c, padx=(0, 14), pady=(0, 16), sticky="nw")
            grid_inner.update_idletasks()
            grid_canvas.configure(scrollregion=grid_canvas.bbox("all"))

        def select_card(item_obj: dict) -> None:
            state_ui["selected_item"] = item_obj.get("id")
            update_inspector(item_obj)
            # Re-render cards to reflect border focus cleanly
            for wid, cw in card_widgets:
                pass
            lbl_now_playing.configure(text=f"Selected: {item_obj.get('title', '')}", fg=MUTED)

        for it in items:
            dur = _format_ms(it.get("durationMs", 0))
            yr = str(it["releaseYear"]) if it.get("releaseYear") else ""
            sub_txt = " · ".join([x for x in (yr, it.get("codecBadge") or it.get("mediaType"), dur) if x])
            prog = 0.0
            if (it.get("durationMs") or 0) > 0 and (it.get("playbackPositionMs") or 0) > 0:
                prog = min(100.0, (it["playbackPositionMs"] / float(it["durationMs"])) * 100.0)
            cw = draw_cinema_card_canvas(
                grid_inner,
                title=it.get("title") or "Untitled",
                subtitle=sub_txt,
                badge_left=it.get("codecBadge") or it.get("mediaType") or "",
                rating=it.get("communityRating"),
                progress_pct=prog,
                watched=it.get("watchStatus") == "WATCHED",
                media_kind=it.get("mediaType") or "MOVIE",
                accent=accent,
                selected=(state_ui.get("selected_item") == it.get("id")),
                on_click=lambda obj=it: select_card(obj),
                on_double_click=lambda obj=it: play_item(obj),
            )
            card_widgets.append((it.get("id") or "", cw))

        grid_canvas.bind("<Configure>", lambda e: layout_cards(e.width))
        grid_inner.bind("<Configure>", lambda _e: grid_canvas.configure(scrollregion=grid_canvas.bbox("all")))
        layout_cards(grid_shell.winfo_width() or 720)
        update_inspector(get_selected())

    def render_home() -> None:
        clear_content()
        items = get_profile_filtered_items()
        movies_cnt = sum(1 for x in items if x["mediaType"] in ("MOVIE", "VIDEO"))
        tv_cnt = sum(1 for x in items if x["mediaType"] in ("EPISODE", "SERIES"))
        games_cnt = sum(1 for x in items if x["mediaType"] == "GAME")
        music_cnt = sum(1 for x in items if x["mediaType"] == "AUDIO")

        in_prog = sorted(
            [x for x in items if (x.get("playbackPositionMs") or 0) > 5000 and x.get("watchStatus") != "WATCHED"],
            key=lambda x: x.get("lastPlayedAt", 0),
            reverse=True,
        )
        recent = sorted(items, key=lambda x: x.get("addedAt", 0), reverse=True)
        featured = (in_prog or recent or [None])[0]

        top_row = tk.Frame(content, bg=BG)
        top_row.pack(fill=tk.X, pady=(0, 14))

        hero = tk.Frame(top_row, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER, padx=22, pady=18)
        hero.pack(side=tk.LEFT, fill=tk.BOTH, expand=True, padx=(0, 14))

        kicker_txt = "CONTINUE WATCHING" if (in_prog and featured == in_prog[0]) else "FEATURED SPOTLIGHT"
        tk.Label(hero, text=f"●  {kicker_txt}", bg=SURFACE, fg=CYAN, font=("Sans", 8, "bold")).pack(anchor="w")
        hero_title = featured["title"] if featured else store.server_name
        tk.Label(hero, text=hero_title, bg=SURFACE, fg=TEXT, font=("Sans", 20, "bold"), wraplength=540, justify="left").pack(anchor="w", pady=(4, 4))

        if featured:
            meta_txt = " · ".join(
                [x for x in (
                    f"★ {float(featured['communityRating']):.1f} IMDb" if featured.get("communityRating") else "",
                    str(featured["releaseYear"]) if featured.get("releaseYear") else "",
                    featured.get("codecBadge") or "",
                    ", ".join((featured.get("genres") or [])[:2]),
                ) if x]
            )
            if meta_txt:
                tk.Label(hero, text=meta_txt, bg=SURFACE, fg=GOLD, font=("Sans", 9, "bold")).pack(anchor="w", pady=(0, 4))
            desc_txt = featured.get("overview") or "Ready for instant playback in native player or Obsidian Web Theater."
        else:
            desc_txt = "Add your Movies, TV Shows, Games, or Music folders to populate posters and stream to Android."
        tk.Label(hero, text=desc_txt[:220], bg=SURFACE, fg=MUTED, wraplength=560, justify="left", font=("Sans", 9.5)).pack(anchor="w", pady=(2, 12))

        btns = tk.Frame(hero, bg=SURFACE)
        btns.pack(anchor="w")
        if featured:
            PillButton(btns, text="▶  Play Featured", command=lambda it=featured: play_item(it), bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, border_color=CYAN, width=136, height=34, radius=17).pack(side=tk.LEFT, padx=(0, 8))
            PillButton(btns, text="More Info", command=lambda it=featured: open_fix_metadata_dialog(it), bg_color=SURFACE_ALT, fg_color=TEXT, parent_bg=SURFACE, border_color=BORDER, width=104, height=34, radius=17).pack(side=tk.LEFT, padx=(0, 8))
        else:
            PillButton(btns, text="+ Add Media Folder", command=add_folder_via_dialog, bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, border_color=CYAN, width=152, height=34, radius=17).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(btns, text="Open Web Studio", command=open_browser_theater, bg_color=SURFACE_ALT, fg_color=CYAN, parent_bg=SURFACE, border_color=BORDER, width=136, height=34, radius=17).pack(side=tk.LEFT)

        # Compact Pair Android QR Card on right
        qr_card = tk.Frame(top_row, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER, padx=16, pady=12)
        qr_card.pack(side=tk.RIGHT, fill=tk.Y)
        tk.Label(qr_card, text="PAIR ANDROID QR", bg=SURFACE, fg=MUTED, font=("Sans", 8, "bold")).pack()
        qr_canvas = tk.Canvas(qr_card, width=132, height=132, bg="#FFFFFF", highlightthickness=1, highlightbackground=BORDER)
        qr_canvas.pack(pady=6)
        draw_qr_on_canvas(qr_canvas, current_pair_uri())

        code = store.quick_code
        lbl_code = tk.Label(qr_card, text=f"{code[:3]} {code[3:]}", bg=SURFACE, fg=GREEN, font=("Monospace", 15, "bold"))
        lbl_code.pack()
        tk.Label(qr_card, text=f"LAN: {lan_primary}", bg=SURFACE, fg=MUTED, font=("Monospace", 8)).pack(pady=(2, 0))
        if getattr(store, "remote_access_tailscale_enabled", False):
            ts_ip_home = getattr(store, "tailscale_ipv4", "")
            ts_text_home = (
                f"Tailscale: {ts_ip_home}:{store.port}"
                if ts_ip_home
                else ("Tailscale: sudo tailscale up" if getattr(store, "tailscale_installed", False) else "Tailscale: Not installed")
            )
            tk.Label(
                qr_card,
                text=ts_text_home,
                bg=SURFACE,
                fg=GREEN if ts_ip_home else GOLD,
                font=("Monospace", 8, "bold" if ts_ip_home else "normal"),
            ).pack(pady=(1, 0))

        def do_new_code() -> None:
            new_c = store.refresh_quick_code()
            lbl_code.configure(text=f"{new_c[:3]} {new_c[3:]}")
            draw_qr_on_canvas(qr_canvas, current_pair_uri())

        PillButton(qr_card, text="New Code", command=do_new_code, bg_color=SURFACE_ALT, fg_color=TEXT, parent_bg=SURFACE, border_color=BORDER, width=116, height=26, radius=13).pack(pady=(6, 0))

        # Quick Category Pills Strip
        chip_row = tk.Frame(content, bg=BG)
        chip_row.pack(fill=tk.X, pady=(0, 12))
        for tab_k, label_txt, cnt_val in (
            ("movies", "Movies", movies_cnt),
            ("tv", "TV Shows", tv_cnt),
            ("games", "Games", games_cnt),
            ("music", "Music", music_cnt),
        ):
            PillButton(
                chip_row,
                text=f"{label_txt}  ({cnt_val})",
                command=lambda tk_name=tab_k: switch_tab(tk_name),
                bg_color=SURFACE_CARD,
                fg_color=TEXT,
                parent_bg=BG,
                border_color=BORDER,
                width=126,
                height=30,
                radius=15,
            ).pack(side=tk.LEFT, padx=(0, 8))

        tk.Label(content, text="Continue Watching", bg=BG, fg=TEXT, font=("Sans", 13, "bold")).pack(
            anchor="w", pady=(0, 8)
        )
        if in_prog:
            render_cinema_cards(in_prog[:24], accent=CYAN)
        else:
            empty_cw = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER, padx=20, pady=22)
            empty_cw.pack(fill=tk.X)
            msg = (
                "Nothing in progress right now. Choose Movies, TV Shows, Games, or Music above to start watching."
                if items
                else "Your library is empty. Click '+ Add Media Folder' above to add Movies, TV Shows, Games, or Music."
            )
            tk.Label(empty_cw, text=msg, bg=SURFACE, fg=MUTED, font=("Sans", 10)).pack(anchor="w")

    def render_category(title: str, predicate: Callable[[dict], bool], accent: str = CYAN) -> None:
        clear_content()
        items = [x for x in get_profile_filtered_items() if predicate(x)]
        hdr = tk.Frame(content, bg=BG)
        hdr.pack(fill=tk.X, pady=(0, 10))
        tk.Label(hdr, text=f"{title}  ({len(items)})", bg=BG, fg=TEXT, font=("Sans", 16, "bold")).pack(side=tk.LEFT)
        render_cinema_cards(items, accent=accent)

    def add_folder_via_dialog() -> None:
        chosen = filedialog.askdirectory(title="Select Movies, TV Shows, or Music folder")
        if chosen:
            store.add_folder(chosen)
            refresh_current_tab()

    def render_folders_tab() -> None:
        clear_content()
        hdr_row = tk.Frame(content, bg=BG)
        hdr_row.pack(fill=tk.X, pady=(0, 12))
        tk.Label(hdr_row, text="Folders & Android Pairing", bg=BG, fg=TEXT, font=("Sans", 16, "bold")).pack(side=tk.LEFT)
        PillButton(
            hdr_row,
            text="Open Settings (HTTPS, Updates)",
            command=lambda: switch_tab("settings"),
            bg_color=SURFACE_ALT,
            fg_color=CYAN,
            parent_bg=BG,
            border_color=BORDER,
            width=220,
            height=32,
            radius=16,
        ).pack(side=tk.RIGHT)

        net_box = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER, padx=14, pady=10)
        net_box.pack(fill=tk.X, pady=(0, 10))
        ts_snap_fld = store.get_tailscale_snapshot() if hasattr(store, "get_tailscale_snapshot") else {}
        ts_ip_fld = ts_snap_fld.get("tailscaleIp") or ""
        ts_enabled_fld = bool(ts_snap_fld.get("enabled", False))
        net_left = tk.Frame(net_box, bg=SURFACE)
        net_left.pack(side=tk.LEFT, fill=tk.X, expand=True)
        tk.Label(net_left, text=f"Local Wi-Fi URL:  {lan_primary}", bg=SURFACE, fg=TEXT, font=("Monospace", 9.5, "bold")).pack(anchor="w")
        if ts_enabled_fld:
            ts_lbl_txt = f"Tailscale IP:  {ts_ip_fld}  ({ts_snap_fld.get('tailscaleUrl')})" if ts_ip_fld else f"Tailscale:  {ts_snap_fld.get('status') or 'Run: sudo tailscale up'}"
            tk.Label(net_left, text=ts_lbl_txt, bg=SURFACE, fg=GREEN if ts_ip_fld else GOLD, font=("Monospace", 9)).pack(anchor="w", pady=(2, 0))
        else:
            tk.Label(net_left, text="Remote Access (Tailscale): Off — enable in Settings to stream over cellular/remote Wi-Fi", bg=SURFACE, fg=MUTED, font=("Sans", 8.5)).pack(anchor="w", pady=(2, 0))
        net_right = tk.Frame(net_box, bg=SURFACE)
        net_right.pack(side=tk.RIGHT)
        if ts_ip_fld and ts_enabled_fld:
            PillButton(net_right, text="Copy Tailscale IP", command=lambda v=ts_ip_fld: copy_to_clipboard(v, "Tailscale IP"), bg_color=SURFACE_ALT, fg_color=GREEN, parent_bg=SURFACE, border_color=BORDER, width=136, height=28, radius=14).pack(side=tk.LEFT, padx=(0, 6))
        PillButton(net_right, text="Configure Tailscale", command=lambda: switch_tab("settings"), bg_color=SURFACE_ALT, fg_color=CYAN, parent_bg=SURFACE, border_color=BORDER, width=136, height=28, radius=14).pack(side=tk.LEFT)

        fld_box = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER)
        fld_box.pack(fill=tk.BOTH, expand=True)

        lb_folders = tk.Listbox(fld_box, bg=SURFACE, fg=TEXT, selectbackground=SURFACE_ALT, selectforeground=CYAN, relief=tk.FLAT, font=("Sans", 10))
        lb_folders.pack(side=tk.LEFT, fill=tk.BOTH, expand=True, padx=12, pady=12)
        for f in store.folders:
            lb_folders.insert(tk.END, f)

        fld_btns = tk.Frame(fld_box, bg=SURFACE, padx=14, pady=14)
        fld_btns.pack(side=tk.RIGHT, fill=tk.Y)
        PillButton(fld_btns, text="+ Add Folder", command=add_folder_via_dialog, bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, border_color=CYAN, width=148, height=34, radius=17).pack(pady=(0, 8))
        PillButton(
            fld_btns,
            text="Remove Selected",
            command=lambda: (
                lb_folders.curselection()
                and (store.remove_folder(store.folders[lb_folders.curselection()[0]]), refresh_current_tab())
            ),
            bg_color=SURFACE_ALT,
            fg_color=CORAL,
            parent_bg=SURFACE,
            border_color=BORDER,
            width=148,
            height=34,
            radius=17,
        ).pack(pady=(0, 8))
        PillButton(fld_btns, text="Rescan Library", command=lambda: (store.scan_library(), refresh_current_tab()), bg_color=SURFACE_ALT, fg_color=TEXT, parent_bg=SURFACE, border_color=BORDER, width=148, height=34, radius=17).pack()

    def render_settings_tab() -> None:
        clear_content()
        tk.Label(content, text="Desktop App & Server Settings", bg=BG, fg=TEXT, font=("Sans", 16, "bold")).pack(
            anchor="w", pady=(0, 10)
        )

        canvas = tk.Canvas(content, bg=BG, highlightthickness=0, bd=0)
        sb_set = tk.Scrollbar(content, orient="vertical", command=canvas.yview)
        scroll_inner = tk.Frame(canvas, bg=BG)
        scroll_inner.bind("<Configure>", lambda _e: canvas.configure(scrollregion=canvas.bbox("all")))
        win_id = canvas.create_window((0, 0), window=scroll_inner, anchor="nw")
        canvas.bind("<Configure>", lambda e: canvas.itemconfigure(win_id, width=e.width))
        canvas.configure(yscrollcommand=sb_set.set)
        sb_set.pack(side=tk.RIGHT, fill=tk.Y)
        canvas.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)

        # Card 1: HTTPS / TLS Encryption
        https_shell = tk.Frame(scroll_inner, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER)
        https_shell.pack(fill=tk.X, pady=(0, 12))
        https_cfg = tk.Frame(https_shell, bg=SURFACE, padx=18, pady=14)
        https_cfg.pack(fill=tk.X)

        tls_status = "HTTPS ACTIVE" if getattr(store, "https_active", False) else ("HTTPS Configured (restart required)" if store.use_https else "HTTP Mode")
        tk.Label(
            https_cfg,
            text=f"HTTPS / TLS Encryption   ·   {tls_status}",
            bg=SURFACE,
            fg=GREEN if getattr(store, "https_active", False) else CYAN,
            font=("Sans", 10.5, "bold"),
        ).grid(row=0, column=0, columnspan=4, sticky="w", pady=(0, 8))

        tk.Checkbutton(
            https_cfg,
            text="Enable HTTPS (TLS) for LootStream server & Web Theater",
            variable=state_ui["use_https"],
            bg=SURFACE,
            fg=TEXT,
            selectcolor=SURFACE_ALT,
            activebackground=SURFACE,
            activeforeground=TEXT,
        ).grid(row=1, column=0, columnspan=3, sticky="w", pady=(0, 6))

        tk.Label(https_cfg, text="Cert (.pem):", bg=SURFACE, fg=MUTED).grid(row=2, column=0, sticky="w", padx=(0, 6))
        tk.Entry(https_cfg, textvariable=state_ui["https_cert_path"], bg=SURFACE_ALT, fg=TEXT, width=32, relief=tk.FLAT).grid(row=2, column=1, padx=(0, 12), ipady=4)
        tk.Label(https_cfg, text="Key (.pem):", bg=SURFACE, fg=MUTED).grid(row=2, column=2, sticky="w", padx=(0, 6))
        tk.Entry(https_cfg, textvariable=state_ui["https_key_path"], bg=SURFACE_ALT, fg=TEXT, width=32, relief=tk.FLAT).grid(row=2, column=3, ipady=4)

        def generate_tls_cert_action() -> None:
            ok_c, c_out, k_out, msg_c = ensure_self_signed_tls_cert(
                store.state_path,
                state_ui["https_cert_path"].get().strip(),
                state_ui["https_key_path"].get().strip(),
                force_regenerate=True,
            )
            if ok_c:
                state_ui["https_cert_path"].set(c_out)
                state_ui["https_key_path"].set(k_out)
                state_ui["use_https"].set(True)
            messagebox.showinfo("LootStream HTTPS", msg_c)
            refresh_current_tab()

        def save_all_settings_action(restart_if_needed: bool = False) -> None:
            raw_port = state_ui["port"].get().strip()
            port_val = int(raw_port) if raw_port.isdigit() else None
            res_u = store.update_config(
                server_name=state_ui["server_name"].get().strip(),
                pin=state_ui["pin"].get().strip(),
                port=port_val,
                use_https=bool(state_ui["use_https"].get()),
                https_cert_path=state_ui["https_cert_path"].get().strip(),
                https_key_path=state_ui["https_key_path"].get().strip(),
                retroarch_path=state_ui["retroarch_path"].get().strip(),
                retroarch_cores_dir=state_ui["retroarch_cores_dir"].get().strip(),
                prefer_native_retroarch=bool(state_ui["prefer_native_retroarch"].get()),
                udp_discovery_enabled=bool(state_ui["udp_discovery"].get()),
                auto_web_fallback=bool(state_ui["auto_web_fallback"].get()),
                prefer_web_player=bool(state_ui["prefer_web_player"].get()),
                remote_access_tailscale_enabled=bool(state_ui["remote_access_tailscale"].get()),
            )
            state_ui["pin"].set("")
            if restart_if_needed and res_u.get("restartRequired") and getattr(store, "_relaunch_callback", None):
                messagebox.showinfo("LootStream Settings", "Restarting LootStream with new HTTPS / Port settings...")
                store._relaunch_callback()
                return
            msg = res_u.get("message") or "Saved settings."
            if res_u.get("restartRequired"):
                msg += "\nClick 'Save & Apply Restart' or relaunch to bind the updated port/HTTPS scheme."
            messagebox.showinfo("LootStream Settings", msg)
            refresh_current_tab()

        tls_btns = tk.Frame(https_cfg, bg=SURFACE)
        tls_btns.grid(row=3, column=0, columnspan=4, sticky="w", pady=(10, 0))
        PillButton(tls_btns, text="Generate Self-Signed Cert", command=generate_tls_cert_action, bg_color=SURFACE_ALT, fg_color=GREEN, parent_bg=SURFACE, border_color=BORDER, width=188, height=30, radius=15).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(tls_btns, text="Save & Apply Restart", command=lambda: save_all_settings_action(True), bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, border_color=CYAN, width=164, height=30, radius=15).pack(side=tk.LEFT)

        # Card 2: Server, Port, PIN & Discovery
        cfg_shell = tk.Frame(scroll_inner, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER)
        cfg_shell.pack(fill=tk.X, pady=(0, 12))
        cfg = tk.Frame(cfg_shell, bg=SURFACE, padx=18, pady=14)
        cfg.pack(fill=tk.X)

        tk.Label(cfg, text="Host Name:", bg=SURFACE, fg=MUTED).grid(row=0, column=0, sticky="w", padx=(0, 6))
        tk.Entry(cfg, textvariable=state_ui["server_name"], bg=SURFACE_ALT, fg=TEXT, width=22, relief=tk.FLAT).grid(row=0, column=1, padx=(0, 12), ipady=4)
        tk.Label(cfg, text="Port:", bg=SURFACE, fg=MUTED).grid(row=0, column=2, sticky="w", padx=(0, 6))
        tk.Entry(cfg, textvariable=state_ui["port"], bg=SURFACE_ALT, fg=TEXT, width=8, relief=tk.FLAT).grid(row=0, column=3, padx=(0, 12), ipady=4)
        pin_label = "New PIN (active):" if store.pin else "Pairing PIN (opt.):"
        tk.Label(cfg, text=pin_label, bg=SURFACE, fg=MUTED).grid(row=0, column=4, sticky="w", padx=(0, 6))
        tk.Entry(cfg, textvariable=state_ui["pin"], show="*", bg=SURFACE_ALT, fg=TEXT, width=14, relief=tk.FLAT).grid(row=0, column=5, padx=(0, 10), ipady=4)

        def clear_pin_cfg() -> None:
            store.update_config(clear_pin=True)
            state_ui["pin"].set("")
            messagebox.showinfo("LootStream Host", "Cleared manual pairing PIN.")
            refresh_current_tab()

        tk.Checkbutton(
            cfg,
            text="Enable UDP LAN discovery beacon (port 8766)",
            variable=state_ui["udp_discovery"],
            bg=SURFACE,
            fg=TEXT,
            selectcolor=SURFACE_ALT,
            activebackground=SURFACE,
            activeforeground=TEXT,
        ).grid(row=1, column=0, columnspan=4, sticky="w", pady=(8, 0))

        srv_btns = tk.Frame(cfg, bg=SURFACE)
        srv_btns.grid(row=1, column=4, columnspan=2, sticky="e", pady=(8, 0))
        PillButton(srv_btns, text="Save Settings", command=lambda: save_all_settings_action(False), bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, border_color=CYAN, width=118, height=30, radius=15).pack(side=tk.LEFT, padx=(0, 6))
        if store.pin:
            PillButton(srv_btns, text="Clear PIN", command=clear_pin_cfg, bg_color=SURFACE_ALT, fg_color=TEXT, parent_bg=SURFACE, border_color=BORDER, width=96, height=30, radius=15).pack(side=tk.LEFT)

        # Card 2.5: Remote Access (Tailscale)
        ts_snap_cfg = store.get_tailscale_snapshot() if hasattr(store, "get_tailscale_snapshot") else {}
        ts_ip_cfg = ts_snap_cfg.get("tailscaleIp") or ""
        ts_auth_cfg = ts_snap_cfg.get("authUrl") or ""
        ts_dl_cfg = ts_snap_cfg.get("downloadUrl") or "https://tailscale.com/download/linux"
        ts_shell = tk.Frame(scroll_inner, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER)
        ts_shell.pack(fill=tk.X, pady=(0, 12))
        ts_cfg = tk.Frame(ts_shell, bg=SURFACE, padx=18, pady=14)
        ts_cfg.pack(fill=tk.X)

        ts_hdr_badge = (
            f"CONNECTED · {ts_ip_cfg}"
            if ts_ip_cfg
            else ("OFF" if not state_ui["remote_access_tailscale"].get() else "ACTION NEEDED")
        )
        tk.Label(
            ts_cfg,
            text=f"Remote Access (Tailscale)   ·   {ts_hdr_badge}",
            bg=SURFACE,
            fg=GREEN if ts_ip_cfg else (GOLD if state_ui["remote_access_tailscale"].get() else MUTED),
            font=("Sans", 10.5, "bold"),
        ).pack(anchor="w", pady=(0, 4))

        def toggle_tailscale_cfg() -> None:
            is_on = bool(state_ui["remote_access_tailscale"].get())
            store.update_config(remote_access_tailscale_enabled=is_on)
            refresh_sidebar_tailscale_label()
            if is_on:
                refresh_tailscale_ui_async(trigger_up=False)
            else:
                refresh_current_tab()

        tk.Checkbutton(
            ts_cfg,
            text="Enable Remote Access (Tailscale) — include 100.x.y.z IP in QR & enforce token auth",
            variable=state_ui["remote_access_tailscale"],
            command=toggle_tailscale_cfg,
            bg=SURFACE,
            fg=TEXT,
            selectcolor=SURFACE_ALT,
            activebackground=SURFACE,
            activeforeground=TEXT,
        ).pack(anchor="w")

        ts_status_txt = ts_snap_cfg.get("status") or "Checking Tailscale..."
        tk.Label(
            ts_cfg,
            text=f"Status: {ts_status_txt}",
            bg=SURFACE,
            fg=GREEN if ts_ip_cfg else (CORAL if not ts_snap_cfg.get("installed", True) else GOLD),
            font=("Sans", 9),
            wraplength=720,
            justify="left",
        ).pack(anchor="w", pady=(4, 4))

        if ts_ip_cfg:
            tk.Label(
                ts_cfg,
                text=f"Local IP: {lan_primary}   |   Tailscale URL: {ts_snap_cfg.get('tailscaleUrl')}",
                bg=SURFACE,
                fg=TEXT,
                font=("Monospace", 9),
            ).pack(anchor="w", pady=(0, 8))

        ts_btns = tk.Frame(ts_cfg, bg=SURFACE)
        ts_btns.pack(anchor="w", pady=(2, 0))
        PillButton(
            ts_btns,
            text="Check / Connect Tailscale",
            command=lambda: refresh_tailscale_ui_async(trigger_up=True),
            bg_color=CYAN,
            fg_color=BG,
            parent_bg=SURFACE,
            border_color=CYAN,
            width=184,
            height=30,
            radius=15,
        ).pack(side=tk.LEFT, padx=(0, 8))
        if ts_ip_cfg:
            PillButton(
                ts_btns,
                text="Copy Tailscale IP",
                command=lambda v=ts_ip_cfg: copy_to_clipboard(v, "Tailscale IP"),
                bg_color=SURFACE_ALT,
                fg_color=GREEN,
                parent_bg=SURFACE,
                border_color=BORDER,
                width=136,
                height=30,
                radius=15,
            ).pack(side=tk.LEFT, padx=(0, 8))
        if ts_auth_cfg:
            PillButton(
                ts_btns,
                text="Open Auth URL",
                command=lambda u=ts_auth_cfg: open_release_url(u),
                bg_color=SURFACE_ALT,
                fg_color=GOLD,
                parent_bg=SURFACE,
                border_color=GOLD,
                width=124,
                height=30,
                radius=15,
            ).pack(side=tk.LEFT, padx=(0, 8))
        if not ts_snap_cfg.get("installed", True):
            PillButton(
                ts_btns,
                text="Download Tailscale",
                command=lambda u=ts_dl_cfg: open_release_url(u),
                bg_color=SURFACE_ALT,
                fg_color=GOLD,
                parent_bg=SURFACE,
                border_color=GOLD,
                width=144,
                height=30,
                radius=15,
            ).pack(side=tk.LEFT)

        # Card 3: Playback & Website Player Preferences
        pb_shell = tk.Frame(scroll_inner, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER)
        pb_shell.pack(fill=tk.X, pady=(0, 12))
        pb_cfg = tk.Frame(pb_shell, bg=SURFACE, padx=18, pady=14)
        pb_cfg.pack(fill=tk.X)
        tk.Label(pb_cfg, text="Playback & Website Player Preferences", bg=SURFACE, fg=TEXT, font=("Sans", 10.5, "bold")).pack(anchor="w", pady=(0, 6))
        tk.Checkbutton(
            pb_cfg,
            text="Prefer embedded website HTML5 player",
            variable=state_ui["prefer_web_player"],
            command=lambda: store.update_config(prefer_web_player=bool(state_ui["prefer_web_player"].get())),
            bg=SURFACE,
            fg=TEXT,
            selectcolor=SURFACE_ALT,
            activebackground=SURFACE,
            activeforeground=TEXT,
        ).pack(anchor="w")
        tk.Checkbutton(
            pb_cfg,
            text="Automatically open website player when native codec/video display fails",
            variable=state_ui["auto_web_fallback"],
            command=lambda: store.update_config(auto_web_fallback=bool(state_ui["auto_web_fallback"].get())),
            bg=SURFACE,
            fg=TEXT,
            selectcolor=SURFACE_ALT,
            activebackground=SURFACE,
            activeforeground=TEXT,
        ).pack(anchor="w")

        # Card 3.5: RetroArch Libretro Core Loader
        ra_info = store.discover_retroarch_setup()
        ra_shell = tk.Frame(scroll_inner, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER)
        ra_shell.pack(fill=tk.X, pady=(0, 12))
        ra_cfg = tk.Frame(ra_shell, bg=SURFACE, padx=18, pady=14)
        ra_cfg.pack(fill=tk.X)
        ra_cores_cnt = len(ra_info.get("cores") or [])
        ra_hdr_txt = (
            f"RetroArch Libretro Core Loader   ·   Native RetroArch Detected ({ra_cores_cnt} NES/SNES cores)"
            if ra_info.get("installed")
            else "RetroArch Libretro Core Loader   ·   Web Libretro Active (Nestopia / FCEUmm / Snes9x)"
        )
        tk.Label(
            ra_cfg,
            text=ra_hdr_txt,
            bg=SURFACE,
            fg=GOLD,
            font=("Sans", 10.5, "bold"),
        ).grid(row=0, column=0, columnspan=5, sticky="w", pady=(0, 6))

        tk.Checkbutton(
            ra_cfg,
            text="Launch .nes/.sfc/.smc/.zip games in Desktop Native RetroArch (when cores found) instead of Web Arcade",
            variable=state_ui["prefer_native_retroarch"],
            command=lambda: store.update_config(prefer_native_retroarch=bool(state_ui["prefer_native_retroarch"].get())),
            bg=SURFACE,
            fg=TEXT,
            selectcolor=SURFACE_ALT,
            activebackground=SURFACE,
            activeforeground=TEXT,
        ).grid(row=1, column=0, columnspan=5, sticky="w", pady=(0, 6))

        tk.Label(ra_cfg, text="RetroArch Bin:", bg=SURFACE, fg=MUTED).grid(row=2, column=0, sticky="w", padx=(0, 6))
        tk.Entry(ra_cfg, textvariable=state_ui["retroarch_path"], bg=SURFACE_ALT, fg=TEXT, width=28, relief=tk.FLAT).grid(row=2, column=1, padx=(0, 12), ipady=4)
        tk.Label(ra_cfg, text="Cores Dir:", bg=SURFACE, fg=MUTED).grid(row=2, column=2, sticky="w", padx=(0, 6))
        tk.Entry(ra_cfg, textvariable=state_ui["retroarch_cores_dir"], bg=SURFACE_ALT, fg=TEXT, width=28, relief=tk.FLAT).grid(row=2, column=3, padx=(0, 10), ipady=4)
        PillButton(
            ra_cfg,
            text="Save RetroArch",
            command=lambda: save_all_settings_action(False),
            bg_color=SURFACE_ALT,
            fg_color=GOLD,
            parent_bg=SURFACE,
            border_color=BORDER,
            width=126,
            height=30,
            radius=15,
        ).grid(row=2, column=4, sticky="w")

        # Card 4: Private TMDb & OMDb Keys
        tmdb_set, omdb_set = store.get_metadata_provider_status()
        meta_shell = tk.Frame(scroll_inner, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER)
        meta_shell.pack(fill=tk.X, pady=(0, 12))
        meta_cfg = tk.Frame(meta_shell, bg=SURFACE, padx=18, pady=14)
        meta_cfg.pack(fill=tk.X)
        tk.Label(
            meta_cfg,
            text=f"Metadata Providers · IMDb Active | TMDb: {'Configured' if tmdb_set else 'Optional'} | OMDb: {'Configured' if omdb_set else 'Optional'}",
            bg=SURFACE,
            fg=PURPLE,
            font=("Sans", 10, "bold"),
        ).grid(row=0, column=0, columnspan=5, sticky="w", pady=(0, 8))

        tk.Label(meta_cfg, text="TMDb API Key:", bg=SURFACE, fg=MUTED).grid(row=1, column=0, sticky="w", padx=(0, 6))
        tk.Entry(meta_cfg, textvariable=state_ui["tmdb_key"], show="•", bg=SURFACE_ALT, fg=TEXT, width=22, relief=tk.FLAT).grid(row=1, column=1, padx=(0, 14), ipady=4)
        tk.Label(meta_cfg, text="OMDb API Key:", bg=SURFACE, fg=MUTED).grid(row=1, column=2, sticky="w", padx=(0, 6))
        tk.Entry(meta_cfg, textvariable=state_ui["omdb_key"], show="•", bg=SURFACE_ALT, fg=TEXT, width=20, relief=tk.FLAT).grid(row=1, column=3, padx=(0, 14), ipady=4)

        def save_keys_action() -> None:
            tk_val = state_ui["tmdb_key"].get().strip()
            ok_val = state_ui["omdb_key"].get().strip()
            tmdb_ok, omdb_ok = save_private_api_keys(
                store.state_path,
                tmdb_key=tk_val if tk_val else None,
                omdb_key=ok_val if ok_val else None,
            )
            state_ui["tmdb_key"].set("")
            state_ui["omdb_key"].set("")
            with store.lock:
                store.metadata_cache.clear()
            if tmdb_ok or omdb_ok:
                store.trigger_background_enrichment(force=False)
            messagebox.showinfo("LootStream Metadata", "Private keys saved safely in owner-only secrets.env.")
            refresh_current_tab()

        def clear_keys_action() -> None:
            save_private_api_keys(store.state_path, tmdb_key="", omdb_key="")
            state_ui["tmdb_key"].set("")
            state_ui["omdb_key"].set("")
            refresh_current_tab()

        btn_meta_row = tk.Frame(meta_cfg, bg=SURFACE)
        btn_meta_row.grid(row=1, column=4, sticky="w")
        PillButton(btn_meta_row, text="Save Keys", command=save_keys_action, bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, border_color=CYAN, width=92, height=30, radius=15).pack(side=tk.LEFT, padx=(0, 6))
        PillButton(btn_meta_row, text="Clear", command=clear_keys_action, bg_color=SURFACE_ALT, fg_color=CORAL, parent_bg=SURFACE, border_color=BORDER, width=74, height=30, radius=15).pack(side=tk.LEFT)

        # Card 5: GitHub Auto-Updater
        upd_info = store.get_update_status()
        upd_shell = tk.Frame(scroll_inner, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER)
        upd_shell.pack(fill=tk.X, pady=(0, 12))
        upd_cfg = tk.Frame(upd_shell, bg=SURFACE, padx=18, pady=14)
        upd_cfg.pack(fill=tk.X)
        tk.Label(
            upd_cfg,
            text=f"App Updates (GitHub Releases)   ·   Installed v{upd_info.get('currentVersion', '2.2.0')} ({upd_info.get('installKind', 'run')})",
            bg=SURFACE,
            fg=GREEN if not upd_info.get("updateAvailable") else GOLD,
            font=("Sans", 10, "bold"),
        ).pack(anchor="w")
        tk.Label(
            upd_cfg,
            text=upd_info.get("message") or "Checks BIGBKOG/LootStream releases automatically.",
            bg=SURFACE,
            fg=MUTED,
            font=("Sans", 9),
        ).pack(anchor="w", pady=(3, 8))
        upd_controls = tk.Frame(upd_cfg, bg=SURFACE)
        upd_controls.pack(fill=tk.X)
        auto_upd_var = tk.BooleanVar(value=bool(upd_info.get("autoCheckUpdates", True)))
        tk.Checkbutton(
            upd_controls,
            text="Auto-check GitHub Releases on launch",
            variable=auto_upd_var,
            command=lambda: store.set_update_preferences(auto_check=bool(auto_upd_var.get())),
            bg=SURFACE,
            fg=TEXT,
            selectcolor=SURFACE_ALT,
            activebackground=SURFACE,
            activeforeground=TEXT,
        ).pack(side=tk.LEFT, padx=(0, 12))
        PillButton(upd_controls, text="Check Now", command=lambda: do_check_updates(True), bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, border_color=CYAN, width=108, height=30, radius=15).pack(side=tk.LEFT, padx=(0, 8))
        has_upd = bool(upd_info.get("updateAvailable"))
        PillButton(
            upd_controls,
            text="Install Update" if has_upd else "Download Latest",
            command=do_install_update,
            bg_color=GREEN if has_upd else SURFACE_TINT_GREEN,
            fg_color=BG if has_upd else GREEN,
            parent_bg=SURFACE,
            border_color=GREEN,
            width=136,
            height=30,
            radius=15,
        ).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(
            upd_controls,
            text="View Releases",
            command=lambda: open_release_url(upd_info.get("releaseUrl") or "https://github.com/BIGBKOG/LootStream/releases"),
            bg_color=SURFACE_ALT,
            fg_color=TEXT,
            parent_bg=SURFACE,
            border_color=BORDER,
            width=118,
            height=30,
            radius=15,
        ).pack(side=tk.LEFT)

        # Card 6: Host Profiles & Content Rating Limits (G, PG, PG-13, R, NC-17)
        active_prof = get_active_profile()
        prof_shell = tk.Frame(scroll_inner, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER)
        prof_shell.pack(fill=tk.X, pady=(0, 12))
        prof_cfg = tk.Frame(prof_shell, bg=SURFACE, padx=18, pady=14)
        prof_cfg.pack(fill=tk.X)
        tk.Label(
            prof_cfg,
            text=f"Host Profiles & Content Ratings   ·   Active: {active_prof.get('name', 'Main')} (Max {active_prof.get('maxRating', 'NC-17')})",
            bg=SURFACE,
            fg=CYAN,
            font=("Sans", 10.5, "bold"),
        ).pack(anchor="w")
        tk.Label(
            prof_cfg,
            text="Profiles created on this PC sync down to paired Android devices. Limit any profile to G, PG, PG-13, R, or NC-17.",
            bg=SURFACE,
            fg=MUTED,
            font=("Sans", 9),
        ).pack(anchor="w", pady=(3, 8))
        prof_btns = tk.Frame(prof_cfg, bg=SURFACE)
        prof_btns.pack(fill=tk.X)
        PillButton(
            prof_btns,
            text="Manage / Add Profiles",
            command=lambda: open_profiles_dialog(False),
            bg_color=CYAN,
            fg_color=BG,
            parent_bg=SURFACE,
            width=168,
            height=30,
            radius=15,
        ).pack(side=tk.LEFT, padx=(0, 8))
        for rating_opt in ("G", "PG", "PG-13", "R", "NC-17"):
            is_sel = (active_prof.get("maxRating") or "NC-17") == rating_opt
            PillButton(
                prof_btns,
                text=rating_opt,
                command=lambda r_val=rating_opt, pid=active_prof["id"]: (store.update_profile(pid, max_rating=r_val), update_profile_header_button(), refresh_current_tab()),
                bg_color=GOLD if is_sel else SURFACE_ALT,
                fg_color=BG if is_sel else TEXT,
                parent_bg=SURFACE,
                border_color=GOLD if is_sel else BORDER,
                width=64,
                height=30,
                radius=15,
            ).pack(side=tk.LEFT, padx=(0, 6))

        # Card 7: Idle Library Optimizer (H.264 -> AV1 / HEVC)
        tc_snap = store.get_transcode_payload(refresh=False) if hasattr(store, "get_transcode_payload") else {}
        opt_snap = tc_snap.get("idleOptimize") or {}
        eff_supported = bool(tc_snap.get("efficiencySupported", False))
        cpu_model_txt = tc_snap.get("cpuModel") or "Detected CPU"
        cpu_cores_txt = tc_snap.get("cpuCores") or 0
        hevc_encs_txt = ", ".join(tc_snap.get("hevcEncoders") or []) or "Unavailable"
        av1_encs_txt = ", ".join(tc_snap.get("av1Encoders") or []) or "Unavailable"
        state_ui["idle_optimize_enabled"].set(bool(opt_snap.get("configuredEnabled", False)))
        state_ui["idle_optimize_codec"].set(str(opt_snap.get("targetCodec") or "auto"))
        state_ui["idle_optimize_allow_cpu"].set(bool(opt_snap.get("allowCpu", True)))

        opt_shell = tk.Frame(scroll_inner, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER)
        opt_shell.pack(fill=tk.X, pady=(0, 12))
        opt_cfg = tk.Frame(opt_shell, bg=SURFACE, padx=18, pady=14)
        opt_cfg.pack(fill=tk.X)

        opt_badge = "SUPPORTED" if eff_supported else "UNSUPPORTED"
        tk.Label(
            opt_cfg,
            text=f"Idle Library Optimizer (H.264 -> AV1 / HEVC)   ·   {opt_badge}",
            bg=SURFACE,
            fg=GREEN if eff_supported else CORAL,
            font=("Sans", 10.5, "bold"),
        ).pack(anchor="w", pady=(0, 4))
        tk.Label(
            opt_cfg,
            text=f"CPU: {cpu_model_txt} ({cpu_cores_txt} threads)   |   HEVC: {hevc_encs_txt}   |   AV1: {av1_encs_txt}",
            bg=SURFACE,
            fg=MUTED,
            font=("Sans", 8.5),
            wraplength=760,
            justify="left",
        ).pack(anchor="w", pady=(0, 6))

        if not eff_supported:
            tk.Label(
                opt_cfg,
                text=tc_snap.get("efficiencyDisabledReason") or "Install FFmpeg + FFprobe with HEVC or AV1 encoder support to enable.",
                bg=SURFACE,
                fg=CORAL,
                font=("Sans", 9),
                wraplength=760,
                justify="left",
            ).pack(anchor="w", pady=(0, 6))

        tk.Checkbutton(
            opt_cfg,
            text="Auto-convert H.264 library videos to AV1 / HEVC while nobody is streaming",
            variable=state_ui["idle_optimize_enabled"],
            state=tk.NORMAL if eff_supported else tk.DISABLED,
            bg=SURFACE,
            fg=TEXT,
            disabledforeground=MUTED,
            selectcolor=SURFACE_ALT,
            activebackground=SURFACE,
            activeforeground=TEXT,
        ).pack(anchor="w")

        tk.Checkbutton(
            opt_cfg,
            text="Allow CPU software encoding (libsvtav1 / libx265) when GPU encoder unavailable",
            variable=state_ui["idle_optimize_allow_cpu"],
            state=tk.NORMAL if eff_supported else tk.DISABLED,
            bg=SURFACE,
            fg=TEXT,
            disabledforeground=MUTED,
            selectcolor=SURFACE_ALT,
            activebackground=SURFACE,
            activeforeground=TEXT,
        ).pack(anchor="w", pady=(2, 6))

        codec_row = tk.Frame(opt_cfg, bg=SURFACE)
        codec_row.pack(fill=tk.X, pady=(0, 6))
        tk.Label(codec_row, text="Target Codec:", bg=SURFACE, fg=MUTED).pack(side=tk.LEFT, padx=(0, 8))
        for c_val, c_lbl, c_ok in (
            ("auto", "Auto (Best Supported)", eff_supported),
            ("av1", "AV1", bool(tc_snap.get("supportsAv1"))),
            ("hevc", "HEVC (H.265)", bool(tc_snap.get("supportsHevc"))),
        ):
            tk.Radiobutton(
                codec_row,
                text=c_lbl,
                value=c_val,
                variable=state_ui["idle_optimize_codec"],
                state=tk.NORMAL if c_ok else tk.DISABLED,
                bg=SURFACE,
                fg=TEXT,
                disabledforeground=MUTED,
                selectcolor=SURFACE_ALT,
                activebackground=SURFACE,
                activeforeground=TEXT,
            ).pack(side=tk.LEFT, padx=(0, 10))

        saved_b = int(opt_snap.get("savedBytes") or 0)
        saved_str = f"{saved_b / (1024 * 1024 * 1024):.2f} GB" if saved_b >= 1024 ** 3 else f"{round(saved_b / (1024 * 1024))} MB"
        enc_str = f"{opt_snap.get('resolvedKind') or ''} {opt_snap.get('resolvedEncoder') or 'None'}".strip()
        cur_item = opt_snap.get("currentItemTitle") or ""
        cur_pct = float(opt_snap.get("progressPct") or 0.0)
        status_line = (
            f"State: {opt_snap.get('state', 'disabled')}   ·   Encoder: {enc_str}   ·   "
            f"Converted: {opt_snap.get('convertedCount', 0)}   ·   Saved: {saved_str}   ·   "
            f"H.264 Queue: {opt_snap.get('h264QueuedCount', 0)}"
        )
        if cur_item:
            status_line += f"\nActive: {cur_item} ({cur_pct:.1f}%)"
        elif opt_snap.get("lastError") or opt_snap.get("lastMessage"):
            status_line += f"\n{opt_snap.get('lastError') or opt_snap.get('lastMessage')}"

        tk.Label(
            opt_cfg,
            text=status_line,
            bg=SURFACE,
            fg=CORAL if opt_snap.get("lastError") else CYAN,
            font=("Sans", 8.5),
            justify="left",
            wraplength=760,
        ).pack(anchor="w", pady=(2, 8))

        def save_optimizer_cfg() -> None:
            want_on = bool(state_ui["idle_optimize_enabled"].get())
            res_opt = store.update_config(
                idle_optimize_enabled=want_on,
                idle_optimize_codec=state_ui["idle_optimize_codec"].get(),
                idle_optimize_allow_cpu=bool(state_ui["idle_optimize_allow_cpu"].get()),
            )
            if res_opt.get("ok") is False:
                state_ui["idle_optimize_enabled"].set(False)
                messagebox.showerror("Idle Library Optimizer", res_opt.get("error") or "Unsupported CPU/GPU codecs.")
            else:
                messagebox.showinfo("Idle Library Optimizer", "Saved Idle Library Optimizer settings.")
            refresh_current_tab()

        def scan_optimizer_queue() -> None:
            if hasattr(store, "wake_idle_optimizer"):
                store.wake_idle_optimizer(clear_skip=True)
            refresh_current_tab()

        opt_btns = tk.Frame(opt_cfg, bg=SURFACE)
        opt_btns.pack(fill=tk.X)
        PillButton(opt_btns, text="Save Optimizer", command=save_optimizer_cfg, bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, border_color=CYAN, width=132, height=30, radius=15).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(opt_btns, text="Scan H.264 Queue", command=scan_optimizer_queue, bg_color=SURFACE_ALT, fg_color=TEXT, parent_bg=SURFACE, border_color=BORDER, width=148, height=30, radius=15).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(opt_btns, text="Re-Probe & Refresh", command=lambda: (store.get_transcode_payload(refresh=True) if hasattr(store, "get_transcode_payload") else None, refresh_current_tab()), bg_color=SURFACE_ALT, fg_color=GREEN, parent_bg=SURFACE, border_color=BORDER, width=152, height=30, radius=15).pack(side=tk.LEFT)

    nav_buttons: Dict[str, PillButton] = {}
    nav_accents: Dict[str, Tuple[str, str]] = {
        "home": (CYAN, SURFACE_TINT_CYAN),
        "movies": (CYAN, SURFACE_TINT_CYAN),
        "tv": (PURPLE, SURFACE_TINT_PURPLE),
        "games": (GOLD, SURFACE_TINT_GOLD),
        "music": (GREEN, SURFACE_TINT_GREEN),
        "folders": (CYAN, SURFACE_TINT_CYAN),
        "settings": (CYAN, SURFACE_TINT_CYAN),
    }

    def render_tv_shows() -> None:
        clear_content()
        all_eps = [x for x in get_profile_filtered_items() if x["mediaType"] in ("EPISODE", "SERIES")]
        query = state_ui["search"].get().strip().lower()
        if query:
            all_eps = [
                x
                for x in all_eps
                if query in x["title"].lower()
                or query in (x.get("seriesName") or "").lower()
                or query in (x.get("subtitle") or "").lower()
            ]
        groups: Dict[str, dict] = {}
        for ep in all_eps:
            sname = (ep.get("seriesName") or ep.get("subtitle") or ep.get("title") or "TV Series").strip()
            skey = sname.lower()
            grp = groups.setdefault(skey, {"title": sname, "seasons": {}, "items": [], "rating": None, "year": None})
            grp["items"].append(ep)
            if not grp["rating"] and ep.get("communityRating"):
                grp["rating"] = ep.get("communityRating")
            if not grp["year"] and ep.get("releaseYear"):
                grp["year"] = ep.get("releaseYear")
            snum = ep.get("seasonNumber") if ep.get("seasonNumber") is not None else 1
            grp["seasons"].setdefault(int(snum), []).append(ep)

        selected_key = state_ui.get("selected_show")
        if selected_key and selected_key in groups:
            grp = groups[selected_key]
            seasons_sorted = sorted(grp["seasons"].keys())
            cur_s = state_ui.get("selected_season")
            if cur_s not in grp["seasons"]:
                cur_s = seasons_sorted[0]
                state_ui["selected_season"] = cur_s

            hdr_row = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER, padx=16, pady=12)
            hdr_row.pack(fill=tk.X, pady=(0, 10))
            PillButton(
                hdr_row,
                text="← All Shows",
                command=lambda: (state_ui.update({"selected_show": None, "selected_season": None}), render_tv_shows()),
                bg_color=SURFACE_ALT,
                fg_color=TEXT,
                parent_bg=SURFACE,
                border_color=BORDER,
                width=112,
                height=30,
                radius=15,
            ).pack(side=tk.LEFT, padx=(0, 14))
            tk.Label(hdr_row, text=f"{grp['title']}  ·  Season {cur_s}", bg=SURFACE, fg=TEXT, font=("Sans", 15, "bold")).pack(side=tk.LEFT)

            s_bar = tk.Frame(content, bg=BG)
            s_bar.pack(fill=tk.X, pady=(0, 10))
            for snum in seasons_sorted:
                is_act = snum == cur_s
                PillButton(
                    s_bar,
                    text=f"Season {snum} ({len(grp['seasons'][snum])})",
                    command=lambda sn=snum: (state_ui.update({"selected_season": sn}), render_tv_shows()),
                    bg_color=TEXT if is_act else SURFACE_CARD,
                    fg_color=BG if is_act else MUTED,
                    parent_bg=BG,
                    border_color=TEXT if is_act else BORDER,
                    width=118,
                    height=30,
                    radius=15,
                ).pack(side=tk.LEFT, padx=(0, 6))

            eps_in_s = sorted(grp["seasons"][cur_s], key=lambda e: (e.get("episodeNumber") or 0, e.get("title") or ""))
            render_cinema_cards(eps_in_s, accent=PURPLE)
            return

        hdr = tk.Frame(content, bg=BG)
        hdr.pack(fill=tk.X, pady=(0, 10))
        tk.Label(hdr, text=f"TV Shows  ({len(groups)} series · {len(all_eps)} episodes)", bg=BG, fg=TEXT, font=("Sans", 16, "bold")).pack(side=tk.LEFT)

        if not groups:
            empty_tv = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=BORDER, padx=24, pady=36)
            empty_tv.pack(fill=tk.X)
            tk.Label(empty_tv, text="No TV shows found yet.", bg=SURFACE, fg=MUTED, font=("Sans", 10)).pack()
            return

        shows_canvas = tk.Canvas(content, bg=BG, highlightthickness=0, bd=0)
        sb_tv = tk.Scrollbar(content, orient="vertical", command=shows_canvas.yview)
        shows_inner = tk.Frame(shows_canvas, bg=BG)
        shows_canvas.configure(yscrollcommand=sb_tv.set)
        sb_tv.pack(side=tk.RIGHT, fill=tk.Y)
        shows_canvas.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)
        shows_canvas.create_window((0, 0), window=shows_inner, anchor="nw")

        ordered_keys = sorted(groups.keys(), key=lambda k: groups[k]["title"].lower())
        show_cards: List[tk.Canvas] = []

        def open_show_key(k: str) -> None:
            state_ui["selected_show"] = k
            state_ui["selected_season"] = sorted(groups[k]["seasons"].keys())[0]
            render_tv_shows()

        for k in ordered_keys:
            g = groups[k]
            s_cnt = len(g["seasons"])
            e_cnt = len(g["items"])
            cw = draw_cinema_card_canvas(
                shows_inner,
                title=g["title"],
                subtitle=f"{g.get('year') or ''} · {e_cnt} Episodes".strip(" ·"),
                badge_right=f"{s_cnt} {'Season' if s_cnt == 1 else 'Seasons'}",
                rating=g.get("rating"),
                media_kind="SERIES",
                accent=PURPLE,
                on_click=lambda sk=k: open_show_key(sk),
                on_double_click=lambda sk=k: open_show_key(sk),
            )
            show_cards.append(cw)

        def layout_show_grid(w_px: int) -> None:
            cols = max(3, (max(480, w_px) - 16) // 180)
            for idx, cw in enumerate(show_cards):
                r, c = divmod(idx, cols)
                cw.grid(row=r, column=c, padx=(0, 14), pady=(0, 16), sticky="nw")
            shows_inner.update_idletasks()
            shows_canvas.configure(scrollregion=shows_canvas.bbox("all"))

        shows_canvas.bind("<Configure>", lambda e: layout_show_grid(e.width))
        shows_inner.bind("<Configure>", lambda _e: shows_canvas.configure(scrollregion=shows_canvas.bbox("all")))
        layout_show_grid(content.winfo_width() or 920)

    def refresh_current_tab(*_args) -> None:
        tab = state_ui["tab"]
        for key, btn in nav_buttons.items():
            accent_c, tint_c = nav_accents.get(key, (CYAN, SURFACE_TINT_CYAN))
            if key == tab:
                btn.set_style(bg_color=tint_c, fg_color=TEXT, border_color=accent_c)
            else:
                btn.set_style(bg_color=SIDEBAR_BG, fg_color=MUTED, border_color=SIDEBAR_BG)
        if tab == "home":
            render_home()
        elif tab == "movies":
            render_category("Movies", lambda x: x["mediaType"] in ("MOVIE", "VIDEO"), accent=CYAN)
        elif tab == "tv":
            render_tv_shows()
        elif tab == "games":
            render_category("Games", lambda x: x["mediaType"] == "GAME", accent=GOLD)
        elif tab == "music":
            render_category("Music", lambda x: x["mediaType"] == "AUDIO", accent=GREEN)
        elif tab == "folders":
            render_folders_tab()
        elif tab == "settings":
            render_settings_tab()

    def switch_tab(tab_name: str) -> None:
        if tab_name != state_ui["tab"]:
            state_ui["selected_show"] = None
            state_ui["selected_season"] = None
            state_ui["selected_item"] = None
        state_ui["tab"] = tab_name
        refresh_current_tab()

    state_ui["search"].trace_add("write", refresh_current_tab)

    tk.Label(sidebar, text="BROWSE", bg=SIDEBAR_BG, fg=SUBTLE, font=("Sans", 8, "bold")).pack(
        anchor="w", padx=16, pady=(6, 6)
    )
    for key, label in (
        ("home", "Home"),
        ("movies", "Movies"),
        ("tv", "TV Shows"),
        ("games", "Games"),
        ("music", "Music"),
    ):
        btn = PillButton(
            sidebar,
            text=label,
            command=lambda k=key: switch_tab(k),
            bg_color=SIDEBAR_BG,
            fg_color=MUTED,
            parent_bg=SIDEBAR_BG,
            border_color=SIDEBAR_BG,
            width=204,
            height=36,
            radius=12,
            anchor="w",
            font=("Sans", 10, "bold"),
        )
        btn.pack(padx=14, pady=2)
        nav_buttons[key] = btn

    tk.Label(sidebar, text="SERVER", bg=SIDEBAR_BG, fg=SUBTLE, font=("Sans", 8, "bold")).pack(
        anchor="w", padx=16, pady=(14, 6)
    )
    for key, label in (
        ("folders", "Folders & Pairing"),
        ("settings", "Settings"),
    ):
        btn = PillButton(
            sidebar,
            text=label,
            command=lambda k=key: switch_tab(k),
            bg_color=SIDEBAR_BG,
            fg_color=MUTED,
            parent_bg=SIDEBAR_BG,
            border_color=SIDEBAR_BG,
            width=204,
            height=36,
            radius=12,
            anchor="w",
            font=("Sans", 10, "bold"),
        )
        btn.pack(padx=14, pady=2)
        nav_buttons[key] = btn

    # Sidebar Android Quick Connect Card
    side_pair = tk.Frame(sidebar, bg=SURFACE_CARD, highlightthickness=1, highlightbackground=BORDER, padx=12, pady=10)
    side_pair.pack(side=tk.BOTTOM, fill=tk.X, padx=14, pady=14)
    tk.Label(side_pair, text="ANDROID WI-FI CODE", bg=SURFACE_CARD, fg=SUBTLE, font=("Sans", 7.5, "bold")).pack(anchor="w")
    sb_code_str = store.quick_code
    lbl_sb_code = tk.Label(side_pair, text=f"{sb_code_str[:3]} {sb_code_str[3:]}", bg=SURFACE_CARD, fg=GREEN, font=("Monospace", 15, "bold"))
    lbl_sb_code.pack(anchor="w", pady=(2, 2))
    tk.Label(side_pair, text=lan_primary, bg=SURFACE_CARD, fg=MUTED, font=("Monospace", 7.5)).pack(anchor="w")
    lbl_sb_tailscale = tk.Label(side_pair, text="", bg=SURFACE_CARD, fg=GREEN, font=("Monospace", 7.5))

    def refresh_sidebar_tailscale_label() -> None:
        if getattr(store, "remote_access_tailscale_enabled", False):
            ts_ip_sb = getattr(store, "tailscale_ipv4", "")
            lbl_sb_tailscale.configure(
                text=f"TS: {ts_ip_sb}:{store.port}" if ts_ip_sb else "TS: sudo tailscale up",
                fg=GREEN if ts_ip_sb else GOLD,
            )
            if not lbl_sb_tailscale.winfo_ismapped():
                lbl_sb_tailscale.pack(anchor="w", pady=(1, 0))
        elif lbl_sb_tailscale.winfo_ismapped():
            lbl_sb_tailscale.pack_forget()

    refresh_sidebar_tailscale_label()

    refresh_current_tab()
    refresh_update_ui()
    refresh_idle_opt_header_pill(True)
    root.after(2800, refresh_update_ui)
    if getattr(store, "remote_access_tailscale_enabled", False):
        root.after(900, lambda: refresh_tailscale_ui_async(trigger_up=False))
    if not getattr(store, "profile_setup_completed", True):
        root.after(450, lambda: open_profiles_dialog(True))

    def on_close() -> None:
        stop_local_player()
        root.destroy()

    store._close_window_callback = lambda: root.after(0, on_close)
    root.protocol("WM_DELETE_WINDOW", on_close)
    root.mainloop()
    return True


def launch_native_desktop_app(
    url: str,
    store=None,
    lan_urls: Optional[List[str]] = None,
) -> bool:
    """
    Launch LootStream as an actual standalone Linux desktop application window.
    Returns True once the desktop window was shown and closed cleanly,
    or False if no GUI toolkit or display session is available.
    """
    if not (os.environ.get("DISPLAY") or os.environ.get("WAYLAND_DISPLAY")):
        return False

    # 1. Native GTK3 + WebKit2GTK embedded desktop app window
    if _try_launch_gtk_webkit(url, store=store):
        return True

    # 2. pywebview native desktop window (if installed)
    if _try_launch_pywebview(url):
        return True

    # 3. Native Tkinter cyber desktop app window
    if store is not None and _try_launch_tk_desktop_app(store, lan_urls or [url]):
        return True

    return False
