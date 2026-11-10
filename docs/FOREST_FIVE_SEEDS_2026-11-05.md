# Natural forest five-seed pursuit study, November 5, 2026

## Goal and repeatability

The user requested five genuinely generated forests with extensive distances,
obstacles, vertical routes and movement tests. Normal vanilla Fabric 1.21.1
overworld generation, a real Carpet server and unmodified trees were used.
Each world seed was verified by the actual /seed command, a forest biome
lookup, world-surface and ground-heightmap probes, and actual leaf block
tags. The tree and terrain are NOT artificial flat leaf platforms.

Crossed mobs move by actual vanilla/server-side physics: no teleports, no
velocity injection, and no goal injection from test harness. Fake Survival
players can be positioned or told to sprint/jump as test inputs.

Every seed got: one Named from 6 blocks, one Named from 15 blocks, one Named
from 29 blocks chasing a moving/jumping player, and eight separately summoned
Named near a player who starts at ground level and relocates onto the tree.
Recorded physical position tracks, actual player movement, first within
3 blocks, shortest distance, maximum Y, sampled server MSPT and entities
surviving are in the dedicated trial JSONs.

## Baseline five independent natural forest seeds

| Seed | Biome and natural tree | 6-block stationary-crown pursuit | 15-block stationary-crown | 29-block moving player | Eight Named |
|---|---|---|---|---|---|
| 1182345601 | Forest, tree 421,-368, rise 4 | 1.14-block closest, 5.24s to within 3 | 1.22, 21.97s | 1.64, 15.80s | 8/8 alive, post-crown player closest 0.94 |
| 7451921 | Birch forest, tree -347,-352, rise 6 | **Failed**, closest 8.92 | **Failed**, closest 14.98 | 1.31, 11.31s | 8/8 alive, post-crown player closest 2.30 |
| -90855147 | Dark forest, tree -296,-304, rise 7 | **Failed**, closest 7.01, mob climbed 4 | 0.95, 17.01s | **Failed**, closest 14.26 | 8/8 alive, post-crown closest 0.63 |
| 1 | Forest, tree 165,160, rise 6 | **Failed**, closest 8.35, mob climbed 6 | **Failed**, closest 3.46, mob climbed 11 | 1.34, 11.53s | 8/8 alive; post-crown closest 6.61 |
| 424242 | Mountain forest, tree 256,-219, rise 5 | 0.74, 5.28s | 0.50, 7.93s | 0.74, 9.91s | 8/8 alive; post-crown closest 0.44 |

Time results are first distance <=3 blocks and measured after scenario start.
For the eight-Named case, minimum distance BEFORE the player was raised
is NOT evidence of pursuing up the tree; post-crown minimum is reported.
In the moving-player case the player may drop from the tree, so closeness
may be ground-level interception, not evidence of pro-level canopy parkour.
Manually summoned Named are not a naturally spawned coordinated Named Crew.

Attempted seed values 302751449 and 86420973 failed the biome search and
were not counted. The replacement genuine forest seeds are 1 and 424242.
Dark-forest seed -90855147 initially located a shoreline; the test located
real generated foliage farther inland within the same biome.

## Diagnosed shortcomings

- Hidden stationary players on natural leaves sometimes attract no usable
  priority pursuit, even from 6-15 blocks away. In seed 7451921 the close
  Named physically wandered away from the canopy. Existing sprinting
  hearing and LOS behavior are not enough for an already concealed player.
- Foliage/trunk obstruction is difficult for the current conservative
  CLIMB/TOP_OUT and terrain construction planner. The seed-2 log shows
  repeated NO_ROUTE and PILLAR_UP invalidation at the tree base. The seed-1
  mountain forest and seed-3 dark forest show that successful paths can
  depend strongly on the side from which the Crossed approaches.
- Large forest crowds require a separate 64-on-one targeted CPU and
  coordinated climb study; eight-mob survival alone proves neither.

## Candidate improvement under acceptance

The proposed local canopy cue for Named Crew only allows a non-sneaking
player actually standing on leaf blocks, 2.5-12 blocks higher and within
20 blocks or the existing stricter notice range, to be noticed despite
foliage occluding direct sight. It does not make them see through a solid
house roof or notice sneaking and distant players. Ordinary vision and
sprinting hearing stay intact; route execution must still pass physical
collision, terrain and claim checks. The code added a pure JUnit truth table
and a required real-foliage-occluded player-priority GameTest.

