# AGENTS.md

> Project-level guidance for AI coding agents working on **Aperire**.
> Focus: Architecture invariants, tiered verification workflow, coding conventions, and skill routing.

## Project Overview

Local-first Android e-book reader (`EPUB`, `MOBI`, `AZW3` & `TXT`) built with **Jetpack Compose**, **Kotlin**, and **Material 3 Expressive (MD3E)**.

- **SDK & JVM**: `Compile SDK 37` | `Target SDK 36` | `Min SDK 31` (Android 12+) | `Java 17` target (`Gradle Daemon JDK 21+`)
- **Toolchain & Library Versions (SSOT)**: See [`gradle/libs.versions.toml`](gradle/libs.versions.toml), [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties), and [`app/build.gradle.kts`](app/build.gradle.kts).

| Area | Tech Stack | Role / Scope |
| :--- | :--- | :--- |
| **UI & Design** | Jetpack Compose + MD3E, `MaterialKolor`, `Coil`, `Sora Editor` | Dynamic theme/motion (`ui/designsystem/`), covers & custom CSS editor |
| **Navigation** | Jetpack Navigation 3 (`NavBackStack`, `kotlinx.serialization`) | Type-safe routes, predictive back & cover transitions (`ui/navigation/`) |
| **Web Reader** | TypeScript (`web-reader/src/`) + `WebView` | Bundled automatically by Gradle (`buildWebReader`) into generated APK assets (`reader/reader-bridge.js`) |
| **Persistence & Sync** | Room (`KSP`), DataStore Preferences, `WorkManager`, `OkHttp` | Local SSOT (`data/db/`, `data/preferences/`), Google Drive, OneDrive, WebDAV & S3-compatible sync |
| **Parsing & TTS** | `TxtParser`, `EpubParser` (`Jsoup`), `MobiParser`, `commons-compress`, `AndroidSVG`, `TextToSpeech` | `EPUB` / `MOBI` / `AZW3` / `TXT` ingestion (`data/parser/`) & playback (`data/tts/`) |

---

## Architecture & Subsystem Contracts

### Dependency Invariants

```mermaid
flowchart TD
    UI["UI Layer (Compose / ViewModels)"]
    Domain["Domain Layer (Pure Kotlin Models / Math / Contracts)"]
    Data["Data Layer (AppDataRegistry / Repositories / Room / Preferences / Parsers / TTS / Sync)"]

    UI -->|"Uses Models, Math & Protocols"| Domain
    UI -->|"Via AppDataRegistry, Repositories, Stores & BookAssetProvider"| Data
    Data -->|"Implements Contracts & Uses Domain Models"| Domain
```

1. **UI Layer (`ui/**`)**:
   - Declarative Jetpack Compose driven by `ViewModel` `StateFlow`s, Navigation 3 (`Navigation.kt`, `Routes.kt`, `BookCoverTransition`), and the unified reader engine (`ReaderCanvas`, `ReaderWebCanvas`, `ReaderCoverCanvas`, `BookAssetProvider`).
   - **Invariant**: Composables and ViewModels must **never** access Room DAOs (`data/db/`) or execute raw external SAF file I/O directly; route persistence and preferences through `AppDataRegistry`, `data/repository/`, and `data/preferences/` (and reader archive/font streaming through `BookAssetProvider`).
2. **Domain Layer (`domain/**`)**:
   - Bounded contexts: `domain/book/`, `domain/library/`, `domain/reader/`, `domain/stats/`, and `domain/system/`.
   - **Invariant**: **100% pure Kotlin** with zero Android Framework (`android.*`) or `data/` dependencies.
