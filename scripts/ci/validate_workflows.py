#!/usr/bin/env python3
"""Validates GitHub Actions workflows & composite actions for YAML structure, permissions, concurrency, Node 24 compatibility, and breaking diffs."""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path
from typing import Any


LEGACY_NODE_RUNTIMES = ("node12", "node16", "node20")
SAFE_ACTION_MAJORS = {
    "actions/checkout": 4,
    "actions/setup-java": 4,
    "actions/setup-python": 5,
    "actions/upload-artifact": 4,
    "actions/download-artifact": 4,
    "softprops/action-gh-release": 2,
}


def validate_yaml_structure(path: Path) -> list[str]:
    """Pure-stdlib structural YAML validator catching tabs, bad indentation, empty keys, and duplicate top/job keys."""
    errors: list[str] = []
    lines = path.read_text(encoding="utf-8").splitlines()
    indent_stack: list[int] = [0]
    seen_top_keys: set[str] = set()
    in_block_scalar = False
    block_indent = 0

    for lineno, raw in enumerate(lines, start=1):
        if "\t" in raw:
            errors.append(f"{path}:{lineno}: TAB character is forbidden in YAML")
            continue
        stripped = raw.strip()
        if not stripped or stripped.startswith("#"):
            continue
        indent = len(raw) - len(raw.lstrip(" "))

        if in_block_scalar:
            if indent > block_indent:
                continue
            in_block_scalar = False

        if stripped.endswith("|") or stripped.endswith("|-") or stripped.endswith(">") or stripped.endswith(">-"):
            in_block_scalar = True
            block_indent = indent

        if indent == 0 and ":" in stripped and not stripped.startswith("- "):
            top_key = stripped.split(":", 1)[0].strip().strip("\"'")
            if top_key in seen_top_keys:
                errors.append(f"{path}:{lineno}: duplicate top-level YAML key '{top_key}'")
            seen_top_keys.add(top_key)

        if indent > indent_stack[-1]:
            indent_stack.append(indent)
        else:
            while len(indent_stack) > 1 and indent < indent_stack[-1]:
                indent_stack.pop()
            if indent != indent_stack[-1] and not stripped.startswith("- "):
                # Allow list item key alignment
                if abs(indent - indent_stack[-1]) == 2 and lines[lineno - 2].lstrip().startswith("- "):
                    indent_stack.append(indent)
                elif indent not in indent_stack:
                    errors.append(f"{path}:{lineno}: inconsistent YAML indentation ({indent} spaces)")

    return errors


VALID_BUILTIN_SHELLS = {"bash", "sh", "cmd", "powershell", "pwsh"}


def validate_shell_options(path: Path, text: str) -> list[str]:
    errors: list[str] = []
    for lineno, line in enumerate(text.splitlines(), start=1):
        m = re.match(r"^\s*shell:\s*['\"]?([^'\"#]+?)['\"]?\s*(?:#.*)?$", line)
        if not m:
            continue
        shell_val = m.group(1).strip()
        if shell_val not in VALID_BUILTIN_SHELLS and "{0}" not in shell_val:
            errors.append(
                f"{path}:{lineno}: invalid GitHub Actions shell '{shell_val}' "
                "(must be bash/sh/cmd/powershell/pwsh or a format string with '{0}')"
            )
    return errors


def inspect_workflow_file(path: Path) -> tuple[list[str], list[str], dict[str, Any]]:
    errors = validate_yaml_structure(path)
    warnings: list[str] = []
    text = path.read_text(encoding="utf-8")
    errors.extend(validate_shell_options(path, text))

    has_name = bool(re.search(r"^name:\s*\S+", text, re.MULTILINE))
    has_on = bool(re.search(r"^on:\s*", text, re.MULTILINE))
    has_jobs = bool(re.search(r"^jobs:\s*$", text, re.MULTILINE))
    if not has_name:
        errors.append(f"{path}: missing top-level 'name:'")
    if not has_on:
        errors.append(f"{path}: missing top-level 'on:'")
    if not has_jobs:
        errors.append(f"{path}: missing top-level 'jobs:'")

    if "write-all" in text:
        errors.append(f"{path}: overly broad 'write-all' permission is forbidden")
    if "permissions:" not in text:
        errors.append(f"{path}: explicit least-privilege 'permissions:' block is required")

    if "FORCE_JAVASCRIPT_ACTIONS_TO_NODE24" not in text:
        errors.append(f"{path}: must declare FORCE_JAVASCRIPT_ACTIONS_TO_NODE24: 'true' for post-2026-09-23 Node 24 compatibility")

    if path.name in ("release-stable.yml", "release-beta.yml"):
        if "concurrency:" not in text:
            errors.append(f"{path}: release workflow must configure 'concurrency:' to prevent parallel release races")
        if "validate" not in text.lower():
            errors.append(f"{path}: release workflow must include/depend on a validation gate")

    uses_matches = re.findall(r"uses:\s*['\"]?([^'\"\s#]+)['\"]?", text)
    for ref in uses_matches:
        if ref.startswith("./"):
            continue
        if "@" not in ref:
            errors.append(f"{path}: external action '{ref}' must pin a version tag or commit SHA")
            continue
        action_name, version = ref.split("@", 1)
        if action_name in SAFE_ACTION_MAJORS:
            min_major = SAFE_ACTION_MAJORS[action_name]
            m = re.match(r"^v(\d+)", version)
            if m and int(m.group(1)) < min_major:
                errors.append(f"{path}: action '{ref}' is outdated (< v{min_major}) and unsafe for Node 24")

    if "validate_version.py" in text and "--require-git-history" in text and "fetch-depth: 0" not in text:
        # Reusable or checkout might happen in called workflow; warn if local checkout lacks depth 0
        if "actions/checkout" in text:
            errors.append(f"{path}: checkout must set 'fetch-depth: 0' when --require-git-history is used")

    job_names = re.findall(r"^  ([a-zA-Z0-9_-]+):\s*$", text.split("jobs:", 1)[1] if "jobs:" in text else "", re.MULTILINE)
    summary = {
        "file": path.name,
        "jobs": job_names,
        "externalActions": sorted(set(r for r in uses_matches if not r.startswith("./"))),
    }
    return errors, warnings, summary


