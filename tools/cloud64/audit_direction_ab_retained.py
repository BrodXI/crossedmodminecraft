import csv, hashlib, json, sys, subprocess
from pathlib import Path
from compare_w11_pair import compare
BASE="1fc9422ed8a728f9e664d9d169e04f0ffc56e770"
CANDIDATE="db7eaabc72369f46ec78d4e2cc9dac23b16f410d"
FIXTURE="afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc"
EXPECTED={
"control":("b5384e4ff13acb189279d81b3ab24565def0c6e3858f45e50bee20c5276d1222","d5788febde42e38bfa8510583cb3fa90dd09b5dc2ea88b5f3abcbc505e457bb5","85a9b956bca09513f70f0eb5746ac7715ede823ec424fc40f667c33ccca711e3","410f782b1e3cf23aa7697fd45fff6edbea983a6c31e3926a1c393ecc07b8d826","fcb7b0163b02525e4ccbfd40d533429ff930152353284674280e77ccd8339f87"),
"candidate":("d6c5a83c34d9e286fe33bb94fcb1b10e34bb453576e57f6b6131fb5c546ea94c","931ffa0786b8d35e52a8756c1c2cf684c07818dccf8427755703b78b688f3baf","5147f11c9e2586478a2faec276ba26c946cfa4ff710d2d64a4b443c8300b284c","8b3480898de564c303845e81f86dab4259c0f6a01363a6a5394c2c9737e64d87","741ed1bfc3f2a47dab97a1f137563a003915418f754e5b9a5c44d0ab449ed800")}
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
roots=list(Path(sys.argv[1]).rglob("pair-summary.json"))
assert len(roots)==1,roots
root=roots[0].parent
out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
actual=compare(root,BASE,CANDIDATE,"AB","w11")
assert actual==json.loads(roots[0].read_text()) and actual["pair_qualified"]
assert actual["control"]["fixture_sha"]==FIXTURE==actual["candidate"]["fixture_sha"]
print("DIRECTION_AB_RECOMPUTED",json.dumps(actual),flush=True)
for arm in ("control","candidate"):
    p=root/arm
    names=("server.jfr","w11-ticks.csv","w11-actors.csv","w11-identity.csv","w11-closed.ack")
    hashes={n:sha(p/n) for n in names}
    assert tuple(hashes.values())==EXPECTED[arm],(arm,hashes)
    assert sha(p/"fixture"/"fixture.py")==FIXTURE
    v=json.loads((p/"w11-verdict.json").read_text())
    ticks=list(csv.DictReader((p/"w11-ticks.csv").open()))[:480]
    ids=list(csv.DictReader((p/"w11-identity.csv").open()))
    assert len(ticks)==480 and len(ids)==64 and len({r["uuid"] for r in ids})==64
    assert v["actor_tick_denominator"]==30720 and all(int(b["tick"])==int(a["tick"])+1 for a,b in zip(ticks,ticks[1:]))
    assert all(int(r["requests"])==int(r["admitted"])+int(r["denied"]) for r in ids)
    assert max(int(t["planner_admits"]) for t in ticks)<=4 and max(int(t["probe_units"]) for t in ticks)<=32
    blocked=[int(r["slot"]) for r in ids if int(r["requests"])>0 and int(r["admitted"])==0]
    assert blocked==[]
    log=(p/"latest.log").read_text(errors="replace")
    marker="NATIVE_DIRECTION_INDEX_APPLIED: two native horizontal loops retain actual backing array and callback bodies"
    hits=[l for l in log.splitlines() if marker in l]
    assert bool(hits)==(arm=="candidate") and "NATIVE_DIRECTION_INDEX_DISABLED" not in log,(arm,hits)
    first=int(ticks[0]["epoch_ms"])-round(int(ticks[0]["work_ns"])/1e6)
    last=int(ticks[-1]["epoch_ms"])
    assert first<last
    print("DIRECTION_ARM_RECEIPT",json.dumps(dict(arm=arm,sha=actual[arm]["sha"],hashes=hashes,applied=hits,frames=480,ids=64,requesters=sum(int(r["requests"])>0 for r in ids),never_admitted=blocked,planner_peak=max(int(t["planner_admits"]) for t in ticks),probe_peak=max(int(t["probe_units"]) for t in ticks),first=first,last=last,ascent=v["ascent_diagnostics"])),flush=True)
    dest=out/(arm+"-profile.tsv")
    with dest.open("w") as f:
        subprocess.run(["java",str(Path(__file__).with_name("W11ProfileSummary.java")),str(p/"server.jfr"),str(first),str(last)],stdout=f,check=True)
    lines=dest.read_text().splitlines()
    totals={};stacks={}
    for line in lines:
        a=line.split("\t")
        if a[0]=="TYPE_TOTAL":totals[a[1]]=int(a[2])
        elif a[0]=="TYPE_STACK":stacks[a[1]]=stacks.get(a[1],0)+int(a[2])
    assert totals and totals==stacks
    relevant=[l for l in lines if l.startswith("TYPE_STACK\t") and ("Iterators$ArrayItr" in l or "AbstractIndexedListIterator" in l)]
    print("DIRECTION_ITERATOR_ATTRIBUTION",json.dumps(dict(arm=arm,stacks=relevant,profile_sha256=sha(dest))),flush=True)
print("RETAINED_DIRECTION_AB_OK",flush=True)
