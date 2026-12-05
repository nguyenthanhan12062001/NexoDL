#!/usr/bin/env python3
"""Validates version.json integrity against monotonic rules, channel isolation, Git history, and Git tags."""

from __future__ import annotations

import argparse
import json
import subprocess
import sys
from pathlib import Path
from typing import Any


def run_git(repo_root: Path, *args: str) -> tuple[int, str, str]:
    proc = subprocess.run(
        ["git", *args],
        cwd=str(repo_root),
        capture_output=True,
        text=True,
        check=False,
    )
    return proc.returncode, proc.stdout.strip(), proc.stderr.strip()


def parse_version_manifest(raw: str, source_label: str) -> dict[str, Any]:
    try:
        data = json.loads(raw)
    except json.JSONDecodeError as exc:
        raise ValueError(f"{source_label}: invalid JSON ({exc})") from exc
    if not isinstance(data, dict):
        raise ValueError(f"{source_label}: root must be a JSON object")
    return data


def validate_manifest_schema(data: dict[str, Any], errors: list[str]) -> None:
    required_top = ["schemaVersion", "applicationId", "activeChannel", "minimumSupportedVersionCode", "stable", "beta"]
    for key in required_top:
        if key not in data:
            errors.append(f"Missing required field '{key}' in version.json")

    if errors:
        return

    active_channel = data["activeChannel"]
    if active_channel not in ("stable", "beta"):
        errors.append(f"activeChannel must be 'stable' or 'beta', got '{active_channel}'")

    min_supported = data["minimumSupportedVersionCode"]
    if not isinstance(min_supported, int) or min_supported < 1:
        errors.append("minimumSupportedVersionCode must be an integer >= 1")

    stable = data["stable"]
    beta = data["beta"]
    for ch_name, block in (("stable", stable), ("beta", beta)):
        if not isinstance(block, dict):
            errors.append(f"'{ch_name}' must be an object")
            continue
        for req in ("versionName", "versionCode", "tag", "status"):
            if req not in block:
                errors.append(f"'{ch_name}.{req}' is required")
        code = block.get("versionCode")
        vname = str(block.get("versionName", ""))
        tag = str(block.get("tag", ""))
        if not isinstance(code, int) or code < 1:
            errors.append(f"'{ch_name}.versionCode' must be an integer >= 1")
        elif isinstance(min_supported, int) and min_supported > code:
            errors.append(f"minimumSupportedVersionCode ({min_supported}) cannot exceed {ch_name}.versionCode ({code})")
        if not vname.strip():
            errors.append(f"'{ch_name}.versionName' cannot be blank")
        if not tag.startswith("v"):
            errors.append(f"'{ch_name}.tag' must start with 'v' (got '{tag}')")

    if isinstance(stable, dict) and isinstance(beta, dict):
        if stable.get("versionCode") == beta.get("versionCode"):
            errors.append(
                f"Channel isolation violation: stable.versionCode ({stable.get('versionCode')}) "
                f"and beta.versionCode ({beta.get('versionCode')}) must never share the same versionCode"
            )
        if stable.get("versionName") == beta.get("versionName"):
            errors.append("stable.versionName and beta.versionName must be distinct")
        if "beta" in str(stable.get("versionName", "")).lower() or "beta" in str(stable.get("tag", "")).lower():
            errors.append("stable channel versionName/tag must not contain 'beta'")
        if "beta" not in str(beta.get("versionName", "")).lower() or "beta" not in str(beta.get("tag", "")).lower():
            errors.append("beta channel versionName and tag must explicitly contain 'beta' (e.g. 1.1.0-beta.1 / v1.1.0-beta.1)")

    history = data.get("versionHistory", [])
    if not isinstance(history, list):
        errors.append("versionHistory must be an array")
        return

    seen_codes: dict[int, tuple[str, str]] = {}
    seen_names: dict[str, int] = {}
    for idx, entry in enumerate(history):
        if not isinstance(entry, dict):
            errors.append(f"versionHistory[{idx}] must be an object")
            continue
        code = entry.get("versionCode")
        vname = entry.get("versionName")
        ch = entry.get("channel")
        if not isinstance(code, int) or code < 1:
            errors.append(f"versionHistory[{idx}].versionCode must be >= 1")
            continue
        if not isinstance(vname, str) or not vname.strip():
            errors.append(f"versionHistory[{idx}].versionName must be non-empty")
            continue
        if ch not in ("stable", "beta"):
            errors.append(f"versionHistory[{idx}].channel must be 'stable' or 'beta'")
        if code in seen_codes and seen_codes[code] != (ch, vname):
            errors.append(
                f"Duplicate versionCode {code} in versionHistory: "
                f"{seen_codes[code]} vs ({ch}, {vname})"
            )
        seen_codes[code] = (str(ch), vname)
        if vname in seen_names and seen_names[vname] != code:
            errors.append(f"Version name '{vname}' mapped to multiple versionCodes: {seen_names[vname]} and {code}")
        seen_names[vname] = code


