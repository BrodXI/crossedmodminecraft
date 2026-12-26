# Crossed base markings: visual prototypes

Prototype art and simulated rules only. Nothing here is wired into the mod.

- `previews/sheets/`: numbered comparison sheets (`00_overview.png` first), plus `11_distance_test.png` and `12_block_breaking.png`
- `previews/closeups/`: one close-up per design
- `previews/scenes/`: first-person cabin scenarios, day and night
- `bbmodel/`: editable Blockbench projects. `showcase_cabin` holds all five scenarios as groups `S1`-`S5`; toggle their visibility
- `textures/markings/`: transparent PNGs, binary alpha, 16 px per block
- `textures/props/`: textures shared by the 3D props
- `export/`: Java block models. `export/decals/` has one overlay plane per marking size; set `#marking`

## Recommendation

**First release**

| Design | Use |
| --- | --- |
| 1.1 Press, 1.3 Slide down, 1.6 Brute hand | First sign of a visit; hand size tells which Crossed came |
| 2.1 Quick slash, 2.2 Heavy | Suspected survivor activity |
| 3.3 Double-barred, 3.4 Large and small | Confirmed settlement |
| 4.1 Claw rake, 4.3 Arrow + distance | Trail markers on trees and stone |
| 5.2 Frenzied ring | High-value target |
| 6.2 Three crews, 6.3 Rival struck out | Claims; ages stack, so history is visible |
| 7.1 Hounds, 7.2 Crows, 7.3 Watchers, 7.4 Serpents | Clearest signatures; names match `NamedCrewNames` |
| 8.1 Fresh kill, 8.3 Old warning | Rare, organized crews only |
| 9.1 Boots at the door, 10.2 Face on glass, 10.4 Boot prints, 10.6 Pointer cairn | Best "someone was here" pieces |

**Later:** 7.5 to 7.8, 8.2, 8.4, 9.2, 9.3, 9.5, 10.1, 10.3, 10.5.

**Cut or rework:** 2.3 and 2.4 (too close to 2.1 at range), 3.1 (reads as two unrelated marks), 4.4 (easily read as a plain arrow), 8.5 (stacked pair) and 9.4 (strong, but they tip from threat into spectacle).

Escalate slowly: one small mark, then repeat visits, then crew marks. Heads and displays lose their effect if they are common.

## Heads

Only player heads are used. Each is a normal 8x8x8 player head reading the standard 64x64 skin layout, with wounds, moss or blindfold on a separate overlay 0.25 px out, like the hat layer. The four faces are original placeholder skins; a real player's skin should fit the same layout, but that has not been tried.

## Marking rules (simulated, not in the mod)

Designs approved 2026-12-24. Story: `previews/sheets/13_playthrough.png`. Numbers: `previews/playthrough_numbers.txt`.

**Warnings.** The raid roll in `CrossedRaidManager` stays as it is. When it succeeds, the group either raids at once or starts marking, one visit per night, and raids on the night after its last visit.

| Group | Raids without warning | Marking nights |
| --- | --- | --- |
| Scattered | 45% | 1 |
| Pack | 25% | 2 |
| Hunter | 12% | 3 |
| Named Crew | 5% | 3, with the crew signature |

After two raids survived at one base, Hunters or a Named Crew take over. Without this rule Named Crews never raided in the simulation, because large raids need 600 Disturbance.

**Breaking and moving.** The broken block drops with its piece of the marking on it. Placing it puts the piece back, turned towards the player. Marked blocks do not stack with clean ones. Blocks that drop nothing lose their piece.

**Washing.** Using a water bucket on a marked block cleans that block. Neither washing nor breaking cancels the raid.

**Stakes.** A broken stake drops the player head, two sticks, string and cobblestone.

**Leaving.** The group raids the empty house and does not follow.

The raid chances, sizes, cooldowns and Heat gains are copied from the mod. Player behaviour and every number in the table above are guesses to tune.

## Before integration

- `showcase_cabin.bbmodel`, `markings_catalog.bbmodel`, `tools/specs/scene.json` and `tools/specs/catalog.json` embed vanilla Minecraft textures for the backdrops, so `.gitignore` keeps them out of the repository. Rebuild them locally. The markings and props are original.
- Previews imitate Minecraft lighting inside Blockbench. They are not in-game screenshots.
- `stake_*`, `effigy` and `taken_door` are up to two blocks tall, and `pointer_cairn` and the effigy's arms overhang their block.
- Props face south (+Z).

## Rebuild

`tools/markings.py`, `props.py`, then `scene.py` and `catalog.py` (each takes the path to vanilla `textures/block`), then `build.js` inside Blockbench, then `sheets.py`. `audit.py` checks prop geometry.

Playthrough: `playthrough_sim.py`, then `story.js` inside Blockbench, then `story_sheet.py`.
