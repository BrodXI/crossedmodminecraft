# Direct pursuit steering for Named Crew (2026-12-22)

Status: validated in the cloud with JUnit, GameTests and the pursuit benchmark. **Not deployed and not
accepted in a live client.** All four Crossed types use it; see "Second pass" for the non-Named results.

## What was limiting pursuit

Named followed vanilla block-to-block paths. Four consequences, all measured on the unmodified tree:

1. The path ended about a block behind a moving player, then the mob idled until the next probe.
2. Mob air control is far weaker than a player's, so every step down or jump lost about half the pace.
3. Vanilla jumps only after the body has been stopped by a ledge.
4. Routes zigzagged from node to node and full A* probes were frequent.

## Design

`CrossedTraversalGoal` remains the only purposeful MOVE owner. It now has a steering layer:

| Class | Responsibility |
| --- | --- |
| `CrossedGroundCorridor` | Sweeps the body along a straight line through live collision geometry; reports clear distance, ledges, survivable drops and missing floor |
| `CrossedPursuitSteering` | `DIRECT`: run at the player, or at a bounded intercept point, while the corridor is certified. `PATH`: string-pull a complete vanilla path to the furthest certified node |
| `CrossedJumpTiming` | Decides when to jump so the body is above a ledge before reaching its face |
| `CrossedGroundMoveControl` | Executes the command with ordinary mob movement |

This is an explicit exception to "vanilla navigation is authoritative": a certified straight run may lead.
A fallback path is still refreshed every 40 ticks, a stall suspends direct mode for 40 ticks, and partial
paths, parkour, recovery and construction are left to the existing owners.

Movement stays physical: no teleport, snapping or collision bypass, and the ground speed attribute is
unchanged. Named does now use sprint-jump impulse and player-level air control, capped at a sprinting
player's, which raises average pace over steps and gaps.

## Results

Seed 77000, both arms on identical terrain with the same scripted runner. Single-mob rows have 6
replicas, so one replica is 17 points. "Caught" means within 2 blocks horizontally and 1.5 vertically at
any time. "Time" is mean ticks to catch, with the full trial length used for a miss.

| Scenario | Caught | Time | Pace (blocks/tick) | Stopped |
| --- | --- | --- | --- | --- |
| flat_static | 100 -> 100% | 146 -> 136 | .255 -> .261 | 0 -> 0% |
| flat_run | 0 -> 100% | 420 -> 185 | .234 -> .261 | 1.4 -> 0% |
| flat_erratic | 100 -> 100% | 107 -> 56 | .201 -> .260 | 6.6 -> 0% |
| stairs_down | 0 -> 100% | 320 -> 143 | .174 -> .232 | 0.9 -> 0% |
| stairs_up | 0 -> 0% | 320 -> 320 | .113 -> .150 | 43.1 -> 15.1% |
| hills_static | 83 -> 100% | 223 -> 153 | .168 -> .237 | 23.1 -> 0.8% |
| hills_run | 0 -> 100% | 420 -> 150 | .189 -> .253 | 14.5 -> 0.2% |
| mountain_down (sprinting) | 0 -> 0% | 380 -> 380 | .164 -> .211 | 18.6 -> 14.8% |
| forest_static | 100 -> 100% | 174 -> 144 | .208 -> .249 | 10.5 -> 1.6% |
| forest_run | 67 -> 100% | 274 -> 177 | .198 -> .225 | 8.1 -> 3.7% |
| passages | 67 -> 100% | 328 -> 172 | .200 -> .231 | 8.6 -> 5.3% |
| ruins_erratic | 83 -> 100% | 247 -> 114 | .211 -> .253 | 5.8 -> 1.2% |
| canopy_static | 100 -> 100% | 171 -> 173 | .277 -> .275 | 0 -> 0% |
| canopy_run | 50 -> 50% | 443 -> 388 | .262 -> .258 | 0.6 -> 0.1% |
| crowd64_flat | 73 -> 97% | 196 -> 95 | .204 -> .227 | 1.3 -> 0% |
| crowd64_hills | 98 -> 100% | 129 -> 88 | .172 -> .207 | 8.1 -> 2.2% |
| crowd96_forest | 95 -> 99% | 105 -> 80 | .173 -> .193 | 6.2 -> 4.4% |

