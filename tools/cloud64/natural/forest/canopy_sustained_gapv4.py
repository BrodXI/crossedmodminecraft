"""Independent sustained natural-crown Carpet pursuit fixture.

Route cells come from read-only Anvil chunks of the freshly generated isolated
trial world after its server has loaded and flushed the natural forest chunks.
The live server also checks every planned leaf, body cell and landing.
After the one-time spawn, only Carpet look/forward/jump input moves the player;
Crossed movement is exclusively its production AI. No fill, setblock or tp.

Do not treat a waypoint target as an achieved transition. A transition is
confirmed only by *two consecutive grounded actual leaf samples* on a crown
assigned to a distinct naturally generated trunk at least three blocks away.
"""
from __future__ import annotations

import argparse
import heapq
import json
import math
from pathlib import Path
import re
import sys
import time

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from inspect_natural_region import World  # read-only offline 1.21.1 Anvil
from active_pursuit import SEEDS, angle_to, dist
from trial import Rcon, command, fake_player, game_tick, location, raw, marker_surface

AIR = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air"}
GROUND_TRUE = re.compile(r"(?:\b1b\b|\btrue\b)", re.I)
# A deliberately conservative natural, full-block, dry supporting surface.
# Leaves/logs, vines, mud, water, cliffs, and partial collision blocks cannot
# be treated as a verified valid ground spawn merely because a heightmap says Y.
NATURAL_GROUND = {
    "minecraft:grass_block", "minecraft:dirt", "minecraft:coarse_dirt",
    "minecraft:podzol", "minecraft:rooted_dirt", "minecraft:stone",
    "minecraft:granite", "minecraft:diorite", "minecraft:andesite",
    "minecraft:deepslate", "minecraft:tuff", "minecraft:moss_block",
    "minecraft:sand", "minecraft:red_sand", "minecraft:gravel",
}
MOB_HALF_WIDTH = .3  # ModEntities Named Crew dimensions(0.6F, 1.95F)


def _mob_spawn_occupied_cells(x, y, z):
    """Voxel cells touched by the full Named 0.6-wide, 1.95-high AABB.

    Include Y+2 as an additional conservative clearance requirement, so a low
    crown cannot immediately catch the head when the actor starts to jump.
    """
    center_x, center_z = x + .5, z + .5
    x_cells = range(math.floor(center_x - MOB_HALF_WIDTH + 1e-8),
                    math.floor(center_x + MOB_HALF_WIDTH - 1e-8) + 1)
    z_cells = range(math.floor(center_z - MOB_HALF_WIDTH + 1e-8),
                    math.floor(center_z + MOB_HALF_WIDTH - 1e-8) + 1)
    return [(bx, by, bz) for bx in x_cells for bz in z_cells
            for by in (y, y + 1, y + 2)]


def _natural_spawn_geometry(world, x, z, feet_y):
    occupied = _mob_spawn_occupied_cells(x, feet_y, z)
    support = world.block(x, feet_y - 1, z)
    blocked = [(bx, by, bz, world.block(bx, by, bz))
               for bx, by, bz in occupied
               if world.block(bx, by, bz) not in AIR]
    nearby_hazard = [(x + dx, feet_y, z + dz)
                     for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))
                     if any(word in world.block(x + dx, feet_y, z + dz)
                            for word in ("water", "lava", "fire", "cactus"))]
    return {"valid": support in NATURAL_GROUND and not blocked and not nearby_hazard,
            "x": x, "z": z, "feet_y": feet_y,
            "center": [x + .5, float(feet_y), z + .5],
            "ground_support": support,
            "body_aabb": [x + .2, float(feet_y), z + .2,
                          x + .8, feet_y + 1.95, z + .8],
            "body_clearance_cells": [list(cell) for cell in occupied],
            "blocked": [list(row) for row in blocked],
            "nearby_hazard": [list(row) for row in nearby_hazard]}


def _clear_spawn_to_crown_sight(world, candidate, start):
    """Pure Anvil ray: mob eye to the player eye above natural crown leaves."""
    origin = (candidate["x"] + .5, candidate["feet_y"] + 1.6, candidate["z"] + .5)
    dest = (start["x"] + .5, start["feet_y"] + 1.6, start["z"] + .5)
    count = max(1, math.ceil(math.dist(origin, dest) / .2))
    visited = []
    for step in range(1, count):
        f = step / count
        cell = tuple(math.floor(a * (1 - f) + b * f) for a, b in zip(origin, dest))
        if cell not in visited:
            visited.append(cell)
        if world.block(*cell) not in AIR:
            return False, visited
    return True, visited


