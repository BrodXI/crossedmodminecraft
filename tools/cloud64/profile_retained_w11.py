#!/usr/bin/env python3
"""Read only existing exact W11 evidence; no Minecraft execution or fixture changes."""
import csv, hashlib, json, subprocess, sys
from pathlib import Path

def one(root,name):
    matches=list(root.rglob(name))
    if len(matches)!=1: raise ValueError(f"expected one {name}, got {matches}")
    return matches[0]

def main(root,sha,label):
    verdict=json.loads(one(root,"w11-verdict.json").read_text())
    measured=json.loads(one(root,"w11-measured-verdict.json").read_text())
    assert verdict==dict(measured,shutdown_qualified=True)
    assert verdict["source_lock"]["unmodified_source"]["commit"]==sha
    assert verdict["fixture_qualified"] and verdict["shutdown_qualified"]
    for name,digest in verdict["raw_sha256"].items():
        assert hashlib.sha256(one(root,name).read_bytes()).hexdigest()==digest
    profile=one(root,"server.jfr")
    assert hashlib.sha256(profile.read_bytes()).hexdigest()==verdict["jfr_sha256"]
    with one(root,"w11-ticks.csv").open() as handle: ticks=list(csv.DictReader(handle))[:480]
    assert len(ticks)==480
    assert all(int(b["tick"])-int(a["tick"])==1 for a,b in zip(ticks,ticks[1:]))
    first=int(ticks[0]["epoch_ms"])-round(int(ticks[0]["work_ns"])/1e6)
    last=int(ticks[-1]["epoch_ms"])
    keys=["tps","mean_mspt","median_mspt","p95_mspt","p99_mspt","mean_server_thread_alloc_bytes_per_tick",
          "actors_reached_upper_ground","actors_reached_upper_ground_near6","actors_reached_upper_ground_near10",
          "near6_fraction","near10_fraction","planner_peak","probe_peak","requesting_actors_without_planner_admission"]
    print("PROFILE_RECEIPT",label,sha,json.dumps({k:verdict[k] for k in keys}),flush=True)
    subprocess.run(["java",str(Path(__file__).with_name("W11ProfileSummary.java")),str(profile),str(first),str(last)],check=True)
if __name__=="__main__": main(Path(sys.argv[1]),sys.argv[2],sys.argv[3])
