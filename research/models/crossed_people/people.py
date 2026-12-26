"""The six ordinary Crossed. Run build.py to write everything."""
import math
import numpy as np
from people_core import Person, Side, grain, noise, ramp, rgb, shade

# ---- palettes, dark to light
FAIR = ramp("6b3f35", "8f5b49", "b27a62", "c99379", "dbab8f", "e8c0a5")
RUDDY = ramp("6a372e", "8f5040", "b06d57", "c4846b", "d69c82", "e3b299")
TAN = ramp("553326", "754a37", "96644b", "ad7a5d", "c19173", "d0a589")
PALE = ramp("6d4a48", "936861", "b88b7f", "cfa597", "e0bcad", "eccfc1")
BROWN = ramp("2b1813", "42271e", "5b382b", "704837", "845945", "976a54")
RASH = [rgb(c) for c in ("3a0d0f", "571416", "7a1d1c", "992c27")]
BLOOD = "5a1213"


def skin(tones, seed, dirt=.35, blood=0.0):
    def paint(s):
        v = .66 + s.light + .22 * (noise(s.p, (3, 4, 3), seed) - .5) + .10 * (grain(s.p, seed) - .5)
        s.fill(shade(tones, v))
        grime = noise(s.p, (2.5, 3, 2.5), seed + 7)
        s.tint("4a3a2c", np.where(grime > .66, dirt, 0))
        if blood: splatter(s, seed, blood)
    return paint


def splatter(s, seed, amount):
    """Old blood: soaked patches with specks around them."""
    n = noise(s.p, (2.6, 3.2, 2.6), seed + 31)
    g = grain(s.p, seed + 5)
    edge = 1 - amount
    s.tint(BLOOD, np.where(n > edge + .1, .8, np.where((n > edge) & (g > .35), .62, np.where((n > edge - .07) & (g > .88), .6, 0))))


def cloth(tones, seed, blood=0.0, worn=.5, folds=1.0, dirt=.3):
    def paint(s):
        fold = noise(s.p + np.stack([s.y * .35, 0 * s.y, s.y * .2], -1), (1.6, 5.5, 1.6), seed)
        weave = grain(s.p, seed)
        v = .55 + s.light + folds * .55 * (fold - .5) + .10 * (weave - .5)
        s.fill(shade(tones, v))
        s.tint("4d4030", np.where(noise(s.p, (3, 3, 3), seed + 11) > .68, dirt, 0))
        s.tint("c9c3ad", np.where((noise(s.p, (2, 2, 2), seed + 13) > .72) & (weave > .5), .22 * worn, 0))
        if blood: splatter(s, seed, blood)
    return paint


def hair(tones, seed, length=1.0):
    """Strands run down; the crown catches the light."""
    def paint(s):
        across = s.x + s.z * .9 if s.face not in ("top", "bottom") else s.x * 1.0
        q = np.stack([across, s.y * .12 + (s.z * .15 if s.face in ("top", "bottom") else 0), 0 * s.x], -1)
        strand = noise(q, (.55, .5 * length, 1), seed)
        v = .46 + s.light * 1.2 + .85 * (strand - .5) + .08 * (grain(s.p, seed) - .5) - .018 * (s.y + 6)
        s.fill(shade(tones, v))
    return paint


def then(*steps):
    def paint(s):
        for step in steps: step(s)
    return paint


def ragged(seed, bottom=0.0, top=0.0, only=None):
    """Tears the lower or upper rim off, in pixels."""
    def paint(s):
        if s.face in ("top", "bottom"):
            if (s.face == "bottom" and bottom) or (s.face == "top" and top): s.cut(np.ones_like(s.x, bool))
            return
        if only and s.face not in only: return
        rag = noise(np.stack([s.x * 1.0 + s.z * 1.3, 0 * s.x, 0 * s.x], -1), (.55, 1, 1), seed)
        if bottom: s.cut(s.row >= s.h - np.rint(rag * bottom))
        if top: s.cut(s.row < np.rint(rag * top))
    return paint


def on(face, fn):
    def paint(s):
        if s.face in (face if isinstance(face, tuple) else (face,)): fn(s)
    return paint


def band(y0, y1, color, sides=True, amount=1.0):
    def paint(s):
        if s.face not in ("top", "bottom"): s.tint(color, np.where((s.y >= y0) & (s.y < y1), amount, 0))
    return paint


# ---- faces, 16 by 16
def rash(s, seed, top=1, nose=10, wings=(1, 15), chin=True):
    """The mark every Crossed carries: down the forehead and nose, across under the eyes, and on the chin."""
    g = grain(s.p, seed + 3)
    c, r = s.col, s.row
    out = np.abs(c - 7.5)
    upright = (r >= top) & (r <= nose) & (out < 1)
    sag = (out > 5).astype(int)
    across = (r >= 8 + sag) & (r <= 9 + sag) & (c >= wings[0]) & (c < wings[1])
    below = chin & (r >= 14) & (out < 1)
    hit = upright | across | below
    fringe = (((r <= nose) & (r >= top) & (out < 2)) | ((r == 10 + sag) & (out < 6))) & (g > .74)
    hit |= fringe
    pick = np.stack(RASH)[np.clip((noise(s.p, (.45, .45, .45), seed + 9) * 4.0).astype(int), 0, 3)]
    s.fill(pick, hit)
    # Sore skin around it.
    sore = np.zeros_like(hit)
    for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0)): sore |= np.roll(hit, (dy, dx), (0, 1))
    s.tint("8a2a26", np.where(sore & ~hit, .28, 0))


EYES = {"w": "ece6d2", "r": "c98f7f", "p": "15100f", "k": "1c1210", "s": "3a1f1b", "g": "5f8a4e", "b": "6d93a8", "y": "a8803c"}
MOUTH = {"t": "e6dcb8", "d": "b9a878", "k": "1a0909", "g": "6e1f22", "l": "7d3a34", "T": "f2ebcd", "x": "8f2320", "c": "4a1a17"}


