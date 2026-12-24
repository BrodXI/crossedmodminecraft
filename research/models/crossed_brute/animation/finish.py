"""Saves the deliverable .blend and renders the showcase."""
import math, os, subprocess
import bpy
from mathutils import Matrix
import stage

ORDER = """Idle_Breathe Idle_Combat Idle_Search Laugh Taunt Spot_Player Ready_Up Stand_Down Walk Walk_Combat Run Sprint Run_Start Run_Stop Run_Turn_Left Run_Turn_Right
Turn_Left_90 Turn_Right_90 Strafe_Left Strafe_Right Backpedal Jump_Start Fall Land Land_Heavy Step_Over Swing_Right Swing_Left Swing_Diagonal_Down Swing_Diagonal_Up Smash_Overhead
Combo_Triple Run_Swing Lunge Shove Punch Headbutt Swing_Miss Hit_Front Hit_Back Hit_Left Hit_Right Stagger_Heavy Knockdown Down_Loop Get_Up Death_Back Death_Forward Death_Slump""".split()

def save(an, path):
    names = {a.name[6:] for a in bpy.data.actions}
    assert names == set(ORDER), names ^ set(ORDER)
    s = bpy.context.scene
    a = bpy.data.actions["Brute_Idle_Combat"]
    an.play(a)
    s.frame_start, s.frame_end = 0, int(a.frame_end) - 1
    s.frame_set(0)
    bpy.ops.wm.save_as_mainfile(filepath=os.path.abspath(path), compress=True)
    print("SAVED", path, len(names), "actions")

def showcase(an, out, part, parts, only=None, size=440):
    s = bpy.context.scene
    stage.setup(size); stage.brighten()
    s.render.image_settings.file_format = "JPEG"; s.render.image_settings.quality = 92
    s.display.render_aa = "5"
    floor = bpy.data.objects["Stage_Floor"]
    bpy.ops.mesh.primitive_cube_add(size=1); box = bpy.context.object
    box.scale, box.location = (1.4, 2 / 16, 5 / 16), (0, -7.5 / 16, 2.5 / 16)
    m = bpy.data.materials.new("Box"); m.diffuse_color = (.35, .22, .12, 1); box.data.materials.append(m)
    todo = only or ORDER
    for i, name in enumerate(todo):
        if i % parts != part: continue
        a = bpy.data.actions["Brute_" + name]; meta = an.meta[a.name]; L = meta["length"]
        an.play(a)
        box.hide_render = name != "Step_Over"
        if meta["loop"]:
            fr = list(range(L)) * max(1, math.ceil(66 / L))
        else:
            fr = [0] * 5 + list(range(L + 1)) + [L] * (24 if name.startswith("Death") or name == "Knockdown" else 8)
        for k, f in enumerate(fr):
            s.frame_set(f)
            if meta["root"]:
                l, w, yaw = meta["root"](f)
                an.rig.matrix_world = Matrix.Translation((l / 16, -w / 16, 0)) @ Matrix.Rotation(math.radians(yaw), 4, "Z")
                floor.matrix_world = Matrix.Identity(4)
            else:
                an.rig.matrix_world = Matrix.Identity(4)
                stage.scroll(meta, k / 30)
            for v in ("three", "side"):
                stage.aim(v, target=(0, -.45 if meta["root"] else 0, 1.05))
                s.render.filepath = f"{out}/{name}_{v}_{k:04d}.jpg"
                bpy.ops.render.render(write_still=True)
        txt = f"{name.replace('_', ' ')}   {'loop' if meta['loop'] else 'one-shot'}  {L} f"
        vf = f"[0][1]hstack,drawtext=font=Arial:text='{txt}':x=16:y=14:fontsize=26:fontcolor=white:box=1:boxcolor=black@0.55:boxborderw=8"
        for h in meta["hits"]:
            g = h + 5
            vf += f",drawtext=font=Arial:text='IMPACT f{h}':x=w-190:y=14:fontsize=26:fontcolor=yellow:box=1:boxcolor=red@0.7:boxborderw=8:enable='between(n,{g},{g + 5})'"
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-framerate", "30", "-i", f"{out}/{name}_three_%04d.jpg", "-framerate", "30", "-i", f"{out}/{name}_side_%04d.jpg", "-filter_complex", vf, "-c:v", "libx264", "-crf", "20", "-pix_fmt", "yuv420p", f"{out}/{name}.mp4"], check=True)
        for v in ("three", "side"):
            for k in range(len(fr)): os.remove(f"{out}/{name}_{v}_{k:04d}.jpg")
        print("SAVED clip", name, len(fr))
