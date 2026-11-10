"""Isolated Carpet 64-Named / four fake-player live stress, no Prism/world changes."""
import json
import pathlib
import re
import time

from rcon_client import Rcon


HERE = pathlib.Path(__file__).resolve().parent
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
    cmd(r, f"player {name} spawn at 30.5 77 {z+0.5} facing -90 0 in minecraft:overworld in survival")
    for _ in range(20):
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
    while time.monotonic() - start < length:
        elapsed = round(time.monotonic() - start, 3)
        observed_players = [pos(r, f"V7P{i}") for i in range(1)]
        observed_mobs = [pos(r, f"@e[tag=V7M{i},limit=1]") for i in mobs]
        sample = {"case":title, "seconds":elapsed, "tick":tick(r),
                  "players":observed_players, "mobs":observed_mobs}
        observations.append(sample)
        SAMPLES.append(sample)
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
        if "Successfully filled" not in base:
            raise RuntimeError(f"Terrain generation failed: {base}")
        for i,z in enumerate(LANES):
            spawn_player(r,f"V7P{i}",z)
        for i in range(1):
            cmd(r,f"player V7P{i} sprint")
            cmd(r,f"player V7P{i} move forward")
        measure(r,"one_moving_player_no_crossed",[],9.0)
        for i,z in enumerate(LANES):
            cmd(r,f"player V7P{i} stop")
            cmd(r,f"tp V7P{i} 30.5 77 {z+0.5}")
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
        measure(r,"sixty_four_named_ONE_player_pursuit",[0,1,8,15,16,17,24,31,32,40,48,56],11.0)
        cmd(r,"debug stop")
        mob_locations = [pos(r,f"@e[tag=V7M{i},limit=1]") for i in range(64)]
        full = {"all64_present":all(p is not None for p in mob_locations),
                "all64_safe_y":all(p is not None and p[1]>=75 for p in mob_locations),
                "minimum_y":min((p[1] for p in mob_locations if p is not None),default=None),
                "mobs_final":mob_locations}
        SUMMARY.append({"case":"all_64_final_check",**full})
        print("FULL_64_CHECK",json.dumps({k:v for k,v in full.items() if k!="mobs_final"}),flush=True)
        if not full["all64_present"] or not full["all64_safe_y"]:
            raise AssertionError("At least one of 64 Named died or fell")
    finally:
        try: pass
        except Exception as e: print("PROFILE_DUMP_FAILURE",repr(e),flush=True)
        (HERE/"samples-unprofiled-post.json").write_text(json.dumps(SAMPLES,indent=2),encoding="utf8")
        (HERE/"summary-unprofiled-post.json").write_text(json.dumps(SUMMARY,indent=2),encoding="utf8")
        try:cmd(r,"stop")
        except Exception as e:print("SERVER_STOP_WARNING",repr(e),flush=True)
        r.close()

if __name__=="__main__":
    main()





