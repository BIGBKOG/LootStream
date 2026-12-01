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
    bg_rgba.parse("#0f1d3a")
    try:
        window.override_background_color(Gtk.StateFlags.NORMAL, bg_rgba)
    except Exception:
        pass

    webview = WebKit2.WebView()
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
        settings.set_user_agent("LootStreamDesktopApp/1.0 Linux")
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
            background_color="#0f1d3a",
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

    from lootstream_linux_host import save_private_api_keys

    BG = "#111F42"
    SURFACE = "#172A56"
    SURFACE_ALT = "#213970"
    SURFACE_HOVER = "#2B4A8E"
    CYAN = "#00E5FF"
    SKY = "#38BDF8"
    GREEN = "#00FF87"
    PURPLE = "#B066FF"
    INDIGO = "#818CF8"
    GOLD = "#FBBF24"
    CORAL = "#FB7185"
    TEXT = "#F8FAFC"
    MUTED = "#B6C6E3"
    BORDER = "#3B5EA6"

    SURFACE_TINT_CYAN = "#12345C"
    SURFACE_TINT_PURPLE = "#271F52"
    SURFACE_TINT_GOLD = "#352A18"
    SURFACE_TINT_GREEN = "#103B36"
    SURFACE_TINT_CORAL = "#3B1D3B"

    root = tk.Tk()
    root.title("LootStream — Desktop Media Center & Host")
    root.geometry("1240x780")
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

    def add_accent_strip(parent, color: str, height: int = 3) -> tk.Frame:
        bar = tk.Frame(parent, bg=color, height=height)
        bar.pack(side=tk.TOP, fill=tk.X)
        return bar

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
            border_w = 2 if (outline not in (SURFACE, BORDER) or self._hovered) else 1
            if self._hovered:
                if fill in (SURFACE, SURFACE_ALT):
                    fill = SURFACE_HOVER
                if outline in (SURFACE, BORDER):
                    outline = CYAN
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
            if self._width > 24:
                self.create_line(
                    min(self._radius + 2, self._width // 3),
                    3,
                    max(self._width - min(self._radius + 2, self._width // 3), self._width // 2),
                    3,
                    fill="#334870" if fill in (SURFACE, SURFACE_ALT, SURFACE_HOVER) else "#D9F9FF",
                    width=1,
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
        "search": tk.StringVar(),
        "server_name": tk.StringVar(value=store.server_name),
        "pin": tk.StringVar(value=""),
        "tmdb_key": tk.StringVar(value=""),
        "omdb_key": tk.StringVar(value=""),
        "now_playing_proc": None,
        "now_playing_item": None,
    }

    # Floating curved Top Bar
    header_outer = tk.Frame(root, bg=BG, padx=14, pady=(12, 6))
    header_outer.pack(side=tk.TOP, fill=tk.X)
    header_shell = tk.Frame(header_outer, bg=SURFACE, highlightthickness=1, highlightbackground="#1E4B6E")
    header_shell.pack(fill=tk.X)
    add_accent_strip(header_shell, CYAN, height=3)
    header = tk.Frame(header_shell, bg=SURFACE, height=60)
    header.pack(fill=tk.X)
    header.pack_propagate(False)

    logo_badge = tk.Canvas(header, width=40, height=40, bg=SURFACE, highlightthickness=0)
    logo_badge.pack(side=tk.LEFT, padx=(14, 10), pady=10)
    draw_round_rect(logo_badge, 2, 2, 38, 38, 9, fill="#0D1932", outline="#196D8F", width=2)
    logo_badge.create_arc(17, 10, 32, 30, start=-42, extent=84, style=tk.ARC, outline=GREEN, width=2.4)
    logo_badge.create_polygon(13, 10, 27, 20, 13, 30, fill=CYAN, outline=GREEN, width=1)

    tk.Label(
        header,
        text="LOOTSTREAM",
        bg=SURFACE,
        fg=CYAN,
        font=("Sans", 15, "bold"),
    ).pack(side=tk.LEFT, padx=(0, 6))

    tk.Label(
        header,
        text="Desktop Media App",
        bg=SURFACE,
        fg=PURPLE,
        font=("Sans", 9, "bold"),
    ).pack(side=tk.LEFT, padx=(0, 14))

    search_pill = tk.Frame(header, bg=SURFACE_ALT, highlightthickness=1, highlightbackground="#294D78")
    search_pill.pack(side=tk.LEFT, padx=8, pady=12)
    search_entry = tk.Entry(
        search_pill,
        textvariable=state_ui["search"],
        bg=SURFACE_ALT,
        fg=TEXT,
        insertbackground=CYAN,
        relief=tk.FLAT,
        font=("Sans", 10),
        width=28,
    )
    search_entry.pack(side=tk.LEFT, padx=12, ipady=4)

    def run_auto_match_all() -> None:
        store.trigger_background_enrichment(force=False)
        lbl_now_playing.configure(text="Auto-matching IMDb/TMDb/OMDb metadata in the background...", fg=CYAN)
        root.after(2200, refresh_current_tab)

    PillButton(
        header,
        text="Auto-Match",
        command=run_auto_match_all,
        bg_color=SURFACE_TINT_PURPLE,
        fg_color="#E9D5FF",
        parent_bg=SURFACE,
        border_color=PURPLE,
        width=114,
        height=32,
        radius=16,
    ).pack(side=tk.RIGHT, padx=(6, 14))

    PillButton(
        header,
        text="Rescan",
        command=lambda: (store.scan_library(), refresh_current_tab()),
        bg_color=SURFACE_TINT_CYAN,
        fg_color=SKY,
        parent_bg=SURFACE,
        border_color=SKY,
        width=88,
        height=32,
        radius=16,
    ).pack(side=tk.RIGHT, padx=4)

    btn_updates_hdr = PillButton(
        header,
        text="Updates",
        command=lambda: (switch_tab("folders"), do_check_updates(True)),
        bg_color=SURFACE_ALT,
        fg_color=CYAN,
        parent_bg=SURFACE,
        border_color=CYAN,
        width=110,
        height=32,
        radius=16,
    )
    btn_updates_hdr.pack(side=tk.RIGHT, padx=4)

    lbl_status = tk.Label(
        header,
        text=f"ONLINE  •  {(lan_urls[0] if lan_urls else f'http://127.0.0.1:{store.port}')}",
        bg="#0D3129",
        fg=GREEN,
        font=("Monospace", 9, "bold"),
        padx=12,
        pady=5,
        highlightthickness=1,
        highlightbackground="#1B6E58",
    )
    lbl_status.pack(side=tk.RIGHT, padx=6)

    # Dismissible GitHub Update Banner Strip (shown dynamically when newer release exists)
    update_banner_outer = tk.Frame(root, bg=BG, padx=14, pady=(0, 6))
    update_banner = tk.Frame(update_banner_outer, bg="#102235", padx=14, pady=8, highlightthickness=1, highlightbackground=CYAN)
    update_banner.pack(fill=tk.X)
    lbl_upd_banner = tk.Label(update_banner, text="", bg="#102235", fg=CYAN, font=("Sans", 9, "bold"))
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
                if state_ui["tab"] == "folders":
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
                if state_ui["tab"] == "folders":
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
        parent_bg="#102235",
        width=84,
        height=28,
        radius=14,
    ).pack(side=tk.RIGHT, padx=(6, 0))
    PillButton(
        update_banner,
        text="View Release",
        command=lambda: open_release_url(store.get_update_status().get("releaseUrl", "")),
        bg_color=SURFACE_ALT,
        fg_color=TEXT,
        parent_bg="#102235",
        width=110,
        height=28,
        radius=14,
    ).pack(side=tk.RIGHT, padx=(6, 0))
    PillButton(
        update_banner,
        text="Install Update",
        command=do_install_update,
        bg_color=GREEN,
        fg_color=BG,
        parent_bg="#102235",
        width=118,
        height=28,
        radius=14,
    ).pack(side=tk.RIGHT)

    def refresh_update_ui() -> None:
        st = store.get_update_status()
        avail = bool(st.get("updateAvailable"))
        if avail:
            btn_updates_hdr.set_style(text="Update Ready", bg_color=SURFACE_TINT_GREEN, fg_color=GREEN, border_color=GREEN)
        else:
            btn_updates_hdr.set_style(text="Updates", bg_color=SURFACE_ALT, fg_color=CYAN, border_color=CYAN)
        if avail and not st.get("dismissed"):
            rel_name = st.get("releaseName") or st.get("latestTag") or "New Release"
            lbl_upd_banner.configure(text=f"GitHub Update Available: {rel_name}  ({st.get('assetName') or 'Linux Host'})")
            if not update_banner_outer.winfo_ismapped():
                update_banner_outer.pack(side=tk.TOP, fill=tk.X, before=body)
        else:
            if update_banner_outer.winfo_ismapped():
                update_banner_outer.pack_forget()

    # Main Split (Floating Sidebar + Content)
    body = tk.Frame(root, bg=BG, padx=14, pady=6)
    body.pack(side=tk.TOP, fill=tk.BOTH, expand=True)

    sidebar = tk.Frame(body, bg=SURFACE, width=224, highlightthickness=1, highlightbackground="#253E63")
    sidebar.pack(side=tk.LEFT, fill=tk.Y, padx=(0, 14))
    sidebar.pack_propagate(False)
    add_accent_strip(sidebar, PURPLE, height=3)

    content = tk.Frame(body, bg=BG)
    content.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)

    # Floating Bottom Now Playing Bar
    player_outer = tk.Frame(root, bg=BG, padx=14, pady=(6, 12))
    player_outer.pack(side=tk.BOTTOM, fill=tk.X)
    player_shell = tk.Frame(player_outer, bg=SURFACE, highlightthickness=1, highlightbackground="#1B5E50")
    player_shell.pack(fill=tk.X)
    add_accent_strip(player_shell, GREEN, height=2)
    player_bar = tk.Frame(player_shell, bg=SURFACE, height=54)
    player_bar.pack(fill=tk.X)
    player_bar.pack_propagate(False)

    lbl_now_playing = tk.Label(
        player_bar,
        text="Ready — select any Movie, TV Show, or Music track to play or inspect metadata",
        bg=SURFACE,
        fg=MUTED,
        font=("Sans", 10),
    )
    lbl_now_playing.pack(side=tk.LEFT, padx=18)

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
        parent_bg=SURFACE,
        width=108,
        height=32,
        radius=16,
    ).pack(side=tk.RIGHT, padx=16, pady=12)

    def current_pair_uri() -> str:
        base_url = lan_urls[0] if lan_urls else f"http://127.0.0.1:{store.port}"
        with store.lock:
            code = store.quick_code
            name = store.server_name
        from urllib.parse import quote
        return (
            f"lootstream://pair?url={quote(base_url, safe='')}"
            f"&code={quote(code, safe='')}"
            f"&name={quote(name, safe='')}"
        )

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
                    canvas.create_rectangle(x0, y0, x0 + cell, y0 + cell, fill="#0B0F19", outline="")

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
        stop_local_player()
        proc, info = _launch_native_media_player(file_path)
        if proc is None:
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
            text=f"Playing ({info}): {item['title']}  •  {item.get('subtitle', '')}",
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
        ed_genres = tk.StringVar(value=", ".join(item.get("genres") or []))
        ed_cast = tk.StringVar(value=", ".join(item.get("cast") or []))
        ed_poster = tk.StringVar(value=item.get("posterUrl") or "")

        tk.Label(manual_box, text="Title:", bg=SURFACE, fg=MUTED).grid(row=1, column=0, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_title, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=32).grid(row=1, column=1, sticky="ew", padx=(4, 14), ipady=3)
        tk.Label(manual_box, text="Year:", bg=SURFACE, fg=MUTED).grid(row=1, column=2, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_year, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=18).grid(row=1, column=3, sticky="ew", padx=4, ipady=3)

        tk.Label(manual_box, text="Rating (0-10):", bg=SURFACE, fg=MUTED).grid(row=2, column=0, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_rating, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=32).grid(row=2, column=1, sticky="ew", padx=(4, 14), ipady=3)
        tk.Label(manual_box, text="Director:", bg=SURFACE, fg=MUTED).grid(row=2, column=2, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_director, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=18).grid(row=2, column=3, sticky="ew", padx=4, ipady=3)

        tk.Label(manual_box, text="Genres:", bg=SURFACE, fg=MUTED).grid(row=3, column=0, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_genres, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=32).grid(row=3, column=1, sticky="ew", padx=(4, 14), ipady=3)
        tk.Label(manual_box, text="Cast:", bg=SURFACE, fg=MUTED).grid(row=3, column=2, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_cast, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, width=18).grid(row=3, column=3, sticky="ew", padx=4, ipady=3)

        tk.Label(manual_box, text="Poster URL:", bg=SURFACE, fg=MUTED).grid(row=4, column=0, sticky="w", pady=3)
        tk.Entry(manual_box, textvariable=ed_poster, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT).grid(row=4, column=1, columnspan=3, sticky="ew", padx=4, ipady=3)

        tk.Label(manual_box, text="Plot Overview:", bg=SURFACE, fg=MUTED).grid(row=5, column=0, sticky="nw", pady=4)
        ed_overview = tk.Text(manual_box, bg=SURFACE_ALT, fg=TEXT, relief=tk.FLAT, height=3, font=("Sans", 9), wrap=tk.WORD)
        ed_overview.grid(row=5, column=1, columnspan=3, sticky="ew", padx=4, pady=4)
        ed_overview.insert("1.0", item.get("overview") or "")
        manual_box.columnconfigure(1, weight=1)
        manual_box.columnconfigure(3, weight=1)

        def save_manual_meta() -> None:
            yr_s = ed_year.get().strip()
            rat_s = ed_rating.get().strip()
            payload = {
                "title": ed_title.get().strip() or item.get("title"),
                "releaseYear": int(yr_s) if yr_s.isdigit() else None,
                "communityRating": float(rat_s) if rat_s else None,
                "director": ed_director.get().strip(),
                "genres": [x.strip() for x in ed_genres.get().split(",") if x.strip()],
                "cast": [x.strip() for x in ed_cast.get().split(",") if x.strip()],
                "posterUrl": ed_poster.get().strip(),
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

    def render_home() -> None:
        clear_content()
        items = store.get_public_items()
        movies_cnt = sum(1 for x in items if x["mediaType"] in ("MOVIE", "VIDEO"))
        tv_cnt = sum(1 for x in items if x["mediaType"] in ("EPISODE", "SERIES"))
        games_cnt = sum(1 for x in items if x["mediaType"] == "GAME")
        music_cnt = sum(1 for x in items if x["mediaType"] == "AUDIO")

        top_row = tk.Frame(content, bg=BG)
        top_row.pack(fill=tk.X, pady=(0, 14))

        hero_shell = tk.Frame(top_row, bg=SURFACE_TINT_CYAN, highlightthickness=1, highlightbackground="#25638A")
        hero_shell.pack(side=tk.LEFT, fill=tk.BOTH, expand=True, padx=(0, 14))
        add_accent_strip(hero_shell, CYAN, height=3)
        hero = tk.Frame(hero_shell, bg=SURFACE_TINT_CYAN, padx=20, pady=16)
        hero.pack(fill=tk.BOTH, expand=True)

        tk.Label(hero, text="PERSONAL MEDIA HOST", bg=CYAN, fg=BG, font=("Sans", 8, "bold"), padx=8, pady=2).pack(anchor="w", pady=(0, 6))
        tk.Label(hero, text=store.server_name, bg=SURFACE_TINT_CYAN, fg=TEXT, font=("Sans", 17, "bold")).pack(anchor="w")
        tk.Label(
            hero,
            text="Play Movies, TV Shows, Games & Music directly with IMDb posters & episode names, or pair Android on Wi-Fi.",
            bg=SURFACE_TINT_CYAN,
            fg=MUTED,
            wraplength=540,
            justify="left",
            font=("Sans", 10),
        ).pack(anchor="w", pady=(6, 14))

        stats_frame = tk.Frame(hero, bg=SURFACE_TINT_CYAN)
        stats_frame.pack(fill=tk.X, pady=(0, 14))
        for label_txt, count_val, accent, tint_bg in (
            ("Movies", movies_cnt, CYAN, "#112844"),
            ("TV Shows", tv_cnt, PURPLE, SURFACE_TINT_PURPLE),
            ("Games", games_cnt, GOLD, SURFACE_TINT_GOLD),
            ("Music", music_cnt, GREEN, SURFACE_TINT_GREEN),
        ):
            card = tk.Frame(stats_frame, bg=tint_bg, highlightthickness=1, highlightbackground=accent)
            card.pack(side=tk.LEFT, fill=tk.X, expand=True, padx=(0, 8))
            add_accent_strip(card, accent, height=3)
            inner_c = tk.Frame(card, bg=tint_bg, padx=12, pady=8)
            inner_c.pack(fill=tk.X)
            tk.Label(inner_c, text=str(count_val), bg=tint_bg, fg=accent, font=("Sans", 18, "bold")).pack(anchor="w")
            tk.Label(inner_c, text=label_txt, bg=tint_bg, fg=TEXT, font=("Sans", 9, "bold")).pack(anchor="w")

        btns = tk.Frame(hero, bg=SURFACE_TINT_CYAN)
        btns.pack(anchor="w")
        PillButton(btns, text="Browse Movies", command=lambda: switch_tab("movies"), bg_color=CYAN, fg_color=BG, parent_bg=SURFACE_TINT_CYAN, border_color=CYAN, width=130, height=34, radius=17).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(btns, text="+ Add Media Folder", command=add_folder_via_dialog, bg_color=GREEN, fg_color=BG, parent_bg=SURFACE_TINT_CYAN, border_color=GREEN, width=152, height=34, radius=17).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(btns, text="Rescan Library", command=lambda: (store.scan_library(), refresh_current_tab()), bg_color=SURFACE_ALT, fg_color=SKY, parent_bg=SURFACE_TINT_CYAN, border_color=SKY, width=130, height=34, radius=17).pack(side=tk.LEFT)

        # Easy Wi-Fi Login Card with QR + 6-digit code
        qr_shell = tk.Frame(top_row, bg=SURFACE_TINT_GREEN, highlightthickness=1, highlightbackground="#1E7B64")
        qr_shell.pack(side=tk.RIGHT, fill=tk.Y)
        add_accent_strip(qr_shell, GREEN, height=3)
        qr_card = tk.Frame(qr_shell, bg=SURFACE_TINT_GREEN, padx=16, pady=12)
        qr_card.pack(fill=tk.BOTH, expand=True)

        tk.Label(qr_card, text="Easy Wi-Fi Android Login", bg=SURFACE_TINT_GREEN, fg=GREEN, font=("Sans", 11, "bold")).pack()
        qr_canvas = tk.Canvas(qr_card, width=164, height=164, bg="#FFFFFF", highlightthickness=2, highlightbackground=CYAN)
        qr_canvas.pack(pady=8)
        draw_qr_on_canvas(qr_canvas, current_pair_uri())

        code = store.quick_code
        lbl_code = tk.Label(
            qr_card,
            text=f"{code[:3]} {code[3:]}",
            bg=SURFACE_TINT_GREEN,
            fg=CYAN,
            font=("Monospace", 18, "bold"),
        )
        lbl_code.pack()

        def do_new_code() -> None:
            new_c = store.refresh_quick_code()
            lbl_code.configure(text=f"{new_c[:3]} {new_c[3:]}")
            draw_qr_on_canvas(qr_canvas, current_pair_uri())

        PillButton(
            qr_card,
            text="New 6-Digit Code",
            command=do_new_code,
            bg_color=SURFACE_ALT,
            fg_color=CYAN,
            parent_bg=SURFACE_TINT_GREEN,
            border_color=CYAN,
            width=150,
            height=30,
            radius=15,
        ).pack(pady=(6, 0))

        # Recently Added List
        tk.Label(content, text="Recently Added Media", bg=BG, fg=CYAN, font=("Sans", 12, "bold")).pack(
            anchor="w", pady=(2, 6)
        )
        recent = sorted(items, key=lambda x: x.get("addedAt", 0), reverse=True)[:24]
        render_media_listbox(recent, accent=CYAN)

    def render_media_listbox(items: List[dict], accent: str = CYAN) -> None:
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

        list_wrap = tk.Frame(split, bg=SURFACE, highlightthickness=1, highlightbackground=accent)
        list_wrap.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)
        add_accent_strip(list_wrap, accent, height=3)

        preview = tk.Frame(split, bg=SURFACE, width=296, highlightthickness=1, highlightbackground=PURPLE)
        preview.pack(side=tk.RIGHT, fill=tk.Y, padx=(12, 0))
        preview.pack_propagate(False)
        add_accent_strip(preview, PURPLE, height=3)
        preview_inner = tk.Frame(preview, bg=SURFACE, padx=14, pady=12)
        preview_inner.pack(fill=tk.BOTH, expand=True)

        lbl_prev_title = tk.Label(preview_inner, text="Select an item", bg=SURFACE, fg=TEXT, font=("Sans", 11.5, "bold"), wraplength=260, justify="left")
        lbl_prev_title.pack(anchor="w")
        lbl_prev_meta = tk.Label(preview_inner, text="Metadata summary will appear here.", bg=SURFACE, fg=accent, font=("Sans", 9, "bold"), wraplength=260, justify="left")
        lbl_prev_meta.pack(anchor="w", pady=(4, 8))
        lbl_prev_plot = tk.Label(preview_inner, text="", bg=SURFACE, fg=MUTED, font=("Sans", 9), wraplength=260, justify="left")
        lbl_prev_plot.pack(anchor="w", pady=(0, 8))
        lbl_prev_credits = tk.Label(preview_inner, text="", bg=SURFACE, fg=SKY, font=("Sans", 8, "bold"), wraplength=260, justify="left")
        lbl_prev_credits.pack(anchor="w")

        if not items:
            tk.Label(
                list_wrap,
                text="No matching media files found. Add a media folder or adjust your search.",
                bg=SURFACE,
                fg=MUTED,
                font=("Sans", 10),
            ).pack(pady=40)
            return

        lb = tk.Listbox(
            list_wrap,
            bg=SURFACE,
            fg=TEXT,
            selectbackground="#1E3A5F",
            selectforeground=CYAN,
            font=("Sans", 10),
            relief=tk.FLAT,
            activestyle="none",
        )
        sb = tk.Scrollbar(list_wrap, command=lb.yview)
        lb.configure(yscrollcommand=sb.set)
        sb.pack(side=tk.RIGHT, fill=tk.Y)
        lb.pack(side=tk.LEFT, fill=tk.BOTH, expand=True, padx=8, pady=8)

        for it in items:
            badge = f"[{it['mediaType']}/{it['codecBadge']}]"
            fav = "★ " if it.get("isFavorite") else ""
            watched = " ✓" if it.get("watchStatus") == "WATCHED" else ""
            rat = f" ★{float(it['communityRating']):.1f}" if it.get("communityRating") else ""
            yr = f" ({it['releaseYear']})" if it.get("releaseYear") else ""
            edited = " [Edited]" if it.get("isMetadataManual") else ""
            dur = _format_ms(it.get("durationMs", 0))
            size_str = _format_bytes(it.get("fileSizeBytes", 0))
            meta = f"{dur} • {size_str}".strip(" •")
            lb.insert(tk.END, f"{fav}{it['title']}{yr}{rat}{watched}{edited}   {badge}   {meta}")

        def get_selected() -> Optional[dict]:
            sel = lb.curselection()
            if not sel:
                return None
            return items[sel[0]]

        def update_preview(_e=None) -> None:
            it = get_selected()
            if not it:
                return
            lbl_prev_title.configure(text=it.get("title") or "Untitled")
            bits = [it.get("mediaType", "")]
            if it.get("releaseYear"):
                bits.append(str(it["releaseYear"]))
            if it.get("communityRating") is not None:
                bits.append(f"★ {float(it['communityRating']):.1f}")
            if it.get("metadataProvider"):
                bits.append(it["metadataProvider"])
            lbl_prev_meta.configure(text=" • ".join([b for b in bits if b]))
            lbl_prev_plot.configure(text=(it.get("overview") or "No plot summary fetched yet.")[:320])
            cr_parts = []
            if it.get("director"):
                cr_parts.append(f"Director: {it['director']}")
            if it.get("cast"):
                cr_parts.append(f"Cast: {', '.join(it['cast'][:5])}")
            lbl_prev_credits.configure(text="\n".join(cr_parts))

        lb.bind("<<ListboxSelect>>", update_preview)
        lb.bind("<Double-Button-1>", lambda _e: get_selected() and play_item(get_selected()))

        actions = tk.Frame(content, bg=BG)
        actions.pack(fill=tk.X, pady=(10, 0))
        PillButton(
            actions,
            text="▶ Play Selected",
            command=lambda: get_selected() and play_item(get_selected()),
            bg_color=GREEN,
            fg_color=BG,
            parent_bg=BG,
            width=136,
            height=34,
            radius=17,
        ).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(
            actions,
            text="Info & Fix Match",
            command=lambda: get_selected() and open_fix_metadata_dialog(get_selected()),
            bg_color=CYAN,
            fg_color=BG,
            parent_bg=BG,
            width=142,
            height=34,
            radius=17,
        ).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(
            actions,
            text="★ Favorite",
            command=lambda: (
                get_selected()
                and (
                    store.toggle_favorite(get_selected()["id"], not get_selected().get("isFavorite")),
                    refresh_current_tab(),
                )
            ),
            bg_color=SURFACE_ALT,
            fg_color=GOLD,
            parent_bg=BG,
            width=114,
            height=34,
            radius=17,
        ).pack(side=tk.LEFT, padx=(0, 8))
        PillButton(
            actions,
            text="✓ Watched",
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
            fg_color=PURPLE,
            parent_bg=BG,
            width=114,
            height=34,
            radius=17,
        ).pack(side=tk.LEFT)

    def render_category(title: str, predicate: Callable[[dict], bool], accent: str = CYAN) -> None:
        clear_content()
        hdr = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=accent)
        hdr.pack(fill=tk.X, pady=(0, 10))
        add_accent_strip(hdr, accent, height=3)
        tk.Label(hdr, text=title, bg=SURFACE, fg=accent, font=("Sans", 15, "bold"), padx=14, pady=8).pack(anchor="w")
        items = [x for x in store.get_public_items() if predicate(x)]
        render_media_listbox(items, accent=accent)

    def add_folder_via_dialog() -> None:
        chosen = filedialog.askdirectory(title="Select Movies, TV Shows, or Music folder")
        if chosen:
            store.add_folder(chosen)
            refresh_current_tab()

    def render_folders_tab() -> None:
        clear_content()
        tk.Label(content, text="Folders, Host & Private Metadata Settings", bg=BG, fg=CORAL, font=("Sans", 15, "bold")).pack(
            anchor="w", pady=(0, 10)
        )

        cfg_shell = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=CYAN)
        cfg_shell.pack(fill=tk.X, pady=(0, 10))
        add_accent_strip(cfg_shell, CYAN, height=3)
        cfg = tk.Frame(cfg_shell, bg=SURFACE, padx=16, pady=12)
        cfg.pack(fill=tk.X)

        tk.Label(cfg, text="Host Display Name:", bg=SURFACE, fg=MUTED).grid(row=0, column=0, sticky="w", padx=(0, 8))
        tk.Entry(cfg, textvariable=state_ui["server_name"], bg=SURFACE_ALT, fg=TEXT, width=24, relief=tk.FLAT).grid(
            row=0, column=1, padx=(0, 14), ipady=4
        )
        pin_label = "New PIN (active):" if store.pin else "Pairing PIN (optional):"
        tk.Label(cfg, text=pin_label, bg=SURFACE, fg=MUTED).grid(row=0, column=2, sticky="w", padx=(0, 8))
        tk.Entry(cfg, textvariable=state_ui["pin"], show="*", bg=SURFACE_ALT, fg=TEXT, width=14, relief=tk.FLAT).grid(
            row=0, column=3, padx=(0, 12), ipady=4
        )

        def save_cfg() -> None:
            with store.lock:
                if state_ui["server_name"].get().strip():
                    store.server_name = state_ui["server_name"].get().strip()
                new_pin = state_ui["pin"].get().strip()
                if new_pin:
                    store.pin = new_pin
                    state_ui["pin"].set("")
                store._save_state()
            messagebox.showinfo("LootStream Host", "Saved host settings.")
            refresh_current_tab()

        def clear_pin_cfg() -> None:
            with store.lock:
                store.pin = ""
                store._save_state()
            state_ui["pin"].set("")
            messagebox.showinfo("LootStream Host", "Cleared manual pairing PIN.")
            refresh_current_tab()

        PillButton(cfg, text="Save Settings", command=save_cfg, bg_color=CYAN, fg_color=BG, parent_bg=SURFACE, border_color=CYAN, width=118, height=30, radius=15).grid(row=0, column=4, padx=(0, 6))
        if store.pin:
            PillButton(cfg, text="Clear PIN", command=clear_pin_cfg, bg_color=SURFACE_ALT, fg_color=TEXT, parent_bg=SURFACE, width=96, height=30, radius=15).grid(row=0, column=5)

        # Private TMDb & OMDb Keys Card
        tmdb_set, omdb_set = store.get_metadata_provider_status()
        meta_shell = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=PURPLE)
        meta_shell.pack(fill=tk.X, pady=(0, 10))
        add_accent_strip(meta_shell, PURPLE, height=3)
        meta_cfg = tk.Frame(meta_shell, bg=SURFACE, padx=16, pady=12)
        meta_cfg.pack(fill=tk.X)
        tk.Label(
            meta_cfg,
            text=f"Metadata Providers — IMDb (Built-in Active)  |  TMDb: {'Configured' if tmdb_set else 'Optional'}  |  OMDb: {'Configured' if omdb_set else 'Optional'}",
            bg=SURFACE,
            fg=PURPLE,
            font=("Sans", 9, "bold"),
        ).grid(row=0, column=0, columnspan=5, sticky="w", pady=(0, 8))

        tk.Label(meta_cfg, text="TMDb API Key:", bg=SURFACE, fg=MUTED).grid(row=1, column=0, sticky="w", padx=(0, 6))
        tk.Entry(meta_cfg, textvariable=state_ui["tmdb_key"], show="•", bg=SURFACE_ALT, fg=TEXT, width=24, relief=tk.FLAT).grid(row=1, column=1, padx=(0, 14), ipady=4)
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
        PillButton(btn_meta_row, text="Save Keys", command=save_keys_action, bg_color=GREEN, fg_color=BG, parent_bg=SURFACE, border_color=GREEN, width=96, height=30, radius=15).pack(side=tk.LEFT, padx=(0, 6))
        PillButton(btn_meta_row, text="Clear Keys", command=clear_keys_action, bg_color=SURFACE_ALT, fg_color=CORAL, parent_bg=SURFACE, border_color=CORAL, width=92, height=30, radius=15).pack(side=tk.LEFT)

        # GitHub Auto-Updater Card
        upd_info = store.get_update_status()
        upd_shell = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=GREEN)
        upd_shell.pack(fill=tk.X, pady=(0, 10))
        add_accent_strip(upd_shell, GREEN, height=3)
        upd_cfg = tk.Frame(upd_shell, bg=SURFACE, padx=16, pady=12)
        upd_cfg.pack(fill=tk.X)
        tk.Label(
            upd_cfg,
            text=f"App Updates (GitHub Releases)   —   Installed v{upd_info.get('currentVersion', '1.1.0')} ({upd_info.get('installKind', 'run')})",
            bg=SURFACE,
            fg=GREEN if not upd_info.get("updateAvailable") else GOLD,
            font=("Sans", 9, "bold"),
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
            width=118,
            height=30,
            radius=15,
        ).pack(side=tk.LEFT)

        tk.Label(content, text="Shared Media Folders", bg=BG, fg=GOLD, font=("Sans", 11, "bold")).pack(
            anchor="w", pady=(2, 6)
        )
        fld_box = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=GOLD)
        fld_box.pack(fill=tk.BOTH, expand=True)
        add_accent_strip(fld_box, GOLD, height=3)

        lb_folders = tk.Listbox(fld_box, bg=SURFACE, fg=TEXT, selectbackground="#1E3A5F", relief=tk.FLAT, font=("Sans", 10))
        lb_folders.pack(side=tk.LEFT, fill=tk.BOTH, expand=True, padx=8, pady=8)
        for f in store.folders:
            lb_folders.insert(tk.END, f)

        fld_btns = tk.Frame(fld_box, bg=SURFACE, padx=12, pady=10)
        fld_btns.pack(side=tk.RIGHT, fill=tk.Y)
        PillButton(fld_btns, text="+ Add Folder", command=add_folder_via_dialog, bg_color=GREEN, fg_color=BG, parent_bg=SURFACE, border_color=GREEN, width=148, height=34, radius=17).pack(pady=(0, 8))
        PillButton(
            fld_btns,
            text="Remove Selected",
            command=lambda: (
                lb_folders.curselection()
                and (store.remove_folder(store.folders[lb_folders.curselection()[0]]), refresh_current_tab())
            ),
            bg_color=SURFACE_ALT,
            fg_color="#F87171",
            parent_bg=SURFACE,
            border_color=CORAL,
            width=148,
            height=34,
            radius=17,
        ).pack(pady=(0, 8))
        PillButton(fld_btns, text="Rescan Library", command=lambda: (store.scan_library(), refresh_current_tab()), bg_color=SURFACE_ALT, fg_color=PURPLE, parent_bg=SURFACE, border_color=PURPLE, width=148, height=34, radius=17).pack()

    nav_buttons: Dict[str, PillButton] = {}
    nav_accents: Dict[str, Tuple[str, str]] = {
        "home": (CYAN, SURFACE_TINT_CYAN),
        "movies": (SKY, "#112844"),
        "tv": (PURPLE, SURFACE_TINT_PURPLE),
        "games": (GOLD, SURFACE_TINT_GOLD),
        "music": (GREEN, SURFACE_TINT_GREEN),
        "folders": (CORAL, SURFACE_TINT_CORAL),
    }

    def render_tv_shows() -> None:
        clear_content()
        all_eps = [x for x in store.get_public_items() if x["mediaType"] in ("EPISODE", "SERIES")]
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
            grp = groups.setdefault(skey, {"title": sname, "seasons": {}, "items": []})
            grp["items"].append(ep)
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

            hdr_shell = tk.Frame(content, bg=SURFACE_TINT_PURPLE, highlightthickness=1, highlightbackground=PURPLE)
            hdr_shell.pack(fill=tk.X, pady=(0, 8))
            add_accent_strip(hdr_shell, PURPLE, height=3)
            hdr_row = tk.Frame(hdr_shell, bg=SURFACE_TINT_PURPLE, padx=12, pady=10)
            hdr_row.pack(fill=tk.X)
            PillButton(
                hdr_row,
                text="← All Shows",
                command=lambda: (state_ui.update({"selected_show": None, "selected_season": None}), render_tv_shows()),
                bg_color=SURFACE_ALT,
                fg_color=CYAN,
                parent_bg=SURFACE_TINT_PURPLE,
                border_color=CYAN,
                width=116,
                height=30,
                radius=15,
            ).pack(side=tk.LEFT, padx=(0, 12))
            tk.Label(hdr_row, text=f"{grp['title']} — Season {cur_s}", bg=SURFACE_TINT_PURPLE, fg="#E9D5FF", font=("Sans", 15, "bold")).pack(
                side=tk.LEFT
            )

            s_bar = tk.Frame(content, bg=BG)
            s_bar.pack(fill=tk.X, pady=(0, 8))
            for snum in seasons_sorted:
                is_act = snum == cur_s
                PillButton(
                    s_bar,
                    text=f"Season {snum} ({len(grp['seasons'][snum])})",
                    command=lambda sn=snum: (state_ui.update({"selected_season": sn}), render_tv_shows()),
                    bg_color=PURPLE if is_act else SURFACE_ALT,
                    fg_color=TEXT,
                    parent_bg=BG,
                    border_color=PURPLE if is_act else BORDER,
                    width=118,
                    height=30,
                    radius=15,
                ).pack(side=tk.LEFT, padx=(0, 6))

            eps_in_s = sorted(grp["seasons"][cur_s], key=lambda e: (e.get("episodeNumber") or 0, e.get("title") or ""))
            render_media_listbox(eps_in_s, accent=PURPLE)
            return

        tv_hdr = tk.Frame(content, bg=SURFACE_TINT_PURPLE, highlightthickness=1, highlightbackground=PURPLE)
        tv_hdr.pack(fill=tk.X, pady=(0, 10))
        add_accent_strip(tv_hdr, PURPLE, height=3)
        tk.Label(tv_hdr, text=f"TV Shows ({len(groups)}) — Pick a Show to browse Seasons & Episodes", bg=SURFACE_TINT_PURPLE, fg="#E9D5FF", font=("Sans", 14, "bold"), padx=14, pady=8).pack(
            anchor="w"
        )
        if not groups:
            tk.Label(content, text="No TV shows found yet.", bg=BG, fg=MUTED, font=("Sans", 10)).pack(anchor="w", pady=16)
            return
        shows_wrap = tk.Frame(content, bg=SURFACE, highlightthickness=1, highlightbackground=PURPLE)
        shows_wrap.pack(fill=tk.BOTH, expand=True)
        lb_shows = tk.Listbox(shows_wrap, bg=SURFACE, fg=TEXT, selectbackground="#322359", selectforeground="#E9D5FF", font=("Sans", 11, "bold"), relief=tk.FLAT)
        lb_shows.pack(fill=tk.BOTH, expand=True, padx=8, pady=8)
        ordered_keys = sorted(groups.keys(), key=lambda k: groups[k]["title"].lower())
        for k in ordered_keys:
            g = groups[k]
            lb_shows.insert(tk.END, f"📺  {g['title']}   —   {len(g['seasons'])} Seasons • {len(g['items'])} Episodes")

        def open_selected_show(_e=None) -> None:
            sel = lb_shows.curselection()
            if not sel:
                return
            k = ordered_keys[sel[0]]
            state_ui["selected_show"] = k
            state_ui["selected_season"] = sorted(groups[k]["seasons"].keys())[0]
            render_tv_shows()

        lb_shows.bind("<Double-Button-1>", open_selected_show)
        PillButton(content, text="Open Show Seasons", command=open_selected_show, bg_color=PURPLE, fg_color=TEXT, parent_bg=BG, border_color=PURPLE, width=165, height=34, radius=17).pack(anchor="w", pady=(8, 0))

    def refresh_current_tab(*_args) -> None:
        tab = state_ui["tab"]
        for key, btn in nav_buttons.items():
            accent_c, tint_c = nav_accents.get(key, (CYAN, SURFACE_TINT_CYAN))
            if key == tab:
                btn.set_style(bg_color=tint_c, fg_color=accent_c, border_color=accent_c)
            else:
                btn.set_style(bg_color=SURFACE, fg_color=TEXT, border_color=SURFACE)
        if tab == "home":
            render_home()
        elif tab == "movies":
            render_category("Movies", lambda x: x["mediaType"] in ("MOVIE", "VIDEO"), accent=SKY)
        elif tab == "tv":
            render_tv_shows()
        elif tab == "games":
            render_category("Games", lambda x: x["mediaType"] == "GAME", accent=GOLD)
        elif tab == "music":
            render_category("Music", lambda x: x["mediaType"] == "AUDIO", accent=GREEN)
        elif tab == "folders":
            render_folders_tab()

    def switch_tab(tab_name: str) -> None:
        if tab_name != state_ui["tab"]:
            state_ui["selected_show"] = None
            state_ui["selected_season"] = None
        state_ui["tab"] = tab_name
        refresh_current_tab()

    state_ui["search"].trace_add("write", refresh_current_tab)

    tk.Label(sidebar, text="NAVIGATION", bg=SURFACE, fg=CYAN, font=("Sans", 8, "bold")).pack(
        anchor="w", padx=18, pady=(14, 8)
    )
    for key, label in (
        ("home", "Home & QR Login"),
        ("movies", "Movies"),
        ("tv", "TV Shows"),
        ("games", "Games"),
        ("music", "Music"),
        ("folders", "Folders & Server"),
    ):
        btn = PillButton(
            sidebar,
            text=label,
            command=lambda k=key: switch_tab(k),
            bg_color=SURFACE,
            fg_color=TEXT,
            parent_bg=SURFACE,
            border_color=SURFACE,
            width=196,
            height=40,
            radius=20,
            anchor="w",
            font=("Sans", 10, "bold"),
        )
        btn.pack(padx=14, pady=3)
        nav_buttons[key] = btn

    refresh_current_tab()
    refresh_update_ui()
    root.after(2800, refresh_update_ui)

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
