# Named Crew pursuit: Carpet route and terrain-action tests (2026-11-05)

## Scope and safeguards

Measured real physical movement of Named Crew Crossed chasing Carpet fake Survival players in isolated Fabric 1.21.1 server worlds. Crossed were never teleported to count a jump, catch, or breach. Trials covered open ground, detours, sealed wood, unsupported canopy, and target movement/reversal/removal. A proximity observation through an opaque wall is **not** counted as a physical attack; block mutations, line-of-sight opportunities, and route traces are separate evidence.

The working tree contains extensive unrelated preexisting uncommitted work. The live trial used a separate snapshot under `build/pursuit-optimization-live-20261105` with Carpet 1.4.147 and Mobius Automata; the isolated server uses localhost RCON and disposable worlds. Neither the Prism player world nor active Prism JAR was used for these live tests.

## Baseline pursuit matrix

Script: `build/carpet-parkour-deep-20261105/run/pursuit_matrix.py`. Evidence: `build/carpet-parkour-deep-20261105/run/matrix-evidence/` and `matrix-evidence/route-quality-metrics.json`.

| Actors and surface | Reached within 3 blocks at least once | Notes |
|---|---|---|
| 1 Named / 1 player, ground | Yes | Acquired and pursued |
| 1 Named / 1 player, tree | Yes | Crossed three gaps |
| 1 Named / 3 players, ground | No | Initial hidden moving-player admission failure |
| 1 Named / 3 players, tree | Yes | Followed remaining player after primary removal |
| 16 Named / 1 player, ground | 16/16 | Sampled proximity, not attack |
| 16 Named / 1 player, tree | 16/16 | Sampled proximity |
| 16 Named / 3 players, ground | 12/16 | Four never approached |
| 16 Named / 3 players, tree | 16/16 | Sampled proximity |
| 64 Named / 1 player, ground | 38/64 | Dense crowd |
| 64 Named / 1 player, tree | 51/64, 12 fell | Severe canopy-edge collisions |
| 64 Named / 3 players, ground | 39/64 | Dense crowd |
| 64 Named / 3 players, tree | 48/64, 16 fell | Severe canopy-edge collisions |
| 64 Named / 3 players, tree, collisions `never` | 64/64, no falls | Diagnostic control only, **not** production policy |

Baseline case counts are individual trials, not statistically estimated rates. The scripts record trajectories, approximate route length, minimum target distance, approach time, survival/falls, target removal/reacquisition, observed TPS, and rolling MSPT. The player's path involves reversals and stops, not only a static target.

## Implemented first-stage changes

1. Nearby hidden **sprinting and non-sneaking** players can be heard by Named within the existing capped 40-block notice envelope. Visible targets still win; quiet hidden targets keep the natural-path admission rule. Ground 1-Named/3-player retest recovered physical pursuit and reacquisition.
2. During committed airborne parkour, Named-vs-Named push is suppressed for the physical jump interval. Ground and non-Named collision behavior remains.
3. Grounded Named pairs also suppress separation when the projected outward foot cell is unsupported/hazardous, preserving normal collision on supported interior terrain.

The first three changes passed 351/351 required GameTests and 602/602 JUnit in the earlier `build/pursuit-optimization-full-build.log`. Carpet edge-guard retests recorded 64/64 surviving the normal-collision canopy run against one player, and 64/64 surviving against three players; the initial airborne-only patch had still lost four in the 64/1 case. This test supports the targeted edge-guard fix, not disabling all collisions.

## False parkour edge through a solid wall

In the first fresh sealed-cage test, the Crossed repeatedly chose V3 `CUSTOM_ASTAR actions=[JUMP] eta=6.0` through an intact, four-block-high oak wall, about every 11 ticks. A 55-second test never breached or entered the cage. The final rolling P95 MSPT was 36.9 ms. The mob was 1.8 blocks from the player **through the wall**, not in melee reach.

`CrossedRouteWorldView.jumpIntermediateHeadroom` now rejects any candidate jump whose intermediate line cell has solid head-height collision before expensive physics prediction. A required GameTest checks rejection of a tall wall and preservation of genuinely open unsupported-gap eligibility. The first build with this test passed the wall test but had a separate narrow iron-door GameTest failure; see validation notes.

