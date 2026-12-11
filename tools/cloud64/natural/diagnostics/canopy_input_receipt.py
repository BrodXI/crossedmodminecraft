"""Disabled-by-default diagnostic helper. No RCON connections or trial launcher.

This records the *existing* Rcon.cmd call/return boundaries only. A receipt
is not a server command execution or movement-application receipt. Install
only in a separately approved diagnostic, before observe.py saves Rcon.cmd.
No acceptance fixture is changed by importing this file.

Exact source: dac0a355e1128323507b886e3915e614bbe4b547.
Retained audit: 48671529181 and historical comparison 48672506550.
Carpet 1.4.147 source inspected:
  PlayerCommand.java blob 616fd25b00c0b2c79cd2f26283f2ff9b8c2ef1ab
  EntityPlayerActionPack.java blob e0601ea28ca189dc3eb8b3b456728e12efac1794
  ServerPlayer_actionPackMixin.java blob 9f7a39f0abbcc5e07135543aeaec683b18ba2c22

The exact release jar must also be inspected before adding a server hook:
  PlayerCommand.manipulate -> stopAll/setForward/look/start(ActionType.JUMP)
  action-pack onUpdate at ServerPlayer.tick HEAD -> held forward/strafe
  JUMP.execute, once: only grounded players call jumpFromGround
  actual player motion/ground/collision after travel (not the command ACK).
An approved server-side probe must observe those exact bytecode sites,
same runner UUID, world game time and an ordered server command serial,
with before/after input state and actual jump/motion results. Correlate
client command ordinal to server command ordinal, including repeated
identical commands, and reject missing or ambiguous events. Capture only
the target fake Survival runner; no added RCON queries, commands, waits,
tick stepping, movement changes, or extra world-state operations.
Do not treat source-tag names as proof of compiled-jar hook descriptors.
"""

import hashlib
import json
import re
import time
from pathlib import Path

BASE = "dac0a355e1128323507b886e3915e614bbe4b547"
SOURCE = "1b908c8126beeb2615c3944f4ee87f40580d68ea690eda01cf28eb9bbb86f4d1"
CARPET = "079fc8a4e073eb24b010ffcc588e59f93b984143e17d8ef19fbb0b6aff0f19d9"
DRIVER = "f29d8ac1fde0d59be5d0e621ac11bcedfbd4656fa95d1ee8c6f178399064c385"
OBSERVER = "d2bec2772382edd78eb8853030fa512775690abcfbd704b3eb7f0767ab410f92"
HELPERS = {
    "forest/active_pursuit.py": "369f65730cf7622ba2aacb1306a0702975613c171fcdcf34cddb15ebd0325af5",
    "forest/canopy_sustained.py": "5487060c7f327521dcbde1e854e29a2239ed8c13e79b2da3670c8a38ab2083e9",
    "forest/canopy_sustained_gapv4.py": "25b918ad4ba485ac21a6f5ab6d7cb70944541d629ff47f31602c8f508516832a",
    "forest/canopy_sustained_route3.py": "1875cdd6494bb3507398a04c73d24918c89f4d1c64c69b91aa7778c311d4a2f4",
    "forest/crossed_tree_obstacles.py": "4666b81c55c66fa71db9d04edfa87b05cc0119ce3a8e6e74da868199fa792a8e",
    "forest/inspect_natural_region.py": "c5cae1ce35362cb48c9f876a1f2e2f001bbcb3f6da2d0d155e7025465e9144c8",
    "forest/probe.py": "6011ecf8160e39db48333e2b22a444470004e55a6373580e17f5ef73079b7adf",
    "forest/trial.py": "2863585292e127a81346e91ac502813131287c76abcdc83482b8d5334ef92b14",
    "pursuit_matrix.py": "7e637c244cc3f1df21fa60c02caaf9ff542fb7ccdb8c672f16ad438563ae9cec",
    "rcon_client.py": "125d5a9cc11e904b0431de6eee80959bb005d041b5bde78cb3ad37e51605a41a",
}


def sha(data):
    return hashlib.sha256(data).hexdigest()


def check_file(path, expected):
    if not path.is_file() or path.is_symlink() or sha(path.read_bytes()) != expected:
        raise RuntimeError("INPUT_RECEIPT_INVALID source or jar mismatch: " + str(path))


