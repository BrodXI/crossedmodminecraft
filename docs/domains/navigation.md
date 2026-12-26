# Navigation: pursuit, parkour, climbing, swimming

**Boundary:** turns an objective into movement. It does not choose targets ([targeting](targeting-combat.md)) and delegates block changes ([terrain](terrain.md)). Parkour design: [Architecture](../ARCHITECTURE.md).

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Entry points

| Path | Role |
| --- | --- |
| `entity/ai/CrossedTraversalGoal.java` | MOVE owner; start at `tick()`. Over 5,000 lines: search for a symbol, do not read it whole |
| `util/CrossedNaturalPathProbe.java` | Fresh vanilla path query that restores live navigator state |
| `util/CrossedNavigationHelper.java` | Path safety, melee/swimming endpoints |
| `entity/ai/TraversalEscalation.java`, `TraversalProbeBudget.java` | Failure evidence; per-server probe admission |
| `entity/ai/CrossedRoutePlanner.java`, `CrossedRouteWorldView.java` | V3 multimodal A* |
| `entity/ai/AutonomousParkourPlanner.java`, `ParkourRouteCommitment.java`, `PlayerParkourReplay.java` | Plan, retain and physically execute jumps |
| `entity/ai/CrossedMotionModel.java`, `CrossedMovementKit.java`, `CrossedGroundMoveControl.java` | Jump prediction, climbing, ground locomotion |
| `entity/ai/PlayerMovementRecorderService.java` | Server-wide player movement recording |
| `entity/ai/CrossedTraversalGuidance.java` | Shared leader routes and search; advisory only |

## Tick order in `CrossedTraversalGoal.tick()`

Each stage can return early, so a wrong decision often belongs to an earlier stage:

1. Irreversible work: construction jump/landing, breach settling, committed fall.
2. Active parkour replay, then climb, then V3 route.
3. Resolve objective and guidance; ranged repositioning.
4. Active water exit, then a new water exit.
5. Live-path safety, progress, crowd yielding, stall watches.
6. Budgeted fresh vanilla probe (every 10 ticks, 32 cost units per server tick).
7. V3, then faster certified climb/shortcut, then the complete or useful partial path.
8. Parkour, climb, alternatives; terrain planning only after confirmed failure.

## Non-obvious decisions

- "Vanilla is authoritative" has deliberate exceptions: a Named Crew member in `PURSUIT` of a player may replace a complete walk with a certified faster route (`tryStartV3Route`, `tryStartFasterCertifiedClimb`, `tryStartFasterCertifiedShortcut`).
- A denied probe or exhausted budget is `UNKNOWN`, never proof of failure, and must not authorize block changes.
- V3 searches and terrain plans share `MAX_PLANS_PER_SERVER_TICK` (4), keyed on overworld time. Crowds can therefore change one mob's behavior.
- `EntityNavigationRequestMixin` counts navigation commands so the goal can tell its own path from someone else's.
- Budgets are static per server; `CrossedNomad` clears the planner budget on server stop.

## Swimming

There is no custom swim controller. Water movement combines:

- vanilla `SwimGoal` (priority 1) and swim-enabled `MobNavigation`, configured in `Crossed.initGoals()` / `configureNavigation()` with water penalties;
- swimming endpoints in `CrossedNavigationHelper` (`isSwimmingEndpointUsable`, `isSafeSwimmableNode`);
- water exit: `tryStartImmediateWaterExit` plans, `waterExitPrefix` keeps only leading `WATER_EXIT` actions, and `CrossedWaterExitService` runs them through `CrossedTerrainActionExecutor`.

Water exit runs before live-path evaluation, so it can preempt a usable swimming path. It uses the terrain planner but works with mob griefing disabled. It survives target movement only while target, kind, token and dimension match (`canRetainWaterExitForMovingTarget`). Parkour, climb, V3 and custom ground control are all disabled in fluid.

## Regression risks

- Resetting escalation evidence too often prevents recovery; too rarely permits unjustified building.
- Prediction and execution must agree: change `CrossedMotionModel` and replay together.
- Unloaded chunks are never probed or treated as passable.

## Tests

- JUnit: `NavigationV2ContractTest`, `CrossedTraversalGoalTest`, `TraversalEscalationTest`, `CrossedRoutePlannerTest`, `AutonomousParkourPlannerTest`, `CrossedMotionModelTest`
- Water JUnit: `CrossedTerrainWaterExitPlannerTest`, `CrossedNavigationHelperTest`
- GameTests: `CrossedTraversalGameTests` (`vanillaShallowWaterChaseDoesNotRequestTerrainWork`), `CrossedTerrainGameTests` (names containing `WaterEscape` or `ShallowWater`), `CrossedNavigationReliabilityGameTests`, `NamedCrewGroundPursuit30GameTests`, `NamedCrewCanopyPursuit30GameTests`
- Coverage gap: existing water tests cover shallow chase and escape to shore, not a sustained deep-water chase of a moving player.
- Debug: entity tags `crossed_nomad.terrain_debug` and `crossed_nomad.ground_pursuit_debug`, plus the debug-logging config switch.
