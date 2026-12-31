# Navigation: pursuit, parkour, climbing, swimming

**Boundary:** turns an objective into movement. It does not choose targets ([targeting](targeting-combat.md)) and delegates block changes ([terrain](terrain.md)). Parkour design: [Architecture](../ARCHITECTURE.md).

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Entry points

| Path | Role |
| --- | --- |
| `entity/ai/CrossedTraversalGoal.java` | MOVE owner; start at `tick()`. Over 9,000 lines: search for a symbol, do not read it whole |
| `util/CrossedNaturalPathProbe.java` | Fresh vanilla path query that restores live navigator state |
| `util/CrossedNavigationHelper.java` | Path safety, melee/swimming endpoints |
| `entity/ai/TraversalEscalation.java`, `TraversalProbeBudget.java` | Failure evidence; per-server probe admission |
| `entity/ai/CrossedRoutePlanner.java`, `CrossedRouteWorldView.java` | V3 multimodal A* |
| `entity/ai/AutonomousParkourPlanner.java`, `ParkourRouteCommitment.java`, `PlayerParkourReplay.java` | Plan, retain and physically execute jumps |
| `entity/ai/CrossedMotionModel.java`, `CrossedMovementKit.java`, `CrossedGroundMoveControl.java` | Jump prediction, climbing, ground locomotion |
| `entity/ai/PlayerMovementRecorderService.java` | Server-wide player movement recording |
| `entity/ai/CrossedPursuitSteering.java`, `CrossedGroundCorridor.java` | Certified straight run at a player ([design](../PURSUIT_DIRECT_STEERING_2026-12-22.md)) |
| `boat/BoatCrossings.java`, `BoatCrossing.java`, `BoatWaters.java`, `Strokes.java`, `mixin/BoatRowingMixin.java` | Boats: whether, how, where a boat floats, the oars |
| `entity/ai/CrossedSwimSteering.java`, `CrossedShoreRoute.java` | Swimming chase; quickest way past water |
| `entity/ai/CrossedTraversalGuidance.java` | Shared leader routes and search; advisory only |

## Tick order in `CrossedTraversalGoal.tick()`

Each stage can return early, so a wrong decision often belongs to an earlier stage:

1. Irreversible work: construction jump/landing, breach settling, committed fall.
2. Active parkour replay, then climb, then V3 route.
3. Resolve objective and guidance; ranged repositioning.
4. Swimming chase, then active water exit, then a new water exit.
5. Live-path safety, progress, crowd yielding, stall watches.
6. Budgeted fresh vanilla probe (every 10 ticks, 32 cost units per server tick).
7. V3, then faster certified climb/shortcut, then the complete or useful partial path.
8. Parkour, climb, alternatives; terrain planning only after confirmed failure.

## Non-obvious decisions

- "Vanilla is authoritative" has deliberate exceptions. Every type may run straight at a player along a certified ground corridor. A Named Crew member in `PURSUIT` of a player may replace a complete walk with a certified faster route (`tryStartV3Route`, `tryStartFasterCertifiedClimb`, `tryStartFasterCertifiedShortcut`).
- A denied probe or exhausted budget is `UNKNOWN`, never proof of failure, and must not authorize block changes.
- V3 searches and terrain plans share `MAX_PLANS_PER_SERVER_TICK` (4), keyed on overworld time. Crowds can therefore change one mob's behavior.
- `EntityNavigationRequestMixin` counts navigation commands so the goal can tell its own path from someone else's.
- Budgets are static per server; `CrossedNomad` clears the planner budget on server stop.

## Swimming

Hunters and Named (`isStrongSwimmer`) chase players through water with their own steering: `CrossedSwimSteering` proposes a velocity, `trySwimPursuit` decides whether it applies, and `Crossed.travel` moves the body with normal collision. See [Swimming pursuit](../SWIMMING_PURSUIT_2026-12-23.md). All other water movement combines:

