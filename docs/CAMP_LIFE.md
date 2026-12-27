# Camp life

Bands that live in one place now put up a raider camp there and live in it. Nobody is spawned for show: the people are the group members the living population already knew.

## The camp

- New camps are drawn from a seed out of real blocks: see [Structures](STRUCTURES.md). What follows about the model is only true of camps from before that. They keep their blocks and their layout; only new camps are built the new way.
- The approved Blockbench model was baked into real blocks by `research/models/raider_camp/tools/bake_camp.py` (544 pieces, 42 of them without collision). Run it again after changing the model.
- `CampSite` only builds on level natural ground, never where players have spent much time, near a village, or in anybody's sight.
- The ladder can be climbed, crates hold loot, and the fire burns, can be put out with water and lit again. In new camps Crossed climb the tower to look out; in the old ones they do not, because its ladder comes up right where somebody would have to stand.
- `PopulationCamp` keeps place, facing, mood and unsorted finds. A deserted one stays and may be taken over.

## Building it

Camps are not simply there any more. The people who are going to live in one put it up.

- **Phases** (`CampPlan.Part`): one after the other, and the next one is not begun before the last one is done. The material for a phase is taken from the stores all at once or not at all, so a band that runs short stops between two phases and never in the middle of one. Camps found out of sight are always at the end of a phase.
- **Plan** (`CampPlan`): ground, fireplace, shelter and stores always; fence, board, cross and tower depend on the size of the band and on a seed. A part is cut into steps of at most eight pieces (16 columns for the ground). Bands before an attack only put up a shelter and a board.
- **Pace and material** (`PopulationEngine.construct`): work costs time and supplies from the camp's own store. No supplies, no progress; it goes on when a party brings some. Upkeep for one day is never built with. All of it is in the books (`Flow.BUILT`).
- **Nobody near:** progress is a number that is saved. What was worked for appears only while nobody can see it, never more than was paid for.
- **Somebody near:** nothing appears by itself. Up to five people at a time (two thirds of the band) fetch material for four steps, walk to the place, dig or hammer, and set two blocks a second at most, each. While there is work by day nobody else makes themselves comfortable for more than a few seconds. Ground that is level already is only trodden down, up to four patches a second. Watching neither speeds a camp up nor holds it back.
- **They stay with it:** while there is material and something to build, nobody runs after animals, no idle outing takes the whole band away, and at least half of them stay when a party goes out. A leader who strays does not take the camp along; the others go on and the leader comes home. Traces of old fights and killed animals, mostly their own, do not draw anybody away; explosions, alarm bells and players still do. Nobody goes to sleep by day, and whoever is up on a hill or more than 20 blocks off comes back before they get work.
- **First sight:** bands in land nobody has seen have lived there for up to 12 days, so most of their camps are finished. The state is worked out once and saved, not rolled when a player comes near.
- **Later:** a band with plenty now and then adds a part it does not have yet.
- **Hillsides:** about a quarter of the bands look for a slope first and cut a level place into it: at most 450 blocks, nothing outside of the terrace, no fence, cross or tower, bushes in front.
- **Never:** in or beside blocks that people make, in land players have lived in, or into water. A column that has changed since the site was marked out is left alone. In front of people `mobGriefing` counts as well.
- **Damage:** a broken block is not given back.
- **Old saves:** camps without a plan stay complete.

![One camp at four stages](images/camps/building.jpg)

![Digging](images/camps/digging.jpg)

At work they are drawn with a shovel or an axe (`CampTools`, picture only). They keep their own weapon and fight with it at once. With the game rule `doMobSpawning` off the whole population stands still, builders included.

By night two thirds of the hands go on building. Tall parts are put up from the ground; nobody climbs. Crates that appear out of sight hold loot; crates built in front of somebody start empty.

### How fast by hand

`StructureGameTests.theyBuildInPhasesAndFinishEachOfThem`: six people on flat ground with material for all of it, in ticks from the start: ground 1480, fireplace 1920, stores 2260, shelter 3380, tower 4260, fence 6180, board 6300. That is about five minutes for the whole camp; before, only the first five phases were up after 8900.

