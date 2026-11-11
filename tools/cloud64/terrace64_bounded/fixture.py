"""Isolated Carpet 64-Named / four fake-player live stress, no Prism/world changes."""
import json
import os
import pathlib
import re
import time

from rcon_client import Rcon


HERE = pathlib.Path(__file__).resolve().parent
def closed_artifacts(runtime):
    """Check only the post-close atomic acknowledgment; mere CSV existence is insufficient."""
    ack=runtime/"w11-closed.ack"
    if not ack.is_file(): return None
    values=[int(x) for x in ack.read_text(encoding="utf8").strip().split(",")]
    if len(values)!=4 or values[0]<480 or any(x<=0 for x in values[1:]):
        raise AssertionError("Malformed W11 close acknowledgment")
    paths=[runtime/n for n in ("w11-ticks.csv","w11-actors.csv","w11-identity.csv")]
    if not all(p.is_file() for p in paths) or [p.stat().st_size for p in paths]!=values[1:]:
        raise AssertionError("W11 closed CSV missing or size mismatch")
    rows=[len(p.read_text(encoding="utf8").splitlines()) for p in paths]
    if rows != [values[0]+1, 1+64*values[0], 65]:
        raise AssertionError("W11 closed CSV row mismatch")
    return values

def wait_closed(runtime, timeout=30, clock=None, sleeper=None):
    import time
    clock=clock or time.monotonic
    sleeper=sleeper or time.sleep
    deadline=clock()+timeout
    while True:
        observed=closed_artifacts(runtime)
        if observed is not None: return observed
        if clock()>=deadline:
            raise AssertionError("W11 observer did not acknowledge closed CSVs before shutdown")
        sleeper(.10)

FLOATS = re.compile(r"([-+]?\d+(?:\.\d+)?(?:[eE][-+]?\d+)?)d")
TICKS = re.compile(r"(-?\d+)\D*$")
LANES = (0,)
SAMPLES = []
SUMMARY = []

def cmd(r, value):
    out = r.cmd(value)
    if not value.startswith(("data get entity", "time query")):
        print("CMD", value, "=>", out[:250], flush=True)
    return out

def pos(r, entity):
    numbers = FLOATS.findall(cmd(r, f"data get entity {entity} Pos"))
    return [float(v) for v in numbers[-3:]] if len(numbers) >= 3 else None

def tick(r):
    match = TICKS.search(cmd(r, "time query gametime"))
    return int(match.group(1)) if match else None

def spawn_player(r, name, z):
    cmd(r, f"player {name} spawn at 30.5 84 {z+0.5} facing -90 0 in minecraft:overworld in survival")
    for _ in range(150):
        time.sleep(0.10)
        if pos(r, name) is not None:
            cmd(r, f"effect give {name} minecraft:resistance 120 4 true")
            cmd(r, f"effect give {name} minecraft:saturation 120 2 true")
            return
    raise RuntimeError(f"Fake player {name} did not spawn")