Production source tests: 360/360 required Minecraft GameTests, 603/603 JUnit
with no failures/errors/skips, Gradle SUCCESSFUL. The real same-seed
before/after birch replay is a separate acceptance gate before deployment.
Do not claim fixed natural tree navigation, pro-level parkour, or successful
64-Named performance merely from target admission.

## Evidence

Complete baseline evidence under the ignored isolated source tree:

build/pursuit-optimization-live-20261105/run/forest-five-seeds-20261105/

- seed-1-1182345601/result.json
- seed-2-7451921/result.json
- seed-3--90855147/result.json
- seed-4-1/result.json
- seed-5-424242/result.json

Each has sampled motion and geometry; matching seedN-server.log and
seedN-trial.log preserve server decisions. inspect_natural_region.py is a
read-only Anvil region parser used for real birch tree cross-sections.
The test run restores the isolated server.properties after the server stops.
No Prism save, unrelated mod, or existing client JAR has been changed during
the five-seed baseline investigation.

## Active movement trials: all five genuinely generated forests

Additional tests used a real Fabric/Carpet server, one continuously moving
Survival fake player (turning, sprinting and jumping with normal player
controls), and naturally navigating Named Crossed. Neither player nor
Crossed was teleported or velocity-set once a chase began. Every seed ran
30 seconds starting with the player on a natural leaf crown and one Crossed,
then 43 seconds of ground-level forest evasion against eight Crossed.
Each runner physically traveled at least 20 blocks.

| Seed | Crown-start runner travel | Nearest Crossed / first within 3 blocks | Chase samples within 6 blocks | Ground runner travel | Nearest of 8 / first within 3 blocks |
|---|---:|---|---:|---:|---|
| 1182345601 | 94.1 blocks | 0.49 / 4.12s | 95.2% | 121.6 | 0.41 / 3.69s |
| 7451921 | 116.8 | 0.43 / 5.20s | 83.8% | 169.3 | 0.19 / 2.64s |
| -90855147 | 45.9 | **6.51 / never within 3** | **0%** | 60.9 | 0.82 / 3.78s |
| 1 | 122.9 | 0.76 / 9.87s | 34.1% | 156.1 | 0.00 / 2.63s |
| 424242 | 78.6 | 0.63 / 2.83s | 88.7% | 104.8 | 0.47 / 5.96s |

Nine of ten moving pursuits closed to within 3 blocks at least once,
but this is **not** evidence of continuous professional tree-to-tree
parkour. Players often fell from the crown naturally, so later close
contacts could be ground-level interceptions. The approximate fraction
of crown-start player samples actually standing on leaves was only
33%, 14%, 14%, 33% and 10% for seeds 1-5, respectively.
All tested Crossed survived.

The first active attempt on birch seed 7451921 failed fixture validation
because the earlier tree at (-347,-352) was absent in this newly generated
world despite matching vanilla seed and noise-generator settings. A rerun
selected an actually generated natural leaf crown at (-352,-352) and
successfully tested both active modes. This replacement used moving2;
all other seeds used moving1. Artificial tree generation was not used.

### Performance, safety, next priority

Most final 100-tick windows showed mean 2-3ms server tick time.
But eight-Crossed chases in the dark forest and mountain forest had
real tail latency spikes: dark forest P95 **163.4ms**, P99 **227.9ms**,
mean 13.5ms; mountain forest P95 **111.5ms**, P99 **405.9ms**,
mean 17.6ms. Do not claim that 64-on-one pursuit is optimized.

The next valuable tests are a canopy-constrained moving Survival runner
traversing real adjacent tree crowns, plus sampling full 64-Named group
coordination and the large server tick spikes. The dark-forest solo
active chase must also be diagnosed because it never reached the player
within 6 blocks.

Structured records live in the ignored isolated build:

