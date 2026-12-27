# The Crossed people

Ten people who replace the flat placeholders. Scattered and Pack: `drifter`, `docker`, `hooded`, `foreman`, `runner`, `deputy`. Hunter: `tracker`, `stalker`. Named: `ringleader`, `enforcer`. Original characters in the manner of the comic references the user sent on 2026-12-25; all carry the cross-shaped rash.

- **Who is who:** worked out from the UUID (`CrossedPeople.of`), so a body looks the same after saving and when the population brings it back. No NBT, no networking. Changing the number or order of people reshuffles everybody once.
- **Tiers:** Scattered and Pack share six, Hunter and Named have two each (`CrossedPeople.ORDINARY/HUNTERS/NAMED`).
- **Joints:** vanilla biped plus a waist, elbows, knees and ankles. Boxes around the torso are cut at the waist by `trunk()`, limbs by `limb()`; a half-turned middle piece fills each bend. All motion is computed in `CrossedMotion`; the Brute uses the same code.
- **Face:** the lower jaw is a joint of its own, with teeth, tongue and beard; the head cube is cut at the lip (`LIP` in `people.py`). Eyelids are a part that is only drawn during a blink. Mouths must be painted so that the upper teeth end above row 13.
- **Armor:** hair, hats and hoods go under a helmet, open jackets under a chestplate, boots under boots. Beards and sleeves stay.
- **Texture:** 256x256 on a 128x128 UV grid, two texels per model pixel.

## Files

`python3 build.py` (numpy, Pillow) writes all of these; edit `people.py`, not the outputs:

- `src/main/resources/assets/crossed_nomad/crossed_people.json` and `textures/entity/crossed_people/*.png`
- `bbmodel/*.bbmodel`, for looking at in Blockbench. Changes made there are not read back.
- `previews/lineup.png`, `previews/faces.png`. The `in_game*.png` are screenshots of the real client.

## Checking a change

- `python3 audit.py` looks for faces that flicker, loose pieces and stretched texture in every model, the Brute included. The people must report 0; the 56 stretched ones of the Brute are teeth, nails and cords.
- `python3 poses.py <folder>` draws everybody in extreme poses, from several sides.
