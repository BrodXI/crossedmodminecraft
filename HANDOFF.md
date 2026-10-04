# Crossed Nomad - Claude Handoff

## Read this first

This is the durable handoff for continuing the Crossed Nomad Minecraft Fabric 1.21.1 project.

Immediate focus: Named Crew Crossed pursuit traversal, especially parkour during tree/canopy chases.

Do not redesign the whole navigation stack on arrival. Read this file, inspect the current working tree and diff, preserve the current traversal invariants, then continue from actual evidence.

## User intent

The user wants Crossed to actively pursue a player through difficult terrain instead of repeatedly giving up, falling to the floor, and building back up.

The original parkour system recorded player jumps and physically replayed them. It proved that real non-teleport parkour works, but the user correctly identified that exact replay alone is not enough for real tree chases.

The desired tree chase is:

- player runs and jumps across tree canopies
- Named Crossed follows behind
- Crossed should stay elevated when a safe canopy continuation exists
- Crossed should make its own reasonable parkour decisions even when the exact player jump was not recorded
- Crossed should not routinely drop to ground level and pillar/build back up if a viable canopy route exists

The user explicitly chose the autonomous/thinking parkour direction rather than relying only on copied player motion.

## Repository and environment

Repository:
C:\Users\Brandon\Documents\crossed mod

GitHub:
BrodXI/crossedmodminecraft

Branch:
feature/parkour-pursuit

Latest committed source-bearing commit:
c8d4c2fbd7d7ba5a9bceada8904b11e79197c5ba

Short source commit:
c8d4c2f

Commit message:
Add predictive parkour pursuit routing

The predictive parkour source and tests up to c8d4c2f are committed and pushed to origin/feature/parkour-pursuit. Current branch HEAD is 6b20218 (Expand deploy-ready change reporting); the newer 2026-09-29/30 gameplay changes described below remain validated/deployed but uncommitted.

IMPORTANT (2026-09-28 evening): the pursuit route milestone described in "Pursuit route milestone" below is implemented, validated and deployed to Prism, but its source is still UNCOMMITTED in the local working tree on top of `95bcdd4` (`Add Opus parkour architecture brief`). Commit it before any branch switch or cleanup.

### 2026-09-30 23:42 parkour quality-pass deployment

The current dirty parkour tree received another focused quality pass and was deployed. New fixes in this pass:

- grounded autonomous run-up now replans before takeoff when the committed route no longer makes pursuit progress after the player closes inside it
- elevated route selection establishes the viable canopy pool before applying the soft recent-reverse preference, so that preference cannot erase the only elevated continuation and force a drop
- replay refreshes its grounded run-up floor before evaluating drop tolerance, allowing valid fractional-height support transitions to remain in approach instead of falsely aborting
- autonomous planner failure now emits a `NO_ROUTE` terrain-debug receipt, which made live physical-validation failures directly diagnosable
- the canopy-continuity GameTest fixture now clears the arena ceiling above the elevated route; the previous bedrock ceiling intersected the real jump arc at physics tick 3 and made the expected jump physically impossible

Focused regressions cover stale run-up progress, reverse-preference canopy preservation, fractional-height grounded run-up, and the three-hop canopy frontier. Final validation: JUnit 460/460, Semgrep production findings 0, `git diff --check` clean, all 266 required GameTests green, and final `clean build --no-daemon --console=plain --max-workers=2` exit 0. One unrelated `namedCrewRefusesTheSameDamagingFall` GameTest flaked once during the release sequence and passed unchanged on the immediate rerun and final clean build.

Deployment: built `build/libs/crossed-nomad-0.1.0.jar`, 731,537 bytes, SHA-256 `30E4DC5CDB5BB0AE21AB99F518C329133C5A129E1A56A84244B1252910811177`. Previous active SHA-256 was `8FB2F77770381BA9683414F0A6CC16659ECCC844697F4EFD4EF1432A0CCAA251`; backup is `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260930-234259771-crossed-nomad-0.1.0.jar`. Installed hash matches the build and exactly one active `crossed-nomad*.jar` is present.

### 2026-10-01 00:13 adversarial parkour quality-pass deployment

An autonomous deterministic adversarial pass continued from the 23:42 deployment instead of waiting for user gameplay. It reproduced and fixed additional first-wrong-transition failures across moving-target cutbacks, partial-height supports, deeper canopy search, and elevated-route retention:

- a grounded active run-up now replans with reason `elevation` if its active hop descends but the predicted player has risen to the current crown height or above before takeoff
- active-run-up reconsideration now uses the same normalized logical parkour stand as admission/run-up geometry, so slab/partial-height actor Y cannot hide that elevation invalidation
- `PursuitTargetPredictor` uses the minimum reliable recent window when a sustained cutback clearly opposes or cancels the ten-tick trend; a five-tick reversal can no longer disappear as zero motion while a reversible run-up continues along the old course
- replay launch/landing proximity now uses real world-backed stand surface heights rather than only discrete feet-cell Y, so valid carpet/snow-like thin supports are not falsely rejected
- those stand heights are refreshed during replay ticks after live geometry revalidation, so a still-safe support changing height while Named is approaching/airborne cannot leave replay comparing against a stale surface snapshot
- deeper beam search keeps route diversity without wasting spare beam slots on a hard two-siblings-per-first-hop ceiling; a third sibling can survive when it is the only branch that completes a four-hop route
- when pursuing a level/higher target, the fixed-width deeper beam preserves at least one all-elevated partial branch so closer lower prefixes cannot erase the only later canopy continuation before it becomes eligible
- once a bounded elevated continuation exists, final route selection now restricts the candidate route itself to landings at/above launch height, rather than merely requiring its first hop to be non-descending

Focused RED regressions were observed before the owner-level fixes for each new behavior. Final validation on the deployed source: focused neighboring parkour suites green; full JUnit **467/467** with 0 failures/errors; standalone required GameTests **266/266**; Semgrep 1.178.0 on the five changed production AI files **0 findings**; `git diff --check` clean; final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 1m35s with all 266 required GameTests passing again.

Deployment: remapped JAR `build/libs/crossed-nomad-0.1.0.jar`, **732,991 bytes**, SHA-256 `78A801360F5FC97911931412CF731075D5F347E716A9BF7BBAF1DBA975BA4AE9`. Replaced active SHA-256 `30E4DC5CDB5BB0AE21AB99F518C329133C5A129E1A56A84244B1252910811177`; verified backup `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-001340473-crossed-nomad-0.1.0.jar` has that exact old hash. Installed hash equals the new build and exactly one active Crossed JAR remains.

One conservative planner limitation was identified but intentionally not changed in this release: `runUpClear` validates the full axis-aligned rectangle between a stand and diagonal takeoff, so an off-corridor crown hole can reject a physically plausible diagonal run-up. Replacing that with a swept-footprint corridor needs an explicit body-width safety proof; do not loosen it to a centerline-only check merely to gain routes.

### 2026-10-01 00:28 swept run-up corridor deployment

Continued autonomously from deployed SHA-256 `78A801360F5FC97911931412CF731075D5F347E716A9BF7BBAF1DBA975BA4AE9`, preserving the existing dirty tree and leaving the malformed untracked `C…/` directory untouched. The previously documented diagonal-run-up limitation is now resolved with an explicit support/body-width split rather than a centerline shortcut:

- planner run-up support uses exact 2-D voxel traversal through only the stand cells actually entered by the center path; irrelevant holes elsewhere in the old axis-aligned rectangle no longer erase a valid diagonal/sideways run-up
- planner `View.runUpClear` still receives the search-owned cached stand predicate, preserving the stand-check budget on dense crowns instead of bypassing the cache
- live run-up validation separately checks the mob's full body footprint, keeping unsupported-air policy distinct from collision clearance
- collision safety is exact rather than sample-only: each relevant collision-shape AABB is expanded horizontally by Named's half-width and the center segment is slab-tested against that Minkowski-expanded box, catching thin 1/16 shapes that can fit entirely between 0.20 pose samples
- sampled poses remain as a secondary live check, while exact collision geometry is the safety proof
- real support surface heights are tracked across the run-up and adjacent supports may differ only within the mob's actual step height; e.g. carpet-top `7.0625` -> full-block top `8.0` is no longer falsely treated as level ground, while slab `7.5` -> block `8.0` remains reachable
- execution-time APPROACH validation no longer assumes the normalized stand-cell center: it traces exact entered support cells and full-body collision from Named's actual current X/Z to `PlayerParkourReplay.takeoffEdge(link)`, closing the imperfect-landing/off-center corner-clip gap while nominal future-hop planning remains centered and bounded
- grounded player observations now feed `PursuitTargetPredictor` the same world-normalized logical parkour feet Y used by `PlayerParkourTrail`; fractional supports can no longer make a player appear one logical block too low and suppress elevated-route preservation or reversible run-up elevation replanning

New deterministic regressions cover the safe diagonal with an irrelevant bounding-box hole, a missing actually-entered stand, an irregular-crown route that depends on that diagonal run-up, adjacent body-width collision outside center cells, a 1/16 collision shape entirely between pose samples, unreachable carpet-to-block support height, and normalized fractional-support target prediction. Existing cutback/reversal, replay, imperfect landing, elevated multi-hop, and drop-vs-elevated suites remained green.

Final validation: full JUnit **473/473** with 0 failures/errors; required GameTests **266/266**; Semgrep on the three changed production AI files **0 findings**; `git diff --check` clean; final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 1m47s with all **266/266** required GameTests passing again. One earlier intermediate GameTest invocation hit the existing timing-sensitive `sixteenExhaustedHuntersRetainOneRecoveringBridgeRoute` pacing assertion at a 579-tick gap versus its 600-tick cadence; the immediate final standalone gate and clean-build gate both passed all 266 tests, and no code in that subsystem was changed.

Deployment: remapped JAR `build/libs/crossed-nomad-0.1.0.jar`, **737,132 bytes**, SHA-256 `C9D88EE8477056066ED6D04C3CB1DC98D28AF46032A82AF5ED4DA33C09522343`. Replaced active SHA-256 `78A801360F5FC97911931412CF731075D5F347E716A9BF7BBAF1DBA975BA4AE9`; verified backup `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-002810886-crossed-nomad-0.1.0.jar` has that exact old hash. Installed hash equals the new build and exactly one active Crossed JAR remains.

Source files introduced or updated by that commit:

- .claude/skills/crossed-nomad/SKILL.md
- src/gametest/java/com/branrod/crossednomad/gametest/CrossedTraversalGameTests.java
- src/main/java/com/branrod/crossednomad/entity/ai/AutonomousParkourPlanner.java
- src/main/java/com/branrod/crossednomad/entity/ai/CrossedTraversalGoal.java
- src/test/java/com/branrod/crossednomad/entity/ai/AutonomousParkourPlannerTest.java

The malformed memsearch-created `C.../` directory is still local and untracked. Do not reset, clean, checkout over, or otherwise destroy unrelated local state.

Environment:

- Minecraft 1.21.1
- Fabric Loader 0.19.3
- Fabric API 0.116.12+1.21.1
- Java 21
- Loom 1.17.11
- Carpet used for live tests: fabric-carpet-1.21-1.4.147+v240613.jar

## Core traversal invariants

Preserve these unless the user explicitly changes direction.

1. Complete safe vanilla navigation is authoritative.
If vanilla has a valid complete safe route, do not replace it with parkour/building just because a flashier alternative exists.

2. CrossedTraversalGoal remains the sole purposeful MOVE owner.
Planner/helper classes may decide what to do, but traversal applies movement.

3. No teleport parkour.
Parkour must use real Minecraft movement. Existing replay uses horizontal velocity plus real JumpControl activation.