def validate_git_history(
    repo_root: Path,
    current_data: dict[str, Any],
    require_git_history: bool,
    target_channel: str | None,
    errors: list[str],
    warnings: list[str],
) -> None:
    rc, _, _ = run_git(repo_root, "rev-parse", "--is-inside-work-tree")
    if rc != 0:
        msg = "Git repository not initialized (.git missing); cannot verify historical versionCodes or release tags."
        if require_git_history:
            errors.append(msg)
        else:
            warnings.append(msg)
        return

    rc_shallow, shallow_out, _ = run_git(repo_root, "rev-parse", "--is-shallow-repository")
    if rc_shallow == 0 and shallow_out == "true":
        msg = "Shallow Git repository detected; full Git history (fetch-depth: 0) is required for version validation."
        if require_git_history:
            errors.append(msg)
        else:
            warnings.append(msg)
        return

    rc_log, log_out, _ = run_git(repo_root, "log", "--reverse", "--format=%H", "--", "version.json")
    if rc_log != 0 or not log_out:
        msg = "No Git commit history found for version.json yet."
        if require_git_history:
            errors.append(msg)
        else:
            warnings.append(msg)
        return

    commits = [line.strip() for line in log_out.splitlines() if line.strip()]
    historical_code_owner: dict[int, tuple[str, str]] = {}
    historical_name_to_code: dict[str, int] = {}
    historical_released_tags: dict[str, tuple[str, int, str]] = {}
    max_historical_code = 0

    for commit in commits:
        rc_show, file_content, _ = run_git(repo_root, "show", f"{commit}:version.json")
        if rc_show != 0 or not file_content:
            continue
        try:
            snap = parse_version_manifest(file_content, f"{commit}:version.json")
        except ValueError:
            continue

        for ch in ("stable", "beta"):
            blk = snap.get(ch)
            if not isinstance(blk, dict):
                continue
            code = blk.get("versionCode")
            vname = blk.get("versionName")
            tag = blk.get("tag")
            status = blk.get("status")
            if isinstance(code, int) and isinstance(vname, str):
                max_historical_code = max(max_historical_code, code)
                owner = (ch, vname)
                if code in historical_code_owner and historical_code_owner[code] != owner:
                    errors.append(
                        f"Historical violation at {commit[:8]}: versionCode {code} reused across {historical_code_owner[code]} and {owner}"
                    )
                historical_code_owner[code] = owner
                if vname in historical_name_to_code and historical_name_to_code[vname] != code:
                    errors.append(
                        f"Historical violation at {commit[:8]}: versionName '{vname}' changed versionCode from "
                        f"{historical_name_to_code[vname]} to {code}"
                    )
                historical_name_to_code[vname] = code
                if status == "released" and isinstance(tag, str):
                    historical_released_tags[tag] = (vname, code, ch)

        for entry in snap.get("versionHistory", []) if isinstance(snap.get("versionHistory"), list) else []:
            if not isinstance(entry, dict):
                continue
            code = entry.get("versionCode")
            vname = entry.get("versionName")
            ch = entry.get("channel")
            tag = entry.get("tag")
            status = entry.get("status")
            if isinstance(code, int) and isinstance(vname, str) and isinstance(ch, str):
                max_historical_code = max(max_historical_code, code)
                owner = (ch, vname)
                if code in historical_code_owner and historical_code_owner[code] != owner:
                    errors.append(
                        f"Historical violation in versionHistory at {commit[:8]}: versionCode {code} reused across {historical_code_owner[code]} and {owner}"
                    )
                historical_code_owner[code] = owner
                if vname in historical_name_to_code and historical_name_to_code[vname] != code:
                    errors.append(
                        f"Historical violation in versionHistory at {commit[:8]}: versionName '{vname}' changed versionCode "
                        f"from {historical_name_to_code[vname]} to {code}"
                    )
                historical_name_to_code[vname] = code
                if status == "released" and isinstance(tag, str):
                    historical_released_tags[tag] = (vname, code, ch)

    channels_to_check = [target_channel] if target_channel in ("stable", "beta") else ["stable", "beta"]
    for ch in channels_to_check:
        blk = current_data.get(ch, {})
        cur_code = blk.get("versionCode")
        cur_name = blk.get("versionName")
        if not isinstance(cur_code, int) or not isinstance(cur_name, str):
            continue

        if cur_name in historical_name_to_code and historical_name_to_code[cur_name] != cur_code:
            errors.append(
                f"Version identity violation: published/historical versionName '{cur_name}' cannot change versionCode "
                f"({historical_name_to_code[cur_name]} -> {cur_code})"
            )

        if cur_code in historical_code_owner and historical_code_owner[cur_code] != (ch, cur_name):
            errors.append(
                f"VersionCode reuse violation: versionCode {cur_code} was already assigned to {historical_code_owner[cur_code]}, "
                f"cannot assign to ({ch}, {cur_name})"
            )

        # Monotonic check: if this version is new (not already owning cur_code), its code must be >= max_historical_code
        # and if it was never seen before while max_historical_code was owned by another version, it must be strictly > max_historical_code
        if cur_code < max_historical_code:
            if cur_code not in historical_code_owner or historical_code_owner[cur_code] != (ch, cur_name):
                errors.append(
                    f"Monotonic violation on {ch}: versionCode {cur_code} is lower than maximum previously issued "
                    f"versionCode {max_historical_code}"
                )
            elif blk.get("status") != "released" and (ch, cur_name) != historical_code_owner[cur_code]:
                errors.append(
                    f"Monotonic violation on {ch}: versionCode {cur_code} < max historical {max_historical_code}"
                )

    # Check that current entries in versionHistory did not mutate identity of historical releases
    for entry in current_data.get("versionHistory", []) if isinstance(current_data.get("versionHistory"), list) else []:
        if not isinstance(entry, dict):
            continue
        cur_code = entry.get("versionCode")
        cur_name = entry.get("versionName")
        cur_ch = entry.get("channel")
        if isinstance(cur_code, int) and isinstance(cur_name, str) and isinstance(cur_ch, str):
            if cur_name in historical_name_to_code and historical_name_to_code[cur_name] != cur_code:
                errors.append(
                    f"versionHistory identity violation: '{cur_name}' changed versionCode "
                    f"from {historical_name_to_code[cur_name]} to {cur_code}"
                )
            if cur_code in historical_code_owner and historical_code_owner[cur_code] != (cur_ch, cur_name):
                errors.append(
                    f"versionHistory reuse violation: versionCode {cur_code} belonged to {historical_code_owner[cur_code]}"
                )

    # Verify all released tags exist and point to commits matching their version identity
    rc_tags, tags_out, _ = run_git(repo_root, "tag", "-l")
    existing_tags = set(tags_out.splitlines()) if rc_tags == 0 and tags_out else set()

    for entry in current_data.get("versionHistory", []) if isinstance(current_data.get("versionHistory"), list) else []:
        if isinstance(entry, dict) and entry.get("status") == "released":
            tag = str(entry.get("tag", ""))
            historical_released_tags[tag] = (
                str(entry.get("versionName", "")),
                int(entry.get("versionCode", 0)),
                str(entry.get("channel", "")),
            )

    for tag, (vname, vcode, ch) in historical_released_tags.items():
        if tag not in existing_tags:
            errors.append(f"Missing Git tag '{tag}' for released {ch} version {vname} (code {vcode})")
            continue
        rc_commit, tag_commit, _ = run_git(repo_root, "rev-list", "-n", "1", tag)
        if rc_commit != 0 or not tag_commit:
            errors.append(f"Git tag '{tag}' does not resolve to a valid commit")
            continue
        rc_ver, ver_at_tag, _ = run_git(repo_root, "show", f"{tag_commit}:version.json")
        if rc_ver != 0 or not ver_at_tag:
            errors.append(f"Commit {tag_commit[:8]} pointed to by tag '{tag}' lacks version.json")
            continue
        try:
            tag_snap = parse_version_manifest(ver_at_tag, f"{tag}:version.json")
        except ValueError as exc:
            errors.append(str(exc))
            continue
        tag_ch_block = tag_snap.get(ch, {})
        if tag_ch_block.get("versionCode") != vcode or tag_ch_block.get("versionName") != vname:
            errors.append(
                f"Tag '{tag}' points to commit {tag_commit[:8]} whose {ch} version is "
                f"{tag_ch_block.get('versionName')} ({tag_ch_block.get('versionCode')}), expected {vname} ({vcode})"
            )


