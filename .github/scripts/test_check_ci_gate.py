import unittest

from check_ci_gate import ALWAYS_REQUIRED, gate_failures


def successful_needs(*, performance="false", candidate="false"):
    needs = {name: {"result": "success"} for name in ALWAYS_REQUIRED}
    needs["performance-paths"]["outputs"] = {
        "changed": performance,
        "candidate-required": candidate,
    }
    needs["performance-fixture"] = {"result": "skipped"}
    needs["dependency-candidate"] = {"result": "skipped"}
    return needs


class CiGateTest(unittest.TestCase):
    def test_unrelated_pr(self):
        self.assertEqual(gate_failures(successful_needs(), "pull_request"), [])

    def test_mandatory_jobs_fail_closed(self):
        for job in ALWAYS_REQUIRED:
            for result in ("failure", "cancelled", "skipped", "missing"):
                with self.subTest(job=job, result=result):
                    needs = successful_needs()
                    if result == "missing":
                        del needs[job]
                    else:
                        needs[job]["result"] = result
                    self.assertIn(f"{job}={result}", gate_failures(needs, "pull_request"))

    def test_required_performance(self):
        for event in ("pull_request", "push"):
            needs = successful_needs(performance="true")
            self.assertEqual(gate_failures(needs, event), ["performance-fixture=skipped"])
            needs["performance-fixture"]["result"] = "success"
            self.assertEqual(gate_failures(needs, event), [])

    def test_nightly_performance_is_nonblocking(self):
        needs = successful_needs(performance="true")
        needs["performance-fixture"]["result"] = "failure"
        self.assertEqual(gate_failures(needs, "schedule"), [])
        needs["android-platform-tests"]["result"] = "failure"
        self.assertEqual(gate_failures(needs, "schedule"), ["android-platform-tests=failure"])

    def test_candidate_required_for_relevant_changes(self):
        needs = successful_needs(candidate="true")
        for result in ("skipped", "failure", "cancelled"):
            needs["dependency-candidate"]["result"] = result
            self.assertEqual(gate_failures(needs, "pull_request"), [f"dependency-candidate={result}"])
        needs["dependency-candidate"]["result"] = "success"
        self.assertEqual(gate_failures(needs, "pull_request"), [])

    def test_detector_cannot_silently_omit_required_decision(self):
        for key in ("changed", "candidate-required"):
            needs = successful_needs()
            del needs["performance-paths"]["outputs"][key]
            self.assertIn(f"performance-paths.{key}=missing or invalid", gate_failures(needs, "pull_request"))

    def test_optional_failures_do_not_mask_mandatory_failures(self):
        needs = successful_needs()
        needs["performance-fixture"]["result"] = "failure"
        needs["dependency-candidate"]["result"] = "failure"
        needs["supply-chain"]["result"] = "cancelled"
        self.assertEqual(gate_failures(needs, "pull_request"), ["supply-chain=cancelled"])


if __name__ == "__main__":
    unittest.main()
