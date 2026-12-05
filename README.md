# NexoDL 🚀📱

**NexoDL** is a high-performance, feature-rich Android media downloader and manager designed for modern multi-platform content (TikTok, Douyin, and extensible extractors) built with **Kotlin**, **Jetpack Compose**, and **Material Design 3 (Luxury Obsidian Dark aesthetic)**.

---

## ✨ Key Features

1. **Multi-Platform Content Extraction**
   - Direct batch profile & single-link downloading without watermarks.
   - Built-in support for **TikTok** and **Douyin** (videos, photo notes, profiles, and sec_uid links).
   - Smart platform auto-detection and custom selector chips.

2. **Luxury Obsidian Dark UI & Responsive Design**
   - Immersive pitch-black backgrounds (`#070709`) paired with glassmorphic cards and subtle border glows.
   - Fluid 4-tab workspace: **Scanner**, **Downloads**, **Library**, and **Channels**.
   - Ergonomic video player with responsive vertical swiping (`0.15f` threshold), auto-hide controls, double-tap `-10s`/`+10s` seeking, and press-and-hold `2x` speed.

3. **Advanced Download & Storage Management**
   - Custom download folder picker via Android Storage Access Framework (`OpenDocumentTree`) with reset to default and safe fallbacks.
   - HTTP Range resume support, background queue handling, sorting options, and duplicate prevention.
   - **Automatic APK Installation**: Automatically prompts package installation upon download completion for seamless updates.

4. **In-App Updates & GitHub Integration**
   - Integrated GitHub release checker supporting REST API with resilient Web/Atom and `expanded_assets` fallback.
   - Bilingual support (English & Vietnamese) with first-launch onboarding & feature discovery.

---

## 🛠️ Architecture & Tech Stack

- **UI Framework:** Jetpack Compose & Material 3
- **Architecture:** MVVM (Model-View-ViewModel) with Kotlin Coroutines & Flow
- **Local Persistence:** Room Database & DataStore Preferences
- **Networking & Parsing:** OkHttp, Retrofit/Ktor, Regex extraction
- **Testing:** JUnit & Robolectric for local JVM unit/integration testing

---

## 📂 Project Structure

```
app/src/main/java/com/example/
├── data/          # Room database, repositories, DataStore preferences
├── extractor/     # Multi-platform extractors (TikTok, Douyin)
├── ui/            # Jetpack Compose screens, ViewModels, and Luxury Dark Theme
├── update/        # GitHub update checker and APK installer receiver
└── MainActivity.kt
```

---

## 🚀 Getting Started & Building

1. Clone or open the project in Android Studio (Kotlin DSL `.gradle.kts` configuration).
2. Ensure `ANDROID_SDK_ROOT` is configured in your environment.
3. Build and run via Gradle:
   ```bash
   gradle assembleDebug
   ```
4. Run local test suite:
   ```bash
   gradle :app:testDebugUnitTest
   ```

---

## 📄 License & Versioning

- **Current Version:** v1.0.9 (Version Code 11)
- **License:** MIT License
