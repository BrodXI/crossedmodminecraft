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
from trial import Rcon, command, fake_player, game_tick, location, raw, spawn_named

AIR = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air"}
GROUND_TRUE = re.compile(r"(?:\b1b\b|\btrue\b)", re.I)


def natural_route(world, anchor, radius=17):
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
    start = min(owners, key=lambda cell: math.dist(cell, anchor))
    if math.dist(start, anchor) > 3:
        raise RuntimeError("Anchor is too far from the natural leaf crown")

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
        distinct = set(owner_chain)
        if len(distinct) < 4:
            continue
        # Exclude ownership flicker between trunks less than 3 blocks apart.
        filtered = [owner_chain[0]]
        for own in owner_chain[1:]:
            if (own != filtered[-1]
                    and math.dist(trunks[own][:2], trunks[filtered[-1]][:2]) >= 3):
                filtered.append(own)
        if len(set(filtered)) < 4 or len(filtered) < 4:
            continue
        ascents = sum(max(0, surfaces[b] - surfaces[a])
                      for a, b in zip(chain, chain[1:]))
        if ascents > 2:
            continue
        options.append((ascents, best[end], -len(chain), chain))
    if not options:
        raise RuntimeError("No four-trunk walk/jump course with at most two one-block ascents")
    _, _, _, chain = min(options)
    route = [{"x": x, "z": z, "feet_y": surfaces[(x, z)],
              "trunk_id": owners[(x, z)],
              "trunk": list(trunks[owners[(x, z)]]),
              "source": "offline Anvil natural leaves"} for x, z in chain]
    return route, surfaces, owners, trunks


def leaf_test(r, x, y, z):
    return "Seed:" in raw(r, f"execute if block {x} {y} {z} #minecraft:leaves run seed")


def check_route_in_live_world(r, route):
    failures = []
    for i, p in enumerate(route):
        x, z, feet_y = p["x"], p["z"], p["feet_y"]
        if not leaf_test(r, x, feet_y - 1, z):
            failures.append({"index": i, "reason": "missing real leaf support", "cell": p})
        if "Seed:" not in raw(r, f"execute if block {x} {feet_y} {z} minecraft:air "
                                  f"if block {x} {feet_y + 1} {z} minecraft:air run seed"):
            failures.append({"index": i, "reason": "blocked body/head", "cell": p})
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


def follow(r, label, route, surfaces, owners, trunks, duration):
    name = f"FSC{label}Runner"
    tag = f"FSC{label}Mob"
    start = route[0]
    # Spawn is the *only* player reposition; always on verified natural leaves.
    fake_player(r, name, start["x"] + .5, start["feet_y"], start["z"] + .5)
    command(r, f"player {name} stop", quiet=True)
    mob_origin = (start["x"] + 5, start["z"] + 2)
    mob = spawn_named(r, tag, *mob_origin)
    command(r, f"tag @e[tag={tag},limit=1] add crossed_nomad.terrain_debug", quiet=True)
    path = route + list(reversed(route[:-1]))
    waypoint = 1
    samples = []
    actions = []
    landings = []
    transitions = []
    stable_owner = None
    candidate = None
    candidate_count = 0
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
            if goal["feet_y"] > player[1] + .35 and remaining < 1.75 and t - last_jump > .7:
                command(r, f"player {name} jump", quiet=True)
                actions.append({"t": round(t, 2), "type": "physical jump input", "goal": waypoint})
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
            time.sleep(.16)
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
                       and unique >= 3 and len(transitions) >= 2
                       and on_leaf_samples / max(1, count) >= .5
                       and player_travel >= 20)
    classification = ("fixture_failure" if fixture_failure else
                      "valid_canopy_trial" if player_route_ok else
                      "invalid_canopy_fixture")
    chase_outcome = ("not_assessable_invalid_fixture" if not player_route_ok else
                     "mob_near_on_canopy" if canopy_near_6 else
                     "mob_not_near_on_canopy")
    return {"classification": classification, "fixture_failure": fixture_failure,
            "chase_outcome": chase_outcome,
            "first_canopy_loss": first_loss, "actual_seconds": elapsed,
            "ticks": None if end_tick is None or initial_tick is None else end_tick-initial_tick,
            "sample_count": count, "leaf_occupancy_fraction": round(on_leaf_samples/max(1,count), 3),
            "grounded_leaf_fraction": round(grounded_leaf_samples/max(1,count), 3),
            "mob_near_6_while_player_on_leaves_samples": canopy_near_6,
            "mob_near_6_while_player_on_leaves_fraction": round(canopy_near_6/max(1,canopy_mob_samples), 3),
            "mob_samples_while_player_on_leaves": canopy_mob_samples,
            "verified_distinct_trunks": unique, "verified_trunk_transitions": len(transitions),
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
        route, surfaces, owners, trunks = natural_route(World(live_world_path), (x, z))
        record["route"] = route
        record["route_length"] = len(route)
        record["distinct_planned_trunks"] = len({p["trunk_id"] for p in route})
        check_route_in_live_world(r, route)
        record["preflight"] = "all planned real leaves and air headspaces verified live"
        print("CANOPY_PREFLIGHT_OK", ns.label, len(route),
              record["distinct_planned_trunks"], flush=True)
        record["trial"] = follow(r, ns.label, route, surfaces, owners, trunks, ns.seconds)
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
