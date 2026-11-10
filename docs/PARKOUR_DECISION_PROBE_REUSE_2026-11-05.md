# Parkour planning: single-decision evidence reuse (2026-11-05)

## Scope

The existing Named Crossed multi-hop autonomous parkour planner already explores up to five physical hops. This change improves the **cost and completeness of a single bounded route decision**, especially when the ordinary-first planner also checks a sprint-capable elevated route. It does not extend jump reach, change movement physics, permit teleportation or weaken corridor safety.

## Implementation

- `AutonomousParkourPlanner.SharedProbeBudget` now shares *results* as well as limits between its synchronous ordinary and sprint searches: safe/unsafe stand cells, verified/rejected jump corridors, and the root's actor-pose-sensitive first-hop preflight. First-hop preflight keys include the actual root stand as well as launch and landing.
- The same one-decision object reuses each stand's bounded, walkable crown area and its certified takeoff edges. Since this planner uses the same launch/target and `View` in the ordinary and sprint phases, the results are identical; the fallback still discovers new sprint-reach jump candidates.
- A node now builds the one-block three-dimensional exclusion neighborhood of already-visited crown cells once. Candidate landings are checked against this precomputed set rather than scanning 27 adjacent positions for every hypothesis. The neighborhood remains the same Chebyshev-one exclusion including vertical adjacency.
- `Route.standChecks` and `Route.jumpChecks` report unique world-backed planner checks across both ordinary and sprint phases instead of displaying only the second phase's incremental costs.

All caches are local to one `planRoute`/`planRouteOrdinaryFirst` invocation. They are not shared between Crossed or ticks. The traversal owner still verifies current physics and world geometry when committing each actual jump. The distinct-player-location, terrain-change, run-up, safety and route-retention rules remain as before.

## Regressions and validation

- Added `AutonomousParkourPlannerTest.ordinaryAndSprintPassesDoNotRepeatWorldBackedParkourProbes`: asserts that ordinary/sprint planning still chooses the elevated continuation and does not duplicate the world-backed stand, jump, preflight or crown-run-up checks. This test failed at the duplicate jump-corridor assertion before the cache fix (RED) and passed after the change.
- Added `AutonomousParkourPlannerTest.visitedCrownExclusionMatchesTheOriginalThreeDimensionalOneCellRule`: checks all relative positions inside a 5x5x5 cube surrounding a signed-coordinate stand; exactly 27 positions must be excluded.
- Full `gradlew.bat build --no-daemon --console=plain --max-workers=2` completed successfully in 2m 41s: **350/350 required Minecraft GameTests** and **600/600 JUnit tests in 59 suites**, 0 failures, 0 errors, 0 skips. `git diff --check` exited 0.

**Scope of performance evidence:** The regressions prove redundant planner world calls are removed and the 27-cell loop test proves equivalent candidate exclusion. No paired 64-Named real-world MSPT/TPS/CPU benchmark or human canopy pursuit video was collected for this change. Do not claim this resolves prior 64-on-one-player server stutter, which can also be dominated by fresh vanilla paths, crowd collisions and target-drift replanning.

## Prism deployment

After the full validation, no Minecraft client/server Java process was running (the remaining Java process was the Gradle MCP service). The remapped `build/libs/crossed-nomad-0.1.0.jar` was 893,813 bytes, SHA-256 `CBBC367D4D634E2CD8C98F480D9D14991381FEB6EB23E45CB0BEC603AC3E0825`. The old active JAR SHA-256 `35DA1E85C8BA6329CA36FF5320F5DC3EB3A04B67BFE9E97D79BAA8CBCCE8D381` was copied and verified at `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261105-083658331-crossed-nomad-0.1.0.jar` before replacement. The new Prism `crossed/minecraft/mods/crossed-nomad-0.1.0.jar` SHA-256 matches the build, with exactly one active Crossed JAR. User worlds, other mods, Git history and prior backups were not modified.

## Useful in-game checks

1. On an irregular canopy, run laterally then jump across two or more trees and check whether Named keeps the route without an unnecessary descent.
2. Try a four-cell sprint-reach gap after a supported run-up, and verify that a shorter safe ordinary route still wins when appropriate.
3. Add or remove a block before a planned takeoff: the next live commit must recheck geometry and abort/replan if unsafe.
4. With multiple Named pursuing one player in dense terrain, compare server-thread spark samples before drawing conclusions about end-to-end lag.
