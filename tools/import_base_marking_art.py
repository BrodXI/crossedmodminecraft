#!/usr/bin/env python3
"""Copies the approved Phase 1 base-marking art from research/ into the mod's assets.

Markings are cut into one 16 px tile per block. Stakes lose their two head elements,
because the game draws the real player head there (see HeadStakeRenderer).
Rerun after changing the approved art: python3 tools/import_base_marking_art.py
"""
import json, shutil, sys
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ART = ROOT / "research/models/base_markings"
OUT = ROOT / "src/main/resources/assets/crossed_nomad"
MARKS = ["handprint_press", "handprint_slide_down", "handprint_brute", "cross_single_quick", "cross_single_heavy",
         "cross_double_barred", "cross_double_large_small", "scratch_rake", "scratch_distance", "cross_circled_frenzied",
         "claim_three_crews", "claim_struck_out", "face_press", "boot_prints", "night_tally", "headcount", "floor_plan",
         "crew_hounds", "crew_crows", "crew_watchers", "crew_serpents", "crew_reapers", "crew_butchers", "crew_knives",
         "crew_fangs"]
STAKES = {"stake_survivor": "head_stake_fresh", "stake_old": "head_stake_old"}


def main() -> int:
    tiles = OUT / "textures/block/marking"
    props = OUT / "textures/block/base_markings"
    models = OUT / "models/block"
    for folder in (tiles, props):
        shutil.rmtree(folder, ignore_errors=True)
        folder.mkdir(parents=True)
    models.mkdir(parents=True, exist_ok=True)
    for mark in MARKS:
        sources = sorted((ART / "textures/markings").glob(f"*/{mark}_*.png"))
        if not sources:
            sys.exit(f"no art for {mark}")
        for source in sources:
            image = Image.open(source).convert("RGBA")
            for row in range(image.height // 16):
                for col in range(image.width // 16):
                    tile = image.crop((col * 16, row * 16, col * 16 + 16, row * 16 + 16))
                    if not tile.getbbox():
                        print("empty tile:", source.stem, col, row)
                    tile.save(tiles / f"{source.stem}_{col}_{row}.png")
            print(source.stem, image.width // 16, "x", image.height // 16)
    for stake, name in STAKES.items():
        model = json.loads((ART / f"export/{stake}.json").read_text())
        model["elements"] = [e for e in model["elements"] if e.get("name") not in ("head", "head_overlay")]
        used = {f["texture"][1:] for e in model["elements"] for f in e["faces"].values()}
        model["textures"] = {k: v for k, v in model["textures"].items() if k in used}
        model["textures"]["particle"] = "crossed_nomad:block/base_markings/stake_wood"
        for texture in model["textures"].values():
            file = texture.rsplit("/", 1)[1] + ".png"
            shutil.copyfile(ART / "textures/props" / file, props / file)
        (models / f"{name}.json").write_text(json.dumps(model, indent=1) + "\n")
    entity = OUT / "textures/entity/head_stake"
    entity.mkdir(parents=True, exist_ok=True)
    for wound in ("wound_fresh", "wound_old"):
        shutil.copyfile(ART / f"textures/props/{wound}.png", entity / f"{wound}.png")
    return 0


if __name__ == "__main__":
    sys.exit(main())
