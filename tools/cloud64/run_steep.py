#!/usr/bin/env python3
"""Physical single-Named pursuit up untouched worldgen cliff, cloud only."""
import json, math, os, re, signal, subprocess, sys, time
from pathlib import Path
import run_cloud64 as cloud
import run_natural
from rcon_client import Rcon

ASSETS=Path(__file__).parent/'natural'
sys.path.insert(0,str(ASSETS/'forest'))
from trial import fake_player, location, game_tick, raw
from active_pursuit import angle_to
from inspect_natural_region import World

LOCK='f4f7e65557770c27c229592a8a7f5d6fdead9bbf96dcfb52eee99c628e2b6898'
NAME='SteepRunner'; TAG='SteepNamed'; MOB='@e[tag=SteepNamed,limit=1]'
AIR={'minecraft:air','minecraft:cave_air','minecraft:void_air'}
def center(p): return [p[0]+.5,p[1],p[2]+.5]
def verify():
    run_natural.verify()
    # Normalize line endings only for the new JSON lock, original helper locks remain byte exact.
    data=(ASSETS/'steep-route.json').read_bytes().replace(b'\r\n',b'\n')
    if cloud.sha(data)!=LOCK: raise RuntimeError('steep route lock mismatch '+cloud.sha(data))
    return json.loads(data)

def qualify(runtime, name, route, result):
    r=Rcon(); samples=result['samples']; path=route['route']; spawn=route['spawn']
    def cmd(s): return raw(r,s)
    def block(x,y,z,b):
        if 'Seed:' not in cmd(f'execute if block {x} {y} {z} {b} run seed'): raise RuntimeError(f'Live terrain mismatch {x} {y} {z} {b}')
    def uuid(actor):
        m=re.search(r'\[I;\s*(-?\d+(?:,\s*-?\d+){3})\]',cmd(f'data get entity {actor} UUID'))
        if not m: raise RuntimeError('missing UUID '+actor)
        return m.group(1).replace(' ','')
    def mode(): return bool(re.search(r'\b0\s*$',cmd(f'data get entity {NAME} playerGameType')))
    def ground(actor): return bool(re.search(r'\b1b\b|\btrue\b',cmd(f'data get entity {actor} OnGround'),re.I))
    def check_id():
        if uuid(NAME)!=ids[0] or uuid(MOB)!=ids[1] or not mode(): raise RuntimeError('identity or Survival changed')
    try:
        if '424242' not in cmd('seed'): raise RuntimeError('wrong seed')
        cmd('gamerule doMobSpawning false'); cmd('gamerule doDaylightCycle false'); cmd('time set day')
        cmd('gamerule mobGriefing true'); cmd('gamerule maxEntityCramming 0')
        cmd('forceload add 256 -240 304 -192'); cmd('save-all flush')
        w=World(runtime/name)
        for x,y,z,b in path+[spawn]+route['face_cells']:
            if w.block(x,y-1,z)!=b: raise RuntimeError(f'Anvil support mismatch {x,y,z,b}')
            block(x,y-1,z,b)
            for dy in (0,1,2):
                a=w.block(x,y+dy,z)
                if a not in AIR: raise RuntimeError(f'Anvil clearance mismatch {x,y+dy,z,a}')
                block(x,y+dy,z,a)
        # Verify actual exposed vertical wall, not merely a heightmap difference.
        face=[]
        for y in range(102,113):
            a=w.block(281,y,-216); b=w.block(282,y,-216)
            expected='minecraft:stone' if y<=108 else 'minecraft:dirt' if y<=111 else 'minecraft:grass_block'
            if a not in AIR or b!=expected: raise RuntimeError(f'Anvil cliff face mismatch at y={y}: {a}/{b}')
            block(281,y,-216,a); block(282,y,-216,b); face.append([y,a,b])
        result['preflight']={'route_cells':len(path),'spawn':center(spawn),'face':face,'seed':424242}
        print('STEEP_PREFLIGHT_OK',json.dumps(result['preflight']),flush=True)
        fake_player(r,NAME,*center(path[0])); cmd(f'player {NAME} stop')
        x,y,z=center(spawn)
        reply=cmd(f'summon crossed_nomad:named_crew_crossed {x} {y} {z} {{Tags:["{TAG}"],PersistenceRequired:1b}}')
        if 'Summoned' not in reply: raise RuntimeError(reply)
        if math.dist(location(r,MOB),[x,y,z])>.15: raise RuntimeError('spawn changed')
        ids=[uuid(NAME),uuid(MOB)]; result['identities']=ids; check_id()
        # No post-spawn reposition, player only uses ordinary Carpet input.
        target=1; direction=1; reached=0; high=path[0][1]; last_jump=-10.; last_progress=time.monotonic()
        start=time.monotonic(); tick0=game_tick(r); last=None; travel=0.; mob_travel=0.; last_mob=None; jumps=0
        while time.monotonic()-start<50:
            p=location(r,NAME); m=location(r,MOB); check_id()
            if p is None or m is None: raise RuntimeError('missing physical actor')
            if last is not None:
                step=math.dist(p,last)
                if step>=5: raise RuntimeError('unexpected player displacement')
                travel+=step; mob_travel+=math.dist(m,last_mob)
            last=p; last_mob=m; g=ground(NAME); mg=ground(MOB)
            if g: high=max(high,p[1])
            goal=center(path[target]); now=time.monotonic(); elapsed=now-start
            if g and abs(p[1]-goal[1])<.15 and math.dist((p[0],p[2]),(goal[0],goal[2]))<.65:
                reached=max(reached,target); last_progress=now
                if target==len(path)-1: direction=-1
                elif target==0: direction=1
                target+=direction; goal=center(path[target])
            cmd(f'player {NAME} stop')
            cmd(f'player {NAME} look 0 {angle_to((p[0],p[2]),(goal[0],goal[2])):.1f}')
            cmd(f'player {NAME} move forward')
            if g and goal[1]>p[1]+.35 and now-last_jump>.45:
                cmd(f'player {NAME} jump'); last_jump=now; jumps+=1
            samples.append({'t':round(elapsed,3),'runner':p,'mob':m,'grounded':g,'mob_grounded':mg,'target':target,'distance':math.dist(p,m)})
            if len(samples)%50==0: print('STEEP_SAMPLE',len(samples),p,m,'waypoint',target,'reached',reached,flush=True)
            if now-last_progress>8: print('STEEP_STALL',target,p,goal,flush=True); break
            time.sleep(.10)
        cmd(f'player {NAME} stop'); check_id(); ticks=game_tick(r)-tick0
        duration=time.monotonic()-start
        # Count actual supported upper ground, independently of waypoint requests.
        upper=[s for s in samples if s['mob_grounded'] and s['mob'][1]>=path[0][1]+8]
        gates={'seed_world':True,'original_geometry':True,'live_geometry':True,
               'physical_route':reached>=len(path)-1 and high>=path[-1][1]-.15 and travel>=30 and jumps>=8,
               'duration_ticks':duration>=48 and ticks>=800,'complete_positions':bool(samples) and all(s['runner'] and s['mob'] for s in samples),
               'identity':True,'near6_recomputed':bool(samples),'original_steep_face':len(face)==11}
        result.update(gates=gates,fixture_qualified=all(gates.values()),duration=duration,ticks=ticks,player_travel=travel,mob_travel=mob_travel,player_max_ground_y=high,waypoint_reached=reached,jump_inputs=jumps,near6=sum(s['distance']<=6 for s in samples),near10=sum(s['distance']<=10 for s in samples),sample_count=len(samples),mob_upper_ground_samples=len(upper),mob_max_y=max(s['mob'][1] for s in samples))
        print('STEEP_VERDICT',json.dumps({k:v for k,v in result.items() if k!='samples'}),flush=True)
        if not result['fixture_qualified']: raise RuntimeError('steep physical fixture failed')
    finally:
        try: cmd('stop')
        finally: r.close()

