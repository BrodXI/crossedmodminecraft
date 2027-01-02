# Crossed Nomad Project Knowledge

These files hold durable project knowledge that should be available to both human contributors and cloud/local coding agents.

- `ARCHITECTURE.md` - stable architectural responsibilities and traversal design boundaries.
- `ANIMATION.md` - how the Crossed should move, and how to check it. Read before any animation work.
- [`tools/film/README.md`](../tools/film/README.md) - filming Crossed in the real client, before next to now, with automatic checks.
- `TESTING.md` - unit versus GameTest strategy and validation workflow.
- `DEPLOYMENT.md` - verified Prism deployment procedure and safety rules.
- `MODEL_ROUTING.md` - which model suits which work, and how to delegate.
- `AI_WORKFLOW.md` - what belongs in GitHub and how local/cloud AI work should be divided.
- `MCP_CONTEXT.md` - which Claude Code tools load upfront, what was removed, measurements, rollback.
- `SURVIVAL_SYSTEMS_2026-12-25.md` - raid destruction, food, world age, Named crews: rules, settings, measurements.

## Systems: guide, source, tests

Read only the guide the task needs, and check it against the source. Each guide lists its entry points and all its tests; the columns here are where to start. Source paths are under `src/main/java/com/branrod/crossednomad/` unless given in full. Names ending in `GameTests` are in `src/gametest`, the other tests in `src/test`.

| System | Guide | Source | Tests |
| --- | --- | --- | --- |
| Pursuit, parkour, climbing, swimming | [Navigation](domains/navigation.md) | `entity/ai/CrossedTraversalGoal.java`, `entity/ai/AutonomousParkourPlanner.java` | `CrossedTraversalGoalTest`, `CrossedTraversalGameTests`, `CrossedSwimPursuitGameTests` |
| Boats | [Navigation](domains/navigation.md#boats) | `boat/` | `BoatWatersTest`, `BoatGameTests` |
| Building, breaching, block-change safety | [Terrain](domains/terrain.md) | `util/CrossedWorldModificationPolicy.java`, `entity/ai/CrossedBreachEnclosure.java` | `CrossedTerrainPlannerTest`, `CrossedTerrainGameTests` |
| Target choice, memory, attacks, fire | [Targeting and combat](domains/targeting-combat.md) | `entity/Crossed.java`, `entity/ai/CrossedObjectiveProviders.java` | `CrossedFireLaneTest`, `Phase5TargetingGameTests`, `BandGameTests` |
| Who exists, roaming, food, conversion | [Population](domains/population.md) | `population/PopulationEngine.java`, `population/PopulationDirector.java` | `PopulationEngineTest`, `PopulationGameTests`, `WayfaringGameTests` |
| Camps and settlements | [Population](domains/population.md), [Settlements](SETTLEMENTS.md), [Structures](STRUCTURES.md) | `camp/`, `settlement/`, `structure/` | `CampEngineTest`, `SettlementTest`, `CampLifeGameTests`, `StructureGameTests` |
| Scene menu | [Population](domains/population.md#scene-menu) | `population/SceneMenu.java` | `SceneMenuGameTests` |
| Raids, wrecking, retreat | [Raids](domains/raids.md) | `raid/CrossedRaidManager.java`, `raid/RaidDestruction.java` | `RaidOperationTest`, `RaidTacticsGameTests`, `RaidDestructionGameTests` |
| What draws trackers | [Activity signs](domains/pressure.md) | `pressure/ActivitySignManager.java` | `ActivityProviderGameTests` |
| Crews, cohesion, villages | [Groups and villages](domains/groups-villages.md) | `cohesion/CrewCohesionManager.java`, `village/VillagePressureManager.java` | `CrewCohesionManagerTest`, `NamedCrewHierarchyGameTests`, `VillagePressureGameTests` |
| Base markings | [Base markings](BASE_MARKINGS.md) | `marking/` | `BlockMarksTest`, `BaseMarkingGameTests` |
| Animation | [Animation](ANIMATION.md) | `src/main/java/com/branrod/crossednomad/client/CrossedMotion.java` | `CrossedGaitTest`, `CrossedMotionTest`, `CrossedTerrainMotionTest` |
| Saved data, config, networking, commands | [Platform](domains/platform.md) | `config/`, `network/`, `command/` | `ConfigManagerTest`, `CrossedBaseMigrationSaveCompatGameTests` |

`../HANDOFF.md` is the short current checkpoint: latest milestone, verified evidence, next target. The full history up to 2027-01-01 is in `../HANDOFF-ARCHIVE-2027-01-01.md`; search it and read only the matching section. Durable rules belong in one of these docs or the project skill, not in the checkpoint.
