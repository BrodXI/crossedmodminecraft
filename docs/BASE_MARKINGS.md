# Base markings

Art and rules: `research/models/base_markings/README.md`. Built: marks, stakes and drops; signs of being watched; warnings and raids; crew signatures; heat and the takeover rule.

## How it works

- `ChunkMarks` is a Fabric attachment on the chunk, saved and synced. It holds one `MarkPiece` (a 16 px tile) per block face, so any full block can be marked without a new block type.
- Every server block change passes `WorldChunk.setBlockState`, where `BaseMarkings.onBlockReplaced` removes the mark. Players' blocks are removed before their drops are rolled, so the piece is kept until the end of that tick for `markDrops`.
- The drop carries the `crossed_nomad:base_markings` item component, stored in one fixed orientation so equal pieces stack.
- `HeadStakeBlock` is two halves. Only the lower half has loot and the owner, so any way of losing it gives one set.
- `tools/import_base_marking_art.py` cuts the approved art into the mod's assets.

## Rules

| Event | Result |
| --- | --- |
| Broken by hand, explosion | The drop keeps its piece |
| Placed | The piece turns to the player; floor pieces stay on top |
| Water bucket | Every face of that block is clean; the bucket stays full. Sneaking makes no difference |
| Piston | The mark moves with the block |
| Broken by Crossed, or drops nothing | The piece is lost |
| Becomes another block (stripped log, oxidised copper), falls as sand, burns | The piece is lost |

Only full, flat faces can be marked. Doors, slabs and stairs cannot.

## Warnings and visits

Built on `docs/LIVING_POPULATION_2026-12-24.md`. `PopulationEngine.attack` runs once a leader has decided to raid a base it knows.

| Leader | Raids without warning | Marking nights |
| --- | --- | --- |
| Hunter | 12% | 3 |
| Named Crew | 5% | 3 |

Scattered and Pack never raid here, because they cannot remember a base, so their rows of the original plan do not apply.

1. The group walks to a camp about 240 blocks from the base and waits (`CAMP`).
2. Each night one to three of them go to the base (`MARK`), avoid fights unless hit, leave marks and return.
3. The raid sets out at dusk on the night after the last visit.

- **Visits escalate:** a cross with a hand or a face; then crosses with scratches or boot prints; last the ring and a hand, sometimes a stake with the survivor's own head (15% Hunter, 40% Named, needs `doMobGriefing`). Every visit shows a cross in fresh blood. A named crew with its own sign adds it on the second visit.
- **Where:** outside walls first, then logs and rock, then the ground. `MarkingPlan` never picks an indoor face.
- **Near a player** somebody walks up and makes each mark by hand (`MarkingVisits` only names the place to stand; `CrossedTraversalGoal` moves them).
- **With nobody there, or a night slept away,** the visit is a record. Its marks are painted once the place is loaded and out of every player's sight.
- **Calling it off:** washing or breaking marks does nothing. Killing members until fewer than `minRaidMembers` are left does. A warning also ends after 14 days.
- **Empty house:** the raiders find nobody, leave marks and go home. They do not follow.
- **No night cycle:** the next step comes after a day and a half.
- One group announces itself at a base at a time. Warnings are saved with the group.
- Settings: `warnings` in the config file.

Balance, 24 seeds of 100 modelled days, raids launched per seed with warnings on / off: concealed 0 / 0, ordinary 0.29 / 0.25, aggressive 0.08 / 0.08, exposed 1.25 / 1.29.

## Heat and the takeover

The user asked for it in these words: "the heat and them coming should depend on how much guys they lose from you".

