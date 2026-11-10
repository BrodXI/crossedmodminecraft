# Navigation V3 Phase 3A: Custom Ground Locomotion (deployed)

Release: 2026-10-11 02:06 EDT, Fabric Minecraft 1.21.1, existing Prism Launcher instance `crossed`. This is **Phase 3A only**, a separately playable slice of the agreed 5-phase/14-sub-phase roadmap. Do **not** begin Phase 3B (precision takeoff/run-up/momentum), 3C (air control/landings/transitions), or Phase 4 before user feedback and authorization.

## Scope and implementation

- New `CrossedGroundMoveControl` attaches only to the `NAMED_CREW` archetype and delegates uncertified movement to Minecraft's existing `MoveControl` rather than creating a second MOVE goal. `CrossedTraversalGoal` remains the sole purposeful MOVE goal owner.
- New pure `CrossedGroundPace` introduces bounded acceleration/deceleration, heading-sensitive braking, maximum 75-degree custom heading steps, and up to 8% extra commanded pace only on an independently certified broad ground corridor during sprinting-player pursuit. The policy changes the requested movement speed, **not** entity velocity/teleportation; Minecraft collisions, gravity and normal step/jump logic remain authoritative.
- Custom ground shaping requires genuine grounded `PURSUIT`, a live player, a compatible owned complete vanilla route or exclusively ground V3 edges, and a nearby supported, loaded, full-height level corridor. Active parkour, climbs, construction/breach, water, knockback/injury and other archetypes stay on established controls.
- Previously discovered pace regression: braking at every short streamed vanilla waypoint slowed straight stone and leaf-canopy sprint pursuit. Fixed by braking at very short waypoints only when heading truly changes. A separate repeated slab/partial-height runway regression was addressed by conservatively checking eight blocks ahead and falling back to unfiltered vanilla control where floor height/support is not reliably full/level.

## Verification evidence

- `build/phase3a-validation-1.log`: initial 323-case full run exposed straight stone and supported canopy pace regression.
- `build/phase3a-validation-2.log`: straight stone/canopy now passed; repeating partial-block/slab pace still failed.
- `build/phase3a-validation-3.log`: 01:33 EDT aborted/incomplete without test summary during compaction/restart; not counted as evidence of success.
- `build/phase3a-validation-resume.log`: **BUILD SUCCESSFUL in 4m 27s** at 01:41 EDT; **323 required Minecraft GameTests completed**. It includes the new required `navigation_v3_phase_3a_ground_locomotion` certified ground controller physical-activation case and existing no-unnecessary-jumps/sprint pace regressions. No `failed at` or failed-test summary.
- Final JUnit XML: **545 tests in 47 suites**, zero failures, errors or skipped tests. `git diff --check` exit 0.
- Universal Modder 0.2.0: `um publish check src/main --game 'Minecraft Java 1.21.1 Fabric'` reported **129 source files, zero failures, one subtree README warning**.
- REA `inspect-artifact` verified exact candidate JAR ZIP integrity and SHA (evidence `ev_ae0f01b533457deaf3f82f2d9a56097bf9b4dda869728677653e8b0566fcc821`). Archive inventory is **not** a measured live player chase benchmark.

## Deployment / rollback

- Built and installed **remapped** `build/libs/crossed-nomad-0.1.0.jar`, **831,529 bytes**, SHA-256 `A4EC1F09AB8B97EFC33D249893408604FBDDC249F2D0C16213754F5AC3B1D810`.
- Installed file: `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`.
- Previous installed/audited Phase 1/2 JAR SHA-256 `5886F885D9C99D6462C9FA65536FC7E8E730F8F3A736F24294567C64868541CE` was first copied and verified to `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-020621880-crossed-nomad-0.1.0.jar`.
- Guarded deployment checked candidate/active hashes, exactly one expected Crossed JAR and no running Minecraft/unrecognized Java process (existing `dev.rnett.gradle.mcp.Application` helper Java processes were not touched). After copying, verified installed hash equals candidate hash, active Crossed JAR count **1**.
- Existing Prism instance, saved worlds, older backups, unrelated dirty/untracked source (including the malformed untracked folder), git history and user changes were preserved. No source clean/stash/reset/commit/push.

## Manual playtest next

Run existing Prism `crossed` instance. With a **Named Crew** Crossed chasing a moving/sprinting player, test (1) long straight level wide stone ground, (2) a corner around a building followed by a hard direction change, (3) broad fully supported tree/canopy platforms, and (4) mixed slab steps plus an ordinary gap jump to ensure established controllers remain usable. Report whether motion feels faster, stalls, slides, jumps needlessly, loses ground or clips. A tagged actor (`crossed_nomad.terrain_debug`) and first wrong-transition logs are useful when chasing a repeatable issue.

Known limitations: speed shaping is conservative and may deliberately not activate near slabs, thin/edge terrain or close unsupported endpoints; it is **not** 3B precision launch momentum or 3C continuous air control. The complete automated suite has passed, but perceived responsiveness in the player's own world is still unmeasured. **Stop here for user playtesting before doing more V3 development.**
