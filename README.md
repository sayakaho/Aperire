# Aperire

Aperire is a local novel reader for Android built with Jetpack Compose and Kotlin, designed according to the Material 3 Expressive (MD3E) design specifications.

---

## Features

- **Material 3 Expressive UI**: Floating navigation dock with companion action FAB, large-radius pill shapes, and edge-to-edge system bar handling.
- **Dual-Mode Reading Engine**: Native Compose text pagination engine supporting both horizontal paging and vertical continuous scrolling, with character offset preservation across font size and line height changes.
- **Reading Palettes**: Five curated color presets designed for reading comfort (Aurora, Parchment, Bamboo, DeepSea, and Onyx).
- **Fast Local Parsing**: Automatic encoding detection (UTF-8, GBK, UTF-16) and regex-based streaming chapter segmentation for local TXT files.
- **Unified Rich Text Model**: Block-based domain representation (`ReaderBlock`) bridging plain text and structured rich text.
- **Multi-language Support**: English (default fallback), Simplified Chinese, and Japanese.

---

## Tech Stack

- **Language**: Kotlin 2.2.10
- **UI Toolkit**: Jetpack Compose (BOM 2026.02.01, Material 3 1.5.0-alpha23 Expressive)
- **Architecture**: Single-module layered architecture (Domain, Data, Presentation)
- **Database**: Room 2.6.1 (KSP Kotlin codegen)
- **Preferences**: DataStore Preferences 1.1.3
- **Navigation**: Navigation Compose 2.8.8 (Type-Safe Routes via `kotlinx.serialization`)
- **Compatibility**: Compile SDK 37, Target SDK 36, Min SDK 31 (Android 12+)

---

## Project Structure

```
app/src/main/java/com/dollchestra/aperire/
├── MainActivity.kt                  # Entry point with edge-to-edge setup
├── domain/                          # Business models and pagination logic
│   ├── model/                       # ReaderBlock, ReaderPage, ReadingSettings, Book, Chapter
│   └── paginator/                   # TextPaginator engine
├── data/                            # Persistence and file parsing
│   ├── db/                          # Room Database, DAOs, and Entities
│   ├── datastore/                   # ReadingSettingsStore preferences
│   ├── parser/                      # TxtParser (charset detection, regex chapter split)
│   └── repository/                  # BookRepository
├── ui/                              # Compose UI layer
│   ├── MainScreen.kt                # Root App Shell and floating navigation bar
│   ├── navigation/                  # NavGraph and type-safe Routes (Routes.kt, NavGraph.kt)
│   ├── library/                     # Bookshelf, History, and BookDetail screens, viewmodels, and sheets
│   ├── reader/                      # Dual-track reader canvas (TXT/EPUB), controls, and bridge
│   ├── settings/                    # SettingsScreen, sub-settings screens, and viewmodels
│   ├── components/                  # Reusable domain/design components (BookCard, SegmentedList, Dialogs)
│   ├── theme/                       # Color schemes, reading presets, typography, shapes
│   └── motion/                      # Motion tokens and transitions
```

---

## Getting Started

### Prerequisites

- Android Studio (Ladybug / Meerkat or later recommended)
- JDK 21
- Android SDK Platform 37

### Build and Run

1. Open the project directory in Android Studio.
2. Allow Gradle to sync dependencies.
3. Select an emulator or connected device running Android 12+ (API 31+).
4. Run the `app` configuration.

### Common Gradle Commands

```bash
# Incremental compilation check
./gradlew compileDebugKotlin

# Run unit tests
./gradlew testDebugUnitTest

# Run specific unit test
./gradlew testDebugUnitTest --tests "com.dollchestra.aperire.data.parser.TxtParserTest"
```

---

## Documentation

- [AGENTS.md](AGENTS.md): Technical specification and rules for AI coding agents.
- [Architecture](docs/architecture/README.md): System architecture, data flow diagrams, and pagination mechanics.
- [docs/contributing/i18n.md](docs/contributing/i18n.md): Internationalization guidelines and contribution checklist.

---

## License

This project is licensed under the Apache License 2.0.
