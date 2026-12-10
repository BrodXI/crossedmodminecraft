#!/usr/bin/env python3
"""Read retained W11 pair artifacts only; reuse strict pair verification, never run a server."""
import csv
import hashlib
import json
from pathlib import Path
import subprocess
import sys
from compare_w11_pair import compare

BASE="1fc9422ed8a728f9e664d9d169e04f0ffc56e770"
CANDIDATE="d610bb17535d1629db586f6729005f1594b0d5e1"
FIXTURE="afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc"
# Independently transcribed from original measured W11_CLOUD_QUALIFIED log receipts.
# JFR, ticks, actors, identity, closed acknowledgement, in that order.
EXPECTED={
 ("AB","control"):("97fa73bd43f66c2cec8570122fbe67f6868804afbcd2c39e4a37fdf65a9ba8be","2ab64577c459bd4e671c7c3fe5bfa3c55bdb7ee881a45afa6abf0da7403970d9","f915f229e55a08523e8783b9116024a1c4e1641837049c88af696a5aa3e1c975","65bf59cdf4fb68607d674a1dd9b370c352b54d61dc486579200e90e4093bff7a","7de3fda499fa78a512b36ff03565f51d5596f32299bcb831601588e0f8130c37"),
 ("AB","candidate"):("bb7e2137590eff3c96f0b2f8345729392b36fb366a10df99aec010d3463402c1","a0a1ec047aa6d15edbd6a80a781b8c66c9e15f65176f2db3911d6f93966980c1","286e20b8bdcdadc756c57d07ab999d2e186a4ad137b637f5b8ca5c2e98ce39d4","14a81df925c1a0f6a08d011720fc69d310f02c8e67475827b4b486396bb00750","503807e64ab9670a5b226b98b346a88856ec69ef33dffb152d3fbd942bccb101"),
 ("BA","candidate"):("671db253040b10053a4789986e288cdea7cdfdae9455c037d6e2b6583f9db9cf","2431f6b62a4f1ee3ba3e48b7a55295f0321301432e3846bc25ed4188c8f57ac3","f84aee8d235bbc59cd87b8f96a6dbb3a6392e706b902fa9ee95c0d7bfdb95491","7507706da1688b267778fdac82402f2eb29696ab1dfac5b70243cece65ea1775","c8ad58c8c30527e075313b46b30d221a539725544b38fc319fc46a9490c8a6e5"),
 ("BA","control"):("670e0eacb500115af2b808523a13c484f9896f20c8b395578b2fcb226131fe72","c050d0649626999af58d380d00042dc7c81bc2b1089c95ac1f03eaf36c4831e3","95e7a930e18f8867a95bae7bcfca4844b28fcc4e6086d58259b40cdef5e97c4c","dc7a1199eb22478d64f463ae752789fda9cd0239dca0eb2dd546f9eb8c24be35","12f8f95a6a4c0aab05c9226b80ed2a466aa684957aba522d33479414bf8dc6b3"),
}
NAMES=("server.jfr","w11-ticks.csv","w11-actors.csv","w11-identity.csv","w11-closed.ack")
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def audit(root,out,order):
    paths=list(root.rglob("pair-summary.json"))
    assert len(paths)==1,paths
    root=paths[0].parent
    prior=json.loads(paths[0].read_text())
    actual=compare(root,BASE,CANDIDATE,order,"w11")
    assert actual==prior and actual["pair_qualified"],"Pair receipt or independent recomputation differs"
    assert actual["control"]["fixture_sha"]==FIXTURE==actual["candidate"]["fixture_sha"]
    print("PAIR_RETAINED_RECOMPUTED",json.dumps(actual),flush=True)
    for arm in ("control","candidate"):
        p=root/arm
        v=json.loads((p/"w11-verdict.json").read_text())
        hashes={n:sha(p/n) for n in NAMES}
        assert tuple(hashes.values())==EXPECTED[order,arm],(order,arm,hashes)
        assert sha(p/"fixture"/"fixture.py")==FIXTURE
        ticks=list(csv.DictReader((p/"w11-ticks.csv").open()))[:480]
        assert len(ticks)==480 and v["actor_tick_denominator"]==30720
        first=int(ticks[0]["epoch_ms"])-round(int(ticks[0]["work_ns"])/1e6)
        last=int(ticks[-1]["epoch_ms"])
        assert first<last and all(int(a["epoch_ms"])<=int(b["epoch_ms"]) for a,b in zip(ticks,ticks[1:]))
        marker="NATIVE_LAND_NODE_CACHE_HIT_APPLIED: exact native miss factory retained"
        log=(p/"latest.log").read_text(errors="replace")
        hits=[l for l in log.splitlines() if marker in l]
        assert bool(hits)==(arm=="candidate"),(order,arm,"Runtime transform marker mismatch")
        assert "NATIVE_LAND_NODE_CACHE_HIT_DISABLED" not in log
        print("PAIR_ARM_RECEIPT",json.dumps(dict(order=order,arm=arm,source=actual[arm]["sha"],fixture=FIXTURE,
               hashes=hashes,epoch_start_ms=first,epoch_end_ms=last,applied_marker=hits,frames=480,
               raw_probe_units=sum(int(t["probe_units"]) for t in ticks),
               raw_planner_admits=sum(int(t["planner_admits"]) for t in ticks),
               allocation_bytes_per_tick=v["mean_server_thread_alloc_bytes_per_tick"])),flush=True)
        dest=out/f"{order}-{arm}.tsv"
        with dest.open("w") as f:
            subprocess.run(["java",str(Path(__file__).with_name("W11ProfileSummary.java")),str(p/"server.jfr"),str(first),str(last)],stdout=f,check=True)
        selected=("net.minecraft.util.math.BlockPos","net.minecraft.util.math.BlockPos$Mutable","net.minecraft.util.shape.FractionalDoubleList")
        lines=dest.read_text().splitlines()
        totals={};stacks={};cpu={}
        for line in lines:
            a=line.split("\t")
            if a[0]=="TYPE_TOTAL": totals[a[1]]=int(a[2])
            elif a[0]=="TYPE_STACK": stacks[a[1]]=stacks.get(a[1],0)+int(a[2])
        assert totals==stacks and totals,"Incomplete type x stack attribution"
        window=next(l for l in lines if l.startswith("JFR_WINDOW "))
        total=int(window.split("allocation_weight=")[1].split()[0])
        assert sum(totals.values())==total and total>0
        print("PROFILE_ARM",order,arm,window,flush=True)
        for line in lines:
            if line.startswith(("ALLOCATION_TYPE\t","TYPE_TOTAL\t","CATEGORY\t")):
                if line.startswith("TYPE_TOTAL\t") and not any(t in line for t in (*selected,"LandPathNodeMaker$$Lambda","RegularEnumSet","Iterators$ArrayItr")):continue
                print(line)
            elif line.startswith(("LEAF\t","INCLUSIVE\t")) and any(t in line for t in ("PathNodeTypeCache.compute","LandPathNodeMaker.getFeetY","LandPathNodeMaker.getNodeType","VoxelShape.isEmpty","LandPathNodeMaker.method_57086")):print(line)
        for typ in sorted(totals):
            if typ in selected or "LandPathNodeMaker$$Lambda" in typ:
                for line in [l for l in lines if l.startswith("TYPE_STACK\t"+typ+"\t")][:10]: print(line)
        for site in ("PathNodeTypeCache.compute","LandPathNodeMaker.getFeetY","LandPathNodeMaker.getNodeType","VoxelShape.isEmpty","LandPathNodeMaker.method_57086"):
            for line in [l for l in lines if l.startswith("NATIVE_CPU_STACK "+site+"\t")][:5]:print(line)
        print("PAIR_ARM_PROFILE_OK",order,arm,"full_stack_sha256",sha(dest),flush=True)
if __name__=="__main__":
    out=Path(sys.argv[3]);out.mkdir(parents=True,exist_ok=True)
    audit(Path(sys.argv[1]),out,"AB")
    audit(Path(sys.argv[2]),out,"BA")
    print("RETAINED_PAIR_STACK_AUDIT_OK",flush=True)
