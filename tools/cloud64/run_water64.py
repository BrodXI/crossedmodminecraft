#!/usr/bin/env python3
"""Independent 480-tick water/shore qualification using W11's measured lifecycle."""
import argparse
import json
import math
from pathlib import Path
import statistics
import subprocess

import run_w11 as w

SOURCE = "c00cf35d11a194b072af1240c7361c17e839d61c"
FIXTURE = Path(__file__).parent / "water64" / "fixture.py"
FIXTURE_SHA = "2301abafddb0c774804659856be8b7a6bafc6a1529d8caec8f50ef2b3bfbb57a"
original_stage = w.stage_telemetry

def verify_source():
    locked = {"src":"ea7be23b2f5716118ba79554e791872bcd460e8c","build.gradle":"c41741151989ef572ff602e2d72e67a1f5c92ce4","settings.gradle":"90780887c8e735098d33b1eb1481038a28c5890c","gradle.properties":"fb8629ae74ea25389894c2e56c76ee399fab62d0","gradle":"d3f1a91173103c4364d6f9a706279624d12926ed","gradlew":"b9bb139f790567973216cd313e69ae65789c3754"}
    for path, expected in locked.items():
        actual = subprocess.check_output(["git","rev-parse","HEAD:"+path],cwd=w.ROOT,text=True).strip()
        w.check(actual==expected,"Production/build tree differs from "+SOURCE+": "+path)
    # The existing cloud workflow chmods gradlew before launching. Its bytes,
    # and every production/build tree's bytes, still must match.
    subprocess.run(["git","-c","core.filemode=false","diff","--exit-code","HEAD","--",*locked],cwd=w.ROOT,check=True)
    w.check(w.cloud.sha(FIXTURE.read_bytes()) == FIXTURE_SHA, "Water fixture lock mismatch")

def stage_fixture(_):
    verify_source()
    return FIXTURE.read_text(encoding="utf8")

