# Navigation V3: Phase 3C and Phase 4A-4C release

**Release verified:** 2026-10-11, Minecraft Java 1.21.1 / Fabric, existing Prism Launcher instance `crossed`.

## Authorization and boundaries

The user's instruction **"finish all of phase 3 and 4 pls"** authorized completing Phase 3C, 4A, 4B and 4C together, superseding the older Phase 3B playtest stop. Phases 1A-3B were previously released. **Phase 5A/5B have not begun and were not authorized by this instruction.** Keep the existing dirty working tree and unrelated game files intact. `CrossedTraversalGoal` remains the sole intentional MOVE goal; natural collision, gravity, ordinary movement, climb/top-out and construction/breach rules remain authoritative.

## Implemented behavior

### Phase 3C: air control, landings, transitions

- `PlayerParkourReplay` has exclusive `IDLE`, `RUN_UP`, `TAKEOFF` and `AIRBORNE` states. Grounded touchdown completes only after real airborne travel, and completion/abort resets replay and sprint state.
- `CrossedLandingTransition.decide` distinguishes exact safe landing (`ADVANCE`), safe adjacent/off-center landing (`SAFE_REPLAN`) and unsafe or ungrounded touchdown (`UNSAFE_ABORT`). `CrossedTraversalGoal.tickV3Route` does not silently continue a route from the wrong stand.
- `tryParkourTakeoff` and boolean `steerParkourReplay` certify the **live** actor's position, yaw, velocity and geometry using `CrossedMotionModel.selectTakeoff`; a jump starts only if the chosen prediction completes. `abortUncertifiedParkourTakeoff` safely releases stale routes and records a failed edge. This gate can conservatively decline a marginal jump.
- Air steering uses vanilla `MoveControl` and travel physics. Minecraft 1.21.1 mapped source confirms approximately 90 degrees/tick turning, ordinary 0.02 airborne acceleration and 0.91 air drag; no teleport, flight or arbitrary midair correction was added.
- Physical test `navigation_v3_phase_3c_air_landing_chain` traverses two unsupported canopy gaps on one committed route, perturbs airborne yaw by 145 degrees, observes bounded correction and safe grounded landings, and prohibits building or falling below the canopy.

### Phase 4A: continuous advanced parkour

- `AutonomousParkourPlanner.MAX_ROUTE_HOPS` increased from 4 to **5**. Its bounded beam search retains physically certified consecutive jumps and route continuation.
- `SharedProbeBudget` is shared across ordinary-first and sprint fallback searches: at most **228 combined jump checks**, **2048 stand checks**, beam width 6. This prevents duplicated expensive physics probes.
- Physical test `navigation_v3_phase_4a_five_canopy_hops` requires **five distinct sequential airborne-to-grounded jumps** across six leaf crowns, without falling, building or breaching. A dedicated JUnit test establishes that a five-hop route can be retained; the GameTest does not prove one uninterrupted five-hop commitment in every world.

### Phase 4B: predictive player interception

- `CrossedInterceptChoice` combines visible/recent target observations with `PursuitTargetPredictor`, only selecting a supported, height-compatible stand ahead when pursuit distance, observed velocity and projected lead are credible (at most approximately four cells ahead).
- `CrossedTraversalGoal.tryStartV3Route` considers the bounded intercept as a certified complete route candidate, falling back to the current live target if the forecast is unsafe or weak. `getV3InterceptRouteStarts()` counts actual intercept-route commitments.
- `tickV3Route` reobserves the player and calls `stillMovingTowardIntercept`. Stops, reversals or meaningful course changes invalidate frozen intercepts even if their positions remain within the old three-cell drift bound. Target identity and line-of-sight checks remain important.
- Physical test `navigation_v3_phase_4b_predictive_interception` uses a continuously moving mock player on supported ground; it verifies a committed intercept route and actual pursuit without unsafe falls, building or breach. It does **not** establish optimal capture time against arbitrary player tactics.

### Phase 4C: failed-parkour and route recovery

