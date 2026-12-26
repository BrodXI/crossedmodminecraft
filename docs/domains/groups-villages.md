# Groups and villages

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Crews, leaders and cohesion

- `entity/CrossedTierGroups.java`: roles for non-Named tiers
- `entity/NamedCrewCrossedEntity.java`: Named crews, banner leader and equipment; `entity/NamedCrewNames.java`: stable names derived from crew UUID
- `cohesion/CrewCohesionManager.java`: group health, updated every 100 ticks
- `entity/ai/CrossedTraversalGuidance.java`: `leader()`, the validated leader lookup for movement

A mob can hold a crew ID, hunt ID and raid ID together. For movement, scope precedence is raid, then hunt, then crew. Cohesion groups by hunting leader first, then crew, so the two groupings can differ.

IDs, roles and cohesion value are saved on each entity; group records are memory-only and rebuilt from loaded members. A rebuilt group takes the *lowest* member value, so reload does not heal it.

`collapseOrganizedCohesion()` is destructive: it clears crew, hunt, raid, searches and targets. Leader death causes a large loss and there is no leader replacement. Standalone Named (for example from eggs) deliberately get no fake crew.

## Villages

- `village/VillagePressureManager.java`: bell warnings, village detection and shared villager budgets
- `entity/ai/VillagerFleeCrossedGoal.java`: villager flight, injected by `mixin/VillagerEntityMixin.java`
- `entity/ai/CrossedVillageDisruptionService.java`: vandalism during a warning, search or reached operation
- Conversion: [population](population.md)

A "village" is any nearby village-like block (bed, crop, light, door, workstation), not a vanilla structure. Player bases can match. Warnings, bell cooldowns and budgets are memory-only and clear on server stop. Fear work and path probes are capped server-wide; exhausted budget must retry soon, not count as failure.

## Tests

- JUnit: `CrewCohesionManagerTest`, `CrossedTierGroupsTest`, `NamedCrewNamesTest`, `VillagePressureManagerTest`, `VillageBehaviorRepairTest`
- GameTests: `NamedCrewNaturalRoleGameTests`, `NamedSectorLeadershipGameTests`, `VillagePressureGameTests`, `VillageDisruptionGameTests`
