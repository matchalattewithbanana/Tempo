import contextlib
import io
import json
import os
from pathlib import Path
import re
import textwrap
import unittest
from unittest.mock import patch


REQUIRED = {
    "performance-paths", "build-and-test", "android-platform-tests",
    "browser-extension-validation", "lint-baseline", "supply-chain",
}
CONDITIONAL = {"performance-fixture", "dependency-candidate"}
WORKFLOW = Path(__file__).resolve().parents[1] / "workflows" / "ci.yml"


def check_gate(jobs, event):
    workflow = WORKFLOW.read_text()
    gate = workflow.split("\n  ci-gate:\n", 1)[1]
    match = re.search(
        r"(?ms)^      - name: Verify all blocking outcomes\n.*?^        run: \|\n"
        r"          python3 - <<'PY'\n(.*?)^          PY$",
        gate,
    )
    if not match:
        raise AssertionError("Inline CI gate program not found")
    program = compile(textwrap.dedent(match.group(1)), str(WORKFLOW), "exec")
    with patch.dict(os.environ, {"NEEDS_JSON": json.dumps(jobs), "EVENT": event}), \
            contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
        try:
            exec(program, {})
        except SystemExit as error:
            return error.code
    return 0


def jobs(changed="false", dependency_changed="false"):
    result = {name: {"result": "success"} for name in REQUIRED | CONDITIONAL}
    result["performance-paths"]["outputs"] = {
        "changed": changed, "dependency-changed": dependency_changed,
    }
    return result


class CiGateTest(unittest.TestCase):
    def test_missing_jobs_fail_even_when_conditional(self):
        for name in REQUIRED | CONDITIONAL:
            with self.subTest(name=name):
                needs = jobs()
                del needs[name]
                self.assertTrue(check_gate(needs, "pull_request"))

    def test_failed_path_detection_with_missing_outputs_and_skipped_jobs_fails(self):
        for outputs in (None, {}, {"changed": "", "dependency-changed": ""}):
            with self.subTest(outputs=outputs):
                needs = jobs()
                needs["performance-paths"]["result"] = "failure"
                if outputs is None:
                    del needs["performance-paths"]["outputs"]
                else:
                    needs["performance-paths"]["outputs"] = outputs
                for name in CONDITIONAL:
                    needs[name]["result"] = "skipped"
                self.assertTrue(check_gate(needs, "pull_request"))

    def test_unexpected_job_fails(self):
        needs = jobs()
        needs["unexpected"] = {"result": "success"}
        self.assertTrue(check_gate(needs, "pull_request"))

    def test_required_jobs_must_succeed(self):
        for name in REQUIRED:
            for result in ("failure", "skipped", "cancelled", None, "unknown"):
                with self.subTest(name=name, result=result):
                    needs = jobs()
                    needs[name]["result"] = result
                    self.assertTrue(check_gate(needs, "pull_request"))

    def test_selectors_must_be_known(self):
        for selector in ("changed", "dependency-changed"):
            for value in (None, "", "TRUE", "unknown"):
                with self.subTest(selector=selector, value=value):
                    needs = jobs()
                    needs["performance-paths"]["outputs"][selector] = value
                    self.assertTrue(check_gate(needs, "pull_request"))
            needs = jobs()
            del needs["performance-paths"]["outputs"][selector]
            self.assertTrue(check_gate(needs, "push"))

    def test_conditional_jobs_follow_event_and_selectors(self):
        for event in ("pull_request", "merge_group", "workflow_dispatch", "push", "schedule"):
            for changed in ("true", "false"):
                for dependency in ("true", "false"):
                    for name in CONDITIONAL:
                        for result in ("failure", "skipped", "cancelled"):
                            with self.subTest(event=event, changed=changed, dependency=dependency, name=name, result=result):
                                needs = jobs(changed, dependency)
                                needs[name]["result"] = result
                                blocking = (
                                    name == "performance-fixture" and changed == "true"
                                    and event in {"pull_request", "merge_group", "workflow_dispatch"}
                                ) or (
                                    name == "dependency-candidate" and dependency == "true"
                                    and event in {"pull_request", "merge_group"}
                                )
                                self.assertEqual(bool(check_gate(needs, event)), blocking)

    def test_success_and_optional_skips(self):
        needs = jobs()
        for name in CONDITIONAL:
            needs[name]["result"] = "skipped"
        self.assertEqual(check_gate(needs, "pull_request"), 0)
        self.assertEqual(check_gate(jobs("true", "true"), "merge_group"), 0)


if __name__ == "__main__":
    unittest.main()
