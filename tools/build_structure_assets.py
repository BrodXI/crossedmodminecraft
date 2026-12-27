#!/usr/bin/env python3
"""Writes textures, models, block states, loot, tags, recipes and names of the blocks in registry/StructureBlocks.java.

All pictures are cut from the hand-made sheets in textures/block/camp, one texel to a sixteenth of a block, so the
structures keep the look the first camp had. Run it from anywhere; it only ever writes its own files and merges its
entries into the shared tag and language files. The result is committed.
"""
import json
import random
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent / "src/main/resources"
ASSETS = ROOT / "assets/crossed_nomad"
DATA = ROOT / "data"
SHEETS = ASSETS / "textures/block/camp"
OUT = ASSETS / "textures/block/structure"
NS = "crossed_nomad"
COLOURS = {"weathered": "old", "grey": "grey", "red": "red", "blue": "blue"}


def sheet(name):
    return Image.open(SHEETS / f"{name}.png").convert("RGBA")


def cut(name, x=0, y=0, w=16, h=16):
    image = sheet(name)
    return image.crop((x, y, x + w, y + h)) if image.width >= x + w and image.height >= y + h else image.resize((w, h), Image.NEAREST)


def shade(image, box, factor):
    for x in range(box[0], box[2]):
        for y in range(box[1], box[3]):
            r, g, b, a = image.getpixel((x, y))
            image.putpixel((x, y), (min(255, int(r * factor)), min(255, int(g * factor)), min(255, int(b * factor)), a))


def save(image, name):
    OUT.mkdir(parents=True, exist_ok=True)
    image.save(OUT / f"{name}.png", optimize=True)


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + "\n")


def tex(name):
    return f"{NS}:block/structure/{name}"


def model(name, value):
    write(ASSETS / f"models/block/{name}.json", value)


def item(name, parent=None):
    write(ASSETS / f"models/item/{name}.json", {"parent": parent or f"{NS}:block/{name}"})


def flat_item(name, image):
    path = ASSETS / f"textures/item/{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)
    write(ASSETS / f"models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/{name}"}})


def states(name, value):
    write(ASSETS / f"blockstates/{name}.json", value)


def ref(name, **turn):
    return {"model": f"{NS}:block/{name}", **turn}


def box(a, b, faces, rotation=None):
    """faces: {side: (texture, uv or None)}; a missing uv follows the box like the game does by itself."""
    out = {}
    for side, (texture, uv) in faces.items():
        out[side] = {"texture": f"#{texture}", **({"uv": uv} if uv else {})}
    element = {"from": a, "to": b, "faces": out}
    if rotation:
        element["rotation"] = rotation
    return element


def around(texture, end=None):
    end = end or texture
    return {"north": (texture, None), "south": (texture, None), "west": (texture, None), "east": (texture, None), "up": (end, None), "down": (end, None)}


# ---------------------------------------------------------------- timber

