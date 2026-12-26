# Population: spawning, hunting parties, conversion, unload/reload

**Boundary:** how Crossed enter the world and what limits their number. Raids have their own spawner ([raids](raids.md)). Player-facing design: [Encounter progression](../ENCOUNTER_PROGRESSION_2026-10-25.md).

There is **no off-screen population**. Vanilla chunk storage owns unloaded Crossed; managers see loaded entities only.

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Spawn sources

| Source | Entry point | Notes |
| --- | --- | --- |
| Wilderness | `registry/ModEntities.java` | Biome spawns; Scattered and Pack only. Weights are read at startup |
| Hunting parties | `pressure/HuntingPartyManager.java` | Pressure-driven, every 200 ticks per player |
| Raids | `raid/CrossedRaidManager.java` | See [raids](raids.md) |
| Villager conversion | `pressure/VillagerConversionManager.java` | Delayed, saved queue |
| Eggs, commands | `registry/ModItems.java`, `command/CrossedNomadCommands.java` | Debug hunts and raids bypass progression gates and cooldowns |

`util/CrossedSpawnHelper.java` places parties and raids and calls `setPersistent()`, so members are exempt from distance despawning. `pressure/PlayerProgressionManager.java` stores each player's highest equipment stage and caps group size and tier.

## State across unload and restart

| State | Owner | Survives |
| --- | --- | --- |
| Entity, party/raid/crew IDs, objectives | `Crossed` NBT | Chunk unload and restart |
| Hunt cooldowns | `HuntingPartyState` | Restart |
| `ACTIVE_PARTIES` | Memory; rebuilt from loaded entities | Neither |
| Pending conversions | `ConversionState` | Restart |

## Investigating apparent duplicates after reload

First compare entity UUIDs. The same UUID twice is true duplication; different UUIDs mean an extra spawn. Mechanisms to check:

- **Party cap counts loaded parties only.** `cleanupActiveParties` drops a party when its members unload, so another can spawn once cooldowns allow. When the first reloads, both exist and can exceed the cap. `HuntingPartyManagerTest` asserts this pruning.
- **A raid ends after 1,200 ticks without loaded members**, but its raiders remain in saved chunks. They return later without an active raid; `Crossed.tick()` then clears the stale assignment.
- **Conversions** are deduplicated by villager UUID only while pending. The entry is removed after a successful spawn and waits while its chunk is unloaded.

No entity-load handler creates Crossed. These are candidate mechanisms from source, not a diagnosed bug.

## Tests

- JUnit: `HuntingPartyManagerTest`, `VillagerConversionManagerTest`, `PlayerProgressionManagerTest`, `CrossedRaidTest`
- GameTests: `PrePhase6LifecycleGameTests`, `VillagerConversionGameTests`, `CrossedEncounterGameTests`, `CrossedBaseMigrationSaveCompatGameTests`, `CrossedTierDropGameTests`
- Coverage gap: no test found that unloads and reloads a real chunk and counts the population. Reload tests round-trip entity NBT.