4. Physical validation before commitment.
Recorded or synthetic links must be revalidated against the live world before execution.

5. Terrain modification is a fallback.
Natural movement, safe pathing, and parkour should beat unnecessary construction.

6. Do not speculative-tune unrelated planner constants.
For regressions, find the first wrong transition and fix the owner of that decision.

7. Do not hard-reset or discard unrelated dirty work.

8. Debug live regressions RED-first:
identify the first wrong transition, add a focused regression, make the smallest owner-level fix, then rerun broader validation.

## Existing demonstrated parkour architecture

### PlayerParkourTrail

File:
src/main/java/com/branrod/crossednomad/entity/ai/PlayerParkourTrail.java

Purpose:
Record short-lived semantic evidence of real player jumps.

Important current constants:

- LINK_TTL_TICKS = 100, about 5 seconds
- MAX_LINKS = 8
- MAX_AIRBORNE_TICKS = 30
- minimum horizontal distance = 0.75 blocks
- maximum horizontal distance = 5 blocks
- minimum jump rise = 0.20
- vertical delta = -2 through +1

It records launch feet, landing feet, launch/landing ticks, horizontal distance, and vertical delta after a real ground -> airborne -> grounded sequence.

### PlayerParkourReplay

File:
src/main/java/com/branrod/crossednomad/entity/ai/PlayerParkourReplay.java

Purpose:
Bounded state machine that physically executes one accepted parkour link while CrossedTraversalGoal keeps MOVE ownership.

Important limits:

- MAX_REPLAY_TICKS = 30
- maximum horizontal replay distance = 3.5 blocks
- launch radius = 0.85
- landing radius = 1.25
- maximum vertical error = 0.75
- vertical delta = -2 through +1
- takeoff speed = horizontal distance times 0.155, clamped to 0.20 through 0.48

Replay decisions:
NONE, TAKEOFF, STEER, COMPLETE, ABORT

Important behavior:

- no teleport
- traversal applies velocity and JumpControl
- once airborne, steering continues toward landing
- success requires becoming airborne and then physically landing near the expected landing cell

## Proven demonstrated replay

A dedicated Carpet test already proved real demonstrated replay across an unsupported gap.

Fixture:
launch platform through x=100, unsupported air at x=101 and x=102, landing platform at x=103.

Recorded link:
launch (100,100,0)
landing (103,100,0)
horizontalDistanceSq 8.270394061997047
verticalDelta 0

The Named produced a real TAKEOFF, real airborne motion, real landing, COMPLETE, constructionStarts=0, breachStarts=0, and the gap remained air.

The existing physical replay executor is therefore proven and should be reused rather than replaced.

## Known weakness of demonstrated-only parkour

Two concrete issues were already identified:

1. PlayerParkourTrail only retains links for about 5 seconds.
If Named falls behind, earlier parkour disappears before it reaches the launch.

2. Demonstrated links are filtered by whether the landing advances toward the player's current position.
That is poor for winding canopy routes because a correct tree jump may temporarily move sideways or slightly away from the target.

Do not assume merely increasing the TTL is the complete fix.

The project direction is now autonomous local parkour, while keeping demonstrated replay as useful evidence.

## Pursuit route milestone (2026-09-28, deployed, uncommitted)

Implemented from `PARKOUR_OPUS_BRIEF.md`. This supersedes the single-hop/two-hop planner description in the next section wherever they differ; that section is kept as history.

### Live evidence that drove it

Prism `latest.log` written 2026-09-28 20:18:38 (180897 bytes), from the then-deployed ED67DA56 JAR, Named id 17, uuid a43400b1-9c9e-4ca4-a601-8abc038d50f5:

- ticks 2365-2495: while the player escaped across a 5-block gap and ran east, Named oscillated on one crown for about 7 seconds, e.g. tick 2389 `347,87,24 -> 347,86,26` (backward), then `347,86,26 -> 347,87,23` (one block beside where it started); tick 2426 `350,88,21 -> 347,87,21` reversal; ended with ABORTs and a fall to y 82
- ticks 2205 and 2019: the same pattern (`350,88,44 -> 352,88,43 -> 349,88,43`; `362,88,29 -> 361,89,27 -> 362,88,30`)
- ticks 1561 and 1598: the identical hop `357,81,19 -> 359,80,17` twice, with vanilla walking Named back between them, under a player about 5 blocks higher

First wrong transition (reproduced exactly by JUnit against the old planner): route progress was compared in squared distance with a threshold of 1.0, so two-hop routes that return beside the launch, or a drop gaining half a block, counted as progress. Every such hop also reset escalation evidence, delaying the legitimate fallback.

Other evidence: with a moving player the traversal takes a fresh probe almost every tick, and the old planner ran a full search on each; the old planner validated a jump corridor for every candidate before truncation (640 corridor checks in a dense deterministic fixture).

### Architecture now in source

`player motion -> predicted target -> bounded route search -> route commitment -> run-up + physical jump -> land -> retained hop or replan`

- `PursuitTargetPredictor` (new): 16-sample player history, 10-tick velocity window, intercept horizon = gap / 0.25 blocks per tick capped at 15 ticks, lead capped at 4 blocks, last grounded height, teleport reset. Only parkour route scoring uses it; vanilla probes and arrival use the live target.
- `AutonomousParkourPlanner` (rewritten): beam search up to 4 hops. A hop is an optional straight run-up (same level, every cell of the spanned rectangle a safe stand, radius 3) to a crown edge, then one jump (existing geometry: 1.5-3.5 horizontal, -2..+1 vertical, first step must cross a gap). Value = real 3D distance gain toward the predicted target, minus 0.5 per extra hop, minus up to 1.0 for heading reversal between hops, plus 0.5 per hop landing on/beside a stand from the player's recorded trail (max 2). Eligible routes need value >= 1.0 real block. Landing beside any stand walkable from a node already on the route is a loop and is never generated. The elevated-continuation rule and the soft discouraged-first-hop fallback are preserved. Budgets per plan: at most 144 corridor validations and 2048 memoized safe-stand probes; 24 first-hop checks, 8 expanded first hops, beam 6, 6 checks per deeper node.
- `ParkourRouteCommitment` (new): keeps the chosen route. After a hop completes, the next hop is continued without a search when Named is within one block of the previous landing; it replans when exhausted, idle > 20 ticks, older than 100 ticks, off-route, the predicted target swings more than 75 degrees, the remainder no longer closes the gap, or the next hop would descend under a level/higher target.
- `PlayerParkourReplay`: new APPROACH state. A run-up (at most 24 ticks, 4.5 blocks) walks to the takeoff cell's forward edge and only takes off grounded and not more than 0.1 behind the launch center along the jump line; it aborts if Named drops 0.25 below the crown top or the run-up support disappears. Takeoff velocity now aims from Named's actual position to the landing center. Demonstrated replays keep their original standing-takeoff behaviour.
- `CrossedTraversalGoal`: still the sole MOVE owner; parkour is still attempted only after a fresh probe without a complete safe vanilla path, and demonstrated replay is still tried first. New: imperfect-landing launch resolution (`resolveParkourLaunch`), route retention, a 10-tick negative cache for a fruitless search from the same stand/target, counters (`getAutonomousParkourStarts/RoutePlans/RetainedHops/RunUps`), and richer debug receipts.

Debug receipts: `ParkourReplayDebug result=APPROACH|TAKEOFF|STEER|COMPLETE|ABORT`; `AutonomousParkourDebug result=SELECTED ... source=PLANNED route=[...] value=... predicted=... live=... checks=stand/jump` or `source=RETAINED remaining=N`; `result=REPLAN ... reason=...`.

### Tests added or changed

JUnit:

- `AutonomousParkourPlannerTest`: live loop topologies (ticks 2389 and 2205) and the tick-1561 squared-progress drop now yield no parkour; `boundedMultiHopSearchAvoidsTwoHopDeadEndBranch`; `denseCanopySearchStaysWithinJumpValidationBudget`; `denseWideCrownCanopyStaysWithinValidationBudgets`; `wideCrownRouteRunsUpToTheFarEdgeBeforeEachJump`; `runUpMustStayOnAContinuouslySupportedCrownTop`; `jumpingBackOntoACrownAlreadyOnTheRouteIsALoop`; `demonstratedPlayerStandBreaksRouteTieTowardPlayersPath`. The two anti-ping-pong tests keep their contract (soft avoid when an alternative exists; fallback when the reverse is the only route) but use a topology with genuine progress, because their old topology is now rejected outright as a loop.
- new `PursuitTargetPredictorTest` (9), new `ParkourRouteCommitmentTest` (11), `PlayerParkourReplayTest` (run-up, edge takeoff, flicker tolerance, actual-position aim), `CrossedTraversalGoalTest` (imperfect-landing launch).

Required GameTests (new):

- `namedCrewPursuesMovingPlayerAcrossCanopyWithRetainedRouteIntent`: a mock player moves along seven separated leaf crowns (one +1 step) 6 blocks above bedrock; Named must reach the far crowns by consecutive landings, never touch the floor, never teleport, never build/breach or alter the canopy, use at least one retained hop and one run-up, and keep route searches within `2 * starts + 4`.
- `namedCrewDoesNotFakeProgressWithLoopingHopsBeyondJumpRange`: mirror of the tick-2389 geometry; Named must make zero autonomous hops and the ordinary fallback (escalation/construction) must still engage.

GameTest evidence on the way: the first canopy run showed a run-up taking off up to 0.8 behind the edge, turning a 3.16-block rising jump into about 4 blocks that hit the 0.48 speed cap and fell to the floor; fixed by the forward-edge takeoff rule above.

### Validation (final gate, 2026-09-28 21:30-21:33)

- `.\gradlew.bat build --no-daemon --console=plain`: BUILD SUCCESSFUL in 2m 59s
- JUnit: 432 tests, 0 failures, 0 errors, 0 skipped
- Required GameTests: all 263 passed, 2.295 min
- `git diff --check`: clean
- artifact `build\libs\crossed-nomad-0.1.0.jar`, 721279 bytes, SHA256 42C14B17554F158B874D2AC8552E0B915D04748E1FF46F812250B4D3B90C9D5D

### Deployment

Deployed to Prism at 2026-09-28 21:33:56 (see "Current Prism deployment"). No live gameplay with this build has been observed yet.

## Current autonomous parkour implementation (history: single-jump planner before the pursuit route milestone)

New file:
src/main/java/com/branrod/crossednomad/entity/ai/AutonomousParkourPlanner.java

Purpose:
Choose one safe local parkour jump when no complete safe vanilla route is available.

Execution is not duplicated. The planner creates a synthetic PlayerParkourTrail.Link and sends it through the existing PlayerParkourReplay and physical validation path.

Current planner bounds:

- minimum horizontal distance = 1.5 blocks
- maximum horizontal distance = 3.5 blocks
- vertical delta = -2 through +1
- minimum route progress squared = 1.0
- maximum first-hop candidates = 24
- maximum second-hop candidates = 16
- local dx range = -3 through 3
- local dz range = -3 through 3
- local dy range = -2 through +1

Candidate requirements:

- landing must be a safe stand
- first horizontal step must actually cross a gap
- jump corridor must pass world-backed physical validation
- a recently rejected autonomous pair is excluded

### Two-hop lookahead

The planner can choose either:

- a direct jump that improves pursuit distance, or
- a first jump whose second possible jump creates meaningful progress

This intentionally permits a sideways staging jump in a winding canopy route.

The planner only returns the first hop.

After that physical jump completes, normal traversal runs again and can choose another jump.

Intended loop:
look -> select one jump -> physically jump -> land -> think again

This is intentionally local reasoning, not a forest-wide route solver.

## CrossedTraversalGoal autonomous integration

Current committed integration:

- demonstrated player links are still tried first
- if no demonstrated replay starts, autonomous parkour is attempted
- autonomous planning lives inside the existing parkour handoff path
- complete vanilla priority therefore remains intact
- synthetic links still go through isParkourLinkPhysicallyValid
- physical execution still uses PlayerParkourReplay
- an autonomous ABORT records its launch/landing pair
- the same failed pair receives a 40-tick retry cooldown
- a successful autonomous COMPLETE remembers the last hop; on the next local replans, an immediate return to that hop's launch is treated as a soft preference to avoid, not a hard ban
- if avoiding that recent reverse leaves no viable route, the planner retries without the soft preference so a genuinely necessary reversal remains available
- autonomous debug log prefix is AutonomousParkourDebug

Autonomous debug results:
SELECTED, COMPLETE, ABORT

Existing relevant log prefixes:
ParkourTrailDebug
ParkourReplayDebug
NamedFallTrace

## Autonomous planner unit tests

File:
src/test/java/com/branrod/crossednomad/entity/ai/AutonomousParkourPlannerTest.java

Current cases:

- choosesSafeForwardGapWithoutAnyRecordedPlayerJump
- continuousWalkableGroundIsNotInventedIntoParkour
- twoJumpLookaheadMayTakeAStagingJumpAroundAWindingCanopy
- rejectedRecentJumpIsNotImmediatelyRetried
- physicallyBlockedLandingIsRejected
- sidewaysJumpWithoutUsefulContinuationIsRejected
- elevatedTargetPrefersSameHeightCanopyContinuationOverCloserDrop
- isolatedSameHeightHopDoesNotAutomaticallyBeatBetterProgressingDrop

The winding-route test is important because it permits:
launch -> sideways staging -> continuation

The first hop can be sideways when the sampled second hop creates genuine pursuit progress.

The elevation tests define the current canopy-continuity rule:

- when the live target is at or above the launch height, a bounded two-hop route may outrank a closer downward first hop when both sampled landings stay at or above the launch height
- merely being high is not enough; an isolated same-height hop does not automatically beat a better progressing drop

This is a route-continuity preference, not a blanket rule that Named may never descend.

## Required behavior-level GameTests

Modified file:
src/gametest/java/com/branrod/crossednomad/gametest/CrossedTraversalGameTests.java

Required autonomous gap test:
namedCrewSelfPlansAndPhysicallyJumpsGapWithoutPlayerDemonstration

Fixture:

- Survival mock player stands on the far side
- the player never demonstrates a jump
- Named Crew starts on the near side
- there is a real unsupported gap
- autonomous parkour must choose the jump itself

Success requires:

- Named physically becomes airborne
- Named lands grounded on the far platform
- no bridge block is placed
- gap cells stay untouched
- lava beneath stays untouched
- build budget stays unchanged
- constructionStarts remains zero

Do not weaken this acceptance test just to make future behavior changes pass.

Required canopy-continuity test:
namedCrewKeepsCanopyHeightAcrossConsecutiveAutonomousJumps

Fixture:

- Survival mock player remains elevated on the target stand
- Named starts on an elevated launch stand
- a tempting lower supported shortcut exists
- two separated same-height elevated landings form a bounded canopy continuation
- surrounding low floor is removed over lava so accidental descent cannot masquerade as canopy pursuit

Success requires:

- Named physically jumps to the first elevated staging stand
- after landing, traversal immediately selects the second elevated autonomous jump
- both sampled parkour landings stay at the launch elevation
- build budget remains unchanged
- constructionStarts remains zero

Final debug receipts show the first autonomous jump COMPLETE and the second autonomous jump SELECTED from that first landing on the same tick, at the same Y level.

## Current validation state

Latest validation after the canopy-continuity refinement, rerun immediately before the GitHub source sync:

Full Gradle build: BUILD SUCCESSFUL
JUnit: 387 tests, 0 failures, 0 skipped
Required GameTests: 261/261 passed
Required GameTest runtime: 1.759 min
git diff --check: clean

Final build artifact:
build\libs\crossed-nomad-0.1.0.jar

Final build artifact size:
692714 bytes

Final build artifact SHA256:
ED67DA561AA23D331EBFBCFC7325C01170916DB94CB46A3383BAC3088A4CEB6F

This final canopy-continuity build is now deployed to Prism and verified by SHA256.

### Post-review source update (not yet deployed)

Claude Opus 5.5 independently reviewed the pushed repository and found one confirmed autonomous-planner defect: route selection could depend on candidate iteration order because the elevated-continuation preference was only applied against the current running best.

The review fix was cherry-picked onto `feature/parkour-pursuit` as local commit `2e66ccc` (`Make autonomous parkour elevation choice order-independent`). The planner now ranks routes by one consistent distance/hops order and, when the target is at or above launch height, suppresses first-hop descent whenever any bounded elevated continuation exists.

Local focused validation after the cherry-pick, intentionally run with `--no-daemon --max-workers=2` to keep machine load low:

- `AutonomousParkourPlannerTest`: 11/11 passed
- `PlayerParkourTrailTest`: 4/4 passed
- `PlayerParkourReplayTest`: 6/6 passed
- `git diff --check`: clean

The previous full-build/GameTest receipts below still describe the last fully validated deployed JAR. The newer source, now including both the order-independence and anti-ping-pong fixes, has passed the full JUnit suite but has not run the required GameTests and has not been deployed to Prism.

### Live successful-hop ping-pong fix (source only; not yet deployed)

Newest local gameplay evidence is still the Prism `latest.log` written `2026-09-28 19:59:10 -04:00`, size `149115` bytes. It comes from the deployed ED67DA56... JAR, not from the newer source commits.

Named entity `1709`, UUID `a43400b1-9c9e-4ca4-a601-8abc038d50f5`, produced the first concrete successful-jump oscillation:

- tick 1072: autonomous SELECTED `334,85,28 -> 337,85,28`; objective `339,86,29`
- tick 1084: that hop COMPLETE, then the same tick SELECTED `336,85,28 -> 334,85,28`; objective had moved forward to `341,84,29`
- tick 1096: the reverse hop COMPLETE, then SELECTED `334,85,28 -> 337,85,28`; objective had moved farther forward to `342,85,29`

This is a real `334 -> 337 -> 334 -> 337` ping-pong while the player objective continues forward, not a failed-pair retry loop.

A deterministic JUnit topology now proves that the `2e66ccc` order-independence source still chooses the previous launch as the unfiltered first hop when that backward hop has an attractive hypothetical second-hop continuation. Therefore the Opus ordering fix alone does not solve this live-style regression.

Source fix commit:
`c3a82723361696e05337cf4e7128e17ed029f4df` (`Prevent autonomous parkour ping-pong`)

Fix behavior:

- `CrossedTraversalGoal` retains the last successfully completed autonomous link
- a candidate is recognized as the immediate reverse only when it lands exactly on that previous launch and its current launch cell is within one block on each axis of the previous nominal landing; this covers replay COMPLETE occurring one block before the nominal center, as in the live `337` landing / `336` next launch
- `AutonomousParkourPlanner` now supports a soft discouraged predicate: it first plans while excluding discouraged links, then falls back to ordinary planning only if no preferred route exists
- the existing winding-canopy sideways-staging behavior remains valid because non-progress first hops are not globally banned
- a necessary reversal remains available when it is the only viable route

Low-load validation after this fix, all with `--no-daemon --max-workers=2`:

- focused `AutonomousParkourPlannerTest`: 13/13 passed
- focused `CrossedTraversalGoalTest`: 22/22 passed
- focused `PlayerParkourTrailTest`: 4/4 passed
- focused `PlayerParkourReplayTest`: 6/6 passed
- focused total: 45/45 passed
- broader JUnit: 393/393 passed, 0 failures, 0 errors, 0 skipped
- `git diff --check`: clean before commit

No GameTest or Minecraft run was started for this source change because the user explicitly requested low CPU/GPU usage. This fix is not deployed to Prism.

## Current Prism deployment

Prism instance:
C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed

Active JAR:
C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar

Current build (pursuit route milestone, uncommitted source on top of 95bcdd4), deployed 2026-09-28 21:33:56:
size = 721279 bytes
SHA256 = 42C14B17554F158B874D2AC8552E0B915D04748E1FF46F812250B4D3B90C9D5D

Installed hash was verified equal to the build artifact, and exactly one active Crossed JAR was verified after the copy. No Minecraft client was running during the swap.

Backup of the replaced canopy-continuity JAR (ED67DA56..., 692714 bytes), hash-verified before replacement:
C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260928-213356299-crossed-nomad-0.1.0.jar

Previous canopy-continuity build (now backed up above):
size = 692714 bytes
SHA256 = ED67DA561AA23D331EBFBCFC7325C01170916DB94CB46A3383BAC3088A4CEB6F

Earlier deployment backup created before the canopy-continuity build replaced it:
C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260928-184543498-crossed-nomad-0.1.0.jar

Backup SHA256:
E9AC89487285AB189072832AC6FF6C73A54413BDCCC8F389EE8A67F92A92C2A4

Previous demonstrated-replay JAR backup:
C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260927-214856854-crossed-nomad-0.1.0.jar

Previous JAR SHA256:
B5703E0A0A4A35C8B05E7212F28974220BE1D7CBC7F2232E47D8523773A02A42

Do not delete deployment backups.

## Manual live testing

Named Crew entity id:
crossed_nomad:named_crew_crossed

Summon command:
/summon crossed_nomad:named_crew_crossed ~ ~ ~

Enable terrain/parkour debug on nearest Named:
/tag @e[type=crossed_nomad:named_crew_crossed,sort=nearest,limit=1] add crossed_nomad.terrain_debug

Relevant output is in the Prism instance latest.log.

Search for:

- ParkourTrailDebug
- ParkourReplayDebug
- AutonomousParkourDebug
- NamedFallTrace

For autonomous parkour, useful receipts are:
AutonomousParkourDebug result=SELECTED
AutonomousParkourDebug result=COMPLETE
AutonomousParkourDebug result=ABORT

## Testing videos

Testing-video folder:
C:\Users\Brandon\Documents\crossed mod\TESTING VIDS

Previously inspected tree-chase clip:
2026-09-27 11-27-28.mp4

Important interpretation:

The clearest canopy drop in that clip was not clean evidence of voluntary AI descent. The player hit Named several times, Named flashed red, and was knocked backward/off the canopy.

Do not rewrite descent/build logic solely from that event.

For clean evidence, avoid hitting Named, record player POV, enable terrain debug, pair the video with latest.log, and find the first wrong transition.

## Carpet testing notes

Prior dedicated Carpet harness:

- world: crossed-carpet-parkour
- port: 25566
- Carpet: 1.4.147+v240613

Under tick freeze, fake-player action-pack state could become confusing/stale.

Reliable sequence:

1. freeze/setup
2. unfreeze
3. use a fresh fake player for sprint/move/jump
4. let real ticks run briefly
5. stop fake-player movement
6. freeze again for inspection

Prefer fresh fake-player names for decisive evidence.

Do not treat stale Carpet bot state as proof of a mod regression.

## What the current (pursuit route) build should do

Everything in the list below still holds, plus:

- Named aims its parkour at where a running player is heading (short capped lead), not at the player's current block
- it plans up to 4 hops, including short run-ups across a crown to its far edge, and keeps that route across landings instead of searching from scratch at every stand
- it jumps from the forward edge of its takeoff block, aimed from where it actually stands
- it no longer makes "fake progress" hops that jump away and back beside walkable ground; when no real parkour progress exists it leaves the decision to vanilla partial paths and the existing escalation/construction fallback
- route searches are budgeted and a fruitless search from the same stand is not repeated for 10 ticks