def logs():
    for name, bark in (("raider_log", "log_v"), ("charred_log", "charred_v")):
        for i, (x, y) in enumerate(((0, 0), (40, 24), (88, 72))):
            side = cut(bark, x, y)
            # Rounded: darker towards both edges.
            shade(side, (0, 0, 1, 16), 0.62)
            shade(side, (1, 0, 2, 16), 0.84)
            shade(side, (14, 0, 15, 16), 0.84)
            shade(side, (15, 0, 16, 16), 0.62)
            shade(side, (5, 0, 9, 16), 1.12)
            save(side, f"{name}_{i}")
            if name == "raider_log":
                band = side.copy()
                rope = cut("rope", 4 * i, 8, 16, 5)
                band.paste(rope, (0, 5))
                shade(band, (0, 4, 16, 5), 0.6)
                shade(band, (0, 10, 16, 11), 0.55)
                shade(band, (0, 7, 16, 8), 0.75)
                save(band, f"raider_log_lashed_{i}")
        end = cut("cut")
        if name == "charred_log":
            end = cut("charred_h", 16, 16)
            shade(end, (3, 3, 13, 13), 1.5)
            shade(end, (6, 6, 10, 10), 0.7)
        save(end, f"{name}_end")
    for i in range(3):
        for kind in ("raider_log", "raider_log_lashed", "charred_log"):
            end = "charred_log_end" if kind == "charred_log" else "raider_log_end"
            textures = {"end": tex(end), "side": tex(f"{kind}_{i}")}
            model(f"{kind}_{i}", {"parent": "minecraft:block/cube_column", "textures": textures})
            model(f"{kind}_{i}_horizontal", {"parent": "minecraft:block/cube_column_horizontal", "textures": textures})

    def axes(kind, more=""):
        return {
            f"axis=x{more}": [ref(f"{kind}_{i}_horizontal", x=90, y=90) for i in range(3)],
            f"axis=y{more}": [ref(f"{kind}_{i}") for i in range(3)],
            f"axis=z{more}": [ref(f"{kind}_{i}_horizontal", x=90) for i in range(3)],
        }
    states("charred_log", {"variants": axes("charred_log")})
    states("raider_log", {"variants": {**axes("raider_log", ",lashed=false"), **axes("raider_log_lashed", ",lashed=true")}})
    item("raider_log", f"{NS}:block/raider_log_0")
    item("charred_log", f"{NS}:block/charred_log_0")

    for i, (x, y) in enumerate(((8, 0), (60, 40))):
        hewn = cut("board_old_v", x, y)
        save(hewn, f"palisade_point_{i}")
        steps = [(0, 0, 16, 4), (2, 4, 14, 8), (4, 8, 12, 12), (6, 12, 10, 16)]
        elements = []
        for low, bottom, high, top in steps:
            wood = "bark" if low == 0 else "hewn"
            element = box([low, bottom, low], [high, top, high], around(wood, "hewn"))
            if low:
                del element["faces"]["down"]
            elements.append(element)
        model(f"palisade_point_{i}", {"parent": "minecraft:block/block", "textures": {"particle": "#hewn", "hewn": tex(f"palisade_point_{i}"), "bark": tex(f"raider_log_{i}")}, "elements": elements})
    states("palisade_point", {"variants": {"": [ref("palisade_point_0"), ref("palisade_point_1"), ref("palisade_point_0", y=90), ref("palisade_point_1", y=180)]}})
    item("palisade_point", f"{NS}:block/palisade_point_0")


def boards():
    for colour, name in COLOURS.items():
        for i, (x, y) in enumerate(((0, 0), (48, 32), (96, 80))):
            image = cut(f"board_{name}_h", x, y)
            dice = random.Random(f"{colour}{i}")
            for row in range(0, 16, 4):
                # Four planks to a block, each with a seam below it, a joint somewhere and a nail beside that.
                shade(image, (0, row, 16, row + 1), 1.12)
                shade(image, (0, row + 3, 16, row + 4), 0.52)
                joint = dice.randrange(2, 14)
                shade(image, (joint, row, joint + 1, row + 3), 0.6)
                image.putpixel(((joint + 2) % 16, row + 1), (38, 34, 32, 255))
            if i == 2:
                shade(image, (9, 4, 13, 7), 0.45)
            save(image, f"{colour}_boards_{i}")
        base = f"{colour}_boards"
        for i in range(3):
            model(f"{base}_{i}", {"parent": "minecraft:block/cube_all", "textures": {"all": tex(f"{base}_{i}")}})
        states(base, {"variants": {"": [ref(f"{base}_{i}") for i in range(3)]}})
        item(base, f"{NS}:block/{base}_0")
        slab = f"{colour}_board_slab"
        stairs = f"{colour}_board_stairs"
        for i in range(2):
            textures = {side: tex(f"{base}_{i}") for side in ("bottom", "top", "side")}
            model(f"{slab}_{i}", {"parent": "minecraft:block/slab", "textures": textures})
            model(f"{slab}_top_{i}", {"parent": "minecraft:block/slab_top", "textures": textures})
        states(slab, {"variants": {
            "type=bottom": [ref(f"{slab}_{i}") for i in range(2)], "type=top": [ref(f"{slab}_top_{i}") for i in range(2)],
            "type=double": [ref(f"{base}_{i}") for i in range(3)]}})
        item(slab, f"{NS}:block/{slab}_0")
        textures = {side: tex(f"{base}_0") for side in ("bottom", "top", "side")}
        model(stairs, {"parent": "minecraft:block/stairs", "textures": textures})
        model(f"{stairs}_inner", {"parent": "minecraft:block/inner_stairs", "textures": textures})
        model(f"{stairs}_outer", {"parent": "minecraft:block/outer_stairs", "textures": textures})
        states(stairs, {"variants": stair_states(stairs)})
        item(stairs)

    model("raider_fence_post", {"parent": "minecraft:block/fence_post", "textures": {"texture": tex("raider_log_0")}})
    model("raider_fence_side", {"parent": "minecraft:block/fence_side", "textures": {"texture": tex("weathered_boards_0")}})
    model("raider_fence_inventory", {"parent": "minecraft:block/fence_inventory", "textures": {"texture": tex("weathered_boards_0")}})
    states("raider_fence", {"multipart": [{"apply": ref("raider_fence_post")}] + [
        {"when": {side: "true"}, "apply": ref("raider_fence_side", y=turn, uvlock=True)} for side, turn in (("north", 0), ("east", 90), ("south", 180), ("west", 270))]})
    item("raider_fence", f"{NS}:block/raider_fence_inventory")


