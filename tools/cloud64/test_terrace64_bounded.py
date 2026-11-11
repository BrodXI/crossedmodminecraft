"""Contract tests for the separately locked bounded physical route."""
import ast
import unittest

import run_terrace64 as terrace
import run_terrace64_bounded as bounded
import run_w11 as w11


class BoundedTerraceTests(unittest.TestCase):
    def test_immutable_fixture_and_separate_lock(self):
        source=bounded.original()
        self.assertEqual(bounded.stage_fixture(source),source)
        self.assertNotEqual(bounded.LOCK["fixture_sha256"],terrace.LOCK["sha256"])
        self.assertEqual(bounded.LOCK["archived_geometry"],terrace.LOCK)
        def commands(s):
            return [ast.unparse(n) for n in ast.walk(ast.parse(s))
                    if isinstance(n,ast.Call) and isinstance(n.func,ast.Name) and n.func.id=="cmd"]
        self.assertEqual(commands(source),commands(terrace.stage_fixture(terrace.original())))
        with self.assertRaisesRegex(RuntimeError,"diverges"):
            bounded.stage_fixture(source+"\n")

    def test_only_real_carpet_input_changes(self):
        paths,sites=bounded.patches()
        java=paths[w11.AI/"W11PerfTelemetry.java"]
        self.assertEqual(java.count("player V7P0 move backward"),1)
        self.assertEqual(java.count("player V7P0 move forward"),1)
        self.assertIn("p.getX() >= 125.0",java)
        self.assertIn("p.getX() <= 65.0",java)
        self.assertNotIn("setAiDisabled(",java)
        self.assertNotIn("teleport(",java)
        self.assertEqual(sites["frames_exact"],480)
        self.assertEqual(sites["bounded_route_lock"],bounded.LOCK)
