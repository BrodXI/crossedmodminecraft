#!/usr/bin/env python3
"""Read-only W11 diagnostic analysis; not a benchmark or mutation permit."""
import argparse
import csv
import hashlib
import json
import math
from collections import Counter, defaultdict
from pathlib import Path


FLAGS = {
    "changed": 1, "target_drift": 2, "invalidated": 4, "pending": 8,
    "active_task": 16, "live": 32, "owned": 64, "safe": 128,
    "complete": 256, "reaches": 512, "finished": 1024, "progressed": 2048,
    "retain_ground": 4096, "hold_forward": 8192, "arrived": 16384,
    "grounded": 32768,
}
MIN_LONG = -(2**63)
TICKS = 480
ACTORS = 64
PROBE_INTERVAL = 10


def require(ok, message):
    if not ok:
        raise ValueError(message)


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def rows(path):
    with path.open(encoding="utf8", newline="") as f:
        return list(csv.DictReader(f))


def position(row):
    result = tuple(float(row[k]) for k in ("x", "y", "z"))
    require(all(math.isfinite(v) for v in result), "Nonfinite actor coordinate")
    return result


def classify(row, prior_motion):
    flags = int(row["flags"])
    active = {name for name, bit in FLAGS.items() if flags & bit}
    now, prior, deadline = (int(row[k]) for k in ("now", "prior_fresh", "prior_deadline"))
    require(prior == MIN_LONG or prior <= now, "Future prior fresh tick")
    age = None if prior == MIN_LONG else now-prior
    early = age is not None and age < PROBE_INTERVAL
    result = {"all"}
    result.update(active)
    if age is None:
        result.add("first_or_reset")
    elif early:
        result.add("early")
        if now < deadline:
            result.add("early_before_prior_deadline")
        if "pending" in active:
            result.add("early_exact_task")
        elif "target_drift" in active and "invalidated" in active and now < deadline:
            result.add("early_target_drift_no_task")
            if {"live", "owned", "safe", "grounded"} <= active and "complete" not in active and "finished" not in active:
                result.add("early_drift_safe_owned_incomplete")
                if int(row["remaining"]) >= 3:
                    result.add("early_drift_safe_owned_incomplete_3plus")
                    if prior_motion is not None and prior_motion > .25:
                        result.add("early_drift_safe_owned_incomplete_3plus_moving")
        else:
            result.add("early_other_no_task")
    else:
        result.add("normal_or_late")
    if prior_motion is not None and prior_motion <= .10:
        result.add("stationary_last5")
    return result, age


def analyze(root):
    root = Path(root)
    verdict = json.loads((root/"w11-verdict.json").read_text(encoding="utf8"))
    require(verdict["fixture_qualified"] and verdict["shutdown_qualified"], "Unqualified physical receipt")
    for name, digest in verdict["raw_sha256"].items():
        require(sha(root/name) == digest, f"Raw evidence hash mismatch: {name}")
    diagnostic = root/"w11-main-probes.csv"
    require(sha(diagnostic) == verdict["diagnostic_main_probe_sha256"], "Diagnostic hash mismatch")
    ticks, actors, probes = (rows(root/name) for name in ("w11-ticks.csv", "w11-actors.csv", "w11-main-probes.csv"))
    require(len(ticks) >= TICKS and len(actors) == len(ticks)*ACTORS, "Incomplete frame coverage")
    ticks = ticks[:TICKS]
    actors = actors[:TICKS*ACTORS]
    for j, actor in enumerate(actors):
        f, slot = divmod(j, ACTORS)
        require(int(actor["slot"]) == slot and actor["tick"] == ticks[f]["tick"], "Misordered actor frame")
    positions = [position(a) for a in actors]
    seen, counts, ages = set(), Counter(), Counter()
    phase, by_actor, by_frame = defaultdict(Counter), defaultdict(Counter), Counter()
    for probe in probes:
        f, slot = int(probe["frame"]), int(probe["slot"])
        require(0 <= f < TICKS and 0 <= slot < ACTORS, "Probe outside measured window")
        require((f, slot) not in seen, "Duplicate main-probe context")
        require(int(probe["now"]) == int(ticks[f]["tick"]), "Probe/tick mismatch")
        seen.add((f, slot))
        by_frame[f] += 1
        prior_motion = None if f < 5 else math.dist(positions[f*ACTORS+slot], positions[(f-5)*ACTORS+slot])
        labels, age = classify(probe, prior_motion)
        counts.update(labels)
        ages["initial" if age is None else str(age)] += 1
        phase[str(f//120)].update(labels)
        by_actor[str(slot)].update(labels)
    require(probes and all(by_frame[f] <= int(ticks[f]["probe_units"]) for f in range(TICKS)), "Main probes exceed actual admissions")
    return {
        "diagnostic_only": True,
        "source_commit": verdict["source_lock"]["unmodified_source"]["commit"],
        "production_source_tree": verdict["source_lock"]["unmodified_source"]["active_source_tree_sha256"],
        "fixture_sha256": verdict["source_lock"]["actual_fixture_sha256"],
        "main_probe_rows": len(probes),
        "total_admitted_probe_units": sum(int(t["probe_units"]) for t in ticks),
        "counts": dict(sorted(counts.items())),
        "prior_fresh_age_histogram": dict(sorted(ages.items())),
        "120_tick_phases": {k: dict(sorted(v.items())) for k,v in sorted(phase.items())},
        "actors": {k: dict(sorted(v.items())) for k,v in sorted(by_actor.items(),key=lambda kv:int(kv[0]))},
        "caveat": "Flags describe admitted main probes, not safe permission to defer. Motion uses observed frame-end positions; diagnostic instrumentation affects timing. No benchmark claim.",
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("evidence", type=Path)
    args = parser.parse_args()
    print(json.dumps(analyze(args.evidence), indent=2))
