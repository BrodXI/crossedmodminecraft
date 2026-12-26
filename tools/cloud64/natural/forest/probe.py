import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from pursuit_matrix import Rcon, command, location

r = Rcon()
try:
    for instruction in (
        'summon minecraft:armor_stand 416 140 -368 {Tags:["ForestLocator"],NoGravity:1b,Invisible:1b,Marker:1b}',
        'spreadplayers 416 -368 0 2 false @e[tag=ForestLocator,limit=1]',
        'data get entity @e[tag=ForestLocator,limit=1] Pos',
        'execute positioned 416 75 -368 positioned over motion_blocking_no_leaves run say HEIGHT_OK',
        'execute positioned 416 75 -368 positioned over world_surface run say SURFACE_OK',
        'execute positioned 416 75 -368 positioned over motion_blocking_no_leaves run summon minecraft:armor_stand ~ ~ ~ {Tags:["NaturalGroundProbe"],NoGravity:1b}',
        'data get entity @e[tag=NaturalGroundProbe,limit=1] Pos',
        'kill @e[tag=ForestLocator]',
        'kill @e[tag=NaturalGroundProbe]',
    ):
        print("PROBE", instruction, "=>", r.cmd(instruction), flush=True)
finally:
    r.close()