- vanilla `SwimGoal` (priority 1) and swim-enabled `MobNavigation`, configured in `Crossed.initGoals()` / `configureNavigation()` with water penalties;
- swimming endpoints in `CrossedNavigationHelper` (`isSwimmingEndpointUsable`, `isSafeSwimmableNode`);
- water exit: `tryStartImmediateWaterExit` plans, `waterExitPrefix` keeps only leading `WATER_EXIT` actions, and `CrossedWaterExitService` runs them through `CrossedTerrainActionExecutor`.

Water exit runs before live-path evaluation, but a chase or a walk whose last search found a way on is not interrupted by a new one. It uses the terrain planner but works with mob griefing disabled. It survives target movement only while target, kind, token and dimension match (`canRetainWaterExitForMovingTarget`). Parkour, climb, V3 and custom ground control are all disabled in fluid.

## Boats

- **Whether:** once a second each of them looks along the straight way to their errand (player, last-known place, group target, roam destination; 160 blocks, loaded chunks only). Water from 12 blocks across that begins within 24 is weighed: boat time against swimming, against walking round, and after a player against `CrossedShoreRoute`. A player in open water counts as 40 blocks farther. With seats for less than half of them, a group on a walk stays together and swims.
- **Whose:** `BoatCrossing.allot` takes boats that lie in the water, then beached ones, then those they carry (`Crossed.getCarriedBoat`, at most one each, saved in NBT), and only as many as they need seats.
- **Who decides:** nobody leads. Whoever notices the water starts one `BoatCrossing` for all of them that are there. Phases: `BOARDING`, `ROWING`, `ASHORE`, `OVER`. It leaves when everybody with a seat is in, or after 13 seconds in a chase and 25 on a walk without the ones who are not.
- **Who moves them:** on foot `CrossedTraversalGoal` as always, through `BoatCrossing.objective`. In a boat it stands down, and the rower presses the four keys a player has (`Strokes`); vanilla turns that into movement, so 0.4 blocks a tick is the most they get.
- **Chase:** the place is live only while one of them sees the player (80 blocks). Else they row to where the player was seen last and sweep around it for a minute, each boat elsewhere. Boats with an archer stay 6 blocks to the side. After a player who stays under water, strong swimmers without a bow dive.
- **A lost boat:** the free seats of the others within 24 blocks, then an empty boat, then one of their own, then swimming.
- **No boat traps any more:** the game puts every mob that touches an empty boat into it. `Crossed.startRiding` only allows the seat they were given, and boats in the water do not block them (`collidesWith`).
- **Not saved:** whoever sits in a boat after a restart starts a new crossing from there.
- **How it looks:** `CrossedMotion.oars` and rule 15 in [ANIMATION.md](../ANIMATION.md).
- Tests: `BoatGameTests`, `BoatWatersTest`, `CrossedMotionTest`.

## Regression risks

- Resetting escalation evidence too often prevents recovery; too rarely permits unjustified building.
- Prediction and execution must agree: change `CrossedMotionModel` and replay together.
- Unloaded chunks are never probed or treated as passable.

## Tests

- JUnit: `NavigationV2ContractTest`, `CrossedTraversalGoalTest`, `TraversalEscalationTest`, `CrossedRoutePlannerTest`, `AutonomousParkourPlannerTest`, `CrossedMotionModelTest`
- Water JUnit: `CrossedTerrainWaterExitPlannerTest`, `CrossedNavigationHelperTest`
- GameTests: `CrossedTraversalGameTests` (`vanillaShallowWaterChaseDoesNotRequestTerrainWork`), `CrossedTerrainGameTests` (names containing `WaterEscape` or `ShallowWater`), `CrossedNavigationReliabilityGameTests`, `NamedCrewGroundPursuit30GameTests`, `NamedCrewCanopyPursuit30GameTests`
- Swimming GameTests: `CrossedSwimPursuitGameTests`, `NamedCrewWaterPursuitGameTests`; straight pursuit: `NamedCrewDirectPursuitGameTests`
- Debug: entity tags `crossed_nomad.terrain_debug` and `crossed_nomad.ground_pursuit_debug`, plus the debug-logging config switch.