def preflight(repo, runtime, carpet_jar):
    """Read-only verification of exact production tree, original and staged helpers.
    Paths refer to the hosted diagnostic checkout and its existing runtime.
    Never downloads, starts a server, or runs a trial.
    """
    repo, runtime, carpet_jar = map(Path, (repo, runtime, carpet_jar))
    tree = hashlib.sha256()
    files = [p for p in sorted((repo / "src").rglob("*")) if p.is_file()]
    if len(files) != 279 or any(p.is_symlink() for p in files):
        raise RuntimeError("INPUT_RECEIPT_INVALID source file census")
    for p in files:
        tree.update(p.relative_to(repo).as_posix().encode() + b"\0" +
                    hashlib.sha256(p.read_bytes()).digest())
    if tree.hexdigest() != SOURCE:
        raise RuntimeError("INPUT_RECEIPT_INVALID production tree")
    root = repo / "tools/cloud64"
    check_file(root / "run_natural.py", DRIVER)
    check_file(root / "natural/observe.py", OBSERVER)
    check_file(runtime / "forest/observe.py", OBSERVER)
    for name, digest in HELPERS.items():
        check_file(root / "natural" / name, digest)
        check_file(runtime / name, digest)
    check_file(carpet_jar, CARPET)
    return {"base": BASE, "source": SOURCE, "driver": DRIVER,
            "observer": OBSERVER, "helpers": dict(HELPERS), "carpet": CARPET}


class ClientBoundaryReceipt:
    """Passive wrapper factory; intentionally has no install or launch path.

    The caller must preflight and separately approve the diagnostic integration.
    Wrap the exact original Rcon.cmd, retaining the existing observer. This
    does not add any wire commands. Client times are not a server clock.
    Bounded in-memory capture only; write after the fixture closes.
    Even read-only instrumentation adds timing overhead, so never treat an
    instrumented trial as an unchanged original acceptance measurement.
    """
    MAX_ROWS = 50000

    def __init__(self, repo, runtime, carpet_jar, label):
        if label not in ("2", "3", "5"):
            raise ValueError("unsupported original canopy label")
        self.lock = preflight(repo, runtime, carpet_jar)
        self.label = label
        self.rows = []
        self.calls = 0
        self.invalid = False
        self.closed = False
        self.origin = time.monotonic_ns()

    def wrap(self, original):
        """Return a replacement with the original (rcon, command) signature."""
        def observed(rcon, command):
            # No timing reads from server and no retry or response interpretation.
            seq = self.calls
            self.calls += 1
            before = time.monotonic_ns()
            result = None
            error = None
            try:
                result = original(rcon, command)
                return result
            except BaseException as exc:
                error = type(exc).__name__
                raise
            finally:
                after = time.monotonic_ns()
                if self.closed or len(self.rows) >= self.MAX_ROWS:
                    self.invalid = True
                else:
                    try:
                        self.rows.append((seq, before, after, command, result, error))
                    except Exception:
                        # Preserve the original command outcome; reject the
                        # whole diagnostic receipt instead of hiding dropped rows.
                        self.invalid = True
        return observed

    def write_closed(self, destination):
        """Call only after the original fixture and identity observer close.
        No physical interpretation is emitted; unknown commands are redacted.
        """
        if self.closed or self.invalid or not self.rows or self.calls != len(self.rows):
            raise RuntimeError("INPUT_RECEIPT_INVALID incomplete client capture")
        self.closed = True
        runner = "FSC" + self.label + "Runner"
        mob = "@e[tag=FSC" + self.label + "Mob,limit=1]"
        allowed = re.compile(
            r"(?:player " + re.escape(runner) +
            r" (?:stop|move forward|look 0 [-+]?\d+(?:\.\d+)?|jump|sprint|kill)"
            r"|data get entity (?:" + re.escape(runner) + "|" + re.escape(mob) +
            r") (?:Pos|OnGround|UUID|playerGameType)"
            r"|time query gametime"
            r"|execute if block -?\d+ -?\d+ -?\d+ #minecraft:leaves run seed)")
        rows = []
        for seq, before, after, command, result, error in self.rows:
            if seq != len(rows) or before > after:
                raise RuntimeError("INPUT_RECEIPT_INVALID client ordering")
            known = isinstance(command, str) and allowed.fullmatch(command) is not None
            rows.append({
                "sequence": seq,
                "call_enter_ns": before - self.origin,
                "call_exit_ns": after - self.origin,
                "command": command if known else None,
                "reply": result if known and isinstance(result, str) else None,
                "error_type": error,
            })
        receipt = {"format": 1, "scope": "client_call_boundaries_only",
                   "source_lock": self.lock, "label": self.label,
                   "server_application_proven": False, "closed": True,
                   "rows": rows}
        # Exclusive creation prevents overwriting original evidence.
        with Path(destination).open("x", encoding="utf-8") as f:
            json.dump(receipt, f, separators=(",", ":"))
