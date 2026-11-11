"""Contracts for the read-only late shared-route lease diagnostic."""
import unittest

import run_terrace64_shared_lease_diag as diag
import run_terrace64_bounded as bounded
import run_w11 as w11


class SharedLeaseDiagnosticTests(unittest.TestCase):
    def test_exact_live_lease_and_owner_fields_are_captured(self):
        paths, sites = diag.patches()
        coordinator = paths[diag.COORD]
        for field in ("objectiveToken", "actionBlock", "standCell", "sequence",
                      "expiresAt", "corridorRadius", "committedCells", "claim=",
                      "getDebugStateKey()", "getDebugSummary()", "corridorHit"):
            self.assertIn(field, coordinator)
        goal = paths[w11.GOAL]
        self.assertIn("[TerraceSharedYield]", goal)
        self.assertIn("getTerraceSharedRouteDetails", goal)
        self.assertEqual(goal.count("shouldYieldToSharedRoute("),
                         w11.GOAL.read_text(encoding="utf8").count("shouldYieldToSharedRoute("))
        self.assertEqual(sites["exact_production_base"], diag.BASE)
        self.assertEqual(bounded.LOCK["fixture_sha256"], "4f0b5d611c414bf00ac642ebfbeac24f62c6e4218c7ece9ce82a7b36e7efa5a2")

    def test_instrumentation_does_not_change_movement_or_admission(self):
        paths, _ = diag.patches()
        goal = paths[w11.GOAL]
        self.assertIn("tryAcquirePlannerSlot(world, PlannerSite.FRONT_WALL)", goal)
        self.assertIn("this.mob.getNavigation().startMovingAlong(fresh, next.speed())", goal)
        self.assertNotIn("setAiDisabled(", goal)
        self.assertNotIn("teleport(", goal)
        coordinator = paths[diag.COORD]
        self.assertIn("return dimensionState != null && shouldYieldToSharedRoute(", coordinator)


if __name__ == "__main__":
    unittest.main()
