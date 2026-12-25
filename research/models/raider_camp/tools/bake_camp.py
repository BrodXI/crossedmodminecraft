"""python3 bake_camp.py : cuts raider_camp.bbmodel along the block grid into the pieces the mod places in the world.

Writes  src/main/resources/assets/crossed_nomad/camp/layout.json  which piece stands where, its collision, what it is
        src/main/resources/assets/crossed_nomad/camp/mesh.json    the faces of every piece (client only)
        src/main/resources/assets/crossed_nomad/textures/block/camp/*.png
Units: 16 = 1 block, y 0 = the ground surface, south (+z) = the entrance. Every piece is one block of the camp."""
import base64, io, json, math, os
from collections import defaultdict
import numpy as np
from PIL import Image
H = os.path.dirname(os.path.abspath(__file__)); R = os.path.dirname(H)
OUT = os.path.join(R, '..', '..', '..', 'src', 'main', 'resources', 'assets', 'crossed_nomad')
d = json.load(open(os.path.join(R, 'raider_camp.bbmodel')))
E = {e['uuid']: e for e in d['elements']}; G = {g['uuid']: g for g in d['groups']}

def rot(r):
    x, y, z = np.radians(r); c, s = np.cos, np.sin
    return np.array([[c(z), -s(z), 0], [s(z), c(z), 0], [0, 0, 1]]) @ np.array([[c(y), 0, s(y)], [0, 1, 0], [-s(y), 0, c(y)]]) @ np.array([[1, 0, 0], [0, c(x), -s(x)], [0, s(x), c(x)]])
def about(o, r):
    m = np.eye(4); q = rot(r); m[:3, :3] = q; m[:3, 3] = np.array(o) - q @ np.array(o); return m

# corner order: top left, bottom left, bottom right, top right as seen from outside (counter-clockwise)
FACES = {'north': ('zf', lambda f, t: [(t[0], t[1], f[2]), (t[0], f[1], f[2]), (f[0], f[1], f[2]), (f[0], t[1], f[2])]),
         'south': ('zt', lambda f, t: [(f[0], t[1], t[2]), (f[0], f[1], t[2]), (t[0], f[1], t[2]), (t[0], t[1], t[2])]),
         'east': ('xt', lambda f, t: [(t[0], t[1], t[2]), (t[0], f[1], t[2]), (t[0], f[1], f[2]), (t[0], t[1], f[2])]),
         'west': ('xf', lambda f, t: [(f[0], t[1], f[2]), (f[0], f[1], f[2]), (f[0], f[1], t[2]), (f[0], t[1], t[2])]),
         'up': ('yt', lambda f, t: [(f[0], t[1], f[2]), (f[0], t[1], t[2]), (t[0], t[1], t[2]), (t[0], t[1], f[2])]),
         'down': ('yf', lambda f, t: [(f[0], f[1], t[2]), (f[0], f[1], f[2]), (t[0], f[1], f[2]), (t[0], f[1], t[2])])}
MARKS = ('boot_prints', 'cross_', 'handprint', 'floor_plan', 'headcount', 'night_tally', 'crew_')
tname = [t['name'][:-4] for t in d['textures']]; tuv = [(t['uv_width'], t['uv_height']) for t in d['textures']]

elements = []
def walk(n, m, path):
    if isinstance(n, str):
        e = E[n]; elements.append((e, m @ about(e['origin'], e.get('rotation', [0, 0, 0])), '/'.join(path))); return
    g = G[n['uuid']]
    for k in n['children']: walk(k, m @ about(g['origin'], g['rotation']), path + [g['name']])
for n in d['outliner']: walk(n, np.eye(4), [])

def cut(poly, axis, at, keep_above):
    """Clips a polygon of (point, uv) rows against one grid plane."""
    out = []; s = 1 if keep_above else -1
    for i in range(len(poly)):
        p, q = poly[i], poly[(i + 1) % len(poly)]; a, b = s * (p[axis] - at), s * (q[axis] - at)
        if a >= 0: out.append(p)
        if a * b < 0: out.append(p + (q - p) * (a / (a - b)))
    return out
