#!/usr/bin/env python3
"""Passive, atomic 480x64 telemetry for the immutable terrace fixture."""
import argparse
import json
import math
from pathlib import Path
import statistics

import run_cloud64 as cloud
import run_w11 as w11

CASE = cloud.SCENARIOS["terrace"][3]
LOCK = {"archive_member": cloud.SCENARIOS["terrace"][0],
        "sha256": cloud.SCENARIOS["terrace"][1]}
MARK = "crossed_w11_perf_active"
TICKS = w11.TICKS
check, once = w11.check, w11.once


def original():
    return cloud.fixture_bytes("terrace").decode("utf-8-sig")


def stage_fixture(source):
    check(source == original(), "Terrace fixture differs from immutable archive")
    source = once(source, "import json\n", "import json\nimport os\n")
    # Use the unchanged W11 atomic-close contract. No fixture geometry or
    # Carpet command is replaced, moved or synthesized.
    helper = (w11.ASSETS/"fixture.py").read_text(encoding="utf8")
    helper = helper[helper.index("def closed_artifacts("):helper.index("FLOATS =")]
    source = once(source, "FLOATS = ", helper+"FLOATS = ")
    source = once(source, "                    jump_issued = True",
        """                    jump_issued = True
                    sample["carpet_jump_witness"] = {"sample_tick":sample["tick"],"position":runner,"grounded_response":grounded,"response":response}""")
    call = '        measure(r,"'+CASE+'",[0,1,8,15,16,17,24,31,32,40,48,56],11.0)'
    source = once(source, call, f'''        marker=cmd(r,"tag V7P0 add {MARK}")
        if "Added tag" not in marker: raise AssertionError(f"Terrace observer start failed: {{marker}}")
        try:
    {call}
        finally:
            marker=cmd(r,"tag V7P0 remove {MARK}")
            if "Removed tag" not in marker: raise AssertionError(f"Terrace observer close failed: {{marker}}")
            closed=wait_closed(pathlib.Path(os.environ["CROSSED64_RUNTIME"]))
            print("W11_OBSERVER_ARTIFACTS_COMPLETE",closed,flush=True)''')
    return once(source, '        try:cmd(r,"stop")\n        except Exception as e:print("SERVER_STOP_WARNING",repr(e),flush=True)',
                '        print("W11_DRIVER_OWNS_SHUTDOWN",flush=True)')


def stage_passive_telemetry(source):
    start = source.index("    private static void carpet(")
    end = source.index("    public static void head(",start)
    # Original terrace actors have AI enabled and have already had setup ticks.
    # Census their actual activation pose; never reset positions or toggle AI.
    source = once(source, source[start:end], '''    private static void censusOriginalActors(MinecraftServer server, ServerPlayerEntity p) {
        if (p.interactionManager.getGameMode()!=GameMode.SURVIVAL)
            throw new IllegalStateException("Terrace runner is not Survival");
        for (Entity e : server.getOverworld().iterateEntities()) {
            int i = slot(e);
            if (i < 0) continue;
            if (SEEN[i] != null) throw new IllegalStateException("Duplicate initial terrace slot " + i);
            SEEN[i] = e;
        }
        for (int i=0; i<N; i++) {
            if (!(SEEN[i] instanceof NamedCrewCrossedEntity e) || !e.isAlive() || e.isAiDisabled())
                throw new IllegalStateException("Missing original live terrace actor " + i);
            INITIAL_X[i]=e.getX(); INITIAL_Y[i]=e.getY(); INITIAL_Z[i]=e.getZ();
            ORIGINAL[i]=e.getUuid();
            if (UUID_SLOTS.put(ORIGINAL[i],i)!=null) throw new IllegalStateException("Duplicate initial UUID");
        }
    }
''')
    source = once(source,"releaseOriginalActors(server,p);","censusOriginalActors(server,p);")
    source = once(source,"        planCalls = planAdmits = probeCalls = probeUnits = ticketCount = 0;",
        "        if (frames >= MATCHED_TICKS) return;\n        planCalls = planAdmits = probeCalls = probeUnits = ticketCount = 0;")
    start=source.index("        // Same real Carpet player movement")
    end=source.index("    }\n    // Return value",start)
    source=once(source,source[start:end],"")
    source=once(source,"if (!active || finished || startedNanos == 0) return;",
                "if (!active || finished || frames >= MATCHED_TICKS || startedNanos == 0) return;")
    # Prevent unmeasured ticks after frame 480 from updating ticket census.
    source=source.replace("if (!active) return admitted;","if (!active || frames >= MATCHED_TICKS) return admitted;")
    source=once(source,"if (!active) return;\n        if (admitted) ticketAdmitMaxAge",
                "if (!active || frames >= MATCHED_TICKS) return;\n        if (admitted) ticketAdmitMaxAge")
    return source