def stair_states(name):
    turns = {"east": 0, "south": 90, "west": 180, "north": 270}
    variants = {}
    for facing, y in turns.items():
        for half in ("bottom", "top"):
            for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                kind = name if shape == "straight" else f"{name}_{shape.split('_')[0]}"
                turn = y
                if shape.endswith("left") and half == "bottom":
                    turn -= 90
                if shape.endswith("right") and half == "top":
                    turn += 90
                extra = {}
                if half == "top":
                    extra["x"] = 180
                if turn % 360:
                    extra["y"] = turn % 360
                if extra:
                    extra["uvlock"] = True
                variants[f"facing={facing},half={half},shape={shape}"] = ref(kind, **extra)
    return variants


def door():
    image = cut("board_dark_v", 0, 0, 16, 32)
    for x in (0, 5, 10, 15):
        shade(image, (x, 0, x + 1, 32), 0.5)
    for y in (4, 25):
        iron = cut("black_iron", 0, y, 16, 3)
        image.paste(iron, (0, y))
        for x in (2, 8, 13):
            image.putpixel((x, y + 1), (150, 150, 150, 255))
    # Somebody looked out through here, and somebody was dragged past it.
    shade(image, (6, 8, 10, 11), 0.18)
    blood = sheet("handprint_partial_dried")
    image.alpha_composite(blood, (0, 14))
    image.putpixel((13, 17), (150, 150, 150, 255))
    image.putpixel((13, 18), (110, 110, 110, 255))
    save(image.crop((0, 0, 16, 16)), "raider_door_top")
    save(image.crop((0, 16, 16, 32)), "raider_door_bottom")
    flat_item("raider_door", image.resize((8, 16), Image.NEAREST).crop((-4, 0, 12, 16)))
    textures = {"top": tex("raider_door_top"), "bottom": tex("raider_door_bottom")}
    variants = {}
    for half in ("bottom", "top"):
        for hinge in ("left", "right"):
            for shut in ("", "_open"):
                model(f"raider_door_{half}_{hinge}{shut}", {"parent": f"minecraft:block/door_{half}_{hinge}{shut}", "textures": textures})
    turns = {"east": 0, "south": 90, "west": 180, "north": 270}
    for facing, y in turns.items():
        for half, name in (("lower", "bottom"), ("upper", "top")):
            for hinge in ("left", "right"):
                for opened in (False, True):
                    turn = (y + (90 if hinge == "left" else -90 if opened else 0) * opened) % 360
                    variants[f"facing={facing},half={half},hinge={hinge},open={str(opened).lower()}"] = ref(
                        f"raider_door_{name}_{hinge}{'_open' if opened else ''}", **({"y": turn} if turn else {}))
    states("raider_door", {"variants": variants})


# ---------------------------------------------------------------- furniture