def newell(poly):
    n = np.zeros(3)
    for i in range(len(poly)): n += np.cross(poly[i][:3], poly[(i + 1) % len(poly)][:3])
    return n / 2
def volume(polys): return abs(sum(np.dot(newell(p), p[0][:3]) for p, *_ in polys)) / 3
SIDE = {(0, 1): (1, 0, 0), (0, 0): (-1, 0, 0), (1, 1): (0, 1, 0), (1, 0): (0, -1, 0), (2, 1): (0, 0, 1), (2, 0): (0, 0, -1)}

def pieces(polys, solid, inner):
    """One element, sliced: cell -> [polygon, texture, neighbour cell this cut faces or None]."""
    pts = np.array([p[:3] for poly, _ in polys for p in poly]); lo = np.floor((pts.min(0) + 1e-4) / 16).astype(int); hi = np.ceil((pts.max(0) - 1e-4) / 16).astype(int)
    result = {}; lo[1] = max(lo[1], 0)                                               # what is sunk into the ground stays in the first layer
    for x in range(lo[0], max(hi[0], lo[0] + 1)):
        for y in range(lo[1], max(hi[1], lo[1] + 1)):
            for z in range(lo[2], max(hi[2], lo[2] + 1)):
                cell = (x, y, z); now = [(poly, tx, None) for poly, tx in polys]
                for ax in range(3):
                    for up in (0, 1):
                        if ax == 1 and not up and y == 0: continue
                        at = (cell[ax] + up) * 16.0; nxt = []; seam = []
                        for poly, tx, side in now:
                            c = cut(poly, ax, at, not up)
                            if len(c) >= 3 and np.linalg.norm(newell(c)) > 1e-6:
                                nxt.append((c, tx, side)); seam += [p for p in c if abs(p[ax] - at) < 1e-7]
                        if solid and seam:                                              # close the cut, so a broken neighbour shows sawn wood
                            u, v = [a for a in range(3) if a != ax]; key = {}
                            for p in seam: key[(round(p[u], 4), round(p[v], 4))] = p
                            ring = list(key.values())
                            if len(ring) >= 3:
                                m = np.mean(ring, axis=0); ring.sort(key=lambda p: math.atan2(p[v] - m[v], p[u] - m[u]))
                                cap = [np.concatenate([p[:3], [.5 + (p[u] - m[u]) / 16, .5 + (p[v] - m[v]) / 16]]) for p in ring]
                                want = 1 if up else -1; cap = cap if newell(cap)[ax] * want > 0 else cap[::-1]
                                if np.linalg.norm(newell(cap)) > .05 and not any(abs(newell(c)[ax]) > .99 * np.linalg.norm(newell(c)) and all(abs(p[ax] - at) < 1e-6 for p in c) for c, _, _ in nxt):
                                    n = list(cell); n[ax] += 1 if up else -1; nxt.append((cap, inner, tuple(n)))
                        now = nxt
                if now: result[cell] = now
    return result

