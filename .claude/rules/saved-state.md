---
paths:
  - "src/main/java/com/branrod/crossednomad/{population,pressure,raid,cohesion,village,camp,marking}/**/*.java"
  - "src/main/java/com/branrod/crossednomad/entity/*.java"
---

# Managers and saved entity state

- Domain docs in `docs/domains/`: `population.md`, `raids.md`, `pressure.md`, `groups-villages.md`; for target choice in `Crossed.java`, `targeting-combat.md`. Persistence rules: `docs/domains/platform.md`. Read only the one that applies.
- Entity scans see loaded entities only. Unloaded never means dead or gone.
- Keep old NBT readable, call `markDirty()` after changing world state, and clear static state on `SERVER_STOPPED`.
