"""Writes textures, game geometry, Blockbench projects and previews: python3 build.py"""
import json, pathlib
from PIL import Image
from people import PEOPLE
from people_core import render

HERE = pathlib.Path(__file__).parent
ASSETS = HERE.parents[2] / "src/main/resources/assets/crossed_nomad"
TEXTURES = ASSETS / "textures/entity/crossed_people"

def main():
    for d in (TEXTURES, HERE / "bbmodel", HERE / "previews"): d.mkdir(parents=True, exist_ok=True)
    people = [make() for make in PEOPLE]
    for p in people:
        p.texture().save(TEXTURES / f"{p.name}.png")
        (HERE / "bbmodel" / f"{p.name}.bbmodel").write_text(json.dumps(p.bbmodel(), separators=(",", ":")))
    (ASSETS / "crossed_people.json").write_text(json.dumps([p.game() for p in people], separators=(",", ":")) + "\n")
    w, h = 250, 500
    sheet = Image.new("RGB", (w * len(people), h * 2))
    faces = Image.new("RGB", (400 * 5, 400 * 2))
    for i, p in enumerate(people):
        sheet.paste(render(p, 28, 8, 13, (w, h)), (w * i, 0))
        sheet.paste(render(p, 208, 8, 13, (w, h)), (w * i, h))
        faces.paste(render(p, 18, 4, 28, (400, 400), crop=(0, -3, 0)), (400 * (i % 5), 400 * (i // 5)))
    sheet.save(HERE / "previews/lineup.png")
    faces.save(HERE / "previews/faces.png")

if __name__ == "__main__":
    main()
