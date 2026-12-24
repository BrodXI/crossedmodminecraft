"""blender -b --factory-startup -P build.py -- <out dir> [--only A,B] [--sheets views] [--save file.blend] [--step n]"""
import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy, brute_rig as br, brute_anim as ba, stage
import actions_core
argv = sys.argv[sys.argv.index("--") + 1:]
opt = lambda k, d=None: argv[argv.index(k) + 1] if k in argv else d
only = opt("--only"); only = only.split(",") if only else None
rig, obj = br.build()
an = ba.Animator(rig, obj)
real = an.act
an.act = lambda name, *a, **k: real(name, *a, **k) if not only or name in only else None
groups = [actions_core.idles, actions_core.runs, actions_core.swings]
try:
    import actions_more
    groups += actions_more.GROUPS
except ModuleNotFoundError:
    pass
for g in groups:
    g(an)
for a in bpy.data.actions:
    w, peak, top = an.audit(a)
    m = an.meta[a.name]
    print(f"AUDIT {a.name[6:]:22s} len {m['length']:3d} hit {m['hits']} fastest {peak} ({top:.1f}px/f)", {k: tuple(float(x) if hasattr(x, 'dtype') else x for x in v) if isinstance(v, tuple) else v for k, v in w.items()} or "clean")
if opt("--save"):
    import finish
    finish.save(an, opt("--save"))
if opt("--sheets"):
    stage.setup(int(opt("--size", 240))); stage.brighten()
    for a in bpy.data.actions:
        m = an.meta[a.name]
        n = int(opt("--n", 12))
        fr = [int(f) for f in opt("--frames").split(",")] if opt("--frames") else sorted({round(i * (m["length"] - (1 if m["loop"] else 0)) / (n - 1)) for i in range(n)})
        for v in opt("--sheets").split(","):
            stage.sheet(an, a, f"{argv[0]}/{a.name[6:]}_{v}", v, fr, cols=int(opt("--cols", 6)))
if opt("--showcase"):
    import finish
    p, n = map(int, opt("--showcase").split("/"))
    finish.showcase(an, argv[0], p, n, only)
