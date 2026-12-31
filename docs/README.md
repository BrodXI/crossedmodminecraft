# Crossed Nomad Project Knowledge

These files hold durable project knowledge that should be available to both human contributors and cloud/local coding agents.

- `ARCHITECTURE.md` - stable architectural responsibilities and traversal design boundaries.
- `ANIMATION.md` - how the Crossed should move, and how to check it. Read before any animation work.
- [`tools/film/README.md`](../tools/film/README.md) - filming Crossed in the real client, before next to now, with automatic checks.
- `TESTING.md` - unit versus GameTest strategy and validation workflow.
- `DEPLOYMENT.md` - verified Prism deployment procedure and safety rules.
- `AI_WORKFLOW.md` - what belongs in GitHub and how local/cloud AI work should be divided.
- `MCP_CONTEXT.md` - which Claude Code tools load upfront, what was removed, measurements, rollback.
- `SURVIVAL_SYSTEMS_2026-12-25.md` - raid destruction, food, world age, Named crews: rules, settings, measurements.

## Domain guides

Short maps of the current code: entry points, rules that are easy to break, tests. Read only the one the task needs, and check it against the source.

- [Navigation](domains/navigation.md): pursuit movement, parkour, climbing, swimming
- [Terrain](domains/terrain.md): building, breaching, claims, block-change safety
- [Targeting and combat](domains/targeting-combat.md): target choice, memory, objectives, attacks
- [Population](domains/population.md): who exists, camps, food, knowledge, conversion
- [Raids](domains/raids.md): live raids, wrecking, retreat
- [Activity signs](domains/pressure.md): what draws trackers
- [Groups and villages](domains/groups-villages.md): crews, cohesion, warnings, villager flight
- [Platform](domains/platform.md): saved data, config, networking, commands, rendering

`HANDOFF.md` remains the current-state ledger. It records the latest milestone, current deployment, recent validation evidence, active review targets, and exact continuation state. When a durable rule belongs here instead of in history, prefer one of these docs or the project skill.