def face(seed, eyes, brow, mouth, mouth_at=(3, 11), stubble=None, **mark):
    def paint(s):
        # Sockets, cheekbones, jaw.
        s.tint("4b2620", np.where((s.row >= 5) & (s.row <= 7) & (np.abs(np.abs(s.col - 7.5) - 3.5) < 2.1), .4, 0))
        s.tint("4b2620", np.where((s.row >= 11) & (np.abs(s.col - 7.5) > 6), .3, 0))
        if stubble:
            g = grain(s.p, seed + 40)
            s.tint(stubble, np.where((s.row >= 11) & (g > .25), .42, 0) + np.where((s.row >= 9) & (s.row < 11) & (np.abs(s.col - 7.5) > 6), .35, 0))
        rash(s, seed, **mark)
        s.art(3, 6, eyes, EYES)
        s.art(1, 4, brow[0], {"#": brow[1]})
        s.art(*mouth_at, mouth, MOUTH)
    out = on("front", paint)
    out.eyes = eyes
    return out


ANGRY = ["##..........##", ".###......###.", "...##....##..."]
# The upper teeth belong to the skull, everything below row 13 to the jaw.
LIP = 13
GRIN = ["l........l", "kTtTtTtTtk", ".kdtdtdtk.", "..llllll.."]
WIDE = ["l........l", "kTtTtTtTtk", "kkggggggkk", "ktdtdtdtdk", ".llllllll."]


# ---- shared bodies
GAP = -.25  # the legs do not quite touch


def body(p, tones, shirt, trousers, boots, seed, arms=4, sleeves=None, sole="1b1613", bare_blood=.2, thigh=None, gloves=None):
    """Skin or shirt boxes in the vanilla proportions. Sleeves: rows covered from the shoulder, or None for bare arms."""
    def seat(s):
        """The underside shows whenever somebody bends at the hips."""
        if s.face == "bottom":
            trousers(s); s.tint("0d0b0a", .35)
    p.cube("body", (-4, 0, -2), (8, 12, 4), then(shirt, belt(seed), seat), tag="torso")
    # Closes the gap that opens under a tilted head.
    p.cube("body", (-2, -1, -2), (4, 2, 3), skin(tones, seed + 9, .5), (.4, 0, -.2, .4, 0, .2), tag="neck")
    hand = skin(tones, seed + 60, .5, bare_blood)
    for side in ("right", "left"):
        x = (-3 if arms == 4 else -2) if side == "right" else -1
        k = seed + (3 if side == "left" else 0)
        def arm(s, k=k):
            hand(s)
            if gloves:
                worn = s.y > 6.6 + .8 * noise(s.p, (.6, 9, .6), k)
                rgba = s.rgba.copy(); gloves(s); s.rgba[~worn] = rgba[~worn]
            s.tint("3a1d18", np.where((s.y > 8.4) & (s.y < 9.9) & (s.face in ("front", "back")) & (s.col % 2 == 1), .45, 0))
            if s.face == "bottom": s.tint("3a1d18", .35)
        p.limb(side + "_arm", (x, -2, -2), (arms, 12, 4), arm, tag=side + "_arm")
        if sleeves:
            rows, paint, rag = sleeves
            # Stops at the flank, so that it does not lie in the same plane as a jacket.
            p.limb(side + "_arm", (x, -2, -2), (arms, rows, 4), paint, SLEEVE[side], group="sleeve", tag="sleeve", end=ragged(k, bottom=rag))
        inner = (0, 0, 0, GAP, 0, 0) if side == "right" else (GAP, 0, 0, 0, 0, 0)
        def leg(s, k=k, side=side):
            trousers(s)
            s.tint("1a1512", np.where((np.abs(s.x) < .3) & (s.face in ("right", "left")), .3, 0))
            s.tint("2b211a", np.where((s.y > 4.6) & (s.y < 6.6) & (s.face == "front") & (noise(s.p, (1, 1, 1), k) > .45), .35, 0))
            # The crotch and the inside of the legs lie in shadow.
            s.tint("0d0b0a", np.where((s.face in ("front", "back")) & (np.abs(s.x) > 1.5) & ((s.x > 0) == (side == "right")), .45, 0))
            if s.face == ("left" if side == "right" else "right"): s.tint("0d0b0a", .45)
        p.limb(side + "_leg", (-2, 0, -2), (4, 10, 4), leg, inner, tag=side + "_leg")
        if thigh:
            rows, paint, rag = thigh
            p.limb(side + "_leg", (-2, 0, -2), (4, rows, 4), paint, tuple(-.02 if q == GAP else .2 for q in inner), group="skirt", tag="coat_tail", end=ragged(k + 5, bottom=rag))
        def boot(s, side=side):
            boots(s)
            if s.face == "front":
                for row in (0, 2): s.art(2, row, ["#..#"], {"#": "9a8c72"})
                for row in (1, 3): s.art(3, row, ["##"], {"#": "7a6e58"})
            dark(s, side)
        def dark(s, side):
            s.tint("0a0807", np.where((s.face in ("front", "back", "top")) & (np.abs(s.x) > 1.5) & ((s.x > 0) == (side == "right")), .5, 0))
        def shoe(s, side=side):
            boots(s)
            if s.face not in ("top", "bottom"): s.fill(rgb(sole), s.row >= s.h - 1)
            if s.face == "bottom": s.fill(shade(ramp("0c0a09", "171412", "221d1a"), .5 + .5 * (s.row % 3 == 0)))
            dark(s, side)
        def wide(out, inn, down, up, front, back):
            return (out, up, front, inn, down, back) if side == "right" else (inn, up, front, out, down, back)
        p.limb(side + "_leg", (-2, 8, -2), (4, 2, 4), boot, wide(.24, -.04, .1, .24, .24, .24), group="boot", tag="shaft")
        # Reaches up over the ankle, which it turns about.
        p.cube(side + "_foot", (-2, -1, -2), (4, 3, 4), shoe, wide(.34, -.12, 0, -.2, .34, .34), group="boot", tag="shoe")
        p.cube(side + "_foot", (-2, 0, -4), (4, 2, 3), shoe, wide(.2, -.2, -.1, 0, .1, -.5), group="boot", tag="toe")


SLEEVE = {"right": (.2, .2, .2, .12, .2, .2), "left": (.12, .2, .2, .2, .2, .2)}