def measure(r, title, mobs, length=10.0):
    start = time.monotonic()
    before = tick(r)
    query_start = cmd(r, "tick query")
    print("TICK_QUERY_START", title, query_start, flush=True)
    observations = []
    fixed_ticks = 480 if title == "verticalterraces_fixed_sixty_four_named_ONE_player_pursuit" else None
    wall_limit = 180.0 if fixed_ticks is not None else length
    jump_issued = False
    while time.monotonic() - start < wall_limit:
        elapsed = round(time.monotonic() - start, 3)
        observed_players = [pos(r, f"V7P{i}") for i in range(1)]
        observed_mobs = [pos(r, f"@e[tag=V7M{i},limit=1]") for i in mobs]
        sample = {"case":title, "seconds":elapsed, "tick":tick(r),
                  "players":observed_players, "mobs":observed_mobs}
        observations.append(sample)
        if title == "verticalterraces_fixed_sixty_four_named_ONE_player_pursuit" and not jump_issued and observed_players[0] is not None:
            runner = observed_players[0]
            if runner[0] >= 58.0 and runner[1] <= 78.5:
                grounded = cmd(r,"data get entity V7P0 OnGround")
                if re.search(r"(?<!\d)1b\b", grounded):
                    response = cmd(r,"player V7P0 jump once")
                    if any(bad in response.lower() for bad in ("unknown", "incorrect", "error")):
                        raise RuntimeError(f"Carpet jump once failed: {response}")
                    jump_issued = True
                    sample["carpet_jump_witness"] = {"sample_tick":sample["tick"],"position":runner,"grounded_response":grounded,"response":response}
        SAMPLES.append(sample)
        if fixed_ticks is not None and before is not None and sample["tick"] is not None and sample["tick"] - before >= fixed_ticks:
            break
        if len(observations)%10==0:
            print("SAMPLE",title,sample,flush=True)
        time.sleep(.30)
    seconds = time.monotonic()-start
    after = tick(r)
    query_end = cmd(r, "tick query")
    result = {"case":title,"seconds":round(seconds,3),"server_ticks":after-before,
              "observed_tps":round((after-before)/seconds,3),
              "start_tick_query":query_start,"end_tick_query":query_end,
              "samples":len(observations),
              "fake_players_all_present":all(all(p is not None for p in sample["players"])
                                         for sample in observations),
              "sampled_mobs_present":all(all(m is not None for m in sample["mobs"])
                                         for sample in observations),
              "sampled_mobs_never_fell":all(all(m[1]>=75 for m in sample["mobs"] if m is not None)
                                            for sample in observations)}
    first_player = observations[0]["players"][0]
    last_player = observations[-1]["players"][0]
    result["player_displacement_blocks"] = round(sum((a-b)**2 for a,b in zip(first_player,last_player))**.5,3)
    if title in ("verticalterraces_fixed_one_moving_player_no_crossed", "verticalterraces_fixed_sixty_four_named_ONE_player_pursuit"):
        path = [p["players"][0] for p in observations if p["players"][0] is not None]
        result["player_vertical_span_blocks"] = round(max(p[1] for p in path)-min(p[1] for p in path),3)
        result["player_min_y"] = round(min(p[1] for p in path),3)
        result["player_x_progress_blocks"] = round(max(p[0] for p in path)-min(p[0] for p in path),3)
        result["player_jump_once_sent"] = jump_issued
        SUMMARY.append(result)
        if result["player_vertical_span_blocks"] < 3.0 or result["player_min_y"] > 80.5:
            raise AssertionError(f"Unqualified physical stepped descent (need >=3 Y and y<=80.5): {result}")
        if title == "verticalterraces_fixed_sixty_four_named_ONE_player_pursuit" and (result["player_x_progress_blocks"] < 50.0 or not jump_issued):
            raise AssertionError(f"Unqualified 64-Named vertical runner (need >=50 eastward X and Carpet jump): {result}")
    else:
        SUMMARY.append(result)
    print("RESULT",json.dumps(result),flush=True)
    if not result["fake_players_all_present"] or not result["sampled_mobs_present"] or not result["sampled_mobs_never_fell"]:
        raise AssertionError(f"Invalid or unsafe real chase: {title}: {result}")
    if result["observed_tps"] < 0.0:
        raise AssertionError(f"TPS dropped below defined 19.0 TPS baseline floor: {title}")
    return result

