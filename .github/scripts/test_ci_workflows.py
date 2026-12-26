#!/usr/bin/env python3
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WORKFLOWS = ROOT / ".github/workflows"


def workflow(name):
    return json.loads(subprocess.check_output(["yq", "-o=json", ".", WORKFLOWS / name]))


def action(job, name):
    return next(step for step in job["steps"] if step.get("uses", "").split("@")[0] == name)


class CiWorkflowsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        pipeline = workflow("ci_pipeline.yml")
        cls.pipeline_name = pipeline["name"]
        cls.ci = pipeline["jobs"]
        cls.gate = cls.ci["product-ci-final-build"]
        cls.deploy = workflow("deploy_development_applications.yml")
        cls.image = cls.deploy["jobs"]["build-api-image"]

    def test_build_runs_alongside_tests_and_all_checks_reach_gate(self):
        self.assertEqual(self.ci["build"]["needs"], "prepare")
        required = {"prepare", "build", "unit-tests", "rule-tests", "integration-tests", "release-pipeline-tests"}
        self.assertTrue(required.issubset(self.gate["needs"]))
        self.assertEqual(self.gate["if"], "always()")
        self.assertIn("'product-ci-final-build'", self.gate["name"])

    def test_gate_requires_every_job_to_succeed(self):
        step = self.gate["steps"][0]
        self.assertEqual(step["env"]["RESULTS"], "${{ toJSON(needs) }}")
        jobs = {name: {"result": "success"} for name in self.gate["needs"]}

        def check(results):
            return subprocess.run(
                [sys.executable, "-c", step["run"]], capture_output=True, text=True,
                env={**os.environ, "RESULTS": json.dumps(results)},
            )

        self.assertEqual(check(jobs).returncode, 0)
        for name in jobs:
            for state in ("failure", "skipped", "cancelled"):
                with self.subTest(job=name, state=state):
                    result = check({**jobs, name: {"result": state}})
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIn(f"{name}: {state}", result.stdout)

    def test_automatic_deploy_requires_successful_main_ci_from_this_repository(self):
        trigger = self.deploy["on"]["workflow_run"]
        self.assertEqual(trigger["workflows"], [self.pipeline_name])
        self.assertEqual(trigger["branches"], ["main"])
        self.assertEqual(trigger["types"], ["completed"])
        condition = self.image["if"]
        self.assertIn("!cancelled()", condition)
        self.assertIn("needs.prepare-build.result == 'success'", condition)
        self.assertIn("github.event.workflow_run.conclusion == 'success'", condition)
        self.assertIn("github.event.workflow_run.head_repository.full_name == github.repository", condition)
        self.assertIn("github.event.workflow_run.head_branch == 'main'", condition)
        self.assertIn("github.event.workflow_run.event == 'push'", condition)
        self.assertIn("github.event.workflow_run.event == 'workflow_dispatch'", condition)
        publish = action(self.ci["build"], "actions/upload-artifact")
        self.assertIn("github.ref == 'refs/heads/main'", publish["if"])
        self.assertIn("github.event_name == 'push'", publish["if"])
        self.assertIn("github.event_name == 'workflow_dispatch'", publish["if"])

    def test_image_uses_jar_from_selected_run_and_commit(self):
        manual = self.deploy["jobs"]["prepare-build"]
        self.assertEqual(manual["if"], "github.event_name == 'workflow_dispatch'")
        self.assertIn("github.event.workflow_run.id", self.deploy["env"]["JAR_RUN_ID"])
        self.assertIn("github.event.workflow_run.head_sha", self.deploy["env"]["DEPLOY_SHA"])
        self.assertEqual(self.image["permissions"]["actions"], "read")
        self.assertEqual(action(self.image, "actions/checkout")["with"]["ref"], "${{ env.DEPLOY_SHA }}")
        download = action(self.image, "actions/download-artifact")["with"]
        self.assertEqual(download["github-token"], "${{ github.token }}")
        self.assertEqual(download["run-id"], "${{ env.JAR_RUN_ID }}")
        self.assertEqual(download["digest-mismatch"], "error")
        for job in (self.ci["build"], manual):
            upload = action(job, "actions/upload-artifact")["with"]
            self.assertEqual(upload["if-no-files-found"], "error")
            self.assertEqual(upload["name"], "api-jar-${{ github.sha }}")
            self.assertEqual(download["name"], upload["name"].replace("github.sha", "env.DEPLOY_SHA"))
            self.assertEqual(upload["path"], download["path"] + "bottlenote-api.jar")

    def test_image_tag_requires_checked_out_commit(self):
        step = next(step for step in self.image["steps"] if step.get("id") == "versions")
        head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
        with tempfile.TemporaryDirectory() as tmp:
            for sha in (head, "0" * 40):
                output = Path(tmp) / sha
                result = subprocess.run(
                    ["bash", "-e", "-c", step["run"]], cwd=ROOT, capture_output=True, text=True,
                    env={**os.environ, "GITHUB_OUTPUT": str(output), "DEPLOY_SHA": sha},
                )
                if sha == head:
                    self.assertEqual(result.returncode, 0, result.stderr)
                    self.assertEqual(output.read_text().strip(), f"api-image-tag=api_{head[:7]}")
                else:
                    self.assertNotEqual(result.returncode, 0)
                    self.assertFalse(output.exists())


if __name__ == "__main__":
    unittest.main()
