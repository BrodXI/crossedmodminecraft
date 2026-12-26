"""Independently validate exact same-host W11/flat64 evidence; never promote a candidate."""
import argparse
import json
from pathlib import Path

import run_w11 as w11
import run_flat64 as flat64
import run_water64 as water64
import run_water64_open_bank_v2 as water64_v2
import run_terrace64_bounded as terrace64_bounded


METRICS = (
    "near10_pairs", "near6_pairs", "upper_ground_pairs", "tps", "mean_mspt",
    "median_mspt", "p95_mspt", "p99_mspt", "mean_heap_bytes", "peak_heap_bytes",
    "mean_server_thread_alloc_bytes_per_tick", "gc_count_delta", "gc_ms_delta",
    "mean_jvm_cpu_load_fraction", "mean_machine_cpu_load_fraction",
)
WATER_SCENARIOS = {"water64": water64, "water64_open_bank_v2": water64_v2}
W11_PURSUIT_METRICS = (
    "upper_ground_near10_pairs", "upper_ground_near6_pairs", "actors_ever_near10",
    "actors_ever_near6", "actors_reached_upper_ground", "actors_reached_upper_ground_near10",
    "actors_reached_upper_ground_near6", "last_120_near10_fraction",
    "requesting_actors_without_planner_admission",
)


def scenario_contract(scenario):
    if scenario == "w11":
        return w11, "w11-measured-verdict.json", "w11-verdict.json", "shutdown_qualified", METRICS
    if scenario == "terrace64_bounded":
        return terrace64_bounded, "w11-measured-verdict.json", "w11-verdict.json", "shutdown_qualified", METRICS
    if scenario in WATER_SCENARIOS:
        keys = tuple(k for k in METRICS if k not in ("upper_ground_pairs", "gc_count_delta", "gc_ms_delta"))
        keys += ("actors_entered_water", "actors_swim_active", "actors_exited_after_water",
                 "actors_never_near10", "runner_travel", "runner_swimming_ticks")
        return WATER_SCENARIOS[scenario], "w11-measured-verdict.json", "w11-verdict.json", "shutdown_qualified", keys
    w11.check(scenario == "flat64", "Unknown paired scenario")
    return flat64, "flat64-preclose-metrics.json", "flat64-verdict.json", "clean_shutdown", tuple(
        "flat_ground_pairs" if key == "upper_ground_pairs" else key for key in METRICS)


def read_arm(root, expected_sha, scenario="w11"):
    runner, measured_name, verdict_name, shutdown_key, keys = scenario_contract(scenario)
    measured = json.loads((root / measured_name).read_text(encoding="utf8"))
    receipt = measured["source_lock"]
    w11.check(receipt["unmodified_source"]["commit"] == expected_sha, "Wrong arm commit")
    exact_scenario = scenario in WATER_SCENARIOS or scenario == "terrace64_bounded"
    base = w11 if exact_scenario else runner
    w11.check(receipt["asset_locks"] == base.LOCKS, "Wrong fixture lock")
    if exact_scenario:
        w11.check(receipt["checked_out_source"]["commit"] == expected_sha, "Wrong checked-out source lock")
        w11.check(receipt["original_fixture"] == runner.LOCK, "Wrong scenario fixture lock")
        fixture_sha = runner.LOCK["fixture_sha256"]
        w11.check(receipt["actual_fixture_sha256"] == fixture_sha and
                  w11.cloud.sha((root / "fixture" / "fixture.py").read_bytes()) == fixture_sha,
                  "Staged scenario fixture hash mismatch")
    w11.check(measured[shutdown_key] is False, "Invalid pre-shutdown verdict")
    w11.check(all(w11.cloud.sha((root / n).read_bytes()) == measured["raw_sha256"][n]
                  for n in base.NAMES), "Raw arm evidence hash mismatch")
    w11.check(w11.cloud.sha((root / "server.jfr").read_bytes()) == measured["jfr_sha256"],
              "Arm JFR hash mismatch")
    actual = runner.summarize(root, root / "fixture")
    w11.check(actual["fixture_qualified"] == measured["fixture_qualified"], "Recomputed qualification differs")
    if scenario in WATER_SCENARIOS:
        w11.check(actual["phases"] == measured["phases"], "Recomputed water phase metrics differ")
    for key in keys:
        if key in actual:
            w11.check(actual[key] == measured[key], "Recomputed arm metric differs: " + key)
    pursuit_metrics = {}
    if scenario == "w11":
        # Recompute new distinct-actor metrics from immutable raw evidence even for
        # historical receipts; verify a recorded value whenever one is present.
        for key in W11_PURSUIT_METRICS:
            pursuit_metrics[key] = actual[key]
            if key in measured:
                w11.check(actual[key] == measured[key], "Recomputed pursuit metric differs: " + key)
    final = root / verdict_name
    qualified = False
    if final.is_file():
        verdict = json.loads(final.read_text(encoding="utf8"))
        w11.check(verdict == dict(measured, **{shutdown_key: True}), "Final verdict differs from measured arm")
        qualified = actual["fixture_qualified"] and (root / "arm-exit-code.txt").read_text().strip() == "0"
    return {"sha": expected_sha, "source_tree": receipt["unmodified_source"]["active_source_tree_sha256"],
            "fixture_sha": receipt["actual_fixture_sha256"], "qualified": qualified,
            "metrics": {**{key: measured[key] for key in keys}, **pursuit_metrics},
            **({"phases": actual["phases"]} if scenario in WATER_SCENARIOS else {})}


def compare(root, control_sha, candidate_sha, order, scenario="w11"):
    w11.check(order in ("AB", "BA") and control_sha != candidate_sha, "Invalid paired arms")
    a = read_arm(root / "control", control_sha, scenario)
    b = read_arm(root / "candidate", candidate_sha, scenario)
    w11.check(a["fixture_sha"] == b["fixture_sha"], "Staged fixtures differ")
    w11.check(a["source_tree"] != b["source_tree"], "Production source trees are identical")
    qualified = a["qualified"] and b["qualified"]
    result = {"scenario": scenario, "order": order, "pair_qualified": qualified, "control": a, "candidate": b,
              "interpretation": "Pair qualification means comparable physical evidence, not successful pursuit. One pair is not proof of repeatability or promotion."}
    if qualified:
        result["candidate_minus_control"] = {key: b["metrics"][key] - a["metrics"][key] for key in a["metrics"]}
        if scenario in WATER_SCENARIOS:
            result["phase_near10_fraction_delta"] = {p: b["phases"][p]["near10_fraction"] - a["phases"][p]["near10_fraction"]
                                                    for p in a["phases"]}
    return result


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("root", type=Path)
    p.add_argument("control_sha")
    p.add_argument("candidate_sha")
    p.add_argument("order", choices=("AB", "BA"))
    p.add_argument("--scenario", choices=("w11", "flat64", "terrace64_bounded", *WATER_SCENARIOS), default="w11")
    a = p.parse_args()
    result = compare(a.root, a.control_sha, a.candidate_sha, a.order, a.scenario)
    (a.root / "pair-summary.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf8")
    print(json.dumps(result, indent=2))
    if not result["pair_qualified"]:
        raise SystemExit("One or both arms failed strict end-to-end qualification")
