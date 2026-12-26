"""Looks for what flickers, floats or stretches: python3 audit.py"""
import json, base64, io, sys, math, pathlib
import numpy as np
from PIL import Image
import people_core as core
from people_core import FACES, NORMAL, PIVOTS, Person, _rot

NEAR = .07  # model pixels; closer parallel faces start to flicker at a few dozen blocks


def grow(c): return core.grow6(c["inflate"])


class Brute(Person):
    """The Brute's Blockbench project as cubes, for the same audit and the same sheets."""
    def __init__(self, path):
        super().__init__("brute", 0)
        m = json.loads(pathlib.Path(path).read_text())
        by = {e["uuid"]: e for e in m["elements"]}
        named = {g["uuid"]: g for g in m.get("groups", [])}
        self.atlas = (m["resolution"]["width"], m["resolution"]["height"])
        t = m["textures"][0]
        self.image = Image.open(io.BytesIO(base64.b64decode(t["source"].split(",")[1]))).convert("RGBA")
        self.density = self.image.width / self.atlas[0]
        def walk(children, part):
            for c in children:
                if isinstance(c, dict):
                    name = named.get(c["uuid"], c).get("name")
                    walk(c["children"], name if name in PIVOTS else part)
                elif part:
                    e = by[c]
                    f, to = np.array(e["from"], float), np.array(e["to"], float)
                    size = to - f
                    piv = np.array(PIVOTS[part], float)
                    org = np.array(e.get("origin", [0, 0, 0]), float)
                    own = np.array([-org[0], 24 - org[1], org[2]]) - piv
                    o = np.array([-to[0], 24 - to[1], f[2]]) - piv
                    r = e.get("rotation") or [0, 0, 0]
                    turned = any(abs(q) > 1e-6 for q in r)
                    self.cubes.append(dict(part=part, origin=tuple(o - own if turned else o), size=tuple(size), inflate=e.get("inflate", 0), group="",
                        pivot=tuple(own) if turned else None, rotation=(-math.radians(r[0]), -math.radians(r[1]), math.radians(r[2])) if turned else None,
                        tag=e["name"], uv=tuple(e.get("uv_offset", (0, 0)))))
        walk(m["outliner"], None)

    def rects(self, c):
        u, v = c["uv"]
        w, h, d = (int(math.floor(q + 1e-6)) for q in c["size"])
        return {"right": (u, v + d, d, h), "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h),
                "back": (u + 2 * d + w, v + d, w, h), "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d)}


def quads(p, c):
    for f in FACES:
        o, a, b = (np.array(q, float) for q in p.corners(c, f, True))
        n = np.array(NORMAL[f], float)
        if c["rotation"]:
            Q = _rot(c["rotation"]); o, a, b, n = Q @ o + np.array(c["pivot"], float), Q @ a, Q @ b, Q @ n
        piv = np.array(PIVOTS[c["part"]], float)
        yield f, o + piv, a, b, n


def opaque(p, tex, c, f, s, t):
    d = getattr(p, "density", core.DENSITY)
    u, v, w, h = p.rects(c)[f]
    if w <= 0 or h <= 0: return np.zeros_like(s, bool)
    x = np.clip(((u + np.clip(s, 0, .9999) * w) * d).astype(int), 0, tex.shape[1] - 1)
    y = np.clip(((v + np.clip(t, 0, .9999) * h) * d).astype(int), 0, tex.shape[0] - 1)
    return tex[y, x, 3] > 25


def inside(p, tex, c, q, eps=.02):
    """Buried in a box whose six walls are painted, so nobody can see it."""
    g, o, s = grow(c), np.array(c["origin"], float), np.array(c["size"], float)
    lo, hi = o - g[:3], o + s + g[3:]
    r = q - np.array(PIVOTS[c["part"]], float)
    if c["rotation"]: r = (r - np.array(c["pivot"], float)) @ _rot(c["rotation"])
    return np.all((r > lo + eps) & (r < hi - eps), axis=-1)


def solid(p, tex, c):
    if "solid" not in c:
        g = np.linspace(.03, .97, 16); s, t = np.meshgrid(g, g)
        c["solid"] = all(opaque(p, tex, c, f, s, t).mean() > .97 for f in ("front", "back", "left", "right"))
    return c["solid"]


def flicker(p):
    tex = np.array(p.image); out = []
    Q = [(c, list(quads(p, c))) for c in p.cubes]
    for i, (c, qc) in enumerate(Q):
        for j in range(i + 1, len(Q)):
            k, qk = Q[j]
            for f, o, a, b, n in qc:
                la, lb = np.linalg.norm(a), np.linalg.norm(b)
                if min(la, lb) < 1e-6: continue
                g = np.arange(.25, la, .5) / la, np.arange(.25, lb, .5) / lb
                s, t = np.meshgrid(*g)
                pts = o + a * s[..., None] + b * t[..., None]
                for f2, o2, a2, b2, n2 in qk:
                    if abs(n @ n2) < .9995 or abs((o2 - o) @ n) > NEAR + .3: continue
                    dist = np.abs((pts - o2) @ n2)
                    if a2 @ a2 < 1e-9 or b2 @ b2 < 1e-9: continue
                    s2, t2 = (pts - o2) @ a2 / (a2 @ a2), (pts - o2) @ b2 / (b2 @ b2)
                    hit = (dist < NEAR) & (s2 > 0) & (s2 < 1) & (t2 > 0) & (t2 < 1)
                    if not hit.any(): continue
                    hit &= opaque(p, tex, c, f, s, t) & opaque(p, tex, k, f2, s2, t2)
                    if n @ n2 < 0: hit &= False  # back to back: only one of them faces the eye
                    for z in p.cubes:
                        if hit.any() and z is not c and z is not k and solid(p, tex, z): hit &= ~inside(p, tex, z, pts + n * .03)
                    if hit.sum() > 1: out.append((int(hit.sum()), c["part"], c["tag"], k["part"], k["tag"], f, round(float(dist[hit].mean()), 3)))
    return sorted(out, reverse=True)


def floating(p):
    """Pieces that touch nothing: no sample of their surface lies in or on another piece."""
    tex = np.array(p.image); out = []
    for c in p.cubes:
        pts = []
        for f, o, a, b, n in quads(p, c):
            s, t = np.meshgrid(np.linspace(.02, .98, 14), np.linspace(.02, .98, 14))
            q = (o + a * s[..., None] + b * t[..., None])[opaque(p, tex, c, f, s, t)]
            pts.append(q)
        pts = np.concatenate(pts)
        if not len(pts): out.append((c["part"], c["tag"], "invisible")); continue
        if not any(inside(p, tex, z, pts, -.12).any() for z in p.cubes if z is not c): out.append((c["part"], c["tag"], "touches nothing"))
    return out


def stretched(p):
    out = []
    for c in p.cubes:
        g = grow(c)
        for f in FACES:
            _, a, b = (np.array(q, float) for q in p.corners(c, f, True))
            w, h = p.rects(c)[f][2:]
            for size, texels in ((np.linalg.norm(a), w), (np.linalg.norm(b), h)):
                if texels <= 0 and size > .3 or texels > 0 and (size / texels > 1.35 or size / texels < .55 and texels > 2): out.append((c["part"], c["tag"], f, round(float(size), 2), texels))
    return out


def sheet(p, path, scale=9, cell=(230, 330), poses=(None,), turns=(0, 45, 90, 135, 180, 225, 270, 315), tilts=(-55, 60)):
    w, h = cell
    views = [(t, 6) for t in turns] + [(t, x) for x in tilts for t in (20, 200, 110)]
    img = Image.new("RGB", (w * 7, h * 2 * len(poses)))
    for r, pose in enumerate(poses):
        for i, (yaw, pitch) in enumerate(views):
            img.paste(core.render(p, yaw, pitch, scale, cell, pose=pose), (w * (i % 7), h * (2 * r + i // 7)))
    img.save(path)


def everybody():
    from people import PEOPLE
    people = [make() for make in PEOPLE]
    for p in people: p.texture()
    return people + [Brute(pathlib.Path(__file__).parent.parent / "crossed_brute/crossed_brute.bbmodel")]


if __name__ == "__main__":
    bad = 0
    for p in everybody():
        f, l, s = flicker(p), floating(p), stretched(p)
        bad += len(f) + len(l) + len(s)
        print(f"== {p.name}: {len(p.cubes)} cubes, {len(f)} flicker pairs ({sum(q[0] for q in f)} texels), {len(l)} loose, {len(s)} stretched")
        for q in f[:int(sys.argv[1]) if len(sys.argv) > 1 else 12]: print("  flicker", *q)
        for q in l: print("  loose  ", *q)
        for q in s[:10]: print("  stretch", *q)
    print("total", bad)
