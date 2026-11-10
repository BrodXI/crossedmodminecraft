"""Minimal Minecraft RCON client for the ephemeral Crossed GitHub Actions server.

No third-party dependencies, no fallback to a user's local server or credentials.
Records exactly two 64-Named UUID snapshots outside the timed chase.
"""
from __future__ import annotations

import json
import os
from pathlib import Path
import re
import socket
import struct


_UUID = re.compile(r"\[I;\s*([^\]]+)\]")


def _recv_exact(sock: socket.socket, n: int) -> bytes:
    buf = b""
    while len(buf) < n:
        part = sock.recv(n-len(buf))
        if not part:
            raise ConnectionError("RCON socket closed")
        buf += part
    return buf


class Rcon:
    def __init__(self):
        host = os.environ.get("CROSSED64_RCON_HOST", "127.0.0.1")
        if host not in ("127.0.0.1", "localhost"):
            raise RuntimeError("Only loopback RCON allowed")
        port = int(os.environ["CROSSED64_RCON_PORT"])
        password = os.environ["CROSSED64_RCON_PASSWORD"]
        self.sock = socket.create_connection((host, port), timeout=15)
        self.sock.settimeout(15)
        self._send(123, 3, password)
        request_id, _, _ = self._recv()
        if request_id != 123:
            raise RuntimeError("Ephemeral RCON authentication failed")
        self.snapshots: dict[str, dict] = {}

    def _send(self, request_id: int, packet_type: int, data: str):
        payload = struct.pack("<ii", request_id, packet_type) + data.encode("utf8") + b"\0\0"
        self.sock.sendall(struct.pack("<i", len(payload)) + payload)

    def _recv(self):
        size = struct.unpack("<i", _recv_exact(self.sock, 4))[0]
        if size < 10 or size > 500_000:
            raise RuntimeError("Unexpected RCON packet length")
        payload = _recv_exact(self.sock, size)
        request_id, packet_type = struct.unpack("<ii", payload[:8])
        return request_id, packet_type, payload[8:-2].decode("utf8", errors="replace")

    def _cmd_raw(self, value: str) -> str:
        self._send(777, 2, value)
        request_id, _, result = self._recv()
        if request_id != 777:
            raise RuntimeError(f"Wrong RCON request ID: {request_id}")
        return result

    def _snapshot(self, label: str):
        # Endpoint checks are outside the timed pursuit to avoid skewing its throughput.
        before = self._cmd_raw("time query gametime")
        uuids: list[str | None] = []
        for index in range(64):
            raw = self._cmd_raw(f"data get entity @e[tag=V7M{index},limit=1] UUID")
            match = _UUID.search(raw)
            uuids.append(match.group(1).replace(" ", "") if match else None)
        after = self._cmd_raw("time query gametime")
        self.snapshots[label] = {"before_tick_response": before,
                                 "after_tick_response": after,
                                 "uuids": uuids,
                                 "all64_present": all(uuids),
                                 "all64_distinct": len(set(uuids)) == 64}
        self._write_snapshots()

    def _write_snapshots(self):
        target = Path(os.environ["CROSSED64_EVIDENCE_DIR"]) / "64-uuid-endpoint-audit.json"
        target.parent.mkdir(parents=True, exist_ok=True)
        data = dict(self.snapshots)
        initial, final = data.get("initial"), data.get("final")
        if initial and final:
            data["same_original_64_uuids"] = (
                initial["all64_present"] and initial["all64_distinct"] and
                final["all64_present"] and final["all64_distinct"] and
                initial["uuids"] == final["uuids"])
        target.write_text(json.dumps(data, indent=2, sort_keys=True) + "\n", encoding="utf8")

    def cmd(self, value: str) -> str:
        result = self._cmd_raw(value)
        if value.startswith("summon crossed_nomad:named_crew_crossed ") and 'V7M63' in value:
            self._snapshot("initial")
        if value == "debug stop":
            self._snapshot("final")
        return result

    def close(self):
        self.sock.close()
