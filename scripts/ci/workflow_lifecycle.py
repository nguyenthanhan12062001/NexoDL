#!/usr/bin/env python3
"""Workflow lifecycle utility: inspects workflow history, diffs two commits, and performs independent workflow rollback without touching app source or release tags."""

from __future__ import annotations

import argparse
import json
import subprocess
import sys
from pathlib import Path


WORKFLOW_PATHS = [".github/workflows", ".github/actions", ".github/workflow-manifest.json", "scripts/ci"]


def run_git(repo_root: Path, *args: str) -> tuple[int, str, str]:
    proc = subprocess.run(
        ["git", *args],
        cwd=str(repo_root),
        capture_output=True,
        text=True,
        check=False,
    )
    return proc.returncode, proc.stdout.strip(), proc.stderr.strip()


def cmd_status(repo_root: Path) -> int:
    manifest_path = repo_root / ".github/workflow-manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8")) if manifest_path.exists() else {}
    rc_head, head_sha, _ = run_git(repo_root, "rev-parse", "HEAD")
    rc_log, wf_log, _ = run_git(repo_root, "log", "-n", "10", "--oneline", "--", *WORKFLOW_PATHS)
    print(json.dumps({
        "workflowManifestVersion": manifest.get("currentWorkflowVersion"),
        "nodeRuntimeTarget": manifest.get("nodeRuntimeTarget"),
        "headCommit": head_sha if rc_head == 0 else "NO_GIT_COMMIT",
        "recentWorkflowCommits": wf_log.splitlines() if rc_log == 0 and wf_log else [],
    }, indent=2, ensure_ascii=False))
    return 0


def cmd_diff(repo_root: Path, ref_from: str, ref_to: str) -> int:
    rc_stat, stat_out, err = run_git(repo_root, "diff", "--stat", ref_from, ref_to, "--", *WORKFLOW_PATHS)
    if rc_stat != 0:
        print(f"ERROR: {err}", file=sys.stderr)
        return 1
    rc_diff, patch_out, _ = run_git(repo_root, "diff", ref_from, ref_to, "--", *WORKFLOW_PATHS)
    print("=== WORKFLOW FILES CHANGED ===")
    print(stat_out or "(no workflow changes)")
    print("=== PATCH ===")
    print(patch_out)
    return 0


def cmd_rollback(repo_root: Path, target_commit: str, apply: bool) -> int:
    rc_verify, resolved_sha, err = run_git(repo_root, "rev-parse", "--verify", f"{target_commit}^{{commit}}")
    if rc_verify != 0:
        print(f"ERROR: Invalid target commit '{target_commit}': {err}", file=sys.stderr)
        return 1

    rc_head, before_sha, _ = run_git(repo_root, "rev-parse", "HEAD")
    rc_tags, tags_before, _ = run_git(repo_root, "tag", "-l")

    rc_files, files_at_target, _ = run_git(repo_root, "ls-tree", "-r", "--name-only", resolved_sha, "--", *WORKFLOW_PATHS)
    target_files = [f for f in files_at_target.splitlines() if f.strip()] if rc_files == 0 else []

    if not target_files:
        print(f"ERROR: Commit {resolved_sha[:8]} contains no tracked workflow files.", file=sys.stderr)
        return 1

    if not apply:
        print(json.dumps({
            "mode": "dry-run",
            "beforeCommit": before_sha,
            "targetWorkflowCommit": resolved_sha,
            "filesToRestore": target_files,
            "appSourceUntouched": True,
            "tagsPreserved": tags_before.splitlines() if tags_before else [],
        }, indent=2, ensure_ascii=False))
        return 0

    # Independent rollback: restore ONLY workflow paths from target commit, leaving app/ and version.json untouched
    rc_cur, current_files_out, _ = run_git(repo_root, "ls-files", "--", *WORKFLOW_PATHS)
    current_files = set(f for f in current_files_out.splitlines() if f.strip()) if rc_cur == 0 else set()
    removed_files = sorted(current_files - set(target_files))
    for rf in removed_files:
        run_git(repo_root, "rm", "-f", "--", rf)

    rc_co, _, co_err = run_git(repo_root, "checkout", resolved_sha, "--", *WORKFLOW_PATHS)
    if rc_co != 0:
        print(f"ERROR: Rollback checkout failed: {co_err}", file=sys.stderr)
        return 1

    rc_commit, _, commit_err = run_git(
        repo_root,
        "commit",
        "-m",
        f"ci(workflow): rollback CI/CD workflows to {resolved_sha[:8]} (source & tags untouched)",
    )
    if rc_commit != 0:
        print(f"ERROR: Rollback commit failed: {commit_err}", file=sys.stderr)
        return 1

    _, after_sha, _ = run_git(repo_root, "rev-parse", "HEAD")
    print(json.dumps({
        "mode": "applied",
        "beforeCommit": before_sha,
        "targetWorkflowCommit": resolved_sha,
        "rollbackCommit": after_sha,
        "restoredFiles": target_files,
        "removedNewerWorkflowFiles": removed_files,
        "tagsPreserved": True,
    }, indent=2, ensure_ascii=False))
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Manage GitHub Workflow lifecycle, diffs, and independent rollback.")
    parser.add_argument("--root", default=".", help="Repository root")
    sub = parser.add_subparsers(dest="cmd", required=True)

    sub.add_parser("status")

    p_diff = sub.add_parser("diff")
    p_diff.add_argument("--from", dest="ref_from", required=True)
    p_diff.add_argument("--to", dest="ref_to", default="HEAD")

    p_rb = sub.add_parser("rollback")
    p_rb.add_argument("--to", dest="target_commit", required=True)
    p_rb.add_argument("--apply", action="store_true", help="Apply independent rollback commit (default is dry-run)")

    args = parser.parse_args()
    root = Path(args.root).resolve()

    if args.cmd == "status":
        return cmd_status(root)
    if args.cmd == "diff":
        return cmd_diff(root, args.ref_from, args.to)
    if args.cmd == "rollback":
        return cmd_rollback(root, args.target_commit, args.apply)
    return 1


if __name__ == "__main__":
    sys.exit(main())
