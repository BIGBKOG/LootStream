#!/usr/bin/env python3
"""
LootStream 2-Player NES / SNES Netplay Room Relay Manager.
Supports LAN Wi-Fi and Tailscale cross-device 2-player multiplayer
(Android <-> Android, Android <-> PC Web, PC Web <-> PC Web) with
live video frame relay and monotonic-sequence Player 2 input edge queues.
"""

from __future__ import annotations

import base64
import secrets
import threading
import time
from typing import Any, Dict, List, Optional, Tuple


_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
_ROOM_IDLE_TIMEOUT_SEC = 90.0
_GUEST_IDLE_TIMEOUT_SEC = 25.0
_MAX_INPUT_QUEUE = 256
_MAX_FRAME_BYTES = 512 * 1024


def normalize_room_code(raw: str) -> str:
    cleaned = "".join(ch for ch in str(raw or "").upper() if ch.isalnum())
    return cleaned[:8]


def _generate_room_code(existing: set) -> str:
    for _ in range(32):
        code = "".join(secrets.choice(_CODE_ALPHABET) for _ in range(6))
        if code not in existing:
            return code
    return secrets.token_hex(3).upper()


class NetplayRoom:
    def __init__(
        self,
        room_code: str,
        item_id: str,
        title: str,
        system: str,
        core_id: str,
        host_name: str,
    ) -> None:
        now = time.time()
        self.room_code = room_code
        self.room_id = f"np_{room_code.lower()}_{secrets.token_hex(4)}"
        self.host_token = secrets.token_hex(12)
        self.guest_token: str = ""
        self.item_id = item_id
        self.title = title or "Retro Game"
        self.system = "snes" if str(system or "").lower() == "snes" else "nes"
        self.core_id = core_id or ("snes9x" if self.system == "snes" else "nestopia")
        self.host_name = (host_name or "Player 1").strip()[:48]
        self.guest_name: str = ""
        self.created_at = now
        self.last_host_seen = now
        self.last_guest_seen = 0.0
        self.frame_bytes: bytes = b""
        self.frame_seq: int = 0
        self.input_seq: int = 0
        self.input_events: List[Dict[str, Any]] = []

    def is_guest_active(self, now: Optional[float] = None) -> bool:
        t = now if now is not None else time.time()
        return bool(self.guest_token) and (t - self.last_guest_seen) <= _GUEST_IDLE_TIMEOUT_SEC

    def is_host_active(self, now: Optional[float] = None) -> bool:
        t = now if now is not None else time.time()
        return (t - self.last_host_seen) <= _ROOM_IDLE_TIMEOUT_SEC

    def to_public_dict(self, now: Optional[float] = None) -> Dict[str, Any]:
        t = now if now is not None else time.time()
        guest_on = self.is_guest_active(t)
        return {
            "roomCode": self.room_code,
            "roomId": self.room_id,
            "itemId": self.item_id,
            "title": self.title,
            "system": self.system,
            "coreId": self.core_id,
            "hostName": self.host_name,
            "guestName": self.guest_name if guest_on else "",
            "hasGuest": guest_on,
            "playerCount": 2 if guest_on else 1,
            "hasVideo": len(self.frame_bytes) > 0,
            "frameSeq": self.frame_seq,
            "createdAt": int(self.created_at * 1000),
            "updatedAt": int(max(self.last_host_seen, self.last_guest_seen) * 1000),
        }


