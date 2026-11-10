"""Pure-Python fail-closed discovery test. No Minecraft/JVM/network needed."""
from __future__ import annotations

import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from verify_cloud_test_registration import inventory


class TestCloudGameTestRegistration(unittest.TestCase):
    def setUp(self):
        self.tmp = TemporaryDirectory(prefix="crossed-cloud-registration-")
        self.root = Path(self.tmp.name)
        tests = self.root / "src/gametest/java/sample"
        resources = self.root / "src/gametest/resources"
        unit = self.root / "src/test/java/sample"
        tests.mkdir(parents=True)
        resources.mkdir(parents=True)
        unit.mkdir(parents=True)
        self.test = tests / "Cases.java"
        self.junit = unit / "UnitTest.java"
        self.manifest = resources / "fabric.mod.json"
        self.test.write_text("package sample;\n@GameTest(templateName=\"empty\") void first() {}\n", encoding="utf8")
        self.junit.write_text("@Test void test() {}\n", encoding="utf8")
        self.manifest.write_text(json.dumps({"entrypoints": {"fabric-gametest": ["sample.Cases"]}}))

    def tearDown(self):
        self.tmp.cleanup()

    def test_healthy_fixture_registers_every_game_test(self):
        x = inventory(self.root)
        self.assertEqual(x["status"], "STATIC_DISCOVERY_PASS_NOT_A_TEST_RUN")
        self.assertEqual(x["registered_gametest_annotation_count"], 1)
        self.assertEqual(x["unregistered_gametest_annotation_count"], 0)

    def test_unregistered_fabric_class_is_a_failure(self):
        (self.root / "src/gametest/java/sample/Hidden.java").write_text("@GameTest void hidden() {}")
        x = inventory(self.root)
        self.assertEqual(x["status"], "STATIC_DISCOVERY_FAIL_NOT_ALL_TESTS_ENABLED")
        self.assertEqual(x["registered_gametest_annotation_count"], 1)
        self.assertEqual(x["unregistered_gametest_annotation_count"], 1)
        self.assertIn("sample.Hidden", str(x["problems"]))

    def test_required_false_fails_closed(self):
        self.test.write_text("@GameTest(required = false) void optional() {}")
        x = inventory(self.root)
        self.assertEqual(x["optional_gametest_count"], 1)
        self.assertTrue(x["problems"])

    def test_junit_disabled_annotation_fails_closed(self):
        self.junit.write_text("@Disabled\n@Test void skipped() {}")
        x = inventory(self.root)
        self.assertTrue(x["disabled_junit_files"])
        self.assertEqual(x["status"], "STATIC_DISCOVERY_FAIL_NOT_ALL_TESTS_ENABLED")

    def test_duplicate_registration_rejected(self):
        self.manifest.write_text(json.dumps({"entrypoints": {"fabric-gametest": ["sample.Cases", "sample.Cases"]}}))
        with self.assertRaisesRegex(RuntimeError, "duplicate"):
            inventory(self.root)


if __name__ == "__main__":
    unittest.main()
