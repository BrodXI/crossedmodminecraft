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
CANDIDATE="e56471e82ff5b4e7fa39875e1546c82b03a80a7c"
FIXTURE="afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc"
# Independently transcribed from original measured W11_CLOUD_QUALIFIED log receipts.
# JFR, ticks, actors, identity, closed acknowledgement, in that order.
EXPECTED={
 ("AB","control"):("c495032de294c340060ff5427b1bc2567ab8cb1148f8446b3313bb8908bb9a47","88b9a99ce294ea91fcd2b7e13500833d6c26539692b4b67aaecc77cf1b09ac20","1d7ab7d0b43c36e7ed778f428c58b140141c061428e0efc721c39956f78b6873","7836b9bb1a4105224ba411e5a9654e2d1b28f98daa9d37bb481c41273a069c57","d50eea539f9059c34a0bca96f2a97913a35e479ae16b081d7c00429f1036fd0f"),
 ("AB","candidate"):("e1a7bbc8b142881a3cac8173b60e9dea21a81e8bd8a3902581e817be989f62b4","ba3daf27a072605a4629bed9853603eabaaea647fafb6888bc8941c19bf3a569","00a855fc0b28d9060b24e337a764fee90a00ba0ef82216aa547af6b90a55082a","82179c527cc2fe39a38674fafe3cb4580ab25d502c2a473f04c3113683b2a1aa","27c2adbaa95f5eb30d4679153ed4523e1923cae4e07ef30752b4905008ed3e68"),
 ("BA","candidate"):("ef2f376e7b1424aa09869e236571ee0ccd32e020eccdd6baf53747f797bea35b","dead88e8107cccb93f883d293501e8be5ad8265462d75a9695910a46ad54393e","bf5aec1f02414b3964f471e3197b2be9cd6f756ce7d9348d795eb3f2fb6cca85","a2ec5f8567b4957b44cd3676fe7d47cc16de7af6ffa4701759da221cb65f974e","202a140279faf351f1800e7966e32c3fb2537688753081184c2eb1b7a003b137"),
 ("BA","control"):("cb5f4aa4db4381c68d25dc15828a03d75dc883bfd7212ffcb0d597580f29610c","b92625a237eb0b5517935d7ca5f8f969385c69fb40c36e0aa378b73a835320d7","bbab76094e855483d68d3aa8c9a9414b17d048be2f01e9eba9ab8631f0c07b5c","654826255059d6f927adf67614db60fe020f3fc3ca26076f533b17a423bfd939","b1b7b027dc09f2579495f2d822e73c2b165a910bdca55e6e4e6bd6a76645cd29"),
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
        marker="NATIVE_SIMPLE_VOXEL_SCALAR_APPLIED: exact positive dimension division; native invalid dimension fallback"
        log=(p/"latest.log").read_text(errors="replace")
        hits=[l for l in log.splitlines() if marker in l]
        assert bool(hits)==(arm=="candidate"),(order,arm,"Runtime transform marker mismatch")
        assert "NATIVE_SIMPLE_VOXEL_SCALAR_DISABLED" not in log
        print("PAIR_ARM_RECEIPT",json.dumps(dict(order=order,arm=arm,source=actual[arm]["sha"],fixture=FIXTURE,
               hashes=hashes,epoch_start_ms=first,epoch_end_ms=last,applied_marker=hits,frames=480,
               raw_probe_units=sum(int(t["probe_units"]) for t in ticks),
               raw_planner_admits=sum(int(t["planner_admits"]) for t in ticks),
               allocation_bytes_per_tick=v["mean_server_thread_alloc_bytes_per_tick"])),flush=True)
        with (p/"w11-identity.csv").open() as census:
            reader=csv.DictReader(census); fields=reader.fieldnames; rows=list(reader)
        assert len(rows)==64 and len({r["uuid"] for r in rows})==64
        assert all(int(r["requests"])==int(r["admitted"])+int(r["denied"]) for r in rows)
        blocked=[r for r in rows if int(r["requests"])>0 and int(r["admitted"])==0]
        assert sorted(int(r["slot"]) for r in blocked)==sorted(v["ascent_diagnostics"]["never_admitted_slots"])
        assert [int(r["slot"]) for r in blocked]==([34] if (order,arm)==("AB","candidate") else [])
        slot34=next(r for r in rows if int(r["slot"])==34)
        print("SCALAR_ACTOR_CENSUS",json.dumps(dict(order=order,arm=arm,fields=fields,
                requests=sum(int(r["requests"]) for r in rows),denials=sum(int(r["denied"]) for r in rows),
                never_admitted=blocked,slot34=slot34,first_last_request_fields=any("first_request" in x or "last_request" in x for x in fields))),flush=True)
        with (p/"w11-actors.csv").open() as af:
            reader=csv.DictReader(af); actor_fields=reader.fieldnames
            frames=[r for r in reader if int(r["slot"])==34][:480]
        assert len(frames)==480 and all(r["tick"]==t["tick"] for r,t in zip(frames,ticks))
        # Position and unresolved world-tick evidence only; the observer has
        # no per-actor per-frame request events. Never infer continuous starvation.
        since=int(slot34["unresolved_denied_since"])
        idx=next((i for i,t in enumerate(ticks) if int(t["tick"])==since),None)
        print("SCALAR_SLOT34_POSITION",json.dumps(dict(order=order,arm=arm,actor_fields=actor_fields,
                first_tick=int(ticks[0]["tick"]),last_tick=int(ticks[-1]["tick"]),
                unresolved_world_tick=since,matching_frame=idx,
                first=frames[0],last=frames[-1],at_unresolved_tick=frames[idx] if idx is not None else None,
                per_actor_request_frames_available=False)),flush=True)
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
        fractional="net.minecraft.util.shape.FractionalDoubleList"
        fractional_lines=[l for l in lines if l.startswith("TYPE_STACK\t"+fractional+"\t")]
        fractional_total=totals.get(fractional,0)
        assert sum(int(l.split("\t")[2]) for l in fractional_lines)==fractional_total
        sites=[l for l in fractional_lines if all(x in l for x in ("SimpleVoxelShape.getPointPositions","VoxelShape.getPointPosition","VoxelShape.getMax","LandPathNodeMaker.getFeetY"))]
        site_weight=sum(int(l.split("\t")[2]) for l in sites)
        print("SCALAR_FRACTIONAL_ATTRIBUTION",json.dumps(dict(order=order,arm=arm,
                class_weight=fractional_total,site_weight=site_weight,site_samples=sum(int(l.split("\t")[3]) for l in sites),
                class_samples=sum(int(l.split("\t")[3]) for l in fractional_lines),total_weight=total,
                class_per_tick=fractional_total/480,site_per_tick=site_weight/480)),flush=True)
        for l in fractional_lines:print("SCALAR_FRACTIONAL_STACK",l,flush=True)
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
    print("RETAINED_SCALAR_PAIR_STACK_AUDIT_OK",flush=True)
