"""Gait generators and pose helpers."""
import math
import numpy as np
from mathutils import Vector
import brute_rig as br
from brute_anim import P, mat
from poses import *

T = 2 * math.pi
def smooth(a, b, x):
    t = max(0, min(1, (x - a) / (b - a)))
    return t * t * (3 - 2 * t)

def gait(S, D, lift, out=(1, 1), heel=14, toe=38, kick=22, dir=(0, 1), yaw=(-10, 6), off=0.5, base=0):
    """Foot path for one cycle: exact constant speed on the ground, fast swing with ground-matched ends."""
    def f(n, ph):
        p = (ph + (0 if n == "L" else off)) % 1
        if p < D:
            t = p / D
            d, up = S / 2 - S * t, 0
            pitch = -heel * (1 - smooth(0, .22, t)) + toe * smooth(.6, 1, t)
        else:
            t = (p - D) / (1 - D)
            m = -S / D * (1 - D) * .55
            d = (2*t**3 - 3*t*t + 1) * -S/2 + (t**3 - 2*t*t + t) * m + (-2*t**3 + 3*t*t) * S/2 + (t**3 - t*t) * m
            up = lift * math.sin(math.pi * t ** .85) ** 1.15
            pitch = toe + kick * math.sin(math.pi * min(1, t / .55)) if t < .275 else (toe + kick) + (-heel - toe - kick) * smooth(.275, .95, t)
        s = 1 if n == "L" else -1
        return (out[0 if n == "R" else 1] + s * d * dir[0], base + d * dir[1], up, pitch, yaw[0 if n == "R" else 1])
    return f

def speed(S, D, L, dir=(0, 1)):
    v = S / (D * L / 30)
    return (v * dir[0], v * dir[1])

def cycle(L, fn, n=8):
    return {round(i * L / n): fn(round(i * L / n) / L) for i in range(n + 1)}

def fk(pose):
    """Rest axes are world aligned, so forward kinematics is plain matrix products. Returns bone -> (R, origin) in px."""
    M = {}
    R = {b: mat(pose[c]) for c, b in (("hr", "hips"), ("sp", "spine"), ("ch", "chest"), ("aR", "arm.R"), ("fR", "forearm.R"), ("hR", "hand.R"))}
    r, o, prev = None, None, None
    for b in ("hips", "spine", "chest", "arm.R", "forearm.R", "hand.R", "club"):
        h = br.V(br.BONES[b][1])
        if prev is None:
            l = pose["hl"]
            r, o = R[b], h + Vector((l[0], -l[1], l[2]))
        else:
            o = o + r @ (h - prev)
            r = r @ R[b] if b in R else r
        prev = h
        M[b] = (r, o)
    return M

CLUB = None
def club_low(pose):
    global CLUB
    if CLUB is None:
        CLUB = [br.V(p) for e, ch in br.cubes()[1] if e["name"].startswith("club") and "nail" not in e["name"] for p in br.corners(e, ch).values()]
    r, o = fk(pose)["club"]
    h = br.V(br.BONES["club"][1])
    return min((o + r @ (c - h)).z for c in CLUB)

def grounded(pose, z=0.0, key="aR"):
    """Swing the arm until the club just meets the floor."""
    lo, hi = -130, 20
    for _ in range(24):
        mid = (lo + hi) / 2
        if club_low(P(pose, **{key: (mid,) + tuple(pose[key][1:])})) > z: lo = mid
        else: hi = mid
    return P(pose, **{key: ((lo + hi) / 2,) + tuple(pose[key][1:])})

# ---- whole-body kinematics for poses that lie on the ground -------------------------------------------------
CTRL = {b: c for c, b in {"hr": "hips", "sp": "spine", "ch": "chest", "aR": "arm.R", "fR": "forearm.R", "hR": "hand.R", "aL": "arm.L", "fL": "forearm.L", "hL": "hand.L"}.items()}
PTS = {}
def body_low(pose, bones):
    """Lowest point in px over the cubes of these bones."""
    if not PTS:
        for e, ch in br.cubes()[1]:
            if "nail" not in e["name"]:
                PTS.setdefault(br.owner(e["name"]), []).extend(br.V(p) for p in br.corners(e, ch).values())
    memo = {}
    def m(b):
        if b in memo: return memo[b]
        h, par = br.V(br.BONES[b][1]), br.BONES[b][0]
        if b == "hips":
            l = pose["hl"]; memo[b] = (mat(pose["hr"]), h + Vector((l[0], -l[1], l[2])))
        else:
            r, o = m(par); o = o + r @ (h - br.V(br.BONES[par][1]))
            memo[b] = (mat(pose["hd"]) if b == "head" else r @ mat(pose[CTRL[b]]) if b in CTRL else r, o)
        return memo[b]
    return min((m(b)[1] + m(b)[0] @ (p - br.V(br.BONES[b][1]))).z for b in bones for p in PTS[b])

TRUNK = ("hips", "spine", "chest", "gut", "pack", "head", "vest.R", "vest.L")
def lie(pose, z=0.0, arms="RL"):
    """Rest the trunk on the floor, then turn each arm the least it takes to lie on the floor too."""
    l = pose["hl"]
    pose = P(pose, hl=(l[0], l[1], l[2] + z - body_low(pose, TRUNK)))
    return limp(pose, arms)

def limp(pose, arms="RL"):
    for n in arms:
        chain = (f"arm.{n}", f"forearm.{n}", f"hand.{n}") + (("club",) if n == "R" else ())
        a = pose["a" + n]
        opts = []
        for d in range(-120, 121, 4):
            for h in (range(-60, 61, 20) if n == "R" else (0,)):
                q = P(pose, **{"a" + n: (a[0] + d,) + tuple(a[1:]), "h" + n: (pose["h" + n][0] + h,) + tuple(pose["h" + n][1:])})
                low = body_low(q, chain)
                opts.append((abs(d) + .5 * abs(h) + (300 * -low if low < -.1 else 12 * low), d, h, q))
        pose = min(opts, key=lambda o: o[:3])[3]
    return pose
