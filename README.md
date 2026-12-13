<div align="center">

<img src="docs/icon.png" alt="Expressive Files" width="96" height="96">

# Expressive Files

A fast Material 3 Expressive file manager for Android with a built-in archive engine, multi-part ZIP extraction, and a physics-driven Jetpack Compose UI.

<p>
  <a href="https://github.com/llvl11/Expressive-Files/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/llvl11/Expressive-Files?label=Release&color=4285F4"></a>
  <img alt="Android 15+" src="https://img.shields.io/badge/Android-15%2B%20(API%2035)-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin 2.5" src="https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Jetpack Compose Material 3" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-073042?logo=jetpackcompose&logoColor=4285F4">
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/License-MIT-blue"></a>
</p>

<p>
  <a href="https://github.com/llvl11/Expressive-Files/releases/latest"><strong>Download Latest APK</strong></a>
  &nbsp;&middot;&nbsp;
  <a href="#features">Features</a>
  &nbsp;&middot;&nbsp;
  <a href="#archive-engine">Archive Engine</a>
  &nbsp;&middot;&nbsp;
  <a href="#building">Build &amp; Test</a>
  &nbsp;&middot;&nbsp;
  <a href="#permissions">Permissions</a>
</p>

</div>

---

<div align="center">

| File Browser | Storage Analysis | Appearance & Settings |
| :---: | :---: | :---: |
| <img src="docs/screenshots/home.png" alt="File browser" width="240"> | <img src="docs/screenshots/storage.png?v=2" alt="Storage analysis" width="240"> | <img src="docs/screenshots/settings.png" alt="Settings" width="240"> |

</div>

## Features

### File Management
- **Three view modes** — switch seamlessly between List, Grid, and Expressive Cards with image, video-frame, and APK icon thumbnails.
- **Complete file operations** — create, rename, copy, move, delete, open in external apps, and share via the system sheet.
- **Fast filtering & search** — instant category chips (Images, Video, Audio, Documents, Code, APKs, Archives), recursive search with result capping, and flexible sorting by name, date, or size.
- **Storage analysis** — visual storage overview hero card with per-category breakdown and dedicated drill-down views.

### Expressive Material 3 UI
- **Seven curated palettes** — Dynamic (Material You wallpaper theming), Vibrant Palette, Neon Violet, Cyber Teal, Sunset Coral, Emerald Mint, and Citrus Gold.
- **Theme flexibility** — System, Light, and Dark modes plus an optional **Pitch Black** OLED mode.
- **Tactile motion & chrome** — elastic scroll-following overlays, spring-driven press feedback, hand-drawn cookie shapes, real-time frosted glass via Haze, and Google Sans Flex typography.
- **In-app language switcher** — instant switching between **English** and **Русский** without restart; all locales ship inside the base APK.

### Hardened Reliability
- **Non-destructive extraction** — re-extracting never overwrites existing files; kept items are counted and reported while missing entries are extracted cleanly.
- **Path & symlink safety** — ZipSlip/path-traversal confinement, symlink-safe recursive deletion (never follows directory symlinks outside the target), cycle-safe recursive directory scanning, and automatic file-vs-directory collision disambiguation when creating archives.
- **Selection & batch integrity** — nested-selection pruning prevents duplicating or stranding children during copy, move, delete, or compression; atomic batch validation prevents half-completed moves.

## Archive Engine

All archive inspection, extraction, and creation run locally on-device via Apache Commons Compress, XZ for Java, and junrar — with live progress reporting and cancellable background notifications.

| Format | Create | Extract | Inspect | Notes |
| :--- | :---: | :---: | :---: | :--- |
| **ZIP** (`.zip`, `.jar`, `.cbz`) | Yes | Yes | Yes | Encrypted entries reported cleanly |
| **Multi-part ZIP** (`.z01`–`.zNN` + `.zip`, `.zip.001`–`.zip.NNN`) | — | Yes | Yes | Open from any part; reports exact missing volume |
| **7Z** (`.7z`, `.cb7`) | Yes | Yes | Yes | Full create, extract, and browse |
| **TAR / TAR.GZ** (`.tar`, `.tar.gz`, `.tgz`) | Yes | Yes | Yes | POSIX long-filename support |
| **TAR.BZ2 / TAR.XZ** (`.tar.bz2`, `.tbz2`, `.tar.xz`, `.txz`) | — | Yes | Yes | Streaming decompression |
| **RAR** (`.rar`, `.cbr`) | — | Yes | Yes | Direct inspection and extraction |

## Architecture & Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin 2.5 |
| **UI** | Jetpack Compose, Material 3 (BOM `2026.12.00`), Navigation Compose |
| **Architecture** | MVVM (`FileViewModel` + `StateFlow`, manual DI) |
| **Visuals & Media** | [Haze 2.2](https://github.com/chrisbanes/haze) (real-time blur), Coil + `coil-video` |
| **Archives** | Apache Commons Compress, Tukaani XZ, junrar |
| **Testing** | JUnit 4, Robolectric, Compose UI Test (`19` test classes, `108` JVM tests) |

```text
app/src/main/java/com/baiel/expressivefiles/
├── MainActivity.kt            # Single-activity Compose host, navigation, archive progress dialog
├── archive/ArchiveEngine.kt   # Multi-format & multi-part ZIP inspection, extraction, creation
├── data/                      # FileManagerRepository & SettingsRepository
├── model/Models.kt            # FileItem, ArchiveType, AppSettings, RenameValidation
├── ui/
│   ├── components/            # Dialogs, Sheets, FileCard, ExpressiveUi, NavigationWidgets
│   ├── screens/               # HomeScreen (+ home/DirectoryPage), StorageScreens, SettingsScreen
│   └── theme/Theme.kt         # 7 palettes, Pitch Black, cookie shapes, Google Sans Flex type scale
├── util/CoilUtils.kt          # Shared ImageLoader, video frames, downscaled APK icon fetcher
└── viewmodel/FileViewModel.kt # Directory navigation, selection, clipboard, archive orchestration
```

## Building

### Requirements
- **Android Studio** (latest stable) with **Android SDK 37.1**
- Target device or emulator running **Android 15 (API 35)+**
- The Gradle daemon JDK is pinned and auto-provisioned via `gradle/gradle-daemon-jvm.properties`

### Commands

```bash
# Build debug APK
./gradlew :app:assembleDebug

# Run full JVM + Robolectric test suite (no device required)
./gradlew :app:testDebugUnitTest

# Run Android Lint
./gradlew :app:lintDebug
```

### Signed Release Builds

Release builds enable R8 minification and resource shrinking. Provide signing credentials via environment variables (falling back to the debug key locally if unset):

```bash
KEYSTORE_PATH=/path/to/keystore \
STORE_PASSWORD=... \
KEY_PASSWORD=... \
./gradlew :app:assembleRelease :app:bundleRelease
```

## Permissions

| Permission | Purpose |
| :--- | :--- |
| `MANAGE_EXTERNAL_STORAGE` | Core file-manager access to browse, organize, and archive files across shared storage (granted via system settings on first launch). |
| `REQUEST_INSTALL_PACKAGES` | Hands tapped `.apk` files to the Android system package installer. |
| `POST_NOTIFICATIONS` | Displays live cancellable progress notifications when archive tasks are minimized to the background. |

## License

Licensed under the [MIT License](LICENSE). Bundled typography uses **Google Sans Flex** under the [SIL Open Font License](app/src/main/assets/licenses/GoogleSansFlex-OFL.txt).