def _candidate_natural_ground(world, x, z):
    """Find highest natural full-block ground, even below low leaf canopy."""
    for block_y in range(108, 48, -1):
        if world.block(x, block_y, z) in NATURAL_GROUND:
            return _natural_spawn_geometry(world, x, z, block_y + 1)
    return None


def preflight_mob_spawn(r, world, route, label):
    """Select safe NATURAL ground near first crown; verify same live world.

    Never summon a Named to test a candidate. A rejected spawn is proof from
    Anvil and RCON, not an entity left suffocating inside an old leaf canopy.
    """
    start = route[0]
    legacy_x, legacy_z = start["x"] + 5, start["z"] + 2
    legacy = _candidate_natural_ground(world, legacy_x, legacy_z)
    if legacy is None:
        raise RuntimeError("No naturally supported legacy Named origin near crown")
    legacy["sight_clear"] = _clear_spawn_to_crown_sight(world, legacy, start)[0]
    candidates = []
    for x in range(start["x"] - 12, start["x"] + 13):
        for z in range(start["z"] - 12, start["z"] + 13):
            distance = math.hypot(x - start["x"], z - start["z"])
            if not 4 <= distance <= 11:
                continue
            candidate = _candidate_natural_ground(world, x, z)
            if candidate is None or not candidate["valid"]:
                continue
            candidate["sight_clear"], candidate["sight_cells"] = _clear_spawn_to_crown_sight(
                world, candidate, start)
            candidates.append(candidate)
    if not candidates:
        raise RuntimeError("INVALID_MOB_SPAWN_FIXTURE no collision-safe natural grounded origin")
    # The seed1 remediation requires line of sight to the starting crown;
    # seed3 deliberately retains its original safe ground start for comparison.
    require_visible = label == "1"
    if require_visible:
        candidates = [c for c in candidates if c["sight_clear"]]
        if not candidates:
            raise RuntimeError("INVALID_MOB_SPAWN_FIXTURE no visible natural crown from safe ground")
    candidates.sort(key=lambda c: (
        0 if c["x"] == legacy_x and c["z"] == legacy_z else 1,
        math.hypot(c["x"] - legacy_x, c["z"] - legacy_z),
        math.hypot(c["x"] - start["x"], c["z"] - start["z"]),
        c["x"], c["z"]))
    for candidate in candidates:
        # Must match the actual heightmap used by the older harness (not just
        # a potentially buried lower natural block) and every live body cell.
        x, z, y = candidate["x"], candidate["z"], candidate["feet_y"]
        try:
            live_ground_y = marker_surface(r, x, z, "motion_blocking_no_leaves")
        except Exception:
            continue
        if abs(live_ground_y - y) > .05:
            continue
        checks = [f"if block {x} {y - 1} {z} {candidate['ground_support']}"]
        checks.extend(f"if block {bx} {by} {bz} minecraft:air"
                      for bx, by, bz in candidate["body_clearance_cells"])
        checks.extend(f"unless block {hx} {hy} {hz} #minecraft:fire"
                      for hx, hy, hz in candidate["nearby_hazard"])
        if "Seed:" not in raw(r, "execute " + " ".join(checks) + " run seed"):
            continue
        # Recheck all ray cells live so the claimed direct crown view refers
        # to the currently running world, not merely the flushed Anvil bytes.
        if require_visible:
            live_ray = "execute " + " ".join(
                f"if block {bx} {by} {bz} minecraft:air"
                for bx, by, bz in candidate["sight_cells"]) + " run seed"
            if "Seed:" not in raw(r, live_ray):
                continue
        candidate = dict(candidate)
        candidate.pop("sight_cells", None)
        candidate["anvil_valid"] = True
        candidate["live_valid"] = True
        candidate["live_heightmap_ground_y"] = live_ground_y
        candidate["line_of_sight_required"] = require_visible
        return {"mob_spawn_valid": True, "selected": candidate,
                "legacy_origin": legacy, "old_origin_rejected": not legacy["valid"],
                "candidate_count_offline": len(candidates),
                "validation": "0.6x1.95 AABB plus one overhead cell, full natural ground, dry, live block checks"}
    raise RuntimeError("INVALID_MOB_SPAWN_FIXTURE offline candidate(s) failed exact LIVE ground/body/LOS preflight")


def spawn_validated_named(r, tag, fixture):
    if not fixture.get("mob_spawn_valid") or not fixture["selected"].get("live_valid"):
        raise RuntimeError("Refusing to summon into unproven natural ground")
    x, y, z = fixture["selected"]["center"]
    reply = raw(r, f"execute positioned {x} {y} {z} run summon "
                f'crossed_nomad:named_crew_crossed ~ ~ ~ '
                f'{{Tags:["{tag}","FS5Mob"],PersistenceRequired:1b}}')
    if "Summoned" not in reply:
        raise RuntimeError(f"Named failed to summon after valid fixture preflight: {reply}")
    position = location(r, f"@e[tag={tag},limit=1]")
    if position is None or math.dist(position, [x, y, z]) > .1:
        raise RuntimeError(f"Named spawn disagrees with certified ground: {position} vs {[x,y,z]}")
    return position


