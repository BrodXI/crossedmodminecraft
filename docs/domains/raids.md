# Raids

**Boundary:** the live part of an attack on a base or village: arrival, fighting, wrecking, leaving. Whether and where to raid is decided by the [population](population.md); individual targets belong to [targeting](targeting-combat.md).

How a raid proceeds: [Raid tactics](../RAID_TACTICS_2026-12-26.md). Damage limits, protected blocks and settings: [Survival systems](../SURVIVAL_SYSTEMS_2026-12-25.md).

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Entry points

- `population/PopulationEngine.java`: `considerIntelligence`, the only place that starts a raid, from what one leader knows
- `raid/CrossedRaidManager.java`: `begin`, `join`, `updateRaid`, `refreshRaidObjectives`, `finishRaid`. It spawns nobody: the members already exist and walked there
- `raid/RaidDestruction.java`: who fights, who wrecks what, the way in and the way out
- `raid/RaidOperation.java`: budgets, claims and counts of one attack, without world access
- `raid/CrossedRaid.java`: the saved raid record

## Lifecycle

`CREATED -> APPROACHING -> ATTACKING <-> SEARCHING -> ENDING`

- Active raids are held in memory, saved as `crossed_nomad_raids` and reloaded on server start. Damage is saved separately as `crossed_nomad_raid_damage`.
- `updateRaid` runs every 100 ticks and returns the reason a raid ends: no loaded raiders, timer, deaths, players gone, broken cohesion, target unreachable, place wrecked, defenders out of reach, nobody found.
- `refreshRaidObjectives` reassigns the location when a member's objective is missing, expired or over 16 blocks away.
- `PopulationDirector.survivorDied`: the raid has succeeded once everybody within 64 blocks of the place has been killed once (`PopulationRaid.fallen`). Coming back from a bed there does not prolong it; creative and spectating players do not count.
- The end is reported to the population, which decides what the group does next, usually a retreat.

## Invariants

- Unloaded is not dead: only `AFTER_DEATH` confirms a death.
- `isRaidAssignmentActive` checks raid, member UUID, dimension and that the raid is not ending. `isRaidActive` checks only that the raid exists.
- On the way in a raider ignores a player who is not attacking, very close, in the way or defending (`Crossed.canTargetPlayerDuringRaidApproach`).
- Every broken block counts against the budget of the attack. Block entities stay protected.
- Raid objectives allow breaching; hunt objectives do not ([terrain](terrain.md)).

## Tests

- JUnit: `CrossedRaidTest`, `RaidOperationTest`, `PopulationEngineTest`
- GameTests: `RaidTacticsGameTests`, `RaidDestructionGameTests`, `RetreatGameTests`, `StalledPursuitGameTests`, `RaidLeaderDeathOrganizationGameTests`
