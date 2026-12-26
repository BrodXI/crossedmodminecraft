# Terrain: building, breaching, openings

**Boundary:** bounded block changes that help traversal when natural movement has failed. Never a second pathfinder. [Navigation](navigation.md) decides when it runs.

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Flow

`CrossedTraversalGoal.planTerrain` -> `entity/ai/CrossedTerrainPlanner.java` (choose) -> `util/CrossedTerrainCoordinator.java` (reserve) -> `CrossedConstructionService`, `CrossedBreachService` or `CrossedOpeningService` -> `entity/ai/CrossedTerrainActionExecutor.java` (execute) -> replan.

- `util/CrossedWorldModificationPolicy.java`: the safety gate for every Crossed block change.
- `util/CrossedBlockBreakHelper.java`: break tiers, using tags in `src/main/resources/data/crossed_nomad/tags/block/`.
- `entity/ai/CrossedBreachEnclosure.java`: proof that a mob is sealed in.

The planner and executor are very large. Search for the specific symbol.

## Ownership and lifecycle

- Exactly one mutation executes, then the goal replans. Future plan steps are not commitments.
- Claims (60 ticks) and routes (100 ticks) are in memory, per server, and released on death or entity unload. They are not saved.
- Build budget and break-recovery state live on the entity and are saved in `Crossed` NBT.
- Named builders may borrow block budget from an idle crewmate within six blocks.

## Invariants and traps

- Permission depends on objective kind: `allowsConstruction` (PURSUIT, RAID, HUNT, GROUP_REJOIN), `allowsBreaching` (`destructiveEntryAllowed`), plus a narrow Named SEARCH exception. HUNT may build but not breach.
- Archetype intelligence, break strength, budgets and world permission are separate gates (`CrossedIntelligenceCapabilities`).
- Position and loaded-chunk checks come before block reads; planning must not load chunks.
- Breaks also protect fluids, block entities and neighbors that would lose support.
- Village vandalism uses a separate executor, `CrossedVillageDisruptionService`, but the same policy.
- A pending plan is cancelled when a complete safe path appears, except during irreversible stages. That is intended.

## Tests

- JUnit: `CrossedTerrainPlannerTest`, `CrossedSavedTowerPlannerTest`, `CrossedOpenDeckPlannerTest`, `CrossedTerrainCoordinatorIndexTest`, `CrossedWorldModificationPolicyTest`, `TerrainBreakChainStateTest`, `BuildBlockRecoveryStateTest`
- GameTests: `CrossedTerrainGameTests`, `CrossedWorldModificationPolicyGameTests`, `NamedCrewBuiltStepHeightRetentionGameTests`
