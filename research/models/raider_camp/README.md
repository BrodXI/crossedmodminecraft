# Raider camp: Blockbench prototype

The camp a crew makes about 240 blocks from a base while it marks it and waits to raid (`CAMP` in `PopulationEngine`). Art only: nothing here is in the mod, and no Minecraft textures are used.

- `raider_camp.bbmodel`: free-format project, 16 units to a block, about 20 blocks across with its ground and 8.5 high. Groups: `ground`, `watchtower`, `great_cross`, `shelter`, `fire`, `planning_board`, `palisade`
- `previews/`: pictures rendered from the model in Blockbench
- `textures/`: textures painted for this camp. Marks, heads, boots and doors come from `../base_markings`

Rebuild (needs Python with Pillow and numpy, Playwright, and web.blockbench.net):

    python3 tools/make_camp.py /tmp/camp.json
    node tools/build_camp.js /tmp/camp.json raider_camp.bbmodel previews

Check the finished file (flickering faces, floating parts, parts poking into each other, marks off their surface, stretched textures); it also works after hand edits:

    python3 tools/audit_camp.py raider_camp.bbmodel

It does not report props that rest in the ground, or joints inside one part (a beam through its own post).

Rebuilding overwrites edits made by hand in Blockbench.

**To become a real structure** it has to be rebuilt from blocks: Minecraft structures hold blocks, not free models. Straight posts, boards, the fire and the ground can be ordinary blocks; the slanted stakes, planning board, great cross and banners need block models of their own.
