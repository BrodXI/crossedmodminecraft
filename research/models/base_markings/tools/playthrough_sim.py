"""Plays the proposed marking rules on top of the mod's REAL raid numbers. One step = one raid check (1200 ticks, 1 minute).
Copied from source: tier thresholds, spawn chance, cooldown (CrossedRaidManager), faction table (RaidComposition),
heat/disturbance gains and decay (HeatManager, DisturbanceManager, CrossedNomadConfig defaults).
Assumed, not measured: how players behave (PLAYER) and every number in RULES.   python playthrough_sim.py [players]"""
import random, statistics as st, sys
DAY=20; NIGHT=range(11,19)
RULES=dict(ambush=dict(SCATTERED=.45,PACK=.25,HUNTER=.12,NAMED=.05),   # chance to skip the warnings entirely
           visits=dict(SCATTERED=1,PACK=2,HUNTER=3,NAMED=3),           # marking nights before the raid night
           grudge=2)                                                  # raids survived at one base before organised groups take over
PLAYER=dict(home=.55,notice=.85,blocks=4,kills=.35)
MARK=dict(SCATTERED=['handprint'],PACK=['handprint + single cross','double cross'],HUNTER=['claw arrow on tree','double cross','circled cross + stake'],NAMED=['single cross','crew signature','circled cross + stake'])
def tier(h,d):
    if h>=800 and d>=600: return 'LARGE'
    if h>=600 or d>=600: return 'MEDIUM'
    return 'SMALL' if h>=300 or d>=300 else None
def chance(t,h,d): return dict(SMALL=.010,MEDIUM=.030,LARGE=.060)[t]+min(.025,max(h,d)/1000*.015)
def cooldown(t,h,d,r): # minutes; 24000..48000 ticks
    c=48000-round(24000*min(.35,max(h,d)/1000*.12+dict(LARGE=.22,MEDIUM=.14,SMALL=.06)[t])); return max(24000,c+r.randint(-1200,1200))/1200
def faction(t,stage,x):
    if stage=='EARLY': return 'SCATTERED'
    if t=='SMALL': return 'SCATTERED' if x<.75 else 'PACK'
    if t=='MEDIUM':
        if stage=='STONE': return 'SCATTERED' if x<.30 else 'PACK'
        return 'SCATTERED' if x<.15 else 'PACK' if x<.75 else 'HUNTER'
    if stage=='STONE': return 'PACK'
    n=.22 if stage=='ADVANCED' else .10
    return 'NAMED' if x<n else 'PACK' if x<n+.16 else 'HUNTER'
def stage(day): return 'EARLY' if day<1 else 'STONE' if day<3 else 'IRON' if day<10 else 'ADVANCED'
def play(seed,policy='ignore',marks=True,grudge=False,days=30):
    """policy: ignore | leave_first | leave_last (moves house on noticing the first / final mark)"""
    r=random.Random(seed); h=d=0.; cd=0; case=None; survived=0; base=0; log=[]; out=dict(raids=0,ambush=0,warned=0,unseen=0,escaped=0,moves=0,lead=[],fac={},first=None)
    def raid(t,f,how,lead=0):
        nonlocal cd,survived
        out['raids']+=1; out[how]+=1; out['fac'][f]=out['fac'].get(f,0)+1; survived+=1; cd=t+cooldown(tier(h,d) or 'SMALL',h,d,r)
        if out['first'] is None: out['first']=t/DAY
        if how=='warned': out['lead'].append(lead)
        log.append((t,f'RAID by {f} ({how})'))
    built=0
    for t in range(days*DAY):
        day,m=divmod(t,DAY); home=r.random()<PLAYER['home'] or m in NIGHT and r.random()<.7
        if built<30 and home:                                     # first half hour of building: 150 blocks, 12 lights, 2 chests, 2 furnaces, bed
            h+=5*1.5+.4*8+(28+20+24)/30; built+=1
        elif home: h+=sum(r.random()<.5 for _ in range(PLAYER['blocks']*2))*1.5+(8 if r.random()<.15 else 0)+(14 if r.random()<.05 else 0)
        if home and m in NIGHT and r.random()<PLAYER['kills']: d+=14; h+=8
        h=min(1000,max(0,h-2)); d=min(1000,max(0,d-50))
        if case:
            c=case
            if c['seen']<c['n'] and home and m not in NIGHT and r.random()<PLAYER['notice']/3: c['seen']=c['n']; log.append((t,f"player notices: {c['marks'][-1]}"))
            if c['seen'] and policy!='ignore' and (policy=='leave_first' or c['seen']>=c['need']) and not c['left'] and m not in NIGHT:
                c['left']=True; out['moves']+=1; base+=1; h=d=0; built=0; survived=0; log.append((t,'player moves away'))
            if m==c['at'] and t>=c['skip']:                        # one visit per night
                if c['n']<c['need']:
                    c['n']+=1; c['first']=c['first'] or t; c['marks'].append(MARK[c['f']][c['n']-1]); c['at']=r.choice(NIGHT); log.append((t,f"{c['f']} mark the base: {c['marks'][-1]}")); c['skip']=t+DAY-m
                else:
                    if c['left']: out['escaped']+=1; log.append((t,f"{c['f']} raid an empty house")); case=None; cd=t+20
                    else: raid(t,c['f'],'warned' if c['seen'] else 'unseen',t-c['first']); case=None
            continue
        k=tier(h,d)
        if not k or t<cd or not home or r.random()>chance(k,h,d): continue
        s=stage(day)
        if s=='EARLY': k='SMALL'
        elif s=='STONE' and k=='LARGE': k='MEDIUM'
        f=faction(k,s,r.random())
        if grudge and survived>=RULES['grudge'] and s in('IRON','ADVANCED'): f='NAMED' if r.random()<(.35 if s=='ADVANCED' else .15) else 'HUNTER'
        if not marks or r.random()<RULES['ambush'][f]: raid(t,f,'ambush')
        else: case=dict(f=f,n=0,need=RULES['visits'][f],marks=[],seen=0,left=False,first=None,at=r.choice(NIGHT),skip=0)
    return out,log
CASES=dict(today=dict(marks=False),ignore=dict(),ignore_grudge=dict(grudge=True),leave_last=dict(policy='leave_last',grudge=True),leave_first=dict(policy='leave_first',grudge=True))
def row(a):
    name,n=a; R=[play(s,**CASES[name])[0] for s in range(n)]; S=lambda k:sum(x[k] for x in R); q=max(1,S('raids')); L=sorted(v for x in R for v in x['lead']); F={}
    for x in R:
        for k,v in x['fac'].items(): F[k]=F.get(k,0)+v
    return f"{name:14} raids {S('raids')/n:4.1f} | no warning {S('ambush')/n:4.1f} | warned+seen {S('warned')/n:4.1f} | warned, missed it {S('unseen')/n:4.1f} | raided an empty house {S('escaped')/n:3.1f} | warning median {st.median(L) if L else 0:.0f} min, shortest tenth {L[len(L)//10] if L else 0} | first raid day {st.median([x['first'] for x in R if x['first'] is not None]):.1f} | "+' '.join(f'{k} {v/q:.0%}' for k,v in sorted(F.items()))
def table(n):
    from multiprocessing import Pool
    print(f'{n} players x 30 Minecraft days (10 real hours each); counts are per player')
    with Pool(len(CASES)) as p:
        for x in p.imap(row,[(k,n) for k in CASES]): print(x)
if __name__=='__main__': table(int(sys.argv[1]) if len(sys.argv)>1 else 2000)