def jaw(p, paint, seed, high=4):
    """Beard along the jaw, so that a full beard grows out of the face instead of hanging in front of it."""
    def sides(s):
        paint(s)
        if s.face not in ("right", "left", "bottom"): s.cut(s.x < 99)
        elif s.face != "bottom": s.cut(s.y < -high + .9 * (s.z + 3) + 1.2 * noise(s.p, (.5, 1, .5), seed))
    p.cube("head", (-4, -4, -3), (8, 5, 4), sides, (.2, 0, 0, .2, 0, 0), group="beard", tag="whiskers")


def belt(seed):
    def paint(s):
        if s.face in ("top", "bottom"): return
        s.fill(shade(ramp("1c130e", "2e2018", "433024"), .5 + .5 * (grain(s.p, seed) - .5)), s.y >= 11)
        if s.face == "front": s.art(6, 22, ["####", "#..#"], {"#": "a08f63"})
    return paint


def head(p, tones, seed, *steps, ears=True, nose=True, dirt=.3):
    base = skin(tones, seed, dirt)
    whole = then(base, *steps)
    def skull(s):
        whole(s)
        if s.face != "top": s.cut((s.z < 1) & (s.y > -8 + LIP / 2))
    p.cube("head", (-4, -8, -4), (8, 8, 8), skull, tag="head")
    def chin(s):
        """Painted as the head it was cut from, so that a closed mouth shows no seam."""
        if s.face in ("top", "back"): return
        cube = dict(origin=(-4, -8, -4), size=(8, 8, 8))
        o, a, b = (np.array(k, float) for k in Person.corners(cube, s.face))
        r, c = np.mgrid[0:16, 0:16]
        full = Side(cube, s.face, o + a * ((c + .5) / 16)[..., None] + b * ((r + .5) / 16)[..., None])
        whole(full)
        rows = slice(6, 16) if s.face == "bottom" else slice(12, 16)
        cols = {"right": slice(6, 16), "left": slice(0, 10)}.get(s.face, slice(0, 16))
        s.rgba[:] = full.rgba[rows, cols]
        if s.face != "bottom": s.cut(s.row < LIP - 12)
    p.cube("jaw", (-4, -2, -4), (8, 2, 5), chin, tag="jaw")
    gum = ramp("1c0708", "300c0e", "4a1517", "6b2426")
    def mouth(s):
        s.fill(shade(gum, .35 + .5 * (noise(s.p, (1, 1, 1), seed) - .5)))
        rim = (np.abs(s.x) > 1.9) & (np.abs(s.x) < 2.6) & (s.z < -1.4) | (s.z < -3) & (np.abs(s.x) < 2.6)
        if s.face in ("top", "bottom"): s.fill(shade(ramp("8a7a50", "b9a878", "e6dcb8"), .4 + .6 * ((s.row + s.col) % 2)), rim & (s.z > -3.6))
    def tongue(s):
        mouth(s)
        if s.face == "top": s.fill(shade(ramp("6e2628", "8c3638", "a64a48"), .5 + .8 * (noise(s.p, (.8, .8, .8), seed) - .5)), (np.abs(s.x) < 1.4) & (s.z > -2.6))
    p.cube("head", (-4, -2.5, -4), (8, 1, 5), mouth, -.1, tag="palate")
    p.cube("head", (-4, -2, 1), (8, 2, 1), lambda s: s.fill(rgb("140506")), (-.1, -.1, .02, -.1, -.1, -.1), tag="throat")
    p.cube("jaw", (-4, -1.5, -4), (8, 1, 5), tongue, -.1, tag="tongue")
    eyes = next(step.eyes for step in steps if hasattr(step, "eyes"))
    def lids(s):
        if s.face != "front": return
        base(s)
        s.tint("3a1a16", .35)
        s.tint("140a08", np.where(s.row == 1, .75, 0))
        s.cut(np.array([[key == "." for key in "." + line + "."] for line in eyes]))
    p.cube("lids", (-3, -5, -4), (6, 1, 1), lids, (0, 0, .1, 0, 0, 0), tag="lids")
    if nose:
        def bridge(s):
            base(s)
            pick = np.clip((noise(s.p, (.45, .45, .45), seed + 9) * 4.0).astype(int), 0, 3)
            s.fill(np.stack(RASH)[pick], (np.abs(s.x) < .55) | (np.abs(s.y + 3.5) < .5))
            if s.face == "bottom": s.tint("2a0f0d", .5)
        p.cube("head", (-1, -4, -5), (2, 2, 1), bridge, -.12, tag="nose")
    if ears:
        for x in (-5, 4):
            p.cube("head", (x, -5, -1), (1, 2, 2), base, -.1, tag="ear")


# ---------------------------------------------------------------- the six

def drifter():
    """Long hair, stubble, a torn sage shirt and a length of chain."""
    p, k = Person("drifter", 11), 11
    H = ramp("1d130e", "2f1f16", "432d1f", "58402d", "6d523b")
    shirt = cloth(ramp("33422f", "47583f", "5c6f52", "728666", "899c7b"), k, blood=.36)
    head(p, FAIR, k, on(("top", "back", "right", "left"), hair(H, k)), face(k,
        ["wwp....pww", "rwp....pwr"], (ANGRY, "2a1b13"), GRIN, stubble="3a281e"), ears=False)
    body(p, FAIR, then(shirt, neckline(FAIR, k, 5)), cloth(ramp("1f2730", "2d3843", "3c4a57", "4f5e6b"), k + 2, blood=.25),
         cloth(ramp("1d1712", "30261d", "45372a"), k + 4), k, sleeves=(6, shirt, 5))
    h = hair(H, k + 1)
    p.cube("head", (-4, -8, -4), (8, 8, 8), then(h, on("front", lambda s: s.cut((s.row > 2 + np.rint(2 * noise(s.p * [1, 0, 0], (.6, 1, 1), 5))) & (np.abs(s.col - 7.5) < 6.5))),
        on("bottom", lambda s: s.cut(s.x < 99))), .42, group="hair", tag="hair")
    for x in (-5, 4):
        p.cube("head", (x, -6, -4), (1, 9, 7), then(h, ragged(k + x, bottom=5)), (-.08, .1, .24, -.08, .1, .1), group="hair", tag="long_side")
    p.cube("head", (-4, -5, 3), (8, 9, 2), then(h, ragged(k, bottom=5)), (.5, .1, 0, .5, .1, 0), group="hair", tag="long_back")
    p.cube("head", (-.5, 0, -.5), (1, 6, 1), then(h, ragged(k + 9, bottom=4)), 0, group="hair", pivot=(-2.6, -7.8, -4.5), rotation=(-.10, 0, .24), tag="lock")
    p.cube("head", (-.5, 0, -.5), (1, 5, 1), then(h, ragged(k + 8, bottom=3)), 0, group="hair", pivot=(1.4, -7.8, -4.5), rotation=(-.10, 0, .10), tag="lock")
    def chain(s):
        """Links seen flat and edge on in turn."""
        if s.face in ("bottom", "right", "left"): return
        off = np.rint((np.abs(s.x) - 2.75) * 2).astype(int)
        run, drop = s.row, {"front": 17, "back": 3, "top": 99}[s.face]
        ring = np.where(run % 4 == 3, off == 0, np.where(run % 4 == 1, np.abs(off) == 1, np.abs(off) <= 1)) & (run < drop)
        if s.face == "back": ring |= (np.abs(s.row - 3) < 1) & (np.abs(s.x) < 3)
        s.fill(shade(ramp("3a4144", "5d676a", "828d8f", "a9b2b1"), .75 - .25 * (off + 1) - .15 * (run % 4 == 3) + .2 * (run % 4 == 0)), ring)
    p.cube("body", (-4, 0, -2), (8, 12, 4), chain, .45, group="coat", tag="chain")
    return p


