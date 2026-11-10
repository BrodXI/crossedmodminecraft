# 64 Named on one player: two collision fast paths (2026-11-03)

## User-visible target and evidence

The user reported noticeably **stuttering Crossed movement rather than client-FPS loss** with 64 manually summoned Named Crossed chasing one Survival player in the Prism `crossed` instance. The real integrated-server log recorded `Can't keep up` at 41, 41 and 114 ticks behind. An earlier four-lane 64/four-player stress is *not* the same test; a later isolated JFR 64/one-player stress measured 15.186 TPS **under profiling**. Diagnosis: `docs/CHASE_64_SINGLE_TARGET_DIAGNOSIS_2026-11-03.md`.

## Actual production changes

1. `Crossed.pushAwayFrom`: for **Named-vs-Named pairs only**, keep the exact first **unsafe terminal-edge separation brake**, then skip world-backed unsafe-edge/one-wide-passage block and chunk scans if **neither** has active terrain-modification work **and** the same-target crowd-yield rule cannot apply. This is provably equivalent to evaluating the original three suppressors, since neither organized terrain nor shared-objective work can suppress without active terrain work, and crowd-yield suppression requires a same UUID target and one yielding member. The fallback still checks live world geometry for any relevant bridge, breach, unsafe edge or yielding pair. When a Named terrain worker is already protected by an organized/shared target rule, return before redundant geometry scans. Hunter, Pack and Scattered pairs retain their preexisting geometry-query sequence; existing regular vanilla separation is unchanged.
2. `CrossedRouteWorldView.safeWalkEdge`: A* expands both directions of some flat cardinal steps. Previously it memoized **directed** edge tests, repeating `getBlockCollisions` for the exact same reverse swept-body rectangle. In the same one-tick world view only, mirror the result for exactly one horizontal cardinal block, same integer stand level, equal finite real standing heights and the original width >= 0.2 sweep guard. No reverse reuse for diagonals, height changes or narrow bodies. The same immutable swept box, physical endpoints and loaded sampled cells are tested in either direction. A new world view at execution time still rechecks changed terrain.

## Regression tests

- JUnit `CrossedTerrainCoordinatorIndexTest.crowdPushPrecheckPreservesAllNecessaryConditionsBeforeTerrainQueries` exhausts combinations of active work, yielding state, target UUID equality and possible world geometry. The test was added first and failed compilation on the missing precheck method (RED); the focused `CrossedTerrainCoordinatorIndexTest` suite then passed after the fix.
- New required Minecraft GameTest `CrossedRouteCollisionGameTests.oppositeLevelCardinalEdgesReuseTheSameCertifiedCollisionCorridor` asserts a valid forward edge incurs one real collision query; the reverse in that same view incurs **zero additional** queries; a fresh world view after a stone obstruction rejects the now-blocked edge. Existing 349 required tests cover walking, diagonal/corners, terrain safety, bridge/crowd right of way, path repair, player movement and melee.
- Fresh `gradlew test` passed **596 JUnit tests / 59 suites / 0 failures or skips**. The **final narrowed source** passed `gradlew build --no-daemon --console=plain --max-workers=2`: **all 350/350 required Minecraft GameTests**, `BUILD SUCCESSFUL in 6m 7s`, and `git diff --check` exited 0. Receipt: `build/dense-64-named-only-build.log`.

An initial all-archetype version of the push fast path passed JUnit, but the first 350-GameTest full run failed one **Hunter** construction pacing fixture: an inter-support gap of 576 ticks missed its strict 580-tick threshold by four. There was no demonstrated terrain safety failure. Instead of weakening the test or retuning Hunter construction outside this task, the optimization was narrowed to **Named-vs-Named pairs only**, precisely the user's workload. The **second complete GameTest/build run passed all 350** including the unchanged Hunter fixture, and is the release gate. The first failed run is retained in `build/dense-64-final-build.log`.

## Paired single-target performance caveat

Tests ran in isolated Fabric/Carpet worlds, not the user's Prism save. Each run had a level-flat `level-seed=424242` world, the same 148-block fully supported runway, one moving fake Survival player, 64 individual manually summoned Named Crossed in the same 8x8 formation, 11 seconds of timed pursuit, and no JFR recording. Both ended with **all 64 present and safely grounded**.

| Measurement | Original Stage 3 source | Both fast paths |
|---|---:|---:|
| Measured ticks / seconds | 226 / 11.23 | 225 / 11.224 |
| Computed TPS | 20.125 | 20.047 |
| Final 100-tick mean MSPT | 19.6 ms | 20.1 ms |
| Final 100-tick P95 MSPT | 48.8 ms | 50.1 ms |
| Final 100-tick P99 MSPT | 188.9 ms | 205.3 ms |

Receipts: `build/stage3-optimized-20261103/run/dense-seeded-pre-benchmark.log`, `summary-seeded-pre.json`, and `build/dense-64-optimized-20261103/run/dense-seeded-post-benchmark.log`, `summary-unprofiled-post.json`. Original and patched source inputs were distinct snapshots; the world and player/mob setup match. **There is no demonstrated whole-server TPS or MSPT improvement in this short, mostly open-terrain stress.** The optimized paths have provably fewer redundant world queries, but the real integrated-server 64-on-one stall has not been shown to be eliminated. Do not report this as a complete performance cure or conceal the neutral comparison.

## Remaining evidence to collect if integrated-server stutter persists

Profile the actual Prism workload or an isolated organic village/forest layout with 64 Named on one target for a longer warmed chase. Instrument fresh-vanilla-path admissions, repeated invalidations when the same player changes blocks, V3 A* attempt timing, pairwise crowd push calls and the actual BlockCollisionSpliterator costs. Avoid globally lowering AI frequency or suspending path safety purely to obtain a prettier FPS/TPS number. Individually summoned Named mobs do not automatically form real led crews, a relevant behavior/performance distinction.

## Guarded Prism deployment

The final remapped artifact `build/libs/crossed-nomad-0.1.0.jar` has SHA256 **`35DA1E85C8BA6329CA36FF5320F5DC3EB3A04B67BFE9E97D79BAA8CBCCE8D381`**. The Prism instance `crossed` was not running a Java Minecraft game process. The previous active Stage 3 JAR SHA256 **`AA6BA3C55E4C89BAD07D9AC534C6F9D287FB2BD8415D698085BD78429A422E99`** was backed up to `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261103-192624302-crossed-nomad-0.1.0.jar`; the backup hash was verified equal before replacement. The new JAR was installed at `...\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`; the installed SHA256 matches the final remapped artifact; **one active Crossed JAR** remains. Original worlds, prior backups, unrelated dirty work and Git history were preserved.
