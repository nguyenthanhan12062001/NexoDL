# NexoDL Changelog (Stable)

Official production releases. Beta releases are tracked separately in `CHANGELOG-BETA.md`.

## [1.0.17] (versionCode 19) - 2026-12-07
- **Channel:** `stable` | **Tag:** `v1.0.17` | **Status:** `draft`
- Switched built-in Media3 player surface to TextureView inside VerticalPager, relaxed DefaultTrackSelector and SDR 720p/1080p codec checks, and added automatic + manual HW/SW decoder fallback to eliminate black-screen playback
- Upgraded download quality selection from static presets to video-driven dynamic quality discovery, background batch stream probing, H.264 playable preference toggle, and accurate quality preservation across URL refreshes
- Added swipe-to-dismiss and auto-hide behavior on error banners plus live queue countdown badge on the Scan download button

## [1.0.16] (versionCode 18) - 2026-12-07
- **Channel:** `stable` | **Tag:** `v1.0.16` | **Status:** `draft`
- Switched Douyin profile and video scanning to Mobile Web share endpoints (m.douyin.com / iesdouyin.com) with SSR RENDER_DATA / _ROUTER_DATA extraction and mobile API pagination
- Added automatic Douyin guest cookie initialization (ttwid, msToken, odin_tt) with pure-Kotlin SM3/RC4 a_bogus query signing for direct guest API access
- Added automatic Douyin ID/username-to-sec_uid resolution via cached lookup, signed search API, web search decoding, and attached headless search WebView with login-aware mobile/desktop routing
- Enforced iPhone Safari Mobile User-Agent (with navigator.platform and userAgentData alignment), disabled wide viewport/overview mode, and blocked redirects back to www.douyin.com in guest WebView
- Upgraded WebView Auto Scroll to scroll nested mobile overflow containers, dispatch scroll events, and fall back to native WebView scrolling

## [1.0.15] (versionCode 17) - 2026-12-06
- **Channel:** `stable` | **Tag:** `v1.0.15` | **Status:** `draft`
- Added interactive Accordion (Expandable/Collapsible Sections) to each settings group on the Settings screen
- Groups open/close independently with smooth expand/collapse animations and rotating chevron indicators
- All groups default to collapsed on first entry, keeping the interface clean and organized

## [1.0.14] (versionCode 16) - 2026-12-06
- **Channel:** `stable` | **Tag:** `v1.0.14` | **Status:** `draft`
- Complete Editorial Swiss Monochrome UI redesign with Obsidian Graphite / Archival Paper themes, Signal Orange accents, hairline dividers, and Space Grotesk + Inter + tabular JetBrains Mono typography
- Restructured navigation into a 3-tab floating capsule dock (Scan, Library, Settings), relocating Saved Channels inside Settings and placing a live-badged Download queue button in the Scan top bar
- Unified Scan command input box with inline platform and 30/All selectors, compact 9:16 editorial grid, high-density Downloads ledger rows with 2dp progress bars, and 3-column architectural Library grid

## [1.0.13] (versionCode 15) - 2026-12-06
- **Channel:** `stable` | **Tag:** `v1.0.13` | **Status:** `draft`
- Upgraded in-app video player to Jetpack Media3 ExoPlayer with automatic decoder fallback and unsupported capability detection for high-profile 4K 60fps HDR streams
- Added pre-flight MediaExtractor and orientation-safe MediaCodec profile/level/frame-rate checks displaying stream specs and one-tap external player fallback
- Added direct video playback from completed tasks on the Downloads tab and sorting options (Newest, Largest, Longest) on the Library tab
- Optimized background Captcha WebView renderer priority to prevent background renderer crashes

## [1.0.12] (versionCode 14) - 2026-12-06
- **Channel:** `stable` | **Tag:** `v1.0.12` | **Status:** `draft`
- Optimized video quality classification, preset selection, and download quality picker UX
- Added device MediaCodec capability checks, direct MP4 filtering, Range-resume metadata validation, and MP4 video-track verification for 4K downloads
- Switched in-app video player to hardware SurfaceView with decode watchdog and external player fallback
- Validated video tracks and decoder support before thumbnail extraction to prevent MediaMetadataRetriever errors

## [1.0.11] (versionCode 13) - 2026-12-06
- **Channel:** `stable` | **Tag:** `v1.0.11` | **Status:** `draft`
- Added Rust core library and JNI bridge architecture with GitHub Actions automated .so compilation workflow

## [1.0.10] (versionCode 12) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.10` | **Status:** `draft`
- Integrated high-performance Rust core library via JNI bridge for efficient string and regex processing
- Added GitHub Actions workflow to automatically cross-compile native .so libraries for Android ABIs and sync them back to repository

## [1.0.9] (versionCode 11) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.9` | **Status:** `draft`
- Added unknown app install permission (REQUEST_INSTALL_PACKAGES) for seamless in-app updates
- Implemented automatic APK installation upon download completion so users only need to press Install

## [1.0.8] (versionCode 10) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.8` | **Status:** `draft`
- Optimized vertical swipe distance threshold (snapPositionalThreshold = 0.15f) for effortless video and photo slide navigation
- Re-architected and redesigned component layouts across all workspace screens for optimal information hierarchy and visual balance

## [1.0.7] (versionCode 9) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.7` | **Status:** `draft`
- Complete UI redesign to Luxury Obsidian Dark aesthetic with glassmorphic cards, refined border glow, and rich typography hierarchy
- Polished screen headers, empty states, and badges across Scanner, Downloads, Library, Channels, and Settings
- Enhanced micro-interactions and visual depth across all 4 workspace tabs

## [1.0.6] (versionCode 8) - 2026-12-05
- **Channel:** `stable` | **Tag:** `v1.0.6` | **Status:** `draft`
- Added custom download save folder selection and reset using Android Storage Access Framework (zero-permission OpenDocumentTree)
- Added Scanner clear input button, IME Search action, quick selection clear chip, and subtle haptic feedback
- Improved Downloads screen density with scrollable summary/filter headers, density-aware drag reorder threshold, and delete action on paused/queued tasks
- Added Video Player auto-hide controls, double-tap -10s/+10s seek indicator, press-and-hold 2x playback speed, and instant playlist cleanup on delete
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
