#!/usr/bin/env python3
"""Cloud-only replay of the original P43 V4 natural canopy campaign, one Named."""
import argparse
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import sys

import run_cloud64 as cloud

ASSETS = Path(__file__).parent / "natural"
LOCKS = {
    "forest/active_pursuit.py": "369f65730cf7622ba2aacb1306a0702975613c171fcdcf34cddb15ebd0325af5",
    "forest/canopy_sustained.py": "5487060c7f327521dcbde1e854e29a2239ed8c13e79b2da3670c8a38ab2083e9",
    "forest/canopy_sustained_gapv4.py": "25b918ad4ba485ac21a6f5ab6d7cb70944541d629ff47f31602c8f508516832a",
    "forest/canopy_sustained_route3.py": "1875cdd6494bb3507398a04c73d24918c89f4d1c64c69b91aa7778c311d4a2f4",
    "forest/crossed_tree_obstacles.py": "4666b81c55c66fa71db9d04edfa87b05cc0119ce3a8e6e74da868199fa792a8e",
    "forest/inspect_natural_region.py": "c5cae1ce35362cb48c9f876a1f2e2f001bbcb3f6da2d0d155e7025465e9144c8",
    "forest/probe.py": "6011ecf8160e39db48333e2b22a444470004e55a6373580e17f5ef73079b7adf",
    "forest/trial.py": "2863585292e127a81346e91ac502813131287c76abcdc83482b8d5334ef92b14",
    "pursuit_matrix.py": "7e637c244cc3f1df21fa60c02caaf9ff542fb7ccdb8c672f16ad438563ae9cec",
    "rcon_client.py": "125d5a9cc11e904b0431de6eee80959bb005d041b5bde78cb3ad37e51605a41a",
}
# Historical p43reusenat control AND candidate route/spawn receipts agree.
CASES = {
    "mountain": ("5", 424242, 50, False, "a65aa3e967a05b1e996da429232de091236ed70fe943bb5c4ff1cb792dccf1e0", [261.5, 90.0, -216.5]),
    "dark": ("3", -90855147, 50, False, "0d8bdbdffca69ce687a7e458fa9a6e3945e9ac9d2b1848e1dc91563b85ac194f", [-290.5, 64.0, -301.5]),
    "birch": ("2", 7451921, 45, True, "763b1305c53c24c7cd79c8f5e86200b1fe14c3ef608773464106138050765e6a", [-341.5, 64.0, -349.5]),
}


def verify():
    for name, expected in LOCKS.items():
        if cloud.sha((ASSETS / name).read_bytes()) != expected:
            raise RuntimeError("Historical natural helper hash mismatch: " + name)


def geometry(route):
    return cloud.sha(json.dumps([(p['x'], p['z'], p['feet_y'], tuple(p['trunk'])) for p in route]).encode())


def verdict(case, record, identities, world):
    label, seed, seconds, gap, route_hash, spawn = CASES[case]
    t = record['trial']
    samples = t['samples']
    eligible = [s for s in samples if s['on_leaf'] and s['mob'] is not None]
    import math
    near6 = sum(math.dist(s['runner'], s['mob']) <= 6 for s in eligible)
    near10 = sum(math.dist(s['runner'], s['mob']) <= 10 for s in eligible)
    gates = {
        'seed_world': record['label'] == label and record['seed'] == seed and record['world'] == world,
        'original_geometry': geometry(record['route']) == route_hash and t['mob_spawn']['center'] == spawn,
        'live_geometry': record['mob_spawn_valid'] and t['mob_spawn']['live_valid'] and bool(record['preflight']),
        'physical_route': t['classification'] == 'valid_canopy_trial' and t['player_route_valid'] and t['player_travel_blocks'] >= 20 and t['verified_trunk_transitions'] >= 2 and t['verified_distinct_trunks'] >= (2 if gap else 3) and t['leaf_occupancy_fraction'] >= .5,
        'duration_ticks': t['actual_seconds'] >= seconds - 2 and t['ticks'] > 0,
        'complete_positions': len(samples) == t['sample_count'] and all(s['runner'] is not None and s['mob'] is not None for s in samples),
        'identity': identities['closed'] and identities['mob_checks'] >= len(samples) and identities['player_checks'] >= len(samples) and identities['survival'] and bool(identities['mob_uuid']) and bool(identities['player_uuid']),
        'near6_recomputed': len(eligible) > 0 and len(eligible) == t['mob_samples_while_player_on_leaves'] and near6 == t['mob_near_6_while_player_on_leaves_samples'],
        'original_gap': not gap or t['verified_unsupported_air_gap_crossings'] >= 1,
    }
    return {'fixture_qualified': all(gates.values()), 'gates': gates, 'near6': near6, 'near10': near10,
            'eligible_samples': len(eligible), 'whole_chase_samples': len(samples),
            'near10_all_samples': sum(math.dist(s['runner'], s['mob']) <= 10 for s in samples if s['runner'] and s['mob']),
            'proximity_status': 'reported_separately_not_a_pass_gate', 'route_sha256': route_hash,
            'player_travel': t['player_travel_blocks'], 'mob_travel': t['mob_travel_blocks'], 'ticks': t['ticks']}