def neckline(tones, seed, depth, width=5):
    """Bare chest above a stretched collar."""
    def paint(s):
        inner = (np.abs(s.x) * 2 + s.row * width / max(depth, 1) < width) & (s.face == "front")
        if s.face == "front":
            s.fill(shade(tones, .55 + .3 * (noise(s.p, (1.5, 1.5, 1), seed) - .5) - .03 * s.row), inner)
            rim = ~inner & (np.roll(inner, 1, 0) | np.roll(inner, 1, 1) | np.roll(inner, -1, 1)) & (s.row < depth + 1)
            s.tint("1e1a16", np.where(rim, .5, 0))
        if s.face == "top": s.fill(shade(tones, .5 + 0 * s.x), (np.abs(s.x) < 2.2))
    return paint


def docker():
    """Knitted cap, big red beard, denim jacket over a brown shirt."""
    p, k = Person("docker", 23), 23
    R = ramp("3d150d", "5c2114", "7d311c", "9c4527", "b75c36")
    denim = cloth(ramp("222e3d", "304052", "415469", "566b80", "6f8496"), k, blood=.3, worn=1.0)
    tee = cloth(ramp("2f2018", "452f22", "5c4130", "73553f"), k + 1, blood=.4)
    head(p, RUDDY, k, on(("back", "right", "left"), lambda s: hair(R, k)(s) if s.face == "back" else s.fill(
        shade(R, .4 + .5 * (noise(s.p, (.6, 2, .6), k) - .3)), (s.z > 0) & (s.y > -6) & (s.y < -1) | (np.abs(s.z + .5) < 1) & (s.y > -6))),
        face(k, ["wpw....wpw", "rww....wwr"], (ANGRY, "5c2114"), WIDE))
    body(p, RUDDY, then(tee, neckline(RUDDY, k, 4)), cloth(ramp("1f1d1c", "2e2b29", "3e3a36", "504b45"), k + 2),
         cloth(ramp("221509", "3a2614", "553a20"), k + 4), k, sleeves=(10, then(denim, band(6.6, 7.0, "202b38", amount=.6)), 1))
    beard = hair(R, k + 5, .7)
    jaw(p, beard, k)
    p.cube("head", (-4, -3, -5), (8, 4, 2), then(beard, on("front", lambda s: s.cut((s.row < 4) & (np.abs(s.col - 7.5) < 5.2) | (s.row < 1))),
        on("top", lambda s: s.cut(np.abs(s.x) < 2.6))), .1, group="beard", tag="beard")
    p.cube("head", (-3, 1, -5), (6, 2, 2), then(beard, ragged(k, bottom=2)), (.1, 0, -.1, .1, 0, 0), group="beard", tag="beard_tip")
    knit = ramp("2e3436", "434b4d", "5a6365", "727c7d", "8a9493")
    def cap(s):
        rib = (np.floor((s.x + s.z) * 2) % 2)
        s.fill(shade(knit, .5 + s.light + .22 * (rib - .5) + .3 * (noise(s.p, (3, 2, 3), k) - .5)))
        s.tint("4d4030", np.where(noise(s.p, (2, 2, 2), k + 8) > .68, .35, 0))
    p.cube("head", (-4, -9, -4), (8, 3, 8), cap, (.35, .1, .35, .35, 0, .35), group="hair", tag="cap")
    p.cube("head", (-5, -8, -5), (10, 2, 10), then(cap, lambda s: s.tint("20262a", np.where((s.row == s.h - 1) & (s.face not in ("top", "bottom")), .6, 0))),
           (-.3, 0, -.3, -.3, .1, -.3), group="hair", tag="cap_fold")
    p.cube("body", (-4, 0, -2), (8, 12, 4), then(denim, jacket(k, "1b2530", 2.0), pockets("1b2530"), ragged(k, bottom=1)), .34, group="coat", tag="jacket")
    collar(p, denim)
    return p


def jacket(seed, seam, gap):
    """Hangs open: the front is cut away in the middle, wider at the top."""
    def paint(s):
        if s.face == "front":
            open_ = np.abs(s.x) < gap - .06 * s.y + .3 * (noise(s.p, (1, 1.5, 1), seed) - .5)
            edge = np.abs(np.abs(s.x) - gap + .06 * s.y) < .55
            s.tint(seam, np.where(edge, .65, 0))
            s.cut(open_)
        if s.face == "back": s.tint(seam, np.where((np.abs(s.y - 3) < .25) | (np.abs(np.abs(s.x) - 2.6) < .25) & (s.y > 3), .45, 0))
        if s.face in ("top", "bottom"): s.cut((np.abs(s.x) < 2.2) if s.face == "top" else s.x < 99)
    return paint


