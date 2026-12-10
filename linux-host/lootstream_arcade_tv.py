#!/usr/bin/env python3
"""
LootStream Arcade TV Session Manager, Pure-Python QR PNG Generator,
Phone Touch Controller UI, and Libretro Headless Frame Streamer (for Roku & TV).

Zero external Python dependencies required (standard library only).
"""

import base64
import ctypes
import os
import secrets
import struct
import threading
import time
import zlib
from typing import Callable, Dict, List, Optional, Tuple


# ==============================================================================
# Pure-Python ISO/IEC 18004 QR Code Generator (Versions 1..8, ECC Level M)
# ==============================================================================

_QR_GF_EXP = [0] * 512
_QR_GF_LOG = [0] * 256
_val = 1
for _i in range(255):
    _QR_GF_EXP[_i] = _val
    _QR_GF_LOG[_val] = _i
    _val <<= 1
    if _val & 0x100:
        _val ^= 0x11D
for _i in range(255, 512):
    _QR_GF_EXP[_i] = _QR_GF_EXP[_i - 255]


def _gf_mul(a: int, b: int) -> int:
    if a == 0 or b == 0:
        return 0
    return _QR_GF_EXP[_QR_GF_LOG[a] + _QR_GF_LOG[b]]


def _rs_generator_poly(degree: int) -> List[int]:
    poly = [1]
    for i in range(degree):
        next_poly = [0] * (len(poly) + 1)
        factor = _QR_GF_EXP[i]
        for j, coef in enumerate(poly):
            next_poly[j] ^= coef
            next_poly[j + 1] ^= _gf_mul(coef, factor)
        poly = next_poly
    return poly


def _rs_encode(data: List[int], ec_count: int) -> List[int]:
    gen = _rs_generator_poly(ec_count)
    res = list(data) + [0] * ec_count
    for i in range(len(data)):
        coef = res[i]
        if coef != 0:
            for j in range(len(gen)):
                res[i + j] ^= _gf_mul(gen[j], coef)
    return res[len(data):]


# ECC Level M specs: (version, total_codewords, ec_per_block, group1_blocks, g1_data, group2_blocks, g2_data, align_coords)
_QR_VERSION_SPECS_M = [
    (1, 26, 10, 1, 16, 0, 0, []),
    (2, 44, 16, 1, 28, 0, 0, [6, 18]),
    (3, 70, 26, 1, 44, 0, 0, [6, 22]),
    (4, 100, 18, 2, 32, 0, 0, [6, 26]),
    (5, 134, 24, 2, 43, 0, 0, [6, 30]),
    (6, 172, 16, 4, 27, 0, 0, [6, 34]),
    (7, 196, 18, 4, 31, 0, 0, [6, 22, 38]),
    (8, 242, 22, 2, 38, 2, 39, [6, 24, 42]),
]