Server cost, `crowd96_forest` run alone, two runs per arm: mean tick 21.3 and 21.7 ms before, 11.2 and
12.6 ms after; p95 62-64 ms before, 38-40 ms after. Treat tick times from parallel runs as noise.

On an earlier seed (1000), `crowd96_forest` catch was 98% before and 85-92% after, although the mean catch
came sooner (267 ticks before, 167-177 after). Uncaught mobs were ringed 2.2-2.9 blocks from the player.
Dense-crowd catch rate is therefore mixed evidence, not a proven gain.

### Benchmark defect found and fixed

The benchmark world survives between runs, and a new seed did not clear the old terrain, so some mobs
spawned buried. The first seed-77000 run was discarded; `BenchTerrain` now clears each column and both
arms were re-run. An earlier canopy runner that fell out of the trees was also replaced and re-baselined.

## Rejected experiments

- Running gap-jumps inside the direct corridor: slower on treetops, and it bypassed the parkour planner.
- Steering partial paths: slowed treetop pursuit.

## Changed acceptance test

`namedPhase4BPredictsVisibleRunningPlayerOnSupportedGround` required the V3 intercept planner to start.
It now accepts either that planner or a direct intercept, because the new layer may lead the runner first.

## Known limits

- Climbing 1:1 stairs is capped by jump physics at about one block per nine ticks, for players too.
- Named catch a sprinting player on flat, hill and forest ground but only sometimes on a long descent.
- Pack and Scattered have a base speed below a walking player's. Steering cannot close that gap.
- Treetop pursuit is essentially unchanged.
- Player-like appearance has been checked from recorded trajectories, not in a rendered client.

## Second pass: every Crossed type, and sprinting players

- `CrossedGroundMoveControl` and direct steering now serve all archetypes. Without a certified heading,
  non-Named types still use the vanilla controller.
- Steering never plans a drop deeper than the configured safe drop, even for the reckless types.
- The existing sprint pace (Named and Hunter) now also applies along a certified direct corridor, not only on
  level open ground. Speed attributes and multipliers are unchanged.

Seed 77000, 4 replicas. The player starts 10 blocks ahead. "Gap" is the mean distance over the last second.

| Chase | Hunter caught | Hunter gap | Pack gap | Named caught | Named gap |
| --- | --- | --- | --- | --- | --- |
| flat, walking | 0 -> 0% | 6.1 -> 5.4 | 27.9 -> 27.5 | 100% | 1.1 |
| flat, sprinting | 0 -> 100% | 2.9 -> 1.3 | 54.6 -> 54.4 | 100 -> 100% | 1.2 -> 1.2 |
| flat, sprint-jumping | 0 -> 0% | 25.3 -> 25.2 | 68.3 -> 68.5 | 0 -> 0% | 6.6 -> 6.6 |
| hills, sprinting | 0 -> 100% | 35.1 -> 2.1 | 53.2 -> 44.6 | 100 -> 100% | 1.5 -> 1.3 |
| forest, sprinting | 0 -> 100% | 22.3 -> 1.6 | 55.4 -> 52.3 | 100 -> 100% | 1.2 -> 1.2 |

"Before" here is the first pass (direct steering for Named only). `mountain_down` for Named went from 0 of 6
to 2 of 4 caught. Scattered was measured only before the change; its pace was 0.13-0.16 blocks per tick.

Crowds, one run each (dodging player at walking speed). Both arms ran one after the other per type.

