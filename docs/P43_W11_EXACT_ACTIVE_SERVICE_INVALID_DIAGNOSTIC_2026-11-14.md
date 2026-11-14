# P43 W11 Exact Service-Invalid Diagnostic, 2026-11-14

## Scope
Diagnostic-only research branch research/p43-w11-crown-context-trace-20261114, built on rejected crown-stage source 81c6c2d. The sole production change is gated logging of terrainContextValid invalidity at named original actors with tag crossed_nomad.p43_context_trace. The strict physical GameTests were NOT weakened. Only two of the 20 actors and the three-Named first follower received extra tags. No terrain execution, movement, path, lease, or planner policy was changed.

Exact diagnostic source: 8683c7f85fc8ff20d5a9457f32953e772ca247bb.
Actions: https://github.com/BrodXI/crossedmodminecraft/actions/runs/43561242416.
Source-exact Java21 unit step passed; focused three required physical tests ran; two pursuit tests failed, descending BLOCKED collision safety negative passed.

## Witness
Crowded original 20-Named physical test: 0/20 upper by tick780, zero cobblestone supports, real moving Survival player traveled about 50.765 blocks. Three-Named lower ring: 2/3 upper, actual supports 16, physical runner travel about 44.915 blocks. This tag/logged run is NOT a matched performance benchmark and not evidence to compare deterministic game outcomes against untagged earlier runs.

Three tagged actor PILLAR_UP task cancellations logged:
- tick1226, actor feet at base, taskExpiresAt1410, lastProbe=FAILED: P43ContextInvalid reason=active-service-invalid
- tick1320, actor feet at base, taskExpiresAt1506, lastProbe=FAILED: P43ContextInvalid reason=active-service-invalid
- tick1491, actor feet at base, taskExpiresAt1680, lastProbe=FAILED: P43ContextInvalid reason=active-service-invalid

No P43ContextInvalid reason=snapshot-mismatch or reason=task-expired was observed among those tagged actors. Therefore the earlier hypothesis that broad taskTerrain snapshots directly caused these three cancellations is NOT supported by this evidence.

## Exact owner code meaning
CrossedTraversalGoal.terrainContextValid rejects the task because active CrossedTerrainActionExecutor.isValid(now) returns false. That executor checks:
- plan/action validity and dimension
- planExpiresAt and actionExpiresAt
- pillarPhase CENTERING obstruction deadline
- loaded source/stand/action cells
- claimed action ownership under CrossedTerrainCoordinator.ownsClaim when a claim exists

CrossedTerrainActionExecutor.tickPillar intentionally preserves hard live-entity placement checks. pillarPlacementOccupied requires physical entity nonintersection; beginPillarObstruction fixes a finite clearance deadline and may cause subsequent isValid rejection; coordinator claims may also be lost/expired. The three debug lines do NOT distinguish deadline vs claim, so neither may be asserted as proven root cause. A following non-mutating diagnostic should print each individual executor predicate/phase, claim and obstruction timer for a tagged original actor at the FIRST invalidation, rather than rerunning broad headless CI or weakening any safety gate.

## Decision
This research remains RED and unreleasable. No full required GameTests, original 64x480 W11 or paired performance tests on these failed sources. No Prism, world or live server 25565 modifications, and no JAR deployment.

Recommended next physically safe work: targeted executor-level trace of obstruction deadline vs claimed ownership, and explicit original actor occupancy geometry. If occupancy is blocking the physical support, stage an independently verified, dry, loaded, supported, entity-free alternate build cell or move ONLY safely movable same-target crew through their own sole MOVE owner, preserving hard safety for players, animals, unrelated or AI-disabled immobile entities. Exact current support, lease, mutation permission, and real body clearance must be revalidated before every action. Previously attempted crowd-clearance source 4ed308 was 0/20 and must not be promoted without fresh physical positive proof. A crown plan must keep paid climbing continuity through verified world-state and finish with real supported movement onto the upper deck, not merely equal Y outside the deck.

Promotion requires the original 20 Named >=5 grounded upper by tick780, all three original Named upper, no BLOCKED physics leak, full required GameTests, qualified 64x480 original real moving Survival runner with positive near10/near6/upper, then matched same-host speed/RAM/GC comparison only if chase improves.