def furniture():
    # A trunk split in half, with the saddle worn into it.
    model("log_bench", {"parent": "minecraft:block/block", "textures": {"particle": "#bark", "bark": tex("raider_log_1"), "end": tex("raider_log_end"), "worn": tex("palisade_point_0")}, "elements": [
        box([0, 2, 2], [16, 8, 14], {"north": ("bark", [0, 8, 16, 14]), "south": ("bark", [0, 2, 16, 8]), "west": ("end", [2, 3, 14, 9]), "east": ("end", [2, 3, 14, 9]), "up": ("bark", None), "down": ("bark", None)}),
        box([0, 8, 3], [16, 9, 13], {"north": ("worn", [0, 0, 16, 1]), "south": ("worn", [0, 0, 16, 1]), "west": ("worn", [3, 0, 13, 1]), "east": ("worn", [3, 0, 13, 1]), "up": ("worn", None)}),
        box([3, 0, 3], [6, 2, 13], around("bark")), box([10, 0, 3], [13, 2, 13], around("bark"))]})
    states("log_bench", {"variants": {"axis=x": ref("log_bench"), "axis=z": ref("log_bench", y=90)}})
    item("log_bench")

    for name, sacking, blanket in (("burlap_cot", "burlap", "cloth"), ("canvas_cot", "canvas", "leather")):
        save(cut(sacking, 0, 0), f"{name}_sheet")
        cover = cut(blanket, 0, 0)
        for x in range(0, 16, 5):
            shade(cover, (x, 0, x + 1, 16), 0.72)
        shade(cover, (0, 0, 16, 1), 0.7)
        save(cover, f"{name}_blanket")
        textures = {"particle": "#sheet", "sheet": tex(f"{name}_sheet"), "blanket": tex(f"{name}_blanket"), "pole": tex("raider_log_0"), "end": tex("raider_log_end")}
        # Both halves look north, the way the bed's own direction points.
        poles = lambda: [box([1, 3, 0], [3, 6, 16], around("pole")), box([13, 3, 0], [15, 6, 16], around("pole"))]
        model(f"{name}_head", {"parent": "minecraft:block/block", "textures": textures, "elements": poles() + [
            box([1, 0, 1], [3, 9, 3], around("pole", "end")), box([13, 0, 1], [15, 9, 3], around("pole", "end")),
            box([3, 4, 1], [13, 6, 16], around("sheet")),
            box([3, 6, 7], [13, 7, 16], {"up": ("blanket", None), "north": ("blanket", None), "west": ("blanket", None), "east": ("blanket", None)}),
            box([4, 6, 2], [12, 9, 6], around("sheet"))]})
        model(f"{name}_foot", {"parent": "minecraft:block/block", "textures": textures, "elements": poles() + [
            box([1, 0, 13], [3, 8, 15], around("pole", "end")), box([13, 0, 13], [15, 8, 15], around("pole", "end")),
            box([3, 4, 0], [13, 6, 15], around("sheet")),
            box([2, 6, 0], [14, 7, 13], {"up": ("blanket", None), "south": ("blanket", None), "west": ("blanket", None), "east": ("blanket", None)}),
            box([3, 7, 8], [13, 9, 13], around("blanket"))]})
        turns = {"north": 0, "east": 90, "south": 180, "west": 270}
        states(name, {"variants": {f"facing={facing},part={part}": ref(f"{name}_{part}", **({"y": y} if y else {})) for facing, y in turns.items() for part in ("head", "foot")}})
        icon = Image.new("RGBA", (16, 16))
        icon.paste(cut(sacking, 0, 0, 14, 4), (1, 6))
        icon.paste(cover.crop((0, 0, 9, 4)), (6, 6))
        for x in (1, 13):
            icon.paste(cut("log_v", 0, 0, 2, 5), (x, 9))
        flat_item(name, icon)

    crate = cut("crate_wood", 0, 0)
    side = crate.copy()
    top = cut("crate_wood", 8, 8)
    frame = cut("board_dark_h", 0, 0)
    for image in (side, top):
        for area in ((0, 0, 16, 2), (0, 14, 16, 16), (0, 0, 2, 16), (14, 0, 16, 16)):
            image.paste(frame.crop(area), area[:2])
        shade(image, (2, 2, 14, 3), 0.6)
        shade(image, (2, 2, 3, 14), 0.7)
        for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):
            image.putpixel((x, y), (140, 138, 134, 255))
    mark = sheet("handprint_partial_dried")
    front = side.copy()
    front.alpha_composite(mark)
    save(side, "supply_crate_side")
    save(front, "supply_crate_front")
    save(top, "supply_crate_top")
    textures = {"particle": tex("supply_crate_side"), "north": tex("supply_crate_front"), "south": tex("supply_crate_side"), "west": tex("supply_crate_side"),
                "east": tex("supply_crate_front"), "up": tex("supply_crate_top"), "down": tex("supply_crate_top")}
    model("supply_crate", {"parent": "minecraft:block/cube", "textures": textures})
    states("supply_crate", {"variants": {"": [ref("supply_crate"), ref("supply_crate", y=90), ref("supply_crate", y=180), ref("supply_crate", y=270)]}})
    item("supply_crate")

    save(cut("black_iron", 20, 20), "cooking_pot")
    broth = cut("gore")
    shade(broth, (0, 0, 16, 16), 0.6)
    save(broth, "cooking_pot_broth")
    model("cooking_pot", {"parent": "minecraft:block/block", "textures": {"particle": "#iron", "iron": tex("cooking_pot"), "broth": tex("cooking_pot_broth"), "rope": f"{NS}:block/camp/twine"}, "elements": [
        box([4, 1, 4], [12, 2, 12], around("iron")),
        box([3, 2, 3], [13, 8, 4], around("iron")), box([3, 2, 12], [13, 8, 13], around("iron")),
        box([3, 2, 4], [4, 8, 12], around("iron")), box([12, 2, 4], [13, 8, 12], around("iron")),
        box([4, 6, 4], [12, 6, 12], {"up": ("broth", None)}),
        box([3, 8, 7], [4, 10, 9], around("iron")), box([12, 8, 7], [13, 10, 9], around("iron")),
        box([3, 10, 7], [13, 11, 9], around("iron")),
        box([7, 11, 7], [9, 16, 9], around("rope"))]})
    states("cooking_pot", {"variants": {"": ref("cooking_pot")}})
    item("cooking_pot")

    boot = lambda x, z: [box([x, 0, z], [x + 3, 6, z + 3], around("leather")), box([x, 0, z - 3], [x + 3, 3, z], around("leather"))]
    model("discarded_boots", {"parent": "minecraft:block/block", "textures": {"particle": "#leather", "leather": f"{NS}:block/camp/leather_dark", "rag": f"{NS}:block/camp/cloth"}, "elements":
          boot(3, 5) + boot(10, 11) + [box([11, 0, 2], [14, 3, 8], around("leather")), box([2, 0, 11], [8, 1, 15], around("rag"))]})
    states("discarded_boots", {"variants": {"": [ref("discarded_boots", **({"y": y} if y else {})) for y in (0, 90, 180, 270)]}})
    item("discarded_boots")


