# Crossed Nomad Project Knowledge

On-demand reference for humans and agents. Read only what the task needs. Source is authoritative; fix a stale statement when you find one. Plain Markdown with relative links, so it also opens as an Obsidian vault.

## Domains (current implementation)

- [Navigation](domains/navigation.md): pursuit movement, parkour, climbing, swimming
- [Terrain](domains/terrain.md): building, breaching, openings, claims, block-change policy
- [Targeting and combat](domains/targeting-combat.md): target choice, memory, objectives, attacks
- [Population](domains/population.md): spawning, hunting parties, progression, conversion, unload/reload
- [Raids](domains/raids.md): target scan, lifecycle, composition, persistence
- [Pressure](domains/pressure.md): trace, heat, disturbance, residue, activity signs
- [Groups and villages](domains/groups-villages.md): crews, cohesion, warnings, villager flight
- [Platform](domains/platform.md): persistence, config, networking, commands, rendering

## Not implemented

Checked against source. Do not assume these exist:

- **Off-screen A-Life.** Crossed exist only as ordinary entities. Nothing simulates or stores a population for unloaded chunks.
- **Persistent base records or witness reporting.** "Base" targeting means chunk heat/disturbance. SCOUT is a crew role, not a report-back system.
- **Camps, survival needs and settlement building.** "Construction" means traversal bridges, steps and pillars.
- **Custom structures or world generation.** The only worldgen hook is biome spawn entries in `ModEntities`.
- **Custom animation system or client-to-server packets.**

## Cross-cutting

- [Architecture](ARCHITECTURE.md): traversal design boundaries and parkour architecture
- [Testing](TESTING.md): test layers, commands, CI, regression workflow
- [Deployment](DEPLOYMENT.md): verified Prism deployment procedure
- [AI workflow](AI_WORKFLOW.md): quality policy, local versus cloud work, what belongs in Git
- [Model routing](MODEL_ROUTING.md): delegation and worker-model guidance
- [Agent skills](AGENT_SKILLS.md): external skill packs

## History and evidence (search, do not read by default)

- `../HANDOFF.md`: milestone, validation and deployment ledger. New entries exist at both the top and the bottom.
- `docs/*_2026-*.md`, `NAVIGATION_V3_*.md`, `superpowers/`: dated reports, designs and plans. They describe the source at that date.
- [Movement system](MOVEMENT_SYSTEM.md): movement proposal with phase status; useful for verified vanilla physics constants.
- `../research/README.md`: archived experiments. Not current source.