cells = defaultdict(lambda: dict(quads=[], boxes=[], rungs=[], weight=defaultdict(float), tags=set())); loose = []; crates = []; doors = []; opens = {}
for e, M, path in elements:
    f, t = np.array(e['from'], float), np.array(e['to'], float); top = path.split('/')[0]
    if e['name'] == 'ground' or '/stake_survivor' in path or '/stake_old' in path: continue          # real ground, and the mod's own head stakes
    polys = []
    for s, q in e['faces'].items():
        if q.get('texture') is None: continue
        w, h = tuv[q['texture']]; a, b, c, g = [v / n for v, n in zip(q['uv'], (w, h, w, h))]
        polys.append(([np.concatenate([(M @ np.append(np.array(p, float), 1))[:3], uv]) for p, uv in zip(FACES[s][1](f, t), ((a, b), (a, g), (c, g), (c, b)))], tname[q['texture']]))
    # faces nobody sees were left out of the model, but a cut has to know where the solid ends
    dims = t - f; flat = dims.min() < 1e-6
    full = polys + [([np.concatenate([(M @ np.append(np.array(p, float), 1))[:3], (0, 0)]) for p in FACES[s][1](f, t)], None) for s in FACES if not flat and (s not in e['faces'] or e['faces'][s].get('texture') is None)]
    wood = 'charred_h' if any('charred' in p[1] for p in polys) else 'cut'
    inner = {'stone': 'stone', 'stone_moss': 'stone_moss', 'black_iron': 'black_iron', 'canvas': 'canvas', 'crate_wood': 'crate_wood'}.get(polys[0][1], wood)
    decor = flat or dims.min() < 1.5 or e['name'] in ('bone', 'bone_jaw', 'knife_grip', 'point', 'lashing', 'bundle', 'pot_rim', 'flame') or 'boots' in path or 'tripod' in path and e['name'] != 'pot'
    tag = 'fire' if e['name'] in ('flame', 'embers', 'burning_log') else 'ladder' if '/ladder' in path else ''
    door = next((g for g in path.split('/') if g.startswith('door') and g != 'doors'), None)
    mat = 'stone' if inner.startswith('stone') else 'cloth' if polys[0][1] in ('canvas', 'burlap', 'cloth', 'rag', 'valance') else 'door' if door else 'log' if any(p[1].startswith(('log', 'charred')) for p in polys) else 'plank'
    info = dict(decor=decor, tag=tag, mat=mat, name=e['name'], flame=e['name'] == 'flame', top=top)
    if decor and dims.max() <= 17 and not flat or e['name'] == 'flame': loose.append((polys, info)); continue
    cutup = pieces(full, not flat, inner)
    size = {c: (volume(q) if not flat else sum(np.linalg.norm(newell(p)) for p, *_ in q)) for c, q in cutup.items()}
    owner = {}
    for c in cutup:                                                                  # crumbs go to the neighbour that holds the rest
        near = [o for o in size if o != c and max(abs(o[i] - c[i]) for i in range(3)) == 1 and size[o] > size[c]]
        owner[c] = max(near, key=size.get) if near and size[c] < (90 if not flat else 24) else c
    for c in owner:
        while owner[owner[c]] != owner[c]: owner[c] = owner[owner[c]]
    for c, qs in cutup.items():
        o = cells[owner[c]]; o['tags'].add(tag)
        for poly, tx, side in qs:
            if tx is None or side is not None and owner.get(side) == owner[c]: continue
            o['quads'].append((poly, tx, info['flame']))
        o['weight'][mat] += size[c] * (1 if not flat else .1)
        if not decor:
            pts = np.array([p[:3] for poly, *_ in qs for p in poly]); a, b = pts.min(0), pts.max(0); lo = np.array(owner[c]) * 16
            a, b = np.clip(a - lo, 0, 16), np.clip(b - lo, 0, 16)
            if (b - a).min() > .3: (o['rungs'] if tag == 'ladder' else o['boxes']).append([*a, *b])
    if door and e['name'] == 'door': doors.append(owner[max(size, key=size.get)])
    if top == 'planning_board':
        for c in set(owner.values()): cells[c]['board'] = True
    if e['name'] in ('crate', 'lookout_seat'):
        home = owner[max(size, key=size.get)]; crates.append(home)
        for c in set(owner.values()): opens.setdefault(c, home)
