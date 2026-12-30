"""Cuboids, painting, atlas packing, export and preview for the ordinary Crossed. See README.md."""
import base64, io, json, math, uuid
import numpy as np
from PIL import Image

ATLAS = 128      # UV units
DENSITY = 2      # texture pixels per model pixel
ELBOW, KNEE = 4, 6  # below shoulder and hip
WAIST = 7  # below the neck; the back bends here
# Resting pivots, all in model space. An elbow or knee part turns half as far as the limb below it and closes the gap.
PIVOTS = {"head": (0, 0, 0), "jaw": (0, -1.5, 1), "lids": (0, 0, 0), "body": (0, 0, 0), "belly": (0, WAIST, 0), "pelvis": (0, WAIST, 0), "right_arm": (-5, 2, 0), "left_arm": (5, 2, 0),
          "right_leg": (-2, 12, 0), "left_leg": (2, 12, 0),
          "right_elbow": (-6, 6, 0), "left_elbow": (6, 6, 0), "right_forearm": (-6, 6, 0), "left_forearm": (6, 6, 0),
          "right_knee": (-2, 18, 0), "left_knee": (2, 18, 0), "right_shin": (-2, 18, 0), "left_shin": (2, 18, 0),
          "right_foot": (-2, 22, 0), "left_foot": (2, 22, 0)}
PARENT = {"jaw": "head", "lids": "head", "belly": "body", "pelvis": "body"} | {f"{s}_{c}": f"{s}_{p}" for s in ("right", "left") for c, p in (("elbow", "arm"), ("forearm", "arm"), ("knee", "leg"), ("shin", "leg"), ("foot", "shin"))}


def grow6(g):
    """Outward growth of a cube: one number, or x-, y-, z-, x+, y+, z+."""
    return np.array(g if isinstance(g, (tuple, list)) else [g] * 6, float)
FACES = ("right", "front", "left", "back", "top", "bottom")
NORMAL = {"right": (-1, 0, 0), "left": (1, 0, 0), "front": (0, 0, -1), "back": (0, 0, 1), "top": (0, -1, 0), "bottom": (0, 1, 0)}


def rgb(h):
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], float)


def ramp(*colors):
    """Dark to light."""
    return np.array([rgb(c) for c in colors])


def shade(r, value):
    """Picks whole steps of a ramp, so that it stays pixel art."""
    i = np.clip(np.rint(value * (len(r) - 1)), 0, len(r) - 1).astype(int)
    return r[i]


def _hash(ix, iy, iz, seed):
    h = (ix * 374761393 + iy * 668265263 + iz * 2147483647 + seed * 1274126177) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((h ^ (h >> 16)) & 0xFFFF) / 65535.0


def noise(p, scale, seed):
    """Smooth value noise in model space, so that stains and folds run on around corners."""
    q = p / np.asarray(scale, float) + 100.0
    i = np.floor(q).astype(np.int64)
    f = q - i
    f = f * f * (3 - 2 * f)
    out = 0
    for c in range(8):
        d = np.array([c & 1, c >> 1 & 1, c >> 2 & 1])
        w = np.prod(np.where(d, f, 1 - f), axis=-1)
        j = i + d
        out = out + w * _hash(j[..., 0], j[..., 1], j[..., 2], seed)
    return out


def grain(p, seed):
    q = np.floor(p * DENSITY + 1000.01).astype(np.int64)
    return _hash(q[..., 0], q[..., 1], q[..., 2], seed)