- run/forest-five-seeds-20261105/active-moving1-seed1-1182345601/result.json
- run/forest-five-seeds-20261105/active-moving2-seed2-7451921/result.json
- run/forest-five-seeds-20261105/active-moving1-seed3--90855147/result.json
- run/forest-five-seeds-20261105/active-moving1-seed4-1/result.json
- run/forest-five-seeds-20261105/active-moving1-seed5-424242/result.json

The active-pursuit harness and corresponding orchestration are in
run/forest-five-seeds-20261105/active_pursuit.py and run-active-all.ps1.
The isolated server properties were restored and its RCON ports closed.
The existing Prism JAR remains unchanged (SHA256
1DCFCEF9306649708262D05C39723E17E80B083CA33F5EF10681E2E5B29A48C9).
The candidate canopy-awareness code passed 360 required Minecraft
GameTests and 603 JUnit tests before the active physical tests, but
has **not** been installed into Prism.

## 2026-11-06 continuation: real canopy-to-canopy active benchmark

The earlier 9/10 proximity result was insufficient because the Carpet
Survival runner often fell off foliage. A separate strict runner now plans a
course from the **current isolated world's generated Anvil chunks**, confirms
every naturally generated leaf/support and headspace block through live RCON,
then drives one fake Survival player by normal Carpet look/stop/forward/jump
input. The player never teleports after spawn; Named movement is exclusively
real AI. The fixture rejects insufficient leaf occupancy, fewer than two
confirmed distinct-trunk landings, inadequate player travel or an actual fall,
rather than falsely scoring the mob as having failed.

Seed `7451921` initial `route1` was correctly rejected before mob spawn:
an old same-seed reference Anvil tree did not have byte-identical tree cells
in the new world. `route2` used the actual new-world Anvil and passed live
leaf/air preflight, but the fake player overshot a sharp corner, fell by one
block and stalled. Its leaf-support metric also had an off-by-one check
against the feet-Y surface map; neither is an AI defect. Both receipts are
preserved and not counted as pursuit failures.

**First valid physical sustained-canopy trial:** seed `7451921`, revision
`route3`, 33.16 seconds / 669 game ticks, 202 sampled positions. The runner
traveled **128.93 blocks**, stayed grounded on naturally generated leaves for
**76.7%** of samples, made **12 confirmed distinct-tree-trunk transitions**
across three real birch crowns and never had a significant canopy fall.
Twelve Carpet jump inputs were recorded. The single Named pursued normally,
traveled **111.58 blocks**, climbed **9.25 blocks** from natural Y64 ground,
closed to **0.13 blocks** at closest, and was within six blocks during
**79/155 (51.0%)** of the runner's leaf-supported samples. Last 100 ticks:
mean **2.1ms MSPT**, P95 **2.8ms**, P99 **10.0ms**. This is valid continuous
natural foliage traversal, not proof of air-gap parkour or group scaling.

Evidence under the same isolated directory:

- `canopy_sustained.py` and `run-canopy-sustained.ps1`: actual
  natural-geometry planning, physical controls, and strict result validity.
- `canopy-sustained-seed2-7451921-route3/result.json`: exact route, verified
  landings, all player and Named samples, controls and performance.
- `canopy-2-route3-trial.log` and `canopy-2-route3-server.log`: dedicated
  in-world run logs. `route1` and `route2` logs/JSON remain separate.

Independently inspecting the earlier dark-forest `moving1` solo JSON,
dedicated log, source and saved real Anvil established that the runner fell
from its original Y72 crown into a natural **lake at Y58**. The Named moved
to a gravel shore at approximately `(-291.88,63,-306.58)` and stopped while
still tracking the underwater target; its first selected parkour hop
completed but the retained follow-up was invalidated at tick 260, followed
by repeated `NO_ROUTE` planning. The exact failed certification predicate
and vanilla/water route feasibility were not logged. This is a shoreline
recovery failure, **not** a sustained canopy-to-canopy performance result.
Instrumentation and a paired natural shore replay remain necessary before
any changes to cliff, water or movement safety.

An earlier 75-second **different-terrain 64-Named cliff** JFR under
`run/sustained-64-profile-20261105.jfr` yielded 540 server-thread CPU samples,
including 102 inclusive samples in `BlockCollisionSpliterator.computeNext`,
91 in `CrossedRouteWorldView.checkWalkEdge`, and 60 in Fabric path-node
classification. These justify targeted forest profiling but **do not**
establish the cause of dark/mountain forest P95/P99 stalls. A 64-Named genuine
forest run with matching JFR and group route measurements is still pending.

