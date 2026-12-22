# Direct pursuit steering for Named Crew (2026-12-22)

Status: validated in the cloud with JUnit, GameTests and the pursuit benchmark. **Not deployed and not
accepted in a live client.** The change applies to `NAMED_CREW_CROSSED` only.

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
- A sprinting player outruns Named; the mountain gap closes but the player is not caught.
- Treetop pursuit is essentially unchanged.
- Only Named use the steering layer.
- Player-like appearance has been checked from recorded trajectories, not in a rendered client.
