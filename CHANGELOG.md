# NexoDL Changelog (Stable)

Official production releases. Beta releases are tracked separately in `CHANGELOG-BETA.md`.

## [1.0.3] (versionCode 5) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.3` | **Status:** `draft`
- Generalized multi-platform Extractor & WebView capture pipeline
- Added Douyin (`douyin.com`, `v.douyin.com`, `iesdouyin.com`) video, photo note & profile support
- Added HTTP Range resume via temporary `.part` cache before committing to MediaStore
- Real-time in-memory `StateFlow` download progress with throttled 2s Room DB persistence
- Automatic cleanup of temporary cache files & pending MediaStore entries on failure, deletion, or clear actions

## [1.0.2] (versionCode 4) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.2` | **Status:** `draft`
- Smart duplicate download prevention and auto-skip toggle
- Theme mode override (System / Light / Dark)
- Export media list from library via share sheet

## [1.0.1] (versionCode 3) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.1` | **Status:** `draft`
- Added download task sorting options (Default, Title A-Z, Largest Size, Highest Progress, Fastest Speed)
- Enhanced Downloads tab usability and queue management

## [1.0.0] (versionCode 1) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.0` | **Status:** `draft`
- Batch TikTok profile & single-link downloader without watermark
- 4-tab workspace: Scan, Downloads, Library, Channels
- Smart auto-retry with network recovery and hidden Captcha WebView popup
- Built-in media library, video player, album organizer, and storage manager
- Bilingual (English/Vietnamese) UI with first-launch Onboarding & Feature Discovery