As of this section, no additional production Java code was changed or
deployed by this continuation. The previous known-good Prism mod JAR remains
unchanged, and route3's isolated dedicated server stopped with original
server.properties SHA256-identical to backup and no test ports listening.

### Final five-seed canopy coverage and separate natural-gap verification

The later runner revision selected adjacent natural tree crowns within each
fresh world's generated forest and validated every used leaf/header cell live.
Each of the five *runner* courses satisfied the 33-second movement and
grounded-leaf criteria and independently proved landings on multiple actual
trunk-associated crowns. All 87 counted transitions were grounded-leaf
transitions with real player input, without post-spawn teleportation:

| Seed | Revision | Player blocks | Grounded on leaves | Distinct trunks / transitions | Named within six blocks of leaf runner | Named climb |
|---|---|---:|---:|---:|---:|---:|
| 1182345601 | route5 | 127.91 | 83.3% | 4 / 18 | 23.7% | +0.0 Y |
| 7451921 | route3 | 128.93 | 76.7% | 3 / 12 | 51.0% | +9.25 Y |
| -90855147 | route4 | 131.40 | 81.1% | 6 / 16 | **3.7%** | +3.25 Y |
| 1 | route5 | 120.75 | 84.1% | 3 / 10 | 89.3% | +5.25 Y |
| 424242 | route4 | 125.18 | 78.3% | 5 / 31 | 85.5% | +5.25 Y |

The seed-1 `route5` Named was *manually summoned* under a low oak canopy:
offline read-only Anvil inspection of its fixed location approximately
`(425.5,67,-362.5)` found `oak_leaves` in the **Y68 headspace**, with
additional oak foliage immediately above. Its 33-second frozen position is
therefore a **non-certified Named spawn fixture**, not proof of an AI
navigation defect. A different worldgen-clear grounded spawn and replay are
required before scoring seed-1 AI. Other seeds must likewise validate each
summoned mob's body clearance, not only the fake player's leaf course.

Seed-3 *is* an informative movement shortfall: its Named traveled 127.8 blocks
on ground, climbing about 3.25 blocks, but spent only 3.7% of real on-leaf
runner samples within six blocks. The same trace logged about 105
`AutonomousParkourDebug NO_ROUTE` decisions with essentially no valid
selected hop and no completed elevated interception. This demonstrates weak
dynamic vertical route planning in this particular dark-forest geometry,
not necessarily target loss. The exact missing certified route remains to
be diagnosed before altering tree collision or player detection rules.

An additional **separate** seed-2 `gap2` replay succeeded on a true naturally
generated air gap, not merely adjoining leaves. World and live checks
confirmed source and destination leaf-supported natural crowns with an air
midpoint. Carpet player position samples recorded four unsupported flights
including an airborne midpoint and subsequent two grounded leaf landings
on the destination trunk. The runner traveled 106.96 blocks in 24.06 s,
with 69.7% grounded leaf support and 15 total crown transitions. The previous
`gap1` attempt did **not** verify a complete airborne crossing and is
preserved as negative test evidence; `gap2` supersedes it for the actual
air-gap acceptance. This proves the *test runner* can parkour on natural
foliage; it does **not** prove the Named copied those same unsupported jumps.

The full raw results are under the same isolated `run/forest-five-seeds-20261105`
folder in `five-seed-sustained-summary.json`,
`CANOPY_SUSTAINED_RECEIPT_2026-11-06.md`, and the separately versioned
`canopy-sustained-seedN-.../result.json` files. No user's Prism JAR or save
was changed during these tests.

### Later 2026-11-06 verification: real 64-Named forest JFR and corrected mob start

The original seed-1 frozen Named in `route5` was a test-harness collision
error. A fresh natural-world `route6` checked the mob's full body clearance
and dry supported feet in saved Anvil plus live RCON, rejecting the old
`(425.5,67,-362.5)` position where leaves occupied its head. The newly
certified start `(423.5,67,-361.5)` had three blocks of air and grass support.
With no production AI changes, the replacement 33.15-second canopy run
recorded runner travel **118.53 blocks**, leaf occupancy **84.2%**, **16**
actual transitions, and mob travel **105.77 blocks**, ascent **3.25 Y**,
closest separation **0.02**, and within-six fraction **100.0%** while runner
stood on leaves. The previous `route5` zero-movement result must **not** be
attributed to AI. The old evidence remains preserved.