3. **Data Layer (`data/**`)**:
   - Single Source of Truth (SSOT) wired via `AppDataRegistry` for persistence (`db/`, `preferences/`), file sandboxing and backup (`storage/`), format ingestion (`parser/`: `TxtParser`, `EpubParser`, `MobiParser`, unified `BookArchive`, `ChineseScriptConverter`, `OpenTypeParser`), orchestration (`repository/`), system TTS (`tts/`), diagnostics (`diagnostics/`), and cloud sync/transfer (`remote/google/`, `remote/onedrive/`, `remote/webdav/`, `remote/s3/`, `remote/sync/`, `remote/transfer/`).
   - **SAF Sandboxing Invariant**: Copy external SAF streams into app-private sandbox storage (`context.filesDir/books/{uuid}.*`) upon import before invoking `TxtParser`, `EpubParser`, or `MobiParser`.
   - **Terminal Structured Output Invariant**: Format pipelines (`EpubChapterPipeline` for `EPUB`/`MOBI`/`AZW3` and `TxtParser` for `TXT`) must deliver pre-structured, render-ready `<section class="mr-chapter">` HTML (merged parts, rebased asset URLs) directly from the data layer—never semi-finished HTML requiring client-side DOM reshuffling.

### Core Subsystems

1. **Unified Web Reader Engine (`TXT` / `EPUB` / `MOBI` / `AZW3`)**:
   - **Persistent App Shell & Control Split**: Native Compose governs outer chrome (`ReaderTopBar`, `ReaderDock`, `ReaderNavigationSheet`, `ReaderSettingsPanel`, `ReaderSearchPanel`, `ReaderTtsPanel`, `ReaderAutoTurnPanel`, `ReaderBrightnessPanel`, `ReaderProgressPanel`, `ReaderSelectionToolbar`, `ReaderStatusBar`), `DampedPullOverlay`, and `ReaderCoverCanvas` cover-to-content transitions. `ReaderWebCanvas` + `WebEngineController` (`WebEnginePhase` state machine) run a persistent App Shell (`shell.html`) over the virtual origin `https://reader.aperire.local/` (`BookAssetProvider` intercepts chapter/book assets and `__aperire/fonts/`), driving `web-reader/src/stage/` (two-tier `ChapterCache`, paged/scroll/vertical-RTL layouts, search & TTS highlights) via `ConfigureBook` + `Navigate` without reloading documents, and recovering from WebView render-process crashes via `webViewRecreateEpoch`.
   - **Epoch & Watchdog Resilience**: Cross-boundary seeking, progress updates, and settings persistence (`ReaderViewModel`, `ReaderSettingsViewModel`) use strictly monotonic generation epochs (`AtomicLong` / `AtomicLongArray`) with coroutine timeout watchdogs to prevent stale updates and deadlocks.
2. **Material 3 Expressive Design System**:
   - **Dynamic Color & Surface Hierarchy**: Rooted in [`AperireTheme`](app/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Theme.kt) (`MaterialExpressiveTheme`, `MotionScheme.expressive()`, `animateColorScheme`, and `buildAppColorScheme` with Pure Dark OLED surface ramp). Main screen canvases use `MaterialTheme.colorScheme.canvasContainer` (`surfaceContainer` in light mode to elevate cards; `surface` in dark/pure-dark mode), with top-bar scroll transitions driven by content top-edge alpha dissolution (`aperireTopEdgeFade` in [`AperireScaffold.kt`](app/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireScaffold.kt)) rather than opaque color overlays ([`Color.kt`](app/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Color.kt)).
   - **Design System Kit (`ui/designsystem/kit/`)**: Flat `AperireSegmentedList` partitioning with in-place expansion—prohibit nested card-in-card containers ([`AperireSegmentedList.kt`](app/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireSegmentedList.kt))—alongside `AperireScaffold`, `AperireInWindowModalSheet`, `FloatingDock`, `ButtonGroup`, `ExpressiveEmptyState`, and `LuminousRipple`.
   - **Icons (`ui/designsystem/icons/`)**: All monochrome UI icons use generated Material Symbols Rounded (Weight 400) `ImageVector`s via [`AperireIcons`](app/src/main/java/com/dollchestra/aperire/ui/designsystem/icons/AperireIcons.kt) backed by [`scripts/icons-manifest.json`](scripts/icons-manifest.json) and [`scripts/icons.ts`](scripts/icons.ts) (`bun run scripts/icons.ts add <symbol_name>` / `remove` / `sync` / `check`); multi-color brand logos stay in `res/drawable/`. Never re-add `material-icons-extended` or `material-icons-core`.
   - **Tactile Physics**: Driven by [`MotionTokens`](app/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Motion.kt) (`BouncyInteractiveFloat`, `SmoothPlacementFloat`, `SnappyNoBounceFloat`, `ItemReorderPlacement`, `horizontalSlideTransition`).