def pockets(seam):
    def paint(s):
        if s.face == "front":
            for c in (0, 11): s.art(c, 6, ["#####", "#...#", "#...#", "#####"], {"#": rgb(seam) * 1.15})
            for c in (2, 13): s.dot(c, 6, "b08a4c")
    return paint


def collar(p, paint):
    for x, r in ((-3.2, .30), (.2, -.30)):
        p.cube("body", (0, 0, 0), (3, 2, 1), paint, (0, 0, -.1, 0, 0, 0), group="coat", pivot=(x, -.5, -2.95), rotation=(.12, 0, r * .6), tag="collar")


def hooded():
    """Deep hood, lank hair hanging out of it, a zipped sweatshirt."""
    p, k = Person("hooded", 37), 37
    H = ramp("2a150d", "432416", "5e3621", "7a4a2e", "946140")
    fleece = cloth(ramp("231d1a", "332a25", "453a33", "594c43", "6d5f54"), k, blood=.3, worn=.3)
    head(p, PALE, k, on(("top", "back", "right", "left"), hair(H, k)), face(k,
        ["pww....wwp", "pwr....rwp"], (ANGRY, "432416"), GRIN, stubble="5e3621"), ears=False)
    body(p, PALE, then(cloth(ramp("4a4d50", "63676a", "7d8283", "979b9a"), k + 1, blood=.45), neckline(PALE, k, 3)),
         cloth(ramp("26291d", "363a2a", "494e39", "5d6349"), k + 2, blood=.22), cloth(ramp("15130f", "27231d", "3a352c"), k + 4), k,
         sleeves=(11, then(fleece, band(8.0, 9.2, "1a1513", amount=.5)), 1))
    def hood(s):
        fleece(s)
        if s.face == "front":
            arch = (np.abs(s.x) < 3.4) & (s.y > -6.9 + .10 * s.x ** 2)
            s.tint("0f0c0b", np.where((np.abs(s.x) > 2.7) | (s.y < -5.8), .55, 0))
            s.cut(arch)
        if s.face == "bottom": s.cut(s.x < 99)
        s.tint("14100e", np.where((s.face in ("right", "left")) & (np.abs(s.z + 3.2) < .3), .5, 0))
    # Under the hood there is cloth, not a bare nape.
    bare = p.cubes[0]["paint"]
    p.cubes[0]["paint"] = then(bare, lambda s: (s.fill(rgb("1a1513"), s.z > 1) if s.face == "bottom" else None))
    p.cube("head", (-4, -8, -4), (8, 8, 8), hood, .75, group="hair", tag="hood")
    p.cube("head", (-4, -1, -.5), (8, 2, 2), then(fleece, lambda s: s.tint("0f0c0b", .55) if s.face in ("front", "bottom") else None), .3, group="hair",
           pivot=(0, -8.2, -4.6), rotation=(-.12, 0, 0), tag="hood_peak")
    p.cube("head", (-3, -7, 4), (6, 6, 1), fleece, (0, 0, 0, 0, 0, .35), group="hair", tag="hood_back")
    h = hair(H, k + 2)
    for x, r in ((-3.5, .02), (3.5, -.02)):
        p.cube("head", (-.5, 0, -.5), (1, 9, 1), then(h, ragged(k + int(x), bottom=6)), 0, group="hair", pivot=(x, -6.4, -4.35), rotation=(.03, 0, r), tag="lock")
    p.cube("body", (-4, 0, -2), (8, 12, 4), then(fleece, jacket(k, "14100e", 1.1), kangaroo, ragged(k, bottom=1)), .34, group="coat", tag="sweatshirt")
    p.cube("body", (-3, 0, 2), (6, 3, 1), fleece, (.4, .1, 0, .4, 0, .3), group="coat", tag="hood_fold")
    return p


def kangaroo(s):
    if s.face == "front":
        s.tint("14100e", np.where((np.abs(s.y - 7) < .3) & (np.abs(s.x) < 3.4) | (np.abs(np.abs(s.x) - 3.2) < .3) & (s.y > 7) & (s.y < 10.5), .5, 0))
        for r in range(1, 9): s.dot(5 if r < 7 else 6, r, "a9a08c" if r % 2 else "7d7566")
        for r in range(1, 7): s.dot(10, r, "a9a08c" if r % 2 else "7d7566")


def foreman():
    """Bald, wiry fair beard, a work shirt with the sleeves torn off."""
    p, k = Person("foreman", 41), 41
    B = ramp("6b5232", "8a6d45", "a98b5c", "c4a878", "d8c096")
    shirt = cloth(ramp("4b565c", "626f75", "7b898d", "95a2a3", "afb9b7"), k, blood=.42, dirt=.4)
    def scalp(s):
        if s.face in ("top", "front", "right", "left", "back"):
            wound = noise(s.p, (2.4, 2, 2.4), k + 77)
            s.tint("7a2a22", np.where((wound > .60) & (s.y < -5) & (s.x < 1.5), .55, 0))
            s.tint("8a6d45", np.where((s.face in ("right", "left", "back")) & (s.y > -5) & (s.y < -1) & (grain(s.p, k) > .4), .45, 0))
        if s.face == "top": s.tint("fff0dc", np.where((np.abs(s.x - 1.2) < 1.1) & (np.abs(s.z + 1) < 1.6), .25, 0))
    head(p, RUDDY, k, scalp, face(k, ["www....www", "wpr....rpw"], (ANGRY, "5e4527"), WIDE, top=0))
    p.cubes[0]["tag"] = "head"
    body(p, RUDDY, then(shirt, neckline(RUDDY, k, 7), buttons), cloth(ramp("2d231a", "413426", "574735", "6d5b45"), k + 2, blood=.25),
         cloth(ramp("1d1712", "30261d", "45372a"), k + 4), k, bare_blood=.3)
    for side, x in (("right_arm", -3), ("left_arm", -1)):
        p.cube(side, (x, -2, -2), (4, 3, 4), then(shirt, ragged(k + x, bottom=4)), SLEEVE[side.split("_")[0]], group="sleeve", tag="torn_shoulder")
    beard = hair(B, k + 5, .6)
    p.cube("head", (-4, -3, -5), (8, 4, 2), then(beard, on("front", lambda s: s.cut((s.row < 4) & (np.abs(s.col - 7.5) < 5.2) | (s.row < 1))),
        on("top", lambda s: s.cut(np.abs(s.x) < 2.6))), .12, group="beard", tag="beard")
    jaw(p, beard, k, 5)
    collar(p, shirt)
    p.cube("body", (-4, 0, -2), (8, 12, 4), then(shirt, jacket(k, "39444a", 1.7), ragged(k, bottom=5)), .32, group="coat", tag="open_shirt")
    return p


