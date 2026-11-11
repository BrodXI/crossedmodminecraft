import unittest

from analyze_probe_context import FLAGS, MIN_LONG, classify


def probe(*flags, prior=95, deadline=105, remaining=4):
    return {"flags": str(sum(FLAGS[f] for f in flags)), "now": "100",
            "prior_fresh": str(prior), "prior_deadline": str(deadline),
            "remaining": str(remaining)}


class ProbeContextTests(unittest.TestCase):
    def test_separates_active_exact_task_from_drift(self):
        labels, age = classify(probe("pending", "active_task", "target_drift", "invalidated"), .5)
        self.assertEqual(age, 5)
        self.assertIn("early_exact_task", labels)
        self.assertNotIn("early_target_drift_no_task", labels)

    def test_only_owned_safe_moving_incomplete_long_partial_qualifies_bucket(self):
        flags = ("target_drift", "invalidated", "live", "owned", "safe", "grounded")
        labels, _ = classify(probe(*flags), .5)
        self.assertIn("early_drift_safe_owned_incomplete_3plus_moving", labels)
        labels, _ = classify(probe(*flags, "finished"), .5)
        self.assertNotIn("early_drift_safe_owned_incomplete_3plus_moving", labels)
        labels, _ = classify(probe(*flags, remaining=1), .5)
        self.assertNotIn("early_drift_safe_owned_incomplete_3plus_moving", labels)
        labels, _ = classify(probe(*flags), .1)
        self.assertIn("stationary_last5", labels)
        self.assertNotIn("early_drift_safe_owned_incomplete_3plus_moving", labels)

    def test_deadline_and_prior_fresh_distinct(self):
        labels, _ = classify(probe("target_drift", "invalidated", deadline=100), .5)
        self.assertIn("early_other_no_task", labels)
        self.assertNotIn("early_target_drift_no_task", labels)
        labels, age = classify(probe("target_drift", "invalidated", prior=MIN_LONG), .5)
        self.assertIsNone(age)
        self.assertIn("first_or_reset", labels)
        labels, _ = classify(probe("target_drift", "invalidated", prior=90), .5)
        self.assertIn("normal_or_late", labels)


if __name__ == "__main__":
    unittest.main()
