"""Workbench staging: scrolling floor, cameras, contact sheets and the showcase frames."""
import math, os, subprocess
import bpy
from mathutils import Matrix, Vector

VIEWS = {"front": (0, -1, .12), "side": (-1, 0, .1), "left": (1, 0, .1), "three": (-.75, -1, .35), "back": (.6, 1, .4), "high": (-.5, .8, .75)}

def setup(size=300):
    s = bpy.context.scene
    s.render.engine = "BLENDER_WORKBENCH"
    sh = s.display.shading
    sh.light, sh.color_type, sh.show_shadows, sh.shadow_intensity = "STUDIO", "TEXTURE", True, .3
    sh.show_cavity = True
    sh.background_type = "WORLD"
    s.world = s.world or bpy.data.worlds.new("World")
    s.world.color = (.42, .47, .48)
    s.display.render_aa = "5"
    s.render.resolution_x = s.render.resolution_y = size
    s.render.image_settings.file_format = "PNG"
    s.view_settings.view_transform = "Standard"
    if "Stage_Floor" not in bpy.data.objects:
        n, t = 24, 1.0
        v, f, mi = [], [], []
        for i in range(n):
            for j in range(n):
                b, x, y = len(v), (i - n / 2) * t, (j - n / 2) * t
                v += [(x, y, 0), (x + t, y, 0), (x + t, y + t, 0), (x, y + t, 0)]
                f.append((b, b + 1, b + 2, b + 3)); mi.append((i + j) % 2)
        me = bpy.data.meshes.new("Stage_Floor"); me.from_pydata(v, [], f)
        for k, c in enumerate(((.42, .46, .38, 1), (.55, .59, .48, 1))):
            m = bpy.data.materials.new(f"Stage_{k}"); m.diffuse_color = c; me.materials.append(m)
        for p, k in zip(me.polygons, mi): p.material_index = k
        o = bpy.data.objects.new("Stage_Floor", me); s.collection.objects.link(o)
        cam = bpy.data.objects.new("Stage_Camera", bpy.data.cameras.new("Stage_Camera")); s.collection.objects.link(cam)
        cam.data.lens = 50; s.camera = cam
    return s

def aim(view, dist=6.6, target=(0, 0, 1.05)):
    cam, d = bpy.data.objects["Stage_Camera"], Vector(VIEWS[view]).normalized()
    cam.location = Vector(target) + d * dist
    cam.rotation_euler = (-d).to_track_quat("-Z", "Y").to_euler()

def scroll(meta, seconds, f=None):
    """Move the floor under an in-place clip at the clip's own ground speed."""
    fl = bpy.data.objects["Stage_Floor"]
    if meta.get("root"):
        l, w, yaw = meta["root"](seconds * 30 if f is None else f)
        r = Matrix.Rotation(math.radians(-yaw), 4, "Z")
        fl.matrix_world = r @ Matrix.Translation((-l / 16, w / 16, 0))
        return
    left, fwd = (v / 16 * seconds for v in meta["speed"])
    fl.matrix_world = Matrix.Translation((-(left % 2), fwd % 2, 0))

def sheet(an, action, out, view, frames, cols=6):
    s = bpy.context.scene
    an.play(action); aim(view)
    files = []
    for i, f in enumerate(frames):
        s.frame_set(f); scroll(an.meta[action.name], f / 30)
        s.render.filepath = f"{out}_{i:02d}.png"; bpy.ops.render.render(write_still=True); files.append(s.render.filepath)
    rows = math.ceil(len(files) / cols)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", f"{out}_%02d.png", "-vf", f"tile={cols}x{rows}:padding=3", "-frames:v", "1", out + ".png"], check=True)
    for p in files: os.remove(p)

def brighten():
    """Workbench studio light renders this dark texture muddy; lift exposure for review only."""
    bpy.context.scene.view_settings.exposure = .55