def buttons(s):
    if s.face == "front":
        s.tint("39444a", np.where((np.abs(s.x) < .3) & (s.y > 3.4), .5, 0))


def runner():
    """Short auburn hair, narrow build, a ragged vest and a strapped wrist."""
    p, k = Person("runner", 53), 53
    H = ramp("4a2110", "6e3518", "934e23", "b56a32", "d08a48")
    vest = cloth(ramp("2f2c3a", "423e4f", "575264", "6d6779", "857e8e"), k, blood=.36)
    head(p, FAIR, k, on(("top", "back", "right", "left"), lambda s: hair(H, k)(s)), face(k,
        ["kkk....kkk", "wgw....wgw"], (["##..........##", ".##........##.", "...#......#..."], "6e3518"),
        ["x........x", ".kTtTtTtk.", "..xxxxxx.."], chin=True), ears=False)
    def torso(s):
        vest(s)
        if s.face in ("front", "back"):
            strap = (np.abs(s.x) > 1.6 - .1 * s.y) & (np.abs(s.x) < 3.4)
            s.fill(shade(FAIR, .62 + s.light + .25 * (noise(s.p, (2, 2, 2), k) - .5)), (s.y < 2.6) & ~strap)
            s.tint("1d1a24", np.where((np.abs(s.y - 2.8) < .3) & (np.abs(s.x) < 1.6), .5, 0))
        if s.face == "top": s.fill(shade(FAIR, .7 + 0 * s.x), np.abs(np.abs(s.x) - 2.6) > .8)
        if s.face == "front":
            s.fill(shade(FAIR, .5 + .2 * (noise(s.p, (1, 1, 1), 2) - .5)), (noise(s.p, (1.3, .8, 1), k + 21) > .70) & (s.y > 6) & (s.y < 10.8))
    body(p, FAIR, torso, cloth(ramp("191c24", "272b36", "373c49", "4a505d"), k + 2, blood=.2, worn=.9),
         cloth(ramp("2a1a16", "40291f", "59392c"), k + 4), k, arms=3, bare_blood=.26)
    p.cube("body", (-4, 2, -2), (8, 11, 4), then(vest, lambda s: s.cut((s.y < 5) | (s.face in ("top", "bottom"))), ragged(k + 3, bottom=6)), .28, group="coat", tag="vest_hem")
    strap = cloth(ramp("5e5443", "7f745e", "a0957b", "bdb398"), k + 6, blood=.45, folds=.4)
    p.limb("left_arm", (-1, 5, -2), (3, 3, 4), then(strap, lambda s: s.tint("4a4030", np.where((s.row + s.col // 3) % 3 == 0, .4, 0))), .16, group="sleeve", tag="wrap")
    h = hair(H, k + 2)
    def cap(s):
        h(s)
        if s.face == "front":
            sweep = 3.6 - .42 * (s.col - 3)
            s.cut((s.row > np.maximum(1, sweep + 2 * noise(s.p * [1, 0, 0], (.6, 1, 1), 8))) & (np.abs(s.col - 7.5) < 7))
        if s.face == "bottom": s.cut(s.x < 99)
        if s.face in ("right", "left"): s.cut((s.y > -4.5 + 0 * s.x) & (s.z < -2.2) & (s.y > -2))
    p.cube("head", (-4, -8, -4), (8, 8, 8), cap, .4, group="hair", tag="hair")
    for x, r in ((-5, .10), (4, -.10)):
        p.cube("head", (0, 0, 0), (1, 8, 5), then(h, ragged(k + x, bottom=5)), .15, group="hair", pivot=(x, -6.6, -2.6), rotation=(0, 0, r), tag="side")
    p.cube("head", (-4, 0, 0), (8, 7, 1), then(h, ragged(k, bottom=4)), .15, group="hair", pivot=(0, -6.4, 4.0), rotation=(.10, 0, 0), tag="nape")
    p.cube("head", (-2, 0, -1), (5, 1, 4), h, (0, .1, 0, 0, 0, 0), group="hair", pivot=(.4, -8.9, -3.0), rotation=(.06, .15, .05), tag="quiff")
    return p


def deputy():
    """Tight dark curls and beard, what is left of a uniform."""
    p, k = Person("deputy", 67), 67
    C = ramp("0b0908", "15110f", "211b18", "2f2823")
    navy = cloth(ramp("141b2b", "1e283c", "2a364e", "394762", "4b5a75"), k, blood=.34)
    def curls(s):
        n = noise(s.p, (.75, .75, .75), k + 1)
        s.fill(shade(C, .35 + s.light + 1.2 * (n - .5)))
    head(p, BROWN, k, on(("top", "back"), curls), on(("right", "left"), lambda s: s.fill(shade(C, .3 + .9 * (noise(s.p, (.7, .7, .7), k) - .4)), (s.y < -5) | (s.z > .5) & (s.y < -1) | (s.z < -1.5) & (s.y > -3.4))),
        face(k, ["wwp....pww", "wwr....rww"], (ANGRY, "0f0b0a"), GRIN), dirt=.15)
    body(p, BROWN, then(navy, neckline(BROWN, k, 5), uniform), cloth(ramp("10141d", "1a202c", "262d3b", "343c4b"), k + 2, blood=.2),
         cloth(ramp("0d0c0c", "191817", "2a2826"), k + 4), k, sleeves=(5, then(navy, patch), 2), bare_blood=.26)
    # Curls stand off the skull in clumps.
    p.cube("head", (-4, -9, -4), (8, 4, 8), then(curls, on("front", lambda s: s.cut(s.row > 3 + np.rint(2 * noise(s.p, (.7, 1, 1), 4)))),
        lambda s: s.cut(s.x < 99) if s.face == "bottom" else None), .5, group="hair", tag="curls")
    for o, sz in (((-5, -9, -2), (2, 4, 5)), ((3, -9, -2), (2, 4, 5)), ((-3, -10, -3), (6, 2, 6)), ((-4, -8, 3), (8, 6, 2))):
        p.cube("head", o, sz, curls, (-.2, .1, .12, -.2, .1, -.2), group="hair", tag="curls")
    jaw(p, curls, k)
    p.cube("head", (-4, -3, -5), (8, 4, 2), then(curls, on("front", lambda s: s.cut((s.row < 4) & (np.abs(s.col - 7.5) < 5.2) | (s.row < 1))),
        on("top", lambda s: s.cut(np.abs(s.x) < 2.6))), .08, group="beard", tag="beard")
    collar(p, navy)
    gear = cloth(ramp("0c0b0b", "181615", "272423"), k + 9)
    for x in (-4, 2): p.cube("body", (x, 10, -3), (2, 2, 1), gear, (0, 0, .1, 0, .1, 0), group="coat", tag="pouch")
    return p


def uniform(s):
    if s.face == "front":
        s.tint("0c111d", np.where((np.abs(s.x) < .3) & (s.y > 2.5) & (s.y < 11), .6, 0))
        s.art(1, 5, ["#####", "#...#", "#####"], {"#": "141b2b"})
        s.art(10, 4, ["..#..", "#####", ".#o#.", ".#.#."], {"#": "c9a84f", "o": "7a5f22"})
        for r in (8, 13, 18): s.dot(7, r, "8f9aa6")


def patch(s):
    if s.face in ("right", "left"): s.art(2, 3, ["####", "#oo#", "#oo#", ".##."], {"#": "b7983f", "o": "6e1f22"})


def hunter(name, seed, tones, mane, bearded):
    """Hunters: olive field jacket, a flame-red cloth across the chest, gloves. They dress alike and know each other."""
    p, k = Person(name, seed, "hunter"), seed
    jacket_ = cloth(ramp("191d14", "272d1e", "38402b", "4b5439", "606a49"), k, blood=.28)
    under = cloth(ramp("15120f", "231e19", "332c25", "443b32"), k + 1, blood=.3)
    red = cloth(ramp("5a1c0f", "832b15", "ad3f1e", "c9552c"), k + 7, folds=1.4, dirt=.4)
    h = hair(mane, k)
    side = lambda s: s.fill(shade(mane, .25 + .6 * noise(s.p, (.5, 1.5, .5), k)), (s.y < -4.4) | (s.z > 1) & (s.y < -1.5))
    head(p, tones, k, on(("top", "back"), h), on(("right", "left"), side), face(k, ["wwp....pww", "rwp....pwr"], (ANGRY, "1d1410"), GRIN,
        stubble="2c1f18"))
    body(p, tones, then(under, neckline(tones, k, 3)), cloth(ramp("1c1a15", "2a2720", "3b372d", "4e493c"), k + 2, blood=.25),
         cloth(ramp("15110d", "261e17", "392e24"), k + 4), k, sleeves=(8, then(jacket_, rolled), 0), gloves=cloth(ramp("15100c", "261c15", "3a2c21"), k + 8, folds=.5))
    p.cube("body", (-4, 0, -2), (8, 12, 4), then(jacket_, jacket(k, "14170f", 1.5), flaps, ragged(k, bottom=2)), .34, group="coat", tag="field_jacket")
    collar(p, jacket_)
    def sash(s):
        red(s)
        if s.face in ("top", "bottom"): s.cut(np.abs(s.x + (3.4 if s.face == "top" else -3.4)) > 1.0)
        elif s.face in ("front", "back"): s.cut(np.abs(s.x - (s.y * .58 - 3.4)) > 1.05)
        else: s.cut(s.y < (9.6 if s.face == "left" else 99))
    p.cube("body", (-4, 0, -2), (8, 12, 4), sash, .52, group="coat", tag="sash")
    p.cube("body", (0, 0, 0), (2, 5, 1), then(red, ragged(k, bottom=4)), 0, group="coat", pivot=(2.6, 9.6, -3.1), rotation=(-.06, 0, -.12), tag="sash_end")
    pad = cloth(ramp("0f0e0c", "1d1b17", "2e2a24", "403b33"), k + 9, folds=.3)
    for x in ("right", "left"):
        p.cube(x + "_shin", (-2, -1, -3), (4, 3, 1), pad, (-.4, 0, -.45, -.4, 0, .1), tag="knee_pad")
    p.cube("head", (-4, -8, -4), (8, 8, 8), then(h, lambda s: s.cut(s.x < 99) if s.face == "bottom" else None,
        on("front", lambda s: s.cut(s.row > 1 + np.rint(1.6 * noise(s.p, (.6, 1, 1), 4)))),
        on(("right", "left"), lambda s: s.cut((s.y > -4.6 + .5 * noise(s.p, (1, 1, .5), 6)) & (s.z < 1.4) | (s.y > -1.4)))), .36, group="hair", tag="hair")
    if bearded:
        beard = hair(mane, k + 5, .6)
        jaw(p, beard, k)
        p.cube("head", (-4, -3, -5), (8, 4, 2), then(beard, on("front", lambda s: s.cut((s.row < 4) & (np.abs(s.col - 7.5) < 5.2) | (s.row < 1))),
            on("top", lambda s: s.cut(np.abs(s.x) < 2.6))), .1, group="beard", tag="beard")
    else:
        # Tied back.
        p.cube("head", (-1, 0, 0), (2, 6, 1), then(h, ragged(k, bottom=3)), .1, group="hair", pivot=(0, -5.8, 4.0), rotation=(.16, 0, 0), tag="tail")
    return p


def rolled(s):
    if s.face not in ("top", "bottom"): s.tint("0f120b", np.where((s.y > 4.4) & (s.y < 4.9), .55, 0))


def flaps(s):
    if s.face == "front":
        for c in (0, 11):
            for r0 in (7, 16): s.art(c, r0, ["#####", "#...#", "#...#", "#####"], {"#": "14170f"})
    if s.face == "back": s.tint("14170f", np.where((np.abs(s.y - 7.6) < .3), .5, 0))


def named(name, seed, tones, mane, shaved):
    """Named: long black leather, tarnished gold, the same colors every crew leader has always worn."""
    p, k = Person(name, seed, "named"), seed
    leather = cloth(ramp("0a0908", "14110f", "201b18", "302823", "453a32"), k, blood=.22, worn=.4, folds=1.3)
    gold = ramp("5c431a", "8a6828", "b98f3a", "dcb95c")
    h = hair(mane, k)
    def crown(s):
        if shaved: s.fill(shade(mane, .35 + .4 * grain(s.p, k)), (s.y < -4.6) & (grain(s.p, k + 2) > .35) | (s.face == "top") & (np.abs(s.x) < 1.2))
        elif s.face in ("top", "back"): h(s)
        elif s.face in ("right", "left"): s.fill(shade(mane, .3 + .6 * noise(s.p, (.5, 1.5, .5), k)), (s.y < -4.8) | (s.z > 1) & (s.y < -1))
    def scars(s):
        if s.face == "front": s.art(11, 1, ["#..#", ".##.", ".##.", "#..#"], {"#": "7a1d1c"})
    head(p, tones, k, on(("top", "back", "right", "left"), crown), face(k, ["wwp....pww", "wyp....pyw"], (ANGRY, "120d0b"), WIDE, stubble="1d1512"), on("front", scars))
    under = cloth(ramp("2a1512", "3f1f1a", "572c25", "6e3a31"), k + 1, blood=.4)
    def chain(s):
        neckline(tones, k, 5)(s)
        if s.face == "front":
            v = np.abs(np.abs(s.x) + s.y * .42 - 2.7) < .3
            s.fill(shade(gold, .3 + .7 * (s.row % 2)), v & (s.y < 6))
            s.art(6, 11, ["#..#", ".##.", ".##.", "#..#"], {"#": gold[3]})
    body(p, tones, then(under, chain), cloth(ramp("0f0f12", "1a1a1f", "28282f", "383841"), k + 2, blood=.22),
         cloth(ramp("0b0a09", "171412", "25201c"), k + 4), k, sleeves=(11, then(leather, band(7.6, 8.1, "b98f3a", amount=.8)), 1), thigh=(8, leather, 4),
         gloves=cloth(ramp("0d0b0a", "181412", "272120"), k + 8, folds=.5))
    def trim(s):
        if s.face == "front":
            edge = 1.8 - .06 * s.y
            s.tint("b98f3a", np.where((np.abs(np.abs(s.x) - edge - .45) < .26), .75, 0))
    p.cube("body", (-4, 0, -2), (8, 12, 4), then(leather, trim, jacket(k, "0a0908", 1.7)), .34, group="coat", tag="long_coat")
    fur = ramp("1d1814", "332a22", "4d4034", "6b5a49", "8a7660")
    def pelt(s): s.fill(shade(fur, .5 + s.light + 1.1 * (noise(s.p, (.45, .8, .45), k + 3) - .5)))
    for x, r in ((-4.6, .10), (1.6, -.10)):
        p.cube("body", (0, 0, 0), (3, 2, 6), then(pelt, ragged(k + int(x), bottom=2)), (0, .1, 0, 0, .1, 0), group="coat", pivot=(x, -.9, -3), rotation=(0, 0, r), tag="fur")
    p.cube("body", (-3, -1, 2), (6, 3, 1), then(pelt, ragged(k, bottom=2)), (.4, 0, -.1, .4, 0, .3), group="coat", tag="fur_back")
    plate = cloth(ramp("2a2a2c", "444446", "626265", "85858a"), k + 9, blood=.3, folds=.4)
    p.cube("left_arm", (-1, -3, -2), (4, 3, 4), then(plate, lambda s: s.tint("b98f3a", np.where((s.row == s.h - 1) & (s.face not in ("top", "bottom")), .7, 0))), (.0, 0, .46, .46, 0, .46), group="shoulder", tag="shoulder_plate")
    if shaved:
        for i, z in enumerate((-4, -1, 2)):
            p.cube("head", (-1, 0, 0), (2, 3 - (i == 2), 3), then(hair(mane, k + i, .4), ragged(k + i, top=3)), (0, 0, -.12, 0, 0, 0), group="hair", pivot=(0, (-10.4, -10.7, -10)[i] + .1, z), tag="crest", rotation=(0.001, 0, 0))
        beard = hair(mane, k + 5, .6)
        jaw(p, beard, k)
        p.cube("head", (-4, -3, -5), (8, 4, 2), then(beard, on("front", lambda s: s.cut((s.row < 4) & (np.abs(s.col - 7.5) < 5.2) | (s.row < 1))),
            on("top", lambda s: s.cut(np.abs(s.x) < 2.6))), .1, group="beard", tag="beard")
    else:
        p.cube("head", (-4, -8, -4), (8, 8, 8), then(h, lambda s: s.cut(s.x < 99) if s.face == "bottom" else None,
            on("front", lambda s: s.cut(s.row > 1 + np.rint(4 * np.abs(s.x) / 4 * noise(s.p, (.6, 1, 1), 4)))),
            on(("right", "left"), lambda s: s.cut((s.y > -4) & (s.z < -.4)))), .38, group="hair", tag="hair")
        p.cube("head", (-4, 0, 0), (8, 8, 1), then(h, ragged(k, bottom=5)), .15, group="hair", pivot=(0, -4.6, 4.0), rotation=(.08, 0, 0), tag="mane")
    return p


CHESTNUT = ramp("24130c", "3b2115", "553222", "6f4531", "8a5a42")
RAVEN = ramp("0b0a0c", "151317", "221f25", "332e37")
IRON = ramp("2b2a2a", "434141", "605d5b", "827e7a", "a39e98")


def tracker(): return hunter("tracker", 71, RUDDY, CHESTNUT, True)
def stalker(): return hunter("stalker", 83, TAN, RAVEN, False)
def ringleader(): return named("ringleader", 97, PALE, RAVEN, False)
def enforcer(): return named("enforcer", 101, TAN, IRON, True)


PEOPLE = [drifter, docker, hooded, foreman, runner, deputy, tracker, stalker, ringleader, enforcer]