- **Heat** is what they hold against one player, 0 to 100%: `1 - e^(-recent dead / 20)`. The dead count half after 8 days. A kill counts when the player struck the blow or was the last to hit them, and so does everybody lost on a raid meant for that player.
- **It never finds a base.** Only `considerIntelligence` reads it, for a leader who already knows that player's base. A hidden player can kill as many as they like.
- **What it does at 100%:** 0.35 more resolve (1.2 is needed to attack), dead comrades and failed raids no longer frighten the leader, they first try to gather up to 13 people instead of 5, 24 raiders may come instead of 16, and a crew rests half as long.
- **Survived raids** are counted per base (128 blocks), only if the raiders really met a player and did not kill the one they came for. Forgotten after 60 days.
- **Takeover:** after the second one the beaten crew walks to a Named Crew within 1800 blocks, or else to stronger Hunters, and tells them. From then on nobody doubts the place, a grudge outweighs a leader's calm temper, and failed raids no longer make them give the base up while heat is 20% or more. If all raiders die, there is nobody to tell and the base has to be found again.
- **If they kill the player** during a raid, half of the heat is gone and the count of survived raids starts again.
- `/crossednomad population` shows heat, survived raids and takeovers. Settings: `heat` in the config file; `heatEnabled: false` gives the old behaviour.

Modelled raids launched in 100 days, 24 worlds, heat off / on: concealed 0 / 0, aggressive 0.04 / 0.38, ordinary 0.13 / 0.67, exposed 0.46 / 1.88. Takeovers per world: ordinary 0.08, exposed 0.33.

## Signs of being watched

Whoever knows a base may keep an eye on it without meaning to attack. `PopulationEngine.considerWatching` starts it, `PopulationWatch` holds it, `STALK` is the errand.

| | Watching | Raid warning |
| --- | --- | --- |
| Colour | Old, brown blood and carvings | Fresh, red blood |
| Painted cross | Never | On every visit |
| Pace | One visit every few days | Three nights in a row |
| Followed by | Nothing | A raid on the next night |

| Level | Reached after | Signs |
| --- | --- | --- |
| 1 | the discovery | One trace, on a tree or rock if there is one: boots, a scratch or a hand. Each crew has its habit |
| 2 | one visit that found people home | Beside a window or the door: the crew's sign, a face on the glass, or a dragged hand |
| 3 | two | Tally strokes counting nights, and a face or hand |
| 4 | three | A plan of the house or a count of the people in it, with the crew's sign or more strokes |

- **Who:** a Hunter or Named leader who was told of a base or saw it. 90% of Hunters and every Named leader start a watch, once per discovery.
- **A real walk:** one scout leaves the group, arrives at night, makes the sign by hand if a player is near, looks at the house for a while and walks back. With a player within 10 blocks and a clear view of them, they leave at once. A lone survivor of a group goes in person.
- **The report has to arrive.** A sign only becomes bolder once a scout is back and says that people live there. Two lost scouts, two empty visits, six visits or 45 days end the watch. So does the death of the one who knew.
- **Rest:** a crew waits about 4 days between visits. A base gets no sign from anybody within 3 days of its last mark, and each sign it has had adds a third to that. Nobody watches while a raid or warning is on.
- **Never a cause of raids:** a scout learns nothing that a leader judges an attack by, and marks are never read by anything.
- **Moving away works:** the watch stays with the old place, finds it empty twice and ends.
- **Signatures:** hounds, crows, watchers, serpents, reapers, butchers, knives and fangs. The other eight crew names have no approved sign and leave none.
- Settings: `watching` in the config file.

## Staying unseen

- **Coming upon a home:** a group led by a Hunter or Named that sees a survivor at home (the household things of `BaseEvidence`, in plain sight, within 64 blocks) goes quiet instead of attacking (`SPY`): 90% of Hunter groups, 95% of Named. They watch for about 25 seconds, then slip away to report. Hit from close by they fight; hit from afar, or found, they leave at once.
- **A silent look counts for little:** a leader trusts it 0.55 against 0.8 for an encounter, and looking again adds nothing (`raids.silentGlimpseTrust`).
- **Away from home nothing changed:** a Crossed who meets a player in the open attacks. So do Scattered and Pack, and groups they lead.
- **Getting close (`Sneaking`):** from 72 blocks they crouch, make no footsteps and go from cover to cover, preferring ground nobody can see and the side of the house nobody is facing. While a player looks their way they get behind something, or keep still if there is nothing. After a minute of being watched they give up for the night.
- `Sneaking` only names places to walk to; `CrossedTraversalGoal` stays the sole MOVE owner.

