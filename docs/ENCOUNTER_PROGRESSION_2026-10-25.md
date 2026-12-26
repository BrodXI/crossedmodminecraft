# Crossed wilderness encounters and progression

> **Superseded 2026-12-24.** Natural spawning, hunting parties, scheduled raids and progression stages described here were replaced by `LIVING_POPULATION_2026-12-24.md`. Equipment and leader descriptions still apply.

## Player experience

- Crossed join ordinary Overworld monster spawns, with vanilla dark-spawn checks. At the default total wilderness weight of 19, Scattered have weight 18, Pack weight 1, and Hunter/Named weight 0. With default group-size averages (1.5 Scattered and 3 Pack), approximately **90% of naturally spawned individual Crossed** are Scattered; the ratio of spawn events is different and Minecraft's global mob-cap and biome choices still apply. Hunting parties, raids, conversions, commands, and spawn eggs use their own encounter paths.
- Scattered have only three main-hand results: nothing (45%), a stick (35%), or a wooden sword (20%). Vanilla zombie equipment is cleared before this roll, Scattered cannot scavenge upgraded weapons, and even their leaders carry nothing stronger than wood. Ordinary Scattered no longer roll armor.
- Tier-specific leaders organize natural spawn groups and hunting/raid subgroups. Scattered leaders are visually distinguishable by leather caps and a modest health increase. Pack leaders favor stone equipment; Hunter leaders favor iron. Named keep their existing powerful leader identity and crew role system.
- Scattered followers include unarmed/wood-equipped scouts. Pack followers include scouts, guards, and limited-ammunition bow specialists (4–6 shots). Hunters retain their stronger tracking and crossbow specialists. Named have their existing scout, breacher, ranged, and guard roles.
- A player's highest observed equipment stage is saved per UUID in world persistent data. Equipment is checked every 20 server ticks, and on demand when selecting encounters. Death, unloading the player, and temporarily unequipping armor do not downgrade achieved progression. Creative and spectator players are skipped during periodic sampling; debug raid/hunt commands bypass the usual advancement gates.

## Stages and automated encounters

| Stage | Equipment milestone | Automatic hunts | Automatic raids |
| --- | --- | --- | --- |
| EARLY | No stone/iron gear | Scattered LOW only, up to 3 | SMALL, up to 4 |
| STONE | Stone/iron tool, first iron armor piece or iron ingots | Up to MEDIUM, up to 4 | Up to MEDIUM, up to 6 |
| IRON | Iron chestplate, two iron armor pieces, sufficient stored iron, or diamond gear | HIGH/EXTREME allowed, up to 6 | LARGE allowed, up to 9 |
| ADVANCED | Diamond chestplate, two diamond/netherite armor pieces, or diamond tool with substantial iron armor | Existing full pressure scaling | Existing full pressure scaling |

Only extreme hunting pressure and large raids can randomly select Named. In IRON-stage automatic encounters, any Named's rare diamond weapons/armor are downgraded to iron after group roles are assigned. ADVANCED encounters retain the original powerful Named loadout. This does not remove pre-existing threats already spawned before a player's progression changes, and it does not alter other players' individual stage records.

## Single-faction raid levels (2026-10-25 follow-up)

Raids now choose a **faction** independently of the existing SMALL/MEDIUM/LARGE pressure tier. No newly spawned raid mixes tiers, and its mandatory hunt leader is always the same archetype as all followers. The raid's faction is stored in NBT and appears in raid status/debug text. Historical active raids that were saved without a faction load safely as `LEGACY_MIXED` and finish normally.

| Faction | Natural raid size | Leader and followers |
| --- | --- | --- |
| SCATTERED | 2–4 | Scattered leader; weak Scattered with no weapon, stick, or wooden sword |
| PACK | 4–6 | Pack leader; guards, scouts, and limited-ammunition bow specialists |
| HUNTER | 5–8 | Hunter leader; scouts, guards and crossbow specialists |
| NAMED_CREW | 4–6 | Named leader; named scouts, breachers, guards, and ranged crew |

Automatic raid composition depends on *both* player progress and raid pressure: EARLY gets Scattered exclusively; STONE can get Scattered or Pack; IRON unlocks Hunters and rare Named at LARGE pressure; ADVANCED allows a higher chance of Named at LARGE pressure. Disabling Named Crews prevents Named raids. The existing raid group-size config and progression caps still apply, and an undersized or leaderless spawn attempt does not register a raid. Debug raids bypass equipment-stage restrictions but still form a single-faction raid.

## Configuration and limitations

### Named crew identity and banner leaders (2026-10-25 follow-up)

Each organized Named crew has a stable faction name, derived from its persistent crew UUID and shared by every member. The sole Named crew leader displays an individual name and crew name above its head, and carries the red offhand banner. Ordinary Named followers have no leader banner or leader nameplate, while retaining the **same Named-tier navigation, building, breaching, doors, intelligence and specialist roles**. This applies to natural Named groups and organized Named raids. Isolated Named spawned via egg or other standalone spawn paths do not create fake one-person banner crews. Existing crew IDs remain valid after loading old worlds, and old unnamed leaders gain a name when they are loaded. Custom player-provided names are not overwritten by the generated name.

### Named crew coordinated construction supplies (2026-10-26)

When a Named builder runs out of its own renewable construction-block budget, it can use one available block-budget unit belonging to an **idle member of the same crew within six blocks**. The acting builder remains the sole owner of the bridge, step, or pillar action and must still satisfy its normal geometry, collision, mob-griefing, world-permission and terrain reservation rules. The donor's own budget is decremented, and if the world rejects the placement it is refunded to that donor. Other crews, distant members, and crewmates already controlling active terrain work cannot be used. Once local supplies are depleted, the existing renewable recovery wait remains in force. This does not create blocks, change any world-save schema, or relax the existing full-safe-route-first movement policy; Hunters and lower archetypes keep their existing independent build budgets.

`spawning.wildCrossedSpawnWeight` controls the total Overworld wilderness Crossed entry weight (default 19; zero disables those natural entries). Existing `crossedSpawningEnabled` still disables the natural entries. Old per-tier `scatteredSpawnWeight`, `packSpawnWeight`, `hunterSpawnWeight`, and `namedCrewSpawnWeight` JSON keys remain readable for compatibility but no longer determine the new natural wilderness mix. `namedCrews.crewRolesEnabled` and `namedCrews.rangedCrossedEnabled` still control crew roles and ranged specialists.

Progression samples held/equipped inventory instead of a crafting or advancement history: items briefly acquired and lost between samples might not be remembered. Higher stage cannot be undone automatically. Debug-spawned or manually summoned advanced Crossed remain accessible for testing.
