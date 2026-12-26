"""Measure the *Crossed* climbing and jumping across natural trees.

Two independent Carpet Survival challenges:
  ascent: Named starts on ground; player stays above on naturally generated leaves.
  gap: Named initially stands on one tree crown; player waits on the other side
       of a genuine unsupported air gap. Both actors move only under physics.

Every scenario records the actual Named trajectory and checks its leaf support,
grounded landings, tree transitions and airborne gap occupancy. Never infer
Crossed parkour from player movement, height alone, or a mere planned route.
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
from active_pursuit import SEEDS
from canopy_sustained import (AIR, check_route_in_live_world, is_grounded,
                              natural_route, walking_connection)
from inspect_natural_region import World
from trial import Rcon, command, fake_player, game_tick, location, marker_surface, raw, spawn_named


def natural_mob_leaf(r, world, pos, trunks):
    """Original live leaf intersecting Named's verified 0.6-wide feet AABB.

    The mob's center can hang over air while the side of its collision box is
    actually supported by a neighboring leaf. Center-cell support alone gave
    severe false negatives on legitimate edge-of-crown landings.
    """
    if pos is None:
        return None
    x, y, z = pos[0], math.floor(pos[1] + .001), pos[2]
    if abs(pos[1] - y) > .085:
        return None
    if not trunks:
        return None
    contacts = []
    half_width = .3  # NamedCrew dimensions: 0.6F x 1.95F in ModEntities.java
    for bx in range(math.floor(x-half_width+.00001), math.floor(x+half_width-.00001)+1):
        for bz in range(math.floor(z-half_width+.00001), math.floor(z+half_width-.00001)+1):
            source = world.block(bx, y-1, bz)
            if "leaves" not in source:
                continue
            owner = min(range(len(trunks)), key=lambda i: math.hypot(trunks[i][0]-bx, trunks[i][1]-bz))
            if math.dist((bx, bz), trunks[owner][:2]) > 4.5:
                continue
            contact = (min(x+half_width,bx+1)-max(x-half_width,bx)) * (min(z+half_width,bz+1)-max(z-half_width,bz))
            if contact > 0:
                contacts.append((contact, bx, bz, source, owner))
    for area, bx, bz, source, owner in sorted(contacts,reverse=True):
        if "Seed:" in raw(r, f"execute if block {bx} {y-1} {bz} #minecraft:leaves run seed"):
            return {"cell": [bx, bz], "feet_y": y, "owner": owner,
                    "trunk": list(trunks[owner]), "original_leaf": source,
                    "aabb_contact_area": round(area, 4),
                    "support_detection": "actual-original-leaf-overlapping-0.6-wide-feet"}
    return None


def choose_ascent(r, world, route, surfaces, trunks):
    """A real crown at least five blocks above a nearby natural ground spawn."""
    checked = []
    for node in route:
        x, z = node["x"], node["z"]
        for dx, dz in ((-5, 0), (5, 0), (0, -5), (0, 5), (-5, -3), (5, 3)):
            sx, sz = x + dx, z + dz
            # Rank using untouched offline terrain first, then use the live
            # heightmap for final spawn validation. Hundreds of armor stands
            # for every candidate would distort the timing of the trial.
            solid = [y for y in range(59, 105)
                     if ((b := world.block(sx, y, sz)) not in AIR
                         and "leaves" not in b and "_log" not in b
                         and "water" not in b and "vine" not in b)]
            if not solid:
                continue
            top = max(solid) + 1
            vertical = node["feet_y"] - top
            if vertical >= 5 and 4 <= math.dist((sx, sz), (x, z)) <= 8:
                checked.append((vertical, math.dist((sx, sz), (x, z)), node, [sx, sz], top))
    if not checked:
        raise RuntimeError("INVALID_ASCENT_FIXTURE: no natural crown at least five above accessible ground")
    # Prefer a substantial climb and a reasonably close initial pursuer.
    for _, distance, node, spawn, _ in sorted(checked, key=lambda v: (-v[0], v[1]))[:14]:
        ground = marker_surface(r, *spawn, "motion_blocking_no_leaves")
        vertical = node["feet_y"] - ground
        if vertical >= 5:
            return {"target": node, "ground_spawn_xz": spawn, "ground_spawn_y": ground,
                    "required_vertical": vertical, "distance_xz": round(distance, 2)}
    raise RuntimeError("INVALID_ASCENT_FIXTURE: live ground height invalidated natural high-crown candidates")


def spawn_crown_named(r, tag, x, y, z):
    # This is the sole initial placement of the creature in the gap scenario.
    reply = raw(r, f'execute positioned {x + .5} {y} {z + .5} run summon '
                 f'crossed_nomad:named_crew_crossed ~ ~ ~ '
                 f'{{Tags:["{tag}","FS5Mob"],PersistenceRequired:1b}}')
    if "Summoned" not in reply:
        raise RuntimeError(f"Named spawn on original crown failed: {reply}")
    pos = location(r, f"@e[tag={tag},limit=1]")
    if pos is None:
        raise RuntimeError("Cannot locate Named after initial crown spawn")
    return pos


def gap_target(world, route, surfaces, owners, trunks, gap):
    """Select an isolated farther real-leaf target beyond the jump landing."""
    landing = tuple(gap["landing"])
    follow = (route[-1]["x"], route[-1]["z"])
    landing_owner = owners[landing]
    candidates = []
    for cell, owner in owners.items():
        if owner != landing_owner or math.dist(cell, landing) > 8:
            continue
        if cell == landing or cell == tuple(gap["mid"]):
            continue
        if world.block(cell[0], surfaces[cell], cell[1]) not in AIR:
            continue
        if world.block(cell[0], surfaces[cell]+1, cell[1]) not in AIR:
            continue
        conn = walking_connection(surfaces, owners, follow, cell)
        if conn is not None and 2 <= len(conn) <= 9:
            candidates.append((math.dist(cell, landing), cell))
    if not candidates:
        return route[-1]
    _, pos = max(candidates)
    return {"x": pos[0], "z": pos[1], "feet_y": surfaces[pos],
            "trunk_id": owners[pos], "trunk": list(trunks[owners[pos]])}


def require_disconnected_natural_gap(world, anchor, surfaces, owners, trunks):
    """Find a gap with NO contiguous walking link between its leaf islands.

    This forces an autonomous alternate traversal choice: jump, build, go down
    and climb back up, or fail. Merely choosing a shortcut gap with a nearby
    connected leaf detour does not demonstrate that parkour was needed.
    """
    component = {}
    index = 0
    for root in owners:
        if root in component:
            continue
        todo = [root]
        component[root] = index
        while todo:
            cell = todo.pop()
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                other = (cell[0] + dx, cell[1] + dz)
                if (other in owners and other not in component
                        and abs(surfaces[other] - surfaces[cell]) <= 1):
                    component[other] = index
                    todo.append(other)
        index += 1
    possibilities = []
    for (x, z), feet in surfaces.items():
        if (x, z) not in owners:
            continue
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            source, mid, destination = (x, z), (x + dx, z + dz), (x + 2*dx, z + 2*dz)
            runup, follow = (x-dx, z-dz), (x+3*dx, z+3*dz)
            if any(p not in owners for p in (source, destination, runup, follow)):
                continue
            if component[source] == component[destination] or mid in surfaces:
                continue
            if (abs(surfaces[runup]-feet) > 1 or
                    abs(surfaces[destination]-feet) > 1 or
                    abs(surfaces[follow]-feet) > 1):
                continue
            if math.dist(trunks[owners[source]][:2], trunks[owners[destination]][:2]) < 3:
                continue
            if any(world.block(mid[0], y, mid[1]) not in AIR
                   for y in (feet-2, feet-1, feet, feet+1)):
                continue
            score = (math.dist(source, anchor)
                     + 1.5*abs(surfaces[destination]-feet)
                     + .3*max(0, surfaces[runup]-feet))
            gap = {"takeoff_index": 1, "landing_index": 2,
                   "takeoff": list(source), "mid": list(mid),
                   "landing": list(destination),
                   "from_trunk": list(trunks[owners[source]]),
                   "to_trunk": list(trunks[owners[destination]]),
                   "feet_y": feet, "landing_feet_y": surfaces[destination],
                   "unsupported_midpoint": "air at feet-2, feet-1, feet, feet+1",
                   "walking_connected": False,
                   "source_component": component[source],
                   "destination_component": component[destination]}
            cells = [runup, source, destination, follow]
            route = [{"x": cell[0], "z": cell[1], "feet_y": surfaces[cell],
                      "trunk_id": owners[cell], "trunk": list(trunks[owners[cell]]),
                      "source": "offline Anvil natural leaves"} for cell in cells]
            possibilities.append((score, route, gap))
    if not possibilities:
        raise RuntimeError("INVALID_GAP_FIXTURE: no disconnected natural leaf-crown gap with runup and landing")
    _, route, gap = min(possibilities, key=lambda v: v[0])
    return route, gap


def run_case(r, world, mode, label, revision, route, surfaces, owners, trunks,
             duration, gap=None, ascent=None):
    name = f"FTO{label}{'A' if mode == 'ascent' else 'G'}P"
    tag = f"FTO{label}{'A' if mode == 'ascent' else 'G'}Mob"
    if mode == "ascent":
        target = ascent["target"]
        fake_player(r, name, target["x"]+.5, target["feet_y"], target["z"]+.5)
        command(r, f"player {name} stop", quiet=True)
        spawn = spawn_named(r, tag, *ascent["ground_spawn_xz"])
        expected = "real ground to natural elevated leaf crown"
    else:
        target = gap_target(world, route, surfaces, owners, trunks, gap)
        tx, tz = target["x"], target["z"]
        # Both endpoints are RCON-preflighted natural leaves. Target waits far
        # enough behind landing to motivate an actual physical jump attempt.
        if "Seed:" not in raw(r, f"execute if block {tx} {target['feet_y']-1} {tz} #minecraft:leaves run seed"):
            raise RuntimeError("Invalid gap target natural leaf")
        fake_player(r, name, tx+.5, target["feet_y"], tz+.5)
        command(r, f"player {name} stop", quiet=True)
        initial = route[max(0, gap["takeoff_index"] - 1)]
        spawn = spawn_crown_named(r, tag, initial["x"], initial["feet_y"], initial["z"])
        expected = "natural crown to distinct crown across air gap"
    command(r, f"effect give {name} minecraft:resistance 300 255 true", quiet=True)
    command(r, f"tag @e[tag={tag},limit=1] add crossed_nomad.terrain_debug", quiet=True)
    print("CROSSED_CASE_START", mode, "target", target, "mob_spawn", spawn, flush=True)

    samples, leaf_landings, trunk_transitions, gap_crossings = [], [], [], []
    first_crown, first_reached, first_close = None, None, None
    min_distance = float("inf")
    mob_distance = 0.0
    highest_y, max_leaf_y = spawn[1], None
    previous, stable, proposed, proposed_samples = None, None, None, 0
    gap_launch, gap_air = None, False
    gap_air_elevated = False
    gap_dest_consecutive = 0
    player_moved, mob_missing = False, False
    player_initial = location(r, name)
    tick_start = game_tick(r)
    started = time.monotonic()
    try:
        while time.monotonic() - started < duration:
            elapsed = time.monotonic() - started
            mob = location(r, f"@e[tag={tag},limit=1]")
            player = location(r, name)
            if player is None:
                player_moved = True
                print("FIXTURE_TARGET_DISAPPEARED", mode, round(elapsed, 2), flush=True)
                break
            if math.dist(player, player_initial) > 1.0:
                player_moved = True
            if mob is None:
                mob_missing = True
                print("MOB_MISSING", mode, round(elapsed, 2), flush=True)
                break
            grounded = is_grounded(r, f"@e[tag={tag},limit=1]")
            leaf = natural_mob_leaf(r, world, mob, trunks)
            target_distance = math.dist(mob, player)
            min_distance = min(min_distance, target_distance)
            highest_y = max(highest_y, mob[1])
            if previous is not None:
                step = math.dist(previous, mob)
                if step >= 5.0:
                    raise RuntimeError("Implausible unexplained mob displacement greater than 5 blocks")
                mob_distance += step
            previous = mob
            if target_distance <= 3.0 and first_close is None:
                first_close = round(elapsed, 2)

            owner = leaf["owner"] if leaf and grounded else None
            if owner is not None:
                max_leaf_y = max(max_leaf_y or leaf["feet_y"], leaf["feet_y"])
                if first_crown is None and mode == "ascent":
                    first_crown = round(elapsed, 2)
                if proposed != owner:
                    proposed, proposed_samples = owner, 0
                proposed_samples += 1
                if proposed_samples >= 2 and stable != owner:
                    old = stable
                    stable = owner
                    leaf_landings.append({"t": round(elapsed, 2), "mob": mob,
                                          "leaf": leaf})
                    if old is not None and math.dist(trunks[old][:2], trunks[owner][:2]) >= 3:
                        trunk_transitions.append({"t": round(elapsed, 2),
                                                  "from_trunk": list(trunks[old]),
                                                  "to_trunk": list(trunks[owner]),
                                                  "mob": mob})
                if (mode == "ascent" and first_reached is None
                        and mob[1] >= target["feet_y"] - 1.2
                        and target_distance <= 4.0 and proposed_samples >= 2):
                    first_reached = round(elapsed, 2)
            else:
                proposed, proposed_samples = None, 0

            if mode == "gap":
                # Actual Named must have had real original source-leaf footing,
                # be seen *airborne inside air midpoint*, then land on a
                # distinct natural destination trunk across the gap.
                src, dst, middle = gap["takeoff"], gap["landing"], gap["mid"]
                source_owner = min(range(len(trunks)), key=lambda i: math.dist(trunks[i][:2], gap["from_trunk"][:2]))
                dest_owner = min(range(len(trunks)), key=lambda i: math.dist(trunks[i][:2], gap["to_trunk"][:2]))
                cx, cz = math.floor(mob[0]), math.floor(mob[2])
                if owner == source_owner and grounded:
                    gap_launch = elapsed
                    gap_air = False
                    gap_air_elevated = False
                    gap_dest_consecutive = 0
                elif gap_launch is not None:
                    if [cx, cz] == middle and not grounded:
                        gap_air = True
                        gap_air_elevated |= mob[1] >= gap["feet_y"] + .2
                    gap_dest_consecutive = (gap_dest_consecutive + 1
                                            if owner == dest_owner and grounded else 0)
                    if gap_air and gap_air_elevated and gap_dest_consecutive >= 2 and elapsed-gap_launch < 5:
                        gap_crossings.append({"t": round(elapsed, 2),
                                              "source": src, "mid": middle,
                                              "destination": dst,
                                              "observed_rising_jump_arc": gap_air_elevated,
                                              "mob_landing": mob})
                        gap_launch, gap_air, gap_dest_consecutive = None, False, 0
                    elif elapsed - gap_launch >= 5:
                        gap_launch, gap_air, gap_dest_consecutive = None, False, 0

            sample = {"t": round(elapsed, 2), "player": player, "mob": mob,
                      "mob_grounded": grounded, "mob_on_original_leaves": leaf is not None,
                      "mob_leaf_trunk": list(trunks[owner]) if owner is not None else None,
                      "distance_to_player": round(target_distance, 3)}
            samples.append(sample)
            if len(samples) % 35 == 0:
                print("CROSSED_SAMPLE", mode, "t", sample["t"],
                      "mob", [round(v, 2) for v in mob],
                      "leaf", sample["mob_on_original_leaves"],
                      "transitions", len(trunk_transitions),
                      "gap", len(gap_crossings), "dist", round(target_distance, 2), flush=True)
            time.sleep(.12 if mode == "gap" else .24)
    finally:
        elapsed = round(time.monotonic() - started, 2)
        tick_end = game_tick(r)
        perf = command(r, "tick query", quiet=True)
        try:
            command(r, f"player {name} stop", quiet=True)
            command(r, f"player {name} kill", quiet=True)
        except Exception as exc:
            print("PLAYER_CLEANUP_WARNING", repr(exc), flush=True)
        try:
            command(r, f"kill @e[tag={tag}]", quiet=True)
        except Exception as exc:
            print("MOB_CLEANUP_WARNING", repr(exc), flush=True)

    on_leaves = sum(s["mob_grounded"] and s["mob_on_original_leaves"] for s in samples)
    if mode == "ascent":
        success = (first_reached is not None and first_crown is not None
                   and target["feet_y"] - spawn[1] >= 4
                   and not player_moved and not mob_missing)
    else:
        success = bool(gap_crossings) and not player_moved and not mob_missing
    return {"mode": mode, "expected": expected, "success": success,
            "target": target, "mob_spawn": spawn,
            "actual_seconds": elapsed, "ticks": None if tick_end is None or tick_start is None else tick_end-tick_start,
            "sample_count": len(samples), "mob_travel_blocks": round(mob_distance, 2),
            "mob_highest_y": round(highest_y, 3),
            "mob_height_gain": round(highest_y - spawn[1], 3),
            "mob_highest_actual_natural_leaf_y": max_leaf_y,
            "mob_grounded_natural_leaf_fraction": round(on_leaves / max(1, len(samples)), 3),
            "mob_distinct_natural_trunks": len({tuple(x["leaf"]["trunk"][:2]) for x in leaf_landings}),
            "mob_verified_trunk_transitions": len(trunk_transitions),
            "mob_verified_unsupported_gap_crossings": len(gap_crossings),
            "first_mob_grounded_leaf_time": first_crown,
            "first_mob_at_target_crown_time": first_reached,
            "first_mob_within_3_time": first_close,
            "minimum_player_distance": round(min_distance, 3) if math.isfinite(min_distance) else None,
            "player_disappeared_or_moved_over_one_block": player_moved,
            "mob_disappeared": mob_missing,
            "mspt": perf,
            "gap_geometry": gap, "gap_crossings": gap_crossings,
            "mob_landings": leaf_landings,
            "mob_trunk_transitions": trunk_transitions,
            "samples": samples}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--label", choices=sorted(SEEDS), required=True)
    ap.add_argument("--revision", required=True)
    ap.add_argument("--world", required=True)
    ap.add_argument("--mode", choices=("ascent", "gap", "both"), default="both")
    ap.add_argument("--seconds", type=int, default=45)
    ns = ap.parse_args()
    seed, biome, ax, az = SEEDS[ns.label]
    prefix = f"forest-crossed-obstacles-seed{ns.label}-{str(seed).replace('-', 'neg')}-"
    if (not ns.world.startswith(prefix) or not re.fullmatch(r"[\w-]+", ns.world)
            or not ns.world.endswith("-"+ns.revision)):
        raise ValueError("Only uniquely named isolated natural worlds for this trial are permitted")
    world_path = HERE.parent / ns.world
    out = HERE / f"crossed-tree-obstacles-seed{ns.label}-{seed}-{ns.revision}"
    out.mkdir(exist_ok=False)
    result = {"world": ns.world, "seed": seed, "label": ns.label,
              "biome": biome, "mode": ns.mode, "scenarios": [],
              "production_changes": False}
    r = Rcon()
    try:
        reply = raw(r, "seed")
        if str(seed) not in reply:
            raise RuntimeError(f"Unexpected running world seed: {reply}")
        for cmd in ("gamerule mobGriefing true", "gamerule doMobSpawning false",
                    "gamerule maxEntityCramming 0", "gamerule doDaylightCycle false",
                    "time set day", f"forceload add {ax-44} {az-44} {ax+44} {az+44}",
                    "save-all flush"):
            raw(r, cmd)
        if not (world_path / "level.dat").is_file():
            raise FileNotFoundError(world_path / "level.dat")
        world = World(world_path)
        route, surfaces, owners, trunks = natural_route(world, (ax, az))
        check_route_in_live_world(r, route)
        result["planned_natural_route"] = route
        if ns.mode in ("ascent", "both"):
            try:
                ascent = choose_ascent(r, world, route, surfaces, trunks)
                result["ascent_fixture"] = ascent
                print("ASCENT_PREFLIGHT", ascent, flush=True)
                scenario = run_case(r, world, "ascent", ns.label, ns.revision,
                                    route, surfaces, owners, trunks, ns.seconds, ascent=ascent)
                result["scenarios"].append(scenario)
                print("ASCENT_RESULT", scenario["success"],
                      "mobClimb", scenario["mob_height_gain"],
                      "mobNaturalLeaf", scenario["mob_grounded_natural_leaf_fraction"], flush=True)
            except Exception as exc:
                result["scenarios"].append({"mode": "ascent", "fixture_or_trial_error": repr(exc)})
                print("ASCENT_ERROR", repr(exc), flush=True)
        if ns.mode in ("gap", "both"):
            try:
                gap_route, gap = require_disconnected_natural_gap(world, (ax, az), surfaces, owners, trunks)
                check_route_in_live_world(r, gap_route, gap)
                result["gap_fixture"] = {"route": gap_route, "gap": gap}
                print("GAP_PREFLIGHT", gap, flush=True)
                scenario = run_case(r, world, "gap", ns.label, ns.revision,
                                    gap_route, surfaces, owners, trunks, ns.seconds, gap=gap)
                result["scenarios"].append(scenario)
                print("GAP_RESULT", scenario["success"],
                      "mobTrunkTransitions", scenario["mob_verified_trunk_transitions"],
                      "mobStrictGapCrossings", scenario["mob_verified_unsupported_gap_crossings"], flush=True)
            except Exception as exc:
                result["scenarios"].append({"mode": "gap", "fixture_or_trial_error": repr(exc)})
                print("GAP_ERROR", repr(exc), flush=True)
    except Exception as exc:
        result["fatal"] = repr(exc)
        print("CROSSED_OBSTACLE_FATAL", repr(exc), flush=True)
        raise
    finally:
        (out / "result.json").write_text(json.dumps(result, indent=2), encoding="utf8")
        try:
            raw(r, "stop")
        except Exception as exc:
            print("CROSSED_STOP_WARNING", repr(exc), flush=True)
        r.close()


if __name__ == "__main__":
    main()