Unchanged by that milestone:

- complete safe vanilla path still wins
- demonstrated jump replay still works
- when normal pathing cannot continue, Named can inspect nearby jump candidates itself
- it can choose a safe direct gap jump
- it can choose a sideways staging jump if limited lookahead finds a useful continuation
- in the validated source commit, an elevated two-hop continuation can beat a tempting downward first hop when the target remains elevated
- an isolated same-height stand receives no special priority merely for staying high
- jumps remain physical
- after landing, it replans
- this allows local parkour chaining across a canopy
- failed identical autonomous pairs get a short cooldown
- after a successful autonomous hop, an immediate jump back to the previous launch is softly avoided when another viable route exists, while necessary reversal remains a fallback
- safe parkour should beat unnecessary bridge construction at a jumpable gap

Deployment distinction:

- Prism now runs the pursuit route build with SHA256 42C14B17554F158B874D2AC8552E0B915D04748E1FF46F812250B4D3B90C9D5D (source uncommitted in the local working tree)
- the canopy-continuity build ED67DA561AA23D331EBFBCFC7325C01170916DB94CB46A3383BAC3088A4CEB6F and the older E9AC89487285AB189072832AC6FF6C73A54413BDCCC8F389EE8A67F92A92C2A4 build are preserved in the timestamped backups recorded above

Do not overpromise:

- this is local autonomous reasoning
- it is not a global multi-tree route solver
- real jungle geometry can expose edge cases not covered by the clean acceptance fixture

## Performance expectations

The planner is intentionally bounded and does not scan an entire forest.

Expected cost for ordinary numbers of Named Crossed should be modest, but correctness tests are not performance profiling.

Potential stress case:

- many Named Crossed stuck at complex edges simultaneously
- repeated world-backed safety/corridor checks
- two-hop lookahead multiplying those checks

If real profiling shows a problem, prefer a short decision cache or per-mob replan cooldown before reducing parkour intelligence.

Do not prematurely optimize without measured evidence.

## Highest-value review targets

### Candidate ordering and truncation

AutonomousParkourPlanner.candidates sorts primarily by shorter horizontal distance before truncating to 24 first-hop and 16 second-hop candidates.

Check whether dense canopy geometry can cause a useful longer jump to be removed before route scoring sees it.

### startsAcrossGap geometry

Current logic checks only the first horizontal step at source Y.

Review diagonal, elevation, and irregular leaf geometry.

Look for concrete cases where it:

- labels a walkable diagonal as parkour
- rejects a valid elevated jump because a nearby stand exists at a different Y
- gets confused by leaf geometry

Do not change it from theory alone. Reproduce a wrong case first.

### Two-hop scoring

Current two-hop selection still uses squared Euclidean distance to the live target for ordinary ranking, but it now has one explicit elevated-continuity preference.

When the target is at or above launch height, a two-hop candidate whose sampled first and second landings both stay at or above launch height can beat a candidate whose first hop drops.

The clean regression now covers the previous concrete failure:

- a closer downward first hop no longer beats a verified same-height canopy continuation
- an isolated same-height first hop does not win merely because it stays high

Still review whether a locally safe route can be strategically bad:

- isolated leaf with fragile continuation
- landing that strands the actor
- a three-or-more-hop route where two-hop lookahead chooses the wrong branch
- dense geometry where candidate truncation hides the better continuation

The user specifically cares about remaining on the trees.

### Canopy continuity

The clean deterministic two-jump case is now covered and passing.

Validated behavior:

- after the first elevated autonomous landing, another valid elevated jump gets a chance immediately
- the second jump can be selected on the same traversal tick that the first jump reports COMPLETE
- no construction is used in the clean fixture

The next live-test target is irregular real tree geometry. Verify that:

- dense leaves or candidate truncation do not hide a viable elevated continuation
- demonstrated replay does not preempt a clearly better autonomous canopy route
- the mob does not oscillate between parkour and terrain fallback
- any voluntary descent is justified by the absence of a safe bounded elevated continuation

### Demonstrated versus autonomous selection

Demonstrated links are tried first.

Check whether a stale-but-technically-valid demonstrated link can suppress a clearly better autonomous choice.

Do not delete demonstrated replay. Improve evidence/selection policy if this becomes a concrete issue.

### Retry behavior

Autonomous abort suppression currently remembers one launch/landing pair for 40 ticks.

Check whether adjacent equivalent bad pairs can be spammed and whether target/world changes should influence cooldown.

### Pursuit route milestone review targets

Deterministic coverage exists, but no live gameplay with the 42C14B17 build has been observed. Scrutinise these first against live receipts:

- run-ups on irregular leaf tops: the run-up requires a fully supported rectangle, so diagonal crowns with notches fall back to vanilla walking; check that this does not leave Named idling at crown centers
- the loop rule rejects landings beside anything walkable from the route; crowns that touch diagonally are treated as one walkable area
- the predicted target leads a running player by up to 4 blocks; check that a zig-zagging player does not cause route churn (`REPLAN reason=target-turned` spam)
- routes are mostly short while Named is close behind the player, because the best stop is near the player; retention matters most when Named is several crowns behind
- `+1` rising jumps near 3.2 blocks are near the physical limit even from the edge
- demonstrated replay still preempts the autonomous route (unchanged policy)

## Likely next development milestone

Do not start by making jump distances larger.

The clean two-jump canopy-continuity milestone and the pursuit route milestone are complete in source and deployed (pursuit route source not yet committed).

The next important milestone is:

Use a clean real tree-canopy course to identify the first topology case not represented by the deterministic fixture, then encode that exact first wrong transition.

Recommended live-test loop:

1. build or find a reproducible tree-canopy course with several separated crowns
2. place player and Named on the canopy
3. player moves ahead without attacking Named
4. enable terrain/parkour debug
5. record video
6. inspect the first point where Named chooses a bad jump, voluntarily descends, or starts unnecessary building
7. add a focused RED regression for that first wrong transition
8. make the smallest owning-logic fix

Likely concrete suspects are candidate ordering/truncation, irregular startsAcrossGap geometry, or a stale demonstrated link preempting a better autonomous choice.

Avoid a giant speculative parkour rewrite without live evidence.

## Deployment discipline

For code changes:

1. add/adjust the focused regression first
2. run relevant unit tests
3. run git diff --check
4. run broader JUnit
5. run required GameTests
6. if the mod-changing update is genuinely deploy-ready after its required validation, deploy it automatically; otherwise report what remains before deployment
7. back up the active JAR before replacement
8. verify final active JAR count and SHA256

Do not claim interrupted tests completed.
Do not redeploy an identical JAR simply to reconstruct history.

## 2026-09-28 PRIME post-Opus parkour review and deployment

PRIME reviewed the predictive pursuit milestone with four independent Chat On Steroids workers covering architecture, pursuit intelligence, physical replay and performance, then independently reconciled their findings against source and required GameTests. The newest real Prism `latest.log` from the user did not contain the parkour debug prefixes, so it was used only for ordinary runtime-error inspection and not as proof of route decisions.

Confirmed first-wrong-transition fixes in the currently deployed working tree:

- autonomous run-up no longer declares the edge reached around the launch-cell center; it must reach the actual forward-edge target within 0.10 blocks longitudinally and 0.10 blocks cross-track before TAKEOFF
- replay admission now rejects both four-cell-center jumps hidden by shorter recorded player displacement and demonstrated standing takeoffs whose actor-to-landing distance is actually beyond the 3.5-block replay limit
- demonstrated player-route evidence can rank otherwise viable autonomous routes but cannot promote a route below the planner's minimum real pursuit-progress threshold
- committed routes are bound to the pursued player's UUID, preventing a replacement player from inheriting stale route intent
- active autonomous run-up is reconsidered while it is still grounded/reversible; a real target course turn or target replacement cancels the run-up before takeoff, while the airborne jump remains atomic
- target-turn detection uses the player's predicted motion course when available and an immutable planning-origin positional fallback, so route curvature and shrinking prediction lead do not look like false turns
- when predictor velocity is unavailable at plan time, the first reliable velocity sample seeds the course baseline instead of being treated as a turn
- adapted autonomous hops may rebuild their launch from Named's actual stand while retaining the committed landing intent
- canceling a grounded run-up neutralizes the stale MoveControl target and horizontal velocity rather than letting Named continue toward an abandoned takeoff edge
- starting parkour no longer discards already-confirmed traversal failure evidence; successful landing clears it, while an aborted run-up can reuse it after the required fresh probe instead of restarting the fallback gate

One required GameTest initially failed after the safer edge rule, but the first wrong transition was in the test observer, not production motion: it counted a transient `isOnGround=false` run-up flicker as jump airtime before any TAKEOFF occurred. The test now latches airborne state only after Named physically rises more than 0.15 blocks above canopy feet height, matching the existing single-gap physical-jump acceptance rule. The original 210-tick deadline and intended elevated landing assertions were not relaxed.

Final validation for this deployed working tree:

- `./gradlew.bat build --no-daemon --console=plain`: BUILD SUCCESSFUL in 1m 56s
- JUnit: 442/442 passed, 0 failures, 0 errors, 0 skipped
- required GameTests: 263/263 passed in 1.447 min
- `git diff --check`: clean
- static canopy continuity produced physical APPROACH -> TAKEOFF -> COMPLETE -> retained APPROACH -> TAKEOFF after the observer fix
- moving-canopy pursuit produced a 12-tick first run-up and a 6-tick retained run-up, both followed by physical TAKEOFF/COMPLETE transitions

Deployed artifact:

- path: `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`
- size: 723501 bytes
- SHA256: `82CA9B93B609EDFB4B815098BE52DD856C1C6239BC8B72FA6617C6B41055B413`
- deployed/verified: 2026-09-28 22:32 local time
- active Crossed JAR count after deployment: 1

Backup of the replaced predictive-pursuit artifact:

- `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260928-223216298-crossed-nomad-0.1.0.jar`
- SHA256: `42C14B17554F158B874D2AC8552E0B915D04748E1FF46F812250B4D3B90C9D5D`

Deferred review items are not established bugs and should not be changed without a concrete live/fixture first wrong transition: the axis-aligned run-up-support rectangle on irregular diagonal crowns, synthetic center-to-center arc validation versus the exact live actor launch point, near-limit rising `+1` jumps, and broader cross-Named planner admission/performance coordination.

## 2026-09-29 irregular-canopy alternate-takeoff fix and deployment

The user supplied `TESTING VIDS/test.mp4` plus two canopy screenshots showing Named choosing successful but irrational detours instead of an apparently better nearby jump. The clip's earliest visibly poor route choice is around 0:02-0:03. The matching Prism `latest.log` did not contain parkour debug receipts for that run, so the video was used as symptom evidence rather than as proof of an internal planner branch.

The concrete first wrong transition reproduced in JUnit was in `AutonomousParkourPlanner.Search.expand()`: candidates from different takeoff cells that reached the same landing were collapsed to one preferred source before source-dependent `jumpClear(source, landing)` validation. On an irregular crown, the preferred short-run-up arc could clip leaves or trunk while another edge had a clear arc to the same useful landing. The blocked preferred arc then erased the landing entirely and forced the planner toward a weaker detour.

Current fix:

- candidates are grouped by landing but same-landing takeoff alternatives survive until physical corridor validation
- each landing's candidates retain the existing `compareCandidates` order
- a shared priority queue keeps all unresolved landing groups in global candidate order
- if the preferred arc is blocked, only that landing's next non-rejected takeoff is reinserted into the global queue
- every actual `jumpClear` attempt still consumes the existing per-node check budget; rejected exact launch/landing pairs do not consume corridor budget
- once one takeoff succeeds for a landing, that landing produces one child and no further alternatives are queued
- complete vanilla-path authority, retained-route admission, and physical replay ownership are unchanged by this planner fix