Dark-forest `route6` separately enabled the existing
`crossed_nomad.ground_pursuit_debug` instrumentation. The corrected live
runner moved **133.14 blocks** with **23** natural tree transitions and
**81.1%** leaf occupancy, while Named traveled **131.19 blocks** but only
climbed **3.25 Y**; mob within-six-on-leaves was just **5.0%**. The trace
shows repeated `GroundPursuitDebug PROBE usefulPartial=true complete=false`
and `REISSUE reason=useful-partial` even though vanilla partial-path endpoints
are at Y65–66 below the player at Y72. This is strong evidence that the mob
keeps treating horizontal approach as adequate while missing vertical access.
It does **not** yet identify a universally safe mutation or climb shortcut.

The first **genuine natural-forest 64-independent-Named** stress run, seed
`424242`, unique revision `natural64Nov06R1`, completed with all 64 alive
and worst measured 100-tick P95 **100.4ms**, P99 **261.1ms**. Its Java Flight
Recorder export failed from a Windows path-quoting error, so that revision
is performance evidence only, not CPU attribution. The failure was
diagnosed, and the isolated server subsequently stopped and original bytes
were restored. No test port remained open.

The fresh `natural64Nov06R2` rerun succeeded end-to-end: one physically
moving Survival Carpet runner traveled **226.21 sampled blocks** over
**75.026s** / **1,558 game ticks**, with **64/64** independent Named alive.
14 valid 100-tick windows were recorded. The worst had mean MSPT **32.7ms**,
P50 **23.1ms**, P95 **139.9ms**, P99 **170.4ms**; later windows still had
occasional large tails. The runner occupied leaves in just 1/15 sparse
snapshots, so this primarily measures **forest ground chase scaling**, not
64-mob pro-canopy pursuit. Each mob start was Anvil/live-verified to have
clear body height; rotating eight-mob samples cannot establish the nearest
of all 64, and independently summoned UUIDs do **not** prove crew teamwork.

Java21 JFR `natural64Nov06R2/forest64.jfr` was successfully dumped and
validated (3,228,344 bytes, SHA256
`0E558E6290DB9BCFE3A46398CB701CF92102CB69C398E2F5ED231870C4A1D574`).
Of 2,019 CPU execution samples, 976 were on the server thread. Inclusive
samples were heavily concentrated in
`AutonomousParkourPlanner$Search.prepareExpansion` (**250**),
`AutonomousParkourPlanner.planRoute` (**191**) and
`planRouteOrdinaryFirst` (**144**); `BlockCollisionSpliterator.computeNext`
accounted for 101, while vanilla `PathNodeNavigator.findPathToAny` appeared
in just 18. These are sampled stack inclusions, not literal exclusive time
percentages. The forest JFR strongly motivates optimizing repeated parkour
candidate enumeration and world stand checks *before* changing vanilla A*.

The first narrow production performance candidate reverses two conjunctive
filters in `AutonomousParkourPlanner.Search.prepareExpansion`: reject a
landing whose first intervening step is known SAFE or UNKNOWN before
spending a world-backed check on the proposed landing. It never changes a
required gap or collision check into a positive claim. Its focused planner
JUnit tests, including a new continuous-ridge probe-count regression,
passed; an independent 64-Named before/after JFR is required before any
claim of server performance improvement or release readiness. The currently
installed Prism JAR remains the old known-good build.

### Gap-first performance candidate: independent natural64Nov06A1 replay

The A-only candidate was synced into the isolated test server as **the only
Java source change** relative to the baseline. The old isolated source was
backed up with immutable SHA256 evidence; the changed source hash was
`6CAC41BFD182BAFBAF219F05C6A76E46B093D4668200511118E7B2A2A8A4B8D0`.
Gradle `compileJava` ran, and `javap` confirmed `startsAcrossKnownGap` is
executed **before** `safeStand` on the compiled candidate. The new isolated
`natural64Nov06A1` run preserved its own fresh normal-world save, results,
console, `compiled-A1-source-proof.txt`, and validated 3,195,454-byte JFR.