def run(case):
    verify()
    if os.environ.get('GITHUB_ACTIONS') != 'true':
        raise RuntimeError('Cloud-only execution')
    label, seed, seconds, gap, route_hash, spawn = CASES[case]
    revision = 'cloud-original-v4'
    world = f"forest-canopy-seed{label}-{str(seed).replace('-', 'neg')}-{revision}"
    evidence = cloud.EVIDENCE
    evidence.mkdir(parents=True, exist_ok=False)
    runtime, password = cloud.setup_ephemeral_server()
    # Match the historical V4 normal-world environment; credentials remain ephemeral.
    properties = cloud.server_properties(password)
    values = dict(line.split('=', 1) for line in properties.splitlines())
    values.update({'level-name': world, 'level-seed': str(seed), 'level-type': 'minecraft:normal',
                   'difficulty': 'hard', 'max-world-size': '29999984', 'max-players': '25',
                   'spawn-animals': 'false', 'spawn-monsters': 'false', 'spawn-npcs': 'false',
                   'pvp': 'true', 'enable-command-block': 'false', 'allow-flight': 'true',
                   'enforce-secure-profile': 'true'})
    (runtime / 'server.properties').write_text(''.join(f'{k}={v}\n' for k,v in values.items()), encoding='utf8')
    for name in LOCKS:
        dest = runtime / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(ASSETS / name, dest)
    shutil.copy2(ASSETS / 'observe.py', runtime / 'forest' / 'observe.py')
    receipt = {'commit': cloud.git_sha(), **cloud.active_source_receipt(), 'case': case, 'seed': seed,
               'world': world, 'helper_hashes': LOCKS, 'route_sha256': route_hash, 'spawn': spawn,
               'carpet_sha256': cloud.CARPET_SHA256,
               'identity_observer_sha256': cloud.sha((ASSETS / 'observe.py').read_bytes()),
               'driver_sha256': cloud.sha(Path(__file__).read_bytes()),
               'server_properties_without_password': {k:v for k,v in values.items() if k != 'rcon.password'}}
    (evidence / 'natural-source-lock.json').write_text(json.dumps(receipt, indent=2), encoding='utf8')
    env = dict(os.environ, CROSSED64_RCON_HOST='127.0.0.1', CROSSED64_RCON_PORT='25673',
               CROSSED64_RCON_PASSWORD=password, NATURAL_EXPECTED_ROUTE=route_hash,
               NATURAL_EXPECTED_SPAWN=json.dumps(spawn), NATURAL_IDENTITY_PATH=str(evidence / 'natural-identity.json'))
    proc = None
    result_path = runtime / 'forest' / f'canopy-sustained-seed{label}-{seed}-{revision}' / 'result.json'
    with (evidence / 'natural-server.log').open('w', encoding='utf8') as server_log:
        try:
            proc = subprocess.Popen([str(cloud.ROOT / 'gradlew'), 'runServer', '--no-daemon', '--max-workers=2', '--console=plain'],
                                    cwd=cloud.ROOT, env=env, stdout=server_log, stderr=subprocess.STDOUT, start_new_session=True)
            cloud.wait_for_rcon(proc, env, timeout=600)
            args = [sys.executable, '-u', 'observe.py', '--label', label, '--revision', revision,
                    '--live-world', world, '--seconds', str(seconds), '--ground-pursuit-debug']
            if gap: args.append('--challenge-gap')
            with (evidence / 'natural-fixture.log').open('w', encoding='utf8') as log:
                subprocess.run(args, cwd=runtime / 'forest', env=env, stdout=log, stderr=subprocess.STDOUT, timeout=720, check=True)
            result = json.loads(result_path.read_text('utf8'))
            identity = json.loads((evidence / 'natural-identity.json').read_text('utf8'))
            out = {**receipt, **verdict(case, result, identity, world)}
            (evidence / 'natural-verdict.json').write_text(json.dumps(out, indent=2), encoding='utf8')
            print('NATURAL_FIXTURE_VERDICT', json.dumps(out), flush=True)
            if not out['fixture_qualified']:
                raise RuntimeError('Natural fixture qualification refused')
            if proc.wait(timeout=90) != 0:
                raise RuntimeError('Server did not shut down cleanly')
        finally:
            if result_path.is_file(): shutil.copy2(result_path, evidence / 'natural-result.json')
            if proc and proc.poll() is None:
                os.killpg(proc.pid, signal.SIGTERM)
                try: proc.wait(timeout=25)
                except subprocess.TimeoutExpired: os.killpg(proc.pid, signal.SIGKILL); proc.wait()


if __name__ == '__main__':
    p = argparse.ArgumentParser()
    p.add_argument('--scenario', choices=[f'natural-{case}' for case in CASES], required=True)
    p.add_argument('--verify-only', action='store_true')
    a = p.parse_args()
    verify()
    print('NATURAL_HELPERS_LOCK_OK', a.scenario, cloud.git_sha())
    if not a.verify_only: run(a.scenario.removeprefix('natural-'))
