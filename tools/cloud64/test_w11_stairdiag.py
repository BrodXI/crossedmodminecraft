"""Fast non-Minecraft checks for the isolated W11 crowd-route observer."""
import csv
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import run_w11_stairdiag as diag


class W11StairDiagnosticTests(unittest.TestCase):
    def test_exact_source_and_read_only_staged_observer(self):
        diag.assert_source_identical()
        staged, sites = diag.patches()
        observer = staged[diag.w11.AI / "W11PerfTelemetry.java"]
        self.assertEqual(1, observer.count("w11-stair-diagnostic.csv"))
        self.assertEqual(1, observer.count("named.getTraversalGoal().getDebugStateKey()"))
        self.assertIn("world.getBlockState(at).isOf(net.minecraft.block.Blocks.COBBLESTONE)", observer)
        self.assertIn("diag.newLine()", observer)
        self.assertIn("f < MATCHED_TICKS && f % 10 == 0", observer)
        self.assertEqual("read-only original actors and paid cobblestone", sites["stair_observer"])
        self.assertNotIn("getVelocity().", observer)
        self.assertNotIn("setVelocity(", observer)

    def test_source_lock_fails_closed_without_historical_commit_object(self):
        # The GitHub-hosted checkout need contain only current HEAD:src.
        with patch.object(diag.subprocess, "check_output",
                          return_value="0000000000000000000000000000000000000000\n"):
            with self.assertRaises(RuntimeError):
                diag.assert_source_identical()

    def test_csv_receipt_fails_closed_when_actor_observation_missing(self):
        with tempfile.TemporaryDirectory() as tmp:
            fixture = Path(tmp) / "fixture"
            fixture.mkdir()
            path = fixture / diag.DIAG_NAME
            columns = ["kind", "tick", "slot", "x", "y", "z", "ground",
                       "build_material", "nav_idle", "has_path", "goal_b64"]
            with path.open("w", newline="", encoding="utf8") as f:
                out = csv.DictWriter(f, fieldnames=columns)
                out.writeheader()
                for tick in range(6):
                    for slot in (0, 1, 2, 3, 4, 5, 6, 39):
                        out.writerow(dict(kind="actor", tick=tick, slot=slot,
                                          x=17.0, y=77.0, z=-4.0,
                                          ground="true", build_material="10",
                                          nav_idle="false", has_path="true",
                                          goal_b64="b2JqZWN0aXZl"))
            with patch.object(diag.w11, "EVIDENCE", Path(tmp)):
                diag.verify_receipt()
                path.write_text("kind,tick,slot\n", encoding="utf8")
                with self.assertRaises(RuntimeError):
                    diag.verify_receipt()


if __name__ == "__main__":
    unittest.main()
