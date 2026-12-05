# NexoDL Version & GitHub Workflow Lifecycle Architecture

## 1. Separation of Concerns: App Version vs Workflow Version
- **App Versioning (`version.json`)**: Single source of truth for `stable` and `beta` channels, `versionCode`, `versionName`, `minimumSupportedVersionCode`, and `versionHistory`. Gradle (`app/build.gradle.kts`) reads `version.json` directly via `JsonSlurper` with `-PversionChannel=stable|beta`.
- **Workflow Versioning (`.github/workflow-manifest.json` + `wf-v*` tags)**: Tracks CI/CD pipeline evolution independently from app releases (`patch`, `compatible`, `breaking`).

## 2. Independent Stable & Beta Channels
- `stable` publishes via `.github/workflows/release-stable.yml` on non-beta tags (`v*`, excluding `v*-beta*`), marked `Latest` (`make_latest: true`), and updates `CHANGELOG.md`.
- `beta` publishes via `.github/workflows/release-beta.yml` on `v*-beta*` tags, marked `prerelease: true` and `make_latest: false`, and updates `CHANGELOG-BETA.md` without touching Stable Latest.
- `versionCode` is strictly monotonic across all channels and commits. Reusing or lowering a previously issued `versionCode`, or mutating the `versionCode` of a published `versionName`, blocks builds.
- Past `versionHistory` changelog notes can be corrected without bumping `versionCode` as long as `(channel, versionName, versionCode, tag)` identity stays intact.

## 3. GitHub Secrets & Node.js 24 Compatibility
- `.github/actions/setup-android-signing` consumes your 4 repository secrets:
  - `RELEASE_KEYSTORE_BASE64`
  - `RELEASE_STORE_PASSWORD`
  - `RELEASE_KEY_PASSWORD`
  - `RELEASE_KEY_ALIAS` (defaults to `upload`)
- All workflows set `FORCE_JAVASCRIPT_ACTIONS_TO_NODE24: "true"` and custom actions use `using: "composite"` (Bash/Python) to avoid legacy Node.js 20 JavaScript Action failures after 2026-09-23.

## 4. Workflow Inspection, Diff & Independent Rollback
- Status: `python3 scripts/ci/workflow_lifecycle.py status`
- Compare two commits: `python3 scripts/ci/workflow_lifecycle.py diff --from <shaA> --to <shaB>`
- Classify breaking diffs: `python3 scripts/ci/validate_workflows.py --diff-base <sha>`
- Roll back CI/CD workflows ONLY without altering `app/`, `version.json`, or existing release tags:
  - Dry run: `python3 scripts/ci/workflow_lifecycle.py rollback --to <commit>`
  - Apply: `python3 scripts/ci/workflow_lifecycle.py rollback --to <commit> --apply`

## 5. Building Locally (AndroidIDE / Code On The Go)
- Build commands in AndroidIDE / Code On The Go automatically validate `version.json` via the `validateVersion` Gradle task.
- To build Beta locally: pass `-PversionChannel=beta`.
- To enforce full Git history validation locally: pass `-PrequireGitHistory=true`.
