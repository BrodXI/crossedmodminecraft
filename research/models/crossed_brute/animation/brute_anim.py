"""Pose-to-pose authoring for the Brute: layered timing, planted feet, spring secondary motion and audits.

A pose is a dict of controls. Rotations are degrees (pitch, yaw, roll[, twist]) about world axes:
pitch + leans a torso forward / swings a limb back, yaw + turns left, roll + tips the top left.
Offsets are pixels (left, forward, up). Feet are (outward, forward, up, pitch, yaw) from neutral;
foot pitch + stands on the toes, - on the heel.
"""
import math
import bpy
import numpy as np
from bpy_extras import anim_utils
from mathutils import Matrix, Vector
import brute_rig as br

U = br.U
ROT = {"hr": "hips", "sp": "spine", "ch": "chest", "hd": "head", "aR": "arm.R", "fR": "forearm.R", "hR": "hand.R",
       "aL": "arm.L", "fL": "forearm.L", "hL": "hand.L"}
# Force travels feet, hips, torso, shoulder, elbow, weapon; the free arm and head trail.
LAG = {"hl": 0, "hr": 0, "sp": 1, "ch": 1, "hd": 2, "aR": 2, "fR": 2, "hR": 3, "aL": 3, "fL": 4, "hL": 4, "jaw": 1, "br": 0}
HIT_LAG = 2
ZERO = {**{k: (0, 0, 0) for k in ROT}, "hl": (0, 0, 0), "jaw": 0, "br": 0, "FR": (0, 0, 0, 0, 0), "FL": (0, 0, 0, 0, 0)}

def P(base=None, **kw):
    return {**(base or ZERO), **kw}

def mix(a, b, t):
    def m(x, y):
        return x + (y - x) * t if not isinstance(x, tuple) else tuple(p + (q - p) * t for p, q in zip(x + (0,) * (len(y) - len(x)), y + (0,) * (len(x) - len(y))))
    return {k: m(a[k], b[k]) for k in a}

def mat(r):
    p, y, l, t = (math.radians(a) for a in (tuple(r) + (0,) * (4 - len(r))))
    return Matrix.Rotation(y, 3, "Z") @ Matrix.Rotation(p, 3, "X") @ Matrix.Rotation(l, 3, "Y") @ Matrix.Rotation(t, 3, "Z")

