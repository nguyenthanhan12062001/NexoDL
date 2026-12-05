# NexoDL Changelog (Stable)

Official production releases. Beta releases are tracked separately in `CHANGELOG-BETA.md`.

## [1.0.10] (versionCode 12) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.10` | **Status:** `draft`
- Integrated high-performance Rust core library via JNI bridge for efficient string and regex processing
- Added GitHub Actions workflow to automatically cross-compile native `.so` libraries for Android ABIs and sync them back to repository

## [1.0.9] (versionCode 11) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.9` | **Status:** `draft`
- Added unknown app install permission (`REQUEST_INSTALL_PACKAGES`) for seamless in-app updates
- Implemented automatic APK installation upon download completion (`DownloadManager.ACTION_DOWNLOAD_COMPLETE`) so users only need to press Install

## [1.0.8] (versionCode 10) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.8` | **Status:** `draft`
- Optimized vertical swipe distance threshold (`snapPositionalThreshold = 0.15f`) in video player for effortless gesture navigation
- Comprehensive component layout re-architecture across all workspace tabs for peak visual balance and ergonomics

## [1.0.7] (versionCode 9) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.7` | **Status:** `draft`
- Complete UI redesign to **Luxury Obsidian Dark** aesthetic with glassmorphic cards, refined border glow, and rich typography hierarchy
- Polished screen headers, empty states, and status badges across Scanner, Downloads, Library, Channels, and Settings
- Enhanced micro-interactions and visual depth across all 4 workspace tabs

## [1.0.6] (versionCode 8) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.6` | **Status:** `draft`
- Added custom download save folder selection and reset using Android Storage Access Framework (zero-permission `OpenDocumentTree`)
- Added Scanner clear input button, keyboard `Search` action, quick clear-selection chip, and subtle haptic feedback
- Improved Downloads screen density with scrollable summary/filter headers, density-aware drag reorder threshold, and delete action on paused/queued tasks
- Added Video Player auto-hide controls, double-tap `-10s`/`+10s` seek indicator, press-and-hold `2x` playback speed, and instant playlist cleanup on delete
- Moved About & Updates into a dedicated top-bar modal sheet on Channels and organized Settings into clean grouped section cards

## [1.0.5] (versionCode 7) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.5` | **Status:** `draft`
- Added GitHub Web/Atom and expanded_assets fallback when REST API hits rate limits (HTTP 403/429)
- Displayed inline update check results (up-to-date / error / available) directly inside Settings and About cards
- Recorded update check timestamp only on success and tightened launch auto-check cooldown
- Improved APK download launch reliability across Android versions with clear outcome feedback

## [1.0.4] (versionCode 6) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.4` | **Status:** `draft`
- Added explicit TikTok / Douyin platform selector chips in Scan with platform-specific input hints
- Auto-detect and switch platform when pasting TikTok, Douyin, or MS4w... sec_uid links
- Routed bare Douyin IDs/handles to Douyin user search WebView while preserving direct sec_uid profile loading
- Added TikTok & Douyin platform badges on scanned profiles, download queue items, and saved channels

## [1.0.3] (versionCode 5) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.3` | **Status:** `draft`
- Generalized multi-platform Extractor & WebView capture pipeline
- Added Douyin (douyin.com, v.douyin.com, iesdouyin.com) video, photo note & profile support
- Added HTTP Range resume via temporary cache before MediaStore commit
- Throttled Room progress persistence paired with real-time StateFlow UI updates
- Automatic cleanup of partial cache and pending MediaStore entries on failure, cancel, or deletion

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
