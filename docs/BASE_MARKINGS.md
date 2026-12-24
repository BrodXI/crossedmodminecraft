# Base markings

Art and rules: `research/models/base_markings/README.md`. Phase 1 (marks, stakes, drops, debug command) is built. Phase 2 (warnings, marking visits, raids) and Phase 3 (crew signatures, takeover) are not.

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

## Test commands

- `/crossednomad mark place <design> [finish]`: the block you look at is the bottom left corner
- `/crossednomad mark stake [fresh|old] [player]`
- `/crossednomad mark clear [radius]`