class Animator:
    def __init__(self, rig, obj):
        self.rig, self.obj = rig, obj
        self.rest = {b.name: b.matrix_local.to_3x3() for b in rig.data.bones}
        self.meta = {}
        _, cs = br.cubes()
        self.boxes = []
        for e, chain in cs:
            pts = br.corners(e, chain)
            self.boxes.append((e["name"], br.owner(e["name"]), np.array([br.V(pts[i]) for i in range(8)])))

    # ---- keying -------------------------------------------------------------------------------------------
    def _bone_rot(self, bone, m):
        b = self.rest[bone]
        return (b.inverted() @ m @ b).to_quaternion()

    def _bone_loc(self, bone, v):
        return self.rest[bone].inverted() @ (Vector((v[0], -v[1], v[2])) * U)

    def _curves(self, bag, bone, prop, rows, interp=None):
        """rows: [(frame, values)]"""
        n = len(rows[0][1])
        for i in range(n):
            fc = bag.fcurves.new(f'pose.bones["{bone}"].{prop}', index=i, group_name=bone)
            fc.keyframe_points.add(len(rows))
            for kp, (f, v) in zip(fc.keyframe_points, rows):
                kp.co = (f, v[i])
                kp.interpolation = "BEZIER"
                kp.handle_left_type = kp.handle_right_type = "AUTO_CLAMPED"
                if interp and interp.get(f):
                    kp.interpolation, kp.easing = interp[f], "EASE_IN"
            fc.update()

    def _quats(self, rows):
        out, last = [], None
        for f, q in rows:
            q = q.copy()
            if last is not None and q.dot(last) < 0:
                q.negate()
            last = q
            out.append((f, tuple(q)))
        return out

    def _foot(self, side, p):
        """Ankle position and rotation for a foot rolling over its toe or heel."""
        out, fwd, up, pitch, yaw = p
        s = -1 if side == "R" else 1
        r = Matrix.Rotation(math.radians(yaw), 3, "Z") @ Matrix.Rotation(math.radians(pitch), 3, "X")
        pivot = Vector((0, -5.2, -2.3)) if pitch > 0 else Vector((0, 2.9, -2.3))
        flat = Matrix.Rotation(math.radians(yaw), 3, "Z") @ pivot
        move = flat - r @ pivot
        return (s * out + move.x, fwd - move.y, up + move.z), r

    def act(self, name, length, keys, loop=False, hits=(), speed=(0, 0), feet=None, ease=(), lag=None, marks=None,
            note="", ground_ok=False, secondary=True, root=None, track=None):
        """keys: {frame: pose}. ease: frames whose outgoing segment accelerates. hits: impact key frames.
        root: f -> (left px, forward px, yaw deg), the travel the game is expected to supply; feet are then keyed in
        world space (from keys, or track={side: [(frame, foot)]}) and converted, so planted feet stay planted."""
        lagd = LAG if lag is None else {k: round(v * lag) for k, v in LAG.items()}
        rig = self.rig
        action = bpy.data.actions.new("Brute_" + name)
        action.use_fake_user = True
        rig.animation_data_create()
        rig.animation_data.action = action
        slot = action.slots.new("OBJECT", rig.name)
        rig.animation_data.action_slot = slot
        bag = anim_utils.action_ensure_channelbag_for_slot(action, slot)
        frames = sorted(keys)
        def rows(ctrl, fn):
            d = lagd.get(ctrl, 0)
            out, ez = [], {}
            if loop:
                for c in (-1, 0, 1):
                    for f in frames:
                        if f < length:
                            out.append((f + d + c * length, fn(keys[f])))
                pad = max(2, length // 4) + max(b - a for a, b in zip(frames, frames[1:] + [length]))
                out = [r for r in out if -pad <= r[0] <= length + pad]
            else:
                prev = None
                for f in frames:
                    g = f if f in (frames[0], frames[-1]) else min(f + d, length - 1)
                    if prev is not None and g <= prev:
                        continue
                    prev = g
                    out.append((g, fn(keys[f])))
                    if f in ease:
                        ez[g] = "QUAD"
            return out, ez
        for ctrl, bone in ROT.items():
            if ctrl == "hd":
                # The head pose is absolute, so he keeps looking where he means to while the torso turns.
                fn = lambda p: self._bone_rot("head", (mat(p["hr"]) @ mat(p["sp"]) @ mat(p["ch"])).inverted() @ mat(p["hd"]))
            else:
                fn = lambda p, c=ctrl, b=bone: self._bone_rot(b, mat(p[c]))
            r, ez = rows(ctrl, fn)
            self._curves(bag, bone, "rotation_quaternion", self._quats(r), ez)
        r, ez = rows("hl", lambda p: tuple(self._bone_loc("hips", p["hl"])))
        self._curves(bag, "hips", "location", r, ez)
        r, ez = rows("jaw", lambda p: self._bone_rot("jaw", mat((p["jaw"], 0, 0))))
        self._curves(bag, "jaw", "rotation_quaternion", self._quats(r), ez)
        for n, s in (("R", -1), ("L", 1)):
            r, ez = rows("br", lambda p: self._bone_rot(f"brow.{n}", mat((0, 0, s * p["br"] * 6))))
            self._curves(bag, f"brow.{n}", "rotation_quaternion", self._quats(r), ez)
            r, ez = rows("br", lambda p: tuple(self._bone_loc(f"brow.{n}", (0, 0, max(-0.5, p["br"] * 0.5)))))
            self._curves(bag, f"brow.{n}", "location", r, ez)
        for n in "RL":
            path = self._foot_track(n, length, keys, frames, loop, feet, root, track)
            self._curves(bag, f"ik_foot.{n}", "location", [(f, tuple(self._bone_loc(f"ik_foot.{n}", self._foot(n, p)[0]))) for f, p in path])
            self._curves(bag, f"ik_foot.{n}", "rotation_quaternion", self._quats([(f, self._bone_rot(f"ik_foot.{n}", self._foot(n, p)[1])) for f, p in path]))
        action.use_frame_range, action.frame_start, action.frame_end, action.use_cyclic = True, 0, length, loop
        for h in hits:
            action.pose_markers.new("HIT").frame = h + HIT_LAG
        for f, label in (marks or {}).items():
            action.pose_markers.new(label).frame = f
        action["impact_frames"] = [h + HIT_LAG for h in hits]
        action["impact_seconds"] = [round((h + HIT_LAG) / 30, 4) for h in hits]
        action["loop"] = loop
        action["fps"] = 30
        action["in_place"] = True
        action["speed_blocks_per_second"] = [round(speed[0] / 16, 3), round(speed[1] / 16, 3)]
        action["note"] = note
        if root:
            action["root_travel_blocks"] = [round(v / 16, 4) for f in range(length + 1) for v in root(f)[:2]]
            action["root_yaw_degrees"] = [round(root(f)[2], 2) for f in range(length + 1)]
        self.meta[action.name] = dict(length=length, loop=loop, hits=[h + HIT_LAG for h in hits], speed=speed, ground_ok=ground_ok, root=root, note=note)
        if secondary:
            self._secondary(action, bag, length, loop)
        return action

    def _foot_track(self, n, length, keys, frames, loop, feet, root, track):
        if feet:
            if not loop:
                return [(f, feet(n, f / length)) for f in range(length + 1)]
            return [(f, feet(n, (f % length) / length)) for f in range(-2, length + 3)]
        keyed = dict(track[n]) if track else {f: keys[f]["F" + n] for f in frames}
        frames = sorted(keyed)
        out = [(frames[0], keyed[frames[0]])]
        for a, b in zip(frames, frames[1:]):
            pa, pb = keyed[a], keyed[b]
            if pa != pb:
                dist = math.hypot(pb[0] - pa[0], pb[1] - pa[1])
                hop = 0 if dist < 0.3 or pa[2] or pb[2] else 0.8 + 0.22 * dist
                for f in range(a + 1, b):
                    t = (f - a) / (b - a)
                    e = t * t * (3 - 2 * t)
                    p = [x + (y - x) * e for x, y in zip(pa, pb)]
                    p[2] += hop * math.sin(math.pi * t)
                    out.append((f, tuple(p)))
            out.append((b, pb))
        if root:
            held, dense = dict(out), []
            for f in range(length + 1):
                p = held.get(f) or p
                dense.append((f, self._to_entity(n, p, root(f))))
            return dense
        return out

    @staticmethod
    def _to_entity(n, p, r):
        s, a = (-1 if n == "R" else 1), math.radians(-r[2])
        x, y = s * (3.4 + p[0]) - r[0], -p[1] + r[1]
        x, y = x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)
        return (s * x - 3.4, -y, p[2], p[3], p[4] - r[2])

    # ---- secondary motion -----------------------------------------------------------------------------------
    def _secondary(self, action, bag, length, loop):
        """Damped springs driven by the finished body motion. Loops run warm-up cycles so the seam matches."""
        scene, pb = bpy.context.scene, self.rig.pose.bones
        pose = []
        for f in range(length + 1):
            scene.frame_set(f)
            pose.append({b: pb[b].matrix.copy() for b in ("spine", "chest", "forearm.R")})
        pts = {"gut": ("spine", (0, 13, -5)), "vest": ("chest", (0, 13, -6)), "pack": ("chest", (0, 14, 6)), "tail": ("forearm.R", (12.4, 10, 1.7))}
        order = list(range(length)) * 3 if loop else [0] * 4 + list(range(length + 1))
        res = {k: [] for k in pts}
        for key, (bone, point) in pts.items():
            inv = self.rig.data.bones[bone].matrix_local.inverted()
            local = inv @ (br.V(point) * U)
            world = [m[bone] @ local for m in pose]
            stiff, damp = {"gut": (420, 13), "vest": (210, 9), "pack": (380, 15), "tail": (160, 7)}[key]
            x, v = Vector(), Vector()
            for i, f in enumerate(order):
                a, c, d = world[order[i - 1]] if i else world[f], world[f], world[order[i + 1]] if i + 1 < len(order) else world[f]
                acc = (d - 2 * c + a) * 900 / U
                acc = pose[f][bone].to_3x3().inverted() @ acc
                acc = self.rest[bone] @ acc
                if acc.length > 900:
                    acc *= 900 / acc.length
                for _ in range(4):
                    v += (-acc * 0.55 - x * stiff - v * damp) / 120
                    x += v / 120
                res[key].append((f, x.copy()))
        def key(bone, prop, fn, src, every=2):
            seq = res[src]
            if loop:
                cyc = [r[1] for r in seq[length:2 * length]]
                fs = list(range(0, length, every))
                rows = [(f + c * length, fn(cyc[f])) for c in (-1, 0, 1) for f in fs if -4 <= f + c * length <= length + 4]
            else:
                cyc = [r[1] for r in seq[4:]]
                fs = sorted(set(list(range(0, length, every)) + [length]))
                fade = lambda f: min(1, f / 4, (length - f) / 4)
                rows = [(f, fn(cyc[f] * fade(f))) for f in fs]
            if prop == "rotation_quaternion":
                rows = self._quats(rows)
            self._curves(bag, bone, prop, rows)
        clamp = lambda a, lo, hi: max(lo, min(hi, a))
        key("gut", "location", lambda x: tuple(self._bone_loc("gut", (clamp(x.x * .5, -.4, .4), clamp(-x.y * .5, -.35, .6), clamp(x.z * .8, -.8, .7)))), "gut")
        key("gut", "rotation_quaternion", lambda x: self._bone_rot("gut", mat((clamp(x.z * 3, -5, 5), 0, clamp(-x.x * 3, -4, 4)))), "gut")
        for n in "RL":
            s = 1 if n == "L" else -1
            key(f"vest.{n}", "rotation_quaternion", lambda x: self._bone_rot(f"vest.{n}", mat((clamp(x.y * 6 - abs(x.z) * 3, -26, 0), 0, clamp(-x.x * 4, -7 if n == "L" else 0, 0 if n == "L" else 7)))), "vest")
        key("pack", "rotation_quaternion", lambda x: self._bone_rot("pack", mat((clamp(x.y * 5 + abs(x.z) * 2, 0, 12), 0, clamp(-x.x * 3, -5, 5)))), "pack")
        key("wrap_tail", "rotation_quaternion", lambda x: self._bone_rot("wrap_tail", mat((clamp(x.y * 9, -50, 50), 0, clamp(-x.x * 9, -5, 50)))), "tail")

    # ---- audits ---------------------------------------------------------------------------------------------
    def play(self, action):
        self.rig.animation_data.action = action
        self.rig.animation_data.action_slot = action.slots[0]

    def audit(self, action):
        m, scene, pb = self.meta[action.name], bpy.context.scene, self.rig.pose.bones
        self.play(action)
        rest_inv = {b.name: b.matrix_local.inverted() for b in self.rig.data.bones}
        tip = np.array(br.V((9.6, 7, -14)))
        issues, tips, first = [], [], None
        worst = {}
        L, vx, vy = m["length"], m["speed"][0] / 30, m["speed"][1] / 30
        prev = {}
        for f in range(L + 1):
            scene.frame_set(f)
            M = {b: np.array(pb[b].matrix @ rest_inv[b]) for b in rest_inv}
            tr = lambda b, p: (np.c_[p * U, np.ones(len(p))] @ M[b].T)[:, :3] / U
            state = np.concatenate([M[b][:3].ravel() for b in sorted(M) if not b.startswith("pole")])
            if f == 0:
                first = state
            tips.append(tr("club", tip[None])[0])
            W = [(n, b, tr(b, c)) for n, b, c in self.boxes]
            low = min((w[2][:, 2].min(), w[0]) for w in W)
            if low[0] < -0.35 and not (m["ground_ok"] and low[0] > -1.2):
                worst["floor"] = min(worst.get("floor", (0,)), (round(low[0], 2), low[1], f))
            for n in "RL":
                gap = (pb[f"shin.{n}"].tail - pb[f"ik_foot.{n}"].head).length / U
                if gap > 0.35:
                    worst["reach " + n] = max(worst.get("reach " + n, (0,)), (round(gap, 2), f))
                sole = next(w[2] for w in W if w[0] == f"boot_sole_{'right' if n == 'R' else 'left'}")
                l, fw, yw = m["root"](f) if m["root"] else (vx * f, vy * f, 0)
                cy, sy = math.cos(math.radians(yw)), math.sin(math.radians(yw))
                sole = np.c_[sole[:, 0] * cy - sole[:, 1] * sy + l, sole[:, 0] * sy + sole[:, 1] * cy - fw, sole[:, 2]]
                # slide of whichever sole corners stay on the floor for both frames
                if n in prev:
                    on = (sole[:, 2] < 0.12) & (prev[n][:, 2] < 0.12)
                    if on.any():
                        d = sole[on] - prev[n][on]
                        s = float(np.min(np.hypot(d[:, 0], d[:, 1])))
                        if s > 0.45:
                            worst["slide " + n] = max(worst.get("slide " + n, (0,)), (round(s, 2), f))
                prev[n] = sole
            hit = self._clip(W)
            if hit and hit[0] > 0.9:
                worst["clip " + hit[3]] = max(worst.get("clip " + hit[3], (0,)), (round(hit[0], 2), hit[1], hit[2], f))
        if m["loop"]:
            seam = float(np.abs(state - first).max())
            if seam > 0.004:
                worst["seam"] = round(seam, 4)
        sp = [float(np.linalg.norm(b - a)) for a, b in zip(tips, tips[1:])]
        peak = int(np.argmax(sp)) + 1
        return worst, peak, max(sp)

    GROUPS = {"club": (("club",), ("head", "jaw", "spine", "gut", "chest", "vest.R", "vest.L", "pack", "thigh.R", "thigh.L", "shin.R", "shin.L", "foot.R", "foot.L", "arm.L", "forearm.L", "hand.L")),
              "armR": (("forearm.R", "hand.R"), ("head", "jaw", "spine", "gut", "chest", "vest.R", "vest.L", "thigh.R", "forearm.L", "hand.L")),
              "armL": (("forearm.L", "hand.L"), ("head", "jaw", "spine", "gut", "chest", "vest.R", "vest.L", "thigh.L")),
              "legs": (("foot.R", "shin.R"), ("foot.L", "shin.L"))}

    def _clip(self, W):
        best = None
        by = {}
        for w in W:
            by.setdefault(w[1], []).append(w)
        for g, (aa, bb) in self.GROUPS.items():
            A = [w for b in aa for w in by.get(b, ()) if "nail" not in w[0]]
            B = [w for b in bb for w in by.get(b, ()) if "button" not in w[0]]
            Ac, Bc = np.array([w[2] for w in A]), np.array([w[2] for w in B])
            near = np.all((Ac.min(1)[:, None] < Bc.max(1)[None]) & (Bc.min(1)[None] < Ac.max(1)[:, None]), axis=2)
            for i, j in zip(*np.nonzero(near)):
                p, q = Ac[i], Bc[j]
                ax = [(c[k] - c[0]) for c in (p, q) for k in (1, 2, 4)]
                ax = [a / np.linalg.norm(a) for a in ax]
                ax += [c / np.linalg.norm(c) for c in (np.cross(a, b) for a in ax[:3] for b in ax[3:]) if np.linalg.norm(c) > 1e-3]
                ax = np.array(ax)
                pp, qq = p @ ax.T, q @ ax.T
                depth = np.minimum(pp.max(0) - qq.min(0), qq.max(0) - pp.min(0)).min()
                if depth > 0 and (best is None or depth > best[0]):
                    best = (float(depth), A[i][0], B[j][0], g)
        return best
