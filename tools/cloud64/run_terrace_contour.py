#!/usr/bin/env python3
"""Read-only bounded terrace contour census after the original 480th frame."""
import collections
import csv
import json
import math
import shutil
import sys
import run_w11 as w11
import run_terrace64_bounded as bounded

METHOD = r'''
    private static void snapshotContour(ServerWorld world, NamedCrewCrossedEntity mob) {
        // No chunk tickets or world edits. Snapshot after the final measured
        // tick's positions/timing are recorded; never use observer TPS as a gate.
        var stands = new java.util.HashMap<net.minecraft.util.math.BlockPos,Double>();
        int loaded=0,unloaded=0;
        for(int x=-8;x<=104;x++) for(int z=-48;z<=48;z++){
            if(!world.isChunkLoaded(net.minecraft.util.math.ChunkPos.toLong(x>>4,z>>4))){
                unloaded++;continue;
            }
            loaded++;
            for(int y=66;y<=128;y++){
                var pos=new net.minecraft.util.math.BlockPos(x,y,z);
                if(!com.branrod.crossednomad.util.CrossedNavigationHelper.isValidGroundPos(world,pos))continue;
                double standY=com.branrod.crossednomad.util.CrossedTerrainGeometry.findStandY(world,pos,mob.getWidth());
                if(Double.isFinite(standY))stands.put(pos,standY);
            }
        }
        try(var out=Files.newBufferedWriter(Path.of("terrace-contour.tsv"),StandardOpenOption.CREATE_NEW)){
            out.write("bounds\t-8\t104\t-48\t48\t66\t128\t"+loaded+"\t"+unloaded);out.newLine();
            for(var entry:stands.entrySet()){
                var from=entry.getKey();double sy=entry.getValue();
                out.write("stand\t"+from.getX()+"\t"+from.getY()+"\t"+from.getZ()+"\t"+sy);out.newLine();
                for(var dir:net.minecraft.util.math.Direction.Type.HORIZONTAL)
                    for(int dy=-1;dy<=1;dy++){
                        var to=from.offset(dir).add(0,dy,0);
                        Double ty=stands.get(to);
                        if(ty==null||Math.abs(ty-sy)>1.001)continue;
                        double h=mob.getHeight()-0.02D,r=mob.getWidth()*0.5D-0.01D;
                        double x=from.getX()+0.5D,z=from.getZ()+0.5D,y=Math.max(sy,ty)+0.01D;
                        var high=new net.minecraft.util.math.Box(x-r,y,z-r,x+r,y+h,z+r);
                        var low=new net.minecraft.util.math.Box(x-r,sy+0.01D,z-r,x+r,sy+0.01D+h,z+r);
                        double dx=to.getX()-from.getX(),dz=to.getZ()-from.getZ();
                        var dest=new net.minecraft.util.math.Box(x+dx-r,ty+0.01D,z+dz-r,x+dx+r,ty+0.01D+h,z+dz+r);
                        if(world.getBlockCollisions(mob,high.stretch(dx,0,dz)).iterator().hasNext()
                           ||world.getBlockCollisions(mob,low.stretch(0,y-sy-0.01D,0)).iterator().hasNext()
                           ||world.getBlockCollisions(mob,dest.stretch(0,y-ty-0.01D,0)).iterator().hasNext())continue;
                        out.write("edge\t"+from.getX()+"\t"+from.getY()+"\t"+from.getZ()+"\t"
                                  +to.getX()+"\t"+to.getY()+"\t"+to.getZ());out.newLine();
                    }
            }
        }catch(IOException ex){throw new IllegalStateException("Contour snapshot failed",ex);}
    }
'''

def patches():
    paths,sites=bounded.patches()
    p=w11.AI/"W11PerfTelemetry.java"
    paths[p]=w11.once(paths[p],"    private W11PerfTelemetry() {}",
        "    private W11PerfTelemetry() {}\n"+METHOD)
    paths[p]=w11.once(paths[p],"        startedNanos = 0;",
        "        if (f==MATCHED_TICKS-1 && SEEN[0] instanceof NamedCrewCrossedEntity named) snapshotContour(world,named);\n        startedNanos = 0;")
    return paths,dict(sites,diagnostic_only=True,contour_scope="loaded dry stand geometry only; cardinal 1-block transitions; no route authorization")