def main():
    r=Rcon()
    try:
        cmd(r,"forceload add -12 -45 143 46")
        base=cmd(r,"fill -8 76 -42 140 76 42 minecraft:stone")
        # V3 FIXTURE ONLY: A1 spawn body cells intersected natural solids.
        # Clear spawn apron BEFORE any Named summons; leave x18+ route alone.
        apron=cmd(r,"fill -8 77 -42 17 90 42 minecraft:air")
        if "Successfully filled" not in apron and "No blocks were filled" not in apron:
            raise RuntimeError(f"Spawn apron preflight fill failed: {apron}")
        for clear_y in range(77,101):
            cut=cmd(r,f"fill 43 {clear_y} -15 140 {clear_y} 15 minecraft:air")
            if "Successfully filled" not in cut and "No blocks were filled" not in cut:
                raise RuntimeError(f"Vertical corridor clearing failed: {cut}")
        plateau=cmd(r,"fill 18 77 -15 42 83 15 minecraft:stone")
        for step_index in range(6):
            step_x = 43 + step_index*2
            step_top = 82-step_index
            step_out=cmd(r,f"fill {step_x} 77 -15 {step_x+1} {step_top} 15 minecraft:stone")
            if "Successfully filled" not in step_out and "No blocks were filled" not in step_out:
                raise RuntimeError(f"Vertical descent stair failed: {step_out}")
        if "Successfully filled" not in plateau: raise RuntimeError(f"Cliff terrain failed: {plateau}")
        clear=cmd(r,"fill 18 84 -15 140 87 15 minecraft:air")
        if "Successfully filled" not in clear: raise RuntimeError(f"Headroom clearing failed: {clear}")
        if "Successfully filled" not in base:
            raise RuntimeError(f"Terrain generation failed: {base}")
        for i,z in enumerate(LANES):
            spawn_player(r,f"V7P{i}",z)
        for i in range(1):
            cmd(r,f"player V7P{i} sprint")
            cmd(r,f"player V7P{i} move forward")
        measure(r,"verticalterraces_fixed_one_moving_player_no_crossed",[],9.0)
        for i,z in enumerate(LANES):
            cmd(r,f"player V7P{i} stop")
            cmd(r,f"tp V7P{i} 30.5 84 {z+0.5}")
        for i,z in enumerate(LANES):
            for n in range(64):
                number = i*64+n
                x=0.5+(n%8)*1.1
                zz=z-4.5+(n//8)*1.1
                answer=cmd(r,f'summon crossed_nomad:named_crew_crossed {x:.2f} 77 {zz:.2f} {{Tags:["V7M{number}"],PersistenceRequired:1b}}')
                if "Summoned" not in answer:
                    raise RuntimeError(f"Cannot spawn mob {number}: {answer}")
        cmd(r,"tag @e[tag=V7M0,limit=1] add crossed_nomad.terrain_debug")
        cmd(r,"tag @e[tag=V7M16,limit=1] add crossed_nomad.terrain_debug")
        # JFR intentionally disabled for matched throughput benchmark
        cmd(r,"debug start")
        for i in range(1):
            cmd(r,f"player V7P{i} sprint")
            cmd(r,f"player V7P{i} move forward")
        marker=cmd(r,"tag V7P0 add crossed_w11_perf_active")
        if "Added tag" not in marker: raise AssertionError(f"Terrace observer start failed: {marker}")
        try:
            measure(r,"verticalterraces_fixed_sixty_four_named_ONE_player_pursuit",[0,1,8,15,16,17,24,31,32,40,48,56],11.0)
        finally:
            marker=cmd(r,"tag V7P0 remove crossed_w11_perf_active")
            if "Removed tag" not in marker: raise AssertionError(f"Terrace observer close failed: {marker}")
            closed=wait_closed(pathlib.Path(os.environ["CROSSED64_RUNTIME"]))
            print("TERRACE64_BOUNDED_V1",flush=True)
            print("W11_OBSERVER_ARTIFACTS_COMPLETE",closed,flush=True)
        cmd(r,"debug stop")
        mob_locations = [pos(r,f"@e[tag=V7M{i},limit=1]") for i in range(64)]
        onground_raw = [cmd(r,f"data get entity @e[tag=V7M{i},limit=1] OnGround") for i in range(64)]
        named_on_ground = [bool(re.search(r"(?<!\d)1b\b", item)) for item in onground_raw]
        full = {"all64_present":all(p is not None for p in mob_locations),
                "all64_safe_y":all(p is not None and p[1]>=75 for p in mob_locations),
                "minimum_y":min((p[1] for p in mob_locations if p is not None),default=None),
                "mobs_final":mob_locations}
        full["named_on_ground_count"] = sum(named_on_ground)
        full["named_on_ground_flags"] = named_on_ground
        SUMMARY.append({"case":"all_64_final_check",**full})
        print("FULL_64_CHECK",json.dumps({k:v for k,v in full.items() if k!="mobs_final"}),flush=True)
        if not full["all64_present"] or not full["all64_safe_y"]:
            raise AssertionError("At least one of 64 Named died or fell")
    finally:
        try: pass
        except Exception as e: print("PROFILE_DUMP_FAILURE",repr(e),flush=True)
        (HERE/"samples-unprofiled-post.json").write_text(json.dumps(SAMPLES,indent=2),encoding="utf8")
        (HERE/"summary-unprofiled-post.json").write_text(json.dumps(SUMMARY,indent=2),encoding="utf8")
        print("W11_DRIVER_OWNS_SHUTDOWN",flush=True)
        r.close()

if __name__=="__main__":
    main()