- `CrossedParkourRecovery` replaces one remembered failed edge with a `LinkedHashMap` cache of at most **six** independent failed launch/landing pairs, each cooling down for **40 ticks**.
- Failure memory is tied to `ParkourTerrainRevision` from a bounded, loaded corridor and landing region. A changed relevant revision invalidates the old rejection early; unloaded chunks are not loaded and terrain is not modified by inspection.
- `CrossedRouteWorldView` exposes a rejected-jump predicate; normal and sprint edge generation filter recent failures before expensive simulation. A failed takeoff resets replay and route, then permits a new safe plan.
- Physical test `navigation_v3_phase_4c_recovery_revised_terrain` seeds a recorded failed edge through the actual goal, alters/restores real landing support, confirms revision-based unblocking, then observes a real jump and safe landing. The failure is seeded by reflection rather than caused by a spontaneous failed jump in that fixture.

## Validation and inspections

**Authoritative stable final run:** `build/phase34-validation-final.log`, invoked with `JAVA_TOOL_OPTIONS=-XX:ActiveProcessorCount=4`, `GRADLE_OPTS=-Xmx1024m`, `gradlew.bat build runGameTest --no-daemon --max-workers=2 --console=plain`.

- **328/328 required Minecraft GameTests passed**, including one required physical batch for each newly completed subphase.
- **558/558 JUnit tests** in **50 suites**, zero failures, errors or skips.
- **BUILD SUCCESSFUL in 4m 7s**; `git diff --check` returned zero.
- Universal Modder: `build/phase34-um-release-check.log`, exit 0, 132 source files, zero failures, one README warning from checking only `src/main`.
- REA static artifact/ZIP inspection: `build/phase34-rea-release-check.log`, exit 0, evidence `ev_1bac02a3caaacd551ddc841b72caa429ead8c6fa80d70a4a732800f9dbb39ff3`. This checks artifact structure, **not** simulated or interactive movement physics.
- An intermediate source-edit/build race caused a temporary JUnit compile failure; it was corrected and superseded by the above stable full green run. The final validated source was not subsequently patched before the JAR was built.

## Installed artifact and rollback

- Built remapped JAR: `build/libs/crossed-nomad-0.1.0.jar`, **842,773 bytes**, SHA-256 **`EDF200D08A04DA1DE8DCB4C24DEE7847938B401A04ACC94C594DAA411E0F20A1`**.
- Verified installed in `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`: **same size and hash**. Exactly **one active `crossed*.jar`** exists in that instance's `mods` folder.
- Preserved Phase 3B rollback: `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-124121433-crossed-nomad-0.1.0.jar`, **831,450 bytes**, SHA-256 **`550D54F0633EE7425B1DAB4FDF7EB8402E90C82A35745A910307A7FC8356B5F0`**.
- At resumption, the correct tested JAR and exact prior-release backup were **already present**. Independent read-only checks confirmed the installed/candidate and backup hashes and singleton mod count; the agent did not re-copy the identical JAR or replace the backup. No user game session was active at inspection. The earlier copy operation's exact execution was not observed by the resumed agent, so this is a verified **current installation receipt**, not a fabricated claim of running that deployment script again.
- Older backups, worlds, other Prism instances, unrelated mods, existing dirty tracked/untracked files, and git history were left intact.

## Limits and recommended live playtests

Automated Minecraft GameTests prove bounded real physics in the specified fixtures, **not** perfect behavior for every topology or moving-player strategy. Five-hop search is intentionally limited; terrain or target changes can interrupt a previously retained route. Very sharp late airborne corrections may fail within vanilla air steering limits. A safe but off-center touchdown can force a replan; interception drops stale or invisible forecasts; failed edges expire after 40 ticks or a relevant terrain change.

In the user's own Prism `crossed` playthrough, check: five connected canopy gaps; diagonal/off-axis sprint takeoffs and late air course corrections; visible straight-running target versus sudden stop/reverse/LOS break; changed or removed landing support while pursuing; and a climb/top-out and construction fallback regression. Observe any persistent edge hesitation, unsafe fall, duplicate jump, unnecessary block placement or server-tick spike. **Phase 5 remains unstarted.**
