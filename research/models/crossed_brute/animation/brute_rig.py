"""Builds the Brute in Blender from crossed_brute.bbmodel: one rigidly weighted mesh plus a control rig.

Units: 1 model pixel = 1/16 m, so one Minecraft block is one metre. He faces -Y; his right is -X.
Every bone's rest axes line up with the world axes, so rotations follow Minecraft's signs:
positive pitch leans a torso forward and swings a hanging limb back.
"""
import base64, json, math, os, re
import bpy
from mathutils import Matrix, Vector

U = 1 / 16
HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "..", "crossed_brute.bbmodel")

def V(p):
    """Blockbench point (px) to Blender point (px)."""
    return Vector((-p[0], p[2], p[1]))

# name: (parent, head, tail) in Blockbench px. Joints turn about the same heights as the game model's;
# arm and leg joints sit further out, inside the limb they turn, because these limbs also swing sideways.
BONES = {
    "root": (None, (0, 0, 0), (0, 0, 6)),
    "hips": ("root", (0, 11, 0), (0, 14, 0)),
    "spine": ("hips", (0, 12, 0), (0, 17, 0)),
    "chest": ("spine", (0, 17.5, 0), (0, 23, 0)),
    "head": ("chest", (0, 24, 0), (0, 33, 0)),
    "jaw": ("head", (0, 26.6, 1), (0, 24, -4)),
    "gut": ("spine", (0, 15, -3), (0, 12, -3)),
    "pack": ("chest", (0, 22, 3.4), (0, 14, 3.4)),
}
for s, n in ((1, "R"), (-1, "L")):
    BONES.update({
        f"brow.{n}": ("head", (2.2 * s, 31.5, -4.5), (2.2 * s, 33, -4.5)),
        f"vest.{n}": ("chest", (5.2 * s, 18, -5.6), (5.2 * s, 11, -5.6)),
        f"arm.{n}": ("chest", (7.2 * s, 22, 0), (9.6 * s, 15.3, 0)),
        f"forearm.{n}": (f"arm.{n}", (9.6 * s, 15.3, 0), (9.6 * s, 10.4, 0)),
        f"hand.{n}": (f"forearm.{n}", (9.6 * s, 10.4, 0), (9.6 * s, 7, 0)),
        f"thigh.{n}": ("hips", (3.4 * s, 12, 0), (3.4 * s, 5.8, -0.2)),
        f"shin.{n}": (f"thigh.{n}", (3.4 * s, 5.8, -0.2), (3.4 * s, 2.2, 0)),
        f"foot.{n}": (f"shin.{n}", (3.4 * s, 2.2, 0), (3.4 * s, 2.2, -4)),
        f"ik_foot.{n}": ("root", (3.4 * s, 2.2, 0), (3.4 * s, 2.2, -5)),
        f"pole.{n}": (f"ik_foot.{n}", (3.4 * s, 6, -20), (3.4 * s, 8, -20)),
    })
BONES["club"] = ("hand.R", (9.6, 8.4, 0), (9.6, 8.4, -14))
BONES["wrap_tail"] = ("forearm.R", (12.4, 12.4, 1.7), (12.4, 9.6, 1.7))
CONTROL_ONLY = re.compile(r"root|ik_foot|pole")

# Which bone owns which cube. First match wins; {S} becomes the cube's side.
OWNER = [(re.compile(a), b) for a, b in [
    (r"^club", "club"), (r"^wrap_tail", "wrap_tail"), (r"^wrap", "forearm.R"),
    (r"^(jaw|chin|tooth_low|tongue)", "jaw"), (r"^brow", "brow.{S}"),
    (r"^(neck|skull|face|cheek|jowl|crown|nose|ear|tooth_up)", "head"),
    (r"^gut", "gut"), (r"^belly", "spine"), (r"^pants_waist", "hips"),
    (r"^(vest_front_lower|vest_flank|vest_pocket|vest_flap|button[34])", "vest.{S}"),
    (r"^(pack|roll_band)", "pack"),
    (r"^(shoulder_skin|bicep|elbow)", "arm.{S}"), (r"^forearm", "forearm.{S}"),
    (r"^(hand|thumb|finger)", "hand.{S}"),
    (r"^(thigh|knee)", "thigh.{S}"), (r"^shin", "shin.{S}"), (r"^(boot|cuff)", "foot.{S}"),
    (r"^(chest|pec|trap|vest|strap|button)", "chest"),
]]

def owner(name):
    side = "R" if name.endswith("_right") or "_right_" in name else "L"
    for rx, bone in OWNER:
        if rx.match(name):
            return bone.replace("{S}", side)
    raise KeyError(name)

def euler(rot):
    x, y, z = (math.radians(a) for a in rot)
    return Matrix.Rotation(z, 3, "Z") @ Matrix.Rotation(y, 3, "Y") @ Matrix.Rotation(x, 3, "X")

def cubes():
    data = json.load(open(SRC, encoding="utf8"))
    elements = {e["uuid"]: e for e in data["elements"]}
    groups = {g["uuid"]: g for g in data.get("groups", [])}
    out = []
    def walk(nodes, chain):
        for n in nodes:
            if isinstance(n, str):
                out.append((elements[n], chain))
            else:
                g = {**n, **groups.get(n["uuid"], {})}
                rot = g.get("rotation") or [0, 0, 0]
                walk(n["children"], chain + [(Vector(g["origin"]), euler(rot))] if any(rot) else chain)
    walk(data["outliner"], [])
    return data, out

