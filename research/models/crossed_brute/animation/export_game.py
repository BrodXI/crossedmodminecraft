"""Bakes clips for the mod: blender -b ../crossed_brute_animated.blend -P export_game.py
Writes local joint rotations in Minecraft model space (x, y down, z) and reference cube centres for BruteClipsTest."""
import json, os, sys
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, HERE)
import bpy
import brute_rig as br
ROOT = os.path.join(HERE, "../../../..")
CLIPS = {"idle_combat": "Idle_Combat", "run": "Run", "sprint": "Sprint", "swing_right": "Swing_Right", "swing_left": "Swing_Left"}
BONES = ["hips", "spine", "chest", "head", "jaw", "gut", "pack", "vest.R", "vest.L", "arm.R", "forearm.R", "hand.R", "arm.L", "forearm.L", "hand.L",
         "thigh.R", "shin.R", "foot.R", "thigh.L", "shin.L", "foot.L"]
# Small motions the game model leaves out; their cubes are not compared.
SKIP = {"gut", "wrap_tail", "brow.R", "brow.L"}
rig, scene = bpy.data.objects["Brute_Rig"], bpy.context.scene
game = lambda v: (v[0], 24 - v[2], v[1])
num = lambda x: round(x, 4) + 0.0
cubes = [(e["name"], br.owner(e["name"]), sum(br.corners(e, ch).values(), br.Vector()) / 8) for e, ch in br.cubes()[1]]
parents = [BONES.index(br.BONES[b][0]) if br.BONES[b][0] in BONES else -1 for b in BONES]
out = {"bones": BONES, "parents": parents, "joints": [[num(c) for c in game(br.V(br.BONES[b][1]))] for b in BONES], "clips": {}}
ref = {"rest": [[num(c) for c in game(br.V(p))] for _, _, p in cubes], "poses": []}
rest = {b.name: b.matrix_local for b in rig.data.bones}
for key, name in CLIPS.items():
    a = bpy.data.actions["Brute_" + name]
    rig.animation_data.action = a; rig.animation_data.action_slot = a.slots[0]
    L, loop = int(a.frame_end), bool(a["loop"])
    rot, hips = [], []
    for f in range(L + (0 if loop else 1)):
        scene.frame_set(f)
        M = {b.name: b.matrix @ rest[b.name].inverted() for b in rig.pose.bones}
        for b, p in zip(BONES, parents):
            q = M[b].to_quaternion() if p < 0 else (M[BONES[p]].to_3x3().inverted() @ M[b].to_3x3()).to_quaternion()
            rot += [num(q.x), num(-q.z), num(q.y), num(q.w)]
        h = br.V(br.BONES["hips"][1]) * br.U
        d = (M["hips"] @ h - h) / br.U
        hips += [num(d.x), num(-d.z), num(d.y)]
        if f in (0, L // 3, L // 2, L - 1):
            ref["poses"].append({"clip": key, "frame": f, "centres": [[num(c) for c in game(M[o] @ (br.V(p) * br.U) / br.U)] for _, o, p in cubes if o not in SKIP]})
    out["clips"][key] = {"loop": loop, "hit": int(list(a["impact_frames"])[0]) if len(a["impact_frames"]) else -1,
                         "stride": num(a["speed_blocks_per_second"][1] * L / 30), "rotations": rot, "hips": hips}
def write(path, data):
    path = os.path.join(ROOT, path); os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf8", newline="\n") as f: f.write(json.dumps(data, separators=(",", ":")) + "\n")
    print("BAKED", os.path.basename(path), os.path.getsize(path))
write("src/main/resources/assets/crossed_nomad/brute_clips.json", out)
write("src/test/resources/brute_clip_reference.json", ref)