# ---------------------------------------------------------------- two by two

def quarters(image, name):
    """Cuts a picture of two by two blocks into quarters, numbered like PanelBlock.QUARTER."""
    for quarter, at in enumerate(((0, 16), (16, 16), (0, 0), (16, 0))):
        save(image.crop((at[0], at[1], at[0] + 16, at[1] + 16)), f"{name}_{quarter}")


def panels():
    south = {"south": 0, "west": 90, "north": 180, "east": 270}
    variants = {}
    for design, name in enumerate(("cross_circled_frenzied_fresh", "crew_hounds_fresh", "headcount_fresh")):
        rag = sheet("rag").crop((8 * design, 16, 8 * design + 32, 48))
        hem = Image.new("RGBA", (32, 32))
        hem.paste(rag, (0, 0))
        # Whole cloth above, whatever is left of it below.
        hem.paste(sheet("canvas").crop((16 * design, 0, 16 * design + 32, 22)), (0, 0))
        shade(hem, (0, 0, 32, 1), 0.55)
        shade(hem, (0, 0, 1, 26), 0.75)
        shade(hem, (31, 0, 32, 26), 0.75)
        hem.paste(sheet("log_h").crop((0, 0, 32, 2)), (0, 0))
        art = sheet(name)
        art = art.crop(art.getbbox())
        while art.width > 28 or art.height > 26:
            art = art.resize((art.width * 7 // 8, art.height * 7 // 8), Image.NEAREST)
        at = ((32 - art.width) // 2, 3 + (24 - art.height) // 2)
        for x in range(art.width):
            for y in range(art.height):
                pixel = art.getpixel((x, y))
                if pixel[3] and hem.getpixel((at[0] + x, at[1] + y))[3]:
                    hem.putpixel((at[0] + x, at[1] + y), pixel[:3] + (255,))
        quarters(hem, f"raider_banner_{design}")
        if design == 0:
            flat_item("raider_banner", hem.resize((16, 16), Image.NEAREST))
        for quarter in range(4):
            texture = f"raider_banner_{design}_{quarter}"
            model(texture, {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": {"particle": "#cloth", "cloth": tex(texture)}, "elements": [
                box([0, 0, 0.5], [16, 16, 0.5], {"south": ("cloth", [0, 0, 16, 16]), "north": ("cloth", [16, 0, 0, 16])})]})
            for facing, y in south.items():
                variants[f"design={design},facing={facing},quarter={quarter}"] = ref(texture, **({"y": y} if y else {}))
    states("raider_banner", {"variants": variants})

    # The board: planks with a frame, the plan of a house to the left and the tally to the right of it.
    base = sheet("board_grey_h").crop((0, 0, 32, 32))
    for row in range(0, 32, 6):
        shade(base, (0, row, 32, row + 1), 0.55)
    frame = sheet("board_dark_h")
    for area in ((0, 0, 32, 2), (0, 25, 32, 27), (0, 0, 2, 32), (30, 0, 32, 32)):
        base.paste(frame.crop(area), area[:2])
    # Below the frame there are only its legs.
    for x in range(3, 29):
        for y in range(27, 32):
            base.putpixel((x, y), (0, 0, 0, 0))
    plan = sheet("floor_plan_fresh")
    plan = plan.crop(plan.getbbox())
    plan = plan.resize((17, 19), Image.NEAREST)
    base.alpha_composite(plan, (3, 4))
    quarters(base, "tally_board")
    back = sheet("board_dark_h").crop((32, 32, 48, 48))
    for row in range(0, 16, 6):
        shade(back, (0, row, 16, row + 1), 0.55)
    save(back, "tally_board_back")
    blood = (138, 16, 16, 255)
    dry = (92, 14, 14, 255)
    board = base
    for marks in range(9):
        image = board.copy()
        for mark in range(marks):
            group, stroke = divmod(mark, 4)
            left, top = 21, 5 + group * 10
            colour = blood if mark >= marks - 2 else dry
            for y in range(6):
                image.putpixel((left + stroke * 2, top + y), colour)
            if stroke == 3:
                for x in range(-1, 8):
                    image.putpixel((min(29, left + x), top + 5 - (x + 1) * 5 // 8), colour)
        save(image.crop((16, 0, 32, 16)), f"tally_board_3_{marks}")
        save(image.crop((16, 16, 32, 32)), f"tally_board_1_{marks}")
    (OUT / "tally_board_1.png").unlink()
    (OUT / "tally_board_3.png").unlink()
    variants = {}

    def panel(quarter, texture):
        upper = quarter >= 2
        low = 0 if upper else 5
        elements = [box([0, low, 7], [16, 16, 9], {"south": ("front", [0, 0, 16, 16 - low]), "north": ("back", [0, 0, 16, 16 - low]),
                                                    "west": ("back", [7, 0, 9, 16 - low]), "east": ("back", [7, 0, 9, 16 - low]), "up": ("back", [0, 7, 16, 9]), "down": ("back", [0, 7, 16, 9])})]
        x = 0 if quarter % 2 == 0 else 13
        elements.append(box([x, 0, 6], [x + 3, 16, 10], around("pole", "end")) if not upper else box([x, 0, 6], [x + 3, 15, 7], around("pole", "end")))
        return {"parent": "minecraft:block/block", "textures": {"particle": "#back", "front": tex(texture), "back": tex("tally_board_back"), "pole": tex("raider_log_2"), "end": tex("raider_log_end")}, "elements": elements}
    for quarter in range(4):
        for marks in range(9):
            name = f"tally_board_{quarter}" + (f"_{marks}" if quarter % 2 else "")
            model(name, panel(quarter, name))
            for facing, y in south.items():
                variants[f"facing={facing},marks={marks},quarter={quarter}"] = ref(name, **({"y": y} if y else {}))
    states("tally_board", {"variants": variants})
    flat_item("tally_board", board.resize((16, 16), Image.NEAREST))


# ---------------------------------------------------------------- data

NAMES = {
    "raider_log": "Raider Log", "charred_log": "Charred Log", "palisade_point": "Sharpened Post",
    "raider_fence": "Raider Fence", "raider_door": "Raider Door", "log_bench": "Log Bench", "burlap_cot": "Burlap Cot", "canvas_cot": "Canvas Cot",
    "raider_banner": "Raider Banner", "tally_board": "Tally Board", "supply_crate": "Supply Crate", "cooking_pot": "Cooking Pot", "discarded_boots": "Discarded Boots",
}
for colour_ in COLOURS:
    title = colour_.capitalize()
    NAMES.update({f"{colour_}_boards": f"{title} Boards", f"{colour_}_board_slab": f"{title} Board Slab", f"{colour_}_board_stairs": f"{title} Board Stairs"})


def merge(path, more):
    """Adds what is missing to a tag that also holds other things."""
    value = json.loads(path.read_text()) if path.exists() else {"replace": False, "values": []}
    value["values"] += [entry for entry in more if entry not in value["values"]]
    path.parent.mkdir(parents=True, exist_ok=True)
    indent = "\t" if path.exists() and "\n\t" in path.read_text() else 2
    path.write_text(json.dumps(value, indent=indent) + "\n")


def data():
    lang = ASSETS / "lang/en_us.json"
    names = json.loads(lang.read_text())
    names.update({f"block.{NS}.{name}": title for name, title in NAMES.items()})
    lang.write_text(json.dumps(names, indent="\t", ensure_ascii=False) + "\n")
    for name in NAMES:
        entry = {"type": "minecraft:item", "name": f"{NS}:{name}"}
        conditions = [{"condition": "minecraft:survives_explosion"}]
        only = {"raider_door": {"half": "lower"}, "burlap_cot": {"part": "head"}, "canvas_cot": {"part": "head"}, "raider_banner": {"quarter": "0"}, "tally_board": {"quarter": "0"}}.get(name)
        if only:
            entry["conditions"] = [{"condition": "minecraft:block_state_property", "block": f"{NS}:{name}", "properties": only}]
        if name.endswith("_slab"):
            entry["functions"] = [{"function": "minecraft:set_count", "count": 2, "add": False,
                                   "conditions": [{"condition": "minecraft:block_state_property", "block": f"{NS}:{name}", "properties": {"type": "double"}}]},
                                  {"function": "minecraft:explosion_decay"}]
            conditions = []
        pool = {"rolls": 1, "bonus_rolls": 0, "entries": [entry]}
        if conditions:
            pool["conditions"] = conditions
        write(DATA / f"{NS}/loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [pool], "random_sequence": f"{NS}:blocks/{name}"})

    ids = lambda names_: [f"{NS}:{name}" for name in names_]
    full = [f"{c}_boards" for c in COLOURS]
    slabs = [f"{c}_board_slab" for c in COLOURS]
    stairs = [f"{c}_board_stairs" for c in COLOURS]
    for kind in ("block", "item"):
        tags = DATA / f"minecraft/tags/{kind}"
        merge(tags / "planks.json", ids(full))
        merge(tags / "wooden_slabs.json", ids(slabs))
        merge(tags / "wooden_stairs.json", ids(stairs))
        merge(tags / "wooden_fences.json", ids(["raider_fence"]))
        merge(tags / "wooden_doors.json", ids(["raider_door"]))
    # The block tag "logs" is what the mod takes for trees, so the trunks are only logs as items.
    merge(DATA / "minecraft/tags/item/logs_that_burn.json", ids(["raider_log", "charred_log"]))
    merge(DATA / "minecraft/tags/block/mineable/axe.json", ids(["raider_log", "charred_log", "palisade_point", "log_bench", "burlap_cot", "canvas_cot", "tally_board", "supply_crate", *full, *slabs, *stairs, "raider_fence", "raider_door"]))
    merge(DATA / "minecraft/tags/block/mineable/pickaxe.json", ids(["cooking_pot"]))
    merge(DATA / f"{NS}/tags/block/crossed_breakable_medium.json", ids(["raider_log", "charred_log", "palisade_point", "log_bench"]))

    def shaped(name, pattern, key, count):
        write(DATA / f"{NS}/recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "building", "pattern": pattern, "key": key, "result": {"id": f"{NS}:{name}", "count": count}})
    write(DATA / f"{NS}/recipe/weathered_boards.json", {"type": "minecraft:crafting_shapeless", "category": "building", "ingredients": [{"item": f"{NS}:raider_log"}], "result": {"id": f"{NS}:weathered_boards", "count": 4}})
    for colour in COLOURS:
        plank = {"#": {"item": f"{NS}:{colour}_boards"}}
        shaped(f"{colour}_board_slab", ["###"], plank, 6)
        shaped(f"{colour}_board_stairs", ["#  ", "## ", "###"], plank, 4)
    shaped("palisade_point", ["#"], {"#": {"item": f"{NS}:raider_log"}}, 1)
    shaped("raider_fence", ["#/#", "#/#"], {"#": {"item": f"{NS}:weathered_boards"}, "/": {"item": "minecraft:stick"}}, 3)
    shaped("raider_door", ["##", "##", "##"], {"#": {"item": f"{NS}:weathered_boards"}}, 3)
    shaped("log_bench", ["##"], {"#": {"item": f"{NS}:raider_log"}}, 2)


logs()
boards()
door()
furniture()
panels()
data()
print("written")
