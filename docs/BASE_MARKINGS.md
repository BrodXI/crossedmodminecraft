# Base markings

Art and rules: `research/models/base_markings/README.md`. Phases 1 (marks, stakes, drops) and 2 (warnings, marking visits, raids) are built. Phase 3 (crew signatures, takeover) is not.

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

- **Visits escalate:** one hand, face or slash; then crosses with scratches or boot prints; last the ring and a hand, sometimes a stake with the survivor's own head (15% Hunter, 40% Named, needs `doMobGriefing`).
- **Where:** outside walls first, then logs and rock, then the ground. `MarkingPlan` never picks an indoor face.
- **Near a player** somebody walks up and makes each mark by hand (`MarkingVisits` only names the place to stand; `CrossedTraversalGoal` moves them).
- **With nobody there, or a night slept away,** the visit is a record. Its marks are painted once the place is loaded and out of every player's sight.
- **Calling it off:** washing or breaking marks does nothing. Killing members until fewer than `minRaidMembers` are left does. A warning also ends after 14 days.
- **Empty house:** the raiders find nobody, leave marks and go home. They do not follow.
- **No night cycle:** the next step comes after a day and a half.
- One group announces itself at a base at a time. Warnings are saved with the group.
- Settings: `warnings` in the config file.

Balance, 24 seeds of 100 modelled days, raids launched per seed with warnings on / off: concealed 0 / 0, ordinary 0.29 / 0.25, aggressive 0.08 / 0.08, exposed 1.25 / 1.29.

## Test commands

- `/crossednomad mark place <design> [finish]`: the block you look at is the bottom left corner
- `/crossednomad mark stake [fresh|old] [player]`
- `/crossednomad mark clear [radius]`
- `/crossednomad mark visit <1-4>`: every mark of one visit around you at once; 4 is what a raid on an empty house leaves
- `/crossednomad raid warn`: the nearest organized group camps, marks this place at night and then attacks
