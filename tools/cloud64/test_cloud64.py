"""Pure Python contract tests: never open network, Minecraft, or a Gradle process."""
import json
import os
from pathlib import Path
import tempfile
import unittest

import run_cloud64
from rcon_client import _UUID


class Cloud64ContractTests(unittest.TestCase):
    def test_original_cliff_and_terrace_fixtures_are_source_locked(self):
        for case in ("cliff", "terrace"):
            data = run_cloud64.fixture_bytes(case)
            self.assertEqual(run_cloud64.sha(data), run_cloud64.SCENARIOS[case][1])
            self.assertIn(b"def main():", data)

    def test_rcon_nbt_uuid_parses_without_asserting_actor_identity(self):
        raw = "V7M0 has the following entity data: [I; -2134, 34355, -11, 42]"
        m = _UUID.search(raw)
        self.assertIsNotNone(m)
        self.assertEqual(m.group(1).replace(" ", ""), "-2134,34355,-11,42")
        self.assertIsNone(_UUID.search("No element UUID found"))

    def test_local_run_refused_before_server_or_network(self):
        old = os.environ.pop("GITHUB_ACTIONS", None)
        try:
            with self.assertRaisesRegex(RuntimeError, "outside GitHub Actions"):
                run_cloud64.run_scenario("cliff")
        finally:
            if old is not None:
                os.environ["GITHUB_ACTIONS"] = old

    def test_carpet_real_100_tick_mspt_window_parser(self):
        raw = "The game is running normallyTarget tick rate: 20.0 per second. Average time per tick: 21.6ms (Target: 50.0ms)Percentiles: P50: 0.0ms P95: 45.7ms P99: 77.4ms, sample: 100"
        values = run_cloud64.parse_rolling_mspt(raw)
        self.assertEqual(values["mean_mspt"], 21.6)
        self.assertEqual(values["p95_mspt"], 45.7)
        self.assertEqual(values["p99_mspt"], 77.4)
        self.assertEqual(values["server_tick_sample_count"], 100)
        self.assertIsNone(run_cloud64.parse_rolling_mspt("bad output"))

    def test_server_locked_to_loopback(self):
        p = run_cloud64.server_properties("RANDOM_TEST_ONLY")
        self.assertIn("server-ip=127.0.0.1", p)
        self.assertIn("server-port=25672", p)
        self.assertIn("rcon.port=25673", p)
        self.assertIn("rcon.password=RANDOM_TEST_ONLY", p)

    def test_strict_verdict_does_not_green_missing_uuid_proof(self):
        original = run_cloud64.EVIDENCE
        with tempfile.TemporaryDirectory() as tmp:
            tmpdir = Path(tmp)
            run_cloud64.EVIDENCE = tmpdir
            fixture = tmpdir / "fixture"
            fixture.mkdir()
            _, _, expected_ticks, cid = run_cloud64.SCENARIOS["cliff"]
            summary = [{"case": cid, "server_ticks": expected_ticks,
                        "observed_tps": 12.0, "player_displacement_blocks": 30,
                        "fake_players_all_present": True, "sampled_mobs_present": True,
                        "sampled_mobs_never_fell": True},
                       {"case": "all_64_final_check", "all64_present": True,
                        "all64_safe_y": True}]
            (fixture / "summary-unprofiled-post.json").write_text(json.dumps(summary))
            (fixture / "samples-unprofiled-post.json").write_text('[{"tick": 1}]')
            (fixture / "64-uuid-endpoint-audit.json").write_text('{"same_original_64_uuids": false}')
            with self.assertRaisesRegex(AssertionError, "64-Named cloud fixture"):
                run_cloud64.summarize_fixture("cliff", fixture, "fakehash")
            proof = json.loads((tmpdir / "cloud64-verdict.json").read_text())
            self.assertEqual(proof["status"], "FAILED_REAL_OR_INCOMPLETE")
            self.assertFalse(proof["whole_campaign_per_tick_mspt_p95_p99_qualified"])
        run_cloud64.EVIDENCE = original


if __name__ == "__main__":
    unittest.main()
