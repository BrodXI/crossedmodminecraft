# Stage 4 end-to-end regression and acceptance — 2026-11-03

## Scope and baseline

Acceptance of the existing Crossed Nomad Fabric 1.21.1 navigation/pursuit release against pathfinding, target detection, combat, visible animations, threat audio, multiplayer-style movement, compatibility and the user's goals of better, more efficient, reliable, responsive and more terrifying pursuit. This is an evidence review and runtime/test pass, **not a new gameplay redesign**. The Stage 2 remapped baseline and installed Prism artifact both have SHA-256 87FDB2DB28C8FF3CF71BE58F1AAD98E8931F3B235C83128053369EA6C68300D7. Source code was not changed in Stage 4.

The original working tree already had extensive modified and untracked development work; it was preserved. No commit, push, reset, stash, clean or JAR replacement was performed.

## Real Prism client exercise

- Launched the existing Prism instance named crossed with Minecraft 1.21.1/Fabric and 97 client mods. Created a separate Creative world named Crossed Stage4 Acceptance 2026-1 to avoid modifying the prior user world.
- In this actual running client, issued a successful summon command for a Named Crew Crossed, switched the player to Survival, observed the mob and equipped sword/raised melee pose, and received two real death events after it detected and attacked the player. Latest Prism log confirms the summon at 13:25:35 EST and player slay messages at 13:26:02 and 13:26:25 EST.
- Returned through the Minecraft Title Screen/Quit Game flow. World and dimensions saved; the integrated server shut down without a Crossed exception or crash.
- Log messages included nonfatal third-party/runtime warnings for a missing SodiumOptionsGUI class, NVIDIA/RTSS workarounds, two missing vanilla goat-horn sound events, and a shader sampler. They are not evidence of a Crossed fault. Client sound *playback quality* was not captured or assessed.

## Fresh Gradle and Minecraft regression

- From the real main repository, ran: gradlew.bat build --no-daemon --console=plain --max-workers=2.
- The **fresh actual Minecraft GameTest server** finished **346/346 required tests passed**, BUILD SUCCESSFUL in 4m 15s. Receipt: build/stage4-acceptance-20261103.log. This task did not rerun the cached JUnit task.
- Therefore independently forced a fresh JUnit execution with: gradlew.bat test --rerun-tasks --no-daemon --console=plain --max-workers=2. BUILD SUCCESSFUL in 29s; 5 tasks executed. XML inspection: **595/595 JUnit tests across 59 suites, 0 failures, 0 errors, 0 skips**. Receipt: build/stage4-junit-fresh-20261103.log and build/test-results/test/TEST-*.xml.
- Relevant Minecraft fixtures include Stage 2's physical pursuit reversal, door reopening in a one-block passage, detour around a live inserted bedrock wall, unreachable sealed room with bounded V3 retries, search/LOS reacquisition, cornering and safe parkour, exact terrain repair/breach, safe melee reach, ranged goal arbitration, group leaders, raids, 16-Crossed crowd and pressure/encounter compatibility. These scenarios passed as part of the full 346.

## Fresh current-source Fabric/Carpet multiplayer-style stress

- Created a new isolated snapshot at build/stage4-carpet-20261103, copying the actual current source and existing Carpet/RCON stress harness. Independently checked **238/238 source files** against the main workspace with SHA-256: **zero mismatches**. The snapshot did not use Prism saves or modify the primary source tree.
- Started a real Fabric 1.21.1 dedicated server with Carpet 1.4.147 and Mobius Automata, game port and RCON bound to loopback, and a newly generated isolated world. Executed the existing stress64.py through real Minecraft RCON. Its internal assertions passed and the process returned exit code 0; the dedicated server was stopped cleanly by its script. Gradle runServer finished BUILD SUCCESSFUL in 2m 29s.
- Scenario A: four moving fake Survival players, no Crossed, 9.018 s / 196 ticks, computed 21.734 TPS during settling/catch-up. Do **not** treat this number as a stable server TPS improvement or reliable load comparison.
- Scenario B: **four moving fake Survival players chased by 64 real Named Crossed**, 11.003 s / 220 server ticks = **19.995 observed TPS**. End-of-window whole-server tick query: average **16.7 ms**, P95 **37.0 ms**, P99 **86.2 ms** (100-tick sample). All four fake players remained present in sampled frames. All **64/64 Named survived**, had a supported final Y >= 77 and advanced more than 20 blocks from their spawn X positions. Final minimum X 63.8625 versus initial spawn X <= 2.3. Thirty-five movement samples in the chase scenario; no assertion failure.
- Evidence: build/stage4-carpet-20261103/run/stage4-stress-console.log, run/summary.json, run/samples.json, run/logs/latest.log, and build/stage4-carpet-20261103/build/stage4-carpet-server.log.
- The dedicated fake-player server emitted known nonfatal Mojang authlib HTML/profile parsing exceptions while resolving offline fake player identities. Real scenario proceeded, and the server stopped normally. This is not evidence of a Crossed navigation exception.