def natural_route(world, anchor, radius=34):
    """Find a connected crown course minimizing climbs and needless detours."""
    ax, az = anchor
    trunks = []
    surfaces = {}
    for x in range(ax - radius, ax + radius + 1):
        for z in range(az - radius, az + radius + 1):
            logs = {y for y in range(60, 103)
                    if "_log" in world.block(x, y, z)}
            if any(y + 1 in logs and y + 2 in logs for y in logs):
                trunks.append((x, z, max(logs)))
            for y in range(103, 62, -1):
                if ("leaves" in world.block(x, y, z)
                        and world.block(x, y + 1, z) in AIR
                        and world.block(x, y + 2, z) in AIR):
                    surfaces[(x, z)] = y + 1
                    break
    if not trunks or not surfaces:
        raise RuntimeError("No real natural log trunks and standable leaf crowns in Anvil")

    owners = {}
    for cell in surfaces:
        index = min(range(len(trunks)),
                    key=lambda n: ((cell[0] - trunks[n][0]) ** 2
                                   + (cell[1] - trunks[n][1]) ** 2))
        if math.dist(cell, trunks[index][:2]) <= 4.5:
            owners[cell] = index
    if not owners:
        raise RuntimeError("No crown cells attributable to real trunk columns")
    # The old fixed anchor can sit on an isolated single-tree leaf island.
    # Find nearby CONNECTED natural crowns before asking Carpet to run.
    remaining = set(owners)
    groups = []
    while remaining:
        first = remaining.pop()
        members = [first]
        queue = [first]
        while queue:
            cell = queue.pop()
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nxt = (cell[0] + dx, cell[1] + dz)
                if nxt in remaining and abs(surfaces[nxt] - surfaces[cell]) <= 1:
                    remaining.remove(nxt)
                    members.append(nxt)
                    queue.append(nxt)
        if len({owners[p] for p in members}) < 4 or len(members) < 13:
            continue
        near = min(members, key=lambda p: math.dist(p, anchor))
        if math.dist(near, anchor) <= 28:
            groups.append((math.dist(near, anchor), -len(members), near))
    groups.sort()

    winning = None
    for _, _, start in groups:
        best = {start: 0.0}
        previous = {start: None}
        queue = [(0.0, start)]
        while queue:
            cost, cell = heapq.heappop(queue)
            if cost > best[cell] + 1e-7:
                continue
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                next_cell = (cell[0] + dx, cell[1] + dz)
                if next_cell not in owners:
                    continue
                rise = surfaces[next_cell] - surfaces[cell]
                if abs(rise) > 1:
                    continue
                next_cost = cost + 1 + 6 * max(0, rise) + .2 * max(0, -rise)
                if next_cost < best.get(next_cell, float("inf")):
                    best[next_cell] = next_cost
                    previous[next_cell] = cell
                    heapq.heappush(queue, (next_cost, next_cell))
        options = []
        for end in best:
            chain = []
            point = end
            while point is not None:
                chain.append(point)
                point = previous[point]
            chain.reverse()
            if not 13 <= len(chain) <= 28:
                continue
            owner_chain = []
            for point in chain:
                owner = owners[point]
                if not owner_chain or owner != owner_chain[-1]:
                    owner_chain.append(owner)
            if len(set(owner_chain)) < 4:
                continue
            filtered = [owner_chain[0]]
            for own in owner_chain[1:]:
                if (own != filtered[-1]
                        and math.dist(trunks[own][:2], trunks[filtered[-1]][:2]) >= 3):
                    filtered.append(own)
            if len(set(filtered)) < 4 or len(filtered) < 4:
                continue
            ascents = sum(max(0, surfaces[b] - surfaces[a])
                          for a, b in zip(chain, chain[1:]))
            if ascents <= 2:
                options.append((ascents, best[end], -len(chain), chain))
        if options:
            winning = min(options)
            break
    if winning is None:
        raise RuntimeError("No connected natural four-trunk crown path near anchor")
    _, _, _, chain = winning
    route = [{"x": x, "z": z, "feet_y": surfaces[(x, z)],
              "trunk_id": owners[(x, z)],
              "trunk": list(trunks[owners[(x, z)]]),
              "source": "offline Anvil natural leaves"} for x, z in chain]
    return route, surfaces, owners, trunks


