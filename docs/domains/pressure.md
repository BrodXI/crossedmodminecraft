# Activity signs

Heat, trace, disturbance, hunting-party spawns and player progression stages no longer exist. The [living population](population.md) replaced them. The `pressure` package keeps two managers and the settings facade.

Paths are relative to `src/main/java/com/branrod/crossednomad/pressure/`.

- `ActivitySignManager.java`, `ActivitySign.java`: places worth a look: fights, kills, explosions, alarm bells and blocks Crossed broke. Saved as `crossed_nomad_activity_signs`, limited in number, merged when close together, and expiring.
- `VillagerConversionManager.java`: see [population](population.md).
- `PressureSettings.java`: validated access to the config, used across the whole mod.

The activity provider in `entity/ai/CrossedObjectiveProviders.java` reads the signs; only Hunters and Named scouts with enough cohesion follow them. Whoever is settled at a camp leaves only for loud ones (`worthLeavingFor`).

The "heat" in [Base markings](../BASE_MARKINGS.md) is something else: how many people a leader lost to the owner of a base.

Test: `ActivityProviderGameTests`. Manual: `/crossednomad activity nearby`.