for polys, info in loose:
    c = np.mean([p[:3] for poly, _ in polys for p in poly], axis=0); cell = tuple(np.maximum(np.floor(c / 16), (-99, 0, -99)).astype(int))
    if info['flame']: cell = (0, 0, 0)                                                 # all flames burn in one place
    elif cell not in cells:
        near = [o for o in cells if max(abs(o[i] - cell[i]) for i in range(3)) <= 1]
        if near: cell = min(near, key=lambda o: np.linalg.norm((np.array(o) + .5) * 16 - c))
    cells[cell]['quads'] += [(poly, tx, info['flame']) for poly, tx in polys]; cells[cell]['weight'][info['mat']] += .1; cells[cell]['tags'].add(info['tag'])

def merge(boxes, whole):
    boxes = [[round(v * 2) / 2 for v in b] for b in boxes]; boxes = [b for b in boxes if all(b[i + 3] - b[i] >= .5 for i in range(3))]
    if whole and boxes: return [[min(b[i] for b in boxes) for i in range(3)] + [max(b[i] for b in boxes) for i in range(3, 6)]]
    vol = lambda b: (b[3] - b[0]) * (b[4] - b[1]) * (b[5] - b[2]); hull = lambda a, b: [min(a[i], b[i]) for i in range(3)] + [max(a[i], b[i]) for i in range(3, 6)]
    while len(boxes) > 1:                                                               # few boxes, but no walls where there is air
        best = min(((vol(hull(a, b)) - vol(a) - vol(b), i, j) for i, a in enumerate(boxes) for j, b in enumerate(boxes) if i < j))
        if best[0] > (60 if len(boxes) <= 4 else 1e9): break
        a, b = boxes[best[1]], boxes[best[2]]; boxes = [q for k, q in enumerate(boxes) if k not in best[1:]] + [hull(a, b)]
    return boxes
def ease(boxes):                                                                        # what a body cannot tell from nothing must not close a gap in the grid
    out = []
    for a, b, c, d, e, f in boxes:
        if (d - a) * (f - c) <= 27 and e - b <= 9 and min(a, c, 16 - d, 16 - f) == 0 and b == 0: continue
        a, c = (13 if v == 12.5 else v for v in (a, c)); d, f = (3 if v == 3.5 else v for v in (d, f))
        out.append([a, b, c, d, e, f])
    return out
used = sorted({tx for c in cells.values() for _, tx, _ in c['quads']}); index = defaultdict(int); layout = []; mesh = {}; quads = 0; crates = list(dict.fromkeys(crates))
for cell in sorted(cells, key=lambda c: (c[1], c[2], c[0])):
    c = cells[cell]
    if cell[1] < 0: raise SystemExit(f'{cell} is under the ground')
    kind = 'crate' if cell in crates else 'fire' if 'fire' in c['tags'] else 'ladder' if 'ladder' in c['tags'] else 'part'
    out = []; lo = np.array(cell) * 16
    for poly, tx, flame in c['quads']:
        poly = [p for i, p in enumerate(poly) if np.linalg.norm(p[:3] - poly[i - 1][:3]) > 1e-4]
        for i in range(1, len(poly) - 1, 2):
            four = [poly[0], poly[i], poly[i + 1], poly[min(i + 2, len(poly) - 1)]]
            out.append([used.index(tx), 2 if flame else 1 if tx.startswith(MARKS) else 0] + [round(float(v), 4) for p in four for v in (*((p[:3] - lo) / 16), p[3], p[4])])
    quads += len(out); part = index[kind]; index[kind] += 1; mesh.setdefault(kind, []).append(out)
    w = c['weight']; heavy = max(w, key=w.get)
    drop = {'stone': 'minecraft:cobblestone', 'cloth': 'minecraft:string', 'plank': 'minecraft:oak_planks', 'log': 'minecraft:oak_log'}.get(heavy, '')
    if heavy == 'door': drop = 'minecraft:oak_door' if cell in doors else ''
    elif w[heavy] < (900 if heavy == 'log' else 250): drop = 'minecraft:stick' if heavy in ('log', 'plank') else ''
    if kind == 'crate': drop = 'minecraft:oak_planks'
    piece = dict(at=list(cell), kind=kind, part=part, boxes=merge(c['rungs'], True) + ease(merge(c['boxes'], False)), material=heavy, drop=drop, marked=any(q[1].startswith(MARKS) for q in c['quads']), board=bool(c.get('board')))
    if cell in opens: piece['opens'] = [int(v) for v in opens[cell]]
    if not piece['boxes']:                                                              # nothing to bump into, but something to point at
        pts = np.array([p[:3] for poly, *_ in c['quads'] for p in poly]) - lo; a, b = np.clip(pts.min(0), 0, 15), np.clip(pts.max(0), 0, 16); piece['outline'] = [round(float(v), 1) for v in (*a, *np.maximum(b, a + 1))]
    layout.append(piece)
