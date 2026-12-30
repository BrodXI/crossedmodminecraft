# Structures

What Crossed bases are made of, and how to make another kind.

![Left the old camp, right a new one](images/camps/before_after.jpg)

![A crew at home](images/camps/living.jpg)

## How it fits together

| Piece | What it does |
| --- | --- |
| `StructureDefinition` | One kind of base. Draws itself onto a `Canvas` from a seed |
| `Canvas` | The plan: blocks, linked blocks, attached blocks, spots, trodden ground. `at(x, z, quarters)` moves and turns everything drawn on it |
| `Plot` | The footprint: rectangles added and cut |
| `Components` | Gate, palisade, tower, lean-to, hearth, stores, board, cross, path |
| `BlueprintCheck` | Throws a drawing away if a place cannot be reached, things overlap or something floats |
| `Structures` | All definitions; draws and remembers blueprints |
| `ActivitySpot` | Where one of them can do something, which block it belongs to and whether it takes a ladder |
| `CampSite` | Puts a blueprint into the world: ground, blocks, fire |
| `LegacyCamp` | The old camp as a blueprint, so that worlds with one keep it |

Plans look south: the entrance is at positive z and the middle at the origin. `CampLayout.turn` takes them into the world. The same seed always gives the same base. Only design and seed are saved, so **a definition that is out in worlds must not draw anything else later**; give a changed one a new id.

## Another kind of base

`structure/design/ScoutPost.java` is the smallest example:

```java
Plot plot = new Plot().add(-5, -5, 4, 5).cut(3, -5, 4, -4 + dice.nextInt(2));
plot.level(canvas);
Components.gate(canvas.at(-2, 6, 0), dice);
Components.leanTo(canvas.at(-4, -3, 0), 2, dice);
Components.hearth(canvas.at(0, 1, 2 * dice.nextInt(2)), dice);
Components.path(canvas, -1, 5, 0, 1);
Components.palisade(canvas, plot, dice);
Components.alongTheWall(canvas, plot, dice);
```

1. Write a class like it and register it in `Structures`.
2. Add its id to `StructureLayoutTest`, which draws 250 seeds of each and can print them.
3. Look at it: `/crossednomad structure place scout_post 1`.
4. To have bands build it, choose it in the `SettlementKind` of their tier: [Settlements](SETTLEMENTS.md).

## Blocks

`registry/StructureBlocks`. Textures, models, loot and tags come from `tools/build_structure_assets.py`; run it again rather than editing them.

- **Each on its own:** logs, boards, stairs, slabs, fence, points. They break and drop like any other wood.
- **Linked:** cots, door, banner, board (`PanelBlock`, `CotBlock`). Whichever part goes, all of it goes, with one drop in Survival and none in Creative.
- **Hanging on something:** pot and the like (`SupportedBlock`). They come off as an item when it goes, in Creative as well, like a lantern or a torch.
- Nothing is put back once broken. Crossed do not break the blocks of a camp somebody lives in.
- Players can sleep in the cots. A Crossed in one takes it without counting as a sleeping player.

## What they do there

Sleep, sit on a log, stand by the fire, look out from the tower, mark the board, watch at the wall, walk rounds, and everything from [Camp life](CAMP_LIFE.md). A place is taken as soon as somebody sets out for it. It is free again when they leave, are alarmed, die, cannot get there, or when its block is gone. At most 60% are at the fire at once. A board takes only so many marks.

Whoever is alarmed on the tower climbs down first, unless the enemy is up there with them.

## Tests

- `StructureLayoutTest` (JUnit): every seed can be drawn, is the same twice, is not a circle, and turns there and back.
- `StructureGameTests`: all designs in all directions, linked blocks four ways, shapes, a player's night, the tower in four directions, alarm on the tower, beds, board and fire, a fight during six activities at once, saving somebody asleep and on the ladder, phases.
- `CampEntryGameTests`: six locked out of an old camp and of a new one in four directions all get in.

## Not covered

Several players at once, and base designs from other mods.