| Measured quantity | R2, previous source | A1, gap-first source |
|---|---:|---:|
| Natural forest seed | 424242 | 424242 |
| Physical run duration | 75.026 s | 75.178 s |
| Named alive at end | 64 / 64 | 64 / 64 |
| Runner travel (sampled) | 226.21 blocks | 116.74 blocks |
| Runner-on-leaves snapshots | 1 / 15 | 1 / 15 |
| Valid 100-tick measurement windows | 14 | 14 |
| Worst window P95 / P99 | 139.9 / 170.4 ms | **221.3 / 338.2 ms** |
| Median window P95 / P99 | 23.4 / 107.2 ms | 26.05 / 45.1 ms |
| JFR Server-thread samples | 976 | 1126 |
| Inclusive `Search.prepareExpansion` | 250 (25.6%) | **134 (11.9%)** |
| `prepareExpansion` direct samples | 76 | 43 |
| Inclusive landing `safeStand` beneath prepare | 45 | 9 |
| Inclusive `BlockCollisionSpliterator.computeNext` | 101 | 137 |

The JFR shows a **53.5% relative reduction in the parkour-preparation stack
sample share**, consistent with rejecting non-gap candidates earlier. The
overall tick-tail result, however, is mixed and **A1 has worse worst-window
P95/P99**. Because runner trajectories differed sharply, these two unpaired
physical runs do not prove a causal whole-server speedup; the method samples
are not exclusive durations. Do not promote this patch or assert the
performance goal is met solely from this evidence. Keep separate follow-on
work for matched-course testing and the dark-forest persistent vertical
pursuit problem. Ports 25672/25673 and byte-exact isolated properties were
restored after both JFR runs, and Prism was not modified.

### New source candidate: persistent low partials beneath a moving canopy player

The corrected seed-3 `route6` trace remained ineffective even with a legal,
body-clear natural spawn: the physically moving Survival runner covered
**133.14 blocks**, remained grounded on leaves for **81.1%** of samples and
made **23** natural crown transitions. Its pursuing Named moved **131.19
blocks** but climbed only **3.25 Y** and spent **5.0%** of leaf-supported
runner samples within six blocks. The existing
`crossed_nomad.ground_pursuit_debug` logged 129 admitted fresh usable lower
partial paths, no fresh complete paths, 110 autonomous `NO_ROUTE` attempts,
and repeated fresh partial adoption while target stayed roughly Y72 and
path endpoints stayed Y65–67. This is a reproducible vertical-access failure,
not a stationary player fixture or a client FPS problem.

A source-only trial introduces `CrossedElevatedPartialStallWatch` and a
bounded hook in `CrossedTraversalGoal`. It observes only **grounded Named
Crew chasing a valid actual Player** where a fresh, safe, incomplete vanilla
path repeatedly terminates far below an elevated target. Before reclassifying
one fresh partial as unproductive, the same pursuit must have a continuous
80-tick height plateau, at least four recently observed qualified partials,
two repeated **currently unexpired** end cells, nearby actor-target geometry,
and no useful upward frontier among the at-most-12 next path nodes. Long or
ascending stair routes, complete paths, reaches-target paths, non-player
objectives, and moving-target identity changes do not qualify.

The first qualified veto explicitly **resets historical TraversalEscalation
first-failure/obstruction evidence**. Terrain planning may only follow
separate fresh FAILED probes under the existing time and same-tick mutation
checks, not the watchdog's age alone. A large target jump invalidates the
old region's evidence. Short same-target exact construction attempts pause
the watch and discard old duplicate-path certification, rather than
falsely accumulating failure while building. A jump apex does not count as
grounded height gain. The watch never commands a jump, path, block edit or
teleport itself; those decisions stay with the existing validated physics
and terrain services.

Focused JUnit suites for the new watch, core traversal and escalation pass,
including expiry, high-frontier exceptions, grounded ascent versus airborne
apex, same-target teleport, pending-task pause and first/second fresh failure
ordering. This is **candidate source, not a proven gameplay fix**. A new
revisioned live seed-3 active-crown replay with explicit watcher debug and
source-hash verification is required before claiming improved chase behavior.
The user's Prism JAR remains SHA256
`1DCFCEF9306649708262D05C39723E17E80B083CA33F5EF10681E2E5B29A48C9`.