def _encode_qr_matrix(text: str) -> List[List[int]]:
    raw = text.encode("utf-8")
    chosen = None
    for spec in _QR_VERSION_SPECS_M:
        ver, _tot, _ec, g1_b, g1_d, g2_b, g2_d, _align = spec
        cap_bytes = g1_b * g1_d + g2_b * g2_d
        # 4-bit mode + 8-bit length + 4-bit terminator -> 2 bytes header overhead
        if len(raw) + 2 <= cap_bytes:
            chosen = spec
            break
    if chosen is None:
        raw = raw[:150]
        chosen = _QR_VERSION_SPECS_M[-1]

    ver, total_cw, ec_per_blk, g1_b, g1_d, g2_b, g2_d, align_coords = chosen
    total_data_cw = g1_b * g1_d + g2_b * g2_d

    bits: List[int] = []

    def push_bits(v: int, length: int) -> None:
        for shift in range(length - 1, -1, -1):
            bits.append((v >> shift) & 1)

    push_bits(0b0100, 4)  # Byte mode
    push_bits(len(raw), 8)
    for b in raw:
        push_bits(b, 8)
    term_len = min(4, total_data_cw * 8 - len(bits))
    push_bits(0, term_len)
    while len(bits) % 8 != 0:
        bits.append(0)

    data_cw: List[int] = []
    for i in range(0, len(bits), 8):
        byte_val = 0
        for j in range(8):
            byte_val = (byte_val << 1) | bits[i + j]
        data_cw.append(byte_val)

    pad_bytes = (0xEC, 0x11)
    pad_idx = 0
    while len(data_cw) < total_data_cw:
        data_cw.append(pad_bytes[pad_idx % 2])
        pad_idx += 1

    blocks_data: List[List[int]] = []
    blocks_ec: List[List[int]] = []
    offset = 0
    for _ in range(g1_b):
        blk = data_cw[offset : offset + g1_d]
        offset += g1_d
        blocks_data.append(blk)
        blocks_ec.append(_rs_encode(blk, ec_per_blk))
    for _ in range(g2_b):
        blk = data_cw[offset : offset + g2_d]
        offset += g2_d
        blocks_data.append(blk)
        blocks_ec.append(_rs_encode(blk, ec_per_blk))

    interleaved: List[int] = []
    max_data_len = max(g1_d, g2_d)
    for i in range(max_data_len):
        for blk in blocks_data:
            if i < len(blk):
                interleaved.append(blk[i])
    for i in range(ec_per_blk):
        for ec in blocks_ec:
            interleaved.append(ec[i])

    stream_bits: List[int] = []
    for cw in interleaved:
        for shift in range(7, -1, -1):
            stream_bits.append((cw >> shift) & 1)
    # Remainder bits (versions 2..6 have 7 remainder bits)
    rem_bits = 7 if 2 <= ver <= 6 else 0
    stream_bits.extend([0] * rem_bits)

    size = 17 + 4 * ver
    grid = [[-1] * size for _ in range(size)]
    reserved = [[False] * size for _ in range(size)]

    def set_func(r: int, c: int, val: int) -> None:
        if 0 <= r < size and 0 <= c < size:
            grid[r][c] = val
            reserved[r][c] = True

    def place_finder(top: int, left: int) -> None:
        for dr in range(-1, 8):
            for dc in range(-1, 8):
                r, c = top + dr, left + dc
                if 0 <= r < size and 0 <= c < size:
                    if 0 <= dr <= 6 and 0 <= dc <= 6:
                        on = (
                            dr in (0, 6)
                            or dc in (0, 6)
                            or (2 <= dr <= 4 and 2 <= dc <= 4)
                        )
                        set_func(r, c, 1 if on else 0)
                    else:
                        set_func(r, c, 0)

    place_finder(0, 0)
    place_finder(0, size - 7)
    place_finder(size - 7, 0)

    # Alignment patterns
    for ar in align_coords:
        for ac in align_coords:
            if (ar == 6 and ac == 6) or (ar == 6 and ac == size - 7) or (ar == size - 7 and ac == 6):
                continue
            for dr in range(-2, 3):
                for dc in range(-2, 3):
                    on = abs(dr) == 2 or abs(dc) == 2 or (dr == 0 and dc == 0)
                    set_func(ar + dr, ac + dc, 1 if on else 0)

    # Timing patterns
    for i in range(8, size - 8):
        bit = 1 if i % 2 == 0 else 0
        if not reserved[6][i]:
            set_func(6, i, bit)
        if not reserved[i][6]:
            set_func(i, 6, bit)

    # Dark module & format reserve
    set_func(4 * ver + 9, 8, 1)
    for i in range(9):
        if i != 6:
            reserved[8][i] = True
            reserved[i][8] = True
    for i in range(8):
        reserved[8][size - 1 - i] = True
        reserved[size - 1 - i][8] = True

    if ver >= 7:
        # Reserve version info blocks (3x6 and 6x3)
        for i in range(6):
            for j in range(3):
                reserved[size - 11 + j][i] = True
                reserved[i][size - 11 + j] = True

    # Place data bits
    bit_idx = 0
    col = size - 1
    upward = True
    while col > 0:
        if col == 6:
            col -= 1
        rows = range(size - 1, -1, -1) if upward else range(size)
        for r in rows:
            for dc in (0, -1):
                c = col + dc
                if not reserved[r][c]:
                    val = stream_bits[bit_idx] if bit_idx < len(stream_bits) else 0
                    bit_idx += 1
                    grid[r][c] = val
        upward = not upward
        col -= 2

    # Format bits helper (ECC M = 00)
    def apply_format_and_version(mat: List[List[int]], mask_id: int) -> None:
        fmt_data = (0b00 << 3) | mask_id
        rem = fmt_data << 10
        for i in range(4, -1, -1):
            if rem & (1 << (i + 10)):
                rem ^= 0b10100110111 << i
        fmt_bits = ((fmt_data << 10) | rem) ^ 0b101010000010010

        coords1 = [
            (8, 0), (8, 1), (8, 2), (8, 3), (8, 4), (8, 5), (8, 7), (8, 8),
            (7, 8), (5, 8), (4, 8), (3, 8), (2, 8), (1, 8), (0, 8),
        ]
        coords2 = [
            (size - 1, 8), (size - 2, 8), (size - 3, 8), (size - 4, 8),
            (size - 5, 8), (size - 6, 8), (size - 7, 8),
            (8, size - 8), (8, size - 7), (8, size - 6), (8, size - 5),
            (8, size - 4), (8, size - 3), (8, size - 2), (8, size - 1),
        ]
        for idx_b in range(15):
            b = (fmt_bits >> (14 - idx_b)) & 1
            r1, c1 = coords1[idx_b]
            r2, c2 = coords2[idx_b]
            mat[r1][c1] = b
            mat[r2][c2] = b

        if ver >= 7:
            v_rem = ver << 12
            for i in range(5, -1, -1):
                if v_rem & (1 << (i + 12)):
                    v_rem ^= 0b1111100100101 << i
            v_bits = (ver << 12) | v_rem
            for idx_v in range(18):
                b = (v_bits >> idx_v) & 1
                row = idx_v // 3
                col_v = size - 11 + (idx_v % 3)
                mat[row][col_v] = b
                mat[col_v][row] = b

    def mask_fn(mask_id: int, r: int, c: int) -> bool:
        if mask_id == 0:
            return (r + c) % 2 == 0
        if mask_id == 1:
            return r % 2 == 0
        if mask_id == 2:
            return c % 3 == 0
        if mask_id == 3:
            return (r + c) % 3 == 0
        if mask_id == 4:
            return (r // 2 + c // 3) % 2 == 0
        if mask_id == 5:
            return (r * c) % 2 + (r * c) % 3 == 0
        if mask_id == 6:
            return ((r * c) % 2 + (r * c) % 3) % 2 == 0
        return ((r + c) % 2 + (r * c) % 3) % 2 == 0

    best_mat = None
    best_penalty = 1 << 30
    for mid in range(8):
        cand = [row[:] for row in grid]
        for r in range(size):
            for c in range(size):
                if not reserved[r][c] and mask_fn(mid, r, c):
                    cand[r][c] ^= 1
        apply_format_and_version(cand, mid)
        penalty = _qr_penalty(cand)
        if penalty < best_penalty:
            best_penalty = penalty
            best_mat = cand

    return best_mat if best_mat is not None else grid


def _qr_penalty(mat: List[List[int]]) -> int:
    n = len(mat)
    score = 0
    # Rule 1
    for r in range(n):
        run_c = 1
        for c in range(1, n):
            if mat[r][c] == mat[r][c - 1]:
                run_c += 1
            else:
                if run_c >= 5:
                    score += 3 + (run_c - 5)
                run_c = 1
        if run_c >= 5:
            score += 3 + (run_c - 5)
    for c in range(n):
        run_r = 1
        for r in range(1, n):
            if mat[r][c] == mat[r - 1][c]:
                run_r += 1
            else:
                if run_r >= 5:
                    score += 3 + (run_r - 5)
                run_r = 1
        if run_r >= 5:
            score += 3 + (run_r - 5)
    # Rule 2
    for r in range(n - 1):
        for c in range(n - 1):
            v = mat[r][c]
            if v == mat[r + 1][c] == mat[r][c + 1] == mat[r + 1][c + 1]:
                score += 3
    return score


def _png_chunk(tag: bytes, data: bytes) -> bytes:
    crc = zlib.crc32(tag + data) & 0xFFFFFFFF
    return struct.pack("!I", len(data)) + tag + data + struct.pack("!I", crc)


def rgb_bytes_to_png(width: int, height: int, rgb: bytes) -> bytes:
    stride = width * 3
    raw_rows = bytearray((stride + 1) * height)
    for y in range(height):
        src_off = y * stride
        dst_off = y * (stride + 1)
        raw_rows[dst_off] = 0
        raw_rows[dst_off + 1 : dst_off + 1 + stride] = rgb[src_off : src_off + stride]
    ihdr = struct.pack("!IIBBBBB", width, height, 8, 2, 0, 0, 0)
    idat = zlib.compress(bytes(raw_rows), level=1)
    return (
        b"\x89PNG\r\n\x1a\n"
        + _png_chunk(b"IHDR", ihdr)
        + _png_chunk(b"IDAT", idat)
        + _png_chunk(b"IEND", b"")
    )


def generate_qr_png(text: str, module_px: int = 8, border_modules: int = 2) -> bytes:
    matrix = _encode_qr_matrix(text)
    n = len(matrix)
    img_size = (n + border_modules * 2) * module_px
    dark = b"\x0A\x10\x22"
    light = b"\xFF\xFF\xFF"
    rows = bytearray()
    border_row = b"\x00" + (light * img_size)
    for _ in range(border_modules * module_px):
        rows.extend(border_row)
    side_pad = light * (border_modules * module_px)
    for row in matrix:
        scanline = bytearray(b"\x00")
        scanline.extend(side_pad)
        for cell in row:
            scanline.extend((dark if cell == 1 else light) * module_px)
        scanline.extend(side_pad)
        for _ in range(module_px):
            rows.extend(scanline)
    for _ in range(border_modules * module_px):
        rows.extend(border_row)
    ihdr = struct.pack("!IIBBBBB", img_size, img_size, 8, 2, 0, 0, 0)
    idat = zlib.compress(bytes(rows), level=6)
    return (
        b"\x89PNG\r\n\x1a\n"
        + _png_chunk(b"IHDR", ihdr)
        + _png_chunk(b"IDAT", idat)
        + _png_chunk(b"IEND", b"")
    )


# ==============================================================================
# Tiny Built-In 5x7 Bitmap Font + Fallback Frame Canvas (RGB)
# ==============================================================================

_FONT_5X7: Dict[str, List[str]] = {
    "A": ["01110", "10001", "10001", "11111", "10001", "10001", "10001"],
    "B": ["11110", "10001", "10001", "11110", "10001", "10001", "11110"],
    "C": ["01111", "10000", "10000", "10000", "10000", "10000", "01111"],
    "D": ["11110", "10001", "10001", "10001", "10001", "10001", "11110"],
    "E": ["11111", "10000", "10000", "11110", "10000", "10000", "11111"],
    "F": ["11111", "10000", "10000", "11110", "10000", "10000", "10000"],
    "G": ["01111", "10000", "10000", "10111", "10001", "10001", "01111"],
    "H": ["10001", "10001", "10001", "11111", "10001", "10001", "10001"],
    "I": ["11111", "00100", "00100", "00100", "00100", "00100", "11111"],
    "J": ["00111", "00010", "00010", "00010", "10010", "10010", "01100"],
    "K": ["10001", "10010", "10100", "11000", "10100", "10010", "10001"],
    "L": ["10000", "10000", "10000", "10000", "10000", "10000", "11111"],
    "M": ["10001", "11011", "10101", "10101", "10001", "10001", "10001"],
    "N": ["10001", "11001", "10101", "10011", "10001", "10001", "10001"],
    "O": ["01110", "10001", "10001", "10001", "10001", "10001", "01110"],
    "P": ["11110", "10001", "10001", "11110", "10000", "10000", "10000"],
    "Q": ["01110", "10001", "10001", "10001", "10101", "10010", "01101"],
    "R": ["11110", "10001", "10001", "11110", "10100", "10010", "10001"],
    "S": ["01111", "10000", "10000", "01110", "00001", "00001", "11110"],
    "T": ["11111", "00100", "00100", "00100", "00100", "00100", "00100"],
    "U": ["10001", "10001", "10001", "10001", "10001", "10001", "01110"],
    "V": ["10001", "10001", "10001", "10001", "10001", "01010", "00100"],
    "W": ["10001", "10001", "10001", "10101", "10101", "11011", "10001"],
    "X": ["10001", "10001", "01010", "00100", "01010", "10001", "10001"],
    "Y": ["10001", "10001", "01010", "00100", "00100", "00100", "00100"],
    "Z": ["11111", "00001", "00010", "00100", "01000", "10000", "11111"],
    "0": ["01110", "10011", "10101", "10101", "11001", "10001", "01110"],
    "1": ["00100", "01100", "00100", "00100", "00100", "00100", "01110"],
    "2": ["01110", "10001", "00001", "00110", "01000", "10000", "11111"],
    "3": ["11110", "00001", "00001", "01110", "00001", "00001", "11110"],
    "4": ["00010", "00110", "01010", "10010", "11111", "00010", "00010"],
    "5": ["11111", "10000", "11110", "00001", "00001", "10001", "01110"],
    "6": ["01110", "10000", "10000", "11110", "10001", "10001", "01110"],
    "7": ["11111", "00001", "00010", "00100", "01000", "01000", "01000"],
    "8": ["01110", "10001", "10001", "01110", "10001", "10001", "01110"],
    "9": ["01110", "10001", "10001", "01111", "00001", "00001", "01110"],
    ":": ["00000", "00100", "00100", "00000", "00100", "00100", "00000"],
    ".": ["00000", "00000", "00000", "00000", "00000", "01100", "01100"],
    "-": ["00000", "00000", "00000", "11111", "00000", "00000", "00000"],
    "/": ["00001", "00010", "00010", "00100", "01000", "01000", "10000"],
    "_": ["00000", "00000", "00000", "00000", "00000", "00000", "11111"],
    "(": ["00010", "00100", "01000", "01000", "01000", "00100", "00010"],
    ")": ["01000", "00100", "00010", "00010", "00010", "00100", "01000"],
    "!": ["00100", "00100", "00100", "00100", "00100", "00000", "00100"],
    "+": ["00000", "00100", "00100", "11111", "00100", "00100", "00000"],
    " ": ["00000", "00000", "00000", "00000", "00000", "00000", "00000"],
}


def _fill_rect(buf: bytearray, w: int, h: int, rx: int, ry: int, rw: int, rh: int, color: Tuple[int, int, int]) -> None:
    r, g, b = color
    x0 = max(0, rx)
    x1 = min(w, rx + rw)
    y0 = max(0, ry)
    y1 = min(h, ry + rh)
    if x0 >= x1 or y0 >= y1:
        return
    seg = bytes((r, g, b)) * (x1 - x0)
    for y in range(y0, y1):
        idx = (y * w + x0) * 3
        buf[idx : idx + len(seg)] = seg


def _draw_text(buf: bytearray, w: int, h: int, x: int, y: int, text: str, color: Tuple[int, int, int], scale: int = 2) -> None:
    cx = x
    for ch in text.upper():
        glyph = _FONT_5X7.get(ch, _FONT_5X7[" "])
        for gr, row in enumerate(glyph):
            for gc, px in enumerate(row):
                if px == "1":
                    _fill_rect(buf, w, h, cx + gc * scale, y + gr * scale, scale, scale, color)
        cx += 6 * scale


def render_companion_status_png(
    title: str,
    system: str,
    buttons_mask: int,
    clients_count: int,
    note: str,
) -> bytes:
    w, h = 512, 384
    buf = bytearray(b"\x09\x0F\x22" * (w * h))
    # Header bar
    _fill_rect(buf, w, h, 0, 0, w, 54, (17, 29, 58))
    _fill_rect(buf, w, h, 0, 52, w, 3, (0, 229, 255))
    sys_color = (109, 40, 217) if system.lower() == "snes" else (220, 38, 38)
    _fill_rect(buf, w, h, 18, 13, 66, 28, sys_color)
    _draw_text(buf, w, h, 28, 20, system.upper()[:4], (255, 255, 255), scale=2)
    _draw_text(buf, w, h, 96, 20, title[:28], (248, 250, 252), scale=2)

    # Status pill
    conn_col = (0, 255, 135) if clients_count > 0 else (245, 158, 11)
    conn_txt = f"PHONE CONTROLLER ACTIVE ({clients_count})" if clients_count > 0 else "WAITING FOR PHONE QR SCAN"
    _draw_text(buf, w, h, 24, 74, conn_txt, conn_col, scale=2)

    # Interactive virtual D-Pad + Buttons visualizer so phone presses show immediately on TV
    def is_on(bid: int) -> bool:
        return bool(buttons_mask & (1 << bid))

    pad_bg = (30, 41, 59)
    hi_cyan = (0, 229, 255)
    _fill_rect(buf, w, h, 72, 128, 38, 38, hi_cyan if is_on(4) else pad_bg)   # Up
    _fill_rect(buf, w, h, 72, 204, 38, 38, hi_cyan if is_on(5) else pad_bg)   # Down
    _fill_rect(buf, w, h, 34, 166, 38, 38, hi_cyan if is_on(6) else pad_bg)   # Left
    _fill_rect(buf, w, h, 110, 166, 38, 38, hi_cyan if is_on(7) else pad_bg)  # Right
    _fill_rect(buf, w, h, 72, 166, 38, 38, (15, 23, 42))

    # Select & Start
    _fill_rect(buf, w, h, 184, 198, 60, 24, (0, 255, 135) if is_on(2) else pad_bg)
    _draw_text(buf, w, h, 196, 204, "SEL", (255, 255, 255), scale=2)
    _fill_rect(buf, w, h, 256, 198, 72, 24, (0, 255, 135) if is_on(3) else pad_bg)
    _draw_text(buf, w, h, 264, 204, "START", (255, 255, 255), scale=2)

    # Face buttons (X, Y, A, B)
    _fill_rect(buf, w, h, 396, 128, 38, 38, (59, 130, 246) if is_on(9) else pad_bg)  # X
    _draw_text(buf, w, h, 409, 140, "X", (255, 255, 255), scale=2)
    _fill_rect(buf, w, h, 356, 168, 38, 38, (34, 197, 94) if is_on(1) else pad_bg)   # Y
    _draw_text(buf, w, h, 369, 180, "Y", (255, 255, 255), scale=2)
    _fill_rect(buf, w, h, 436, 168, 38, 38, (239, 68, 68) if is_on(8) else pad_bg)   # A
    _draw_text(buf, w, h, 449, 180, "A", (255, 255, 255), scale=2)
    _fill_rect(buf, w, h, 396, 208, 38, 38, (234, 179, 8) if is_on(0) else pad_bg)   # B
    _draw_text(buf, w, h, 409, 220, "B", (255, 255, 255), scale=2)

    _draw_text(buf, w, h, 20, 290, "LIBRETRO CORE MISSING ON LINUX HOST", (248, 113, 113), scale=2)
    _draw_text(buf, w, h, 20, 314, (note or "INSTALL RETROARCH + NES/SNES CORES FOR LIVE VIDEO")[:38], (148, 163, 184), scale=2)
    _draw_text(buf, w, h, 20, 342, "E.G. APT INSTALL LIBRETRO-NESTOPIA LIBRETRO-SNES9X", (56, 189, 248), scale=2)
    return rgb_bytes_to_png(w, h, bytes(buf))


# ==============================================================================
# Libretro Headless Frame Runner via Standard Library ctypes
# ==============================================================================

_RETRO_ENVIRONMENT_GET_CAN_DUPE = 3
_RETRO_ENVIRONMENT_SET_PIXEL_FORMAT = 10
_RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY = 9
_RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY = 31
_RETRO_PIXEL_0RGB1555 = 0
_RETRO_PIXEL_XRGB8888 = 1
_RETRO_PIXEL_RGB565 = 2
_RETRO_DEVICE_JOYPAD = 1
_RETRO_MEMORY_SAVE_RAM = 0


class _RetroGameInfo(ctypes.Structure):
    _fields_ = [
        ("path", ctypes.c_char_p),
        ("data", ctypes.c_void_p),
        ("size", ctypes.c_size_t),
        ("meta", ctypes.c_char_p),
    ]


class LibretroHeadlessRunner:
    """Runs a *_libretro.so core in-process via ctypes, rendering live PNG frames & syncing SRAM/States."""

    def __init__(
        self,
        core_path: str,
        rom_bytes: bytes,
        rom_name: str,
        system_dir: str,
        save_dir: str,
        initial_sram: bytes = b"",
        initial_state: bytes = b"",
    ) -> None:
        self.core_path = core_path
        self.rom_bytes = rom_bytes
        self.rom_name = rom_name
        self.system_dir = system_dir
        self.save_dir = save_dir
        self.initial_sram = initial_sram
        self.initial_state = initial_state

        self.pixel_format = _RETRO_PIXEL_RGB565
        self.buttons_mask = 0
        self.latest_png: Optional[bytes] = None
        self.frame_seq = 0
        self.last_error = ""
        self._stop = threading.Event()
        self._core_lock = threading.Lock()
        self._frame_lock = threading.Lock()
        self._raw_frame_meta: Optional[Tuple[bytes, int, int, int, int]] = None
        self._lib = None
        self._thread: Optional[threading.Thread] = None
        self._callbacks = []

    def start(self) -> Tuple[bool, str]:
        try:
            lib = ctypes.CDLL(self.core_path)
            self._lib = lib

            # Signatures
            ENV_CB = ctypes.CFUNCTYPE(ctypes.c_bool, ctypes.c_uint, ctypes.c_void_p)
            VIDEO_CB = ctypes.CFUNCTYPE(None, ctypes.c_void_p, ctypes.c_uint, ctypes.c_uint, ctypes.c_size_t)
            AUDIO_CB = ctypes.CFUNCTYPE(None, ctypes.c_int16, ctypes.c_int16)
            AUDIO_BATCH_CB = ctypes.CFUNCTYPE(ctypes.c_size_t, ctypes.POINTER(ctypes.c_int16), ctypes.c_size_t)
            INPUT_POLL_CB = ctypes.CFUNCTYPE(None)
            INPUT_STATE_CB = ctypes.CFUNCTYPE(ctypes.c_int16, ctypes.c_uint, ctypes.c_uint, ctypes.c_uint, ctypes.c_uint)

            sys_dir_bytes = ctypes.create_string_buffer(self.system_dir.encode("utf-8"))
            save_dir_bytes = ctypes.create_string_buffer(self.save_dir.encode("utf-8"))

            def on_env(cmd: int, data_ptr: int) -> bool:
                if cmd == _RETRO_ENVIRONMENT_GET_CAN_DUPE and data_ptr:
                    ctypes.c_bool.from_address(data_ptr).value = True
                    return True
                if cmd == _RETRO_ENVIRONMENT_SET_PIXEL_FORMAT and data_ptr:
                    self.pixel_format = ctypes.c_int.from_address(data_ptr).value
                    return True
                if cmd == _RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY and data_ptr:
                    ctypes.c_void_p.from_address(data_ptr).value = ctypes.addressof(sys_dir_bytes)
                    return True
                if cmd == _RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY and data_ptr:
                    ctypes.c_void_p.from_address(data_ptr).value = ctypes.addressof(save_dir_bytes)
                    return True
                return False

            def on_video(data_ptr, width: int, height: int, pitch: int) -> None:
                if not data_ptr or width <= 0 or height <= 0:
                    return
                if self.frame_seq % 2 != 0:
                    return
                total = pitch * height
                raw = ctypes.string_at(data_ptr, total)
                with self._frame_lock:
                    self._raw_frame_meta = (raw, width, height, pitch, self.pixel_format)

            def on_audio(left: int, right: int) -> None:
                return

            def on_audio_batch(data_ptr, frames: int) -> int:
                return frames

            def on_input_poll() -> None:
                return

            def on_input_state(port: int, device: int, index: int, bid: int) -> int:
                if port == 0 and (device & 0xFF) == _RETRO_DEVICE_JOYPAD and bid < 16:
                    return 1 if (self.buttons_mask & (1 << bid)) else 0
                return 0

            env_cb = ENV_CB(on_env)
            vid_cb = VIDEO_CB(on_video)
            aud_cb = AUDIO_CB(on_audio)
            audb_cb = AUDIO_BATCH_CB(on_audio_batch)
            poll_cb = INPUT_POLL_CB(on_input_poll)
            in_cb = INPUT_STATE_CB(on_input_state)
            self._callbacks = [env_cb, vid_cb, aud_cb, audb_cb, poll_cb, in_cb, sys_dir_bytes, save_dir_bytes]

            lib.retro_set_environment(env_cb)
            lib.retro_set_video_refresh(vid_cb)
            lib.retro_set_audio_sample(aud_cb)
            lib.retro_set_audio_sample_batch(audb_cb)
            lib.retro_set_input_poll(poll_cb)
            lib.retro_set_input_state(in_cb)
            lib.retro_init()

            rom_buf = ctypes.create_string_buffer(self.rom_bytes)
            self._callbacks.append(rom_buf)
            tmp_rom_path = os.path.join(self.save_dir, self.rom_name or "game.rom")
            try:
                with open(tmp_rom_path, "wb") as rf:
                    rf.write(self.rom_bytes)
            except OSError:
                pass
            info = _RetroGameInfo(
                path=tmp_rom_path.encode("utf-8"),
                data=ctypes.cast(rom_buf, ctypes.c_void_p),
                size=len(self.rom_bytes),
                meta=None,
            )
            lib.retro_load_game.restype = ctypes.c_bool
            if not lib.retro_load_game(ctypes.byref(info)):
                lib.retro_deinit()
                return False, "Libretro core rejected cartridge ROM."

            if self.initial_sram:
                try:
                    lib.retro_get_memory_size.restype = ctypes.c_size_t
                    lib.retro_get_memory_data.restype = ctypes.c_void_p
                    sram_sz = lib.retro_get_memory_size(_RETRO_MEMORY_SAVE_RAM)
                    sram_ptr = lib.retro_get_memory_data(_RETRO_MEMORY_SAVE_RAM)
                    if sram_ptr and sram_sz > 0:
                        copy_len = min(sram_sz, len(self.initial_sram))
                        ctypes.memmove(sram_ptr, self.initial_sram[:copy_len], copy_len)
                except Exception:
                    pass

            if self.initial_state:
                try:
                    lib.retro_unserialize.restype = ctypes.c_bool
                    st_buf = ctypes.create_string_buffer(self.initial_state)
                    lib.retro_unserialize(st_buf, len(self.initial_state))
                except Exception:
                    pass

            self._thread = threading.Thread(target=self._run_loop, name="lootstream-libretro-tv", daemon=True)
            self._thread.start()
            return True, "ok"
        except Exception as exc:
            self.last_error = str(exc)
            return False, str(exc)

    def _run_loop(self) -> None:
        target_dt = 1.0 / 60.0
        while not self._stop.is_set():
            t0 = time.monotonic()
            try:
                with self._core_lock:
                    if self._lib is not None:
                        self._lib.retro_run()
                self.frame_seq += 1
                meta = None
                with self._frame_lock:
                    if self._raw_frame_meta is not None:
                        meta = self._raw_frame_meta
                        self._raw_frame_meta = None
                if meta is not None:
                    self.latest_png = _convert_libretro_frame_to_png(*meta)
            except Exception as exc:
                self.last_error = str(exc)
                break
            elapsed = time.monotonic() - t0
            sleep_for = target_dt - elapsed
            if sleep_for > 0.001:
                time.sleep(sleep_for)

    def capture_save_bytes(self) -> Tuple[bytes, bytes]:
        state_bytes = b""
        sram_bytes = b""
        lib = self._lib
        if lib is None:
            return state_bytes, sram_bytes
        with self._core_lock:
            try:
                lib.retro_serialize_size.restype = ctypes.c_size_t
                lib.retro_serialize.restype = ctypes.c_bool
                sz = lib.retro_serialize_size()
                if sz > 0:
                    buf = ctypes.create_string_buffer(sz)
                    if lib.retro_serialize(buf, sz):
                        state_bytes = bytes(buf.raw)
            except Exception:
                pass
            try:
                lib.retro_get_memory_size.restype = ctypes.c_size_t
                lib.retro_get_memory_data.restype = ctypes.c_void_p
                sram_sz = lib.retro_get_memory_size(_RETRO_MEMORY_SAVE_RAM)
                sram_ptr = lib.retro_get_memory_data(_RETRO_MEMORY_SAVE_RAM)
                if sram_ptr and sram_sz > 0:
                    sram_bytes = ctypes.string_at(sram_ptr, sram_sz)
            except Exception:
                pass
        return state_bytes, sram_bytes

    def stop(self) -> None:
        self._stop.set()
        if self._thread is not None:
            self._thread.join(timeout=1.5)
        with self._core_lock:
            if self._lib is not None:
                try:
                    self._lib.retro_unload_game()
                    self._lib.retro_deinit()
                except Exception:
                    pass
                self._lib = None


def _convert_libretro_frame_to_png(raw: bytes, width: int, height: int, pitch: int, pfmt: int) -> bytes:
    out = bytearray(width * height * 3)
    dst = 0
    if pfmt == _RETRO_PIXEL_XRGB8888:
        for y in range(height):
            row_off = y * pitch
            for x in range(width):
                p = row_off + x * 4
                b = raw[p]
                g = raw[p + 1]
                r = raw[p + 2]
                out[dst] = r
                out[dst + 1] = g
                out[dst + 2] = b
                dst += 3
    elif pfmt == _RETRO_PIXEL_RGB565:
        for y in range(height):
            row_off = y * pitch
            for x in range(width):
                p = row_off + x * 2
                v = raw[p] | (raw[p + 1] << 8)
                out[dst] = ((v >> 11) & 0x1F) * 255 // 31
                out[dst + 1] = ((v >> 5) & 0x3F) * 255 // 63
                out[dst + 2] = (v & 0x1F) * 255 // 31
                dst += 3
    else:  # 0RGB1555
        for y in range(height):
            row_off = y * pitch
            for x in range(width):
                p = row_off + x * 2
                v = raw[p] | (raw[p + 1] << 8)
                out[dst] = ((v >> 10) & 0x1F) * 255 // 31
                out[dst + 1] = ((v >> 5) & 0x1F) * 255 // 31
                out[dst + 2] = (v & 0x1F) * 255 // 31
                dst += 3
    return rgb_bytes_to_png(width, height, bytes(out))


# ==============================================================================
# Mobile HTML5 Controller Page Served at GET /gamepad?s={sid}
# ==============================================================================

def build_phone_controller_html(title: str, system: str, session_id: str) -> str:
    esc_title = (
        str(title or "Retro Game")
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
    )
    sys_clean = (system or "nes").strip().lower()
    is_snes = sys_clean == "snes"
    sys_label = "SNES" if is_snes else "NES"
    shoulders_html = (
        '<div class="shoulders"><div class="shoulder-btn" data-btn="10">L</div><div class="shoulder-btn" data-btn="11">R</div></div>'
        if is_snes
        else ""
    )
    face_html = (
        """
      <div></div>
      <div class="face-btn btn-x" data-btn="9">X</div>
      <div></div>
      <div class="face-btn btn-y" data-btn="1">Y</div>
      <div></div>
      <div class="face-btn btn-a" data-btn="8">A</div>
      <div></div>
      <div class="face-btn btn-b" data-btn="0">B</div>
      <div></div>
        """
        if is_snes
        else """
      <div></div><div></div><div></div>
      <div class="face-btn btn-b" data-btn="0">B</div>
      <div></div>
      <div class="face-btn btn-a" data-btn="8">A</div>
      <div></div><div></div><div></div>
        """
    )

    import json
    sid_js = json.dumps(session_id)

    return f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover" />
<title>{esc_title} — Phone Controller</title>
<style>
  :root {{
    --cyan: #00E5FF;
    --green: #00FF87;
    --text: #F8FAFC;
    --muted: #94A3B8;
  }}
  * {{ box-sizing: border-box; -webkit-tap-highlight-color: transparent; user-select: none; -webkit-user-select: none; }}
  html, body {{
    margin: 0; padding: 0; width: 100%; height: 100%;
    background: radial-gradient(circle at 50% 10%, #142245 0%, #070B16 70%);
    color: var(--text); font-family: system-ui, -apple-system, sans-serif;
    overflow: hidden; touch-action: none;
  }}
  .shell {{
    display: flex; flex-direction: column; width: 100%; height: 100%;
    padding: max(8px, env(safe-area-inset-top)) max(12px, env(safe-area-inset-right)) max(10px, env(safe-area-inset-bottom)) max(12px, env(safe-area-inset-left));
    gap: 8px;
  }}
  .topbar {{
    display: flex; align-items: center; justify-content: space-between; gap: 8px;
    background: rgba(15, 23, 42, 0.85); border: 1px solid rgba(56, 189, 248, 0.35);
    border-radius: 14px; padding: 8px 12px; flex-shrink: 0;
  }}
  .badge {{
    font-size: 11px; font-weight: 900; padding: 3px 8px; border-radius: 8px;
    background: {"#6D28D9" if is_snes else "#DC2626"}; color: #fff;
  }}
  .game-title {{ flex: 1; font-size: 13px; font-weight: 700; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }}
  .status-pill {{
    font-size: 11px; font-weight: 700; color: var(--green); padding: 3px 8px; border-radius: 999px;
    background: rgba(0,255,135,0.14); border: 1px solid rgba(0,255,135,0.35); white-space: nowrap;
  }}
  .action-chip {{
    background: rgba(0,229,255,0.16); color: var(--cyan); border: 1px solid rgba(0,229,255,0.45);
    border-radius: 10px; padding: 6px 10px; font-size: 11px; font-weight: 800; cursor: pointer;
  }}
  .shoulders {{ display: flex; justify-content: space-between; gap: 16px; flex-shrink: 0; }}
  .shoulder-btn {{
    flex: 1; max-width: 170px; height: 42px; border-radius: 12px;
    background: linear-gradient(180deg, #1E293B, #0F172A);
    border: 2px solid rgba(148,163,184,0.45); color: #E2E8F0;
    font-size: 15px; font-weight: 900; display: flex; align-items: center; justify-content: center;
  }}
  .shoulder-btn.pressed {{ background: rgba(0,229,255,0.28); border-color: var(--cyan); color: #fff; }}
  .pad-stage {{ flex: 1; display: flex; align-items: center; justify-content: space-between; gap: 10px; min-height: 0; }}
  .dpad-wrap {{
    width: min(44vw, 220px); height: min(44vw, 220px); display: grid;
    grid-template-columns: repeat(3, 1fr); grid-template-rows: repeat(3, 1fr);
    gap: 6px; padding: 6px; background: radial-gradient(circle, rgba(30,41,59,0.72), rgba(15,23,42,0.9));
    border-radius: 50%; border: 2px solid rgba(56,189,248,0.3);
  }}
  .dpad-btn {{
    border-radius: 14px; background: #1E293B; border: 1.5px solid #475569;
    color: #E2E8F0; font-size: 20px; font-weight: 900;
    display: flex; align-items: center; justify-content: center;
  }}
  .dpad-btn.pressed {{ background: var(--cyan); color: #04101C; border-color: #fff; box-shadow: 0 0 18px rgba(0,229,255,0.65); }}
  .dpad-center {{ border-radius: 50%; background: #0B1120; border: 1px solid #334155; }}
  .center-stack {{
    display: flex; flex-direction: column; align-items: center; justify-content: flex-end;
    gap: 12px; align-self: flex-end; padding-bottom: 12px;
  }}
  .meta-btn {{
    min-width: 78px; height: 34px; border-radius: 999px; background: #1E293B;
    border: 1.5px solid #64748B; color: #F1F5F9; font-size: 11px; font-weight: 900;
    display: flex; align-items: center; justify-content: center;
  }}
  .meta-btn.pressed {{ background: var(--green); color: #05130B; border-color: #fff; }}
  .face-wrap {{
    width: min(44vw, 220px); height: min(44vw, 220px); display: grid;
    grid-template-columns: repeat(3, 1fr); grid-template-rows: repeat(3, 1fr);
    gap: 6px; align-items: center; justify-items: center;
  }}
  .face-btn {{
    width: 100%; height: 100%; max-width: 74px; max-height: 74px; border-radius: 50%;
    border: 2px solid rgba(255,255,255,0.28); font-size: 20px; font-weight: 900; color: #fff;
    display: flex; align-items: center; justify-content: center; box-shadow: 0 4px 12px rgba(0,0,0,0.45);
  }}
  .face-btn.pressed {{ transform: scale(0.92); filter: brightness(1.3); border-color: #fff; }}
  .btn-a {{ background: #DC2626; }}
  .btn-b {{ background: #EAB308; color: #111827; }}
  .btn-x {{ background: #2563EB; }}
  .btn-y {{ background: #16A34A; }}
  .rotate-tip {{ text-align: center; font-size: 11px; color: var(--muted); flex-shrink: 0; }}
  @media (orientation: landscape) {{
    .rotate-tip {{ display: none; }}
    .dpad-wrap, .face-wrap {{ width: min(36vh, 210px); height: min(36vh, 210px); }}
    .center-stack {{ flex-direction: row; padding-bottom: 6px; }}
  }}
</style>
</head>
<body>
<div class="shell">
  <div class="topbar">
    <span class="badge">{sys_label}</span>
    <span class="game-title">{esc_title}</span>
    <span class="status-pill" id="statusPill">Connecting...</span>
    <button class="action-chip" id="saveBtn">SAVE</button>
  </div>
  {shoulders_html}
  <div class="pad-stage">
    <div class="dpad-wrap">
      <div></div><div class="dpad-btn" data-btn="4">&#9650;</div><div></div>
      <div class="dpad-btn" data-btn="6">&#9664;</div><div class="dpad-center"></div><div class="dpad-btn" data-btn="7">&#9654;</div>
      <div></div><div class="dpad-btn" data-btn="5">&#9660;</div><div></div>
    </div>
    <div class="center-stack">
      <div class="meta-btn" data-btn="2">SELECT</div>
      <div class="meta-btn" data-btn="3">START</div>
    </div>
    <div class="face-wrap">{face_html}</div>
  </div>
  <div class="rotate-tip">Rotate phone sideways for landscape TV gamepad controls</div>
</div>
<script>
(function() {{
  var sid = {sid_js};
  var cid = 'p_' + Math.random().toString(36).slice(2, 10);
  var activeButtons = {{}};
  var pointerButtons = {{}};
  var statusEl = document.getElementById('statusPill');

  function sendInput(btn, down) {{
    if (!!activeButtons[btn] === !!down) return;
    activeButtons[btn] = !!down;
    var el = document.querySelector('[data-btn="' + btn + '"]');
    if (el) el.classList.toggle('pressed', !!down);
    if (down && navigator.vibrate) {{ try {{ navigator.vibrate(12); }} catch(e) {{}} }}
    fetch('/api/gamepad/' + encodeURIComponent(sid) + '/input', {{
      method: 'POST',
      headers: {{ 'Content-Type': 'application/json' }},
      body: JSON.stringify({{ cid: cid, btn: Number(btn), down: !!down }}),
      keepalive: true
    }}).catch(function(){{}});
  }}

  function releasePointer(pid) {{
    var prev = pointerButtons[pid];
    if (prev !== undefined) {{
      delete pointerButtons[pid];
      var stillHeld = Object.keys(pointerButtons).some(function(k) {{ return pointerButtons[k] === prev; }});
      if (!stillHeld) sendInput(prev, false);
    }}
  }}

  function findBtnAt(x, y) {{
    var t = document.elementFromPoint(x, y);
    while (t && t !== document.body) {{
      if (t.dataset && t.dataset.btn !== undefined) return t.dataset.btn;
      t = t.parentElement;
    }}
    return null;
  }}

  document.addEventListener('pointerdown', function(e) {{
    var btn = findBtnAt(e.clientX, e.clientY);
    if (btn !== null) {{
      e.preventDefault();
      pointerButtons[e.pointerId] = btn;
      sendInput(btn, true);
    }}
  }}, {{ passive: false }});

  document.addEventListener('pointermove', function(e) {{
    if (pointerButtons[e.pointerId] === undefined) return;
    e.preventDefault();
    var btn = findBtnAt(e.clientX, e.clientY);
    var prev = pointerButtons[e.pointerId];
    if (btn !== prev) {{
      releasePointer(e.pointerId);
      if (btn !== null) {{ pointerButtons[e.pointerId] = btn; sendInput(btn, true); }}
    }}
  }}, {{ passive: false }});

  document.addEventListener('pointerup', function(e) {{ releasePointer(e.pointerId); }});
  document.addEventListener('pointercancel', function(e) {{ releasePointer(e.pointerId); }});

  document.getElementById('saveBtn').addEventListener('click', function() {{
    fetch('/api/games/session/' + encodeURIComponent(sid) + '/save', {{
      method: 'POST',
      headers: {{ 'Content-Type': 'application/json' }},
      body: JSON.stringify({{ cid: cid }})
    }}).then(function() {{ statusEl.textContent = 'Save Synced!'; }}).catch(function(){{}});
  }});

  function ping() {{
    fetch('/api/gamepad/' + encodeURIComponent(sid) + '/status?cid=' + encodeURIComponent(cid), {{ cache: 'no-store' }})
      .then(function(r) {{ return r.json(); }})
      .then(function(d) {{
        if (d && d.ok) {{ statusEl.textContent = 'Connected to TV'; statusEl.style.color = '#00FF87'; }}
      }})
      .catch(function() {{ statusEl.textContent = 'Reconnecting...'; statusEl.style.color = '#FBBF24'; }});
  }}
  ping();
  setInterval(ping, 4000);
}})();
</script>
</body>
</html>"""


# ==============================================================================
# Remote TV Game Session Manager (for Roku & External TV Displays)
# ==============================================================================

class HostTvGameSession:
    def __init__(
        self,
        session_id: str,
        item_id: str,
        title: str,
        system: str,
        sync_key: str,
        cache_dir: str,
        save_callback: Callable[[str, dict], Tuple[bool, dict]],
        runner: Optional[LibretroHeadlessRunner] = None,
        backend_label: str = "companion",
        note: str = "",
    ) -> None:
        self.session_id = session_id
        self.item_id = item_id
        self.title = title
        self.system = system
        self.sync_key = sync_key
        self.cache_dir = cache_dir
        self.save_callback = save_callback
        self.runner = runner
        self.backend_label = backend_label
        self.note = note
        self.created_at = time.monotonic()
        self.last_touch_at = self.created_at
        self.last_autosave_at = self.created_at
        self.last_save_epoch_ms = 0
        self.buttons_mask = 0
        self.clients: Dict[str, float] = {}
        self.closed = False

    def touch(self) -> None:
        self.last_touch_at = time.monotonic()

    def mark_client(self, cid: str) -> None:
        if cid:
            self.clients[cid] = time.monotonic()
        now = time.monotonic()
        stale = [k for k, ts in self.clients.items() if now - ts > 14.0]
        for k in stale:
            self.clients.pop(k, None)

    def client_count(self) -> int:
        now = time.monotonic()
        stale = [k for k, ts in self.clients.items() if now - ts > 14.0]
        for k in stale:
            self.clients.pop(k, None)
        return len(self.clients)

    def set_button(self, btn_id: int, down: bool, cid: str = "") -> None:
        self.touch()
        self.mark_client(cid or "phone")
        if 0 <= btn_id < 16:
            if down:
                self.buttons_mask |= (1 << btn_id)
            else:
                self.buttons_mask &= ~(1 << btn_id)
            if self.runner is not None:
                self.runner.buttons_mask = self.buttons_mask

    def get_frame_png(self) -> bytes:
        self.touch()
        # Periodic auto-save every 25s
        now = time.monotonic()
        if self.runner is not None and (now - self.last_autosave_at) >= 25.0:
            self.last_autosave_at = now
            threading.Thread(target=self.save_now, daemon=True).start()

        if self.runner is not None and self.runner.latest_png:
            return self.runner.latest_png
        return render_companion_status_png(
            title=self.title,
            system=self.system,
            buttons_mask=self.buttons_mask,
            clients_count=self.client_count(),
            note=self.note,
        )

    def save_now(self) -> bool:
        if self.runner is None:
            return False
        st, sr = self.runner.capture_save_bytes()
        if not st and not sr:
            return False
        payload = {
            "title": self.title,
            "system": self.system,
            "syncKey": self.sync_key,
            "coreId": os.path.basename(self.runner.core_path),
            "stateBase64": base64.b64encode(st).decode("ascii") if st else "",
            "sramBase64": base64.b64encode(sr).decode("ascii") if sr else "",
            "updatedAt": int(time.time() * 1000),
        }
        ok, res = self.save_callback(self.item_id, payload)
        if ok:
            self.last_save_epoch_ms = int(res.get("updatedAt") or payload["updatedAt"])
        return ok

    def close(self) -> None:
        if self.closed:
            return
        self.closed = True
        try:
            self.save_now()
        except Exception:
            pass
        if self.runner is not None:
            self.runner.stop()


class RemoteTvGameSessionManager:
    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._sessions: Dict[str, HostTvGameSession] = {}

    def start_session(
        self,
        item_id: str,
        title: str,
        system: str,
        sync_key: str,
        rom_bytes: bytes,
        rom_name: str,
        cores: List[dict],
        cache_dir: str,
        initial_state: bytes,
        initial_sram: bytes,
        save_callback: Callable[[str, dict], Tuple[bool, dict]],
    ) -> HostTvGameSession:
        self.cleanup_idle(max_idle_sec=300.0)
        sid = secrets.token_hex(8)
        sys_low = (system or "nes").lower()
        matching_cores = [c for c in cores if str(c.get("system") or "").lower() == sys_low]
        pref_order = ("nestopia", "fceumm", "mesen", "quicknes") if sys_low == "nes" else ("snes9x", "bsnes", "snes9x2010")
        chosen_core = None
        for p in pref_order:
            for c in matching_cores:
                if c.get("id") == p:
                    chosen_core = c
                    break
            if chosen_core:
                break
        if chosen_core is None and matching_cores:
            chosen_core = matching_cores[0]

        runner: Optional[LibretroHeadlessRunner] = None
        backend_label = "companion"
        note = ""
        if chosen_core and os.path.isfile(chosen_core.get("path", "")):
            cand = LibretroHeadlessRunner(
                core_path=chosen_core["path"],
                rom_bytes=rom_bytes,
                rom_name=rom_name,
                system_dir=os.path.dirname(chosen_core["path"]),
                save_dir=cache_dir,
                initial_sram=initial_sram,
                initial_state=initial_state,
            )
            ok, msg = cand.start()
            if ok:
                runner = cand
                backend_label = f"libretro:{chosen_core.get('id')}"
            else:
                note = msg
        else:
            note = f"No {sys_low.upper()} *_libretro.so core found in RetroArch cores"

        sess = HostTvGameSession(
            session_id=sid,
            item_id=item_id,
            title=title,
            system=sys_low,
            sync_key=sync_key,
            cache_dir=cache_dir,
            save_callback=save_callback,
            runner=runner,
            backend_label=backend_label,
            note=note,
        )
        with self._lock:
            self._sessions[sid] = sess
        return sess

    def get(self, sid: str) -> Optional[HostTvGameSession]:
        with self._lock:
            return self._sessions.get(sid)

    def stop_session(self, sid: str) -> bool:
        with self._lock:
            sess = self._sessions.pop(sid, None)
        if sess is None:
            return False
        sess.close()
        return True

    def cleanup_idle(self, max_idle_sec: float = 300.0) -> None:
        now = time.monotonic()
        expired: List[HostTvGameSession] = []
        with self._lock:
            for sid in list(self._sessions.keys()):
                if now - self._sessions[sid].last_touch_at > max_idle_sec:
                    expired.append(self._sessions.pop(sid))
        for sess in expired:
            sess.close()
