#!/usr/bin/env python3
"""Automated verification suite covering all 11 Phase-6 version & workflow lifecycle scenarios in isolated temp Git repos."""

from __future__ import annotations

import json
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
VALIDATE_VERSION = REPO_ROOT / "scripts/ci/validate_version.py"
GENERATE_CHANGELOG = REPO_ROOT / "scripts/ci/generate_changelog.py"
VALIDATE_WORKFLOWS = REPO_ROOT / "scripts/ci/validate_workflows.py"
WORKFLOW_LIFECYCLE = REPO_ROOT / "scripts/ci/workflow_lifecycle.py"


def git(cwd: Path, *args: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(["git", *args], cwd=str(cwd), capture_output=True, text=True, check=True)


def run_py(script: Path, cwd: Path, *args: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(["python3", str(script), *args], cwd=str(cwd), capture_output=True, text=True, check=False)


def init_sample_repo(tmp: Path) -> Path:
    repo = tmp / "sample"
    repo.mkdir()
    git(repo, "init")
    git(repo, "config", "user.email", "ci-test@example.com")
    git(repo, "config", "user.name", "CI Test")
    shutil.copytree(REPO_ROOT / ".github", repo / ".github")
    shutil.copytree(REPO_ROOT / "scripts", repo / "scripts")
    (repo / "app").mkdir()
    (repo / "app/App.kt").write_text("// app v1\n", encoding="utf-8")

    manifest = {
        "schemaVersion": 1,
        "appName": "NexoDL",
        "applicationId": "com.an.nexo.download",
        "activeChannel": "stable",
        "minimumSupportedVersionCode": 1,
        "stable": {
            "versionName": "1.0.0",
            "versionCode": 1,
            "tag": "v1.0.0",
            "releaseDate": "2026-12-01",
            "status": "released",
            "releaseNotes": "Initial stable"
        },
        "beta": {
            "versionName": "1.1.0-beta.1",
            "versionCode": 2,
            "tag": "v1.1.0-beta.1",
            "releaseDate": "2026-12-02",
            "status": "released",
            "releaseNotes": "First beta"
        },
        "versionHistory": [
            {
                "versionName": "1.0.0",
                "versionCode": 1,
                "channel": "stable",
                "tag": "v1.0.0",
                "releaseDate": "2026-12-01",
                "status": "released",
                "releaseNotes": ["Initial stable"]
            },
            {
                "versionName": "1.1.0-beta.1",
                "versionCode": 2,
                "channel": "beta",
                "tag": "v1.1.0-beta.1",
                "releaseDate": "2026-12-02",
                "status": "released",
                "releaseNotes": ["First beta"]
            }
        ]
    }
    (repo / "version.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    # Commit stable at v1.0.0 first, then beta at v1.1.0-beta.1
    initial_stable = {
        "schemaVersion": 1,
        "appName": "NexoDL",
        "applicationId": "com.an.nexo.download",
        "activeChannel": "stable",
        "minimumSupportedVersionCode": 1,
        "stable": manifest["stable"],
        "beta": {
            "versionName": "1.1.0-beta.1",
            "versionCode": 2,
            "tag": "v1.1.0-beta.1",
            "releaseDate": "2026-12-02",
            "status": "draft",
            "releaseNotes": "Pending beta"
        },
        "versionHistory": [manifest["versionHistory"][0]]
    }
    (repo / "version.json").write_text(json.dumps(initial_stable, indent=2), encoding="utf-8")
    git(repo, "add", ".")
    git(repo, "commit", "-m", "feat: release v1.0.0 stable")
    git(repo, "tag", "-a", "v1.0.0", "-m", "Release 1.0.0")

    (repo / "version.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    git(repo, "add", "version.json")
    git(repo, "commit", "-m", "feat: release v1.1.0-beta.1")
    git(repo, "tag", "-a", "v1.1.0-beta.1", "-m", "Beta 1.1.0-beta.1")
    return repo


class LifecycleSystemTests(unittest.TestCase):
    def test_1_valid_bump_and_separated_changelogs(self) -> None:
        with tempfile.TemporaryDirectory() as d:
            repo = init_sample_repo(Path(d))
            data = json.loads((repo / "version.json").read_text(encoding="utf-8"))
            data["beta"].update({"versionName": "1.1.0-beta.2", "versionCode": 3, "tag": "v1.1.0-beta.2", "status": "draft"})
            data["versionHistory"].append({
                "versionName": "1.1.0-beta.2",
                "versionCode": 3,
                "channel": "beta",
                "tag": "v1.1.0-beta.2",
                "releaseDate": "2026-12-03",
                "status": "draft",
                "releaseNotes": ["Second beta"]
            })
            (repo / "version.json").write_text(json.dumps(data, indent=2), encoding="utf-8")
            git(repo, "add", "version.json")
            git(repo, "commit", "-m", "chore: bump beta to 3")

            res = run_py(VALIDATE_VERSION, repo, "--root", str(repo), "--require-git-history")
            self.assertEqual(res.returncode, 0, res.stderr)

            cl_res = run_py(GENERATE_CHANGELOG, repo, "--root", str(repo))
            self.assertEqual(cl_res.returncode, 0, cl_res.stderr)
            stable_md = (repo / "CHANGELOG.md").read_text(encoding="utf-8")
            beta_md = (repo / "CHANGELOG-BETA.md").read_text(encoding="utf-8")
            self.assertNotIn("1.1.0-beta", stable_md)
            self.assertIn("1.1.0-beta.2", beta_md)

    def test_2_duplicate_and_lower_version_code_blocked(self) -> None:
        with tempfile.TemporaryDirectory() as d:
            repo = init_sample_repo(Path(d))
            data = json.loads((repo / "version.json").read_text(encoding="utf-8"))
            # Reuse code 1 for new stable 1.0.1
            data["stable"].update({"versionName": "1.0.1", "versionCode": 1, "tag": "v1.0.1", "status": "draft"})
            (repo / "version.json").write_text(json.dumps(data, indent=2), encoding="utf-8")
            res = run_py(VALIDATE_VERSION, repo, "--root", str(repo), "--require-git-history")
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("reuse", res.stderr.lower())

            # Lower than max historical (2) when creating 1.0.1 with code 1 vs new code
            data["stable"].update({"versionName": "1.2.0", "versionCode": 1, "tag": "v1.2.0", "status": "draft"})
            (repo / "version.json").write_text(json.dumps(data, indent=2), encoding="utf-8")
            res2 = run_py(VALIDATE_VERSION, repo, "--root", str(repo), "--require-git-history")
            self.assertNotEqual(res2.returncode, 0)

    def test_3_mutating_released_version_code_blocked_but_changelog_edit_allowed(self) -> None:
        with tempfile.TemporaryDirectory() as d:
            repo = init_sample_repo(Path(d))
            data = json.loads((repo / "version.json").read_text(encoding="utf-8"))
            # Changelog-only edit on 1.0.0 must SUCCEED
            data["versionHistory"][0]["releaseNotes"].append("Clarified release note without new code")
            (repo / "version.json").write_text(json.dumps(data, indent=2), encoding="utf-8")
            ok_res = run_py(VALIDATE_VERSION, repo, "--root", str(repo), "--require-git-history")
            self.assertEqual(ok_res.returncode, 0, ok_res.stderr)

            # Mutating 1.0.0 versionCode from 1 -> 99 must FAIL
            data["stable"]["versionCode"] = 99
            (repo / "version.json").write_text(json.dumps(data, indent=2), encoding="utf-8")
            bad_res = run_py(VALIDATE_VERSION, repo, "--root", str(repo), "--require-git-history")
            self.assertNotEqual(bad_res.returncode, 0)

    def test_4_missing_tag_and_shallow_git_history_blocked(self) -> None:
        with tempfile.TemporaryDirectory() as d:
            repo = init_sample_repo(Path(d))
            git(repo, "tag", "-d", "v1.0.0")
            res = run_py(VALIDATE_VERSION, repo, "--root", str(repo), "--require-git-history")
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("Missing Git tag", res.stderr)

            # Test shallow clone detection
            repo2 = init_sample_repo(Path(d) / "sub") if False else None
            shallow_dir = Path(d) / "shallow"
            git(repo, "tag", "-a", "v1.0.0", "-m", "restore")
            git(repo, "commit", "--allow-empty", "-m", "second commit")
            subprocess.run(
                ["git", "clone", "--depth", "1", f"file://{repo}", str(shallow_dir)],
                check=True,
                capture_output=True,
            )
            res_shallow = run_py(VALIDATE_VERSION, shallow_dir, "--root", str(shallow_dir), "--require-git-history")
            self.assertNotEqual(res_shallow.returncode, 0)
            self.assertIn("Shallow Git repository", res_shallow.stderr)

    def test_5_workflow_validation_breaking_diff_and_independent_rollback(self) -> None:
        with tempfile.TemporaryDirectory() as d:
            repo = init_sample_repo(Path(d))
            wf_ok = run_py(VALIDATE_WORKFLOWS, repo, "--root", str(repo))
            self.assertEqual(wf_ok.returncode, 0, wf_ok.stderr)

            c1 = git(repo, "rev-parse", "HEAD").stdout.strip()
            # Make an app source change + a breaking workflow change
            (repo / "app/App.kt").write_text("// app v2 feature\n", encoding="utf-8")
            reusable = repo / ".github/workflows/reusable-android-build.yml"
            reusable.write_text(
                reusable.read_text(encoding="utf-8").replace("channel:", "release_channel:"),
                encoding="utf-8",
            )
            git(repo, "add", ".")
            git(repo, "commit", "-m", "feat+ci: change app and workflow input")

            diff_res = run_py(VALIDATE_WORKFLOWS, repo, "--root", str(repo), "--diff-base", c1)
            self.assertEqual(diff_res.returncode, 0, diff_res.stderr)
            self.assertIn("breaking", diff_res.stdout)

            # Independent rollback of workflows ONLY back to c1
            rb_res = run_py(WORKFLOW_LIFECYCLE, repo, "--root", str(repo), "rollback", "--to", c1, "--apply")
            self.assertEqual(rb_res.returncode, 0, rb_res.stderr)

            # App source change MUST remain intact & tags untouched!
            self.assertIn("app v2 feature", (repo / "app/App.kt").read_text(encoding="utf-8"))
            self.assertIn("channel:", reusable.read_text(encoding="utf-8"))
            tags = git(repo, "tag", "-l").stdout.splitlines()
            self.assertIn("v1.0.0", tags)
            self.assertIn("v1.1.0-beta.1", tags)

            # Invalid GitHub Actions shell like `shell: python3` must be blocked
            stable_wf = repo / ".github/workflows/release-stable.yml"
            stable_wf.write_text(
                stable_wf.read_text(encoding="utf-8").replace("shell: bash", "shell: python3", 1),
                encoding="utf-8",
            )
            bad_shell = run_py(VALIDATE_WORKFLOWS, repo, "--root", str(repo))
            self.assertNotEqual(bad_shell.returncode, 0)
            self.assertIn("invalid GitHub Actions shell", bad_shell.stderr)


if __name__ == "__main__":
    unittest.main(verbosity=2)