Focused regression:

- `alternateClearTakeoffToSameLandingSurvivesBlockedPreferredArc`: preferred source -> direct landing is physically blocked, an alternate crown edge -> same direct landing is clear, and a weaker detour exists. The old planner chose the wrong source/detour path; the fixed planner selects the clear alternate takeoff to the direct landing.

Final validation on 2026-09-29:

- full JUnit: 443/443 passed, 0 failures, 0 errors, 0 skipped
- required GameTests: 263/263 passed in the clean no-daemon run
- `gradlew.bat build --no-daemon --console=plain`: BUILD SUCCESSFUL in 1m 42s; the build's required GameTest phase again reported all 263 required tests passed
- `git diff --check`: clean
- planner-specific suite: 25/25 passed, including dense-canopy validation-budget coverage and the new alternate-takeoff regression
- independent planner review found no blockers in validation-budget accounting, global candidate ranking, rejection semantics, or vanilla/retained-route integration

Deployed to Prism at 2026-09-29 18:34:13 local time:

- installed path: `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`
- installed size: 725215 bytes
- installed/build SHA256: `F0766B2ACF09AF47E4FF96112C15BFBAEBF05ACE54DB412E39EF18DDCA2208ED`
- replaced SHA256: `82CA9B93B609EDFB4B815098BE52DD856C1C6239BC8B72FA6617C6B41055B413`
- backup: `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260929-183413957-crossed-nomad-0.1.0.jar`
- backup SHA256: `82CA9B93B609EDFB4B815098BE52DD856C1C6239BC8B72FA6617C6B41055B413`
- active Crossed JAR count after deployment: 1

One separate code-path risk remains worth testing with live receipts rather than changing speculatively: a still-valid retained multi-hop route can preempt a newly available shortcut until a normal route invalidator fires. The 2026-09-29 source review proved that path exists, but the reported clip had no parkour debug receipts tying that behavior to this incident, so it was deliberately left unchanged.

## 2026-09-30 irregular-crown frontier/fairness hardening and live Prism validation

The user live-tested the F0766B2A...08ED deployment and reported that the visible canopy behavior was still effectively unchanged. The fresh Prism log materially changed the diagnosis: Named was completing the selected physical jump cleanly, then the planner had no useful continuation from the landing crown and later fallback movement/terrain behavior moved it away again. A temporary partial-vanilla rollback guard was RED/GREEN tested, but independent review correctly identified it as a symptom mask that could strand Named after a legitimate landing; that guard was removed before release.

The additional owning planner defects reproduced and fixed were:

- Irregular-crown takeoff preselection: MAX_TAKEOFFS_PER_NODE=8 kept the current stand plus only seven target-nearest edge cells before landing generation. A useful side edge ranked eighth could therefore be erased before the planner knew that the seven nearer edges had no usable jump. The cap was removed; every runUpClear edge inside the already bounded radius-3 crown reaches candidate generation.
- First-hop frontier truncation: depth-two lookahead previously expanded only the eight best immediate first hops. The planner now keeps all physically validated root first hops (root physical budget remains 24) so a lower-immediate-value staging branch can still reveal the best continuation.
- Static hop-two quotas: depth-two exploration now uses resumable per-branch Expansion state and a work-conserving round-robin. It spends at most 48 physical hop-two checks total and at most 6 per branch, one branch step per round, so unused checks naturally flow to branches that still have candidates.
- Stand-probe exhaustion semantics: the 2048-probe cap remains hard, but planning now distinguishes SAFE, UNSAFE, and UNKNOWN. Budget exhaustion returns UNKNOWN instead of pretending the unprobed cell is unsafe/air. Landing, walkable-area, and run-up admission require SAFE; isEdge and planning gap detection require explicit UNSAFE. Execution-side hopFrom keeps its raw live unbudgeted world checks.

The resulting physical-validation bound remains unchanged:

- root: at most 24 jumpClear checks
- hop two: at most 48 aggregate, at most 6 per first-hop branch
- depths three/four: beam 6 × 6 checks each
- global MAX_JUMP_CHECKS: 144
- global memoized stand probes: 2048

Focused regressions now include:

- irregularCrownKeepsUsefulSideTakeoffEvenWhenCloserEdgesHaveNoJump
- ninthRankedStagingHopStillReceivesDepthTwoLookahead
- wideFrontierReusesUnusedDepthTwoBudgetForViableBranch
- wideFirstHopFrontierDoesNotExhaustStandProbeBudgetDuringPreparation
- blockedLandingAlternatesCannotStarveUntriedClearLandingWithinBudget
- exhaustedStandBudgetCannotInventAGapOnAnActuallySupportedFirstStep

The stand-exhaustion fixture was explicitly observed RED before the tri-state change: after exactly 2048 real stand probes, old code physically validated a jump whose first step was actually supported because budget exhaustion had been treated as air. The same focused test is GREEN after the fix.

Final automated release gate on the exact deployed source:

- clean build: gradlew.bat clean build --no-daemon --console=plain -> BUILD SUCCESSFUL in 1m 37s
- JUnit: 449/449 passed, 0 failures, 0 errors, 0 skipped
- required GameTests: 264/264 passed during the final clean build
- git diff --check: clean
- Semgrep 1.178.0 on the four modified production AI files: 0 findings / 0 errors
- independent Chat On Steroids planner/full-diff reviews: no deployment blockers
- independent Claude Code/Opus read-only release review: NO BLOCKERS

Deployed to Prism at 2026-09-30 00:29:19 local time:

- installed/build size: 729027 bytes
- installed/build SHA256: 8FB2F77770381BA9683414F0A6CC16659ECCC844697F4EFD4EF1432A0CCAA251
- replaced SHA256: F0766B2ACF09AF47E4FF96112C15BFBAEBF05ACE54DB412E39EF18DDCA2208ED
- backup: C:\\Users\\Brandon\\AppData\\Roaming\\PrismLauncher\\instances\\crossed\\crossed-nomad-backups\\20260930-002919494-crossed-nomad-0.1.0.jar
- backup SHA256: F0766B2ACF09AF47E4FF96112C15BFBAEBF05ACE54DB412E39EF18DDCA2208ED
- active Crossed JAR count after deployment: 1

Real Prism + Carpet + MCPFabric live validation was then run in the integrated MCP Test World against that exact installed SHA. The irregular-crown fixture was rebuilt at three separate coordinate anchors. All three runs independently selected the intended non-obvious side takeoff and completed a real physical jump:

- run 1: 1006,100,1008 -> 1008,100,1010, APPROACH -> TAKEOFF -> COMPLETE
- run 2: 1056,100,1058 -> 1058,100,1060, APPROACH -> TAKEOFF -> COMPLETE
- run 3: 1106,100,1108 -> 1108,100,1110, APPROACH -> TAKEOFF -> COMPLETE

Each selected route reported value about 1.19 and planning checks 311/1 (stand/jump). In every run the first terrain-construction receipt appeared only after the tested isolated landing had already completed and the one-hop route reported reason=exhausted. That later construction is an intentional consequence of the synthetic fixture having no elevated continuation between the isolated landing and target; it is not a failure of the side-takeoff acceptance. The original live failure mode -- losing the useful side edge before making the jump -- did not reproduce on the final build.

## Git preservation

The currently deployed build is the 2026-09-30 validated pursuit artifact 8FB2F777...AA251 recorded above. Its gameplay/test changes are validated and deployed but remain uncommitted. Current Git HEAD is 6b20218 (Expand deploy-ready change reporting); the latest committed source-bearing predictive-pursuit milestone remains c8d4c2f (Add predictive parkour pursuit routing).

Latest committed source-bearing commit:
c8d4c2f (`Add predictive parkour pursuit routing`)

GitHub verification:
- repository: `BrodXI/crossedmodminecraft`
- branch: `feature/parkour-pursuit`
- after the final handoff-sync push, `origin/feature/parkour-pursuit` should contain `c8d4c2f` and this deployment/history update; always verify the exact remote HEAD from git rather than relying on an older recorded hash

Local preservation note:
- the malformed untracked memsearch-created `C.../` directory remains local and was intentionally not staged or pushed
- do not delete, clean, or commit it as part of unrelated work

Therefore:

- inspect git diff before touching anything
- preserve the current autonomous-work files
- do not git reset --hard
- do not clean untracked files
- do not checkout over the working tree
- do not assume deployed state equals committed state

Before future commits, verify the intended files, all tests, no accidental generated artifacts, and no unrelated dirty changes.

## How Claude should continue

1. Read HANDOFF.md completely.
2. Run git status --short --branch.
3. Inspect the actual current diff and parkour source before making changes.
4. User messages override this handoff if the user changes direction.
5. For bugs, identify the first wrong transition.
6. Write the smallest regression that proves it.
7. Fix the owning logic instead of masking symptoms.
8. Preserve traversal invariants.
9. Keep the user updated with concrete findings.
10. Auto-deploy genuinely deploy-ready mod-changing updates; do not deploy partial/not-ready work.

## Immediate status at handoff

Branch:
feature/parkour-pursuit

Latest committed source-bearing commit:
c8d4c2fbd7d7ba5a9bceada8904b11e79197c5ba

Working tree:
PRIME-reviewed pursuit fixes, same-landing alternate handling, irregular-crown takeoff expansion, work-conserving multi-branch lookahead, stand-budget tri-state hardening, related regressions/GameTests, and this handoff update are validated and deployed but currently uncommitted; preserve them exactly, and preserve the unrelated malformed untracked C.../ directory

Deployed JAR SHA256:
8FB2F77770381BA9683414F0A6CC16659ECCC844697F4EFD4EF1432A0CCAA251 (729027 bytes, deployed/verified 2026-09-30 00:29 local time)

Active Crossed JAR count in Prism:
1

Latest full build:
successful (gradlew clean build --no-daemon --console=plain, 1m 37s)

Latest JUnit:
449/449 passed

Latest required GameTests:
264/264 passed

Latest required GameTest runtime:
1.074 min in the final clean build

Current next goal:
the final 8FB2F777...AA251 build has already passed three synthetic live Prism irregular-crown repetitions. The next meaningful gameplay evidence should come from the user's natural moving tree-canopy chase rather than more speculative planner changes. If a remaining failure appears, pair video time with the terrain/parkour debug log, identify the first wrong transition, then RED-first fix only that owner.

That is the state to continue from.

### 2026-10-01 00:51 planner/execution consistency and beam-diversity deployment