## Independent compatibility audit

An independent read-only agent checked production target selection, traversal MOVE ownership, melee distance gates, ranged goal and arrow creation, client renderer/model wiring, threat audio gating and major group/raid GameTests. No confirmed new blocking code bug was found. The renderer uses standard biped/movement animation and an explicit melee attack pose; no explicit bow/crossbow draw pose was found. Existing Test coverage validates ranged-goal scheduling/backoff, not a real client's visual projectile impacts.

## Original-goal acceptance assessment

| Requested quality | What is actually established | What is not established |
| --- | --- | --- |
| Better pathfinding | Real Minecraft scenarios including natural walks, corners, narrow door, inserted obstacle, target reversal, blocked room, parkour and recovery passed. | A blinded before/after player-quality comparison or all generated structures. |
| More efficient | Fixed Stage 2 sealed-room thrash was previously measured at 109 rejected V3 starts/155 ticks; repaired GameTest bounds ordinary unnecessary probes below 45. Latest 64-mob stress sustained near 20 TPS. | Any paired CPU or MSPT improvement versus a previous JAR. P99 still reached 86.2 ms. |
| Reliable | 346/346 actual Minecraft GameTests, 595/595 fresh JUnit, live client combat and 64 surviving/stably grounded Crossed under moving-player load. | Universal stall-free behavior, long world soaks or arbitrary terrain layouts. |
| Responsive | Reversal, target changes, reopened door, dynamic detour, firsthand SEARCH and physical live pursuit were exercised; all 64 stress actors made actual forward progress. | Quantified player-to-response latency in arbitrary real-world encounters. |
| More terrifying | Real Survival player was detected and killed twice; sound code emits spatial vanilla Vindicator calls and Pillager search mutters with a shared 110-tick gate, covered by unit and LOS GameTests. | Subjective fear, audible mix, distance/occlusion, tension pacing, and comparison of horror impact before/after. |

## Open acceptance limitations, not observed blocking regressions

1. Only one real Prism client was used. Carpet fake players exercise actual server entities but do not prove two human network clients, packets or live multiplayer sound mix.
2. No direct live-client projectile hit/damage, friendly-unit arrow-interception, complete ranged aiming/bow-draw animation, or lengthy multi-raid playthrough was performed. Existing ranged/group GameTests support underlying logic, not those full visuals/interactions.
3. Melee animation appearance was observed only briefly; an independent source audit noted attacking pose may be set on melee-goal admission before the final hit, requiring targeted visual validation if quality matters.
4. Sound event code and gate tests pass; audio was **not listened to, recorded, or perceptually graded**.
5. The 11-second current build stress and fixed GameTests are not a proof against long-duration TPS spikes, chaotic multiplayer or every procedural layout; P99 was above the 50 ms budget.
6. No paired earlier-JAR comparison was run. Do not claim a measured overall CPU gain or objectively greater horror.

## Final decision and deployment

**Accepted for the exercised regression and runtime scope.** No new blocking Crossed regression was reproduced; no gameplay code changes or test weakening were needed. Fresh Gradle/GameTest/JUnit and live fake-player stress tests passed. The rebuilt source artifact and already installed Prism JAR both have SHA-256 87FDB2DB28C8FF3CF71BE58F1AAD98E8931F3B235C83128053369EA6C68300D7, so the existing Stage 2 deployment was retained rather than unnecessarily replaced. All associated original worlds, backups and unrelated working-tree changes remain intact. The unverified visual, audio, human multiplayer and paired-performance scopes remain explicitly open.