## Terrain-action selection: root cause and repair

With impossible V3 jumps rejected, the same sealed cage still failed to mine. Isolated `crossed_nomad.terrain_debug` observations proved the target stayed assigned, vanilla probing changed from `USABLE` to `FAILED`, escalation was `true`, world modification allowed, the mob's break tier was `STRONG`, and both exact planner attempts returned `null`.

Planner diagnostics showed each ordinary search exhausting **768/768 expanded nodes**, exploring unrelated virtual construction branches while never reaching a complete, verified two-block opening. The original precise target cell was also unsuitable as a planner endpoint because a player occupies that cell.

The targeted repair:

- For player-pursuit terrain actions only, accept a **one-block cardinal melee approach endpoint** in the exact terrain planner; the actual attack still separately requires fresh reach and line-of-sight. This is not a license for through-wall attacks.
- When an exact mutation search is explicitly authorized and the objective is within three horizontal blocks and one vertical level, attempt a small **break-only, same-level** search before the broad mixed planner. Limit: at most 192 expanded nodes, four breaks, twelve actions, and a goal-relative maximum four-block horizontal radius. No new permission bypass, partial-plan excavation, speculative break, world-change shortcut, or cancellation of required fresh failure evidence.
- Return the focused result only if the existing planner certifies a **complete** route to the approach stand and its actions include `BREAK`. Otherwise the normal planner proceeds unchanged.

In the snapshot diagnostic run, the focused pass returned a complete **29-expanded-node** `BREAK` (oak upper block), `BREAK` (oak lower block), `MOVE` plan. Its execution physically mined the east wall. The player then escaped east through the opening, and the mob resumed an extended ground chase. The world/block-state evidence was verified independently of the entity's momentary Euclidean distance.

## Reliable terrain scenarios

Evidence: `build/pursuit-optimization-live-20261105/run/`.

| Scenario | Measured result | Interpretation |
|---|---|---|
| Ground detour, corrected 30-block hearing start | First within 3 blocks 8.834 s; physical traveled path 50.393 blocks; observed 20.398 TPS; zero wall edits | A safe, complete walking detour is valid; does not establish universal fastest route |
| Seven-cell unsupported canopy gap | First within 3 blocks 10.832 s; five cobblestone cells actually placed; far bank reached; no fall; observed 19.987 TPS | Genuine physical partial bridging, not teleportation |
| Four-high sealed oak cage, wall-classification fix only | 55 s; no mining; 122 `NO_ROUTE` parkour searches; 19.993 TPS; rolling P95 12.6 ms | Failure that motivated focused exact breach |
| Same cage, focused planner | 48.028 s observation; **two east-wall oak cells missing at y=-59,-60**; breach aperture open; player escaped; Crossed followed to x≈1949 versus player x≈1953; 20.405 observed TPS, final rolling P95 2.7 ms, P99 10.7 ms | Physical wall removal and renewed pursuit demonstrated; mob itself did not enter the cage because the moving player escaped |

**Measurement correction:** The first `terrain_verified.py` measured only the *west* wall at x1807 (`front_wall_planks_missing`). The mob's selected entry was on the *east* wall at x1813. The script now separately measures `east_wall_planks_missing` and both cells of the actual east breach aperture; `front_wall_planks_missing=0` is not a valid no-breach verdict for an east-side approach.

## Validation, limitations, and release

- The first current-state full build after wall classification: 602/602 JUnit; 351/352 GameTests; one failure in `CrossedNavigationReliabilityGameTests.crossedReacquiresSafeWalkWhenIronDoorOpensInNarrowPassage` where the mob left the expected corridor near its un-walled western end. **No release was made from that build.**
- A new required `Phase5GameTests.nearbyPlayerBehindFourHighOakWallGetsCompleteTwoBlockBreach` asserts the genuine supported two-block plan, precise action sources, full goal reach, and read-only planning. The broader build and final release checks must use the newest source, not the earlier 351/351 result.
- A 353-GameTest candidate run confirmed the new breach regression passed but repeated the exact same iron-door corridor failure at local `(1.439915, 2.0, 6.543909)` with 352/353 required tests passing. The test originally built side walls for x=2..27 while its support floor also extended west to x=1, allowing the mob to move around an unclosed western end and enter a space where the corridor-interior z-margin assertion was inapplicable. The corrected **fixture**, not the AI or its pass condition, encloses the west end at x=1 with bedrock. A fresh complete build must verify this strengthened geometry rather than treating the repeated failure as random.
- **Final source build passed:** `build/pursuit-optimization-final-candidate-build.log` recorded **353/353 required Minecraft GameTests** in 3.302 min and `BUILD SUCCESSFUL in 4m27s` on the complete final source after the fixture closure. JUnit XML: **602/602** across 60 suites, 0 failures, 0 errors, 0 skipped. `git diff --check` passed. Both new required wall and nearby two-block-breach cases and the unchanged iron-door safety assertion passed.

