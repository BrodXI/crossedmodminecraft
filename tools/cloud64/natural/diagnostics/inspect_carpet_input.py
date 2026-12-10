"""Hosted, read-only exact Carpet release inspection; never launches Minecraft."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import urllib.request
import zipfile

from canopy_input_receipt import CARPET, HELPERS, preflight, sha

URL = ("https://github.com/gnembon/fabric-carpet/releases/download/1.4.147/"
       "fabric-carpet-1.21-1.4.147%2Bv240613.jar")
PREFIXES = ("carpet/commands/PlayerCommand",
            "carpet/helpers/EntityPlayerActionPack",
            "carpet/mixins/ServerPlayer_actionPackMixin",
            "carpet/patches/EntityPlayerMPFake")


def main():
    if os.environ.get("GITHUB_ACTIONS") != "true" or os.name != "posix":
        raise RuntimeError("Hosted Linux only")
    root = Path(__file__).resolve().parents[4]
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True).strip()
    if commit != os.environ["GITHUB_SHA"]:
        raise RuntimeError("Checkout mismatch")
    evidence = root / "build/canopy-input-bytecode"
    evidence.mkdir(parents=True, exist_ok=False)
    with tempfile.TemporaryDirectory(prefix="canopy-bytecode-", dir=os.environ["RUNNER_TEMP"]) as tmp:
        staged = Path(tmp)
        jar = staged / "carpet.jar"
        with urllib.request.urlopen(urllib.request.Request(URL, headers={"User-Agent": "Crossed-private-CI"}), timeout=60) as response:
            binary = response.read()
        if sha(binary) != CARPET:
            raise RuntimeError("Official Carpet release hash mismatch")
        jar.write_bytes(binary)
        assets = root / "tools/cloud64/natural"
        for name in HELPERS:
            dst = staged / name
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(assets / name, dst)
        shutil.copyfile(assets / "observe.py", staged / "forest/observe.py")
        lock = preflight(root, staged, jar)
        with zipfile.ZipFile(jar) as z:
            classes = sorted(n[:-6].replace("/", ".") for n in z.namelist()
                             if n.endswith(".class") and any(n == p + ".class" or n.startswith(p + "$") for p in PREFIXES))
            for p in PREFIXES:
                if p.replace("/", ".") not in classes:
                    raise RuntimeError("Missing expected class " + p)
            (evidence / "fabric.mod.json").write_bytes(z.read("fabric.mod.json"))
        hashes = {}
        for name in classes:
            dump = subprocess.check_output(["javap", "-classpath", str(jar), "-p", "-c", "-s", "-l", name], stderr=subprocess.STDOUT)
            (evidence / (name + ".javap.txt")).write_bytes(dump)
            hashes[name] = sha(dump)
            # Retain complete disassembly as artifact; print relevant entry and call sites for remote audit.
            print("CARPET_CLASS", name, flush=True)
            for line in dump.decode().splitlines():
                if ("descriptor:" in line or "invoke" in line or "putfield" in line or "getfield" in line or line.strip().startswith(("public ", "private ", "protected "))):
                    print(line, flush=True)
        receipt = {"scope": "pinned_release_static_bytecode_only", "commit": commit, "source_lock": lock,
                   "jar_sha256": CARPET, "classes": hashes, "server_started": False, "application_proven": False}
        (evidence / "receipt.json").write_text(json.dumps(receipt, indent=2) + "\n")
        print("CARPET_BYTECODE_RECEIPT", json.dumps(receipt), flush=True)


if __name__ == "__main__":
    main()
