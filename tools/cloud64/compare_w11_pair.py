"""Independently validate exact same-host W11 evidence; never promote a candidate."""
import argparse
import json
from pathlib import Path

import run_w11 as w11


METRICS = (
    "near10_pairs", "near6_pairs", "upper_ground_pairs", "tps", "mean_mspt",
    "median_mspt", "p95_mspt", "p99_mspt", "mean_heap_bytes", "peak_heap_bytes",
    "mean_server_thread_alloc_bytes_per_tick", "gc_count_delta", "gc_ms_delta",
    "mean_jvm_cpu_load_fraction", "mean_machine_cpu_load_fraction",
)


def read_arm(root, expected_sha):
    measured = json.loads((root / "w11-measured-verdict.json").read_text(encoding="utf8"))
    receipt = measured["source_lock"]
    w11.check(receipt["unmodified_source"]["commit"] == expected_sha, "Wrong arm commit")
    w11.check(receipt["asset_locks"] == w11.LOCKS, "Wrong fixture lock")
    w11.check(measured["shutdown_qualified"] is False, "Invalid pre-shutdown verdict")
    w11.check(all(w11.cloud.sha((root / n).read_bytes()) == measured["raw_sha256"][n]
                  for n in w11.NAMES), "Raw arm evidence hash mismatch")
    w11.check(w11.cloud.sha((root / "server.jfr").read_bytes()) == measured["jfr_sha256"],
              "Arm JFR hash mismatch")
    actual = w11.summarize(root, root / "fixture")
    for key in METRICS:
        if key in actual:
            w11.check(actual[key] == measured[key], "Recomputed arm metric differs: " + key)
    final = root / "w11-verdict.json"
    qualified = False
    if final.is_file():
        verdict = json.loads(final.read_text(encoding="utf8"))
        w11.check(verdict == dict(measured, shutdown_qualified=True), "Final verdict differs from measured arm")
        qualified = (root / "arm-exit-code.txt").read_text().strip() == "0"
    return {"sha": expected_sha, "source_tree": receipt["unmodified_source"]["active_source_tree_sha256"],
            "fixture_sha": receipt["actual_fixture_sha256"], "qualified": qualified,
            "metrics": {key: measured[key] for key in METRICS}}


def compare(root, control_sha, candidate_sha, order):
    w11.check(order in ("AB", "BA") and control_sha != candidate_sha, "Invalid paired arms")
    a = read_arm(root / "control", control_sha)
    b = read_arm(root / "candidate", candidate_sha)
    w11.check(a["fixture_sha"] == b["fixture_sha"], "Staged fixtures differ")
    w11.check(a["source_tree"] != b["source_tree"], "Production source trees are identical")
    qualified = a["qualified"] and b["qualified"]
    result = {"order": order, "pair_qualified": qualified, "control": a, "candidate": b,
              "interpretation": "One same-host pair, not proof of repeatability or promotion."}
    if qualified:
        result["candidate_minus_control"] = {key: b["metrics"][key] - a["metrics"][key] for key in METRICS}
    return result


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("root", type=Path)
    p.add_argument("control_sha")
    p.add_argument("candidate_sha")
    p.add_argument("order", choices=("AB", "BA"))
    a = p.parse_args()
    result = compare(a.root, a.control_sha, a.candidate_sha, a.order)
    (a.root / "pair-summary.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf8")
    print(json.dumps(result, indent=2))
    if not result["pair_qualified"]:
        raise SystemExit("One or both arms failed strict end-to-end qualification")