### First watcher live replay: route6watchW4r1 (failed to improve canopy pursuit)

The guarded 40.05-second physical seed `-90855147` replay was a **valid**
natural-canopy trial: the moving Carpet Survival player traveled 155.82
blocks, spent 83.6% of sampled time leaf-supported, and crossed 24 verified
distinct-trunk transitions. The Named pursued for 154.52 blocks but gained
only **3.05 Y** and reached within six blocks during **4/189 (2.1%)**
leaf-supported observations, worse than the earlier seed3 route6's 8/159
(5.0%). The watchdog fired `ELEVATED_PARTIAL_STALLED` 16 times; all 188
fresh admitted probes remained incomplete, with endpoints at Y65–67 beneath
the moving runner at Y71–72. No fresh upward route became available.

Independent read-only console and Anvil world-diff inspection corrected the
initial interpretation of construction log messages. `PLACE_STEP` at
(-303,65,-294) (tick 333) and (-301,66,-303) (tick 461) **actually placed
new cobblestone**, with build inventory debited 16→15→14. But
`PILLAR_UP` at (-299,65,-300) (tick 375) and (-297,65,-304) (tick 420)
both canceled during `CENTERING`, **before** placing any support. Each
cancellation followed moving-player drift of √5 ≈2.24 blocks, exceeding the
preexisting ordinary construction-retention tolerance (squared distance 2).
The final `PLACE_STEP` at tick 992 was unfinished when the trial ended.
The generic `exact-service-finished-or-invalidated` reason is not a reliable
completion indicator without inspecting world-state changes.

