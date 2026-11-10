"""Read-only offline 1.21.1 Anvil terrain cross-sections from saved seed worlds.

Never loads or modifies a user's Prism save; accepts only the isolated
forest-seed* worlds generated in the dedicated test working directory.
"""
import argparse
import io
import math
import pathlib
import zlib
import gzip

import nbtlib

ROOT = pathlib.Path(__file__).resolve().parent.parent

class World:
    def __init__(self, path):
        self.path = path
        self.cache = {}

    def chunk(self, cx, cz):
        key = (cx, cz)
        if key in self.cache:
            return self.cache[key]
        rx, rz = cx // 32, cz // 32
        region = self.path / 'region' / f'r.{rx}.{rz}.mca'
        if not region.exists():
            self.cache[key] = None
            return None
        index = (cz & 31) * 32 + (cx & 31)
        with region.open('rb') as f:
            f.seek(index * 4)
            entry = int.from_bytes(f.read(4), 'big')
            offset = entry >> 8
            if not offset:
                self.cache[key] = None
                return None
            f.seek(offset * 4096)
            size = int.from_bytes(f.read(4), 'big')
            encoding = f.read(1)[0]
            payload = f.read(size - 1)
        if encoding == 2:
            payload = zlib.decompress(payload)
        elif encoding == 1:
            payload = gzip.decompress(payload)
        elif encoding != 3:
            raise ValueError((region, 'unknown compression', encoding))
        nbt = nbtlib.File.parse(io.BytesIO(payload))
        sections = {int(s['Y']): s for s in nbt.get('sections', [])}
        self.cache[key] = sections
        return sections

    def block(self, x, y, z):
        sections = self.chunk(x // 16, z // 16)
        if sections is None:
            return 'unloaded'
        sec = sections.get(y // 16)
        if sec is None:
            return 'minecraft:air'
        state = sec.get('block_states')
        if state is None:
            return 'minecraft:air'
        pal = state['palette']
        if len(pal) == 1:
            return str(pal[0]['Name'])
        data = state['data']
        bits = max(4, math.ceil(math.log2(len(pal))))
        slots = 64 // bits
        index = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)
        value = int(data[index // slots]) & 0xFFFFFFFFFFFFFFFF
        entry = (value >> ((index % slots) * bits)) & ((1 << bits) - 1)
        if entry >= len(pal):
            raise ValueError(('palette index', entry, len(pal), x, y, z))
        return str(pal[entry]['Name'])


def abbrev(name):
    if name == 'unloaded': return '?'
    if name.endswith('air'): return ' '
    if 'leaves' in name: return 'L'
    if 'log' in name or 'stem' in name: return 'T'
    if 'water' in name: return '~'
    if 'grass_block' in name: return 'g'
    if 'dirt' in name: return 'd'
    if 'stone' in name: return '#'
    if 'cobblestone' in name: return 'C'
    if 'sand' in name: return 's'
    if 'snow' in name: return '*'
    return '+'

def main():
    p = argparse.ArgumentParser()
    p.add_argument('--world', required=True)
    p.add_argument('--x', type=int, required=True)
    p.add_argument('--z', type=int, required=True)
    p.add_argument('--radius', type=int, default=13)
    p.add_argument('--min-y', type=int, default=60)
    p.add_argument('--max-y', type=int, default=80)
    args = p.parse_args()
    if not args.world.startswith('forest-seed') or '/' in args.world or '\\' in args.world:
        raise ValueError('Only isolated forest-seed* worlds are allowed')
    w = World(ROOT / args.world)
    print('WORLD', args.world, 'CENTER', (args.x,args.z),'Z_SLICE',args.z)
    print('LEGEND: leaves=L, logs=T, built cobble=C, ground=g/d/#, water=~, air=space')
    print('    ', ''.join(str(abs(x // 10) % 10) for x in range(args.x - args.radius,args.x+args.radius+1)))
    print('    ', ''.join(str(abs(x) % 10) for x in range(args.x - args.radius,args.x+args.radius+1)))
    for y in range(args.max_y,args.min_y-1,-1):
        line=''.join(abbrev(w.block(x,y,args.z)) for x in range(args.x-args.radius,args.x+args.radius+1))
        print(f'{y:3d} {line}')
    print('SURFACE AROUND',args.x,args.z)
    for z in range(args.z-args.radius,args.z+args.radius+1,2):
        row=[]
        for x in range(args.x-args.radius,args.x+args.radius+1,2):
            top=None
            for y in range(args.max_y,args.min_y-1,-1):
                b=w.block(x,y,z)
                if b != 'minecraft:air' and b != 'unloaded':
                    top=(y,abbrev(b))
                    break
            row.append((top[1] if top else ' ') if top else ' ')
        print(f'z={z:5d}',''.join(row))

if __name__=='__main__':
    main()
