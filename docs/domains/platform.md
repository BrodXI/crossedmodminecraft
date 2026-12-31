# Platform: persistence, config, networking, commands, client

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Persistence

Two stores, with no shared framework:

- **Entity NBT:** `entity/Crossed.java` (`writeCustomDataToNbt`, `readCustomDataFromNbt`), extended by archetype classes.
- **World state:** `PersistentState` classes stored through the overworld. Keys: `crossed_nomad_` + `population`, `raids`, `raid_damage`, `activity_signs`, `villager_conversions`. Base markings are stored with their chunk (`marking/ChunkMarks.java`).

Not saved: cohesion groups, village warnings, terrain claims, planner budgets, parkour data.

Rules: keep old keys readable and default missing ones; clamp loaded deadlines; call `markDirty()`; clear static maps on `SERVER_STOPPED`, because an integrated server can restart in one process. Coordinate objectives are restored only in their original dimension.

Tests: `CrossedBaseMigrationSaveCompatGameTests`, `CrossedRaidTest`, `TerrainObjectiveWatchdogTest`, `PrePhase6LifecycleGameTests`.

## Configuration

`config/ConfigManager.java` loads `crossed_nomad.json` once at startup; `config/CrossedNomadConfig.java` defines and clamps values; `pressure/PressureSettings.java` is the accessor for most of them. There is no reload command. A malformed file is left untouched and in-memory defaults are used. Test: `ConfigManagerTest`.

## Networking

`network/ModNetworking.java` registers one server-to-client payload, `DebugOverlayPayload`. Register payload types in `registerCommon()` so both sides know them. There are no client-to-server packets. `network/SameBuild.java` turns away a game whose copy of the mod differs in any file, because the version number stays the same between builds: the game announces a channel named after the checksum of its mod files. Test: `DebugOverlayPayloadTest`.

## Commands and debugging

`command/CrossedNomadCommands.java` and `command/MarkCommands.java` define `/crossednomad`; `debug/CrossedDebugManager.java` drives the overlay. The branches need permission level 2, and config can disable groups of them.

## Client rendering

Rules for every animation: [How the Crossed should move](../ANIMATION.md). Everything is in `client/`: `CrossedEntityRenderer`, `CrossedPersonModel` and `CrossedMotion` for ordinary Crossed, `NamedCrewRenderer` for crews, `Brute*` for the Brute, `Camp*` for camp poses and tools, `MarkingRenderer` and `HeadStakeRenderer` for base markings. Textures are in `src/main/resources/assets/crossed_nomad/textures/`. Client GameTests are disabled, so rendering needs a manual check. On uneven ground `CrossedMotion` draws the body up to 9 pixels beside its real place and puts each boot on the real blocks, so do not read the position of an entity from its picture.

## Mixins

Listed in `src/main/resources/crossed_nomad.mixins.json` with `defaultRequire: 1`, so an unmatched injection fails startup. New mixins must be added there.