def walking_connection(surfaces, owners, start, goal):
    """Cardinally connected natural leaf supports, without jumping gaps."""
    frontier = [(0.0, start)]
    costs = {start: 0.0}
    parents = {start: None}
    while frontier:
        cost, pos = heapq.heappop(frontier)
        if cost > costs[pos] + 1e-8:
            continue
        if pos == goal:
            result = []
            while pos is not None:
                result.append(pos)
                pos = parents[pos]
            return list(reversed(result))
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            other = (pos[0] + dx, pos[1] + dz)
            if other not in owners:
                continue
            rise = surfaces[other] - surfaces[pos]
            if abs(rise) > 1:
                continue
            new_cost = cost + 1 + 6 * max(0, rise) + .2 * max(0, -rise)
            if new_cost < costs.get(other, float("inf")):
                costs[other] = new_cost
                parents[other] = pos
                heapq.heappush(frontier, (new_cost, other))
    return None


def natural_gap_route(world, reference_route, surfaces, owners, trunks):
    """A one-block unsupported AIR gap, with natural runup/landing support.

    The jump is a two-cell cardinal edge through a genuinely empty gap cell,
    with an approach cell behind the takeoff and continuation after landing.
    """
    origin = (reference_route[0]["x"], reference_route[0]["z"])
    choices = []
    for (x, z), feet in surfaces.items():
        if (x, z) not in owners:
            continue
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            takeoff = (x, z)
            mid = (x + dx, z + dz)
            landing = (x + 2 * dx, z + 2 * dz)
            runup = (x - dx, z - dz)
            follow = (x + 3 * dx, z + 3 * dz)
            if any(p not in owners for p in (takeoff, landing, runup, follow)):
                continue
            if mid in surfaces or surfaces[landing] != feet:
                continue
            if abs(surfaces[runup] - feet) > 1 or abs(surfaces[follow] - feet) > 1:
                continue
            if owners[takeoff] == owners[landing]:
                continue
            if math.dist(trunks[owners[takeoff]][:2], trunks[owners[landing]][:2]) < 3:
                continue
            if not all(world.block(*((mid[0], y, mid[1]))) in AIR
                       for y in (feet - 2, feet - 1, feet, feet + 1)):
                continue
            inbound = walking_connection(surfaces, owners, origin, runup)
            if inbound is None or len(inbound) > 26:
                continue
            chain = inbound + [takeoff, landing, follow]
            if len(chain) > 35 or len({owners[k] for k in chain}) < 2:
                continue
            climbs = sum(max(0, surfaces[b] - surfaces[a])
                         for a, b in zip(inbound, inbound[1:]))
            gap = {"takeoff_index": len(inbound), "landing_index": len(inbound) + 1,
                   "takeoff": list(takeoff), "mid": list(mid),
                   "landing": list(landing), "from_trunk": list(trunks[owners[takeoff]]),
                   "to_trunk": list(trunks[owners[landing]]), "feet_y": feet,
                   "unsupported_midpoint": "air at feet-2, feet-1, feet, feet+1"}
            choices.append((climbs, len(chain), len(inbound), chain, gap))
    if not choices:
        raise RuntimeError("No real unsupported one-block crown gap with runup and landing")
    _, _, _, chain, gap = min(choices)
    route = [{"x": x, "z": z, "feet_y": surfaces[(x, z)],
              "trunk_id": owners[(x, z)],
              "trunk": list(trunks[owners[(x, z)]]),
              "source": "offline Anvil natural leaves"} for x, z in chain]
    return route, gap


def leaf_test(r, x, y, z):
    return "Seed:" in raw(r, f"execute if block {x} {y} {z} #minecraft:leaves run seed")


def check_route_in_live_world(r, route, gap=None):
    failures = []
    for i, p in enumerate(route):
        x, z, feet_y = p["x"], p["z"], p["feet_y"]
        if not leaf_test(r, x, feet_y - 1, z):
            failures.append({"index": i, "reason": "missing real leaf support", "cell": p})
        if "Seed:" not in raw(r, f"execute if block {x} {feet_y} {z} minecraft:air "
                                  f"if block {x} {feet_y + 1} {z} minecraft:air run seed"):
            failures.append({"index": i, "reason": "blocked body/head", "cell": p})
    if gap:
        mid_x, mid_z = gap["mid"]
        feet_y = gap["feet_y"]
        if "Seed:" not in raw(r, f"execute if block {mid_x} {feet_y - 2} {mid_z} minecraft:air "
                                   f"if block {mid_x} {feet_y - 1} {mid_z} minecraft:air "
                                   f"if block {mid_x} {feet_y} {mid_z} minecraft:air "
                                   f"if block {mid_x} {feet_y + 1} {mid_z} minecraft:air run seed"):
            failures.append({"reason": "gap midpoint has support/obstruction", "gap": gap})
    if failures:
        raise RuntimeError("LIVE_ROUTE_GEOMETRY_FAILURE " + json.dumps(failures[:7]))


