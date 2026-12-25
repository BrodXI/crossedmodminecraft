"""Extreme joint poses for the second look: python3 poses.py <out dir>"""
import math, sys
from PIL import Image
from people import PEOPLE
from people_core import render, _rot
import numpy as np


def hips(pitch, yaw=0, roll=0, **rest):
    """Bends the torso at the hips instead of at the neck, as the game does."""
    R = _rot((pitch, yaw, roll)); neck = np.array([0, 12, 0]) + R @ [0, -12, 0]
    out = dict(rest); out["body"] = (pitch, yaw, roll); out["body_at"] = tuple(neck); out["head_at"] = tuple(neck)
    for s, x in (("right", -5), ("left", 5)):
        out[s + "_arm_at"] = tuple(neck + R @ [x, 2, 0] - np.array([x, 2, 0]))
    return out


# Feet flat where a leg stands, pointed where it trails.
POSES = {
    "sprint": hips(.45, .35, head=(-.1, 0, 0), right_arm=(-1.2, 0, .1), right_forearm=(-1.6, 0, 0), left_arm=(1.2, 0, -.15), left_forearm=(-1.5, 0, 0),
                   right_leg=(.9, 0, 0), right_shin=(1.4, 0, 0), left_leg=(-1.3, 0, 0), left_shin=(.9, 0, 0)),
    "overhead": hips(-.25, -.4, head=(.1, .3, 0), right_arm=(-2.9, 0, .2), right_forearm=(-1.0, 0, 0), left_arm=(-1.2, .3, 0), left_forearm=(-1.2, 0, 0),
                     right_leg=(.4, 0, .05), right_shin=(.3, 0, 0), left_leg=(-.5, 0, -.05), left_shin=(.3, 0, 0)),
    "crouch": hips(.8, 0, head=(-.5, .7, .2), right_arm=(-.9, -.4, .3), right_forearm=(-1.9, 0, 0), left_arm=(-.4, .5, -.5), left_forearm=(-.4, 0, 0),
                   right_leg=(-1.5, 0, .2), right_shin=(2.2, 0, 0), left_leg=(-1.0, 0, -.2), left_shin=(1.9, 0, 0)),
    "thrown_back": hips(-.6, .2, .2, head=(-.7, -.5, .3), right_arm=(.4, 0, 1.4), right_forearm=(-.5, 0, 0), left_arm=(.2, 0, -1.6), left_forearm=(-2.2, 0, 0),
                        right_leg=(-.4, 0, .3), right_shin=(1, 0, 0), left_leg=(.5, 0, -.3), left_shin=(.6, 0, 0)),
}

if __name__ == "__main__":
    for make in PEOPLE:
        p = make(); p.texture(); w, h = 270, 330
        img = Image.new("RGB", (w * 6, h * len(POSES)))
        for r, pose in enumerate(POSES.values()):
            for i, (yaw, pitch) in enumerate(((25, 5), (90, 5), (155, 8), (270, 5), (20, 55), (200, -40))):
                img.paste(render(p, yaw, pitch, 9, (w, h), pose=pose), (w * i, h * r))
        img.save(f"{sys.argv[1]}/pose_{p.name}.png")