- Reconciled the pass from installed `C9D88EE8477056066ED6D04C3CB1DC98D28AF46032A82AF5ED4DA33C09522343` (737,132 bytes), exactly one active Crossed JAR. The intentionally dirty tree was preserved and the malformed untracked directory remained untouched. Runtime checks found no game; only the Gradle MCP helper Java process was present before heavy work.
- Proved the late-audit root mismatch RED: stand-center planning admitted an elevated first hop while Named's real off-center swept body path could not reach that takeoff, allowing the impossible elevated route to crowd out a clear lower alternative.
- Added `AutonomousParkourPlanner.View.firstHopExecutable(...)` and root-only world preflight inside the existing bounded candidate loop. The preflight mirrors live replay admission instead of loosening jump/collision/support rules, so a bad first-hop candidate is rejected before route policy can suppress its executable alternative.
- Found a sibling imperfect-landing contract mismatch: replay deliberately permits immediate TAKEOFF when run-up support is unavailable but the actor is already within launch radius, while the new preflight rejected every `runUpClear=false` case and commit validated from the unreachable takeoff edge. Added `parkourValidationOrigin(...)`; preflight now uses a temporary replay admission check, and both preflight/commit validate from the takeoff edge only for a real supported run-up, otherwise from Named's actual pose.
- Added deterministic regressions `offCenterBlockedElevatedRunUpCannotCrowdOutClearDropAlternative` and `blockedRunUpImmediateTakeoffValidatesFromActorsActualPosition`.
- Adversarial beam review found a separate first-wrong-transition: one dead-end elevated prefix could occupy the only elevation-preservation slot and prune the viable sideways multi-hop continuation, authorizing a closer drop. A stronger three-hypothesis fixture proved that a fixed quota of two was still insufficient.
- Final beam rule remains bounded at width 6 but preserves distinct all-elevated first-hop hypotheses up to `BEAM_WIDTH - 1`, explicitly reserving one fallback slot while maximizing elevated route diversity until the next bounded layer can reveal which sub-threshold prefix actually continues. Regressions: `deadEndElevatedPrefixCannotPruneOnlyViableElevatedContinuation` and `thirdElevatedHypothesisCanOwnOnlyBoundedContinuation`. Existing same-first-hop third-sibling coverage remained green and was not reworked.
- Existing adversarial suites for diagonal/sideways swept run-ups, irregular crowns, fractional supports, moving-target cutbacks/reversals, route commitment/replay, multi-hop elevated pursuit, and drop-vs-elevated choices remained green. No canopy/frontier work was reopened without new evidence.
- Final validation on the actual release source: focused planner/traversal/commitment/replay/predictor suites green; full JUnit `477/477`; Semgrep `0 findings` on the five production parkour AI files; `git diff --check` clean; standalone required GameTests `266/266`; final `clean build` successful in `1m44s` and again passed `266/266` GameTests.
- An intermediate artifact `7DC2616665623BE9273A7F98C924A31805AF86EC2EF0604F9296B845B88589AB` (738,275 bytes) was briefly deployed after the first complete gate. A late worker report then produced the stronger three-elevated-hypothesis RED, so that artifact was treated as intermediate, not final. Its backup before final replacement is `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-005125898-crossed-nomad-0.1.0.jar`, hash verified equal to `7DC26166...`.
- The original `C9D88EE8...` build was backed up before the intermediate deployment at `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-004606753-crossed-nomad-0.1.0.jar`, hash verified equal to `C9D88EE8...`.
- Final deployed artifact: `17D0D29C2EF6BA682514D04C7BACB012925603C01B83F75BC3CED8C8408D5950`, 738,278 bytes. Build and installed hashes match and final active Crossed JAR count is exactly 1.

### 2026-10-01 01:44 live pursuit, thin-support admission, and elevated-beam diversity deployment

- Resumed from the installed `17D0D29C2EF6BA682514D04C7BACB012925603C01B83F75BC3CED8C8408D5950` artifact with exactly one active Crossed JAR. The intentional dirty pursuit tree was preserved and the malformed untracked `C.../` path remained completely untouched.
- Before changing the installed artifact, ran a fresh real Prism pursuit in `MCF Test World` on a three-crown unsupported-gap fixture. Named selected a two-hop planned route `3,100,-1 -> 6,100,-1 -> 12,100,1`, completed the first physical jump, retained the second hop, then completed the second physical jump. Fresh `latest.log` showed `APPROACH -> TAKEOFF -> COMPLETE` for both hops with no replay abort or construction before the tested route completed. A target cutback/teleport was also injected afterward; it produced no new consequential parkour failure.
- Fresh current-source adversarial audit found one new beam first-wrong-transition distinct from the resolved third-sibling case: a width-6 all-elevated beam could be saturated by redundant siblings from already-represented first hops and prune a lower-ranked distinct elevated first-hop hypothesis that owned the only good bounded continuation. Added deterministic regression `redundantElevatedSiblingsCannotCrowdOutDistinctElevatedFirstHop`. Owner fix keeps the beam width unchanged, preserves distinct elevated first-hop hypotheses up to `BEAM_WIDTH - 1`, evicts the worst redundant elevated sibling before sacrificing the fallback slot, and updates diversity counts only after a candidate is actually admitted. Adjacent five-distinct-first-hop saturation probing stayed green.
- Fresh replay audit found a separate fractional-support admission mismatch: supported run-up admission still used the legacy integer launch-cell Y for its 4.5-block locality gate, so a carpet-height actor at `7.0625` could be rejected despite world-backed run-up geometry proving the approach safe. Added regression `thinSupportRunUpAdmissionUsesWorldBackedSurfaceClearance`. Owner fix keeps the physical envelope and `MAX_VERTICAL_ERROR` unchanged; the run-up locality gate is now horizontal-only because `runUpClear` is already the world-backed support/body-path/step-height proof. Direct takeoff proximity remains surface-height-aware.
- Rechecks confirmed the earlier fractional target predictor, active-run-up normalization, imperfect thin-support landing, moving-target recent-course cutback, and blocked-run-up immediate-takeoff findings are already fixed in current source. No stale canopy/frontier or old third-sibling issue was reopened.
- Final validation after both new fixes: focused regressions green; full JUnit **482/482** with 0 failures/errors; Semgrep `--config auto` on the five production parkour AI files **0 findings**; `git diff --check` clean; standalone required GameTests **266/266** in 1.200 min; final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 1m47s and again passed all **266/266** required GameTests.
- Final remapped JAR: `1AB69BD575A43752FA7AADF288AFD606D44D35DABB907CAA48282DABA40F603B`, 739,448 bytes. It differs from `17D0D29C...`, so deployment was warranted. The old installed JAR was backed up to `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-014401462-crossed-nomad-0.1.0.jar`; backup SHA-256 was verified exactly `17D0D29C2EF6BA682514D04C7BACB012925603C01B83F75BC3CED8C8408D5950`. Installed SHA-256 now equals `1AB69BD575A43752FA7AADF288AFD606D44D35DABB907CAA48282DABA40F603B`, and exactly one active Crossed JAR remains.
- Post-deploy runtime smoke verification launched the Prism `crossed` instance successfully. Fresh `latest.log` recorded `Initializing Crossed Nomad client` and loaded `crossed_nomad` in the resource manager; the game reached normal client startup without a mod-load failure, then was closed cleanly.

### 2026-10-01 02:15 cutback, imperfect-landing, run-up-step, and deep-beam deployment

- Resumed from installed `1AB69BD575A43752FA7AADF288AFD606D44D35DABB907CAA48282DABA40F603B` (739,448 bytes), exactly one active Crossed JAR. The intentional dirty pursuit tree was preserved and the malformed untracked `C.../` path remained completely untouched.
- Fresh real Prism survival pursuit first stressed the newest runtime contracts. A debug Named continuously pursued through a sustained W -> A -> D course sequence, exercising a 90-degree cutback followed by a 180-degree reversal without losing the pursuit objective. A separate unsupported-gap fixture landed on a bottom-slab fractional support and logged `APPROACH -> TAKEOFF -> COMPLETE` with no replay abort. A broader irregular two-hop fixture then completed a raised leaves landing followed by a fractional slab landing; the retained second hop started immediately after the first `COMPLETE`, and both hops completed without construction/breach.
- RED-first replay audit found that nominal-link invalidation could preempt a physically safe neighboring imperfect touchdown after the actor had already been airborne. Added `imperfectNeighborLandingCompletesWhenNominalSupportDisappearsAtTouchdown`. `PlayerParkourReplay.tick` now keeps expiry and in-flight invalidation strict but allows a grounded, finite world-resolved actual stand to classify the touchdown before stale nominal support can force `ABORT`.
- RED-first predictor audit found a one-tick lateral velocity spike could age into a false >75-degree recent-course turn after two ticks back on the committed heading. Added `oneTickLateralNoiseCannotAgeIntoAFakeRecentTurn`. `recentVelocity` now requires the two latest motion segments to be individually reliable and directionally consistent at the existing 75-degree semantic threshold before exposing a reversible-course signal; smooth prediction remains unchanged.
- RED-first run-up geometry audit proved a reachable 0.5-block slab-to-full-block step was rejected because generic sampled body poses treated the next support riser as an obstruction. Added required GameTest `reachableSlabToBlockRunUpStepIsNotAFalseCollision`, which failed on the old behavior. Run-up validation now carries exact DDA support cells and real stand heights into the exact swept-body check, exempts only each traversed cell's proven support collision, and conservatively rejects other swept collisions. The old path-global support-height exemption was removed; jump physics, support safety, and body footprint were not loosened.
- RED-first deep-beam audit found depth >= 3 discarded unused per-layer validation budget: with one surviving beam node, six blocked closer candidates hid the seventh physical candidate that owned the only bounded elevated continuation, authorizing a lower drop. Added `deeperLayerReusesUnusedBeamBudgetForSeventhElevatedCandidate`. Deeper expansion is now work-conserving under the same fixed `BEAM_WIDTH * MAX_DEEP_CHECKS_PER_NODE` layer budget: every beam node receives its historical fair share first, then unused checks are reused round-robin. Beam width and `MAX_JUMP_CHECKS` remain bounded and unchanged.
- Adjacent audits found no new distinct beam-diversity/retention failure after excluding already-resolved third-sibling/diversity families. The old off-center root mismatch remained protected by root `firstHopExecutable` preflight and was not reopened.
- Final release validation on the resulting source: full JUnit **485/485** with 0 failures/errors/skips; Semgrep `--config auto` on the five production parkour AI files **0 findings**; `git diff --check` clean; standalone required GameTests **267/267** in 1.068 min; final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 1m38s and again passed all **267/267** required GameTests.
- Final remapped JAR: `EF422A92EEFF715038A0258C5BB0F76334CF213823A9D6E90318BB51B2DEC5AC`, 739,865 bytes. It differs from `1AB69BD5...`, so deployment was warranted. The prior installed JAR was backed up to `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-021458638-crossed-nomad-0.1.0.jar`; backup SHA-256 was verified exactly `1AB69BD575A43752FA7AADF288AFD606D44D35DABB907CAA48282DABA40F603B`. Installed SHA-256 now equals `EF422A92EEFF715038A0258C5BB0F76334CF213823A9D6E90318BB51B2DEC5AC`, and exactly one active Crossed JAR remains.
- Post-deploy smoke launch at 02:15 loaded the new Prism `crossed` client successfully. Fresh `latest.log` recorded `Initializing Crossed Nomad client` and `crossed_nomad` in the resource manager; no Crossed mod-load failure occurred, then the smoke client was closed.

### 2026-10-02 broad parkour hardening and deployment