## Fresh post-fix 64-Named Carpet regression matrix

Source-identical post-breach dev server, 2026-11-05. Script: `build/pursuit-optimization-live-20261105/run/final_matrix_retest.py`. Per-entity trajectory, target removal and positional evidence: `run/final-pursuit-evidence-20261105/C10.json`, `C12.json`, `C09.json`, `C03.json` and `summary.json`. All four tests used ordinary entity collisions (no global collision disable).

| Scenario | Within 3 blocks at least once | Surviving | Observed TPS | Final rolling MSPT mean/P95/P99 |
|---|---:|---:|---:|---|
| 64 Named -> 1 running/reversing player, trees | 61/64 | 63/64, one fell | 19.624 | 6.9/14.0/27.6 ms |
| 64 Named -> 3 players, trees, primary target removed | 62/64 | 64/64, no falls | 19.970 | 5.1/9.9/16.8 ms |
| 64 Named -> 1 player, ground | 63/64 | 64/64, no falls | 19.988 | 4.6/9.0/10.8 ms |
| 1 Named -> 3 players, ground, primary removed | 1/1 | 1/1 | 20.047 | 2.3/3.3/5.2 ms |

**One actual canopy fall is not hidden:** C10 actor 42 ran toward the player at `z=64.92` on a leaf platform whose support begins at `z=65`. Fake-player correction was performed at t=10.514s **after the target had left support**. Actor was already moving outwards to `z=64.603`, then fell at t=10.903s at `(844.137,74.890,64.345)`, ending at lower Y while the support starts at z=65. This is a genuine unsupported-side-edge pursuit failure, not a failed gap jump or a statistically demonstrated collision regression. The original harness intentionally corrected the *target* only outside z<65.2, which was too late to keep the pursuit inside the supported lane. A new one-case controlled retest keeps the **fake player** two blocks inside canopy edge; Crossed are still never teleported. See `run/final_canopy_safe_target_retest.py` and `run/final-canopy-safe-target-evidence-20261105/` for that control. Continue to treat unsupported-edge target following as a real potential gameplay limitation, even if a controlled anchored-target A/B trial passes.

**Interpretation:** The 64-Named ground and three-player tree cases are around 20 observed TPS with low final MSPT. These short single-case runs do not establish integrated-server performance, a stable speedup against old code, or guaranteed 64/64 catches. The counts are proximity, not actual kills, and rolling percentiles represent the final 100 ticks, not whole-trial peaks.

### Supported-target control of the one canopy fall

The subsequent fresh-world one-player canopy control (`run/final_canopy_safe_target_retest.py`) kept the **Carpet fake player**, not the Crossed, inside a supported leaf-platform lane, using an earlier lateral correction threshold at `z` outside `[-8.5, +8.5]` relative to the lane center as well as the existing safe x-range bounds. The one correction actually triggered on the x boundary as the reversing player reached approximately x=828.97; it was recentered at x=847.5. The 64 mobs received no teleports and retained ordinary Named collisions. Evidence: `run/final-canopy-safe-target-evidence-20261105/C10.json`, `summary.json`, and `run/final-canopy-safe-console.log`.