def summarize(runtime,fixture_dir):
    result=bounded.summarize(runtime,fixture_dir)
    path=runtime/"terrace-contour.tsv"
    w11.check(path.is_file(),"Missing final loaded contour snapshot")
    shutil.copy2(path,w11.EVIDENCE/path.name)
    stands={}; edges=collections.defaultdict(list); bounds=None
    for line in path.open():
        a=line.strip().split("\t")
        if a[0]=="bounds": bounds=list(map(int,a[1:]))
        elif a[0]=="stand": stands[tuple(map(int,a[1:4]))]=float(a[4])
        elif a[0]=="edge": edges[tuple(map(int,a[1:4]))].append(tuple(map(int,a[4:7])))
        else: raise ValueError("Unknown contour row")
    w11.check(bounds is not None and stands and all(k in stands and all(v in stands for v in vs) for k,vs in edges.items()),"Invalid contour graph")
    with (runtime/"w11-ticks.csv").open() as f: ticks=list(csv.DictReader(f))[:480]
    with (runtime/"w11-actors.csv").open() as f: actors=[r for r in csv.DictReader(f) if r["tick"]==ticks[-1]["tick"]]
    w11.check(len(actors)==64 and len({r["slot"] for r in actors})==64,"Missing final original actors")
    goal=tuple(float(ticks[-1]["player_"+k]) for k in "xyz")
    # Reverse directed BFS from actual final six- and ten-block regions.
    reverse=collections.defaultdict(list)
    for u,vs in edges.items():
        for v in vs: reverse[v].append(u)
    def bfs(radius):
        seeds=[s for s,y in stands.items() if math.dist((s[0]+.5,y,s[2]+.5),goal)<=radius]
        distance=dict.fromkeys(seeds,0); next_step={}; q=collections.deque(seeds)
        while q:
            v=q.popleft()
            for u in reverse[v]:
                if u not in distance:
                    distance[u]=distance[v]+1;next_step[u]=v;q.append(u)
        return distance,next_step
    d6,n6=bfs(6);d10,n10=bfs(10)
    out=[]
    for a in actors:
        p=tuple(float(a[k]) for k in "xyz")
        base=tuple(math.floor(v) for v in p)
        # Match actual footprint overlap, not arbitrary distant snap.
        starts=[s for s in stands if abs(s[0]+.5-p[0])<=.7999 and abs(s[2]+.5-p[2])<=.7999 and abs(stands[s]-p[1])<=.125]
        start=min(starts,key=lambda s:d10.get(s,10**9)) if starts else None
        route=[]; v=start
        if v in d10:
            route.append(v)
            while v in n10: v=n10[v]; route.append(v)
        record={"slot":int(a["slot"]),"pos":p,"base":base,"overlap_start":start,"distance6":min((d6[s] for s in starts if s in d6),default=None),"distance10":d10.get(start),"route":route[::max(1,len(route)//12)]+([route[-1]] if route else [])}
        out.append(record)
        print("TERRACE_CONTOUR_ACTOR",json.dumps(record),flush=True)
    receipt={"sha256":w11.cloud.sha(path.read_bytes()),"bounds":bounds,"stands":len(stands),"edges":sum(map(len,edges.values())),"final_runner":goal,"connected6":sum(r["distance6"] is not None for r in out),"connected10":sum(r["distance10"] is not None for r in out),"actor_rows":out,"diagnostic_only":True,"note":"Geometric candidate routes only; no native path, dynamic crowd, cost, jump timing or mutation authority certified; unloaded/out-of-bounds routes unknown."}
    (w11.EVIDENCE/"terrace-contour-summary.json").write_text(json.dumps(receipt,indent=2))
    print("TERRACE_CONTOUR_SUMMARY",json.dumps({k:v for k,v in receipt.items() if k!="actor_rows"}),flush=True)
    result["contour_diagnostic"]=receipt
    return result

if __name__=="__main__":
    if "--verify-only" in sys.argv:
        w11.verify_checked_out_source()
        compile(bounded.stage_fixture(bounded.original()),"locked_terrace","exec")
        _,sites=patches();print("CONTOUR_ANCHORS",json.dumps(sites),flush=True)
    else:
        w11.run(fixture_source=bounded.original(),fixture_stage=bounded.stage_fixture,
            observer_patches=patches,summarizer=summarize,fixture_lock=bounded.LOCK,
            source_verifier=w11.verify_checked_out_source)