### Architectural Anti-Patterns (Strictly Forbidden)

1. **Split-Brain State**: Progress and active reading position belong strictly to ViewModel / Room. Web Reader canvases report positions to Native and never persist independent state.
2. **Hardcoded UI Tokens**: Never hardcode raw hex colors (`Color(0xFF...)`) or arbitrary layout paddings; resolve against `MaterialTheme.colorScheme` and design tokens.
3. **Platform Leakage into Domain**: Never pass Android `Context`, `Bitmap`, or `View` into `domain/`.
4. **Reinventing Existing Utilities**: Always search (`rg`) before creating new UI components or helper functions.
5. **Timing Speculation & Downstream Masking**: Never use physical clock delays (`delay`, `sleep`, `setTimeout`, `requestAnimationFrame`) to guess layout readiness, and never mask upstream unpreparedness with artificial opacity cuts or surrogate states.
6. **Unbounded Asynchronous Locks**: Never introduce cross-boundary locks lacking timeout cancellation or epoch guards.

---

## Build, Verification & Device Workflow

All build, static analysis, and test tasks run natively through `./gradlew` and `bun` from the active worktree root:

| Purpose | Command | Scope & Notes |
| :--- | :--- | :--- |
| **Fast Kotlin Check** (~1s) | `./gradlew compileDebugKotlin` | Incremental Kotlin compilation |
| **Detekt + Compose Rules** | `./gradlew detektDiff` (`-PdetektBase=<ref>`) / `detekt -PdetektTarget=<path>` / `detekt` | Working-tree/branch diff, targeted `app/src/**/*.kt` (comma-separated), or project-wide |
| **IDE File Inspections** *(optional)* | `android studio analyze-file --project=. <path>` | Per-file `.kt`/`.java`/`.xml` when Android Studio is already running; prints `INFO`/`WARNING`, exits `0` on warnings |
| **Full Android Lint** | `./gradlew lintDebug` | Project-wide Android Lint (`NewApi`, i18n, resources) printing text report directly to stdout |
| **Static Diagnostics** | `./gradlew staticCheckDiff` / `./gradlew staticCheck --continue` | Incremental (`compileDebugKotlin` + `checkIcons` + `detektDiff`) or full (`+ detekt + lintDebug`) |
| **Material Symbols Icons** | `bun run scripts/icons.ts <add\|remove\|sync\|check>` | Manage [`scripts/icons-manifest.json`](scripts/icons-manifest.json) & generated `AperireIcons` (`checkIcons` runs in `staticCheck`) |
| **Web Reader** | `./gradlew checkWebReader` / `buildWebReader` / `testWebReader` | Or directly `bun run --cwd web-reader typecheck` / `build` and `bun test --cwd web-reader` |
| **Kotlin Unit & UI Tests** | `./gradlew testDebugUnitTest --tests "*<Name>*"` / `./gradlew testDebugUnitTest` | Targeted class/method test or full JVM unit/Robolectric suite |
| **Build & Device Run** | `./gradlew assembleDebug` / `./gradlew runDebug` | Auto-bundles Web Reader + builds APK / delta-installs & launches via `android run` (or `android run` directly for Kotlin-only edits) |

### Tiered Verification Strategy

Choose the lightest check that provides sufficient confidence for the change:

- **Routine Kotlin edits**: `./gradlew compileDebugKotlin` + relevant `./gradlew testDebugUnitTest --tests "*<Name>*"`.
- **Targeted static diagnostics**: Prefer `./gradlew detektDiff` / `./gradlew detekt -PdetektTarget=<path>` for fast Kotlin/Compose rule checks; use `android studio analyze-file --project=. <path>` only if Android Studio is already running.
- **Full-project static checks**: Run `./gradlew detekt` / `./gradlew lintDebug` / `./gradlew staticCheck --continue` after multi-file refactors, `res/values*/strings*.xml` edits, Android API changes, or before wrapping up larger tasks.
- **Web Reader edits (`web-reader/src/**`)**: Run `bun run --cwd web-reader typecheck` and `bun test --cwd web-reader`; run `bun run --cwd web-reader build` (or `./gradlew buildWebReader`) whenever the bundled JS asset needs updating.
- **UI Preview & Device Verification**: Use standalone `android preview render` (no IDE or device required) to inspect `@Preview` layouts without APK builds; use `./gradlew runDebug` (or `android run` for Kotlin-only changes) for delta-install deployment, `android` CLI (`screen`, `layout`, `input`, `device hub`) for UI inspection, and `adb` only for low-level operations (`logcat`, `forward`, `run-as`, `shell`). Avoid unnecessary `./gradlew clean` or blind full builds/tests on minor localized edits.

---

## Skill & Documentation Routing

Before modifying code in a specialized domain, inspect the corresponding skill or reference doc:

| Domain / Task | Core Packages / Files | Mandatory Skill / Documentation |
| :--- | :--- | :--- |
| **Motion, Gestures & Physics** | `ui/designsystem/theme/Motion.kt`, `ui/components/`, `ui/reader/` | [.agents/skills/compose-motion-designer/SKILL.md](.agents/skills/compose-motion-designer/SKILL.md) |
| **MD3E Design, Color & Lists** | `ui/designsystem/`, `ui/components/`, `ui/settings/` | [.agents/skills/compose-motion-designer/SKILL.md](.agents/skills/compose-motion-designer/SKILL.md) · [.agents/skills/styles/SKILL.md](.agents/skills/styles/SKILL.md) · [.agents/skills/adaptive/SKILL.md](.agents/skills/adaptive/SKILL.md) · [.agents/skills/edge-to-edge/SKILL.md](.agents/skills/edge-to-edge/SKILL.md) |
| **Navigation & Predictive Back** | `ui/navigation/` | [.agents/skills/navigation-3/SKILL.md](.agents/skills/navigation-3/SKILL.md) · [.agents/skills/navigation-event/SKILL.md](.agents/skills/navigation-event/SKILL.md) |
| **Internationalization (i18n)** | `res/values*/strings*.xml` | [.agents/skills/i18n-advisor/SKILL.md](.agents/skills/i18n-advisor/SKILL.md) |
| **Storage, DB, Sync & Engine** | `data/`, `domain/`, `web-reader/` | [`docs/architecture/data-persistence.md`](docs/architecture/data-persistence.md) · [`docs/architecture/cloud-sync.md`](docs/architecture/cloud-sync.md) · [`docs/architecture/web-reader-engine.md`](docs/architecture/web-reader-engine.md) |
| **Preview, Device & Analysis** | `@Preview`, AVD / Device, APK | `android` CLI (`android-cli` skill: `preview`, `run`, `install`, `layout`, `screen`, `input`, `device hub`, `analyze`) |
| **Bug RCA & Runtime Diagnostics** | ADB / CDP / Perfetto | [.agents/skills/runtime-debugger/SKILL.md](.agents/skills/runtime-debugger/SKILL.md) · [.agents/skills/android-profiler/SKILL.md](.agents/skills/android-profiler/SKILL.md) |
| **Code Refactoring & Optimization** | All Packages | [.agents/skills/code-optimizer/SKILL.md](.agents/skills/code-optimizer/SKILL.md) |
| **Testing & R8 Optimization** | `app/src/test/`, `proguard-rules.pro` | [.agents/skills/testing-setup/SKILL.md](.agents/skills/testing-setup/SKILL.md) · [.agents/skills/r8-analyzer/SKILL.md](.agents/skills/r8-analyzer/SKILL.md) |

---

## Aperire Coding & Testing Conventions

### 1. Kotlin, Compose KDoc & Initialization

