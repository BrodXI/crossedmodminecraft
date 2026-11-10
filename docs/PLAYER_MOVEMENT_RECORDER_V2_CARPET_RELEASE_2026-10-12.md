# Player Movement Recorder V2: implementation, live Carpet verification and deployed release

**Date:** 2026-10-12. **Status:** Implemented, validated against the current full test suite and dedicated-server Carpet pursuits, and installed into the existing Prism `crossed` instance. This report describes measured observations, **not a guarantee of perfect behavior on every world**.

## Player-facing behavior

- Named Crew now uses a **shared server-side movement history for each actively pursued Survival player**, instead of separately collecting position/jump sequences for every mob. The service samples once per player/server tick, retains at most **256 frames** (12.8 seconds at 20 TPS) and **64 compact events** (up to 600 ticks/30 seconds); expired/offline tracks are evicted, and the records are not saved to world NBT.
- Completed powered jumps, supported drops, dangerous falls, changes in sprint/heading and climbing transitions are classified independently of navigation. Jumps require genuine observed airborne rise, bounded horizontal distance (0.75-5 blocks), a grounded landing with vertical change -2..+1, and a maximum 30-tick flight. Excessive falls, disconnected/timed-out player sessions, teleports/large discontinuities, clock rollback and dimension changes never become certified jumps.
- **Shared capture does not grant shared knowledge.** Each Named Crew needs its own contiguous, target-generation-aware line-of-sight window covering the launch, flight and landing to consume a demonstrated event. Handoffs and briefly seeing the player afterward do not backfill invisible movements.
- **Real-player pursuit does not replay the player's exact hops.** Recorded jump endpoints can inform autonomous route planning, but V2's real-player branch only initiates its own physically validated autonomous parkour. `CrossedTraversalGoal` retains sole MOVE ownership. The existing movement controller, collision/gravity, live geometry rechecks, safe fallback construction and terminal dangerous-edge brake remain intact.
- `[PlayerMovementV2Debug]` log entries are emitted for successfully witnessed powered jumps when the Named mob is tagged `crossed_nomad.terrain_debug`. The V3 route and ground pursuit debug streams continue to show actual navigation choices.

## Test evidence

### Focused and broad automated tests

- New JUnit regressions: completed jumps, walking versus airborne, dangerous high drop, long airborne traverse, duplicate ticks, wrapped bounded rings and event expiration, target/session/dimension changes, clock rollback, unique recorder generations across reconnect, continuously observed launch-to-landing, LOS interruptions, target changes and same-UUID target-generation changes.
- The **final** unmodified source run `build/movement-v2-validation-final-2.log`: **329/329 required Minecraft GameTests**, including the previous high-edge safety and genuine supported bridge/roof/parkour regressions; **571/571 JUnit** across 52 suites; 0 failures/0 skips; **BUILD SUCCESSFUL in 2m 41s**; `git diff --check` exit 0.
- A subsequent independent **post-deployment full JUnit rerun** (`build/movement-v2-junit-final-postdeploy.log`) also passed **572/572** tests across 52 suites, with zero failures/skips. The latest test-source count is 572; the immutable full GameTest+build receipt above remains 571 from its execution.
- Earlier RED/invalid intermediate results were investigated and not passed off as successes. The source was retested to full green after each accepted correction.

### Isolated, real Fabric dedicated-server and Carpet fake players

Minecraft Java 1.21.1, Fabric Loader 0.19.3, Carpet 1.4.147; server-side development classes of the current source. **Dedicated server only; not a mocked unit environment.** Final fresh world under `build/recorder-v2-final-20261012/` using local-only game/RCON ports 25583/25593. Source scripts and evidence: `recorder_v2_carpet_run.py`, `supplemental_replays.py`, `samples.json`, `summary.json`, `supplemental_samples.json`, `supplemental_summary.json`, `scenario-console.log`, `supplemental-console.log` and `logs/latest.log`. The isolated server was shut down before installation. No Prism/user save/world was opened for QA.

**Controlled, meaningful gameplay results:**