class NetplayRoomManager:
    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._rooms: Dict[str, NetplayRoom] = {}

    def _prune_locked(self, now: float) -> None:
        stale = [
            code
            for code, room in self._rooms.items()
            if (now - room.last_host_seen) > _ROOM_IDLE_TIMEOUT_SEC
        ]
        for code in stale:
            self._rooms.pop(code, None)
        for room in self._rooms.values():
            if room.guest_token and (now - room.last_guest_seen) > _GUEST_IDLE_TIMEOUT_SEC:
                room.guest_token = ""
                room.guest_name = ""

    def list_rooms(self) -> List[Dict[str, Any]]:
        with self._lock:
            now = time.time()
            self._prune_locked(now)
            rooms = sorted(self._rooms.values(), key=lambda r: r.created_at, reverse=True)
            return [r.to_public_dict(now) for r in rooms]

    def create_room(
        self,
        item_id: str,
        title: str,
        system: str,
        core_id: str = "",
        host_name: str = "Player 1",
    ) -> Dict[str, Any]:
        with self._lock:
            now = time.time()
            self._prune_locked(now)
            code = _generate_room_code(set(self._rooms.keys()))
            room = NetplayRoom(
                room_code=code,
                item_id=str(item_id or "").strip(),
                title=str(title or "Retro Game").strip()[:80],
                system=str(system or "nes").strip().lower(),
                core_id=str(core_id or "").strip(),
                host_name=str(host_name or "Player 1").strip(),
            )
            self._rooms[code] = room
            return {
                "ok": True,
                "room": room.to_public_dict(now),
                "hostToken": room.host_token,
                "playerIndex": 0,
            }

    def join_room(self, raw_code: str, guest_name: str = "Player 2") -> Tuple[int, Dict[str, Any]]:
        code = normalize_room_code(raw_code)
        if not code:
            return 400, {"ok": False, "error": "Enter a 6-character room code."}
        with self._lock:
            now = time.time()
            self._prune_locked(now)
            room = self._rooms.get(code)
            if room is None:
                return 404, {"ok": False, "error": f"Room {code} not found or closed."}
            room.guest_token = secrets.token_hex(12)
            room.guest_name = (str(guest_name or "Player 2").strip() or "Player 2")[:48]
            room.last_guest_seen = now
            return 200, {
                "ok": True,
                "room": room.to_public_dict(now),
                "guestToken": room.guest_token,
                "playerIndex": 1,
            }

    def push_frame(
        self,
        raw_code: str,
        token: str,
        frame_bytes: bytes,
        since_seq: int = 0,
    ) -> Tuple[int, Dict[str, Any]]:
        code = normalize_room_code(raw_code)
        with self._lock:
            now = time.time()
            self._prune_locked(now)
            room = self._rooms.get(code)
            if room is None:
                return 404, {"ok": False, "error": "Room not found"}
            if not token or token != room.host_token:
                return 403, {"ok": False, "error": "Invalid host token"}
            room.last_host_seen = now
            if frame_bytes and len(frame_bytes) <= _MAX_FRAME_BYTES:
                room.frame_bytes = frame_bytes
                room.frame_seq += 1
            pending = [ev for ev in room.input_events if ev["seq"] > since_seq]
            return 200, {
                "ok": True,
                "frameSeq": room.frame_seq,
                "inputSeq": room.input_seq,
                "hasGuest": room.is_guest_active(now),
                "guestName": room.guest_name if room.is_guest_active(now) else "",
                "playerCount": 2 if room.is_guest_active(now) else 1,
                "events": pending,
            }

    def push_frame_base64(
        self,
        raw_code: str,
        token: str,
        frame_base64: str,
        since_seq: int = 0,
    ) -> Tuple[int, Dict[str, Any]]:
        raw = b""
        if frame_base64:
            cleaned = frame_base64.split(",", 1)[-1].strip()
            try:
                raw = base64.b64decode(cleaned, validate=False)
            except Exception:
                raw = b""
        return self.push_frame(raw_code, token, raw, since_seq=since_seq)

    def get_frame(self, raw_code: str, since_seq: int = 0) -> Tuple[int, bytes, int]:
        code = normalize_room_code(raw_code)
        with self._lock:
            now = time.time()
            self._prune_locked(now)
            room = self._rooms.get(code)
            if room is None:
                return 404, b"", 0
            if not room.frame_bytes or room.frame_seq <= since_seq:
                return 204, b"", room.frame_seq
            return 200, room.frame_bytes, room.frame_seq

    def push_inputs(
        self,
        raw_code: str,
        token: str,
        events: List[Dict[str, Any]],
    ) -> Tuple[int, Dict[str, Any]]:
        code = normalize_room_code(raw_code)
        with self._lock:
            now = time.time()
            self._prune_locked(now)
            room = self._rooms.get(code)
            if room is None:
                return 404, {"ok": False, "error": "Room not found or closed"}
            if not token or token not in (room.guest_token, room.host_token):
                return 403, {"ok": False, "error": "Invalid room token"}
            if token == room.guest_token:
                room.last_guest_seen = now
            else:
                room.last_host_seen = now
            default_player = 1 if token == room.guest_token else 0
            for raw_ev in events or []:
                if not isinstance(raw_ev, dict):
                    continue
                try:
                    btn = int(raw_ev.get("btn", -1))
                except (TypeError, ValueError):
                    continue
                if btn < 0 or btn > 15:
                    continue
                down = bool(raw_ev.get("down", False))
                try:
                    player = int(raw_ev.get("player", default_player))
                except (TypeError, ValueError):
                    player = default_player
                player = 1 if player == 1 else 0
                room.input_seq += 1
                room.input_events.append(
                    {
                        "seq": room.input_seq,
                        "btn": btn,
                        "down": down,
                        "player": player,
                    }
                )
            if len(room.input_events) > _MAX_INPUT_QUEUE:
                room.input_events = room.input_events[-_MAX_INPUT_QUEUE:]
            return 200, {
                "ok": True,
                "inputSeq": room.input_seq,
                "frameSeq": room.frame_seq,
                "hostAlive": room.is_host_active(now),
            }

    def poll(
        self,
        raw_code: str,
        token: str,
        since_seq: int = 0,
    ) -> Tuple[int, Dict[str, Any]]:
        code = normalize_room_code(raw_code)
        with self._lock:
            now = time.time()
            self._prune_locked(now)
            room = self._rooms.get(code)
            if room is None:
                return 404, {"ok": False, "error": "Room closed", "hostAlive": False}
            is_host = bool(token) and token == room.host_token
            is_guest = bool(token) and token == room.guest_token
            if not is_host and not is_guest:
                return 403, {"ok": False, "error": "Unauthorized room token"}
            if is_host:
                room.last_host_seen = now
            if is_guest:
                room.last_guest_seen = now
            events = [ev for ev in room.input_events if ev["seq"] > since_seq] if is_host else []
            return 200, {
                "ok": True,
                "room": room.to_public_dict(now),
                "hostAlive": room.is_host_active(now),
                "hasGuest": room.is_guest_active(now),
                "guestName": room.guest_name if room.is_guest_active(now) else "",
                "frameSeq": room.frame_seq,
                "inputSeq": room.input_seq,
                "events": events,
            }

    def leave_room(self, raw_code: str, token: str) -> Tuple[int, Dict[str, Any]]:
        code = normalize_room_code(raw_code)
        with self._lock:
            room = self._rooms.get(code)
            if room is None:
                return 200, {"ok": True, "closed": True}
            if token == room.host_token:
                self._rooms.pop(code, None)
                return 200, {"ok": True, "closed": True}
            if token == room.guest_token:
                room.guest_token = ""
                room.guest_name = ""
                room.last_guest_seen = 0.0
                return 200, {"ok": True, "closed": False}
            return 403, {"ok": False, "error": "Invalid token"}
