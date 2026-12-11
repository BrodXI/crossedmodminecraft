"""Pure receipt checks; no physical dispatch or probe is performed."""
import base64
import unittest

import run_water64_open_bank_v2 as v2
import run_water64_postexit_receipt as d
import run_w11 as w


def enc(s):
    return base64.b64encode(s.encode("utf8")).decode("ascii")


class WaterPostExitReceiptTests(unittest.TestCase):
    def test_overlay_preserves_original_fixture_and_base_observer(self):
        original, _ = v2.patches()
        staged, sites = d.patches()
        self.assertEqual(sites["additional_probe_calls"], 0)
        self.assertTrue(sites["diagnostic_only"])
        self.assertEqual(set(staged) - set(original), {d.EXECUTOR, d.SERVICE})
        self.assertEqual(v2.stage_fixture(v2.FIXTURE.read_text(encoding="utf8")),
                         v2.FIXTURE.read_text(encoding="utf8"))
        for path in original.keys() - {w.GOAL, d.TELEMETRY}:
            self.assertEqual(staged[path], original[path])
        for call in ("tryAcquirePlannerSlot(", "acquireProbe(", "findFreshPathTo("):
            self.assertEqual(staged[w.GOAL].count(call), original[w.GOAL].count(call))
        self.assertEqual(staged[d.TELEMETRY].count("water_state_b64"), 1)
        self.assertEqual(staged[d.TELEMETRY].count("water_events_b64"), 1)
        self.assertIn("WATER_BEFORE", staged[w.GOAL])
        self.assertIn("FRESH_CLASSIFIED", staged[w.GOAL])

    def test_receipt_identity_and_event_census(self):
        ids = [{"slot": str(i), "uuid": f"actor-{i}"} for i in range(64)]
        rows = [{"slot": str(i), "tick": str(t), d.STATE_COL: enc(f"tick={t}|uuid=actor-{i}|state"),
                 d.EVENT_COL: enc("PLAN_ADMISSION site=WATER admitted=true\nWATER_PLAN planned=false")
                 if (t, i) == (0, 0) else ""}
                for t in range(480) for i in range(64)]
        result = d.receipt_census(rows, ids)
        self.assertEqual(result["rows"], 30720)
        self.assertEqual(result["events"], {"PLAN_ADMISSION": 1, "WATER_PLAN": 1})
        self.assertEqual(result["per_actor_event_counts"][1], {})
        rows[0][d.STATE_COL] = enc("tick=0|uuid=wrong|state")
        with self.assertRaisesRegex(RuntimeError, "actor/tick identity"):
            d.receipt_census(rows, ids)


if __name__ == "__main__":
    unittest.main()
