# Camp life

Bands that live in one place now put up a raider camp there and live in it. Nobody is spawned for show: the people are the group members the living population already knew.

## The camp

- The approved Blockbench model is baked into real blocks by `research/models/raider_camp/tools/bake_camp.py` (544 pieces, 42 of them without collision). Run it again after changing the model.
- `CampSite` only builds on level natural ground, never where players have spent much time, near a village, or in anybody's sight.
- The ladder can be climbed, crates hold loot, and the fire burns, can be put out with water and lit again. Crossed do not use the tower.
- `PopulationCamp` keeps place, facing, mood and unsorted finds. A camp is built once; a deserted one stays and may be taken over.

## What they do

- `CampRoutine` has no timetable. Hour, mood of the camp, tier, temper and what somebody did last only shift the odds, and everybody decides alone and for a time of their own.
- `CampLife` finds a free, reachable spot, walks them there through `setRoamDestination`, and hands over to `CampRole`, which holds the pose. Poses are blended on the client by `CampPoser`.
- Nobody stands guard like a soldier. They slouch, stare, pace and listen.
- Parties of usually two to four, sometimes nearly everybody, go scavenging, poke about out there, walk home and put what they found into a crate. A party is an ordinary group with a `parent`.
- On the way a party only walks stretches it has found a path for. If the one in front is trapped, another leads; if a place cannot be reached, they try elsewhere or go home.
- Whoever comes home walks to the gate and in through it. The party counts as home, and its find as brought, once everybody with a body is inside, or two minutes after they got near.
- Whoever falls behind walks after the others, one detour at a time, and `/crossednomad camp info` lists them as on their way back. Out of sight they may finish the way as a record, which takes as long as walking.
- Nobody who sits, squats or lies can be shoved off their place.
- A target, a hit or a noise ends an activity at once. They get up first, fight, and go back to camp life some time after it is over.
- Activity and place are saved with each body, camps and parties with the population.

## The one exception to walking

`CampRole.shuffle` does the last steps onto a seat or bed with `Entity.move`, collisions included, 3.2 blocks at most. The same steps bring somebody out of a corner or out of the flames (`CampRole.stepOut`) when no path to the gate starts where they stand and they have no target.

A fence surrounds the camp, so whoever leaves goes to the gate first (`CampLife.gate`). Stragglers walk after the others instead of straight to their leader (`catchUp`).

## Stray arrows

Crossed no longer take revenge on each other. A companion's arrow still hurts, but it used to start fights to the death during an alarm.

## Settings and commands

`camps` in `config/crossed_nomad.json`: `campsEnabled`, `structuresEnabled`, `scavengingEnabled`, `minGroupSize` 5, `maxGroupSize` 16.

- `/crossednomad camp spawn [size]` puts a camp with a crew about 40 blocks ahead, for testing.
- `/crossednomad camp info` lists the nearest camps, who is at home and how long the food lasts. What parties bring home is real: `docs/SURVIVAL_SYSTEMS_2026-12-25.md`.

## Tests

`CampLifeGameTests` (building, places, a day, alarm, reload, scavenging, building out of sight, relighting the fire, corners, flames, stray arrows) and `CampEngineTest`.