class Side:
    """One face of a cuboid being painted: p is the model position of every texel in its part's space."""
    def __init__(self, cube, face, p):
        self.cube, self.face, self.p = cube, face, p
        self.h, self.w = p.shape[:2]
        self.x, self.y, self.z = p[..., 0], p[..., 1], p[..., 2]
        self.row, self.col = np.mgrid[0:self.h, 0:self.w]
        self.light = {"top": .16, "front": .04, "right": -.05, "left": -.05, "back": -.06, "bottom": -.28}[face]
        self.rgba = np.zeros((self.h, self.w, 4))

    def fill(self, colors, mask=None):
        mask = np.ones((self.h, self.w), bool) if mask is None else mask
        c = np.broadcast_to(colors, (self.h, self.w, 3))
        self.rgba[mask, :3] = c[mask]
        self.rgba[mask, 3] = 255

    def cut(self, mask):
        self.rgba[mask] = 0

    def dot(self, col, row, color):
        if 0 <= row < self.h and 0 <= col < self.w:
            self.rgba[row, col] = [*(rgb(color) if isinstance(color, str) else color), 255]

    def art(self, col, row, lines, palette):
        for r, line in enumerate(lines):
            for c, key in enumerate(line):
                if key in palette:
                    self.dot(col + c, row + r, palette[key])

    def tint(self, color, amount):
        amount = np.asarray(amount, float)[..., None] * (self.rgba[..., 3:] > 0)
        self.rgba[..., :3] = self.rgba[..., :3] * (1 - amount) + rgb(color) * amount


