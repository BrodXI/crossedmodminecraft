# Navigation V3 Phase 3B: Precision Takeoff and Momentum (deployed)

Release: 2026-10-11 11:57 EDT, Minecraft Java 1.21.1 / Fabric, existing Prism Launcher instance `crossed`.

## Scope and engine evidence

The user explicitly authorized continuing Phase 3 after the separate Phase 3A release. This release implements the next isolated playable increment, **3B only**, for Named Crew parkour. Do not begin 3C air control/landings/transitions, Phase 4 or another movement change without fresh user feedback/authorization.

- Read installed Universal Modder `mod-any-game` workflow and inspected Crossed's current live motion/predictor path. Read-only review of actual local mapped Minecraft 1.21.1/Yarn code identified the relevant engine order: `LivingEntity.jump` preserves incoming horizontal X/Z motion, writes vertical jump speed, and adds exactly one 0.2 sprint impulse along body yaw; `MoveControl.tick` turns toward `MOVE_TO` at most 90 degrees per tick before the movement/jump controller applies the vanilla jump. The movement model already captured grounded friction, drag and collision semantics.
- Existing `CrossedMotionModel.selectTakeoff` already prefers authentic incoming X/Z momentum **only after** the collision-aware simulated trajectory reaches the committed landing without a takeoff head bump. A proven directed assisted takeoff remains the fallback. Existing sprint seed offsets vanilla's +0.2 impulse instead of double-applying it. These protections are retained, not reimplemented or weakened.
- **Corrected a bounded-turn mismatch:** `CrossedTraversalGoal.tryParkourTakeoff` previously gated only normal takeoffs when the body was more than one vanilla 90-degree turn from its landing. Sprint takeoff bypassed that gate and `steerParkourReplay` directly snapped the body's yaw to ideal sprint heading before jumping. Now both normal and sprint takeoffs honor the vanilla bounded yaw gate: an extreme off-angle approach holds its supported grounded position, lets `MoveControl` turn normally, then launches with a single vanilla sprint impulse. No instant forced sprint yaw, teleport, flight, added MOVE owner, or artificial jump velocity.
- The Phase 3A `CrossedGroundMoveControl` still delegates during parkour/replay, preserving the original `CrossedTraversalGoal` as the sole purposeful MOVE owner. Other archetypes, climbing, run-up support and clearance checks, touchdown logic, construction/breach, water and unsafe-terrain fallbacks remain on their existing mechanisms.

## Automated regression and final verification

- Added required in-world batch `navigation_v3_phase_3b_sprint_takeoff_alignment`: run across a supported four-by-two sprint canopy gap, disturb the Named Crew heading by 180 degrees near its actual edge, require a grounded alignment tick rather than an instantaneous heading snap, then observe real airborne pursuit, physical touchdown, sprint-attribute cleanup and original motion-fidelity assertions.
- Reconciled the existing sprint physical-fidelity oracle: it now captures the pre-takeoff velocity and compares the real jump to the **same `selectTakeoff` momentum-or-fallback prediction chosen by the executor**, rather than assuming assisted fallback on every sprint jump. The existing <=0.25-block X/Z, <=0.05-block Y and <=1-tick touchdown tolerances were **not relaxed**.
- First full `build runGameTest` validation `build/phase3b-validation-1.log` passed 324 required GameTests and `BUILD SUCCESSFUL`. After removing the direct sprint yaw assignment and reconciling the oracle, final `build/phase3b-validation-final.log` passed **324/324 required Minecraft GameTests**, `BUILD SUCCESSFUL in 3m 31s`, plus **545/545 JUnit tests in 47 suites, 0 failures, 0 errors, 0 skipped**. `git diff --check` returned zero.
- Universal Modder 0.2.0 `um publish check src/main --game 'Minecraft Java 1.21.1 Fabric'`: 129 files, zero failures, one warning about missing README in the isolated `src/main` subtree. This is a packaging check, not a physics test.
- REA `inspect-artifact` inventoried the exact remapped built JAR as a ZIP, with no integrity contradictions: evidence `ev_f5a5d826ccf9c20d91090a62de37801fef38152a0bf2f582a42496fb420bbdea`; SHA-256 `550D54F0633EE7425B1DAB4FDF7EB8402E90C82A35745A910307A7FC8356B5F0`, graph 331 nodes / 334 occurrences / 333 edges. REA inventory is **not** in-game benchmark evidence.

## Deployment and rollback

- Tested remapped source JAR: `build/libs/crossed-nomad-0.1.0.jar`, **831,450 bytes**, SHA-256 `550D54F0633EE7425B1DAB4FDF7EB8402E90C82A35745A910307A7FC8356B5F0`.
- Installed JAR: `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`. Post-copy installed SHA matched the built candidate; **exactly one active Crossed JAR**.
- Known-good previous 3A JAR SHA-256 `A4EC1F09AB8B97EFC33D249893408604FBDDC249F2D0C16213754F5AC3B1D810` was backed up and SHA-verified **before** replacing the installed copy at `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-115746578-crossed-nomad-0.1.0.jar`. The deployment refused unknown Minecraft/Java processes and contained a rollback on any failed post-copy check. No other backup, saved world, config, source file, untracked changes, or git history was removed/reset.

## Manual acceptance and limits

Start the existing Prism `crossed` instance and compare Named Crew on: (1) a four-by-two supported sprint gap from a diagonal approach, (2) abrupt final-edge turn/corner before a sprint jump, (3) sideways canopy takeoff and low overhead branches, and (4) an ordinary jump plus slab run-up to confirm legacy fallback. Watch for unnatural instant yaw, stoppage at an edge, missed touchdown, or sprint state leaking after a landing. Optional `crossed_nomad.terrain_debug` logs help locate the first wrong transition.

This is a conservative Phase 3B takeoff alignment/physics-fidelity change using the **already existing** momentum selection and real Minecraft physics. Its safety gate can temporarily halt at extreme off-angle takeoffs and the assisted fallback may still replace unsafe momentum. The full automated suite passed; subjective chase responsiveness in the user's own world has **not** been observed. Stop for the user's playtest before Phase 3C.