- Resumed from installed `EF422A92EEFF715038A0258C5BB0F76334CF213823A9D6E90318BB51B2DEC5AC` (739,865 bytes), exactly one active Crossed JAR. The intentional dirty pursuit tree was preserved throughout and the malformed untracked `C.../` path remained completely untouched.
- A broad parallel audit covered target prediction/cutbacks, replay touchdown semantics, retained-route replanning, bounded beam search, irregular run-up geometry, natural-vs-terrain priority, jump execution, and adversarial coverage. The resulting matrix exercised 33 parkour scenarios rather than reopening already-fixed historical cases without new evidence.
- Replay touchdown hardening now rejects a catastrophic miss that lands many blocks below the intended canopy even when X/Z is still inside the nominal landing radius. Valid one-cell-short, fractional-height, neighboring-safe-support, and nominal-support-disappears-after-takeoff touchdowns remain accepted.
- Retained autonomous routes now use the predictor's first reliable recent course signal for commitment/replan decisions. A sustained 90-degree cutback can therefore invalidate the next still-reversible retained hop as soon as the recent course is reliable instead of waiting an extra tick for the longer smoothed velocity window.
- Hop-two planner exploration is work-conserving under the existing fixed 48-check layer budget: each first-hop branch receives its fair initial share, then unused checks can reach candidate 7+ on surviving branches instead of being stranded behind an obsolete per-branch ceiling. Global route/jump budgets remain bounded.
- Grounded parkour stand resolution is now height-aware. On a mixed-height footprint, the resolver chooses the safe support whose real surface height matches the actor before using horizontal proximity, preventing a thin center support from overriding the neighboring full-height surface actually carrying Named.
- Newly viable natural parkour may preempt a pending *reversible* terrain task. The pending task is retained until parkour actually returns `APPROACH`/`TAKEOFF`; only then does the existing parkour commit path cancel it. The short failed-plan cache is bypassed while reversible terrain is pending so newly appeared geometry is not hidden. Atomic construction jump/landing, breach settlement, and committed opening-fall phases remain fenced by their existing top-of-tick returns.
- Required regression `newlyViableParkourRetiresPendingConstructionBeforeMutation` intercepts a live bridge `WINDUP`, opens a parkour-only canopy continuation, and checks the first admitted fresh probe. The final run logged `probe=FAILED`, `TraversalCancel reason=autonomous-parkour-start`, then parkour `APPROACH`/`SELECTED` on the same tick with the build budget unchanged.
- Run-up collision validation now keeps the exact 2-D Minkowski obstacle sweep but computes body Y from the real support shapes physically under Named's footprint at each path interval. This fixes reachable rising/descending half-block transitions without letting a stair's logical cell raise the body before its high tread is actually overlapped. RED receipts: the corrected rising local-height fixture produced exactly 1 required failure out of 269 tests before its owner fix; the descending diagonal straddle fixture produced exactly 1 required failure out of 270; the partial-shape stair fixture produced exactly 1 required failure out of 271. The final shape-aware implementation passes all three plus the earlier thin-obstacle and slab-to-block regressions.
- Independent support-interval review confirmed the final rule: exact horizontal obstacle clipping, support intervals derived only from collision boxes whose absolute top equals the resolved stand surface, and the maximum stand height among simultaneously overlapped real supports. No tolerance widening or safety relaxation was added.
- One intermediate required GameTest failure in the existing sealed-oak-funnel targeting fixture was investigated read-only. The run-up changes execute after vanilla fresh-path classification and could not cause its `probe=USABLE` first transition; the unchanged test passed repeated reruns, including both final release gates. No production change was made for that one-off fixture/timing result.
- Final validation on the exact deployed source: full JUnit **490/490** with 0 failures/errors/skips; Semgrep 1.178.0 `--config auto` on the five production parkour AI files **0 findings**; `git diff --check` clean; standalone required GameTests **271/271** (`BUILD SUCCESSFUL` in 1m53s); final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 2m15s and again passed all **271/271** required GameTests while rebuilding/remapping from scratch.
- Final remapped JAR: `B731F677D99D576F50DE07D1802E5D938BAA8A92708453A556C0348BD0276304`, 742,765 bytes. The replaced installed SHA was `EF422A92EEFF715038A0258C5BB0F76334CF213823A9D6E90318BB51B2DEC5AC`. Backup: `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261002-161353622-crossed-nomad-0.1.0.jar`; its SHA-256 was verified exactly equal to the replaced artifact. Installed SHA-256 now equals `B731F677D99D576F50DE07D1802E5D938BAA8A92708453A556C0348BD0276304`, installed size is 742,765 bytes, and exactly one active `crossed-nomad*.jar` remains.
- Post-deploy Prism smoke launched the `crossed` instance against that exact installed JAR. Fresh `latest.log` recorded `crossed_nomad 0.1.0`, `Initializing Crossed Nomad client`, and `crossed_nomad` in the resource manager. The only matching exception text was an unrelated Sodium-options class warning; there was no Crossed mod-load error. The smoke Minecraft and Prism processes were then closed cleanly.

### 2026-10-02 parkour quality pass (Claude Code; source/tests only, NOT deployed)

Worked on the existing dirty pursuit tree from installed `B731F677D99D576F50DE07D1802E5D938BAA8A92708453A556C0348BD0276304`; nothing was reset/stashed and the malformed untracked `C.../` path was untouched. No JAR was built for deployment or installed; CoS owns review and deployment of this pass.

Four first-wrong-transition defects were reproduced RED, fixed at the owning logic, and proven GREEN:

- **Planner root/node budget starvation** (`AutonomousParkourPlanner.Search.Expansion`): in a layered canopy more than 24 closer lower landings consumed every root corridor check, so the only elevated staging hop was never validated and a 2-block drop was authorized under a level target (RED: route `(1,10,0)->(5,8,0)`, exactly 24 checks). The symmetric case (many blocked canopy landings) starved the only viable drop and returned no route. While the target is level/higher, non-descending and descending landing hypotheses now alternate for the same unchanged per-node check budget. Regressions: `denseLowerCanopyCannotStarveRootBudgetBeforeElevatedStagingIsValidated`, `blockedElevatedLandingsCannotStarveTheOnlyViableDropUnderALevelTarget`; inverse `lowerTargetDoesNotReserveRootChecksForElevatedLandings`.
- **Deliberate-descent run-up thrash** (`ParkourRouteCommitment.reconsiderActiveRunUp`): a descent the planner chose while the target was already level (no bounded elevated continuation) was invalidated with `REPLAN reason=elevation` on the first APPROACH tick, re-selected, and invalidated again every tick, so Named never took off. RED GameTest receipts: `SELECTED -> REPLAN elevation phase=APPROACH -> SELECTED` on consecutive ticks. The elevation reconsideration now fires only when the target has risen to the crown since the route was planned. Regressions: JUnit `plannedDescentUnderALevelTargetIsNotReinvalidatedDuringItsOwnRunUp`, required GameTest `namedCrewCommitsToDeliberateDescentUnderLevelTargetWithoutRunUpThrash`.
- **Run-up across a reachable half-block step-down aborted** (two consecutive transitions): (a) live `isParkourRunUpClear` seeded support cells only from the actor's center cell, so while the footprint still rested on the higher block behind, the exact sweep placed the body at slab height inside that block (ABORT 4 ticks into the run-up); (b) after (a), replay judged the 0.5 free fall against the last grounded floor (ABORT at the third fall tick, `vy=-0.304`). Fixes: live run-up validation also treats safe same-level stand cells under the current footprint (step-reachable from the path) as proven support; the goal now passes the lowest world-proven support of the remaining clear run-up to `PlayerParkourReplay.tick`, whose fall tolerance uses `min(grounded floor, proven support)`. Unproven callers keep the old contract. Regressions: required GameTest `namedCrewRunUpSurvivesReachableHalfBlockStepDown`; JUnit `airborneHalfBlockStepDownOntoProvenRunUpSupportIsNotAFall`, `fallBelowTheProvenRunUpSupportStillAborts`, `unprovenStepDownKeepsTheGroundedFloorTolerance`.
- **Thin-support run-up triggered a premature vanilla jump** (`CrossedTraversalGoal.steerParkourRunUp`): the run-up steered to the logical feet-cell Y; on carpet-height support that target sits ~0.94 above the real surface, so vanilla `MoveControl` jumped ~0.5 block before the takeoff edge with no replay TAKEOFF. The run-up now steers at the launch's real surface height (identical for full blocks). Regression: required GameTest `namedCrewRunUpOnThinSupportDoesNotTriggerPrematureVanillaJump`.

Validation on the final source: full JUnit **497/497** (0 failures/errors/skips); final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 1m50s with all **274/274** required GameTests (271 previous + 3 new); Semgrep 1.178.0 `--config auto` on the five production parkour AI files **0 findings / 0 errors**; `git diff --check` clean. Each new GameTest was observed RED in a full required run before its fix (exactly 1 required failure each); the planner and commitment JUnit regressions were observed RED before their fixes.

Recorded, intentionally not changed (need CoS/user decision or in-world evidence):

- while a reversible terrain task is pending, the failed-plan cache is bypassed and exact terrain work probes every tick, so a full bounded parkour search can run on every grounded tick of construction (deliberate earlier trade-off for immediate detection of newly viable parkour)
- `isParkourLinkPhysicallyValid` simulates constant 0.48 b/t horizontal speed that arrives early then drops vertically; vanilla 1.21.1 applies takeoff-tick ground friction (0.546 on leaves) and 0.91/tick air drag, so the validated swept volume differs from the real arc
- demonstrated player links still preempt a retained autonomous route and are not subject to the elevated-continuation rule (unchanged policy)

### 2026-10-03 00:06 parkour follow-up fixes and deployment (user-directed)

The user asked Claude Code to fix the four open items from the 2026-10-02 pass and then deploy. Each item was reproduced RED (in-world where relevant) before its owner-level fix:

- **Elevation re-plan baseline per hop** (`ParkourRouteCommitment`): the run-up elevation re-check now compares against the target height when the *active hop* was decided (route commit for the first hop, `onHopStarted(now, target)` for retained hops) instead of the route-level plan target. Regression: `targetRisingAfterARetainedDescentWasAcceptedReplansItsRunUp`.
- **Demonstrated jumps vs autonomous route intent** (`CrossedTraversalGoal.tryStartParkourReplay`): order is now retained autonomous hop (no fresh search) -> demonstrated jumps -> fresh planning -> deferred demonstrated descents. A demonstrated jump that descends while the predicted player is level/higher is deferred behind Named's own planning (same rule as autonomous routes). Required GameTests: `demonstratedDescentDoesNotPreemptElevatedContinuationUnderLevelTarget` (RED: replayed drop to the lower crown), `retainedAutonomousRouteContinuesBeforeUnrelatedDemonstratedLink` (RED: TAKEOFF onto a side crown with no SELECTED right after hop-1 COMPLETE). JUnit `demonstratedDescentIsDeferredOnlyWhileThePlayerIsLevelOrHigher`.
- **Search cost during construction**: new `util.ParkourTerrainRevision` records per-chunk-section block-change revisions via `ServerWorldParkourTerrainRevisionMixin` (HEAD of `ServerWorld.onBlockChanged`; entries dropped on chunk unload). A failed parkour search now remembers the revision and loaded-chunk count of the region it actually probed and is reused only while those are unchanged (plus the existing 10-tick/2-block keys). The pending-terrain cache bypass was removed. Required GameTests: `unchangedGeometryDoesNotRepeatParkourSearchEveryConstructionTick` (RED: 24 searches in a 60-tick construction window, allowed 14) and `serverBlockChangesAdvanceParkourTerrainRevisionOnlyWhereTheyHappen`; the existing `newlyViableParkourRetiresPendingConstructionBeforeMutation` contract stayed green. JUnit `ParkourTerrainRevisionTest` (3).
- **Jump validation uses vanilla-faithful motion** (`CrossedTraversalGoal.simulateParkourJump`, used by `isParkourLinkPhysicallyValid`): replaces the constant-speed arc with Named's real 1.21.1 order (replay velocity + MoveControl input, jump, 0.98 forward damping, ground input/friction on the takeoff tick, 0.02 air input and 0.91 drag after, vanilla block collision on Named's real box, head bump zeroes only vertical velocity, airborne side contact zeroes only that component). Acceptance mirrors replay COMPLETE (`PlayerParkourReplay.touchdownCompletes`). Six required sim-vs-reality GameTests compare predicted and real touchdown (level 3, level 4 run-up, -2 drop, +1 rise, diagonal, and a branch just past the crown edge) within 0.25 blocks / 1 tick. Required GameTest `namedCrewTakesFourCellJumpUnderBranchAboveLandingEdge` was RED on the old arc (rejected a clear jump; Named began PLACE_BRIDGE). An offline model's claim that the old arc approved a head-bump fall was disproven in-world (the real jump lands) and was not used as evidence.
- Consequence: two mixed-roof terrain fixtures now see Named bridge two cells and cross the last open cell under their feet+2 ceiling with a real head-bump hop (one fewer support). Their `supports >= 7` floor now also accepts exactly 6 only when that cell stayed open and Named made an autonomous parkour start; every structural support assertion is unchanged.
- Flake observed once: `descendingDiagonalRunUpKeepsHigherSupportUntilCleared` failed in one run with an unchanged code path and passed on every later run (arena-isolation flake class).

