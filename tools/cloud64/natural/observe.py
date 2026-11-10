"""Read-only identity witness around the unmodified original V4 runner."""
import hashlib
import json
import os
from pathlib import Path
import re
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from rcon_client import Rcon

state = {'mob_uuid': None, 'player_uuid': None, 'mob_checks': 0,
         'player_checks': 0, 'survival': False, 'closed': False}
label = sys.argv[sys.argv.index('--label') + 1]
runner = f'FSC{label}Runner'
mob = f'@e[tag=FSC{label}Mob,limit=1]'
original = Rcon.cmd
identity_path = Path(os.environ['NATURAL_IDENTITY_PATH'])


def witness(r, selector, kind):
    raw = original(r, f'data get entity {selector} UUID')
    match = re.search(r'\[I;\s*(-?\d+(?:,\s*-?\d+){3})\]', raw)
    if not match:
        raise RuntimeError('Missing original ' + kind + ' UUID: ' + raw)
    uuid = match.group(1).replace(' ', '')
    key = kind + '_uuid'
    if state[key] is not None and state[key] != uuid:
        raise RuntimeError('Original ' + kind + ' identity changed')
    state[key] = uuid
    state[kind + '_checks'] += 1


def observed_cmd(r, command):
    if command == f'data get entity {mob} Pos':
        witness(r, mob, 'mob')
    if command == f'data get entity {runner} Pos':
        # Spawn helper polls until the fake player exists; initial absent response is permitted.
        result = original(r, command)
        if re.search(r'[-+]?\d+(?:\.\d+)?(?:[eE][-+]?\d+)?d', result):
            witness(r, runner, 'player')
            if not state['survival']:
                mode = original(r, f'data get entity {runner} playerGameType')
                if not re.search(r'\b0\s*$', mode):
                    raise RuntimeError('Runner is not Survival: ' + mode)
                state['survival'] = True
        return result
    if command == f'player {runner} kill':
        witness(r, runner, 'player')
        witness(r, mob, 'mob')
        mode = original(r, f'data get entity {runner} playerGameType')
        if not re.search(r'\b0\s*$', mode):
            raise RuntimeError('Runner left Survival: ' + mode)
        state['closed'] = True
    return original(r, command)


Rcon.cmd = observed_cmd
import canopy_sustained_gapv4 as fixture

follow = fixture.follow


def checked_follow(r, label, route, surfaces, owners, trunks, duration, **kwargs):
    normalized = [(p['x'], p['z'], p['feet_y'], tuple(p['trunk'])) for p in route]
    if hashlib.sha256(json.dumps(normalized).encode()).hexdigest() != os.environ['NATURAL_EXPECTED_ROUTE']:
        raise RuntimeError('Generated route differs from the original source-locked natural geometry')
    spawn = kwargs['mob_spawn_fixture']['selected']['center']
    if spawn != json.loads(os.environ['NATURAL_EXPECTED_SPAWN']):
        raise RuntimeError('Generated mob spawn differs from original natural geometry')
    return follow(r, label, route, surfaces, owners, trunks, duration, **kwargs)


fixture.follow = checked_follow
try:
    fixture.main()
finally:
    identity_path.write_text(json.dumps(state, indent=2), encoding='utf8')