| Crowd | Pack caught | Hunter caught | Named caught | Mean tick, Pack / Hunter / Named (ms) |
| --- | --- | --- | --- | --- |
| 64, flat | 48 -> 88% | 61 -> 94% | 97 -> 97% | 4.6 -> 4.5 / 5.1 -> 4.9 / 4.4 -> 5.0 |
| 96, forest | 56 -> 72% | 88 -> 95% | 99 -> 99% | 4.7 -> 6.7 / 6.3 -> 5.9 / 11.9 -> 11.7 |

## Third pass: water (2026-12-23)

A gameplay video showed Crossed stopping at a shore. In a flat arena with a 14-block-wide lake (depths 1, 2 and
4), neither Named nor Hunters ever reached a player in or beyond the water, on this branch or on the tree from
before it. The unresolved shoreline stop in `FOREST_FIVE_SEEDS_2026-11-05.md` looks like the same fault, but
that world was not replayed.

1. `CrossedGroundMoveControl` treated open water as a void, so Named braked at the edge when the player was in it.
2. `CrossedTraversalGoal` started a water exit whenever a Crossed stood in water, even with a usable swimming
   route to the player. Most of these exits led back to the shore it came from.

Water that vanilla navigation may swim in no longer counts as a void, and a pursuit whose latest probe is
usable no longer starts a water exit. Without a usable route the exit still runs. Both types now reach floating,
swimming and far-shore players. `NamedCrewDirectPursuitGameTests` has a lake case for each; both fail without the fix.

Swimming pace is unchanged and slow, about 0.035 blocks per tick. Direct steering still refuses water, so
swimming uses vanilla navigation. A player several blocks underwater is followed at the surface, not dived for.

## Fourth pass: swim or walk round (2026-12-23)

Reported from play: Crossed went backwards while the player was in a bay across the water. Three faults:

1. Vanilla search stops at the follow range, so across a wide lake it compares partial routes only and takes
   whichever ends nearest. That chose long swims over quick walks. It also reversed swimmers mid-lake: one
   swam 16 blocks out to an islet, all the way back to the first shore, and out again.
2. A route search postponed by the shared budget counted as no route, which started a water exit mid-chase.
3. With the player afloat, the Named edge fence took a diagonal one-block step up on dry land for a cliff and
   froze the actor permanently.

`CrossedShoreRoute` surveys the surface within 56 blocks of the player on two-block cells and stores the
quickest way to them from every cell, at 4 ticks per block on land and 29 swimming. All pursuers of a player
share it. It is rebuilt at most every 40 ticks, and at most one is built per world and tick. A water exit now
needs the last search that really ran to have failed, and the fence accepts a diagonal step when both cells beside it are ground or water.

Six pursuers per lake, player afloat in a bay, generated shores with islets and banks, 75-second limit (a miss
counts as 1500 ticks). "Tuning" lakes were used during development; "fresh" lakes were not.

| Lakes | Arm | Reached | Mean ticks |
| --- | --- | --- | --- |
| With a dry way round, tuning, Named | before / after | 21/24 / 24/24 | 1063 / 370 |
| No way round, tuning, Named | before / after | 21/24 / 24/24 | 1047 / 991 |
| With a dry way round, fresh, Named | before / after | 24/24 / 24/24 | 984 / 394 |
| No way round, fresh, Named | before / after | 23/24 / 23/24 | 1015 / 928 |

Hunters reached 48/48 on the tuning lakes. On the widest fresh lake without a way round the new version was slower (1332
against 1212 ticks). The survey reads the surface only: caves, covered bridges and gaps
narrower than two blocks are left to vanilla navigation.

Server time with 48 Named and one player at a 32-block lake, three alternating pairs, before / after: mean tick
13.9-15.3 / 9.7-12.2 ms, 95th percentile 30.8-36.0 / 39.1-48.5 ms. The worst ticks in that range got slower, the average
got faster. Before, none of the 48 arrived within 700 ticks; after, all did, so the two arms are not doing the
same work. One survey took 2.6-4.0 ms on average and 5.1 ms at most, 3-4 times per run. These runs predate the
last small water-exit change.
