#!/usr/bin/env python3
"""New bounded-route terrace64; historical archive and failed control remain immutable."""
import argparse
import json
import math
from pathlib import Path

import run_cloud64 as cloud
import run_terrace64 as terrace
import run_w11 as w11

ASSETS = Path(__file__).parent/"terrace64_bounded"
LOCK = {"scenario":"terrace64-bounded-v1","archived_geometry":terrace.LOCK,
        "fixture_sha256":"4f0b5d611c414bf00ac642ebfbeac24f62c6e4218c7ece9ce82a7b36e7efa5a2",
        "route_sha256":"c8522fcba5d4bc7c4bbaabd702d774a4297da967211753d03f56ef04f3e7a26a"}
check, once = w11.check, w11.once


def original():
    source=once(terrace.stage_fixture(terrace.original()),'print("W11_OBSERVER_ARTIFACTS_COMPLETE",closed,flush=True)',
                  'print("TERRACE64_BOUNDED_V1",flush=True)\n            print("W11_OBSERVER_ARTIFACTS_COMPLETE",closed,flush=True)')
    check(cloud.sha(source.encode("utf8"))==LOCK["fixture_sha256"],"Bounded terrace fixture lock mismatch")
    return source


def stage_fixture(source):
    expected=once(terrace.stage_fixture(terrace.original()),'print("W11_OBSERVER_ARTIFACTS_COMPLETE",closed,flush=True)',
                  'print("TERRACE64_BOUNDED_V1",flush=True)\n            print("W11_OBSERVER_ARTIFACTS_COMPLETE",closed,flush=True)')
    check(source==original()==expected,"Bounded fixture diverges from original geometry/commands")
    return source


def route_source():
    data=(ASSETS/"route-head.java.txt").read_bytes()
    check(cloud.sha(data)==LOCK["route_sha256"],"Bounded route lock mismatch")
    return data.decode("utf8")


def patches():
    paths,sites=terrace.patches()
    p=w11.AI/"W11PerfTelemetry.java"
    paths[p]=once(paths[p],"        startedNanos = System.nanoTime();\n    }",
                  "        startedNanos = System.nanoTime();\n"+route_source()+"    }")
    return paths,{**sites,"observer_mode":"bounded_terrace_v1","bounded_route_lock":LOCK}


def summarize(runtime,fixture_dir):
    result=terrace.summarize(runtime,fixture_dir)
    ticks,_,_=w11.closed(runtime)
    xs=[float(r["player_x"]) for r in ticks]
    delta=[b-a for a,b in zip(xs,xs[1:])]
    east=sum(v for v in delta if v>0); west=sum(-v for v in delta if v<0)
    longest=run=0
    for a,b in zip(ticks,ticks[1:]):
        travel=math.dist(tuple(float(a["player_"+k]) for k in "xyz"),tuple(float(b["player_"+k]) for k in "xyz"))
        run=run+1 if travel<.01 else 0
        longest=max(longest,run)
    checks={"bounded_real_reversal":int(ticks[-1]["runner_reversals"])>=1 and east>=50 and west>=12,
            "continuous_motion":longest<=8,
            "actual_terrace_phases":all(result["runner_phase_ticks"][k]>0 for k in ("upper_ground","stair_ground","lower_ground"))}
    result["physical_checks"].update(checks)
    result["fixture_qualified"]=all(result["physical_checks"].values())
    result.update(scenario=LOCK["scenario"],eastward_distance=east,westward_distance=west,
                  longest_stationary_intertick_run=longest,runner_reversals=int(ticks[-1]["runner_reversals"]),
                  timing_scope="480 consecutive ticks; real Carpet movement with tick-boundary reversal, original geometry and jump trigger")
    return result


def main():
    p=argparse.ArgumentParser(); p.add_argument("--verify-only",action="store_true"); p.add_argument("--analyze-only",type=Path); a=p.parse_args()
    if a.verify_only:
        w11.verify_checked_out_source()
        compile(stage_fixture(original()),"terrace64_bounded_fixture.py","exec")
        _,sites=patches(); print("TERRACE64_BOUNDED_LOCKS_OK",json.dumps(sites),cloud.git_sha())
    elif a.analyze_only:
        print(json.dumps(summarize(a.analyze_only,a.analyze_only/"fixture"),indent=2))
    else:
        w11.run(fixture_source=original(),fixture_stage=stage_fixture,observer_patches=patches,
                summarizer=summarize,fixture_lock=LOCK,source_verifier=w11.verify_checked_out_source)


if __name__=="__main__":
    main()