| Real simulated player activity | Observation | TPS | P95 server tick |
|---|---|---:|---:|
| Sprint, reversal, lateral turn and resumed forward pursuit | Player reversed on supported stone ground; Named physically adjusted and remained grounded, near player at end | 19.987 | 4.0 ms |
| Continuous sprinting and repeated real jumps on safe runway | 13 successive witnessed jump logs from one fake player; Named stayed grounded, moved from x≈0.5 to x≈70.19 independently, player reached x≈76.32 | 20.001 | 3.8 ms |
| Up/down one-block terrain and wall obstacle | Player finished at (13.70,78,99.5); Named reached (12.10,78,99.5) on the same elevated tier | 19.978 | 4.0 ms |
| Previous catastrophic unsupported runway edge, one Named | Target sprinted off elevated leaf lip and fell to y=-60; Named stayed at y=77 around x=25.05 without an uncontrolled descent | 19.955 | 6.4 ms |
| Same elevated-edge danger with eight Named | All eight sampled mobs remained present and above y=70, with no observed unsupported fall | 19.965 | 5.5 ms |
| One moving Survival fake player chased by 32 Named | All 32 confirmed alive at end; five selected tracked every ≈0.25s, with no missing/falling observations; moving target x≈87.13, tracked Named x≈65–70 on supported ground | 20.009 | 34.2 ms |

Tick percentiles are **server-reported via `/tick query`, sample size 100 ticks**, during these specific scenarios. For the 32-Named case: average 9.3 ms, P50 2.5 ms, P95 34.2 ms, P99 46.2 ms; 223 ticks in 11.14s reported by Carpet's profiling command (20.02 TPS). Those values are under Minecraft's 50 ms/tick budget in this scenario, but the data **cannot isolate V2's incremental CPU cost** from the existing route planner, mob AI and remote instrumentation. No controlled matched old-JAR comparison was performed; the design's <=0.5 ms incremental P95 goal remains unverified.

There were **23 witnessed `[PlayerMovementV2Debug]` powered-jump log records** across the full plus supplemental tests, with real launch/landing/tick coordinates, and autonomous `[CrossedRouteV3Debug]` route-choice evidence. The test server generated one Minecraft startup message `No key layers in MapLike[{}]`; no runtime crash/stack trace or gameplay test-blocking error was observed.

**Invalid or lower-confidence exploratory fixtures (not counted as clean gameplay successes):** The first attempt to build remote terrain received Minecraft's `That position is not loaded` and its falls were rejected. Later initial turn, gap-jump and elevation timelines allowed the **fake player** to continue out of support, so the first turns/elevation observations and their spiky tick percentiles are not treated as comparative performance measurements. We corrected the support/target motion and reran all three on continuously valid geometry above. A separate gap-jump run recorded three witnessed safe player landings, then its automatic continuously jumping fake player mis-timed a subsequent gap and fell; this is not evidence that Named fell.

## Regression and quality boundaries

- Named remained physically independent: the controller is unchanged and demonstrated V2 links are only inputs to the planner, not replay commands.
- Danger-edge tests preserved the prior terminal hold and low-target MoveControl fence. Safe intentional lower construction/roof passage was also exercised by the complete GameTest suite.
- Tested only the isolated geometry and selected fake-player schedules. Client visuals, dense modpacks, player-driven unusual interactions, other regions/portals, 64-mob stress, damage-launched airborne classification and rigorous worst-case frame-budget attribution still need separate real-world evidence. A logged/custom route-cost choice may not always be a globally optimal shortcut.
- GameTest safety assertions and full test counts were not weakened or bypassed to make the new feature pass.

## Guarded Prism release and recovery

Only the remapped `build/libs/crossed-nomad-0.1.0.jar` was installed after completed tests, no unknown Java/Minecraft client/server process, successful old-JAR backup, and hash validation. Exactly one active Crossed JAR verified afterward.

- **Old installed JAR (843,898 bytes), SHA-256:** `5E84C73A31183A9F8137B899864DF574C70FFB927ECB149A21E645AB2C668486`
- **Hash-verified rollback backup:** `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261012-010952105-crossed-nomad-0.1.0.jar`
- **New tested candidate AND installed JAR (858,043 bytes), SHA-256:** `80F740A8EDDDC2F71A6312BC30D6BCF84ECBEBADD3265762E7D01DC4F347FD25`
- **Installed destination:** `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`

No old backups, worlds, other mods, launcher files or unrelated existing dirty/untracked source were cleaned or overwritten. The snapshot test environment was not substituted for the user's running instance.

## Suggested player acceptance

On a backup of your regular world, try sprinting into reversals and 90-degree corners, changing direction during crown-top parkour, crossing multiple canopy gaps, climbing/descending across odd-height supports and baiting Named toward an unsupported high ledge. Watch for purposeful independent shortcuts, safe physical jumps, and reasonable regrouping. If an incorrect hop or fall occurs, attach a short video and `latest.log` with the `crossed_nomad.terrain_debug` tag on that Named.
