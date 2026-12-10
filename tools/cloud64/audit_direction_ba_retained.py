import csv, hashlib, json, sys, subprocess
from pathlib import Path
from compare_w11_pair import compare
BASE="1fc9422ed8a728f9e664d9d169e04f0ffc56e770"
CANDIDATE="db7eaabc72369f46ec78d4e2cc9dac23b16f410d"
FIXTURE="afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc"
EXPECTED={
"candidate":("3f62d0221750bbab12f702e27ab5c0be016e625f070d0ccd1bf54610e2963c64","9ddbabb5ea6b69a8a8b25a4face49624a27adb2e0e79db0610f057e432409e98","1b6037168e0dd1645050ff25f8fc5bd6c13dd7c651db6091a0e3d812d4edf53d","ac60ec3b0fa6765e8bdf80d8e6470b057d61b1e7e405d681a48338f0d1902154","c1363ebf85c4556eb657e1d67babb501522a7421e65638f6349d4b1354ef102b"),
"control":("6df6bd46b8e0f74cbfce116dbf55e43da93d58d8e65759f838e9a5f2d9100636","a86c8fc2627dc5deff09cdf4480e50e5f1f9048c6180fe312b3cf9fb42f08ed1","cbeb2b7d6baaf3913181c5ec5fc885d1e5257c1474a83a5ab12315f43ec66c45","d300c20f0c253a9dd8bf9a657e98cec06a20d80c94d1b80d58f550b41c4df3b0","9b08717080e0dd5095416c2c0827f5c66d03dab42a562a9eb9ad8631bf2c3dfe")}
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
roots=list(Path(sys.argv[1]).rglob("pair-summary.json"))
assert len(roots)==1,roots
root=roots[0].parent
out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
actual=compare(root,BASE,CANDIDATE,"BA","w11")
assert actual==json.loads(roots[0].read_text()) and actual["pair_qualified"]
assert actual["control"]["fixture_sha"]==FIXTURE==actual["candidate"]["fixture_sha"]
print("DIRECTION_BA_RECOMPUTED",json.dumps(actual),flush=True)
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
print("RETAINED_DIRECTION_BA_OK",flush=True)
