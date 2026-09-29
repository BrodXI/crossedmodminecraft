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
c3a82723361696e05337cf4e7128e17ed029f4df

Short source commit:
c3a8272

Commit message:
Prevent autonomous parkour ping-pong

The autonomous parkour source and tests up to `c3a8272` are committed and pushed to `origin/feature/parkour-pursuit`.

IMPORTANT (2026-09-28 evening): the pursuit route milestone described in "Pursuit route milestone" below is implemented, validated and deployed to Prism, but its source is still UNCOMMITTED in the local working tree on top of `95bcdd4` (`Add Opus parkour architecture brief`). Commit it before any branch switch or cleanup.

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

## Git preservation

The deployed build is the pursuit route artifact 42C14B17... recorded above. It contains the order-independence fix, the successful-hop anti-ping-pong fix and the pursuit route milestone. The pursuit route milestone source is committed locally as `c8d4c2f` (`Add predictive parkour pursuit routing`).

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
pursuit route milestone implemented, validated, deployed, and committed; only this handoff sync remains before the final push

Deployed JAR SHA256:
42C14B17554F158B874D2AC8552E0B915D04748E1FF46F812250B4D3B90C9D5D (721279 bytes, deployed 2026-09-28 21:33:56)

Active Crossed JAR count in Prism:
1

Latest full build:
successful (`gradlew build --no-daemon`, 2m 59s)

Latest JUnit:
432/432 passed

Latest required GameTests:
263/263 passed

Latest required GameTest runtime:
2.295 min

Current next goal:
live-test the deployed pursuit route milestone on a real tree canopy with terrain debug enabled and pair the video with `latest.log` receipts; encode the first wrong live transition as a RED regression

That is the state to continue from.