The next *unreleased* source candidate therefore permits narrow same-target
drift retention only for a genuinely **initialized active exact PILLAR_UP**
by a Named Crew pursuing its current Survival player. It still requires
same objective token, dimension, mutation policy, advisory cell, legal
one-block vertical geometry, target remaining sufficiently elevated, and
bounded drift (**at most four horizontal blocks** from planned target and
ten from the pillar's source). No `PLACE_STEP` or merely approaching pillar
inherits the new exception. Independent current-tick fresh FAILED evidence,
claim ownership, snapshots, collision, world permissions, material and
executor expiry checks remain. The earlier widened eight-block allowance
was reduced before a live replay; it was **never deployed**.

This candidate's first targeted Gradle suites passed; a required GameTest
for real moving-player centering, a fresh hash-pinned dedicated-server
replay, and full regression/performance proof are still needed. The installed
Prism JAR remains the older known-good version.

### Second guarded natural seed3 replay: route6pillarW4r2 (still inadequate)

The fresh 40.07-second Carpet-runner trial used real seed `-90855147`, a
body-clear spawn, **160.14 blocks** of Survival runner travel, **80.4%**
leaf-supported observations and **27** verified natural trunk transitions.
The Named moved **159.64 blocks**, attained only **+3.25 Y**, came no closer
than **5.62 blocks**, and was within six blocks in **5/181 (2.8%)** of
leaf-supported runner samples. That is slightly above the earlier watch-only
2.1% run, but below the prior route6's 5.0%; it does **not** demonstrate
effective treetop interception. Watchdog veto events increased to 27. Final
100-tick server MSPT mean 6.1, P95 16.8, P99 51.4 ms.

Crucially, the W4r2 trace identified **three canceled PILLAR_UP candidates
while the construction service was idle, before exact-action initialization**:
ticks 403, 541 and 880. The tick403 mob was actively following a certified
source-reaching path (request 53) whose endpoint was the exact pillar source
(-300,66,-304), but its player moved two blocks and canceled the task.
The earlier new `isActiveExactPillar()` gate was correctly protecting
started centering, but it excluded this **source-approach** phase. The trace
does not justify relaxing general terrain task identity, path ownership,
world edit policy, or claim checking.

The next unreleased candidate additionally admits bounded same-player
`PILLAR_UP` retention when there is either an **owned, revision-matched,
safe source-reaching navigation path** or a grounded actor already within
the action-source tolerance, with planned route reservation still present.
Non-pillar actions, unowned movement, fluid/airborne approach, expired/
lost leases, target replacement, oversized target drift and forbidden world
edits remain ineligible. No terrain mutation is enabled by retention itself.
Follow-up required GameTest and new versioned seed3 replay are pending.
Neither W4r2 nor its successor has been installed into Prism.

### Third guarded dark-forest replay: route6pillarApproachR3 (clear local improvement)

The new strict GameTest used a physically real source-reaching route beneath
an obstructing roof, then moved a live Survival player two blocks during the
owned approach without authorizing any premature mutation. After the revised
fixture, all **362/362 required Minecraft GameTests passed**, and the
subsequent full Gradle JUnit suite was successful before the replay.

The 40.06s isolated seed `-90855147` R3 replay on new natural worldgen
was a **valid sustained-canopy runner trial**: the fake Survival player
traveled 160.00 blocks, was leaf-supported for 82.4% of samples, and made
23 verified natural distinct-trunk transitions. This time the pursuing
Named traveled 136.56 blocks, physically ascended **+8.25 Y** from
Y64 to Y72.25, came within **0.32 blocks** of the player, and was
within six blocks in **34/196 leaf-supported observations (17.3%)**.
This compares with R2's 2.8% and +3.25 Y under similar but not identical
Carpet runner trajectories. The previous cancellation-before-pillar flaw
was demonstrably avoided at three positions; actual service completions
with inventory debits (16→15, 15→13, 13→12) confirmed real construction,
not a synthetic movement shortcut. The last-100-tick MSPT was mean
3.9ms, P50 2.7ms, P95 6.1ms, P99 46.3ms.

The guarded runner logged `ORCHESTRATION_EXIT=0`, proved compiled Goal
SHA256 `602BA58171BD99FA2E9D281842DD6F23E22F323FFCDDDBE27A5F39EEB0E3A405`
and watcher SHA256
`FB26A6A4F53FFF3890757E3FAC65CDC9E423F69301EEC809F4BB289336F59913`,
preserved the unique world and source snapshots, and restored original
server.properties byte-for-byte to SHA256
`C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`.
Ports 25672/25673 were free after completion. The original Prism JAR
remained unchanged, SHA256
`1DCFCEF9306649708262D05C39723E17E80B083CA33F5EF10681E2E5B29A48C9`.

**This is meaningful evidence of improved local vertical access and at
least one close canopy intercept. It is not yet evidence of sustained
canopy-to-canopy jumps, robust interception across every forest, safe
coordination of a true shared-crew group, or acceptable 64-Named tick
tail latency.** Keep this candidate isolated until further checks.

### Independent 64-Named stress recheck: natural64PillarR3

The 75.015-second seed `424242` dedicated-server/Carpet/JFR trial with
**64 individually summoned Named** completed and preserved a nonempty
Java21 Flight Recorder file at
`run/forest-64-profile-20261106/natural64PillarR3/forest64.jfr`.
All 64 survived; 14 valid 100-tick server windows were recorded during
1,526 ticks. The player traveled only **99.42 sampled blocks**, unlike
the earlier R2 226.21 or A1 116.74, so it is not a matched-course
comparison. Worst-window MSPT P95 was **238.4 ms** and P99 **383.0 ms**,
versus R2 139.9/170.4 and A1 221.3/338.2. This is **not a demonstrated
overall server-performance improvement** and fails the desired tick-tail
robustness under crowd chase.

The saved R3 JFR was parsed into `jfr-top-stacks.json`: sampling still
highlights `AutonomousParkourPlanner$Search.prepareExpansion`,
`PalettedContainer.get`, collision traversal, and search expansion.
Execution samples are not exclusive CPU milliseconds or proof of
causation. The isolated runner verified JVM identity and safely restored
byte-identical server.properties SHA256 `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`
after server exit. This crowd case contains 64 independent UUID groups,
not a genuine cooperating Named Crew.

**Release decision remains NO**: R3 materially improves dark-forest
vertical access in one physical canopy run, but multi-seed revised-source
regressions, actual unsupported Named air-gap jumping, true shared-crew
behavior, and crowd tick-tail performance are not yet demonstrated.
