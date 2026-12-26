# Pressure: trace, heat, disturbance, signs

**Boundary:** records evidence of player activity. It creates no Crossed itself; [hunting parties](population.md), [raids](raids.md) and searching mobs read it.

Paths are relative to `src/main/java/com/branrod/crossednomad/pressure/`.

| Signal | Scope | Owner |
| --- | --- | --- |
| Trace | Player | `TraceManager`, `PlayerTraceData` |
| Trace residue | Chunk | `TraceResidueManager` |
| Heat (settlement and activity) | Chunk | `HeatManager` |
| Disturbance (violence and noise) | Chunk | `DisturbanceManager` |
| Activity signs (searchable positions) | Position | `ActivitySignManager`, `ActivitySign` |

`PressureSettings.java` is the validated config facade used across the mod, not only by pressure.

## Relationships

- Hunts and raids use the chunk's heat and disturbance, not the player's trace.
- `ActivitySignManager.findBestSign` combines stored signs with temporary signs derived from chunk pressure, so a result may have no stored record.
- Tracking signs requires an advanced archetype. Named also need the SCOUT role and adequate cohesion.
- The client HUD is updated on thresholds, not on every change ([platform](platform.md)).

## Invariants and risks

- All five signals are saved in overworld persistent state with a dimension in chunk keys. Call `markDirty()` after mutation.
- Block events feed several managers. One action can legitimately change heat, disturbance, trace and signs.
- Changing gains or thresholds changes hunt and raid frequency indirectly.
- Offline trace records are pruned by age and count.

## Tests

JUnit: `ChunkPressureDataMutationTest`, `PlayerTraceDataDimensionTest`, `TraceManagerRetentionTest`. GameTests: `ActivityProviderGameTests`, `VillagePressureGameTests`. Manual: `/crossednomad pressure`, `area`, `heat`, `disturbance`, `activity nearby`.
