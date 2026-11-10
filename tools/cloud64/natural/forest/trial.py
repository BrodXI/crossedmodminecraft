"""Actual generated-overworld tree pursuit, repeatable across five forest seeds.

Test setup can teleport a Carpet fake Survival player to a naturally generated
leaf crown; Crossed are NEVER teleported/velocity-set/goal-injected. Terrain is
never fabricated, and no entity block changes occur outside genuine AI actions.
"""
from __future__ import annotations

import argparse
import json
import math
import pathlib
import re
import sys
import time

ROOT = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT.parent))
from pursuit_matrix import Rcon, command, fake_player, game_tick, location

LOCATE = re.compile(r"\[(-?\d+),\s*(-?\d+),\s*(-?\d+)\]")
INT = re.compile(r"\[(-?\d+)\]")
HEIGHTMAPS = ("world_surface", "motion_blocking_no_leaves")


def raw(r, text):
    result = r.cmd(text)
    if any(s in result for s in ("Unknown or incomplete command", "Incorrect argument", "No entities found")):
        raise RuntimeError(f"Invalid command {text}: {result}")
    return result


def marker_surface(r, x, z, heightmap):
    """Vanilla 1.21.1 execute-positioned-over heightmap; temporary marker only."""
    tag = "FSHeight" + ("W" if heightmap == "world_surface" else "G")
    raw(r, f'execute positioned {x} 80 {z} positioned over {heightmap} run '
           f'summon minecraft:armor_stand ~ ~ ~ {{Tags:["{tag}"],NoGravity:1b,Marker:1b,Invisible:1b}}')
    try:
        pos = location(r, f"@e[tag={tag},limit=1]")
        if pos is None:
            raise RuntimeError(f"Heightmap marker missing {heightmap} at {x} {z}")
        return pos[1]
    finally:
        raw(r, f"kill @e[tag={tag}]")