def actual_support(r, pos, surfaces, owners):
    cell = (math.floor(pos[0]), math.floor(pos[2]))
    support_y = math.floor(pos[1] + .001) - 1
    valid = (cell in owners and surfaces.get(cell) == support_y + 1
             and abs(pos[1] - support_y - 1.0) < .085
             and leaf_test(r, cell[0], support_y, cell[1]))
    if not valid:
        return None
    return {"cell": list(cell), "feet_y": support_y + 1,
            "trunk_id": owners[cell]}


def is_grounded(r, actor):
    value = command(r, f"data get entity {actor} OnGround", quiet=True)
    return bool(GROUND_TRUE.search(value))


def follow(r, label, route, surfaces, owners, trunks, duration, gap=None,
           mob_spawn_fixture=None, ground_pursuit_debug=False):
    name = f"FSC{label}Runner"
    tag = f"FSC{label}Mob"
    start = route[0]
    # Spawn is the *only* player reposition; always on verified natural leaves.
    fake_player(r, name, start["x"] + .5, start["feet_y"], start["z"] + .5)
    command(r, f"player {name} stop", quiet=True)
    if not mob_spawn_fixture or not mob_spawn_fixture.get("mob_spawn_valid"):
        raise RuntimeError("INVALID_MOB_SPAWN_FIXTURE refusal before player or mob trial")
    mob = spawn_validated_named(r, tag, mob_spawn_fixture)
    command(r, f"tag @e[tag={tag},limit=1] add crossed_nomad.terrain_debug", quiet=True)
    if ground_pursuit_debug:
        command(r, f"tag @e[tag={tag},limit=1] add crossed_nomad.ground_pursuit_debug", quiet=True)
        print("GROUND_PURSUIT_DEBUG_TAG_APPLIED", tag, flush=True)
    path = route + list(reversed(route[:-1]))
    waypoint = 1
    samples = []
    actions = []
    landings = []
    transitions = []
    stable_owner = None
    candidate = None
    candidate_count = 0
    gap_progress = []
    verified_gap_crossings = []
    gap_start_owner = None
    gap_departure_at = None
    gap_airborne = False
    gap_landed_samples = 0
    nearest = float("inf")
    canopy_near_6 = 0
    canopy_mob_samples = 0
    max_mob_y = mob[1]
    player_travel = 0.0
    mob_travel = 0.0
    last_player = None
    last_mob = None
    on_leaf_samples = 0
    grounded_leaf_samples = 0
    first_loss = None
    fixture_failure = None
    last_jump = -10.0
    last_advance = 0.0
    last_progress = 0.0
    target_start = None
    initial_tick = game_tick(r)
    started = time.monotonic()
    try:
        while time.monotonic() - started < duration:
            t = time.monotonic() - started
            player = location(r, name)
            mob_pos = location(r, f"@e[tag={tag},limit=1]")
            if player is None:
                fixture_failure = "player missing"
                break
            if last_player is not None:
                step = dist(player, last_player)
                if step >= 5:
                    fixture_failure = "unexpected player displacement over 5 blocks"
                    break
                player_travel += step
            if mob_pos is not None:
                if last_mob is not None and dist(mob_pos, last_mob) < 5:
                    mob_travel += dist(mob_pos, last_mob)
                nearest = min(nearest, dist(player, mob_pos))
                max_mob_y = max(max_mob_y, mob_pos[1])
            last_player, last_mob = player, mob_pos

            support = actual_support(r, player, surfaces, owners)
            grounded = is_grounded(r, name)
            is_leaf = support is not None
            on_leaf_samples += int(is_leaf)
            grounded_leaf_samples += int(is_leaf and grounded)
            if is_leaf and mob_pos is not None:
                canopy_mob_samples += 1
                canopy_near_6 += int(dist(player, mob_pos) <= 6.0)
            owner = support["trunk_id"] if is_leaf and grounded else None
            if owner is None:
                candidate, candidate_count = None, 0
            else:
                if candidate != owner:
                    candidate, candidate_count = owner, 0
                candidate_count += 1
                if candidate_count >= 2 and owner != stable_owner:
                    old = stable_owner
                    stable_owner = owner
                    landing = {"t": round(t, 2), "trunk": list(trunks[owner]),
                               "position": player, "leaf_cell": support["cell"]}
                    landings.append(landing)
                    if old is not None and math.dist(trunks[old][:2], trunks[owner][:2]) >= 3:
                        transitions.append({"t": round(t, 2),
                                            "from_trunk": list(trunks[old]),
                                            "to_trunk": list(trunks[owner]),
                                            "landed_at": player})

            if gap:
                # A successful gap crossing requires actual source leaf
                # occupation, physical passage through unsupported air with
                # no target teleport, then stable grounded destination leaf.
                # A command-issued jump alone is never a success.
                a, b = gap["takeoff"], gap["landing"]
                dx, dz = b[0] - a[0], b[1] - a[1]
                projected = ((player[0] - (a[0] + .5)) * dx
                             + (player[2] - (a[1] + .5)) * dz) / 2
                cross_error = abs((player[0] - (a[0] + .5)) * dz
                                  - (player[2] - (a[1] + .5)) * dx) / 2
                crossing_forward = (waypoint % len(path) in
                                    (gap["takeoff_index"], gap["landing_index"],
                                     gap["landing_index"] + 1))
                crossing_backward = (waypoint % len(path) in
                                     (len(path) - gap["landing_index"],
                                      len(path) - gap["takeoff_index"]))
                current_direction = (1 if crossing_forward else -1 if crossing_backward else 0)
                if (current_direction and is_leaf and grounded and cross_error < .7
                        and (projected <= .95 if current_direction == 1 else projected >= 1.05)):
                    gap_start_owner = current_direction
                    gap_departure_at = t
                    gap_airborne = False
                    gap_landed_samples = 0
                elif gap_start_owner and gap_departure_at is not None:
                    if (math.floor(player[0]), math.floor(player[2])) == tuple(gap["mid"]) and not grounded:
                        gap_airborne = True
                    landed = (is_leaf and grounded and cross_error < .7
                              and (projected >= 1.7 if gap_start_owner == 1 else projected <= .3))
                    gap_landed_samples = gap_landed_samples + 1 if landed else 0
                    if (gap_airborne and gap_landed_samples >= 2
                            and t - gap_departure_at < 3.0):
                        event = {"time": round(t, 2), "from": gap["takeoff"] if gap_start_owner == 1 else gap["landing"],
                                 "to": gap["landing"] if gap_start_owner == 1 else gap["takeoff"],
                                 "mid_air_verified": True, "landing": player}
                        verified_gap_crossings.append(event)
                        gap_progress.append(event)
                        gap_start_owner, gap_departure_at = None, None
                    elif t - gap_departure_at >= 3.0:
                        gap_start_owner, gap_departure_at = None, None

            low = player[1] < min(n["feet_y"] for n in route) - 2.5
            if low and first_loss is None:
                first_loss = {"t": round(t, 2), "position": player,
                              "reason": "fell more than 2.5 blocks below planned natural canopy"}
            if low and t > first_loss["t"] + 1.0:
                fixture_failure = "runner fell from canopy"
                break

            goal = path[waypoint % len(path)]
            target = (goal["x"] + .5, goal["z"] + .5)
            remaining = math.dist((player[0], player[2]), target)
            if remaining < .72:
                waypoint += 1
                last_advance = t
                goal = path[waypoint % len(path)]
                target = (goal["x"] + .5, goal["z"] + .5)
                remaining = math.dist((player[0], player[2]), target)
            if t - last_advance > 5.0 and waypoint <= 3:
                fixture_failure = "runner stalled before first crown change"
                break
            # Carpet movement is a held input. Stop it at EVERY sampled
            # steering correction to prevent an overshoot across a 1-block
            # winding leaf crown while RCON work/world ticks continue.
            command(r, f"player {name} stop", quiet=True)
            yaw = angle_to((player[0], player[2]), target)
            command(r, f"player {name} look 0 {yaw:.1f}", quiet=True)
            command(r, f"player {name} move forward", quiet=True)
            if gap:
                gap_indices = {gap["takeoff_index"], gap["landing_index"],
                               gap["landing_index"] + 1,
                               len(path) - gap["landing_index"],
                               len(path) - gap["takeoff_index"]}
                at_gap = waypoint % len(path) in gap_indices
                if at_gap:
                    command(r, f"player {name} sprint", quiet=True)
                    # A landing waypoint alone does not prove takeoff: the
                    # previous runner jumped while two blocks back on the
                    # runup, often fell and then could not regain the crown.
                    # Require *actual grounded natural takeoff leaf*, cardinal
                    # alignment and a landing-directed waypoint before jump.
                    idx = waypoint % len(path)
                    forward_depart = idx == gap["landing_index"]
                    # Reverse leg is indexed from the far landing back toward the departure leaf.
                    # Trigger at the actual landing-to-takeoff turn, not the following waypoint.
                    backward_depart = idx == len(path) - gap["landing_index"]
                    if forward_depart or backward_depart:
                        depart = gap["takeoff"] if forward_depart else gap["landing"]
                        departures = math.dist((player[0], player[2]),
                                               (depart[0] + .5, depart[1] + .5))
                        if (is_leaf and grounded and departures <= .82
                                and t - last_jump > .55):
                            command(r, f"player {name} jump", quiet=True)
                            actions.append({"t": round(t, 2), "type": "real takeoff gap jump",
                                            "waypoint": waypoint, "departures": round(departures, 3)})
                            last_jump = t
            # Real trace A2: held Carpet input overshot a one-cell turn, fell
            # one supported level, and stopped 1.8 blocks from the next higher
            # leaf: the old 1.75 threshold could *never* issue a recovery jump.
            # Only a grounded physical one-block height deficit expands range;
            # no height correction, teleport or validity threshold is changed.
            recovery = goal["feet_y"] > player[1] + .70 and 0.4 < remaining < 2.35 and grounded
            ordinary_jump = goal["feet_y"] > player[1] + .35 and remaining < 1.75 and grounded
            if (recovery or ordinary_jump) and t - last_jump > .70:
                command(r, f"player {name} jump", quiet=True)
                actions.append({"t": round(t, 2), "type": "physical recovery jump" if recovery else "physical jump input",
                                "goal": waypoint, "distance": round(remaining, 3)})
                last_jump = t
            if t - last_progress >= 3.0:
                actions.append({"t": round(t, 2), "type": "steered forward", "waypoint": waypoint})
                last_progress = t
            samples.append({"t": round(t, 2), "runner": player, "mob": mob_pos,
                            "nearest": round(dist(player, mob_pos), 2) if mob_pos else None,
                            "on_leaf": is_leaf, "grounded": grounded,
                            "owner": owner, "waypoint": waypoint})
            if len(samples) % 26 == 0:
                print("CANOPY_SAMPLE", label, round(t, 1), "runner", player,
                      "leaf", is_leaf, "transitions", len(transitions),
                      "waypoint", waypoint, "nearest", round(nearest, 2), flush=True)
            time.sleep(.075 if gap else .16)
    finally:
        elapsed = round(time.monotonic() - started, 2)
        end_tick = game_tick(r)
        perf = command(r, "tick query", quiet=True)
        try:
            command(r, f"player {name} stop", quiet=True)
            command(r, f"player {name} kill", quiet=True)
        except Exception as exc:
            print("PLAYER_CLEANUP_WARNING", str(exc), flush=True)
        try:
            command(r, f"kill @e[tag={tag}]", quiet=True)
        except Exception as exc:
            print("MOB_CLEANUP_WARNING", str(exc), flush=True)

    count = len(samples)
    unique = len({tuple(e["trunk"][:2]) for e in landings})
    player_route_ok = (fixture_failure is None and first_loss is None
                       and unique >= (2 if gap else 3) and len(transitions) >= 2
                       and on_leaf_samples / max(1, count) >= .5
                       and player_travel >= 20
                       and (not gap or len(verified_gap_crossings) >= 1))
    classification = ("fixture_failure" if fixture_failure else
                      "valid_canopy_trial" if player_route_ok else
                      "invalid_canopy_fixture")
    chase_outcome = ("not_assessable_invalid_fixture" if not player_route_ok else
                     "mob_near_on_canopy" if canopy_near_6 else
                     "mob_not_near_on_canopy")
    return {"classification": classification, "fixture_failure": fixture_failure,
            "mob_spawn_valid": mob_spawn_fixture["mob_spawn_valid"],
            "mob_spawn": mob_spawn_fixture["selected"],
            "ground_pursuit_debug": ground_pursuit_debug,
            "chase_outcome": chase_outcome,
            "first_canopy_loss": first_loss, "actual_seconds": elapsed,
            "ticks": None if end_tick is None or initial_tick is None else end_tick-initial_tick,
            "sample_count": count, "leaf_occupancy_fraction": round(on_leaf_samples/max(1,count), 3),
            "grounded_leaf_fraction": round(grounded_leaf_samples/max(1,count), 3),
            "mob_near_6_while_player_on_leaves_samples": canopy_near_6,
            "mob_near_6_while_player_on_leaves_fraction": round(canopy_near_6/max(1,canopy_mob_samples), 3),
            "mob_samples_while_player_on_leaves": canopy_mob_samples,
            "verified_distinct_trunks": unique, "verified_trunk_transitions": len(transitions),
            "gap_challenge": gap, "verified_unsupported_air_gap_crossings": len(verified_gap_crossings),
            "gap_crossing_events": verified_gap_crossings,
            "player_route_valid": player_route_ok,
            "player_travel_blocks": round(player_travel, 2),
            "mob_travel_blocks": round(mob_travel, 2),
            "nearest_player_mob_distance": round(nearest, 2) if math.isfinite(nearest) else None,
            "mob_max_y": round(max_mob_y, 2), "mob_start_y": mob[1],
            "mob_canopy_ascent": round(max_mob_y-mob[1], 2),
            "mspt": perf, "landings": landings, "transitions": transitions,
            "actions": actions, "samples": samples}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--label", required=True, choices=sorted(SEEDS))
    ap.add_argument("--revision", default="route1")
    ap.add_argument("--live-world", required=True,
                    help="Newly generated isolated world currently loaded by server")
    ap.add_argument("--seconds", type=int, default=33)
    ap.add_argument("--challenge-gap", action="store_true")
    ap.add_argument("--ground-pursuit-debug", action="store_true",
                    help="Add existing source GroundPursuitDebug tag to Named before the first server tick")
    ns = ap.parse_args()
    seed, biome, x, z = SEEDS[ns.label]
    # Do not plan against another world; tree positions differed between
    # two separate natural same-seed runs despite matching /seed replies.
    allowed_prefix = f"forest-canopy-seed{ns.label}-{str(seed).replace('-', 'neg')}-"
    if (not ns.live_world.startswith(allowed_prefix) or
            not re.fullmatch(r"[A-Za-z0-9_-]+", ns.live_world)):
        raise ValueError("Live world must be the dedicated isolated forest-canopy world")
    live_world_path = HERE.parent / ns.live_world
    out = HERE / f"canopy-sustained-seed{ns.label}-{seed}-{ns.revision}"
    out.mkdir(exist_ok=False)
    record = {"label": ns.label, "seed": seed, "biome": biome,
              "world": ns.live_world,
              "mob_spawn_valid": False,
              "ground_pursuit_debug": ns.ground_pursuit_debug,
              "terrain": "fresh isolated normal-overworld forest generation, no placed leaves"}
    (out / "result.json").write_text(json.dumps(record, indent=2), encoding="utf8")
    r = Rcon()
    try:
        reported = raw(r, "seed")
        if str(seed) not in reported:
            raise RuntimeError(f"Wrong live world seed: {reported}")
        raw(r, "gamerule mobGriefing true")
        raw(r, "gamerule doMobSpawning false")
        raw(r, "gamerule maxEntityCramming 0")
        raw(r, "gamerule doDaylightCycle false")
        raw(r, "time set day")
        raw(r, f"forceload add {x - 40} {z - 40} {x + 40} {z + 40}")
        raw(r, "save-all flush")
        if not (live_world_path / "level.dat").is_file():
            raise FileNotFoundError(live_world_path / "level.dat")
        world = World(live_world_path)
        route, surfaces, owners, trunks = natural_route(world, (x, z))
        gap = None
        if ns.challenge_gap:
            route, gap = natural_gap_route(World(live_world_path), route, surfaces, owners, trunks)
        record["route"] = route
        record["route_length"] = len(route)
        record["distinct_planned_trunks"] = len({p["trunk_id"] for p in route})
        check_route_in_live_world(r, route, gap)
        mob_spawn_fixture = preflight_mob_spawn(r, world, route, ns.label)
        record["mob_spawn_fixture"] = mob_spawn_fixture
        record["mob_spawn_valid"] = mob_spawn_fixture["mob_spawn_valid"]
        print("MOB_SPAWN_PREFLIGHT", ns.label,
              "legacy", mob_spawn_fixture["legacy_origin"]["center"],
              "legacy_valid", mob_spawn_fixture["legacy_origin"]["valid"],
              "selected", mob_spawn_fixture["selected"]["center"],
              "live_verified", mob_spawn_fixture["selected"]["live_valid"], flush=True)
        record["preflight"] = "all planned real leaves and air headspaces verified live"
        print("CANOPY_PREFLIGHT_OK", ns.label, len(route),
              record["distinct_planned_trunks"], flush=True)
        record["trial"] = follow(
            r, ns.label, route, surfaces, owners, trunks, ns.seconds, gap=gap,
            mob_spawn_fixture=mob_spawn_fixture,
            ground_pursuit_debug=ns.ground_pursuit_debug)
        print("CANOPY_RESULT", ns.label, record["trial"]["classification"],
              "leaf", record["trial"]["leaf_occupancy_fraction"],
              "transitions", record["trial"]["verified_trunk_transitions"], flush=True)
    except Exception as exc:
        record["fatal"] = repr(exc)
        print("CANOPY_FATAL", ns.label, repr(exc), flush=True)
        raise
    finally:
        (out / "result.json").write_text(json.dumps(record, indent=2), encoding="utf8")
        try:
            raw(r, "stop")
        except Exception as exc:
            print("CANOPY_STOP_WARNING", repr(exc), flush=True)
        r.close()


if __name__ == "__main__":
    main()