### Measured

`WatchBalance` plays the same seeds with watching off (before) and on (after), 100 modelled days each. With it off, 24 of 24 worlds matched the old code counter for counter. Numbers are per world.

| Play style | Worlds | Signs before / after | Worlds with a sign | Most in one world | Raid warnings | Raids | Raid change (± standard error) | Witnesses who got away |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Ordinary | 192 | 0 / 1.74 | 46% | 8 | 0.29 / 0.33 | 0.28 / 0.32 | +0.04 ± 0.04 | 87% / 87% |
| Exposed | 96 | 0 / 3.52 | 75% | 9 | 1.07 / 0.88 | 1.09 / 0.85 | -0.24 ± 0.10 | 97% / 96% |
| Concealed | 96 | 0 / 0.52 | 13% | 6 | 0.06 / 0.03 | 0.06 / 0.03 | -0.03 ± 0.02 | 100% / 100% |
| Aggressive | 96 | 0 / 0.54 | 16% | 7 | 0.09 / 0.08 | 0.08 / 0.07 | -0.01 ± 0.02 | 76% / 76% |
| Nomadic | 96 | 0 / 2.48 | 54% | 11 | 0.24 / 0.25 | 0.29 / 0.26 | -0.03 ± 0.05 | 83% / 82% |
| Evacuating | 96 | 0 / 3.52 | 72% | 12 | 0.76 / 0.74 | 0.85 / 0.74 | -0.11 ± 0.09 | 96% / 96% |

- No style shows a clear rise in raids. The drop for exposed players may be real; the likely reason, not tested, is that a crew with a scout out or lost is weaker.
- Signs at one world come about 7 days apart (median).
- A sign came before the first warning in 29 of 53 warned ordinary worlds and 32 of 52 exposed ones. In the others the leader decided to raid first.
- Nomadic: 1.93 of 2.48 signs were left at a camp already abandoned. Evacuating: 0.85 of 3.52 at the old house.
- Nomadic moves every 5 days; evacuating leaves at the first warning or raid. How people move, fight and notice a visitor (30%) is assumed.

### Measured with silent discovery

Same method, 96 worlds per style. "Before" is without watching or silent discovery, "signs only" is the table above.

| Play style | Raids before | Raids signs only | Raids now | Change from before (± standard error) | Signs now | Witnesses who got away |
| --- | --- | --- | --- | --- | --- | --- |
| Ordinary | 0.28 | 0.38 | 0.30 | +0.02 ± 0.05 | 2.16 | 91% |
| Exposed | 1.09 | 0.85 | 0.49 | -0.60 ± 0.11 | 4.47 | 98% |
| Concealed | 0.06 | 0.03 | 0.05 | -0.01 ± 0.02 | 0.98 | 100% |
| Aggressive | 0.08 | 0.07 | 0.09 | +0.01 ± 0.04 | 0.84 | 82% |
| Nomadic | 0.29 | 0.26 | 0.29 | 0.00 ± 0.06 | 3.74 | 88% |
| Evacuating | 0.85 | 0.74 | 0.44 | -0.42 ± 0.10 | 4.41 | 98% |

- `silentGlimpseTrust` was chosen on these worlds: 0.65 raised raids on concealed and aggressive players. On 96 fresh worlds each, 0.55 gave concealed 0.01 / 0.02 and aggressive 0.15 / 0.05.
- Exposed and evacuating players are now raided clearly less often. Raising `silentGlimpseTrust` brings that back, at the price above.

## Test commands

- `/crossednomad mark place <design> [finish]`: the block you look at is the bottom left corner
- `/crossednomad mark stake [fresh|old] [player]`
- `/crossednomad mark clear [radius]`
- `/crossednomad mark visit <1-4>`: every mark of one visit around you at once; 4 is what a raid on an empty house leaves
- `/crossednomad mark watch <1-4>`: the signs of one level of being watched, by a random crew
- `/crossednomad raid warn`: the nearest organized group camps, marks this place at night and then attacks