class Person:
    def __init__(self, name, seed, tier="ordinary"):
        self.name, self.seed, self.tier, self.cubes = name, seed, tier, []

    def cube(self, part, origin, size, paint, inflate=0.0, group="", pivot=None, rotation=None, tag=""):
        shift = (0, 0, 0)
        if group == "beard" and part == "head":
            # What grows above the lip stays with the skull, the rest goes with the jaw.
            full, lip = paint, PIVOTS["jaw"][1]
            split = origin[1] < lip
            def lower(s):
                full(s)
                if s.face == "top" and split: s.cut(s.x < 99)
                elif s.face not in ("top", "bottom"): s.cut(s.y < lip)
            def upper(s):
                full(s)
                if s.face == "bottom": s.cut(s.x < 99)
                elif s.face != "top": s.cut(s.y > lip)
            if split: self.cube("head", origin, size, upper, inflate, "moustache", pivot, rotation, tag + "_upper")
            part, paint = "jaw", lower
        if part == "body" and (pivot or origin)[1] >= WAIST:
            part, shift = "pelvis", PIVOTS["pelvis"]
            if pivot: pivot = tuple(np.subtract(pivot, shift))
            else: origin = tuple(np.subtract(origin, shift))
        elif part == "body" and not pivot and origin[1] + size[1] > WAIST:
            return self.trunk(origin, size, paint, grow6(inflate), group, tag)
        if part == "jaw":  # given like the rest of the head
            shift = PIVOTS["jaw"]
            origin = tuple(np.subtract(origin, shift))
        self.cubes.append(dict(part=part, origin=origin, size=size, paint=paint, inflate=inflate, group=group,
                               pivot=pivot, rotation=rotation, tag=tag, shift=shift))

    def trunk(self, origin, size, paint, g, group, tag):
        """A box around the torso, cut at the waist. Every piece gets the rows it would have had in the whole box."""
        (x, y, z), (w, h, d) = origin, size
        whole = dict(origin=origin, size=size)
        def rows(first, last):
            def cut(s):
                if s.face == "top" and first > y or s.face == "bottom" and last < y + h: return
                o, a, b = (np.array(k, float) for k in Person.corners(whole, s.face))
                H, W = (d if s.face in ("top", "bottom") else h) * DENSITY, s.w
                r, c = np.mgrid[0:H, 0:W]
                full = Side(whole, s.face, o + a * ((c + .5) / W)[..., None] + b * ((r + .5) / H)[..., None])
                paint(full)
                at = 0 if s.face in ("top", "bottom") else (first - y) * DENSITY
                s.rgba[:] = full.rgba[at:at + s.h]
            return cut
        def piece(part, first, last, grow, note=""):
            off = PIVOTS[part]
            self.cubes.append(dict(part=part, origin=(x, first - off[1], z), size=(w, last - first, d), paint=rows(first, last),
                                   inflate=tuple(float(q) for q in grow), group=group, pivot=None, rotation=None, tag=tag + note, shift=off))
        piece("body", y, WAIST, [*g[:4], 0, g[5]])
        # A coat's middle lies between the shirt and the sleeves, or the three would flicker.
        t = g[2] - .085 if .2 < g[2] < .4 else .1
        piece("belly", max(y, WAIST - 2), min(y + h, WAIST + 2), g - [t, .3, t, t, .3, t], "_belly")
        piece("pelvis", WAIST, y + h, [g[0], 0, *g[2:]], "_hips")

    def limb(self, part, origin, size, paint, inflate=0.0, group="", tag="", end=None):
        """A box along an arm or a leg, given in that limb's space and cut at the elbow or knee. `end` paints only the last piece."""
        side, kind = part.split("_")
        bend, mid, low = (ELBOW, "elbow", "forearm") if kind == "arm" else (KNEE, "knee", "shin")
        (x, y, z), (w, h, d), g = origin, size, grow6(inflate)
        off = np.subtract(PIVOTS[f"{side}_{low}"], PIVOTS[part])
        def piece(name, y0, y1, grow, steps, note=""):
            shift = np.zeros(3) if name == part else off
            self.cubes.append(dict(part=name, origin=(x - shift[0], y0 - shift[1], z - shift[2]), size=(w, y1 - y0, d), paint=steps,
                                   inflate=tuple(float(q) for q in grow), group=group, pivot=None, rotation=None, tag=tag + note, shift=tuple(float(q) for q in shift)))
        def last(s):
            paint(s)
            if end: end(s)
        top, bottom = y, y + h
        if top < bend: piece(part, top, min(bottom, bend), [*g[:4], g[4] if bottom <= bend else 0, g[5]], paint if bottom > bend else last)
        if bottom > bend:
            if top < bend:
                piece(f"{side}_{mid}", bend - 2, bend + 2, g - [.12, .3, .12, .12, .3, .12], paint, "_joint")
            piece(f"{side}_{low}", max(top, bend), bottom, [g[0], g[1] if top >= bend else 0, *g[2:]], last)

    # ---- atlas
    def pack(self):
        order = sorted(self.cubes, key=lambda c: (-(c["size"][1] + c["size"][2]), -(c["size"][0] + c["size"][2])))
        x = y = shelf = 0
        for c in order:
            w, h, d = c["size"]
            assert all(isinstance(v, int) for v in c["size"]), c
            bw, bh = 2 * (w + d), h + d
            if x + bw > ATLAS:
                x, y, shelf = 0, y + shelf, 0
            c["uv"] = (x, y)
            x += bw
            shelf = max(shelf, bh)
        assert y + shelf <= ATLAS, (self.name, "atlas full", y + shelf)

    def rects(self, c):
        (u, v), (w, h, d) = c["uv"], c["size"]
        return {"right": (u, v + d, d, h), "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h),
                "back": (u + 2 * d + w, v + d, w, h), "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d)}

    @staticmethod
    def corners(c, face, inflated=False):
        """Origin, column axis and row axis of a face, matching the vanilla box layout."""
        o, s = np.array(c["origin"], float), np.array(c["size"], float)
        if inflated:
            g = grow6(c["inflate"])
            o, s = o - g[:3], s + g[:3] + g[3:]
        x0, y0, z0 = o
        x1, y1, z1 = o + s
        w, h, d = s
        return {"right": ((x0, y0, z1), (0, 0, -d), (0, h, 0)), "front": ((x0, y0, z0), (w, 0, 0), (0, h, 0)),
                "left": ((x1, y0, z0), (0, 0, d), (0, h, 0)), "back": ((x1, y0, z1), (-w, 0, 0), (0, h, 0)),
                "top": ((x0, y0, z1), (w, 0, 0), (0, 0, -d)), "bottom": ((x0, y1, z1), (w, 0, 0), (0, 0, -d))}[face]

    def texture(self):
        self.pack()
        img = np.zeros((ATLAS * DENSITY, ATLAS * DENSITY, 4))
        for c in self.cubes:
            for face, (u, v, w, h) in self.rects(c).items():
                o, a, b = (np.array(k, float) for k in self.corners(c, face))
                W, H = w * DENSITY, h * DENSITY
                r, k = np.mgrid[0:H, 0:W]
                p = o + a * ((k + .5) / W)[..., None] + b * ((r + .5) / H)[..., None] + np.array(c["shift"])
                side = Side(c, face, p)
                c["paint"](side)
                img[v * DENSITY:v * DENSITY + H, u * DENSITY:u * DENSITY + W] = side.rgba
        self.image = Image.fromarray(np.clip(np.rint(img), 0, 255).astype(np.uint8), "RGBA")
        return self.image

    # ---- export
    def game(self):
        return dict(name=self.name, tier=self.tier, cubes=[{k: v for k, v in dict(
            part=c["part"], group=c["group"], uv=list(c["uv"]), origin=[round(float(q), 4) for q in c["origin"]],
            size=list(c["size"]), grow=[round(float(q), 4) for q in grow6(c["inflate"])],
            pivot=list(c["pivot"]) if c["pivot"] else None, rotation=list(c["rotation"]) if c["rotation"] else None).items()
            if v not in (None, "")} for c in self.cubes])

    def bbmodel(self):
        """Blockbench 'modded_entity' project: y up, x mirrored, feet at 0."""
        def uid(*k):
            return str(uuid.uuid5(uuid.NAMESPACE_URL, "/".join(map(str, (self.name, *k)))))
        elements, groups = [], {p: [] for p in PIVOTS}
        for i, c in enumerate(self.cubes):
            piv = PIVOTS[c["part"]]
            x, y, z = (c["origin"][k] + piv[k] for k in range(3))
            w, h, d = c["size"]
            own = c["pivot"] or (0, 0, 0)
            ox, oy, oz = (own[k] + piv[k] for k in range(3))
            if c["pivot"]:  # rotated cubes are given around their own pivot
                x, y, z = x + own[0], y + own[1], z + own[2]
            rot = c["rotation"] or (0, 0, 0)
            g = grow6(c["inflate"])
            x, y, z, w, h, d = x - g[0], y - g[1], z - g[2], w + g[0] + g[3], h + g[1] + g[4], d + g[2] + g[5]
            e = dict(name=c["tag"] or c["group"] or c["part"], box_uv=False, rescale=False, locked=False,
                     **{"from": [-(x + w), 24 - (y + h), z], "to": [-x, 24 - y, z + d]}, autouv=0, color=0,
                     origin=[-ox, 24 - oy, oz], type="cube", uuid=uid("cube", i),
                     rotation=[round(math.degrees(q), 3) for q in (-rot[0], -rot[1], rot[2])],
                     faces={})
            names = {"front": "north", "back": "south", "left": "west", "right": "east", "top": "up", "bottom": "down"}
            for f, (u, v, fw, fh) in self.rects(c).items():
                uv = [u, v, u + fw, v + fh]
                if f == "top": uv = [u + fw, v + fh, u, v]
                if f == "bottom": uv = [u + fw, v, u, v + fh]
                e["faces"][names[f]] = dict(uv=uv, texture=0)
            elements.append(e)
            groups[c["part"]].append(e["uuid"])
        def bone(p):
            v = PIVOTS[p]
            return dict(name=p, origin=[-v[0], 24 - v[1], v[2]], rotation=[0, 0, 0], uuid=uid("bone", p), export=True, isOpen=False,
                        visibility=True, children=groups[p] + [bone(q) for q, parent in PARENT.items() if parent == p])
        buf = io.BytesIO(); self.image.save(buf, "PNG")
        return dict(meta=dict(format_version="4.10", model_format="modded_entity", box_uv=False), name=self.name,
                    model_identifier=self.name, modded_entity_version="Fabric 1.17+", modded_entity_flip_y=True,
                    resolution=dict(width=ATLAS, height=ATLAS), elements=elements,
                    outliner=[bone(p) for p in PIVOTS if p not in PARENT],
                    textures=[dict(name=self.name + ".png", id="0", width=self.image.width, height=self.image.height,
                                   uv_width=ATLAS, uv_height=ATLAS, uuid=uid("texture"), mode="bitmap", saved=False,
                                   source="data:image/png;base64," + base64.b64encode(buf.getvalue()).decode())])


# ---- preview
def _rot(r):
    (a, b, c) = r
    X = np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])
    Y = np.array([[math.cos(b), 0, math.sin(b)], [0, 1, 0], [-math.sin(b), 0, math.cos(b)]])
    Z = np.array([[math.cos(c), -math.sin(c), 0], [math.sin(c), math.cos(c), 0], [0, 0, 1]])
    return Z @ Y @ X


