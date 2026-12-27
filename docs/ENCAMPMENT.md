# Encampments: the lower tier

Where a band led by a Scattered or a Pack stops for a few days: a fire, a few things to crawl under, some rubbish. No wall, no gate, no guards, no plan. It is dangerous because of how many there are and what they are like.

![Scattered](images/settlements/encampment_scattered.jpg)
![A Pack](images/settlements/encampment_pack.jpg)

## Against the middle tier

| | Scattered | Pack | Raider camp (middle) |
| --- | --- | --- | --- |
| Design | `encampment_scattered` | `encampment_pack` | `raider_camp` |
| Who | led by a Scattered, up to 9 | led by a Pack, or 10 and more | led by a Hunter |
| How many settle | 3-24 | 3-24 | 5-16 |
| Blocks, average of 250 drawings | 49 | 86 | 444 |
| Beds | 2-4 | 5-7 | 2 on average |
| Posts to keep watch from | none | none | 5.7 on average |
| Ways in | open; two or three trodden ones | the same | one gate, one gap |
| Stays | 2-6 days | 2-6 days | for good |
| Supplies kept | as many as there are people | the same | what they bring home |

## What it looks like

`structure/design/Encampment`, one class for both. They differ in `Density`: how much there is and how close together. The parts are in `EncampmentComponents`: a fire with trunks to sit on, a roof out of scraps, a hovel, a windbreak, bedding on the ground, a crate, a heap of what they have picked up, bits of a barricade, a skull on a post. Everything is put down at random angles and distances from the fire; what finds no room is left out, except a place to sleep and one piece of barricade. The way south and one or two others stay open and are trodden.

Two rules for whoever draws something like it:

- Nothing on the ground that one can walk over but not through (carpet, skull, `head_stake`). Vanilla leads a walk across it, the check for a safe walk refuses it, and whoever has one on the shortest way stands still.
- `fronts` at least three blocks outside the levelled ground. As long as somebody is on that ground they are sent to the front, so with a closer one a band that wants to leave stands in front of it for good.

A design that is out never changes what it draws. For another look, add a design with a new id.

## Who stops, where and until when

`settlement/EncampmentStay`. Every band has its own rhythm, worked out from its id and the clock: a stay of `encampmentDays` (half as long to half as long again), then roaming, so that `encampmentShare` of the time is spent on stays. Nothing is saved about it and nothing is rolled because a player came near.

- A band in such a stretch stops where it happens to rest, within 200 blocks of the middle of its ground. Its ground does not move (`moveIn`), so bands do not drift.
- They roam nearly as much as before, all of them at once: nobody could tell the others where to wait. They come back to sleep. About 55 % of the time somebody is at the fire.
- They live off the land as before (`GroupEconomy.live` without a camp). No parties, no upkeep, no extension, no raids they did not have before.
- `PopulationCamp.until` says when they leave. What is lying there they take along; the place stays, deserted, and other simple bands may take it.
- Those who can plan neither move in nor mind one next door. A band whose leader has become a Hunter leaves its own as soon as nobody is looking.
- A simple band that already lives in a palisade (its Hunter has died) stays there, as before.
- When there are 256 camps, deserted encampments are forgotten first.

What they do there: `EncampmentKind.lean`. More wandering, pacing, quarrels, brawls and rummaging, less work on their gear, never a post, a round, a board or a cross.

## Settings (`camps`)

| | |
| --- | --- |
| `encampmentsEnabled` | off: simple bands settle nowhere, exactly as before. Existing ones are left at once. |
| `encampmentMinSize`, `encampmentMaxSize` | 3 and 24 |
| `encampmentDays` | 4 |
| `encampmentShare` | 0.2, at most 0.6 |

## Measured

`EncampmentSimulation <seeds> <days> <style> [camps.x=y ...]`, ORDINARY, 100 days, 128 seeds:

| | without | with |
| --- | --- | --- |
| Encounters a day | 0.801 ± 0.017 | 0.807 ± 0.018 |
| Raids in 100 days | 0.45 | 0.55 |
| Starved | 15.1 | 15.0 |
| Moves because of hunger | 245 | 259 |
| People on day 100 | 1120 | 1118 |
| Bands on the move, day 10 / 100 | 52 % / 56 % | 53 % / 57 % |
| Middle and upper camps per 1000 x 1000, day 30 / 50 / 100 | 0.13 / 0.28 / 0.81 | 0.14 / 0.29 / 0.83 |
| Most camps at once | 22 | 45 |
| Population engine, a step of 100 ticks | 138 µs | 221 µs |

Other ways to play, without and with encampments:

| | Encounters a day | Raids | Most camps at once |
| --- | --- | --- | --- |
| EXPOSED, 64 seeds, 100 days | 1.092 ± 0.034, 1.066 ± 0.032 | 1.41, 1.06 | 20, 41 |
| NOMADIC, 12 seeds, 60 days | 1.32 ± 0.10, 1.24 ± 0.08 | 0.17, 0.08 | 33, 126 |

Raids are rare and differ this much from one set of seeds to the next. The engine cost is wall time on a busy machine, only good for comparing the two columns.

Encampments per 1000 x 1000 blocks:

| Day | 1 | 3 | 5 | 10 | 20 | 30 | 50 | 70 | 100 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| lived in | 1.01 | 1.10 | 1.59 | 1.53 | 1.46 | 1.40 | 1.32 | 1.29 | 1.21 |
| deserted | 0 | 0.02 | 0.03 | 0.12 | 0.24 | 0.36 | 0.58 | 0.74 | 0.97 |

With `encampmentsEnabled` off the simulation gives the same numbers as the version before, to the last digit.

## Tests

`EncampmentTest` (JUnit): 250 drawings of each kind, who stops and for how long, saving, moving on, moving in. `EncampmentGameTests`: the same out of real blocks and with real people.

## Known limits

- `CampLife` sends whoever leaves a camp to its first front. Here that means they mostly set out to the same side, though they could go anywhere. Pursuit is not affected.
