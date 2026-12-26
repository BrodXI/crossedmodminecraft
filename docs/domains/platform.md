# Platform: persistence, config, networking, commands, client

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Persistence

Two stores, with no shared framework:

- **Entity NBT:** `entity/Crossed.java` (`writeCustomDataToNbt`, `readCustomDataFromNbt`), extended by archetype classes.
- **World state:** a private `PersistentState` inside each manager, stored through the overworld. Keys: `crossed_nomad_` + `heat`, `disturbance`, `trace`, `trace_residue`, `activity_signs`, `hunting_parties`, `raids`, `villager_conversions`, `player_progression`.

Not saved: active hunt map, cohesion groups, village warnings, terrain claims, planner budgets, parkour data.

Rules: keep old keys readable and default missing ones; clamp loaded deadlines; call `markDirty()`; clear static maps on `SERVER_STOPPED`, because an integrated server can restart in one process. Coordinate objectives are restored only in their original dimension.

Tests: `CrossedBaseMigrationSaveCompatGameTests`, `CrossedRaidTest`, `TerrainObjectiveWatchdogTest`, `PrePhase6LifecycleGameTests`.

## Configuration

`config/ConfigManager.java` loads `crossed_nomad.json` once at startup; `config/CrossedNomadConfig.java` defines and clamps values; `pressure/PressureSettings.java` is the accessor. There is no reload command. A malformed file is left untouched and in-memory defaults are used.

Legacy per-tier spawn weights still load but do not affect wilderness spawning; `wildCrossedSpawnWeight` does. Test: `ConfigManagerTest`.

## Networking

`network/ModNetworking.java` registers two server-to-client payloads: `PressureSyncPayload` and `DebugOverlayPayload`. Pressure is checked every 20 ticks and sent on meaningful change or after 100 ticks. The client is display-only (`client/ClientPressureData.java`, `client/CrossedNomadHud.java`). Register payload types in `registerCommon()` so both sides know them. Test: `DebugOverlayPayloadTest`.

## Commands and debugging

`command/CrossedNomadCommands.java` defines `/crossednomad`; `debug/CrossedDebugManager.java` drives the overlay. All branches except `pressure` need permission level 2, and config can disable groups of them.

## Client rendering

`client/CrossedEntityRenderer.java` and `client/CrossedEntityModel.java`: one biped model for all archetypes, with textures in `src/main/resources/assets/crossed_nomad/textures/entity/`. Poses come from vanilla biped code. Client GameTests are disabled, so rendering needs a manual check.

## Mixins

Listed in `src/main/resources/crossed_nomad.mixins.json` with `defaultRequire: 1`, so an unmatched injection fails startup. New mixins must be added there.