def place(pose):
    """Turn and pivot of every part. A bent forearm or shin takes its joint along by half."""
    out = {}
    for p, v in PIVOTS.items():
        up = PARENT.get(p)
        a = pose.get(p, (0, 0, 0))
        if p.endswith(("elbow", "knee")):
            low = p.replace("elbow", "forearm").replace("knee", "shin")
            a = tuple(q / 2 for q in pose.get(low, (0, 0, 0)))
        if up: out[p] = (out[up][0] @ _rot(a), out[up][1] + out[up][0] @ np.subtract(v, PIVOTS[up]))
        else: out[p] = (_rot(a), np.array(v, float) + pose.get(p + "_at", (0, 0, 0)))
    return out


def render(person, yaw=25, pitch=8, scale=14, size=(420, 520), pose=None, crop=None, background=(112, 128, 108), hide=()):
    """Orthographic, nearest texel, vanilla-like face light. Positive yaw shows more of the figure's left side."""
    S = 2
    W, H = size[0] * S, size[1] * S
    img = np.zeros((H, W, 3)); img[:] = background
    zb = np.full((H, W), 1e9)
    tex = np.array(person.image).astype(float)
    dens = getattr(person, "density", DENSITY)
    V = _rot((math.radians(pitch), 0, 0)) @ _rot((0, math.radians(yaw), 0))
    centre = np.array(crop or (0, 8, 0), float)
    k = scale * S
    placed = place(pose or {})
    for c in person.cubes:
        if c["group"] in hide or c["part"] == "lids" and not (pose or {}).get("blink"):
            continue
        R, piv = placed[c["part"]]
        for face in FACES:
            o, a, b = (np.array(q, float) for q in person.corners(c, face, True))
            n = np.array(NORMAL[face], float)
            if c["rotation"]:
                Q = _rot(c["rotation"])
                o, a, b, n = Q @ o + np.array(c["pivot"], float), Q @ a, Q @ b, Q @ n
            o, a, b, n = R @ o + piv, R @ a, R @ b, R @ n
            light = .62 + .38 * max(0, .75 * -n[1] + .35 * -n[2] + .3 * abs(n[0]) + .15)
            o, a, b = V @ (o - centre), V @ a, V @ b
            po, pa, pb = (np.array([q[0], q[1]]) * k for q in (o, a, b))
            po += (W / 2, H / 2)
            det = pa[0] * pb[1] - pa[1] * pb[0]
            if abs(det) < 1e-6:
                continue
            pts = np.array([po, po + pa, po + pb, po + pa + pb])
            x0, y0 = np.maximum(np.floor(pts.min(0)).astype(int), 0)
            x1, y1 = np.minimum(np.ceil(pts.max(0)).astype(int) + 1, (W, H))
            if x0 >= x1 or y0 >= y1:
                continue
            yy, xx = np.mgrid[y0:y1, x0:x1] + .5
            dx, dy = xx - po[0], yy - po[1]
            s, t = (dx * pb[1] - dy * pb[0]) / det, (dy * pa[0] - dx * pa[1]) / det
            ok = (s >= 0) & (s < 1) & (t >= 0) & (t < 1)
            z = o[2] + s * a[2] + t * b[2]
            u, v, fw, fh = person.rects(c)[face]
            tu = np.clip(((u + np.clip(s, 0, .9999) * fw) * dens).astype(int), 0, tex.shape[1] - 1)
            tv = np.clip(((v + np.clip(t, 0, .9999) * fh) * dens).astype(int), 0, tex.shape[0] - 1)
            texel = tex[tv, tu]
            ok &= (texel[..., 3] > 25) & (z < zb[y0:y1, x0:x1])
            zb[y0:y1, x0:x1][ok] = z[ok]
            img[y0:y1, x0:x1][ok] = texel[ok][:, :3] * light
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).resize(size, Image.BOX)
