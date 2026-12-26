"""Keep qualified water observer bytes and independent scenario dispatch stable."""
import os
import unittest
from unittest.mock import patch

import run_water64 as water
import run_w11 as w11


class Water64Tests(unittest.TestCase):
    def test_qualified_fixture_and_telemetry(self):
        source = water.FIXTURE.read_text(encoding="utf8")
        self.assertEqual(water.stage_fixture(source), source)
        with self.assertRaisesRegex(RuntimeError, "fixture lock"):
            water.stage_fixture(source + "\n")
        paths, sites = water.patches()
        java = paths[w11.AI / "W11PerfTelemetry.java"]
        # Actual qualified open-bank baseline 42940050577.
        self.assertEqual(w11.cloud.sha(java.encode("utf8")),
                         "07ecea717655431c77a927678ce96a7c680477cd06ac5742ccfe065adbaed8b0")
        self.assertEqual(sites["observer_mode"], "water64_open_bank_v1")
        vanilla_paths, _ = w11.patches()
        self.assertNotEqual(vanilla_paths[w11.AI / "W11PerfTelemetry.java"], java)

    def test_exact_source_rejects_archive_overlay_and_wrong_dispatch(self):
        with patch.dict(os.environ, {"CROSSED64_CANDIDATE": "archive-test"}):
            with self.assertRaisesRegex(RuntimeError, "archive overlay"):
                w11.verify_checked_out_source()
        with patch.dict(os.environ, {"GITHUB_ACTIONS": "true", "GITHUB_SHA": "0" * 40,
                                     "CROSSED64_CANDIDATE": ""}):
            with self.assertRaisesRegex(RuntimeError, "commit mismatch"):
                w11.verify_checked_out_source()
