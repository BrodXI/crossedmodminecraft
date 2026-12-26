# Raids

**Boundary:** picks a pressured location, spawns one group and tracks its lifecycle. Individual target choice belongs to [targeting](targeting-combat.md).

Paths are relative to `src/main/java/com/branrod/crossednomad/raid/`.

## Entry points

- `CrossedRaidManager.java`: `trySpawnForPlayer`, `findRaidTarget`, `updateRaid`, `refreshRaidObjectives`, `finishRaid`
- `CrossedRaid.java`: saved raid record; `CrossedRaidTarget.java`: location and source
- `RaidComposition.java`: faction and group size

## Two meanings of "raid target"

1. **Location.** `findRaidTarget` scans loaded chunks around the player and scores heat, disturbance and distance. The result is the *surface at the chunk's center*, not a player, chest or detected base. An underground base therefore resolves to the surface above it. With base targeting on, village presence only relabels the winner; village-only mode filters candidates.
2. **Entity.** While traveling, a raider ignores players unless attacked by them, very close to them or blocked by them (`Crossed.canTargetPlayerDuringRaidApproach`). After arrival, normal targeting resumes. Any live target outranks raid travel.

Decide which one is wrong before changing code. `/crossednomad raid status` shows location, source and state.

## Lifecycle

`CREATED -> APPROACHING -> ATTACKING <-> SEARCHING -> ENDING`

- `ACTIVE_RAIDS` (memory) mirrors `RaidCooldownState` (saved under `crossed_nomad_raids`) and reloads on server start.
- `refreshRaidObjectives` reassigns the location when a member's objective is missing, expired or over 16 blocks away.
- Ending rules include no loaded raiders, timer, confirmed deaths, absent players, broken cohesion and unreachable target. Active terrain work grants bounded extra time.
- `finishRaid` clears loaded members. Unloaded members clear themselves in `Crossed.tick()` after loading.

## Invariants

- Unloaded is not dead: only `AFTER_DEATH` confirms a death.
- One faction per raid. Older saves without a faction load as `LEGACY_MIXED`.
- `isRaidAssignmentActive` checks raid, member UUID and dimension. `isRaidActive` checks only that the raid exists.
- Raid objectives allow breaching; hunt objectives do not ([terrain](terrain.md)).
- Debug raids use ADVANCED progression and skip cooldown and chance checks.

## Tests

- JUnit: `CrossedRaidTest`, `RaidCompositionTest`
- GameTests: `RaidFactionGameTests`, `RaidLeaderDeathOrganizationGameTests`, `PrePhase6LifecycleGameTests`; `raidObjectiveBuildsAndTraversesWithoutLiveTarget` in `CrossedTerrainGameTests`
- Coverage gap: no direct test of `findRaidTarget` scoring was found. Add one before changing it.
