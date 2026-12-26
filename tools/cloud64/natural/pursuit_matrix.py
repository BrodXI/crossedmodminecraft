"""Real Fabric/Carpet 1.21.1 pursuit matrix: 1/16/64 Named x 1/3 fake players x ground/canopy.

Dedicated loopback test server, disposable world. Crossed are NEVER moved by commands.
Each case: acquisition; player runs east; reversal; stop; optional first-player removal;
continued reacquisition. Log per-actor snapshots and end 100-tick server performance.
"""
import json
import math
import pathlib
import re
import time

from rcon_client import Rcon

HERE = pathlib.Path(__file__).resolve().parent
DATA_DIR = HERE / "matrix-evidence"
DATA_DIR.mkdir(exist_ok=True)
NUMS = re.compile(r"([-+]?\d+(?:\.\d+)?(?:[eE][-+]?\d+)?)d")
LAST_INT = re.compile(r"(-?\d+)\D*$")
RESULTS = []


def command(r, text, quiet=False):
    result = r.cmd(text)
    if not quiet:
        print("CMD", text, "=>", result[:220], flush=True)
    if "Unknown or incomplete command" in result or "Incorrect argument" in result:
        raise RuntimeError(f"Invalid command: {text}: {result}")
    return result


def location(r, selector):
    found = NUMS.findall(command(r, "data get entity " + selector + " Pos", quiet=True))
    return [float(v) for v in found[-3:]] if len(found) >= 3 else None


def game_tick(r):
    match = LAST_INT.search(command(r, "time query gametime", quiet=True))
    return int(match.group(1)) if match else None


def distance(a, b):
    return math.dist(a, b) if a is not None and b is not None else None


def fake_player(r, name, x, y, z):
    command(r, f"player {name} spawn at {x:.2f} {y:.2f} {z:.2f} facing -90 0 in minecraft:overworld in survival")
    for _ in range(70):
        if location(r, name):
            break
        time.sleep(.2)
    else:
        raise RuntimeError("Carpet fake player unavailable: " + name)
    command(r, f"effect give {name} minecraft:resistance 300 4 true")
    command(r, f"effect give {name} minecraft:saturation 300 2 true")
    command(r, f"attribute {name} minecraft:generic.knockback_resistance base set 1")


def prepare_terrain(r, terrain, x, z):
    # Both stages are 90 blocks long and 23 wide. Keep mobs within 48 blocks
    # of a live player at initial acquisition and all player routes on support.
    command(r, f"forceload add {x - 4} {z - 16} {x + 88} {z + 16}")
    if terrain == "ground":
        # Stone over the real Minecraft superflat ground Y=-61, feet Y=-60.
        command(r, f"fill {x} -61 {z-11} {x+80} -61 {z+11} minecraft:stone")
        # Two offset 2-high walls, each with real side detours. No fake bypass.
        command(r, f"fill {x+11} -60 {z-5} {x+11} -59 {z+5} minecraft:stone_bricks")
        command(r, f"fill {x+23} -60 {z-8} {x+23} -59 {z+1} minecraft:stone_bricks")
        return -60.0
    # Four crowns separated by three complete, 2-block-wide unsupported gaps.
    # Run-up starts on x+0..6; landing islands are 9..16, 19..26, 29..80.
    for start, end in ((0, 6), (9, 16), (19, 26), (29, 80)):
        command(r, f"fill {x+start} 76 {z-11} {x+end} 76 {z+11} minecraft:oak_leaves[persistent=true]")
    for start, end in ((7, 8), (17, 18), (27, 28)):
        command(r, f"fill {x+start} 76 {z-11} {x+end} 76 {z+11} air")
    return 77.0


def start_east(r, name):
    command(r, f"player {name} look 0 -90")
    command(r, f"player {name} sprint")
    command(r, f"player {name} move forward")


def reverse_west(r, name):
    command(r, f"player {name} look 0 90")


def stop(r, name):
    command(r, f"player {name} stop")


def record_summary(path, result):
    path.write_text(json.dumps(result, indent=2), encoding="utf8")
    (DATA_DIR / "summary.json").write_text(json.dumps(RESULTS, indent=2), encoding="utf8")