def corners(e, chain):
    """8 corners in Blockbench px, indexed [x][y][z]."""
    f = e.get("inflate", 0) or 0
    a, b = [v - f for v in e["from"]], [v + f for v in e["to"]]
    rot, org = euler(e.get("rotation") or [0, 0, 0]), Vector(e.get("origin") or [0, 0, 0])
    pts = {}
    for i in range(8):
        p = Vector((b[0] if i & 1 else a[0], b[1] if i & 2 else a[1], b[2] if i & 4 else a[2]))
        p = rot @ (p - org) + org
        for o, r in reversed(chain):
            p = r @ (p - o) + o
        pts[i] = p
    return pts

# corner bit 1 = +x, 2 = +y, 4 = +z; order TL, TR, BR, BL seen from outside
FACES = {"north": (3, 2, 0, 1), "south": (6, 7, 5, 4), "east": (7, 3, 1, 5), "west": (2, 6, 4, 0), "up": (2, 3, 7, 6), "down": (4, 5, 1, 0)}

def build():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.fps = 30
    data, cs = cubes()
    W, H = data["resolution"]["width"], data["resolution"]["height"]
    arm = bpy.data.armatures.new("Brute_Rig")
    rig = bpy.data.objects.new("Brute_Rig", arm)
    scene.collection.objects.link(rig)
    bpy.context.view_layer.objects.active = rig
    bpy.ops.object.mode_set(mode="EDIT")
    for name, (parent, head, tail) in BONES.items():
        b = arm.edit_bones.new(name)
        b.head, b.tail = V(head) * U, V(tail) * U
        if name == "root":
            b.tail = b.head + Vector((0, -0.4, 0))
        x = Vector((1, 0, 0))
        b.align_roll(x.cross((b.tail - b.head).normalized()))
        b.use_deform = not CONTROL_ONLY.match(name)
        if parent:
            b.parent = arm.edit_bones[parent]
    bpy.ops.object.mode_set(mode="OBJECT")

    verts, faces, uvs, own = [], [], [], []
    for e, chain in cs:
        base, pts = len(verts), corners(e, chain)
        verts += [V(pts[i]) * U for i in range(8)]
        own += [owner(e["name"])] * 8
        for f, idx in FACES.items():
            u1, v1, u2, v2 = e["faces"][f]["uv"]
            faces.append([base + i for i in reversed(idx)])
            uvs += [(u / W, 1 - v / H) for u, v in ((u1, v2), (u2, v2), (u2, v1), (u1, v1))]
    mesh = bpy.data.meshes.new("Brute")
    mesh.from_pydata(verts, [], faces)
    layer = mesh.uv_layers.new(name="UVMap")
    for i, uv in enumerate(uvs):
        layer.data[mesh.loops[i].index].uv = uv
    mesh.update()
    obj = bpy.data.objects.new("Brute", mesh)
    scene.collection.objects.link(obj)
    obj.parent = rig
    for i, name in enumerate(own):
        (obj.vertex_groups.get(name) or obj.vertex_groups.new(name=name)).add([i], 1, "REPLACE")
    obj.modifiers.new("Armature", "ARMATURE").object = rig

    png = os.path.join(bpy.app.tempdir, "crossed_brute.png")
    open(png, "wb").write(base64.b64decode(data["textures"][0]["source"].split(",")[1]))
    img = bpy.data.images.load(png)
    img.pack()
    img.name = "crossed_brute.png"
    mat = bpy.data.materials.new("Brute")
    mat.use_nodes = True
    nt = mat.node_tree
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image, tex.interpolation = img, "Closest"
    bsdf = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED")
    bsdf.inputs["Roughness"].default_value = 0.9
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    nt.nodes.active = tex
    mesh.materials.append(mat)

    for pb in rig.pose.bones:
        pb.rotation_mode = "QUATERNION"
    for n in "RL":
        shin = rig.pose.bones[f"shin.{n}"]
        ik = shin.constraints.new("IK")
        ik.target, ik.subtarget = rig, f"ik_foot.{n}"
        ik.pole_target, ik.pole_subtarget = rig, f"pole.{n}"
        ik.chain_count, ik.use_stretch = 2, False
        rot = rig.pose.bones[f"foot.{n}"].constraints.new("COPY_ROTATION")
        rot.target, rot.subtarget = rig, f"ik_foot.{n}"
        # Pick the pole angle that leaves the rest pose alone.
        best = None
        for deg in (-90, 0, 90, 180):
            ik.pole_angle = math.radians(deg)
            bpy.context.view_layer.update()
            err = sum((rig.pose.bones[f"{b}.{n}"].matrix.to_3x3() @ Vector((1, 0, 0)) - rig.data.bones[f"{b}.{n}"].matrix_local.to_3x3() @ Vector((1, 0, 0))).length for b in ("thigh", "shin"))
            if best is None or err < best[0]:
                best = (err, deg)
        ik.pole_angle = math.radians(best[1])
        print("pole", n, best)
    cols = {"Controls": [], "Body": [], "Secondary": []}
    for b in arm.bones:
        kind = "Controls" if CONTROL_ONLY.match(b.name) else "Secondary" if re.match(r"gut|vest|pack|wrap", b.name) else "Body"
        cols[kind].append(b)
    for name, bones in cols.items():
        c = arm.collections.new(name)
        for b in bones:
            c.assign(b)
    arm.display_type = "STICK"
    rig.show_in_front = True
    return rig, obj

