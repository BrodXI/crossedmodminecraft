# Crossed pursuit reliability and suspense, 2026-11-03

## Changes and player-facing behavior

- **Physical stall recovery:** `CrossedTraversalGoal` now checks whether an owned, safe, complete player-pursuit walking path is actually producing horizontal travel. A grounded Crossed that stays within 0.5 block of its progress anchor for 32 ticks may request a fresh route. Further recovery requests have a 40-tick minimum spacing. New or lost targets, genuine travel, melee arrival, other action owners, swimming, airborne travel and unrelated navigation invalidate the stall evidence. The original complete safe vanilla path remains the default during productive movement.
- **Equivalent-path repair:** On a confirmed stall with a *fresh, independently certified complete* route, the goal retires its own old navigation request before installing the new route. Minecraft 1.21.1's `EntityNavigation.startMovingAlong` deliberately retains the old path object and node cursor when `Path.equalsPath` is true; without retiring the stalled path, an apparent fresh reissue can keep the same stuck waypoint. No teleportation or change to physical parkour, gravity, terrain safety, building or combat authorization was introduced.
- **Coordinated search:** When a leader is searching a recently observed player while an older hunting-party objective remains active, followers now choose the leader's `SEARCH` over that older `HUNT`/`RAID` waypoint. When search ends, the still-valid operation is available again. Crew membership and other formation priorities are unchanged.
- **Audible pressure:** Crossed close enough to a player they actually see may give an occasional vanilla vindicator call. Crossed already searching last-known player evidence can produce a quieter pillager mutter, which does not grant player detection or update target memory. A shared weak-key, server-thread-only per-player gate limits calls to one every 110 ticks even with many Crossed nearby. The audio uses existing Minecraft sound assets and has no extra client asset dependency.

## Engine inspection and correctness constraints

Inspected the actual mapped Yarn 1.21.1 `EntityNavigation` Java source from `.gradle/loom-cache/minecraftMaven/...-sources.jar`:

- `findPathToAny`: reuses a current unfinished route for the same target. Existing `CrossedNaturalPathProbe` already prevents that during an explicitly fresh probe and restores navigator state.
- `startMovingAlong`: keeps an `equalsPath`-equivalent old route and its current node pointer, motivating the owned-path reset above.
- `continueFollowingPath` and `checkTimeouts`: handle waypoint following and vanilla stall timeout; the new 32-tick physical watchdog provides a bounded earlier reconsideration of an apparently complete route.

All movement remains owned by `CrossedTraversalGoal` and vanilla `EntityNavigation`/`MoveControl`. Existing real block-collision checks and safe full-path certification still decide whether any route is admissible. No new terrain mutations or speed boosts were introduced.

## Verification

- RED-to-GREEN JUnit for `CrossedPursuitStallWatch` covers true immobility, bounded retries, progress, small oscillations, target switch and resumed pursuit. `CrossedThreatAudioGateTest` covers crowd suppression, independent players and time reset.
- New required Minecraft `complete_pursuit_stall_recovery` GameTest physically holds a Named pursuer on a safe runway while complete navigation remains available, verifies a recovery probe without terrain mutation, releases it, and verifies the same mob advances again.
- New Minecraft `search_leader_priority` GameTest checks that leader and follower select the same current last-known SEARCH despite an older HUNT, then fall back to HUNT once SEARCH is cleared.
- The final post-change `gradlew.bat build --no-daemon --console=plain --max-workers=2` exited **BUILD SUCCESSFUL**. **341/341 required Minecraft GameTests passed** and **595/595 JUnit tests across 59 suites** passed with zero failures, errors or skips. `git diff --check` exited zero. Other covered fixtures include straight and cornered ground pursuit, moving target drift, stairs/drop transitions, door and narrow-corridor traversal, route contention with 16 pursuers, melee, parkour, terrain fallback and target-memory protections.

## Scope of evidence

These are actual Minecraft GameTests and Java tests, not visual validation in the user's ongoing Prism world. Vanilla sound events compiled and the game server was exercised, but actual sound playback/mix was not measured. Subjective horror quality, every possible natural terrain layout and organic multiplayer interactions still require player-world observation. This release should not be described as universally stall-proof.

## Current live Fabric + Carpet load measurement

A separate **isolated source snapshot** under `build/pursuit-stress-20261103/` copied the current dirty working source (the primary traversal source SHA matched the original at snapshot time). It launched Fabric 1.21.1 with Carpet 1.4.147 and Mobius's Carpet bot integration through Loom `runServer`, generated a fresh throwaway Survival world, bound game and RCON ports to `127.0.0.1`, and stopped itself after the run. Neither the Prism instance nor user saves were used.

The replay used four moving fake Survival players in four 148-block supported lanes, then added **64 real Named Crossed (16 per lane)**. Raw measurements: `build/pursuit-stress-20261103/run/{samples.json,summary.json,logs/latest.log}`.

| Current load | Duration and ticks | Whole-server average tick | P95 | P99 | Result |
| --- | --- | --- | --- | --- | --- |
| Four moving players, no Crossed | 9.084 seconds / 205 game ticks | 11.9 ms | 26.3 ms | 214.0 ms | All four players present; sample started during initial world/server settling |
| Four moving players + 64 Named | 11.153 seconds / 223 game ticks (**19.995 observed TPS**) | **15.1 ms** | **29.5 ms** | 62.8 ms | All 64 Crossed alive and grounded at **Y=77**; all players present |

The live in-game `debug start/stop` reported 224 profiled ticks in 11.35 seconds. The server was shut down immediately afterward and no usable per-method profiler artifact was retained, so this is a **whole-server tick-load measurement**, not a percentage breakdown of individual AI methods. A logged V3 route example expanded 18 nodes with 176 checks; that is diagnostic context, not a statistical cost profile. Minecraft emitted nonfatal Mojang profile lookup warnings for fake offline players during startup; they did not prevent the run.

The 205/9.084 baseline reports more than 20 ticks per wall-clock second because of settling/catch-up effects; do not treat it as a stable comparative TPS measurement. The previous 2026-10-12 stress report used an earlier source snapshot and different runtime conditions (6.8 ms average/13.8 ms P95 with 64 Named). **The present 15.1 ms figure does not establish a paired regression or improvement** against that historical figure. Retained budgets, 32-tick stall evidence, 40-tick retries and per-player audio cadence bound the new per-mob work. A paired same-machine baseline/new-JAR benchmark is still needed for a defensible relative CPU delta.

## Verified local deployment

- Built remapped `build/libs/crossed-nomad-0.1.0.jar`: **888,269 bytes**, SHA256 `836A3D3E9D6A184B67B212A36DD5D9241EF0DA55314A19FF98122A5E2E945DA2`.
- Backed up the previously installed 884,973-byte Crossed JAR (SHA256 `52D78C7D2D5F512A57222B6403A67DF5C510D47C044BB3A1BDA6469E072B5AE5`), verified its backup hash, at `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261103-123852627-crossed-nomad-0.1.0.jar`.
- Installed the remapped JAR to the active Prism `crossed/minecraft/mods/crossed-nomad-0.1.0.jar`. Installed SHA256 independently equals the candidate; **exactly one Crossed JAR** active. No Minecraft Java game process was running. Other mods, saves, previous backups, Git history and unrelated dirty/untracked source remain preserved.
