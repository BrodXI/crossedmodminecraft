"""Synthetic paired-evidence contracts; no Minecraft or JFR execution."""
import json
from pathlib import Path
import tempfile
import unittest

import compare_w11_pair as pair
import run_w11 as w11
from test_w11 import make_evidence


def arm(root, sha, tree, clean=True):
    root.mkdir()
    fixture = make_evidence(root)
    measured = w11.summarize(root, fixture)
    (root / "server.jfr").write_bytes(b"synthetic profile hash only")
    measured.update(shutdown_qualified=False, source_lock={
        "unmodified_source": {"commit": sha, "active_source_tree_sha256": tree},
        "asset_locks": w11.LOCKS, "actual_fixture_sha256": "same fixture",
    }, raw_sha256={n: w11.cloud.sha((root / n).read_bytes()) for n in w11.NAMES},
        jfr_sha256=w11.cloud.sha((root / "server.jfr").read_bytes()),
        mean_jvm_cpu_load_fraction=.5, mean_machine_cpu_load_fraction=.6)
    (root / "w11-measured-verdict.json").write_text(json.dumps(measured), encoding="utf8")
    (root / "arm-exit-code.txt").write_text("0" if clean else "1")
    if clean:
        (root / "w11-verdict.json").write_text(json.dumps(dict(measured, shutdown_qualified=True)), encoding="utf8")


class W11PairTests(unittest.TestCase):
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