def run_case(r, case_no, terrain, mob_count, player_count, duration=18.0,
             team_rule=None, no_player_removal=False):
    # The 4 standard groups occupy different Z strips; stress/controls reuse
    # the same geometry with different world actors after complete cleanup.
    pattern = 0 if mob_count == 1 and player_count == 1 else (
        1 if mob_count == 1 else (2 if player_count == 1 else 3))
    z = pattern * 38
    x = 600 if terrain == "ground" else 800
    label = f"C{case_no:02d}"
    tag = label + "Mob"
    names = [f"{label}P{i}" for i in range(player_count)]
    print("BEGIN",label,terrain,mob_count,player_count,"team_rule",team_rule,flush=True)
    feet = prepare_terrain(r, terrain, x, z)
    players = [(x+36.5, feet, z-3.5)] if player_count == 1 else [
        (x+36.5, feet, z-3.5),
        (x+42.5, feet, z+.5),
        (x+44.5, feet, z+4.5)]
    for i, name in enumerate(names):
        fake_player(r, name, *players[i])
    if team_rule is not None:
        command(r, f"team add {label}")
        command(r, f"team modify {label} collisionRule {team_rule}")
    for i in range(mob_count):
        columns = 4 if mob_count <= 16 else 8
        mobx = x+1.5+(i%columns)*(0.64 if mob_count<=16 else .47)
        mobz = z-4.5+(i//columns)*(1.10 if mob_count<=16 else 1.2)
        result=command(r,
            f'summon crossed_nomad:named_crew_crossed {mobx:.2f} {feet:.2f} {mobz:.2f} '
            f'{{Tags:["{tag}","{label}M{i}"],PersistenceRequired:1b}}',quiet=True)
        if "Summoned" not in result:
            raise RuntimeError("Summon failure "+label+" mob "+str(i)+": "+result)
    if team_rule is not None:
        joined=command(r,f"team join {label} @e[tag={tag}]")
        if str(mob_count) not in joined:
            raise RuntimeError("Wrong team membership: "+joined)
    if mob_count >= 16:
        command(r,f"tag @e[tag={label}M0,limit=1] add crossed_nomad.terrain_debug")
    step_done = set()
    corrections = []
    actions = []
    samples = []
    first_fall = {}
    first_missing = {}
    first_cross_1 = {}
    first_cross_2 = {}
    first_cross_3 = {}
    min_target_distance = [float("inf")] * mob_count
    min_after_removal = [float("inf")] * mob_count
    min_each_player = [[float("inf")] * player_count for _ in range(mob_count)]
    start_x = [None] * mob_count
    max_x = [float("-inf")] * mob_count
    initial_player_positions = [location(r, p) for p in names]
    pre_query=command(r,"tick query")
    started=time.monotonic()
    t0=game_tick(r)
    def once(at, key, func):
        if key not in step_done and elapsed >= at:
            func()
            actions.append({"at_sec":round(elapsed,3),"action":key})
            step_done.add(key)
    try:
        while time.monotonic()-started < duration:
            elapsed=time.monotonic()-started
            once(1.5,"primary_run_east",lambda:start_east(r,names[0]))
            if player_count > 1:
                once(3.0,"secondary_run_east",lambda:start_east(r,names[1]))
                once(5.2,"secondary_stop",lambda:stop(r,names[1]))
            once(4.7,"primary_reverse_west",lambda:reverse_west(r,names[0]))
            once(7.4,"primary_stop",lambda:stop(r,names[0]))
            if player_count > 1 and not no_player_removal:
                once(9.0,"primary_removed",lambda:command(r,f"player {names[0]} kill"))
            ps=[location(r,p) for p in names]
            for j,p in enumerate(ps):
                if p is None:
                    continue
                # Only keep actors from falling out of the experiment; never
                # otherwise teleport them, and never reposition a Crossed.
                # Reposition a *fake player only* while still two blocks inside
                # the platform's lateral support. The earlier 10.8 margin
                # waited until a sprinting target was already outside its
                # leaf edge (z-11), so the mob could follow it into open air.
                if (p[1] < feet-0.95 or p[0] < x+29.2 or p[0] > x+79.0
                        or p[2] < z-8.5 or p[2] > z+8.5):
                    old=p
                    new=(x+47.5,feet,players[j][2])
                    command(r,f"tp {names[j]} {new[0]:.1f} {new[1]:.1f} {new[2]:.1f}",quiet=True)
                    corrections.append({"sec":round(elapsed,3),"player":names[j],"old":old,"new":new})
            ms=[location(r,f"@e[tag={label}M{i},limit=1]") for i in range(mob_count)]
            for i,m in enumerate(ms):
                if m is None:
                    first_missing.setdefault(str(i),{"sec":round(elapsed,3)})
                    continue
                if start_x[i] is None:
                    start_x[i]=m[0]
                max_x[i]=max(max_x[i],m[0])
                if terrain == "tree":
                    if m[1] < feet-2:
                        first_fall.setdefault(str(i),{"sec":round(elapsed,3),"pos":m})
                    if m[0] >= x+9.5:
                        first_cross_1.setdefault(str(i),round(elapsed,3))
                    if m[0] >= x+19.5:
                        first_cross_2.setdefault(str(i),round(elapsed,3))
                    if m[0] >= x+29.5:
                        first_cross_3.setdefault(str(i),round(elapsed,3))
                for j,p in enumerate(ps):
                    if p is not None:
                        d=distance(m,p)
                        min_each_player[i][j]=min(min_each_player[i][j],d)
                        min_target_distance[i]=min(min_target_distance[i],d)
                        if (player_count > 1 and "primary_removed" in step_done and j>0):
                            min_after_removal[i]=min(min_after_removal[i],d)
            s={"sec":round(elapsed,3),"players":ps,"mobs":ms}
            samples.append(s)
            if len(samples)%6 == 0:
                alive=sum(m is not None for m in ms)
                progressed=sum(m is not None and m[0] >= x+29.5 for m in ms)
                print("OBS",label,round(elapsed,2),"players",ps,"alive",alive,
                      "past_3rd_gap_or_wall",progressed,"falls",len(first_fall),flush=True)
            time.sleep(.30 if mob_count < 32 else .28)
    finally:
        elapsed=time.monotonic()-started
        end_tick=game_tick(r)
        post_query=command(r,"tick query")
        last=samples[-1] if samples else {"mobs":[None]*mob_count,"players":[None]*player_count}
        def rounded_distance(x):
            return round(x,3) if math.isfinite(x) else None
        all_min_y=min((m[1] for s in samples for m in s["mobs"] if m),default=None)
        final_alive=sum(m is not None for m in last["mobs"])
        removed=("primary_removed" in step_done)
        min_remainder=[rounded_distance(d) for d in min_after_removal]
        result={
            "case":label,"terrain":terrain,"mob_count":mob_count,"player_count":player_count,
            "team_collision_rule":team_rule,"duration_seconds":round(elapsed,3),
            "server_ticks":end_tick-t0,"observed_tps":round((end_tick-t0)/elapsed,3),
            "tick_query_before":pre_query,"tick_query_after":post_query,
            "scenario_phases":actions,"target_position_corrections":corrections,
            "player0_removed":removed,"first_player_positions":initial_player_positions,
            "last_player_positions":last["players"],"last_mob_positions":last["mobs"],
            "all_mob_start_x":start_x,
            "all_mob_max_x":[round(v,3) if math.isfinite(v) else None for v in max_x],
            "final_alive":final_alive,"first_missing":first_missing,
            "first_fall":first_fall,"ever_fell":len(first_fall),
            "min_sampled_y":all_min_y,
            "first_crossing_gap_1":first_cross_1,"first_crossing_gap_2":first_cross_2,
            "first_crossing_gap_3":first_cross_3,
            "ever_crossed_last_gap_or_walls":sum(v>=x+29.5 for v in max_x),
            "final_past_last_gap_or_walls":sum(m is not None and m[0]>=x+29.5 for m in last["mobs"]),
            "min_mob_to_any_player": [rounded_distance(v) for v in min_target_distance],
            "min_after_primary_removed_to_survivors": min_remainder,
            "count_within_3_of_any_player":sum(v<=3 for v in min_target_distance),
            "post_removal_count_within_3_of_other_players":sum(v is not None and v<=3 for v in min_remainder),
            "all_mob_to_each_player_min": [[rounded_distance(v) for v in row] for row in min_each_player],
            "samples":samples
        }
        (DATA_DIR / (label+".json")).write_text(json.dumps(result,indent=2),encoding="utf8")
        short={k:v for k,v in result.items() if k not in
               ("samples","last_mob_positions","all_mob_start_x","all_mob_max_x",
                "all_mob_to_each_player_min","first_player_positions","last_player_positions",
                "min_mob_to_any_player","min_after_primary_removed_to_survivors",
                "first_crossing_gap_1","first_crossing_gap_2","first_crossing_gap_3",
                "first_missing","first_fall")}
        RESULTS.append(short)
        record_summary(DATA_DIR / (label+"-short.json"), short)
        print("RESULT",json.dumps(short),flush=True)
        command(r,f"kill @e[tag={tag}]")
        for p in names:
            command(r,f"player {p} kill")
        if team_rule is not None:
            command(r,f"team remove {label}")
        command(r,f"forceload remove {x-4} {z-16} {x+88} {z+16}")
    return short


def main():
    r=Rcon()
    try:
        for rule in ("gamerule mobGriefing false","gamerule doMobSpawning false",
                     "gamerule doMobLoot false","gamerule doDaylightCycle false",
                     "gamerule doWeatherCycle false","time set day","weather clear"):
            command(r,rule)
        # Required factorial design: two terrains x (1/16 mobs) x (1/3 players).
        cases=[
            ("ground",1,1,None),("tree",1,1,None),
            ("ground",1,3,None),("tree",1,3,None),
            ("ground",16,1,None),("tree",16,1,None),
            ("ground",16,3,None),("tree",16,3,None),
            # High-density tests run a second level with 64 pursuers.
            ("ground",64,1,None),("tree",64,1,None),
            ("ground",64,3,None),("tree",64,3,None),
            # Tree crowd control: team collisions disabled, with real jumps.
            ("tree",64,3,"never"),
        ]
        for i,(surface,mobs,players,rule) in enumerate(cases,1):
            run_case(r,i,surface,mobs,players,
                     duration=18.0 if mobs<=16 else 16.0,team_rule=rule)
    finally:
        (DATA_DIR/"summary.json").write_text(json.dumps(RESULTS,indent=2),encoding="utf8")
        try:command(r,"stop")
        except Exception as e:print("STOP_WARNING",repr(e),flush=True)
        r.close()


if __name__=="__main__":
    main()