def stage_telemetry(source):
    s = original_stage(source)
    replace = w.once
    s = replace(s, "p.getX()-30.5", "p.getX()-15.5")
    s = replace(s, "p.getY()-84", "p.getY()-77")
    s = replace(s, "private static int reversals;", """private static int reversals;
    private static boolean diveStarted, diveComplete, shoreJump, landed;
    private static final boolean[] PW = new boolean[MAX], PS = new boolean[MAX];
    private static final double[] PD = new double[MAX];
    private static final boolean[][] WET = new boolean[MAX][N], SWIM = new boolean[MAX][N];
    private static final double[][] DEPTH = new double[MAX][N];""")
    s = replace(s, '        if (forward && p.getX() >= 95.0) { carpet(server,"player V7P0 move backward"); forward=false; reversals++; }\n        else if (!forward && p.getX() <= 48.0) { carpet(server,"player V7P0 move forward"); forward=true; reversals++; }',
    '''        // Genuine vanilla input: sprinting suppresses water gravity. Let
        // the runner sink with sprint released until its eyes are submerged,
        // then sprint again to engage the actual Minecraft swimming pose.
        if (!diveStarted && p.isTouchingWater()) {
            carpet(server,"player V7P0 unsprint"); diveStarted=true;
        }
        if (diveStarted && !diveComplete && p.isSubmergedInWater()) {
            carpet(server,"player V7P0 sprint"); diveComplete=true;
        }
        if (!shoreJump && p.getX() >= 43.0) {
            carpet(server,"player V7P0 jump continuous"); shoreJump=true;
        }
        if (shoreJump && !landed && p.getX() >= 51.0 && p.isOnGround() && !p.isTouchingWater()) {
            carpet(server,"player V7P0 stop");
            carpet(server,"player V7P0 sprint");
            carpet(server,"player V7P0 move forward");
            carpet(server,"player V7P0 jump continuous");
            landed=true;
        }
        // Reverse by turning and running forward, as a real runner would.
        // Sprint-jumps use vanilla movement and help escape melee contact.
        if (landed && forward && p.getX() >= 76.0) { forward=false; reversals++; }
        else if (landed && !forward && p.getX() <= 58.0) { forward=true; reversals++; }
        // Correct ordinary collision/attack drift through look input only.
        // After landing, respond every tick to lateral position and momentum.
        // Velocity is observed, never set. No position or physics overrides.
        if (landed || frames % 4 == 0) {
            double lateral = landed ? Math.max(-4.0, Math.min(4.0, (0.5-p.getZ())/0.7 - 5.0*p.getVelocity().z)) : Math.max(-2.0, Math.min(2.0, (0.5-p.getZ())/1.5));
            double dz = 8.0*lateral;
            double dy = shoreJump && !landed ? Math.hypot(8.0,dz)*Math.tan(Math.toRadians(20.0)) : 0.0;
            // Carpet 1.4.147's numeric RotationArgument path forwards Vec2
            // pitch/yaw in reverse order. Its coordinate lookAt uses EYES.
            carpet(server,String.format(java.util.Locale.ROOT,"player V7P0 look at %.3f %.3f %.3f",
                    p.getX()+(forward ? 8.0 : -8.0),p.getEyeY()+dy,p.getZ()+dz));
        }''')
    s = replace(s, "        SURVIVAL[f] = p.interactionManager.getGameMode() == GameMode.SURVIVAL;",
        """        SURVIVAL[f] = p.interactionManager.getGameMode() == GameMode.SURVIVAL;
        PW[f] = p.isTouchingWater(); PS[f] = p.isSwimming();
        PD[f] = p.getFluidHeight(net.minecraft.registry.tag.FluidTags.WATER);""")
    s = replace(s, "            double dx = X[f][i] - PX[f]", """            WET[f][i] = named.isTouchingWater();
            SWIM[f][i] = named.getMoveControl() instanceof CrossedGroundMoveControl control && control.isSwimPursuitActive();
            DEPTH[f][i] = named.getFluidHeight(net.minecraft.registry.tag.FluidTags.WATER);
            double dx = X[f][i] - PX[f]""")
    s = replace(s, "        startedNanos = 0;", """        startedNanos = 0;
        if (frames == MATCHED_TICKS) { dump(); active=false; finished=true; }""")
    s = replace(s, 'ticket_admit_max_age\\n");', 'ticket_admit_max_age,player_wet,player_swim,player_fluid_height\\n");')
    s = replace(s, 'ground,dist\\n");', 'ground,dist,wet,swim,fluid_height\\n");')
    s = replace(s, '+TICKET_ADMIT_MAX_AGE[f]+"\\n");', '+TICKET_ADMIT_MAX_AGE[f]+","+PW[f]+","+PS[f]+","+PD[f]+"\\n");')
    s = replace(s, '+DIST[f][i]+"\\n");', '+DIST[f][i]+","+WET[f][i]+","+SWIM[f][i]+","+DEPTH[f][i]+"\\n");')
    return s

