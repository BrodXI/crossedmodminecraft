# Living population

Replaces natural spawning, Heat, Trace, Disturbance, hunting parties, player progression stages and scheduled raids. Since 2026-12-25 leaders who know a base are driven by how many they lost to its owner ("Heat and the takeover" in `docs/BASE_MARKINGS.md`); nothing else counts points against a player.

## Shape

Every Crossed in the Overworld is one record in `PopulationState` (saved as `crossed_nomad_population`). A record is either *simulated* or *physical*, never both.

| Piece | Job |
|---|---|
| `PopulationEngine` | All rules: seeding, travel, meeting, telling, judging, raids, villages. No Minecraft world access, so tests and simulations run the shipped code. |
| `PopulationDirector` | Turns records into entities and back, reports what entities see, gives groups their next waypoint. |
| `VillageWatcher` | Registers generated villages and counts who is really in them. |
| `BaseEvidence` | Decides whether a witness can tell that somebody lives here. |
| `CrossedRaidManager` | Runs the live part of a raid the engine has started. It cannot start one. |

`CrossedTraversalGoal` is still the only MOVE owner. The director only sets a roam destination, which two objective providers offer: `withdrawal` (after pursuit) and `roaming` (last). Neither may build or break.

## Consistency

- `PopulationState.groupOf` decides who exists. An entity stores only its record's *generation*.
- Folding an entity back into a record raises the generation. A copy that later loads from an old chunk has a lower one and is discarded.
- Records marked physical without a loaded body wait for the chunk, then become simulated again.
- Bodies are captured whenever the state is saved.
- Crossed from older worlds, spawn eggs and converted villagers are adopted when they load. Named crews keep their crew ID.
- Health, equipment and memories survive the round trip. Drops cannot repeat because a body with the same UUID cannot exist twice.

## Encounters

- A 512x512 region is seeded once, when a player first comes within two regions of it, with about `groupsPerRegion` groups scaled by biome.
- Group sizes: 20% alone, 40% 2-4, 25% 5-9, 10% 10-20, 4% 21-50, 1% crew.
- Day, night and light do not matter.
- Groups roam around their own ground. Only migration moves that ground.
- Scattered and Packs without a camp wander over up to about 240 blocks of it, in stretches of 130 to 300 blocks that keep their heading (`PopulationEngine.pressOn`), past cleared villages and deserted camps, with a break now and then. See [Wayfaring](domains/population.md#bands-without-a-camp).
- Deaths leave a loss that fades by half every `lossMemoryDays`. Groups avoid such land and newcomers stay away from it.
- Newcomers only appear at least `replenishMinDistance` from every player.
- A group becomes physical on natural open ground, never near a bed or in lit rooms, at least `minAppearDistance` away, and never where a player is looking at it.

## Knowledge

| Tier | Entries | Kept for | Can tell others |
|---|---|---|---|
| Scattered | 1 (sightings) | 6 hours | no |
| Pack | 3 (not bases) | 2 days | no |
| Hunter | 8 | 8 days | yes |
| Named | 16 | 16 days x intelligence | yes |

- A base is known only after a Hunter or Named has seen a survivor amid three kinds of household blocks, one of them in plain sight.
- A witness may break off, walk to a crew and tell its leader. Retelling keeps the original time, adds error and stops after three hops. Killing the witness first ends it.
- A messenger heads for the ground of the nearest organized group within 1500 blocks. That it knows where that ground is, is assumed rather than learned.

## Raids

Only `PopulationEngine.considerIntelligence` can start one, from what that leader personally knows. `RaidJudgement` weighs age and confirmation of the news, strength, known deaths near the target, distance and temperament, and answers attack, scout, recruit, postpone or abandon. The raiders are the group itself, setting out from where it stands. Most attacks are announced first: see `docs/BASE_MARKINGS.md`. Afterwards it rests 6-14 days, longer after losses, and drops or devalues the target.

The live raid takes over within 64 blocks. Before that the group walks by waypoints.

## Measured balance

Measured before food, world age and founded crews. Current numbers: `docs/SURVIVAL_SYSTEMS_2026-12-25.md`.

24 seeds, 100 modelled days, per seed averages. The survivors are models with assumed habits: how often they are out, how visible the base is, whether they hunt down witnesses. A hidden shelter counts as visible to 30% of witnesses who come near.

| Survivor | Raids launched | Raids that arrived | Seeds with none | Encounters/day | Pack attacks/day |
|---|---|---|---|---|---|
| Concealed | 0 | 0 | 100% | 0.20 | 0.12 |
| Ordinary | 0.25 | 0.25 | 75% | 0.76 | 0.41 |
| Aggressive (kills witnesses) | 0.08 | 0.04 | 92% | 1.50 | 0.80 |
| Exposed (lets witnesses go) | 1.29 | 0.88 | 29% | 1.08 | 0.55 |

- Exposed survivors saw at most four raids in 100 days, with a median gap of 12 days. Two different crews can occasionally come within a day of each other.
- Population grew from about 735 to 1150-1200 as more land was seeded and refilled (about 1980 for the aggressive survivor, who travels most).
- Clearing 700 blocks around home left 2 Crossed within 400 blocks after two days, 12 after twelve, 45 after twenty and 83 after sixty; 70 lived there before.

## Server cost

`populationSoak` over the same 8000-tick walk, alone on a 4-core cloud machine, one run each: mean tick 4.4 ms with the population off, 6.6 ms with it on (710 people recorded, up to 47 bodies). Worst ticks were chunk generation in both (782 and 840 ms). In that run none of 91 arrivals was in the player's view.

## Known limits

- A group boxed in by terrain with no player near and nobody looking continues as a record for 40 blocks, taking longer than walking would, and then becomes physical again. It is the same rule distant groups follow.
- If even that fails, the errand is dropped. A raid on a player atop steep mountains can turn back. Raids now plan their way round water and ravines, see `SURVIVAL_SYSTEMS_2026-12-25.md`.
- Outside the Overworld no population is kept.

## Villages

- New villages use vanilla's own abandoned layouts 90% of the time, in all five village biomes. Zombie villagers are left out and Crossed live there instead, more in larger villages; some hold a crew.
- States: peaceful, under invasion, overrun, cleared, resettled. A loaded village changes only by counting who is there. An unloaded one is fought out by strength, never by timer.
- Villages from before this update are noted but never changed while unloaded.
- Modded village pools without an abandoned variant are left alone.

## Old worlds

Old saved data for the removed systems is ignored. Old configuration keys are ignored and left in the file. Chunks already generated keep their villages.

## Commands

`/crossednomad population`, `population groups`, `population villages`. `/crossednomad raid start` now sends the nearest existing organized group, on foot.

Camps and what people do there: `docs/CAMP_LIFE.md`. Raid damage, food, world age and Named crews: `docs/SURVIVAL_SYSTEMS_2026-12-25.md`.