def main() -> int:
    parser = argparse.ArgumentParser(description="Validate NexoDL version.json and Git release history.")
    parser.add_argument("--root", default=".", help="Repository root directory")
    parser.add_argument("--channel", choices=["stable", "beta"], default=None, help="Specific channel to validate")
    parser.add_argument("--require-git-history", action="store_true", help="Fail if .git or full Git history is unavailable")
    args = parser.parse_args()

    repo_root = Path(args.root).resolve()
    version_file = repo_root / "version.json"
    if not version_file.exists():
        print(f"ERROR: Missing {version_file}", file=sys.stderr)
        return 1

    errors: list[str] = []
    warnings: list[str] = []

    try:
        data = parse_version_manifest(version_file.read_text(encoding="utf-8"), "version.json")
    except ValueError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1

    validate_manifest_schema(data, errors)
    if not errors:
        validate_git_history(repo_root, data, args.require_git_history, args.channel, errors, warnings)

    for warn in warnings:
        print(f"WARNING: {warn}")

    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        return 1

    active_ch = args.channel or data["activeChannel"]
    ch_block = data[active_ch]
    print(
        f"OK: version.json validated (channel={active_ch}, versionName={ch_block['versionName']}, "
        f"versionCode={ch_block['versionCode']}, minSupported={data['minimumSupportedVersionCode']})"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
