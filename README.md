<div align="center">

<img src="assets/app-icon.svg" width="120" height="120" alt="Aperire Icon" />

# Aperire

**A local-first EPUB & TXT reader for Android built with Jetpack Compose and Material 3 Expressive, powered by a dual-mode TypeScript reading stage.**

[![Android](https://img.shields.io/badge/Android-12%2B%20(API%2031--36)-3DDC84.svg)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.3.20-7F52FF.svg)](https://kotlinlang.org/)
[![Material 3](https://img.shields.io/badge/Material%203-Expressive-6750A4.svg)](https://m3.material.io/)
[![Gradle](https://img.shields.io/badge/Gradle-9.6.0-02303A.svg)](https://gradle.org/)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

[Overview](#overview) · [Features](#features) · [Requirements](#requirements) · [Build & Run](#build--run) · [Architecture](#architecture) · [License](#license)

</div>

## Overview

**Aperire** is an offline-first Android e-book reader designed around clean typography, tactile motion, and deterministic rendering. Imported `EPUB` and `TXT` books are copied into app-private sandbox storage so external SAF permissions never expire, parsed in the data layer into pre-structured chapter HTML with extracted covers and hierarchical TOCs, and rasterized inside a virtual-domain WebView running a lightweight TypeScript reading stage—while native Jetpack Compose orchestrates the chrome, transitions, library, and persistence.

## Features

- **Dual-Mode Web Reading Stage**: Smooth chapter rendering backed by a dedicated TypeScript engine (`web-reader`) with zero runtime DOM reshuffling.
  - **Paged & Vertical Scroll Modes**: Switch between horizontal multi-column pagination and continuous vertical scrolling with damped pull-to-switch chapter transitions and two-tier in-memory chapter caching.
  - **In-Book Navigation & Study Tools**: Hierarchical TOC tree, illustration browsing, full-text search, bookmarks, text selection with highlights/annotations, and monotonic epoch-guarded progress persistence.
- **Material 3 Expressive UI & Custom Styling**: Built with Compose BOM `2026.02.01` and Material 3 `1.5.0-alpha23` Expressive tokens.
  - **Adaptive Surfaces & Motion**: Edge-to-edge system bar handling, floating navigation dock, segmented settings lists, dynamic color extraction (`material-kolor`), and spring-driven transitions.
  - **Curated Palettes & Typography**: Five built-in reading themes (*Paper*, *Wheat*, *Grass*, *Deep Sea*, and *Sunset*) with paired light/dark palettes, custom theme creation, custom font import, and a built-in Sora-powered custom CSS editor.
- **Library, History & Statistics**: Organize local collections with custom categories, flexible grid/list view options, smart charset detection (`UTF-8`, `GBK`, `UTF-16`, etc.) and regex chapter splitting for TXT, reading history timeline, and reading statistics.
- **Storage Management, Backup & Cloud Sync**: Inspect per-book storage breakdown, enable automatic local backups, and optionally sync reading data via Google Drive or WebDAV.
- **Multilingual Interface**: Available in English, Simplified Chinese (`zh-rCN`), and Japanese (`ja`).

## Requirements

| Dependency | Version / Requirement | Scope |
| :--- | :--- | :--- |
| **Android Device / Emulator** | Android 12+ (`minSdk 31`, `targetSdk 36`, `compileSdk 37`) | Runtime |
| **JDK** | Java 21 (Gradle toolchain compatible) | Build |
| **Android Studio** | Meerkat / Narwhal or newer recommended | IDE |
| **Bun** | `>= 1.x` | Rebuilding `web-reader` |
| **just** *(optional)* | Any recent version | Task runner (`Justfile`) |

## Build & Run

### Build from Source

```bash
git clone https://github.com/sayakaho/Aperire.git
cd Aperire
```

1. Ensure `local.properties` points to your Android SDK (`sdk.dir=...`).
2. *(Optional)* If you modify `web-reader/src/`, install dependencies and bundle the WebView bridge asset:
   ```bash
   cd web-reader && bun install && cd ..
   just build-web
   ```
3. Build and install the debug APK onto a connected device or emulator:
   ```bash
   ./gradlew installDebug
   ```

### Development Commands

Project tasks are managed via [`Justfile`](Justfile) (all Gradle commands work directly via `./gradlew` as well):

| Purpose | `just` Recipe | Underlying Command |
| :--- | :--- | :--- |
| **Fast Kotlin typecheck** | `just check` | `./gradlew compileDebugKotlin` |
| **Web Reader typecheck** | `just check-web` | `bun run --cwd web-reader typecheck` |
| **Bundle Web Reader JS** | `just build-web` | `bun run --cwd web-reader typecheck && bun build ...` |
| **Run Web Reader tests** | `just test-web` | `bun test --cwd web-reader` |
| **Run all Kotlin unit tests** | `just test` | `./gradlew testDebugUnitTest` |
| **Run targeted test** | `just test-class <Name>` | `./gradlew testDebugUnitTest --tests "*<Name>*"` |
| **Build Debug APK** | `just build` | `just build-web && ./gradlew assembleDebug` |
| **Install & run on device** | `just run` | `just build-web && ./gradlew installDebug && adb shell am start ...` |

## Architecture

Aperire enforces strict unidirectional boundaries across three Kotlin layers paired with an isolated TypeScript reading canvas:

```text
app/ (Single-Module Layered Architecture)
   │
   ├──► ui/ — Jetpack Compose Presentation & Chrome
   │       ├── Material 3 Expressive screens, floating dock & segmented lists
   │       ├── Type-safe Navigation Compose routes & ViewModels (StateFlow)
   │       └── ReaderWebViewCanvas, native cover transition & gesture wiring
   │
   ├──► domain/ — 100% Pure Kotlin Domain Core
   │       ├── Book, Chapter, Bookmark, Annotation & storage exceptions
   │       ├── ReadingSettings, SeekMath, GestureMath & BridgeProtocol
   │       └── Bookshelf categories, ReadingStatistics & system preferences
   │
   └──► data/ — Single Source of Truth (SSOT)
           ├── Room 2.6.1 (KSP) + DataStore Preferences
           ├── App-private sandbox storage & local auto-backup
           ├── TXT (CharsetSniffer) & EPUB (EpubChapterPipeline) parsers
           └── Google Drive & WebDAV remote sync gateways

web-reader/ — TypeScript Reading Stage (Bundled via Bun)
   └──► app/src/main/assets/reader/reader-bridge.js
           ├── Two-tier ChapterCache & single-chapter stage lifecycle
           ├── Paged multi-column & continuous vertical scroll layouts
           └── Touch gestures, damped overscroll & selection bridge
```

<details>
<summary>Repository Structure</summary>

```text
Aperire/
├── app/
│   ├── src/main/java/com/dollchestra/aperire/
│   │   ├── data/                   # Room DB, DataStore, parsers, repositories, remote sync, storage
│   │   ├── domain/                 # Pure Kotlin models, reader math/protocol, library & stats
│   │   ├── ui/                     # Compose screens, designsystem (kit/theme/icons), navigation, reader
│   │   ├── AperireApplication.kt
│   │   └── MainActivity.kt
│   ├── src/main/assets/reader/     # Bundled Web Reader script output (reader-bridge.js)
│   ├── src/main/res/               # Multilingual strings (en / zh-rCN / ja) & drawables
│   ├── src/test/                   # JUnit / Robolectric unit tests mirroring package structure
│   └── build.gradle.kts
├── web-reader/
│   ├── src/                        # Stage orchestrator, layouts, cache, gestures, selection, bridge & tests
│   └── package.json
├── gradle/libs.versions.toml       # Centralized dependency catalog (Compose BOM, M3E, Room, etc.)
├── Justfile                        # Developer task recipes
├── AGENTS.md                       # AI coding agent architectural rules & verification policy
└── LICENSE
```

</details>

### Documentation

Comprehensive architectural documentation, technical specifications, and contributor guides are cataloged in the [Documentation Portal](docs/README.md):

- **Architecture**: [System Overview](docs/architecture/overview.md) · [Directory Structure](docs/architecture/directory-structure.md) · [Web Reader Engine](docs/architecture/web-reader-engine.md) · [TXT Pipeline](docs/architecture/txt-pipeline.md) · [Data Persistence](docs/architecture/data-persistence.md) · [Cloud Sync](docs/architecture/cloud-sync.md)

See [`CONTRIBUTING.md`](CONTRIBUTING.md) for contribution guidelines and [`AGENTS.md`](AGENTS.md) for coding agent rules and invariants.

## License

Released under the [Apache License 2.0](LICENSE).