def inspect_trees(r, biome, anchor_x, anchor_z):
    trees = []
    inspected = []
    # All candidates are actual generated terrain, never filled with leaves.
    offsets = [(0, 0), (5, 0), (-5, 0), (0, 5), (0, -5),
               (5, 5), (-5, -5), (8, 3), (-8, -3), (3, 8), (-3, -8),
               (-9, 6), (9, -6), (12, 0), (-12, 0), (0, 12), (0, -12),
               (12, 8), (-12, -8), (8, -12), (-8, 12), (15, 2), (-15, -2),
               (2, 15), (-2, -15), (15, -10), (-15, 10)]
    # A locate-biome result may be a single forest biome cell on a lake or
    # coast. Search farther inside the same generated biome, not with /fill.
    for radius in (24, 40, 56, 72, 96, 128, 160):
        offsets.extend((dx, dz) for dx, dz in (
            (radius, 0), (-radius, 0), (0, radius), (0, -radius),
            (radius, radius), (-radius, radius), (radius, -radius),
            (-radius, -radius), (radius // 2, radius),
            (-radius // 2, -radius), (radius, -radius // 2),
            (-radius, radius // 2)))
    for dx, dz in offsets:
        x, z = anchor_x + dx, anchor_z + dz
        try:
            if max(abs(dx), abs(dz)) >= 24:
                biome_result = raw(r,
                    f"execute if biome {x} 68 {z} minecraft:{biome} run seed")
                if "Seed:" not in biome_result:
                    inspected.append({"x": x, "z": z, "skipped": "outside target forest biome"})
                    continue
                # Only the natural chunk containing the candidate is loaded.
                raw(r, f"forceload add {x} {z}")
            top = marker_surface(r, x, z, "world_surface")
            ground = marker_surface(r, x, z, "motion_blocking_no_leaves")
            top_block_y = int(math.floor(top - 1))
            # say has an empty RCON return even on success. The read-only
            # seed command returns a verifiable payload only if tag matched.
            test = raw(r, f"execute if block {x} {top_block_y} {z} #minecraft:leaves "
                          f"run seed")
            is_leaf = "Seed:" in test
            sample = {"x": x, "z": z, "top_y": top, "ground_y": ground,
                      "height": round(top - ground, 2), "leaf": is_leaf}
            inspected.append(sample)
            if is_leaf and top - ground >= 3.0:
                trees.append(sample)
                if len(trees) >= 3:
                    break
        except Exception as e:
            inspected.append({"x": x, "z": z, "error": str(e)})
    return trees, inspected


def spawn_named(r, tag, x, z):
    # The mob materializes at the *natural ground surface*, below leaves,
    # and is left completely under its real AI/vanilla physical movement.
    answer = raw(r,
        f"execute positioned {x} 80 {z} positioned over motion_blocking_no_leaves "
        f'run summon crossed_nomad:named_crew_crossed ~ ~ ~ '
        f'{{Tags:["{tag}","FS5Mob"],PersistenceRequired:1b}}')
    if "Summoned" not in answer:
        raise RuntimeError(f"Failed natural mob spawn {tag}: {answer}")
    pos = location(r, f"@e[tag={tag},limit=1]")
    if pos is None:
        raise RuntimeError(f"Missing summoned Named {tag}")
    return pos


def one_case(r, case, tree, seed_label):
    name = f"FS{seed_label}{case['id']}P"
    tag = f"FS{seed_label}{case['id']}"
    player_x = tree["x"] + .5
    player_z = tree["z"] + .5
    player_y = tree["top_y"]
    multi = case["count"]
    distance_blocks = case["distance"]
    face = (1, 0) if case["id"] == "C" else (-1, 0)
    spawn_x = tree["x"] + face[0] * distance_blocks
    spawn_z = tree["z"] + face[1] * distance_blocks

    # Ground-then-canopy: player can first be witnessed on ground before
    # fleeing up the same genuine tree. Only target is positioned by RCON.
    if case.get("visible_ground_first"):
        start_ground = marker_surface(r, tree["x"] - 3, tree["z"], "motion_blocking_no_leaves")
        fake_player(r, name, tree["x"] - 2.5, start_ground, tree["z"] + .5)
    else:
        fake_player(r, name, player_x, player_y, player_z)
    command(r, f"effect give {name} minecraft:resistance 300 255 true", quiet=True)
    command(r, f"player {name} stop", quiet=True)
    spawns = []
    for i in range(multi):
        # Separate group members 1.5+ blocks to prevent test harness cramming.
        offset_z = i * 1.6 if multi <= 4 else (i % 4) * 1.8
        offset_x = (i // 4) * -1.8
        spawns.append(spawn_named(r, f"{tag}M{i}", spawn_x + offset_x, spawn_z + offset_z))
    if spawns:
        command(r, f"tag @e[tag={tag}M0,limit=1] add crossed_nomad.terrain_debug", quiet=True)
    print("CASE_START",case["id"],"tree",tree,"spawns",spawns,flush=True)
    started = time.monotonic()
    begin_tick = game_tick(r)
    first_within_3 = None
    first_above_3 = None
    max_height = max(p[1] for p in spawns)
    min_distance = float("inf")
    actors_alive = len(spawns)
    player_positions = []
    positions = []
    actions = []
    movement_sum = 0.0
    previous = {}
    moved_player_up = False
    began_sprint = False
    reversed_run = False
    stopped_run = False
    next_print = 0
    duration = case["seconds"]
    try:
        while time.monotonic() - started < duration:
            t = time.monotonic() - started
            if case.get("visible_ground_first") and t > 3.0 and not moved_player_up:
                command(r, f"tp {name} {player_x:.1f} {player_y:.1f} {player_z:.1f}", quiet=True)
                moved_player_up = True
                actions.append({"t": round(t, 2), "action": "fake player only: climbed to natural crown by fixture teleport"})
            if case.get("moving") and t > 2.0 and not began_sprint:
                command(r, f"player {name} look 0 -90", quiet=True)
                command(r, f"player {name} sprint", quiet=True)
                command(r, f"player {name} move forward", quiet=True)
                began_sprint = True
                actions.append({"t": round(t, 2), "action": "fake player sprint east on natural foliage"})
            if case.get("moving") and t > 4.0 and not reversed_run:
                command(r, f"player {name} jump", quiet=True)
                reversed_run = True
                actions.append({"t": round(t, 2), "action": "fake player jumping"})
            if case.get("moving") and t > 8.0 and not stopped_run:
                command(r, f"player {name} stop", quiet=True)
                stopped_run = True
                actions.append({"t": round(t, 2), "action": "fake player stopped"})
            p = location(r, name)
            mobs = [location(r, f"@e[tag={tag}M{i},limit=1]") for i in range(multi)]
            if p:
                player_positions.append([round(t, 2), *p])
            actors_alive = sum(m is not None for m in mobs)
            for i,m in enumerate(mobs):
                if not m:
                    continue
                max_height = max(max_height, m[1])
                if m[1] - spawns[i][1] >= 3 and first_above_3 is None:
                    first_above_3 = round(t, 2)
                if p:
                    d=math.dist(m,p)
                    if d<min_distance:
                        min_distance=d
                    if first_within_3 is None and d<=3.0:
                        first_within_3=round(t,2)
                if i in previous:
                    movement_sum += math.dist(m, previous[i])
                previous[i] = m
            positions.append({"t":round(t,2),"player":p,"mobs":mobs})
            if t>=next_print:
                print("CHASE",seed_label,case["id"],"t",round(t,1),
                      "minD",round(min_distance,1),"maxY",round(max_height,1),
                      "alive",actors_alive,"firstCrown",first_above_3,flush=True)
                next_print+=5
            time.sleep(.28 if multi == 1 else .4)
    finally:
        end = time.monotonic()
        end_tick = game_tick(r)
        perf = command(r, "tick query", quiet=True)
        try:
            command(r, f"player {name} stop", quiet=True)
        except Exception:
            pass
        try:
            command(r, f"player {name} kill", quiet=True)
        except Exception:
            pass
        command(r, f"kill @e[tag={tag}M0]", quiet=True) if multi == 1 else command(r, "kill @e[tag=FS5Mob]", quiet=True)
    return {
        "scenario":case,"duration_sec":round(end-started,2),
        "ticks":None if end_tick is None or begin_tick is None else end_tick-begin_tick,
        "first_close_within_3_sec":first_within_3,
        "first_ascent_3_blocks_sec":first_above_3,
        "min_player_distance":None if not math.isfinite(min_distance) else round(min_distance,2),
        "max_mob_y":round(max_height,2),
        "relative_ascent":round(max_height - min(s[1] for s in spawns),2),
        "distance_travelled_sampled":round(movement_sum,2),
        "final_alive":actors_alive,
        "actions":actions,"perf":perf,
        "player_positions":player_positions,"samples":positions,
    }


def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--seed",type=int,required=True)
    ap.add_argument("--biome",required=True)
    ap.add_argument("--label",required=True)
    ns=ap.parse_args()
    out=ROOT / f"seed-{ns.label}-{ns.seed}"
    out.mkdir(parents=True,exist_ok=True)
    r=Rcon()
    record={"seed":ns.seed,"biome":ns.biome,"cases":[]}
    try:
        seed_reply=raw(r,"seed")
        record["reported_seed"]=seed_reply
        if str(ns.seed) not in seed_reply:
            raise RuntimeError(f"World seed mismatch: {seed_reply}")
        raw(r,"gamerule mobGriefing true")
        raw(r,"gamerule doMobSpawning false")
        raw(r,"gamerule maxEntityCramming 0")
        raw(r,"gamerule doDaylightCycle false")
        raw(r,"time set day")
        # Not every seed has every forest subtype in the command's search
        # radius. Preserve the distinct genuine world seed and test the
        # vanilla forest instead of fabricating taiga or jungle trees.
        selected_biome = None
        match = None
        locate = None
        # A vanilla /locate biome samples around the command origin and may
        # miss distant woods on ocean/island seeds. Search several independent
        # origins within THIS same world seed. No hand-built tree platforms.
        search_origins = (
            (0, 0), (2048, 0), (-2048, 2048), (0, -2048),
            (4096, 4096), (-4096, -4096), (8192, 0), (0, 8192))
        for ox, oz in search_origins:
            for candidate in dict.fromkeys((ns.biome, "forest", "birch_forest", "dark_forest", "taiga")):
                locate = raw(r, f"execute positioned {ox} 80 {oz} run locate biome minecraft:{candidate}")
                match = LOCATE.search(locate)
                if match:
                    selected_biome = candidate
                    record["biome_search_origin"] = [ox, oz]
                    break
            if match:
                break
        if not match:
            raise RuntimeError(f"No real forest biome found for seed {ns.seed}: {locate}")
        x, y, z=(int(i) for i in match.groups())
        record["requested_biome"] = ns.biome
        record["biome"] = selected_biome
        record["biome_selection_fallback"] = selected_biome != ns.biome
        record["biome_position"]=[x,y,z]
        print("NATURAL_BIOME",ns.label,ns.seed,selected_biome,[x,y,z],
              "requested",ns.biome,flush=True)
        raw(r,f"forceload add {x-48} {z-48} {x+48} {z+48}")
        trees,samples=inspect_trees(r,selected_biome,x,z)
        record["surface_samples"]=samples
        record["natural_trees"]=trees
        (out/"geometry.json").write_text(json.dumps(record,indent=2),encoding="utf-8")
        print("NATURAL_TREES_FOUND",ns.label,len(trees),trees,flush=True)
        if not trees:
            raise RuntimeError("No real three-high natural leaf crown found in local sampled forest. No fake trees added.")
        tree=trees[0]
        record["tree_anchor"]=tree
        scenarios=[
            {"id":"C","name":"close_tree","distance":6,"count":1,"seconds":19},
            {"id":"M","name":"mid_obstacles","distance":15,"count":1,"seconds":24},
            {"id":"F","name":"far_moving","distance":29,"count":1,"seconds":25,"moving":True},
            {"id":"G","name":"group_tree_8","distance":10,"count":8,"seconds":25,"visible_ground_first":True},
        ]
        for case in scenarios:
            try:
                result=one_case(r,case,tree,ns.label)
                record["cases"].append(result)
                print("CASE_END",ns.label,case["id"],
                      {"minD":result["min_player_distance"],"maxY":result["max_mob_y"],
                       "ascent":result["relative_ascent"],"close":result["first_close_within_3_sec"],
                       "alive":result["final_alive"]},flush=True)
            except Exception as exc:
                record["cases"].append({"scenario":case,"error":repr(exc)})
                print("CASE_ERROR",ns.label,case["id"],repr(exc),flush=True)
            finally:
                (out/"result.json").write_text(json.dumps(record,indent=2),encoding="utf8")
        print("SEED_FINISHED",ns.label,len(record["cases"]),flush=True)
    except Exception as e:
        record["fatal_error"]=repr(e)
        print("SEED_ERROR",ns.label,repr(e),flush=True)
        raise
    finally:
        (out/"result.json").write_text(json.dumps(record,indent=2),encoding="utf8")
        try:
            raw(r,"stop")
        except Exception as err:
            print("SHUTDOWN_WARNING",repr(err),flush=True)
        r.close()

if __name__=="__main__":
    main()
