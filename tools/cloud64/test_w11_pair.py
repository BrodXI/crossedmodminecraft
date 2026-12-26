"""Synthetic paired-evidence contracts; no Minecraft or JFR execution."""
import json
import math
from pathlib import Path
import tempfile
import unittest

import compare_w11_pair as pair
import run_w11 as w11
import run_water64 as water64
from test_w11 import make_evidence, write_csv
from test_flat64 import make_evidence as make_flat_evidence


def make_water_evidence(root):
    """Synthetic receipt contract only; not a physical pursuit result."""
    fixture = make_evidence(root)
    (fixture / "fixture.py").write_bytes(water64.FIXTURE.read_bytes())
    original = [f"[I; 0, 0, 0, {i+1}]" for i in range(64)]
    (fixture / "summary-unprofiled-post.json").write_text(json.dumps({"initial": original, "final": original}))
    ticks, actors, ids = w11.closed(root)
    for frame, tick in enumerate(ticks):
        x = 15.5 + .23 * frame if frame <= 230 else 68.4 - .04 * (frame - 230)
        wet = 19 <= x < 50
        tick.update(player_x=x, player_y=77, player_z=.5, player_ground=str(not wet).lower(),
                    player_wet=str(wet).lower(), player_swim=str(wet).lower(), player_fluid_height=1 if wet else 0)
        for i in range(64):
            actor = actors[frame*64+i]
            ax = min(.5 + i%8*1.1 + .25*(frame+1), 58)
            az = -4.5+i//8*1.1
            aw = 19 <= ax < 50
            actor.update(x=ax,y=77,z=az,ground=str(not aw).lower(),wet=str(aw).lower(),
                         swim=str(aw).lower(),fluid_height=1 if aw else 0,dist=math.dist((ax,77,az),(x,77,.5)))
    for name, rows in zip(w11.NAMES[:2], (ticks, actors)):
        write_csv(root/name, list(rows[0]), rows)
    (root/w11.NAMES[-1]).write_text("480,"+",".join(str((root/n).stat().st_size) for n in w11.NAMES[:-1])+"\n")
    return fixture


def arm(root, sha, tree, clean=True, scenario="w11"):
    root.mkdir()
    runner, measured_name, verdict_name, shutdown_key, _ = pair.scenario_contract(scenario)
    fixture = {"w11": make_evidence, "flat64": make_flat_evidence, "water64": make_water_evidence}[scenario](root)
    base = w11 if scenario == "water64" else runner
    measured = runner.summarize(root, fixture)
    (root / "server.jfr").write_bytes(b"synthetic profile hash only")
    measured.update(**{shutdown_key:False}, source_lock={
        "unmodified_source": {"commit": sha, "active_source_tree_sha256": tree},
        "asset_locks": base.LOCKS, "actual_fixture_sha256": "same fixture",
    }, raw_sha256={n: w11.cloud.sha((root / n).read_bytes()) for n in base.NAMES},
        jfr_sha256=w11.cloud.sha((root / "server.jfr").read_bytes()),
        mean_jvm_cpu_load_fraction=.5, mean_machine_cpu_load_fraction=.6)
    if scenario == "water64":
        measured["source_lock"].update(checked_out_source={"commit":sha}, original_fixture=runner.LOCK,
                                       actual_fixture_sha256=runner.FIXTURE_SHA)
    (root / measured_name).write_text(json.dumps(measured), encoding="utf8")
    (root / "arm-exit-code.txt").write_text("0" if clean else "1")
    if clean:
        (root / verdict_name).write_text(json.dumps(dict(measured, **{shutdown_key:True})), encoding="utf8")


class W11PairTests(unittest.TestCase):
    def test_water_pair_recomputes_phases_and_rejects_changed_fixture(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            arm(root / "control", "a"*40, "control tree", scenario="water64")
            arm(root / "candidate", "b"*40, "candidate tree", scenario="water64")
            result = pair.compare(root, "a"*40, "b"*40, "AB", "water64")
            self.assertTrue(result["pair_qualified"])
            self.assertEqual(result["control"]["metrics"]["actors_exited_after_water"],64)
            self.assertEqual(result["phase_near10_fraction_delta"]["shore"],0)
            (root / "candidate" / "fixture" / "fixture.py").write_text("changed")
            with self.assertRaisesRegex(RuntimeError,"fixture hash mismatch"):
                pair.compare(root, "a"*40, "b"*40, "AB", "water64")

    def test_flat_pair_uses_flat_geometry_and_strict_clean_receipt(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            arm(root / "control", "a"*40, "control tree", scenario="flat64")
            arm(root / "candidate", "b"*40, "candidate tree", scenario="flat64")
            result = pair.compare(root, "a"*40, "b"*40, "AB", "flat64")
            self.assertTrue(result["pair_qualified"])
            self.assertEqual(result["scenario"], "flat64")
            self.assertEqual(result["control"]["metrics"]["flat_ground_pairs"], 30720)
            self.assertNotIn("upper_ground_pairs", result["control"]["metrics"])
            (root/"candidate"/"flat64-verdict.json").unlink()
            self.assertFalse(pair.compare(root, "a"*40, "b"*40, "BA", "flat64")["pair_qualified"])

    def test_exact_pair_recomputes_and_reports_deltas(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            arm(root / "control", "a"*40, "control tree")
            arm(root / "candidate", "b"*40, "candidate tree")
            result = pair.compare(root, "a"*40, "b"*40, "BA")
            self.assertTrue(result["pair_qualified"])
            self.assertEqual(result["order"], "BA")
            self.assertEqual(result["candidate_minus_control"]["near10_pairs"], 0)
            self.assertEqual(result["control"]["metrics"]["near10_pairs"], 960)
            self.assertEqual(result["control"]["metrics"]["actors_reached_upper_ground_near10"], 2)
            self.assertEqual(result["candidate_minus_control"]["actors_reached_upper_ground_near6"], 0)

    def test_measured_only_arm_never_qualifies_pair(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            arm(root / "control", "a"*40, "control tree")
            arm(root / "candidate", "b"*40, "candidate tree", clean=False)
            result = pair.compare(root, "a"*40, "b"*40, "AB")
            self.assertFalse(result["pair_qualified"])
            self.assertNotIn("candidate_minus_control", result)

    def test_wrong_source_or_tampered_profile_is_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            arm(root / "control", "a"*40, "control tree")
            with self.assertRaisesRegex(RuntimeError, "Wrong arm commit"):
                pair.read_arm(root / "control", "b"*40)
            (root / "control" / "server.jfr").write_bytes(b"tampered")
            with self.assertRaisesRegex(RuntimeError, "JFR hash mismatch"):
                pair.read_arm(root / "control", "a"*40)


if __name__ == "__main__":
    unittest.main()