Validation on the deployed source: full JUnit **502/502**; final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 4m10s with all **285/285** required GameTests; Semgrep 1.178.0 `--config auto` on the 8 changed production files **0 findings / 0 errors**; `git diff --check` clean.

Deployment: remapped JAR `build/libs/crossed-nomad-0.1.0.jar`, **753,284 bytes**, SHA-256 `43EE76866CC521CCA9118F2898C4FB1799B8D1CDA11297420C076718045D9E66`. Replaced active SHA-256 `B731F677D99D576F50DE07D1802E5D938BAA8A92708453A556C0348BD0276304`; backup `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261003-000609727-crossed-nomad-0.1.0.jar` verified equal to that hash. Installed hash equals the build and exactly one active `crossed-nomad*.jar` remains. No Minecraft client was running during the swap. No live gameplay with this build has been observed yet.

### 2026-10-04 live canopy acceptance of the 43EE7686 deployment

- Preserved and pushed the previously uncommitted milestone before live testing. Source/tests/resources are commit `8f32871` (`Preserve Crossed movement and parkour milestone`), movement/deployment documentation is `5034b8b`, and external-agent workflow documentation is `06bf2be`. The malformed untracked `C.../` path remains local and untouched.
- Verified the live Prism process was the `crossed` instance and that its installed JAR still matched SHA-256 `43EE76866CC521CCA9118F2898C4FB1799B8D1CDA11297420C076718045D9E66`, 753,284 bytes.
- Clean acceptance fixture: eight separate 7x5 persistent-oak-leaf crowns at one common height, each separated by one unsupported air column. The player started four crowns ahead, moved east across the remaining crowns without attacking, and stayed on the final crown. A single terrain-debug-tagged Named Crossed began on crown one and pursued across the full chain.
- The clean run showed no canopy defect. Named used physical autonomous parkour repeatedly, reached the player on the final crown, and never started construction or breach work. Representative receipts were: `SELECTED` tick 48413 -> `TAKEOFF` 48422 -> `COMPLETE` 48434; `SELECTED` 48444 -> `TAKEOFF` 48453 -> `COMPLETE` 48465; `SELECTED` 48475 -> `TAKEOFF` 48482 -> `COMPLETE` 48494; later hops likewise completed through the final `SELECTED` tick 48675 -> `TAKEOFF` 48684 -> `COMPLETE` 48696 at `1054,121,1002`. No `ABORT` was observed in the accepted route, and the terrain receipts remained `constructionStarts=0 breachStarts=0`.
- The player was still on the final canopy at the post-run position check, approximately `1054.986,121.0,1002.513`. Because the accepted run contained no wrong transition, no Claude Code defect brief was created.
- Local acceptance evidence is retained as `Crossed Nomad canopy acceptance FINAL2 2026-10-04 0216.mp4` (60.000 s, 235,438 bytes, SHA-256 `0A127727F3487A6D4869AD4E29B580B4779A6D0E2010DF6164C80480DDE1C205`) and a frozen copy of that run's `latest.log` (466,290 bytes, SHA-256 `90F94CED2C90711371613FCEB4C9D5DE3A66B3BEDCDC7D6F84BEC27C10155196`). Runtime videos/logs remain local and are not committed.
- Next useful live stress topology: irregular crowns with a diagonal cutback and thin/partial supports. If that remains clean, stress a stale demonstrated link against a still-valid autonomous continuation.
- Revisited the one-off `descendingDiagonalRunUpKeepsHigherSupportUntilCleared` flake. Current evidence does not justify fixture-isolation changes: it has a unique batch ID, is an immediate deterministic reflective geometry assertion with no tick timing, and its x/z footprint and collision sweep sit well inside the explicit-air 32x16x16 `large_empty` template. It failed once and passed every rerun. If it recurs, first instrument the exact unexpected collision block/state and sampled support map before changing the fixture or production behavior.

### 2026-10-04 P1 HostileEntity base migration deployment and same-world acceptance

- Promoted the already-reviewed P1 source from the final zombie-based `43EE7686...` deployment to the Crossed-owned base: `Crossed extends HostileEntity`, `AbstractCrossedEntity` is gone, and the client uses the Crossed-owned `BipedEntityModel`/model layers rather than zombie model types. Crossed explicitly retains its archetype equipment/enchantment initialization and loot-pickup policy while zombie-only door-breaking, reinforcement/stat modifiers, baby/jockey state, drowned conversion state, seasonal equipment, fire-on-hit, zombie sounds, and related zombie subsystem behavior are absent.
- Exact pre-deploy gate on the installed source candidate: `.\gradlew.bat clean build --no-daemon --console=plain --max-workers=2` -> **BUILD SUCCESSFUL in 3m28s**; JUnit **502/502** with 0 failures/errors/skips; required GameTests **293/293**; `git diff --check` clean. Remapped candidate `build/libs/crossed-nomad-0.1.0.jar` was **759,028 bytes**, SHA-256 `459CC8CE7587E4186FE5FC7DC2626A103D75F7E2A5F87E5D625C87F7D2EC2C1F`.
- Before replacement, launched the still-installed zombie-based `43EE76866CC521CCA9118F2898C4FB1799B8D1CDA11297420C076718045D9E66` build and created a real migration fixture in `New World (66)`: one persistent tagged Scattered/Pack/Hunter/Named Crossed with distinct health 11/12/13/14. Their old saved data visibly contained zombie-only `IsBaby`, `CanBreakDoors`, `InWaterTime`, and `DrownedConversionTime` fields.
- Replaced JAR backup: `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261004-124156107-crossed-nomad-0.1.0.jar`, SHA-256 verified equal to the replaced `43EE7686...` artifact. Installed/build SHA-256 now both equal `459CC8CE7587E4186FE5FC7DC2626A103D75F7E2A5F87E5D625C87F7D2EC2C1F`; installed size is 759,028 bytes and exactly one active `crossed-nomad*.jar` remains.
- First same-world load under the new base preserved every marker's exact UUID, archetype/tag, health, build budget and Crossed state. Scattered remained UUID `[-180150638,-671003319,-1838713648,-751870692]` / health 11; Pack `[1430461488,-169197539,-1336156969,1329790258]` / health 12; Hunter `[-1507708602,-1167899574,-1116285169,444217767]` / health 13; Named `[-1330560064,535316228,-1922064259,607215459]` / health 14. The zombie-only `IsBaby`, `CanBreakDoors`, `InWaterTime`, and `DrownedConversionTime` fields were absent from the new serialization.
- Saved and quit under the migrated build, reopened `New World (66)` a second time, and re-read all four marker UUIDs. Every UUID still matched the original old-JAR entity, proving the conversion survives a new-format save/reload cycle rather than only loading transiently. The new client/renderer loaded normally without a Crossed mod-load failure.
- Minecraft was cleanly saved and closed after acceptance. P1 is complete and deployed; P2 (`CrossedMotionModel` extraction with no intended gameplay change) is now unblocked.

### 2026-10-04 P2 CrossedMotionModel extraction and deployment

- P2 is complete as a behavior-neutral ownership extraction. New `CrossedMotionModel` now owns the deployed parkour jump simulator, commanded-speed floor, horizontal takeoff seed/limits, reach envelope, jump-velocity calculation, and the immutable scalar motion profile used by prediction. `CrossedTraversalGoal` remains the sole purposeful movement authority and calls the model for physical link validation and live takeoff inputs. `PlayerParkourReplay` retains its bounded replay/timing state, takeoff-edge geometry, and touchdown decision state, but no longer owns an independent horizontal takeoff/reach formula.
- No sprint jump, climb, hang, mantle, controlled drop, teleport/snapping, planner-priority/budget change, client tracking, animation work, or base-class work was introduced. `AutonomousParkourPlanner`, `ParkourRouteCommitment`, and `PursuitTargetPredictor` have no P2 diff. The six existing simulator-vs-real fixtures keep their original geometry and acceptance tolerances (XZ <= 0.25, Y <= 0.05, tick delta <= 1), and `namedCrewTakesFourCellJumpUnderBranchAboveLandingEdge` remains unchanged.
- RED-first receipt: before the production model existed, `compileGameTestJava` failed with 12 expected `cannot find symbol` errors for `CrossedMotionModel`. The direct model tests added for P2 are `motionModelAcceptsClearArcAndRejectsCollisionBlockedTwin` and `motionModelPredictionDoesNotMutateNamedOrWorld`; the purity fixture starts from live non-idle navigation/MoveControl state and verifies actor motion state, sprint/on-ground/yaw/pitch/movement speed, build budget, navigation path/target/request revision, MoveControl target/speed, and the fixture blocks are unchanged by prediction.
- Validation on the exact deployed source: full JUnit **502/502** with 0 failures/errors/skips; standalone required GameTests **295/295**; Semgrep 1.178.0 `--config auto --error` on the three changed production AI files **0 findings**; `git diff --check` clean; final `.\gradlew.bat clean build --no-daemon --console=plain --max-workers=2` exited 0 and again passed all **295/295** required GameTests. An earlier intermediate full GameTest invocation reproduced the previously recorded one-off `descendingDiagonalRunUpKeepsHigherSupportUntilCleared` arena/geometry flake as the only failure (294/295); diagnostic-only failure-description instrumentation was added without changing its assertion or production behavior, and both the immediate full rerun and final clean-build run passed it unchanged.
- Independent CoS review against `ee8f75a` found no P2 behavior-neutrality blocker: the simulator's numerical constants and update order remain equivalent, prediction and live execution share the model-owned horizontal takeoff seed and commanded-speed floor, touchdown resolution/acceptance is equivalent, no duplicate horizontal physics owner remains, and there is no planner-policy scope expansion.
- Deployment replaced P1 SHA-256 `459CC8CE7587E4186FE5FC7DC2626A103D75F7E2A5F87E5D625C87F7D2EC2C1F` with the exact tested remapped `build/libs/crossed-nomad-0.1.0.jar`, **766,068 bytes**, SHA-256 `AC47C676990AD7B65EB06F10BC27BFD53ED82943BECE7F8539D766FA031EE37E`. Backup `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261004-133829389-crossed-nomad-0.1.0.jar` was hash-verified equal to the replaced P1 artifact. Post-copy verification found exactly one active `crossed-nomad*.jar`, with installed hash equal to the tested candidate.
- Live client smoke launched the real Prism `crossed` instance under Fabric Loader 0.19.5. The deployed build logged both `Initializing Crossed Nomad` and `Initializing Crossed Nomad client`, completed resource/renderer startup, and reached the normal client state. A background Mod Menu update-checker `ConcurrentModificationException` was unrelated to Crossed and did not stop startup. Because another game was foreground, no controls were stolen to re-drive an in-world fixture; representative parkour, collision/touchdown fidelity, and the branch/no-construction behavior were instead exercised in both green 295-test runtime gates immediately before deployment. Minecraft was then closed cleanly (`Stopping!`) and the installed JAR remained SHA-256 `AC47C676...EE37E` with active count 1.
- Expected player-visible difference from the prior P1 build: **none**. Jumps, takeoff momentum, collision/touchdown decisions, and planner priorities are intended to feel identical. The practical change is architectural: prediction and execution now have one Crossed-owned physics source of truth so later movement phases can extend it without two formulas drifting apart.
