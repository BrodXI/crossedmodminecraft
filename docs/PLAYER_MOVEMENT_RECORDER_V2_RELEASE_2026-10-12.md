# Player Movement Recorder V2: Final Acceptance and Release

Date: 2026-10-12, America/New_York
Target: Crossed Nomad, Minecraft Java 1.21.1 / Fabric, Named Crew first
Status: IMPLEMENTED, TESTED, DEPLOYED WITH VERIFIED ROLLBACK

## Gameplay behavior

Crossed records each actively pursued server player's movement once per player, instead of duplicating observation work for every chasing Named Crew. The transient bounded recorder keeps 256 position frames (12.8 seconds at 20 TPS), 64 classified movement events (up to 600 server ticks or 30 seconds), and distinguishes actual jumps, unsafe falls, supported drops, climbing, sprint changes and turns. It retires records on discontinuities, identity changes, clock rollback, dimension changes and teleports.

Crossed does NOT replay the player's exact movement sequence. The existing CrossedTraversalGoal remains the sole purposeful MOVE owner. It interprets only movements that an individual pursuer continuously witnessed and chooses its own world-validated parkour, walking, sprint or climb plan using existing physics. Collision, gravity, live stand/landing validation, the high unsupported-edge brake, intentional real safe descent, building/breach fallbacks and existing route ownership remain.

New sources: src/main/java/com/branrod/crossednomad/entity/ai/PlayerMovementRecorderService.java and PlayerMovementObservation.java. Integrated through CrossedNomad.java and CrossedTraversalGoal.java. Added PlayerMovementRecorderServiceTest.java and PlayerMovementObservationTest.java under src/test/java/com/branrod/crossednomad/entity/ai/.

## Focused regressions and first-cause fixes

1. Zero-budget frame queries initially returned one frame. Corrected early return, JUnit now green.
2. Noncontiguous/rollback ticks, teleport, player-session or dimension switches could incorrectly preserve evidence. Track epochs and reset handling now cover these transitions. Same-UUID reconnect generates a fresh unique epoch.
3. Unsafe falls, oversized long-jump events and ambiguous movement must not become player-demonstrated executable jumps. Rise, maximum horizontal span, jump time, and vertical drop are bounded; deep falls classify UNSAFE_FALL.
4. A new climbing regression initially failed RED because the classifier used the last climbing frame as the origin. The classifier now records climb launch and landing with correct vertical delta. Focused test passed GREEN.
5. The first live RCON QA script had unloaded terrain, fake-player cliff falls unrelated to AI and camera-heading changes that did not actually reverse Carpet movement. The harness now requires explicitly loaded/filled terrain, real trajectory changes, surviving fake players and concrete mobility/safety evidence. Its final repeated-jump layout includes two genuinely unsupported 1-block gaps followed by a supported canopy continuation. No mod collision/edge safety assertion was relaxed.

## Reproducible automated source acceptance

A completely independent frozen source snapshot was created in build/movement-v2-snapshot/ because another concurrent Gradle test process was modifying the root build classpath/GameTest world. All **203 source and resource files** were verified identical to the actual repository with build/movement-v2-final-source-hashes.json, both before and after acceptance.

Final post-climb-correction command in that snapshot:

    gradlew.bat build runGameTest --no-daemon --max-workers=2 --console=plain

Evidence: build/movement-v2-snapshot/snapshot-final-acceptance.log

- **329 of 329 required real Minecraft GameTests passed.**
- **572 of 572 JUnit tests passed** in 52 suites, no fails/errors/skips.
- **BUILD SUCCESSFUL in 2m 5s.**
- Source repository git diff --check returned 0.

Previous root/alternate-directory compilation and GameTest failures were caused by a lock or shared Gradle output/classpath (not functional test assertions). Only the completed independent post-fix run is release evidence.

## Physical Carpet dedicated-server replay

Launched isolated real Fabric 1.21.1 dedicated servers with Carpet 1.4.147 and multiple Survival fake players. These loaded the **exact verified development source classes** through Loom runServer, not a separately booted production-loader copy of the remapped JAR. Never loaded or changed user Prism worlds, user mods or game saves. Raw receipts in:

- build/movement-v2-snapshot/build/recorder-v2-final-round4/qa_console.log
- build/movement-v2-snapshot/build/recorder-v2-final-round4/summary.json
- build/movement-v2-snapshot/build/recorder-v2-final-round4/samples.json
- build/movement-v2-snapshot/build/recorder-v2-final-round4/logs/latest.log

| Case | TPS from game-time delta | Verified live outcome |
| --- | ---: | --- |
| Sprint, 90-degree turn, hard reversal | 20.346 | Player remains supported, Named covers 41.779 horizontal blocks and turns; 40/40 valid player observations, no missing mob |
| Repeated sprint jumps and two unsupported leaf gaps | 19.990 | Player remains supported, Named covers 82.795 horizontal blocks and completes physically observed gap jumps, 48/48 player samples valid |
| Elevation changes and block obstacle | 19.987 | Named travels 21.374 blocks, reaches Y79 elevated step and returns to Y77, no falls |
| Previously unsafe high unsupported leaf edge | 19.964 | Fake player runs into deep void and ends Y=-60; Named remains safely Y77 near (25.05,77,146.07), 44 samples and no missing mob |
| 32 Named pursuing one running fake player | 20.047 | Five sampled Named travel 64.496-67.916 blocks, no falls/missing; cleanup found and killed all 32 active mobs |

