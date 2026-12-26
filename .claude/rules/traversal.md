---
paths:
  - "src/main/java/com/branrod/crossednomad/entity/ai/**/*.java"
  - "src/main/java/com/branrod/crossednomad/util/Crossed{Natural,Navigation,Terrain,World,BlockBreak}*.java"
---

# Traversal and AI code

- Movement: `docs/domains/navigation.md`. Block changes: `docs/domains/terrain.md`. Objectives and attacks: `docs/domains/targeting-combat.md`. Read only the one that applies.
- Search large files by symbol; do not read `CrossedTraversalGoal`, `CrossedTerrainPlanner` or `CrossedTerrainActionExecutor` whole.
- Objective providers, guidance and planners never steer. Combat goals hold LOOK, not MOVE.
- Budget denial or an unloaded chunk is unknown, not failure; it never authorizes a block change.
- Do not tune planner constants to hide a wrong decision. Fix its owner.