def main():
    route=verify(); print('STEEP_ROUTE_LOCK_OK',LOCK,flush=True)
    if '--verify-only' in sys.argv: return
    evidence=cloud.EVIDENCE; evidence.mkdir(parents=True,exist_ok=False)
    runtime,password=cloud.setup_ephemeral_server(); name='natural-steep-424242'
    props=dict(line.split('=',1) for line in cloud.server_properties(password).splitlines())
    props.update({'level-name':name,'level-seed':'424242','level-type':'minecraft:normal','difficulty':'hard','max-world-size':'29999984','spawn-animals':'false','spawn-monsters':'false','spawn-npcs':'false','allow-flight':'true'})
    (runtime/'server.properties').write_text(''.join(f'{k}={v}\n' for k,v in props.items()),encoding='utf8')
    result={'commit':cloud.git_sha(),**cloud.active_source_receipt(),'route_lock':LOCK,'route':route,'driver_sha256':cloud.sha(Path(__file__).read_bytes()),'samples':[]}
    env=dict(os.environ,CROSSED64_RCON_HOST='127.0.0.1',CROSSED64_RCON_PORT='25673',CROSSED64_RCON_PASSWORD=password)
    proc=None
    with (evidence/'steep-server.log').open('w',encoding='utf8') as log:
        try:
            proc=subprocess.Popen([str(cloud.ROOT/'gradlew'),'runServer','--no-daemon','--max-workers=2','--console=plain'],cwd=cloud.ROOT,env=env,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
            cloud.wait_for_rcon(proc,env,timeout=600)
            qualify(runtime,name,route,result)
            if proc.wait(timeout=90)!=0: raise RuntimeError('server shutdown failed')
        finally:
            (evidence/'steep-result.json').write_text(json.dumps(result,indent=2),encoding='utf8')
            if proc and proc.poll() is None:
                os.killpg(proc.pid,signal.SIGTERM)
                try: proc.wait(timeout=25)
                except subprocess.TimeoutExpired: os.killpg(proc.pid,signal.SIGKILL); proc.wait()

if __name__=='__main__': main()