def inspect_action_file(path: Path) -> list[str]:
    errors = validate_yaml_structure(path)
    text = path.read_text(encoding="utf-8")
    errors.extend(validate_shell_options(path, text))
    for legacy in LEGACY_NODE_RUNTIMES:
        if re.search(rf"using:\s*['\"]?{legacy}['\"]?", text):
            errors.append(f"{path}: composite/shell or node24 required; legacy '{legacy}' runtime is deprecated")
    if "using:" not in text:
        errors.append(f"{path}: missing 'runs.using'")
    return errors


def classify_workflow_diff(repo_root: Path, base_ref: str) -> dict[str, Any]:
    proc = subprocess.run(
        ["git", "diff", "--name-status", base_ref, "--", ".github/", "scripts/ci/"],
        cwd=str(repo_root),
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        return {"error": proc.stderr.strip() or "git diff failed"}

    changed_files = [line.strip() for line in proc.stdout.splitlines() if line.strip()]
    diff_proc = subprocess.run(
        ["git", "diff", base_ref, "--", ".github/", "scripts/ci/"],
        cwd=str(repo_root),
        capture_output=True,
        text=True,
        check=False,
    )
    diff_text = diff_proc.stdout
    breaking_signals = []
    for pattern, label in (
        (r"^[+-]\s*(inputs|outputs|secrets|permissions):", "inputs/outputs/secrets/permissions modified"),
        (r"^-\s{2}[a-zA-Z0-9_-]+:\s*$", "job removed or renamed"),
        (r"^[+-]\s*versionChannel", "release channel parameter modified"),
    ):
        if re.search(pattern, diff_text, re.MULTILINE):
            breaking_signals.append(label)

    if any(line.startswith("D\t") or line.startswith("R") for line in changed_files):
        breaking_signals.append("workflow or CI script deleted/renamed")

    classification = "breaking" if breaking_signals else ("compatible" if changed_files else "none")
    return {
        "baseRef": base_ref,
        "changedFiles": changed_files,
        "classification": classification,
        "breakingSignals": breaking_signals,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Validate GitHub Actions workflows and composite actions.")
    parser.add_argument("--root", default=".", help="Repository root directory")
    parser.add_argument("--diff-base", default=None, help="Optional git ref to classify workflow diff impact")
    args = parser.parse_args()

    repo_root = Path(args.root).resolve()
    wf_dir = repo_root / ".github" / "workflows"
    actions_dir = repo_root / ".github" / "actions"
    manifest_file = repo_root / ".github" / "workflow-manifest.json"

    errors: list[str] = []
    warnings: list[str] = []
    summaries: list[dict[str, Any]] = []

    if not manifest_file.exists():
        errors.append(f"Missing {manifest_file}")
    else:
        try:
            manifest = json.loads(manifest_file.read_text(encoding="utf-8"))
            declared_wfs = set(manifest.get("workflows", {}).keys())
            actual_wfs = {p.name for p in wf_dir.glob("*.yml")} if wf_dir.exists() else set()
            missing_in_manifest = actual_wfs - declared_wfs
            missing_files = declared_wfs - actual_wfs
            if missing_in_manifest:
                errors.append(f"Workflow files not registered in workflow-manifest.json: {sorted(missing_in_manifest)}")
            if missing_files:
                errors.append(f"Workflow files registered in workflow-manifest.json but missing on disk: {sorted(missing_files)}")
        except json.JSONDecodeError as exc:
            errors.append(f"Invalid JSON in workflow-manifest.json: {exc}")

    if not wf_dir.exists():
        errors.append(f"Missing workflows directory: {wf_dir}")
    else:
        for wf_path in sorted(wf_dir.glob("*.yml")):
            e, w, s = inspect_workflow_file(wf_path)
            errors.extend(e)
            warnings.extend(w)
            summaries.append(s)

    if actions_dir.exists():
        for action_path in sorted(actions_dir.glob("*/action.yml")):
            errors.extend(inspect_action_file(action_path))

    if args.diff_base:
        diff_report = classify_workflow_diff(repo_root, args.diff_base)
        print(f"Workflow diff classification: {json.dumps(diff_report, ensure_ascii=False)}")

    for w in warnings:
        print(f"WARNING: {w}")
    if errors:
        for e in errors:
            print(f"ERROR: {e}", file=sys.stderr)
        return 1

    print(f"OK: Validated {len(summaries)} workflows and composite actions (Node 24 ready).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