def patches():
    paths, sites = w11.patches()
    p=w11.AI/"W11PerfTelemetry.java"
    paths[p]=stage_passive_telemetry(paths[p])
    return paths, {**sites,"observer_mode":"passive_terrace","frames_exact":TICKS,
                   "original_fixture_sha256":LOCK["sha256"]}


def phase(x,y,z,ground):
    if not (-15 <= z < 16 and 18 <= x < 141): return "outside_route"
    if 18 <= x < 43 and ground and y >= 83.9: return "upper_ground"
    if 43 <= x < 55 and ground and y >= 77.9: return "stair_ground"
    if 55 <= x < 141 and ground and 76.9 <= y < 78.1: return "lower_ground"
    return "other"


def jump_verified(ticks,event):
    if not event or event["position"][0]<58 or event["position"][1]>78.5:
        return False
    if not __import__("re").search(r"(?<!\d)1b\b",event["grounded_response"]): return False
    y=event["position"][1]
    return any(event["sample_tick"] <= int(r["tick"]) <= event["sample_tick"]+20
               and r["player_ground"]=="false" and float(r["player_y"]) >= y+.15 for r in ticks)


def summarize(runtime,fixture_dir):
    ticks, actors, ids=w11.closed(runtime)
    check(len(ticks)==TICKS,"Terrace exposure must be exactly 480 frames")
    summaries={s["case"]:s for s in json.loads((fixture_dir/"summary-unprofiled-post.json").read_text(encoding="utf8"))}
    main=summaries[CASE]; final=summaries["all_64_final_check"]
    audit=json.loads((fixture_dir/"64-uuid-endpoint-audit.json").read_text(encoding="utf8"))
    check(audit["same_original_64_uuids"],"Original RCON endpoint UUIDs differ")
    expected=[w11.rcon_uuid(raw) for raw in audit["initial"]["uuids"]]
    check([r["uuid"] for r in ids]==expected and len(set(expected))==64 and
          [int(r["slot"]) for r in ids]==list(range(64)), "Atomic/RCON original UUID mismatch")
    ix=[int(r["tick"]) for r in ticks]
    check(ix==list(range(ix[0],ix[0]+TICKS)), "Nonconsecutive terrace ticks")
    check(all(int(r["named_count"])==64 and int(r["bad_identity"])==0 and r["survival"]=="true" for r in ticks), "Per-tick identity or Survival failed")
    check(all(0<=int(r["planner_admits"])<=4 and 0<=int(r["probe_units"])<=32 for r in ticks),"4/32 cap violated")
    check(all(int(r["requests"])==int(r["admitted"])+int(r["denied"]) for r in ids),"Actor admission census inconsistent")
    xyz=lambda r,p="": tuple(float(r[p+k]) for k in ("x","y","z"))
    players=[xyz(r,"player_") for r in ticks]
    check(all(all(math.isfinite(v) for v in p) for p in players),"Nonfinite runner position")
    samples=json.loads((fixture_dir/"samples-unprofiled-post.json").read_text(encoding="utf8"))
    events=[s["carpet_jump_witness"] for s in samples if "carpet_jump_witness" in s]
    check(len(events)<=1,"Multiple original Carpet jump witnesses")
    event=events[0] if events else None
    jump=jump_verified(ticks,event)
    runner_phases=[phase(*p,r["player_ground"]=="true") for p,r in zip(players,ticks)]
    phases=("upper_ground","stair_ground","lower_ground","outside_route","other")
    counts={k:0 for k in phases}; per_tick=[]; per_actor=[]
    for i,r in enumerate(ids):
        per_actor.append({"slot":i,"uuid":r["uuid"],"near6_ticks":0,"near10_ticks":0,
                          "first_near6_tick":None,"first_near10_tick":None,"upper_ground_ticks":0})
    for j,r in enumerate(actors):
        f,i=divmod(j,64)
        check(int(r["slot"])==i and int(r["tick"])==ix[f],"Missing/misordered actor frame")
        p=xyz(r); d=float(r["dist"])
        check(math.isfinite(d) and abs(math.dist(p,players[f])-d)<1e-6,"Actor distance invalid")
        if i==0: per_tick.append({"tick":ix[f],"runner_phase":runner_phases[f],"near6":0,"near10":0,"upper_ground":0,
                                 "upper_ground_near6":0,"min_actor_y":p[1],"actor_phases":{k:0 for k in phases}})
        q=per_tick[f]; a=per_actor[i]; ap=phase(*p,r["ground"]=="true")
        counts[ap]+=1; q["actor_phases"][ap]+=1; q["min_actor_y"]=min(q["min_actor_y"],p[1])
        if ap=="upper_ground":
            q["upper_ground"]+=1; q["upper_ground_near6"]+=d<=6; a["upper_ground_ticks"]+=1
        for radius in (6,10):
            if d<=radius:
                q[f"near{radius}"]+=1; a[f"near{radius}_ticks"]+=1
                if a[f"first_near{radius}_tick"] is None: a[f"first_near{radius}_tick"]=f
    travel=sum(math.dist(a,b) for a,b in zip(players,players[1:]))
    span=max(p[1] for p in players)-min(p[1] for p in players)
    xprogress=max(p[0] for p in players)-min(p[0] for p in players)
    outside=runner_phases.count("outside_route")
    checks={"original_480_ticks":main["server_ticks"]>=TICKS,
            "original_vertical_span":main["player_vertical_span_blocks"]>=3 and main["player_min_y"]<=80.5,
            "original_eastward_motion":main["player_x_progress_blocks"]>=50,
            "original_carpet_jump":main["player_jump_once_sent"],
            "original_final_safe":final["all64_present"] and final["all64_safe_y"],
            "atomic_vertical_span":span>=3 and min(p[1] for p in players)<=80.5,
            "atomic_eastward_motion":xprogress>=50,
            "atomic_physical_jump":jump,
            "atomic_all64_safe":min(q["min_actor_y"] for q in per_tick)>=75,
            "runner_inside_constructed_route":outside==0 and all(75<=p[1]<=86 for p in players)}
    work=[int(r["work_ns"])/1e6 for r in ticks]; heap=[int(r["heap_used"]) for r in ticks]
    alloc=[int(r["server_thread_alloc_bytes"]) for r in ticks]
    elapsed=int(ticks[-1]["elapsed_ns"])/1e9
    check(elapsed>0 and min(work)>0 and min(heap)>=0 and min(alloc)>=0,"Missing timing/heap/allocation")
    near6=sum(q["near6"] for q in per_tick); near10=sum(q["near10"] for q in per_tick)
    return {"fixture_qualified":all(checks.values()),"physical_checks":checks,"pursuit_success_claim":False,
            "ticks":TICKS,"retained_frames":len(ticks),"actor_tick_denominator":TICKS*64,
            "near6_pairs":near6,"near10_pairs":near10,"near6_fraction":near6/(TICKS*64),"near10_fraction":near10/(TICKS*64),
            "upper_ground_pairs":counts["upper_ground"],"upper_ground_near6_pairs":sum(q["upper_ground_near6"] for q in per_tick),
            "actor_phase_pairs":counts,"runner_phase_ticks":{k:runner_phases.count(k) for k in phases},
            "runner_start":players[0],"runner_end":players[-1],"runner_travel":travel,"runner_vertical_span":span,
            "runner_x_progress":xprogress,"runner_min_y":min(p[1] for p in players),"runner_max_x":max(p[0] for p in players),
            "runner_grounded_ticks":sum(r["player_ground"]=="true" for r in ticks),"jump_witness":event,
            "per_actor":per_actor,"per_tick":per_tick,"identity_census":ids,
            "elapsed_s":elapsed,"tps":TICKS/elapsed,"mean_mspt":statistics.mean(work),"median_mspt":statistics.median(work),
            "p95_mspt":w11.pct(work,.95),"p99_mspt":w11.pct(work,.99),"mean_heap_bytes":statistics.mean(heap),
            "peak_heap_bytes":max(heap),"p95_heap_bytes":w11.pct(heap,.95),"mean_server_thread_alloc_bytes_per_tick":statistics.mean(alloc),
            "gc_count_delta":int(ticks[-1]["gc_count"])-int(ticks[0]["gc_count"]),
            "gc_ms_delta":int(ticks[-1]["gc_ms"])-int(ticks[0]["gc_ms"]),
            "planner_peak":max(int(r["planner_admits"]) for r in ticks),"probe_peak":max(int(r["probe_units"]) for r in ticks),
            "ticket_max_age":max(int(r["ticket_max_age"]) for r in ticks),"ticket_admit_max_age":max(int(r["ticket_admit_max_age"]) for r in ticks),
            "timing_scope":"480 consecutive server ticks from passive marker after original move-forward command; original RCON/debug overhead included"}


def main():
    p=argparse.ArgumentParser(); p.add_argument("--verify-only",action="store_true"); p.add_argument("--analyze-only",type=Path); a=p.parse_args()
    if a.verify_only:
        w11.verify_checked_out_source()
        compile(stage_fixture(original()),"staged_terrace_fixture.py","exec")
        _,sites=patches(); print("TERRACE64_ASSETS_AND_SITES_OK",json.dumps(sites),cloud.git_sha())
    elif a.analyze_only:
        print(json.dumps(summarize(a.analyze_only,a.analyze_only/"fixture"),indent=2))
    else:
        w11.run(fixture_source=original(),fixture_stage=stage_fixture,observer_patches=patches,summarizer=summarize,fixture_lock=LOCK,source_verifier=w11.verify_checked_out_source)


if __name__=="__main__":
    main()
