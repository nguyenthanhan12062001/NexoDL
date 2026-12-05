#!/usr/bin/env python3
"""Generates separated Stable (CHANGELOG.md) and Beta (CHANGELOG-BETA.md) release histories from version.json and Git commits."""

from __future__ import annotations

import argparse
import json
import subprocess
import sys
from pathlib import Path
from typing import Any


def run_git(repo_root: Path, *args: str) -> tuple[int, str]:
    proc = subprocess.run(
        ["git", *args],
        cwd=str(repo_root),
        capture_output=True,
        text=True,
        check=False,
    )
    return proc.returncode, proc.stdout.strip()


def git_commits_for_tag(repo_root: Path, tag: str, prev_tag: str | None) -> list[str]:
    rc_git, _ = run_git(repo_root, "rev-parse", "--is-inside-work-tree")
    if rc_git != 0:
        return []
    rc_tag, _ = run_git(repo_root, "rev-parse", "-q", "--verify", f"refs/tags/{tag}")
    rev_range = f"{prev_tag}..{tag}" if (rc_tag == 0 and prev_tag) else (tag if rc_tag == 0 else "")
    if not rev_range:
        return []
    rc_log, out = run_git(repo_root, "log", "--no-merges", "--format=%h %s", rev_range)
    if rc_log != 0 or not out:
        return []
    return [line.strip() for line in out.splitlines() if line.strip()]


def render_channel_changelog(repo_root: Path, entries: list[dict[str, Any]], channel: str) -> str:
    title = "# NexoDL Changelog (Stable)" if channel == "stable" else "# NexoDL Changelog (Beta)"
    subtitle = (
        "Official production releases. Beta releases are tracked separately in `CHANGELOG-BETA.md`."
        if channel == "stable"
        else "Experimental Beta builds. Beta versions do not replace Stable Latest."
    )
    lines = [title, "", subtitle, ""]

    filtered = [e for e in entries if e.get("channel") == channel]
    filtered.sort(key=lambda e: int(e.get("versionCode", 0)), reverse=True)

    if not filtered:
        lines.append("_No entries recorded for this channel yet._")
        lines.append("")
        return "\n".join(lines)

    for idx, entry in enumerate(filtered):
        vname = entry.get("versionName", "")
        vcode = entry.get("versionCode", 0)
        tag = entry.get("tag", "")
        date = entry.get("releaseDate", "Unreleased")
        status = entry.get("status", "draft")
        prev_tag = filtered[idx + 1].get("tag") if idx + 1 < len(filtered) else None

        lines.append(f"## [{vname}] (versionCode {vcode}) - {date}")
        lines.append(f"- **Channel:** `{channel}` | **Tag:** `{tag}` | **Status:** `{status}`")
        notes = entry.get("releaseNotes", [])
        if isinstance(notes, str) and notes.strip():
            lines.append(f"- {notes.strip()}")
        elif isinstance(notes, list):
            for note in notes:
                if str(note).strip():
                    lines.append(f"- {str(note).strip()}")

        commits = git_commits_for_tag(repo_root, str(tag), str(prev_tag) if prev_tag else None)
        if commits:
            lines.append("- **Git commits:**")
            for c in commits:
                lines.append(f"  - `{c}`")
        lines.append("")

    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate separated Stable and Beta changelogs.")
    parser.add_argument("--root", default=".", help="Repository root directory")
    args = parser.parse_args()

    repo_root = Path(args.root).resolve()
    version_file = repo_root / "version.json"
    if not version_file.exists():
        print(f"ERROR: Missing {version_file}", file=sys.stderr)
        return 1

    data = json.loads(version_file.read_text(encoding="utf-8"))
    history = data.get("versionHistory", [])

    stable_md = render_channel_changelog(repo_root, history, "stable")
    beta_md = render_channel_changelog(repo_root, history, "beta")

    (repo_root / "CHANGELOG.md").write_text(stable_md, encoding="utf-8")
    (repo_root / "CHANGELOG-BETA.md").write_text(beta_md, encoding="utf-8")
    print("Generated CHANGELOG.md (Stable) and CHANGELOG-BETA.md (Beta)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
