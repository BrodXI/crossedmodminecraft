"""Actual *active* Carpet Survival-player pursuit on a natural forest seed.

The fake player receives normal look/sprint/forward/jump input and runs a
continuous zigzag waypoint loop through worldgen foliage. Neither the player
nor the Crossed is teleported after initial spawn; the Crossed has its real AI,
collision, terrain-edit policy, gravity, and pathfinding.
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
import re
import sys
import time

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from trial import Rcon, raw, marker_surface, spawn_named, location, fake_player, command, game_tick, inspect_trees

SEEDS = {
    "1": (1182345601, "forest", 421, -368),
    "2": (7451921, "birch_forest", -347, -352),
    "3": (-90855147, "dark_forest", -296, -304),
    "4": (1, "forest", 165, 160),
    "5": (424242, "forest", 256, -219),
}

def angle_to(a, b):
    dx = b[0] - a[0]
    dz = b[1] - a[1]
    return ((math.degrees(math.atan2(-dx, dz)) + 180.0) % 360.0) - 180.0

def dist(a,b):
    return math.dist(a,b) if a is not None and b is not None else None

def leaf_below(r, pos):
    x = math.floor(pos[0])
    y = math.floor(pos[1]) - 1
    z = math.floor(pos[2])
    return "Seed:" in raw(r, f"execute if block {x} {y} {z} #minecraft:leaves run seed")

def scenario(r, seed_label, seed, tree, mode, seconds, count):
    tag = f"FA{seed_label}{mode[0]}M"
    name = f"FA{seed_label}{mode[0]}Runner"
    if mode == "canopy":
        origin = [tree["x"] + 0.5, tree["top_y"], tree["z"] + 0.5]
        # Path runs across the natural crown and adjacent trees where possible.
        waypoints = [
            (tree["x"] - 8.5, tree["z"] + 6.5),
            (tree["x"] + 8.5, tree["z"] + 8.5),
            (tree["x"] + 9.5, tree["z"] - 6.5),
            (tree["x"] - 8.5, tree["z"] - 8.5),
        ]
        spawn_x = tree["x"] - 9
        spawn_z = tree["z"] - 3
    else:
        # A live ground runner starts on natural terrain, never a sky platform.
        ground = marker_surface(r, tree["x"] + 5, tree["z"] - 3, "motion_blocking_no_leaves")
        origin = [tree["x"] + 5.5, ground, tree["z"] - 2.5]
        waypoints = [
            (tree["x"] + 12.5, tree["z"] + 10.5),
            (tree["x"] - 13.5, tree["z"] + 12.5),
            (tree["x"] - 14.5, tree["z"] - 10.5),
            (tree["x"] + 12.5, tree["z"] - 12.5),
        ]
        spawn_x = tree["x"] - 12
        spawn_z = tree["z"] - 5
    fake_player(r, name, *origin)
    command(r, f"effect give {name} minecraft:resistance 300 255 true", quiet=True)
    command(r, f"player {name} stop", quiet=True)
    starts = []
    for i in range(count):
        x = spawn_x - 1.65 * (i // 4)
        z = spawn_z + 1.65 * (i % 4)
        starts.append(spawn_named(r, f"{tag}{i}", x, z))
    command(r, f"tag @e[tag={tag}0,limit=1] add crossed_nomad.terrain_debug", quiet=True)
    samples = []
    controls = []
    start = time.monotonic()
    start_tick = game_tick(r)
    last_player = None
    last_mobs = {}
    travel_player = 0.0
    travel_mobs = 0.0
    min_dist = float("inf")
    first_close = None
    first_near = None
    any_leaf = 0
    leaf_samples = 0
    alive = count
    waypoint_index = 0
    last_target_change = -100.0
    last_steer = -100.0
    last_progress_at = -100.0
    progress_position = start_player if False else None
    avoiding_until = -100.0
    avoidance_count = 0
    last_jump = -100.0
    last_leaf_check = -100.0
    leaf_now = False
    player_died = False
    next_progress = 0
    start_player = location(r, name)
    if not start_player:
        raise RuntimeError("Missing real Survival player after spawn")
    progress_position = start_player
    last_progress_at = 0.0
    try:
        while time.monotonic() - start < seconds:
            elapsed = time.monotonic() - start
            p = location(r,name)
            if p is None:
                player_died = True
                print("PLAYER_MISSING",seed_label,mode,round(elapsed,1),flush=True)
                break
            if last_player:
                step = dist(p, last_player)
                # If commands cause position warps, do NOT miscount as movement.
                if step < 6.0:
                    travel_player += step
            last_player = p

            # Frequent user-like course corrections and jumps. Never set
            # velocity or teleport after initial placement.
            wx, wz = waypoints[waypoint_index % len(waypoints)]
            if math.hypot(p[0] - wx, p[2] - wz) < 3.2 or elapsed - last_target_change >= 7.5:
                waypoint_index += 1
                last_target_change = elapsed
                wx,wz = waypoints[waypoint_index % len(waypoints)]
            if elapsed - last_progress_at >= 3.4:
                progress = math.hypot(p[0] - progress_position[0], p[2] - progress_position[2])
                if progress < 1.5 and elapsed > 4.0:
                    # A human facing a trunk would dodge and jump rather than
                    # sprint endlessly into the same collider. Use input only.
                    avoidance_count += 1
                    yaw = angle_to((p[0],p[2]),(wx,wz))
                    yaw += (75 if avoidance_count % 2 else -110)
                    command(r,f"player {name} look 0 {yaw:.1f}",quiet=True)
                    command(r,f"player {name} sprint",quiet=True)
                    command(r,f"player {name} move forward",quiet=True)
                    command(r,f"player {name} jump",quiet=True)
                    controls.append({"t":round(elapsed,2),"action":"obstacle avoidance turn+jump",
                                     "yaw":round(yaw,1),"stalled_blocks":round(progress,2)})
                    avoiding_until = elapsed+2.2
                    last_steer = elapsed
                progress_position=p
                last_progress_at=elapsed
            if elapsed <= 1.2 and mode == "canopy":
                pass  # Witness stationary leaf target before live run.
            elif elapsed >= avoiding_until and elapsed - last_steer >= 2.2:
                yaw = angle_to((p[0],p[2]),(wx,wz))
                command(r,f"player {name} look 0 {yaw:.1f}",quiet=True)
                command(r,f"player {name} sprint",quiet=True)
                command(r,f"player {name} move forward",quiet=True)
                controls.append({"t":round(elapsed,2),"action":"sprint steer",
                                 "yaw":round(yaw,1),"goal":[wx,wz]})
                last_steer = elapsed
            if elapsed > 2.0 and elapsed - last_jump >= (1.1 if mode=="canopy" else 1.6):
                command(r,f"player {name} jump",quiet=True)
                controls.append({"t":round(elapsed,2),"action":"jump"})
                last_jump = elapsed
            if elapsed - last_leaf_check >= 1.4:
                leaf_now = leaf_below(r,p)
                leaf_samples += 1
                any_leaf += int(leaf_now)
                last_leaf_check = elapsed
            mobs = [location(r, f"@e[tag={tag}{i},limit=1]") for i in range(count)]
            alive=sum(v is not None for v in mobs)
            nearest = min((dist(p,m) for m in mobs if m),default=None)
            if nearest is not None:
                min_dist = min(min_dist, nearest)
                if nearest <= 6 and first_near is None:
                    first_near = round(elapsed,2)
                if nearest <= 3 and first_close is None:
                    first_close = round(elapsed,2)
            for i,m in enumerate(mobs):
                if m and i in last_mobs:
                    segment = dist(m,last_mobs[i])
                    if segment < 6:
                        travel_mobs += segment
                if m:
                    last_mobs[i]=m
            samples.append({
                "t":round(elapsed,2),"runner":p,"mobs":mobs,
                "nearest":round(nearest,3) if nearest is not None else None,
                "runner_on_leaves":leaf_now,"alive":alive,"waypoint":waypoint_index,
            })
            if elapsed >= next_progress:
                print("ACTIVE",seed_label,mode,"t",round(elapsed,1),"runnerTravel",
                      round(travel_player,1),"runner",tuple(round(v,1) for v in p),
                      "nearest",round(nearest,1) if nearest else nearest,
                      "leaf",leaf_now,"alive",alive,flush=True)
                next_progress += 8
            time.sleep(.36 if count == 1 else .52)
    finally:
        elapsed = time.monotonic()-start
        end_tick = game_tick(r)
        perf = command(r,"tick query",quiet=True)
        try:
            command(r,f"player {name} stop",quiet=True)
            command(r,f"player {name} kill",quiet=True)
        except Exception as exc:
            print("PLAYER_CLEANUP_WARNING",repr(exc),flush=True)
        try:
            command(r, f"kill @e[tag=FS5Mob]",quiet=True)
        except Exception as exc:
            print("MOB_CLEANUP_WARNING",repr(exc),flush=True)
    near_sequence = [s["nearest"] for s in samples if s["nearest"] is not None]
    ground_close = sum(s["nearest"] <= 6 for s in samples if s["nearest"] is not None)
    print("ACTIVE_DONE",seed_label,mode,"distance",
          round(travel_player,1),"nearest",round(min_dist,2),"within3",first_close,
          "leafSamples",any_leaf,"alive",alive,
          "activeMovement",travel_player >= 20.0,flush=True)
    return {
        "mode":mode,"mobs":count,"requested_sec":seconds,"actual_sec":round(elapsed,2),
        "ticks":None if end_tick is None or start_tick is None else end_tick-start_tick,
        "player_travel_blocks":round(travel_player,2),
        "valid_active_movement":travel_player >= 20.0,
        "sampled_mob_travel_blocks":round(travel_mobs,2),
        "nearest_distance":round(min_dist,2) if math.isfinite(min_dist) else None,
        "first_near_6s":first_near,"first_close_3s":first_close,
        "samples_within_6_ratio":round(ground_close / len(near_sequence),3) if near_sequence else 0,
        "leaf_sample_fraction":round(any_leaf / leaf_samples,3) if leaf_samples else 0,
        "player_died_or_vanished":player_died,
        "mobs_final_alive":alive,"mspt":perf,
        "initial_positions":starts,"controls":controls,"samples":samples,
    }

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--label",choices=sorted(SEEDS),required=True)
    ap.add_argument("--revision",default="active1")
    ap.add_argument("--canopy-seconds",type=int,default=30)
    ap.add_argument("--ground-seconds",type=int,default=43)
    ns=ap.parse_args()
    seed, biome, x,z=SEEDS[ns.label]
    out=HERE / f"active-{ns.revision}-seed{ns.label}-{seed}"
    out.mkdir(parents=True,exist_ok=True)
    result={"seed":seed,"label":ns.label,"revision":ns.revision,"biome":biome,
            "anchor":[x,z],"scenarios":[]}
    r=Rcon()
    try:
        reported=raw(r,"seed")
        if str(seed) not in reported:
            raise RuntimeError(f"Wrong world seed: expected {seed}, got {reported}")
        raw(r,"gamerule mobGriefing true")
        raw(r,"gamerule doMobSpawning false")
        raw(r,"gamerule maxEntityCramming 0")
        raw(r,"gamerule doDaylightCycle false")
        raw(r,"time set day")
        raw(r,f"forceload add {x-72} {z-72} {x+72} {z+72}")
        top=marker_surface(r,x,z,"world_surface")
        ground=marker_surface(r,x,z,"motion_blocking_no_leaves")
        leaf= "Seed:" in raw(r,
             f"execute if block {x} {math.floor(top)-1} {z} #minecraft:leaves run seed")
        if not leaf or top-ground < 3.0:
            print("ORIGINAL_TREE_MISSING_SEARCH_NATURAL",ns.label,[x,z,top,ground],flush=True)
            observed, geometry = inspect_trees(r,biome,x,z)
            result["tree_search_samples"]=geometry
            if not observed:
                raise RuntimeError(f"No real canopy in forest near {(x,z)}")
            observed.sort(key=lambda p: ((p["x"]-x)**2+(p["z"]-z)**2, -p["height"]))
            natural=observed[0]
            x,z=natural["x"],natural["z"]
            top,ground=natural["top_y"],natural["ground_y"]
            result["tree_fallback_from"]=[SEEDS[ns.label][2],SEEDS[ns.label][3]]
        tree={"x":x,"z":z,"top_y":top,"ground_y":ground}
        result["tree"]=tree
        print("ACTIVE_SEED",ns.label,seed,biome,tree,flush=True)
        for mode,seconds,n in [("canopy",ns.canopy_seconds,1),
                               ("ground",ns.ground_seconds,8)]:
            try:
                trial=scenario(r,ns.label,seed,tree,mode,seconds,n)
                result["scenarios"].append(trial)
            except Exception as exc:
                result["scenarios"].append({"mode":mode,"error":repr(exc)})
                print("ACTIVE_ERROR",ns.label,mode,repr(exc),flush=True)
                # A broken input/fixture should be counted as test failure,
                # never silently reported as a pursuit success.
            finally:
                (out/"result.json").write_text(json.dumps(result,indent=2),
                                                encoding="utf8")
        print("ACTIVE_SEED_DONE",ns.label,len(result["scenarios"]),flush=True)
    except Exception as exc:
        result["fatal"]=repr(exc)
        print("ACTIVE_SEED_ERROR",ns.label,repr(exc),flush=True)
        raise
    finally:
        (out/"result.json").write_text(json.dumps(result,indent=2),encoding="utf8")
        try:
            raw(r,"stop")
        except Exception as exc:
            print("SERVER_STOP_WARNING",repr(exc),flush=True)
        r.close()

if __name__=="__main__":
    main()
