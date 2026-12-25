# The ordinary Crossed

Six people who replace the flat placeholder of Scattered and Pack Crossed: `drifter`, `docker`, `hooded`, `foreman`, `runner`, `deputy`. Original characters in the manner of the comic references the user sent on 2026-12-25; all carry the cross-shaped rash.

- **Who is who:** worked out from the UUID (`CrossedPeople.of`), so a body looks the same after saving and when the population brings it back. No NBT, no networking. Changing the number or order of people reshuffles everybody once.
- **Tiers:** Scattered and Pack share all six. Hunter and Named keep their own texture.
- **Joints:** vanilla biped, so walking, swimming, attacks and camp poses work unchanged.
- **Armor:** hair, hats and hoods go under a helmet, open jackets under a chestplate, boots under boots. Beards and sleeves stay.
- **Texture:** 256x256 on a 128x128 UV grid, two texels per model pixel.

## Files

`python3 build.py` (numpy, Pillow) writes all of these; edit `people.py`, not the outputs:

- `src/main/resources/assets/crossed_nomad/crossed_people.json` and `textures/entity/crossed_people/*.png`
- `bbmodel/*.bbmodel`, for looking at in Blockbench. Changes made there are not read back.
- `previews/lineup.png`, `previews/faces.png`. The `in_game*.png` are screenshots of the real client.
