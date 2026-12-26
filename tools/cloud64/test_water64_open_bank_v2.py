"""Water v2 changes real dry terrain only; v1 remains independently locked."""
import unittest

import run_water64 as v1
import run_water64_open_bank_v2 as v2
import run_w11 as w


class Water64OpenBankV2Tests(unittest.TestCase):
    def test_assets_and_identical_observer(self):
        source = v2.FIXTURE.read_text(encoding="utf8")
        self.assertEqual(v2.stage_fixture(source), source)
        self.assertNotEqual(v1.FIXTURE_SHA, v2.FIXTURE_SHA)
        with self.assertRaisesRegex(RuntimeError, "fixture lock"):
            v2.stage_fixture(source + "\n")
        p1, s1 = v1.patches()
        p2, s2 = v2.patches()
        self.assertEqual(p1, p2)
        self.assertEqual(s1["observer_mode"], "water64_open_bank_v1")
        self.assertEqual(s2["observer_mode"], "water64_open_bank_v2")
        self.assertEqual(w.cloud.sha(p2[w.AI / "W11PerfTelemetry.java"].encode("utf8")),
                         "07ecea717655431c77a927678ce96a7c680477cd06ac5742ccfe065adbaed8b0")

    def test_phase_specific_physical_bounds(self):
        self.assertTrue(v2.runner_bounds(100, (35,75,0.5), 140))
        self.assertFalse(v2.runner_bounds(100, (35,75,4), 140))
        self.assertFalse(v1.v1_runner_bounds(440, (110,77,5), 140))
        self.assertTrue(v2.runner_bounds(440, (110,77,5), 140))
        self.assertFalse(v2.runner_bounds(440, (196,77,0), 140))
        self.assertFalse(v2.runner_bounds(440, (110,72.9,0), 140))
        self.assertFalse(v2.runner_bounds(440, (110,77,25), 140))
        self.assertTrue(v2.actor_bounds((100,77,25)))
        self.assertFalse(v2.actor_bounds((30,77,25)))
        self.assertFalse(v2.actor_bounds((100,72.8,0)))