Real logs contain 19 PlayerMovementV2Debug witnessed POWERED_JUMP records, CrossedRouteV3Debug independent CUSTOM_ASTAR choices, and ParkourReplayDebug APPROACH / TAKEOFF / COMPLETE. Two autonomous Named jumps physically completed over real gaps, with independent planner decisions, rather than teleporting or copying a player's control sequence.

### Additional 64 Named / four-player performance stress

Another completely fresh isolated Fabric+Carpet world ran four concurrently sprinting fake Survival players and 64 real pursuing Named on long supported lanes. Evidence in build/movement-v2-snapshot/build/recorder-v2-stress64/ (stress64.py, stress64_console.log, samples.json, summary.json).

**Observed 20.044 TPS** over 221 ticks / 11.026 seconds with 64 pursuers and four moving players. Vanilla tick query at the end of the 64-mob run reported **6.8 ms mean MSPT, 4.7 ms P50, 13.8 ms P95, 37.4 ms P99** over 100 ticks. All 64 Named were still present and safely supported at Y77 at final check, all four fake players stayed alive, and all 12 repeatedly sampled pursuers remained supported.

Before spawning any Crossed, the same world with four moving players recorded **20.067 TPS**, 4.8 ms mean tick time, 3.9 ms P50 and 7.3 ms P95 at the end of the baseline window. This is a **whole-server 0-vs-64-mob comparison, not a paired old-recorder-vs-V2 cost benchmark**. The speculative +0.5 ms recorder-only p95 goal is not independently established. However measured overall TPS and MSPT were comfortably playable at this load.

Vanilla tick query was used for the cited p50/p95 metrics. An unsupported experimental tick health command in an earlier script returned an error and is not included as evidence. Dedicated servers and RCON stopped gracefully after the tests.

## Release package, deployment, backup

The initially found installed Prism JAR had changed while the build was being tested. Before touching it, compared all ZIP/JAR entries against the tested remapped candidate: **347 entries in both**, no differing file names, **346 identical entry contents**, and exactly one differing class, PlayerMovementRecorderService$Track.class. A javap bytecode comparison confirmed the candidate contained the tested climb-launch fix. This was a bounded known change, not an unknown unrelated mod update.

- Existing installed V2 at deployment start: 858,043 bytes, SHA256 **80F740A8EDDDC2F71A6312BC30D6BCF84ECBEBADD3265762E7D01DC4F347FD25**.
- Backed up and SHA-verified at C:/Users/Brandon/AppData/Roaming/PrismLauncher/instances/crossed/crossed-nomad-backups/20261012-012701983-crossed-nomad-0.1.0.jar.
- Independently tested remapped candidate from build/movement-v2-snapshot/build/libs/crossed-nomad-0.1.0.jar: **858,102 bytes**.
- **Final installed SHA256: 1CE7C0E5B946AFB0328003C9B650E3B3B817422990D4880EA16090404F90C4EE**.
- Installed into original Prism instance: C:/Users/Brandon/AppData/Roaming/PrismLauncher/instances/crossed/minecraft/mods/crossed-nomad-0.1.0.jar.
- Exactly **one active Crossed JAR** verified. Zero Minecraft/unknown game Java processes were running before install. All earlier backups, worlds, other mods and unrelated dirty source work preserved.

## GSP playability check and remaining limits

| Quality check | Result |
| --- | --- |
 Actual Fabric dedicated-server boots, Carpet fake player moves | PASS |
 Live sprint, turn, reversal, jump, elevation, obstacle, dangerous edge | PASS for tested fixtures |
 Real Named physical gaps, not player-input replay | PASS |
 Original high-edge safety, route, construction, recovery regressions | PASS in 329 Minecraft GameTests and live edge replay |
 Four-player / 64-Named group load with stable ~20 TPS | PASS |
 Recorder identity/visibility, age and discontinuity tests | PASS in JUnit |
 Exact installed-JAR identity and rollback | PASS |
 Full graphical Prism client compatibility and arbitrary user-made worlds | NOT YET PERSONALLY PLAYTESTED |
 Precise V2-only CPU improvement compared with previous recorder | NOT MEASURED in a paired old-vs-new benchmark |

Next user gameplay check: in a backup of an actual Prism world, run a Name Crew chase on supported ground with sudden reversals, then jump across realistic canopy gaps and approach a dangerous elevated edge. Enable /crossednomad debug on and command tags crossed_nomad.terrain_debug and crossed_nomad.ground_pursuit_debug for logs/latest.log if an issue appears.

**Conclusion:** Feature implemented and deployed with full automated and real Carpet acceptance evidence. No finite set of tests establishes literal perfection in every possible Minecraft world; the explicit remaining boundaries above should not be described as proven.
