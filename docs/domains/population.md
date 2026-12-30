# Population: who exists, where they go, how they appear

**Boundary:** who exists in the Overworld, what groups know and where they travel. The live part of a raid belongs to [raids](raids.md), movement to [navigation](navigation.md).

Design and rules: [Living population](../LIVING_POPULATION_2026-12-24.md). Food, world age and founded crews: [Survival systems](../SURVIVAL_SYSTEMS_2026-12-25.md). Camps: [Camp life](../CAMP_LIFE.md). Warnings, watching and takeover: [Base markings](../BASE_MARKINGS.md).

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Entry points

| Path | Role |
| --- | --- |
| `population/PopulationState.java` | The only record of who exists; saved as `crossed_nomad_population` |
| `population/PopulationEngine.java` | All rules, no Minecraft world access. Tests and simulations run this same code |
| `population/PopulationDirector.java` | Turns records into entities and back; `register()` has the event wiring, `tick()` and `pulse()` the rhythm |
| `population/VillageWatcher.java` | Generated villages and who is really in them |
| `population/CampLife.java`, `camp/` | Camps, their construction and daily routine |
| `structure/` | What camps look like: designs, components, blocks. [Structures](../STRUCTURES.md) |
| `settlement/` | The three tiers: who settles, what they build, what they rather do. [Settlements](../SETTLEMENTS.md) |
| `population/CrewChronicle.java` | Founding, succession and end of Named crews |
| `population/RaidJudgement.java` | Whether a leader attacks, scouts, recruits, postpones or abandons |
| `pressure/VillagerConversionManager.java` | Delayed, saved queue that turns killed villagers into Crossed |

## Rules that are easy to break

- A record is simulated or physical, never both. `PopulationState.groupOf` decides who exists.
- Folding a body back into its record raises the generation. A copy that loads later from an old chunk has a lower one and is discarded.
- There is no natural biome spawning. Nothing but the director may create Crossed in the Overworld on its own initiative; eggs, commands and converted villagers are adopted when they load.
- The director only sets a roam destination. It never steers, builds or breaks.
- The population is kept for the Overworld only. Elsewhere Crossed are ordinary mobs.
- It pauses without players, in Peaceful, with `doMobSpawning` off or with spawning disabled in the config.
- There is no aggression score. What a group does comes from what its members know.

## Investigating apparent duplicates

Compare entity UUIDs first, then the generation stored on each body, then `/crossednomad population`. The same UUID twice means the generation check failed.

## Tests

- JUnit: `PopulationEngineTest`, `PopulationMemberTest`, `PopulationHeatTest`, `PopulationWarningTest`, `PopulationWatchTest`, `CampEngineTest`, `CampConstructionTest`, `OverlandRouteTest`, `EcosystemTest`, `SurvivalBalanceTest`, `VillagerConversionManagerTest`
- GameTests: `PopulationGameTests`, `CampLifeGameTests`, `StructureGameTests`, `CampEntryGameTests`, `CampConstructionGameTests`, `MarkingVisitGameTests`, `RetreatGameTests`, `GroupFactionGameTests`, `VillagerConversionGameTests`
- Real server: `PopulationSoak`, see [Testing](../TESTING.md)
