"""Read-only weighted JFR audit, exact historical W11 artifact."""
import collections, json, sys

events=json.load(open(sys.argv[1]))['recording']['events']
alloc=collections.Counter(); cpu=collections.Counter(); native=collections.Counter(); total=collections.Counter()
def frame(f):
    m=f['method']; return m['type']['name'].replace('/','.')+'.'+m['name']+':'+str(f.get('lineNumber',-1))
for e in events:
    v=e['values']; th=v.get('eventThread') or v.get('sampledThread') or {}
    if th.get('javaName')!='Server thread': continue
    fs=[frame(f) for f in (v.get('stackTrace') or {}).get('frames',[])]; weight=v.get('weight',1)
    is_alloc=e['type']=='jdk.ObjectAllocationSample'; total[e['type']]+=weight
    owners=[f for f in fs if 'CrossedTerrainPlanner' in f]
    if not owners: continue
    key=(v.get('objectClass',{}).get('name','CPU'),fs[0] if fs else '?',owners[0],next((f for f in fs if 'CrossedRouteWorldView' in f or 'CrossedNaturalPathProbe' in f),'none'))
    if any('CrossedNaturalPathProbe' in f for f in fs): native[key]+=weight; continue
    (alloc if is_alloc else cpu)[key]+=weight
print('SERVER TOTAL',dict(total)); print('PLANNER NONNATIVE ALLOCATION',sum(alloc.values())); print('PLANNER NONNATIVE CPU',sum(cpu.values())); print('PLANNER NATIVE WEIGHT',sum(native.values()))
for title, rows in [('allocation',alloc),('CPU',cpu),('native',native)]:
    print(title)
    for k,v in rows.most_common(45): print(v, ' | '.join(k))
