#!/usr/bin/env python3
"""Separately locked water64 v2: real expanded dry bank, unchanged swim/inputs."""
import argparse
import json
from pathlib import Path

import run_water64 as v1
import run_w11 as w

FIXTURE = Path(__file__).parent / "water64_open_bank_v2" / "fixture.py"
FIXTURE_SHA = "e3504891e03a254fe19f046f30b8bcddaa39d0d53f7b6c6f72048b37cc8cee49"
LOCK = {"scenario": "water64-open-bank-v2", "fixture_sha256": FIXTURE_SHA,
        "dry_bank": {"x": [50, 200], "z": [-32, 32], "floor_y": 76},
        "runner_dry_bounds": {"x": [50, 195], "z_from_center": 24, "y": [76.9, 80]}}


def verify_source():
    w.check(w.cloud.sha(FIXTURE.read_bytes()) == FIXTURE_SHA, "Water v2 fixture lock mismatch")
    return w.verify_checked_out_source()


def stage_fixture(source):
    w.check(w.cloud.sha(source.encode("utf8")) == FIXTURE_SHA, "Water v2 fixture lock mismatch")
    return source


def patches():
    paths, sites = v1.patches()
    # Identical per-tick inputs, water telemetry and measurement close boundary.
    return paths, {**sites, "observer_mode": "water64_open_bank_v2"}


def runner_bounds(frame, position, exit_tick):
    if frame < exit_tick:
        return v1.v1_runner_bounds(frame, position, exit_tick)
    x, y, z = position
    return 50 <= x <= 195 and 76.9 <= y <= 80 and abs(z-.5) <= 24


def actor_bounds(position):
    x, y, z = position
    return -8 <= x <= 200 and 72.9 <= y <= 90 and (-15 <= z <= 15 if x < 50 else -32 <= z <= 32)


def summarize(runtime, fixture_dir):
    result = v1.summarize(runtime, fixture_dir, runner_bounds=runner_bounds, actor_bounds=actor_bounds)
    ticks, _, _ = w.closed(runtime)
    exit_tick = result["runner_shore_tick"]
    w.check(all(r["player_wet"] == "false" for r in ticks[exit_tick:]), "Runner reentered water after shore exit")
    result["fixture_scenario"] = LOCK["scenario"]
    return result


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--verify-only", action="store_true")
    p.add_argument("--analyze-only", type=Path)
    a = p.parse_args()
    if a.verify_only:
        verify_source()
        _, sites = patches()
        print("WATER64_V2_LOCKS_OK", json.dumps(sites), w.cloud.git_sha())
    elif a.analyze_only:
        print(json.dumps(summarize(a.analyze_only, a.analyze_only/"fixture"), indent=2))
    else:
        w.run(fixture_source=FIXTURE.read_text(encoding="utf8"), fixture_stage=stage_fixture,
              observer_patches=patches, summarizer=summarize, fixture_lock=LOCK,
              source_verifier=verify_source)
