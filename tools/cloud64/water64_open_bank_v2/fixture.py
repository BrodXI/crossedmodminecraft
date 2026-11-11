"""Water64 open-bank v2: same pool and controls, enlarged real dry bank."""
import json
import os
from pathlib import Path
import re
import time
from rcon_client import Rcon

HERE = Path(__file__).resolve().parent
RUNTIME = Path(os.environ["CROSSED64_RUNTIME"])
TAG = "crossed_w11_perf_active"

def command(r, value):
    result = r.cmd(value)
    print("CMD", value, "=>", result[:250], flush=True)
    return result

def require(condition, message):
    if not condition:
        raise RuntimeError(message)

def fill(r, bounds, block):
    result = command(r, f"fill {bounds} minecraft:{block}")
    require("Successfully filled" in result or "No blocks were filled" in result, result)

def witness(r, clauses):
    result = command(r, "execute " + clauses + " run time query gametime")
    require(re.search(r"(?i)\btime is\s+\d+", result), "Geometry witness failed: " + clauses)

def uuid(r, selector):
    result = command(r, f"data get entity {selector} UUID")
    match = re.search(r"\[I;\s*-?\d+(?:,\s*-?\d+){3}\]", result)
    require(match, "Missing UUID: " + selector)
    return match.group(0)

def main():
    r = Rcon()
    try:
        # Broad straight pool with 4-block water, then a two-block shallow
        # natural ramp onto the bank. Stone side banks contain source water.
        command(r, "forceload add -16 -48 207 47")
        for y in range(73, 91):
            fill(r, f"-8 {y} -15 100 {y} 15", "air")
        fill(r, "-8 72 -15 100 72 15", "stone")
        fill(r, "-8 73 -15 20 76 15", "stone")
        # Extend only the dry bank, leaving every water cell and entry unchanged.
        # Clear the actual larger terrain, rather than widening a verdict over air.
        for y in range(73, 77):
            fill(r, f"50 {y} -32 200 {y} 32", "stone")
        for y in range(77, 91):
            fill(r, f"50 {y} -32 200 {y} 32", "air")
        for z in (-15, 15):
            fill(r, f"21 73 {z} 49 76 {z}", "stone")
        fill(r, "47 73 -14 47 73 14", "stone")
        fill(r, "48 73 -14 48 74 14", "stone")
        fill(r, "49 73 -14 49 75 14", "stone")
        for x, bottom in ((21,73),(47,74),(48,75),(49,76)):
            end = 46 if x == 21 else x
            fill(r, f"{x} {bottom} -14 {end} 76 14", "water")
        for x, bottom in ((21,73),(34,73),(46,73),(47,74),(48,75),(49,76)):
            witness(r, f"if block {x} {bottom-1} 0 minecraft:stone if block {x} {bottom} 0 minecraft:water if block {x} 76 0 minecraft:water if block {x} 77 0 minecraft:air")
        for x in (15,20,50,58,76,100,150,200):
            witness(r, f"if block {x} 76 0 minecraft:stone if block {x} 77 0 minecraft:air if block {x} 78 0 minecraft:air")
        for x in (50,100,150,200):
            for z in (-32,-24,24,32):
                witness(r, f"if block {x} 76 {z} minecraft:stone if block {x} 77 {z} minecraft:air if block {x} 78 {z} minecraft:air")
        command(r, "gamerule maxEntityCramming 0")
        command(r, "gamerule doMobSpawning false")
        command(r, "player V7P0 spawn at 15.5 77 0.5 facing -90 0 in minecraft:overworld in survival")
        for _ in range(150):
            if "V7P0" in r.cmd("list"):
                break
            time.sleep(.1)
        else:
            raise RuntimeError("Runner did not spawn")
        for effect in ("resistance 120 4", "saturation 120 2", "water_breathing 120 0"):
            command(r, "effect give V7P0 minecraft:" + effect + " true")
        for n in range(64):
            x = .5 + (n%8)*1.1
            z = -4.5 + (n//8)*1.1
            bx, bz = int(x//1), int(z//1)
            witness(r, f"if block {bx} 76 {bz} minecraft:stone if block {bx} 77 {bz} minecraft:air if block {bx} 78 {bz} minecraft:air")
            result = command(r, f'summon crossed_nomad:named_crew_crossed {x:.2f} 77 {z:.2f} {{Tags:["V7M{n}"],PersistenceRequired:1b,NoAI:1b}}')
            require("Summoned" in result, result)
        initial = [uuid(r, f"@e[tag=V7M{i},limit=1]") for i in range(64)]
        require(len(set(initial)) == 64, "Duplicate initial UUID")
        runner = uuid(r,"V7P0")
        require("Added tag" in command(r, f"tag V7P0 add {TAG}"), "Activation failed")
        deadline = time.monotonic() + 420
        ack = RUNTIME/"w11-closed.ack"
        while not ack.is_file() and time.monotonic() < deadline:
            time.sleep(.25)
        require(ack.is_file(), "Observer failed to close exact 480 frames")
        sizes = [int(x) for x in ack.read_text().strip().split(",")]
        require(len(sizes) == 4 and sizes[0] == 480 and all(v>0 for v in sizes[1:]), "Invalid closed acknowledgement")
        require("Removed tag" in command(r, f"tag V7P0 remove {TAG}"), "Marker removal failed")
        final = [uuid(r, f"@e[tag=V7M{i},limit=1]") for i in range(64)]
        require(final == initial and uuid(r,"V7P0") == runner, "Original identity changed")
        (HERE/"summary-unprofiled-post.json").write_text(json.dumps({"initial":initial,"final":final,"runner_uuid":runner},indent=2))
        print("W11_OBSERVER_ARTIFACTS_COMPLETE", sizes, flush=True)
    finally:
        r.close()

if __name__ == "__main__":
    main()