def summarize(runtime, fixture_dir):
    ticks, actors, ids = w.closed(runtime)
    check = w.check
    witness = json.loads((fixture_dir/"summary-unprofiled-post.json").read_text())
    check(witness["initial"] == witness["final"] and len(set(witness["initial"])) == 64, "Original UUID lifecycle mismatch")
    check([r["uuid"] for r in ids] == [w.rcon_uuid(x) for x in witness["initial"]], "Observer UUID mismatch")
    check(len(ticks)==480 and len(actors)==30720, "Exact 480 frame window required")
    ix = [int(r["tick"]) for r in ticks]
    check(ix == list(range(ix[0],ix[0]+480)), "Nonconsecutive ticks")
    check(all(int(r["named_count"])==64 and int(r["bad_identity"])==0 and r["survival"]=="true" for r in ticks), "Identity or Survival failed")
    check(all(0<=int(r["planner_admits"])<=4 and 0<=int(r["probe_units"])<=32 for r in ticks), "Global cap violated")
    check(all(int(r["slot"])==i and abs(float(r["initial_x"])-(.5+(i%8)*1.1))<=.25 and abs(float(r["initial_y"])-77)<=.2 and abs(float(r["initial_z"])-(-4.5+(i//8)*1.1))<=.25 for i,r in enumerate(ids)), "Spawn geometry changed")
    xyz = lambda r, pre="": tuple(float(r[pre+s]) for s in ("x","y","z"))
    pos = [xyz(r,"player_") for r in ticks]
    wet = [r["player_wet"]=="true" for r in ticks]
    swim = [r["player_swim"]=="true" for r in ticks]
    depth = [float(r["player_fluid_height"]) for r in ticks]
    enter = next((i for i,v in enumerate(wet) if v),480)
    exit_tick = next((i for i in range(enter+1,480) if not wet[i] and ticks[i]["player_ground"]=="true" and pos[i][0]>=50),480)
    phase_names = ["approach","water","shore"]
    phases = {name:{"ticks":0,"near10_pairs":0,"near6_pairs":0,"wet_actor_pairs":0,"swim_actor_pairs":0,"dry_shore_actor_pairs":0} for name in phase_names}
    phase = lambda i: "approach" if i<enter else "water" if i<exit_tick else "shore"
    per_actor = [{"slot":i,"uuid":r["uuid"],"near10_ticks":0,"near6_ticks":0,"wet_ticks":0,"swim_ticks":0,"first_wet_tick":None,"first_shore_after_wet":None,"max_fluid_height":0.0,"min_y":1000.0,"travel":0.0,"max_tick_step":0.0} for i,r in enumerate(ids)]
    previous = [xyz(r,"initial_") for r in ids]
    per_tick=[]
    for f,r in enumerate(ticks):
        ph=phases[phase(f)]
        ph["ticks"]+=1
        frame={"tick":ix[f],"phase":phase(f),"near10":0,"near6":0,"wet":0,"swim":0,"shore":0}
        for i in range(64):
            a=actors[f*64+i]; v=per_actor[i]
            check(int(a["slot"])==i and int(a["tick"])==ix[f], "Misordered actor frame")
            p=xyz(a); d=float(a["dist"])
            check(math.isfinite(d) and abs(math.dist(p,pos[f])-d)<1e-6 and p[1]>=72.9, "Invalid actor position/distance")
            step=math.dist(previous[i],p); previous[i]=p
            v["travel"]+=step; v["max_tick_step"]=max(v["max_tick_step"],step); v["min_y"]=min(v["min_y"],p[1])
            v["max_fluid_height"]=max(v["max_fluid_height"],float(a["fluid_height"]))
            for radius in (6,10):
                hit=d<=radius
                ph[f"near{radius}_pairs"]+=hit; v[f"near{radius}_ticks"]+=hit; frame[f"near{radius}"]+=hit
            aw=a["wet"]=="true"; asw=a["swim"]=="true"
            ph["wet_actor_pairs"]+=aw; ph["swim_actor_pairs"]+=asw
            v["wet_ticks"]+=aw; v["swim_ticks"]+=asw; frame["wet"]+=aw; frame["swim"]+=asw
            if aw and v["first_wet_tick"] is None: v["first_wet_tick"]=f
            shore=not aw and a["ground"]=="true" and p[0]>=50 and p[1]>=76.9
            ph["dry_shore_actor_pairs"]+=shore; frame["shore"]+=shore
            if shore and v["first_wet_tick"] is not None and v["first_shore_after_wet"] is None: v["first_shore_after_wet"]=f
        per_tick.append(frame)
    travel=sum(math.dist(a,b) for a,b in zip(pos,pos[1:]))
    max_runner_step=max(math.dist(a,b) for a,b in zip(pos,pos[1:]))
    check(all(14<=x<=100 and 72.9<=y<=80 and abs(z-.5)<=3 for x,y,z in pos), "Runner left physical fixture")
    check(max_runner_step<=1.1 and max(a["max_tick_step"] for a in per_actor)<=1.1, "Nonphysical position discontinuity")
    check(enter<exit_tick<440 and sum(wet)>=30 and sum(swim)>=10 and max(depth)>=.5 and travel>=45 and pos[exit_tick][0]>=50, f"Runner failed real entry/swim/exit: enter={enter}, exit={exit_tick}, wet={sum(wet)}, swim={sum(swim)}, travel={travel}")
    for ph in phases.values():
        ph["denominator"]=ph["ticks"]*64
        ph["near10_fraction"]=ph["near10_pairs"]/ph["denominator"] if ph["denominator"] else None
    work=[int(r["work_ns"])/1e6 for r in ticks]; heap=[int(r["heap_used"]) for r in ticks]; alloc=[int(r["server_thread_alloc_bytes"]) for r in ticks]
    elapsed=int(ticks[-1]["elapsed_ns"])/1e9
    check(elapsed>0 and min(work)>0 and min(heap)>=0 and min(alloc)>=0, "Unavailable performance metrics")
    near10=sum(a["near10_ticks"] for a in per_actor); near6=sum(a["near6_ticks"] for a in per_actor)
    return {"fixture_qualified":True,"pursuit_success_claim":False,"ticks":480,"actor_tick_denominator":30720,"near10_pairs":near10,"near10_fraction":near10/30720,"near6_pairs":near6,"near6_fraction":near6/30720,"phases":phases,"runner_enter_tick":enter,"runner_shore_tick":exit_tick,"runner_wet_ticks":sum(wet),"runner_swimming_ticks":sum(swim),"runner_max_fluid_height":max(depth),"runner_travel":travel,"runner_max_tick_step":max_runner_step,"runner_reversals":int(ticks[-1]["runner_reversals"]),"actors_entered_water":sum(a["first_wet_tick"] is not None for a in per_actor),"actors_swim_active":sum(a["swim_ticks"]>0 for a in per_actor),"actors_exited_after_water":sum(a["first_shore_after_wet"] is not None for a in per_actor),"actors_never_near10":sum(a["near10_ticks"]==0 for a in per_actor),"per_actor":per_actor,"per_tick":per_tick,"identity_census":ids,"elapsed_s":elapsed,"tps":480/elapsed,"mean_mspt":statistics.mean(work),"median_mspt":statistics.median(work),"p95_mspt":w.pct(work,.95),"p99_mspt":w.pct(work,.99),"mean_heap_bytes":statistics.mean(heap),"peak_heap_bytes":max(heap),"mean_server_thread_alloc_bytes_per_tick":statistics.mean(alloc),"planner_peak":max(int(r["planner_admits"]) for r in ticks),"probe_peak":max(int(r["probe_units"]) for r in ticks),"timing_scope":"480 consecutive actual server ticks with observer; single trial"}

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--verify-only",action="store_true")
    parser.add_argument("--analyze-only",type=Path)
    parser.add_argument("--lane",action="store_true",help="Separate five-block dry-shore lane revision; original water64 geometry remains unchanged")
    args=parser.parse_args()
    if args.lane:
        FIXTURE=FIXTURE.with_name("fixture_lane.py")
        FIXTURE_SHA="918576fb82401248e84c9b444077fe2365c47d07a0c9b1a4eb2f3fd6d1ff7582"
    w.stage_fixture=stage_fixture
    w.stage_telemetry=stage_telemetry
    w.summarize=summarize
    if args.verify_only:
        verify_source()
        _,sites=w.patches()
        print("WATER64_LOCKS_OK",json.dumps(sites),w.cloud.git_sha())
    elif args.analyze_only:
        print(json.dumps(summarize(args.analyze_only,args.analyze_only/"fixture"),indent=2))
    else:
        w.run()