**Result:** All **64/64** Named survived, all **64/64** physically passed the final canopy gap, all **64/64** were sampled within three blocks of the moving player, and there were **zero falls**. The 16.068-second run observed 340 elapsed server ticks (21.16 elapsed ticks/sec, reflecting catch-up or timing variance, not a claim that Minecraft's actual target tick rate exceeds 20). Final 100-tick MSPT: **mean 4.9 ms, P95 9.6 ms, P99 39.4 ms**. One target correction occurred; the fake player was re-centered and the mobs were not. This isolates supported-canopy dense pursuit from the earlier scenario where the fake player ran off the leaf edge. It does **not** resolve all possible unsupported-cliff/target-following behavior or establish a deterministic all-world survival guarantee.

## Deployment record

After full build `BUILD SUCCESSFUL`, 353/353 required GameTests, 602/602 JUnit, and final live Carpet controls, the remapped `build/libs/crossed-nomad-0.1.0.jar` (896,322 bytes) was installed to Prism instance `crossed/minecraft/mods/crossed-nomad-0.1.0.jar` on 2026-11-05. Before installation the target Minecraft client was not running and test RCON ports 25672/25673 were closed. Exactly one active Crossed Nomad JAR was present before and after.

- Previous active SHA256: `CBBC367D4D634E2CD8C98F480D9D14991381FEB6EB23E45CB0BEC603AC3E0825`.
- Verified backup: `crossed/crossed-nomad-backups/20261105-161650932-crossed-nomad-0.1.0.jar` (hash matches old active SHA256).
- New remapped candidate **and installed** SHA256: `26C978CB533F3AFA32A0EBD852E6B8CF12B32F47A0566CDEC67CB64475955DAF`.
- Active mod count after install: **one**. Existing worlds, other mods, backups, unrelated working-tree modifications, and Git history were not modified. No commit or push.

**Outstanding acceptance:** In normal gameplay, reproduce moving players near actual cliff/canopy edges (the full 64-player matrix did record a genuine side fall), and obtain a sustained paired 64-Named/one-Survival-player server-thread profile on the user's normal modded setup. Short controlled Carpet runs do not prove a universal fastest route, seconds-to-catch guarantee, or whole-server CPU improvement.
- No claim of mathematically optimal multi-modal routing or universal catch time. Mining windup is real and took several seconds per doorway. Short 20-TPS trials do not establish 64-on-one sustained low overhead or absence of tail spikes; independent long-duration crowded profiling remains appropriate.
- Tests with Carpet fake players use an isolated dev classpath, **not** the remapped Prism JAR. Preserve the currently installed user JAR until the newest full required GameTests and a clean Gradle build pass; then back it up and verify installed SHA256 matches the successful candidate.

## 20:29 EST follow-up: unsupported player-side rim, target-loss safety, 64-Named profiling and release

**This later release supersedes the 353-GameTest installed hash above.** The previously deployed physics fence canceled unsupported ground `MOVE_TO` and final `MovementType.SELF` travel, but a longer 64-Named / one fake Survival player natural-gravity canopy test exposed a genuine transition: **3 mob falls, 61/64 surviving**. A near-lip forward-player probe alone passed a 356/356 GameTest and 602/602 JUnit full build but the natural-gravity retest still lost **4/64**. No JAR was deployed from either candidate. A fully unrestricted ground-edge fence then failed seven existing movement/roof/pillar/warning/terrain GameTests and was rejected, not installed.

In a diagnostic-only isolated source copy, a `[RimStep]` trace logged 6,495 actual `Crossed.move` calls as a fake player ran/fell beyond the side rim. The first unchecked grounded edge departure occurred after the Crossed switched from `PURSUIT` to `SEARCH` / `STRUCTURE_SEARCH`: between tick 160 and 170 its direct target became **null**; at tick 169 a targetless SEARCH Crossed was still grounded at `z=12.144` past canopy support `z<=11`, `guard=false`. The diagnostic logger was **not** added to the production source or deployed artifact.

The final narrowly scoped change in `CrossedGroundMoveControl.isUnsupportedPursuitStep` retains the active-player unsafe-edge check **and** applies the same physical fence when the Named has `hasActiveLastKnownTargetSearch()` after direct target loss. Unrelated targetless village warnings, generic investigations, and exploration stay out of this check. Existing `isCommittedPhysicalEdgeTransition` and `isTerrainServiceSteering` exemptions preserve physically certified parkour, climbing, bridge, pillar, breach and opening executors. `Crossed.move` checks the actual `MovementType.SELF` displacement, including accumulated crowd movement; gravity/Y continues untouched. Required GameTests added: near-lip still-supported player, targetless remembered-player search, and earlier same-height plus crowded unsupported-rim tests.

**Latest full main-repo validation:**

- `build/pursuit-player-memory-only-full-20261105.log`: `BUILD SUCCESSFUL in 5m 49s`, **357/357 required Minecraft GameTests**, including the new targetless search and earlier bridge/pillar/roof/village warning regressions.
- **602/602 JUnit**, 60 suites, zero failures/errors/skips; `git diff --check` clean.
- Isolated source copied only after SHA256 verification from the main repo. Temporary diagnostics were removed; all isolated main Java source hashes matched the main repo before final physical replay.

**Fresh physically moving Carpet 1.21.1 acceptance, 64 manually summoned Named, `maxEntityCramming=0`, ordinary crowd collisions, no Crossed teleports/velocity edits:**

| Case | Observed physical outcome | Server tick evidence |
|---|---|---|
| Natural gravity, fake player walks/is pushed off canopy (15.217 seconds) | **64/64 alive, zero falls**, fake player's Y eventually `-60`; all Named remain on crown | t8.54 rolling mean **46.6 MSPT**, P95 **122.7 ms** during falling-target transition |
| Natural gravity, sustained **40.288 seconds**, 766 ticks | **64/64 alive, zero falls**, player beyond rim; no mob crossed unsupported-side threshold | t8.305 rolling mean **58.9 MSPT**, P95 **206.9 ms**, can't-keep-up warning; t15–35 rolling means **8.5, 7.8, 7.1, 6.6, 6.8 MSPT**; final t35 P95 **17.5 ms** |
| Moving same-height, zero-gravity player, **46.049 seconds**, 934 ticks | **64/64 alive, zero falls**; fake player sprinted to `z=18.065`, canopy ends at `z=11` | Final t40 rolling mean **13.7 MSPT**, P95 **66.7 ms**; game reported running normally, though tail spikes remain |

Exact result JSON and logs: `build/pursuit-optimization-live-20261105/run/falling-rim-evidence-20261105-targetless/result.json`, `falling-rim-evidence-20261105-sustained/result.json`, `moving-rim-evidence-20261105-final/result.json`; corresponding `*-console.log` and `*-server.log` in `run/`. Original failing trials and broad-guard regression build logs remain preserved rather than deleted.

**Method profile, not an optimization proof:** The final sustained run's JFR is `falling-rim-evidence-20261105-sustained/memory-falling-64-profile.jfr`, JSON export `jfr-samples.json`. **455 execution samples**, 445 on server thread during approximately 20 seconds; inclusive methods `PathContext.getNodeType` 141, Fabric `LandPathNodeTypesRegistry.getPathNodeType` 136, `PathNodeNavigator.findPathToAny` 97; `java.util.IdentityHashMap.get` 120 exclusive samples. Vanilla/Fabric path-node lookups and expensive unreachable-target path searches dominate the burst, **not the new edge-brake predicate**. The severe falling-target startup phase still risks temporary TPS loss; steady later windows recovered below 9 average MSPT. No broad caching or speculative path-skipping was added: it could violate fresh failure, changed terrain, path ownership and route reacquisition contracts. A paired representative production-world profile and targeted route-admission optimization remain worthwhile future work. These are controlled single trials, not a statistical survival guarantee.

**Verified Prism release at 20:29 EST:** Main remapped `build/libs/crossed-nomad-0.1.0.jar`, **897,211 bytes**, SHA256 `06ADC4FF2B5DFD386E6DA873718D5B662D8B14EE83DC6E79FA051C01A105D5DA`. Installed at `PrismLauncher/instances/crossed/minecraft/mods/crossed-nomad-0.1.0.jar`, installed hash exactly matched. The previously active 896,322-byte JAR SHA256 `26C978CB533F3AFA32A0EBD852E6B8CF12B32F47A0566CDEC67CB64475955DAF` was backed up and hash-verified at `PrismLauncher/instances/crossed/crossed-nomad-backups/20261105-202942529-crossed-nomad-0.1.0.jar`. **Exactly one active Crossed Nomad JAR** afterward. Client not running and isolated server ports closed at deployment; existing Prism worlds, settings, other mods, old backups, dirty Git work, and history untouched. No commit/push.