- **No Boilerplate KDoc**: Never list trivial `@param`/`@property` tags for self-explanatory names (`viewModel`, `onBack`, `settings`, `modifier`, `onClick`, `onAction`, `title`, `id`, `size`), generic pattern labels (`"Stateless presentation layer"`, `"Action sealed interface"`), or comments on obvious `Sealed Action` branches.
- **High-Signal Comments Only**: Reserve concise 1–2 sentence comments for non-obvious invariants—implicit format/unit contracts (`#RRGGBB` without alpha, wall-clock ms vs uptime ticks), physics/geometry rationale, concurrency/epoch guarantees (`https://reader.aperire.local/` interception, Chromium JavaBridge cross-thread posting), or resource cleanup safety.
- **Constants & Top-Level Initialization**: Extract magic numbers and bare paths into `companion object` or file-private constants. Never initialize file-level `val` properties via helper calls that reference `val`s declared later in the same file (JVM `<clinit>` evaluates forward references as `null`, bypassing Kotlin null-safety); declare dependencies top-down or use `get()` / `lazy`.

### 2. File Layout & Top-Down Ordering

Organize every source file from **highest abstraction at the top to lowest-level implementation at the bottom**:
1. **Layer 1 — Entry & Contracts**: File-level constants / `Defaults`, `public` / `internal` Composables, primary class or core interfaces.
2. **Layer 2 — State & Interaction**: Child Composables, gesture/event handlers, input mapping and hit-testing.
3. **Layer 3 — Core Execution / Rendering**: Palettes, caches, primary drawing or orchestration flow.
4. **Layer 4 — Low-Level Implementation**: Procedural geometry/path builders, complex algorithms, `private` math and extension helpers.

- **`// region` Threshold**: **Prohibited** in files `< 300` lines. Only use concise `// region <N>. <Name>` / `// endregion` blocks in files `> 300` lines with heavy low-level logic; never add prose headers around regions.
- **Reorder Before Splitting**: Prefer top-down reordering and `// region` folding over splitting cohesive files into fragments unless explicitly requested.

### 3. Internationalization, Testing & Worktrees

- **i18n**: 100% of user-facing strings must use `R.string.*` across `values/`, `values-zh-rCN/`, and `values-ja/` ([.agents/skills/i18n-advisor/SKILL.md](.agents/skills/i18n-advisor/SKILL.md)).
- **Test Mapping**: Unit tests mirror production packages under `app/src/test/java/` as `{ClassName}Test.kt`; headless JVM Compose UI tests live alongside them as `{FeatureOrComponent}UiTest.kt`.
- **Robolectric Tests (`*Test.kt` & `*UiTest.kt`)**:
  - **Global SDK Config**: Default Robolectric SDK is centrally pinned in [`app/src/test/resources/robolectric.properties`](app/src/test/resources/robolectric.properties) (preventing `targetSdk` drift and split SDK caches). Do **not** hardcode `sdk` in `@Config` unless a test explicitly targets a specific API-level branch; use `@Config(...)` only for per-class overrides such as `qualifiers`, `shadows`, or `manifest`.
  - **Headless Compose UI Harness (`*UiTest.kt`)**: Annotate with `@RunWith(RobolectricTestRunner::class)` and `@Config(qualifiers = "w411dp-h915dp-xxhdpi")`, and use `androidx.compose.ui.test.junit4.v2.createComposeRule()`.
  - **Scope**: Target shared `ui/designsystem/kit/` primitives and stateless Compose `*Content` panels (`ui/reader/settings/`, `ui/reader/chrome/`, `ui/components/`, `ui/settings/`, `ui/library/`). Do **not** use Robolectric UI tests for `ui/reader/engine/` (`WebView`), `ReaderHardwareEffects`, `SoraEditor` internals, or full `ReaderScreen` hosting—cover those via `bun test --cwd web-reader`, controller unit tests, Compose Previews, or device verification.
  - **Input Reliability**: Under Robolectric + Compose BOM, use `performTouchInput` for isolated single-component gesture tests, and prefer `performSemanticsAction(SemanticsActions.OnClick / SetProgress)` inside multi-`PointerInput` lists/sheets (`LazyColumn`, modal scrims) to avoid touch-routing drift.
- **Worktree Isolation**: Keep edits, `./gradlew` tasks, and Web Reader builds strictly scoped to the current worktree; never touch files in sibling worktrees or mutate shared external configs unexpectedly.