doors = [l for l in layout if l['drop'] == 'minecraft:oak_door']
os.makedirs(OUT + '/camp', exist_ok=True); os.makedirs(OUT + '/textures/block/camp', exist_ok=True)
num = lambda v: int(v) if isinstance(v, float) and v == int(v) else v
clean = lambda o: {k: clean(v) for k, v in o.items()} if isinstance(o, dict) else [clean(v) for v in o] if isinstance(o, list) else num(o)
json.dump(clean(dict(counts=index, crates=[[int(v) for v in c] for c in crates], pieces=[{**l, 'at': [int(v) for v in l['at']]} for l in layout])), open(OUT + '/camp/layout.json', 'w'), separators=(',', ':'))
rng = np.random.default_rng(5)
for i, n in enumerate(used):
    im = Image.open(io.BytesIO(base64.b64decode(d['textures'][tname.index(n)]['source'].split(',')[1]))).convert('RGBA'); w, h = im.size
    W, Hh = [(v + 15) // 16 * 16 for v in (w, h)]
    if n == 'torch':                                                                   # the fire: painted frames instead of one still
        frames = 8; strip = np.zeros((32 * frames, 32, 4), np.uint8); phase = rng.random(32) * math.tau
        for k in range(frames):
            for x in range(32):
                tall = 30 * math.exp(-((x - 15.5) / 9.5) ** 2) * (.72 + .28 * math.sin(phase[x // 3] + math.tau * k / frames) * (.6 + .4 * math.cos(phase[x // 5]))) 
                for y in range(int(tall)):
                    q = y / 30 + abs(x - 15.5) / 30 + .06 * math.sin(phase[y] + k); strip[32 * k + 31 - y, x] = (*[(255, 238, 160), (255, 196, 74), (242, 126, 34), (192, 62, 22)][min(3, int(q * 3.6))], 255)
        Image.fromarray(strip).save(f'{OUT}/textures/block/camp/{n}.png'); json.dump({'animation': {'frametime': 3, 'interpolate': False}}, open(f'{OUT}/textures/block/camp/{n}.png.mcmeta', 'w')); continue
    if (W, Hh) != (w, h):
        big = Image.new('RGBA', (W, Hh)); big.paste(im, (0, 0)); im = big
        for part in mesh.values():
            for piece in part:
                for q in piece:
                    if q[0] == i:
                        for k in range(4): q[2 + 5 * k + 3] = round(q[2 + 5 * k + 3] * w / W, 4); q[2 + 5 * k + 4] = round(q[2 + 5 * k + 4] * h / Hh, 4)
    im.save(f'{OUT}/textures/block/camp/{n}.png')
json.dump(clean(dict(textures=used, **mesh)), open(OUT + '/camp/mesh.json', 'w'), separators=(',', ':'))
print(len(layout), 'pieces', dict(index), quads, 'faces', len(used), 'textures;', len(doors), 'doors, crates', crates, '; span', [min(l['at'][i] for l in layout) for i in range(3)], [max(l['at'][i] for l in layout) for i in range(3)])
print('boxes', max(len(l['boxes']) for l in layout), 'without collision', sum(not l['boxes'] for l in layout))