### How many are finished

`ConstructionSimulation <seeds> <days> <EXPOSED|ORDINARY|NOMADIC> [camps.key=value ...]` on the test classpath. 8 worlds, 100 days, a modelled player; this is a model, not a measurement of real play.

| Player | Camps seen | Finished at first sight | Finished, all homes on any day |
| --- | --- | --- | --- |
| Settled in the open | 20 | 80% | 96% |
| Settled, careful | 23 | 74% | 96% |
| Travelling | 45 | 84% | 98% |

`buildingDays` is the main setting.

### On natural land

`runPopulationSoak -Psoak=construction` puts camps on one natural place after another and compares the land before and after; `construction-live` watches one band build. On two seeds, 14 hillside camps: 153 to 347 blocks dug, 92 to 110 pieces, nothing changed outside, 4 to 28 ms to put one up at once, at most 59 ms to look for a slope (once per camp and try).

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

- **Locked out:** whoever is after somebody on the other side of the wall and finds no way walks round to the gate first (`CampLife.passage`). With any complete way there this stays out of it.

## The one exception to walking

`CampRole.climb` takes somebody up and down a ladder of their camp, a small step at a time and with collisions. `CampRole.shuffle` does the last steps onto a seat or bed with `Entity.move`, collisions included, 3.2 blocks at most. The same steps bring somebody out of a corner or out of the flames (`CampRole.stepOut`) when no path to the gate starts where they stand and they have no target.

A fence surrounds the camp, so whoever leaves goes to the gate first (`CampLife.gate`). Stragglers walk after the others instead of straight to their leader (`catchUp`).

A party on its way home first goes by eye. Once held up, or no nearer for 20 seconds, each of them looks for the way over land as raiders do (`OverlandRoute`, one search at a time for everybody) and keeps to it until they are in (`findWayHome`). The first at the gate leads the others in. In Dot's one trial from a river bank below the camp, four of four were back after 2671 to 6290 ticks; the last came in on its own after the group had merged.

An animal that nobody gets any nearer to for 20 seconds, and that has not been hurt either, is left alone for five minutes (`Crossed.tickPrey`). Players, villagers and golems are hunted as before.

## Stray arrows

Crossed no longer take revenge on each other. A companion's arrow still hurts, but it used to start fights to the death during an alarm.

## Settings and commands

`camps` in `config/crossed_nomad.json`: `campsEnabled`, `structuresEnabled`, `scavengingEnabled`, `minGroupSize` 5, `maxGroupSize` 16.

For building: `constructionEnabled` (off: camps stand complete, as before), `buildingDays` 0.25 (for eight people), `constructionSupplies` 10, `constructionReserveDays` 1, `settledDays` 12, `builders` 5, `hiddenShare` 0.25, `expansionChancePerDay` 0.15.

`constructionDays` and `maxBuilders` were the names of the first and the sixth until the camps were made faster. They are ignored now, so that an existing file does not keep the old pace.

- `/crossednomad camp spawn [size] [kind]` puts a camp with a band about 40 blocks ahead, for testing.
- `/crossednomad camp build [size] [kind]` puts a band there that has only just marked out its site and has material for all of it. Kinds: [Settlements](SETTLEMENTS.md).
- `/crossednomad structure place <design> [seed]` puts up an empty structure around where one stands.
- `/crossednomad camp info` lists the nearest camps, who is at home and how long the food lasts, and how far they have got with building. What parties bring home is real: `docs/SURVIVAL_SYSTEMS_2026-12-25.md`.

## Tests

`StructureGameTests` and `CampEntryGameTests`: see [Structures](STRUCTURES.md). `CampLifeGameTests` (building, places, a day, alarm, reload, scavenging, building out of sight, relighting the fire, corners, flames, stray arrows) and `CampEngineTest`. Building: `CampConstructionTest` (plan, pace, books, saves) and `CampConstructionGameTests` (by hand in front of a player, without material, out of sight, hillside).
