# AGENTS.md

> Project-level guidance for AI coding agents working on **Aperire**.
> Focus: Architecture invariants, verification boundaries, coding conventions, and skill routing.

## Project Overview

Local-first Android e-book reader (`EPUB` & `TXT`) built with **Jetpack Compose** and **Kotlin**, adhering to **Material 3 Expressive (MD3E)** design specifications.

- **Compile SDK**: 37 | **Target SDK**: 36 | **Min SDK**: 31 (Android 12+)
- **Kotlin**: 2.3.20 | **Gradle**: 9.6.0 | **AGP**: 9.4.1 | **KSP**: 2.3.6
- **UI Framework**: Jetpack Compose (BOM 2026.02.01, Material 3 1.5.0-alpha23 Expressive)
- **Persistence**: Room 2.6.1 (KSP Kotlin codegen), DataStore Preferences 1.1.3
- **Navigation**: Navigation Compose 2.8.8 (Type-Safe Routes via `kotlinx.serialization`)
- **Web Reader**: TypeScript (`web-reader/src/`), bundled via `bun build` into `app/src/main/assets/reader/reader-bridge.js`

---

## Build & Verification Discipline

Tasks are managed via [`Justfile`](Justfile) (wrapping Gradle and Bun). Run either `just` recipes or underlying commands from the active worktree root:

| Purpose | Just Recipe | Underlying Command |
| :--- | :--- | :--- |
| **Fast Kotlin Check** (~1s) | `just check` | `./gradlew compileDebugKotlin` |
| **Detekt + Compose Rules** | `just detekt` | `./gradlew detekt` |
| **Android Lint (stdout)** | `just lint` | `./gradlew lintDebug` |
| **Full Static Diagnostics** | `just static-check` | `./gradlew compileDebugKotlin detekt lintDebug --continue` |
| **Web Reader Typecheck** (~0.3s) | `just check-web` | `bun run --cwd web-reader typecheck` |
| **Build Web Reader Bundle** (~30ms) | `just build-web` | `bun run --cwd web-reader typecheck && bun build web-reader/src/index.ts --outfile=app/src/main/assets/reader/reader-bridge.js --target=browser --format=iife --minify` |
| **Run Web Reader Tests** (~50ms) | `just test-web` | `bun test --cwd web-reader` |
| **Run Targeted Unit Test** | `just test-class <Name>` | `./gradlew testDebugUnitTest --tests "*<Name>*"` |
| **Run All Kotlin Unit Tests** (~3–5s) | `just test` | `./gradlew testDebugUnitTest` |
| **Build Debug APK** | `just build` | `just build-web && ./gradlew assembleDebug` |
| **Install & Relaunch** | `just run` | `just build-web && ./gradlew installDebug && adb shell am start -n com.dollchestra.aperire/.MainActivity` |
| **Manage Worktrees** | `just wt` / `wt-ls` / `wt-sync` / `wt-rm` | Manage sibling worktrees and local ignored symlinks |

### Command Execution Whitelist (Default-Deny)

> [!CAUTION]
> **Verification Boundary: Ends at Static Compilation**
> Visual layout, animations, and touch interactions **MUST be verified manually by the USER**. Never launch the app, manage app lifecycle (`am start`, `am force-stop`, `pm install`), simulate input (`adb shell input`, `monkey`), or capture device screenshots (`screencap`) without an explicit user request.

- **Default Routine Check (ONLY permitted action after routine Kotlin edits)**: Run **only** `just check`.
- **Static Diagnostics (`just detekt` / `just lint` / `just static-check`)**: Run after multi-file refactors, Compose UI changes, `res/values*/strings*.xml` edits, Android API usage changes, or before wrapping up a larger task.
- **Web Reader Edits (`web-reader/src/**`)**: Run `just check-web` for typechecking, and `just build-web` when the bundled JS asset needs updating.
- **Targeted Tests (`just test-class <Name>` / `just test-web`)**: Run when modifying unit/UI tests, editing shared `ui/designsystem/kit/` primitives or screens with existing `*UiTest` coverage, or explicitly requested by the user.
- **Strictly Prohibited without Explicit User Command**: `just run`, `just build`, `just test`, `./gradlew installDebug`, `./gradlew assemble*`, `./gradlew clean`.

---

## Skill & Documentation Routing

Before modifying code in a specialized domain, inspect the corresponding skill or reference doc:

| Domain / Task | Core Packages / Files | Mandatory Skill / Documentation |
| :--- | :--- | :--- |
| **Motion, Gestures & Physics** | `ui/designsystem/theme/Motion.kt`, `ui/components/`, `ui/reader/` | [.agents/skills/compose-motion-designer/SKILL.md](.agents/skills/compose-motion-designer/SKILL.md) |
| **MD3E Design, Color & Lists** | `ui/designsystem/`, `ui/components/`, `ui/settings/` | [.agents/skills/compose-motion-designer/SKILL.md](.agents/skills/compose-motion-designer/SKILL.md) · [.agents/skills/styles/SKILL.md](.agents/skills/styles/SKILL.md) · [.agents/skills/adaptive/SKILL.md](.agents/skills/adaptive/SKILL.md) · [.agents/skills/edge-to-edge/SKILL.md](.agents/skills/edge-to-edge/SKILL.md) |
| **Navigation & Predictive Back** | `ui/navigation/` | [.agents/skills/navigation-3/SKILL.md](.agents/skills/navigation-3/SKILL.md) · [.agents/skills/navigation-event/SKILL.md](.agents/skills/navigation-event/SKILL.md) |
| **Internationalization (i18n)** | `res/values*/strings*.xml` | [.agents/skills/i18n-advisor/SKILL.md](.agents/skills/i18n-advisor/SKILL.md) |
| **Storage, DB, Sync & Edge Cases** | `data/`, `domain/book/`, `domain/system/` | [`docs/architecture/data-persistence.md`](docs/architecture/data-persistence.md) · [`docs/architecture/cloud-sync.md`](docs/architecture/cloud-sync.md) |
| **Bug RCA & Runtime Diagnostics** | ADB / CDP / Perfetto | [.agents/skills/locate-bug/SKILL.md](.agents/skills/locate-bug/SKILL.md) · [.agents/skills/runtime-debugger/SKILL.md](.agents/skills/runtime-debugger/SKILL.md) · [.agents/skills/android-profiler/SKILL.md](.agents/skills/android-profiler/SKILL.md) |
| **Code Refactoring & Optimization** | All Packages | [.agents/skills/code-optimizer/SKILL.md](.agents/skills/code-optimizer/SKILL.md) |
| **Testing & R8 Optimization** | `app/src/test/`, `proguard-rules.pro` | [.agents/skills/testing-setup/SKILL.md](.agents/skills/testing-setup/SKILL.md) · [.agents/skills/r8-analyzer/SKILL.md](.agents/skills/r8-analyzer/SKILL.md) |

---

## Architecture & Subsystem Contracts

### Dependency Invariants

```mermaid
flowchart TD
    UI["UI Layer (Compose / ViewModels)"]
    Domain["Domain Layer (Pure Kotlin Models / Math / Protocols)"]
    Data["Data Layer (Repositories / Room / Preferences / Parsers / Remote Sync)"]

    UI -->|"Observes StateFlow / Dispatches User Intent"| Domain
    Domain -->|"Business Rules & Formatting Contracts"| Data
```

1. **UI Layer (`ui/**`)**:
   - Declarative Jetpack Compose driven by `ViewModel` `StateFlow`s, unified reader engine (`ReaderCanvas`, `ReaderWebCanvas`, `ReaderCoverCanvas`, `BookAssetProvider`), and Type-Safe Navigation Compose.
   - **Invariant**: Composables and ViewModels must **never** access Room DAOs or execute raw SAF file I/O directly; route all persistence and file operations through `data/repository/`.
2. **Domain Layer (`domain/**`)**:
   - Bounded contexts: `domain/book/` (book/chapter/annotation models and storage exceptions), `domain/library/` (bookshelf and categories), `domain/reader/` (`ReadingSettings`, `ReaderSeekMath`, `ReaderGestureMath`, `ReaderPathMath`, `ReaderDockMath`, `SelectionAnchorMath`, `EpubBridgeProtocol`), `domain/stats/` (`ReadingStatistics`), and `domain/system/` (app preferences and version utilities).
   - **Invariant**: **100% pure Kotlin** with zero Android Framework dependencies (`Context`, `Bitmap`, `View`).
3. **Data Layer (`data/**`)**:
   - Single Source of Truth (SSOT) for persistence (`db/`, `preferences/`), file sandboxing and backup (`storage/`), ingestion (`parser/`), orchestration (`repository/`), and cloud sync (`remote/google/`, `remote/webdav/`, `remote/sync/`).
   - **SAF Sandboxing Invariant**: Copy external SAF streams into app-private sandbox storage (`context.filesDir/books/{uuid}.*`) upon import before invoking `TxtParser` or `EpubParser`.
   - **Terminal Structured Output Invariant**: Format pipelines (`EpubChapterPipeline`, `TxtParser`) must deliver pre-structured, render-ready `<section class="mr-chapter">` HTML (merged parts, rebased asset URLs) directly from the data layer—never semi-finished HTML requiring client-side DOM reshuffling.

### Core Subsystems

1. **Unified Web Reader Engine (`TXT` / `EPUB`)**:
   - **Control Split**: Native Compose strictly governs outer chrome (top bar, `ReaderDock`, TOC/bookmark sheets, settings panels), visual overlays, and cover-to-content transitions; the virtual-domain WebView (`web-reader/src/`) purely rasterizes pre-structured chapter shells with two-tier `ChapterCache` and damped pull chapter transitions.
   - **Epoch & Watchdog Resilience**: Cross-boundary seeking and progress updates use strictly monotonic generation epochs. Every asynchronous lock/handshake must include coroutine timeout watchdogs to prevent deadlocks.
2. **Material 3 Expressive Design System**:
   - Semantic surface hierarchy (`surface` for canvas background; `surfaceContainer*` for cards, sheets, dialogs).
   - Flat `AperireSegmentedList` partitioning with in-place expansion—prohibit nested card-in-card containers ([`AperireSegmentedList.kt`](app/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireSegmentedList.kt)).
   - Tactile physics driven by [`MotionTokens`](app/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Motion.kt) (`BouncyInteractiveFloat`, `SmoothPlacementFloat`, etc.).

---

## Architectural Anti-Patterns (Strictly Forbidden)

1. **Split-Brain State**: Progress and active reading position belong strictly to ViewModel / Room. Web Reader canvases report positions to Native and never persist independent state.
2. **Hardcoded UI Tokens**: Never hardcode raw hex colors (`Color(0xFF...)`) or arbitrary layout paddings; resolve against `MaterialTheme.colorScheme` and design tokens.
3. **Platform Leakage into Domain**: Never pass Android `Context`, `Bitmap`, or `View` into `domain/`.
4. **Reinventing Existing Utilities**: Always search (`rg`) before creating new UI components or helper functions.
5. **Timing Speculation & Downstream Masking**: Never use physical clock delays (`delay`, `sleep`, `setTimeout`, `requestAnimationFrame`) to guess layout readiness, and never mask upstream unpreparedness with artificial opacity cuts or surrogate states.
6. **Unbounded Asynchronous Locks**: Never introduce cross-boundary locks lacking timeout cancellation or epoch guards.

---

## Coding Conventions & Quality

### 1. Kotlin & Jetpack Compose KDoc Discipline

- **Zero-Tolerance Boilerplate**:
  - **No trivial `@param` / `@property` templates**: Never list tags for self-explanatory names/types (`viewModel`, `onBack`, `settings`, `modifier`, `onClick`, `onAction`, `title`, `id`, `size`).
  - **No pattern tautologies**: Never annotate Composables or classes with generic labels like "Stateless presentation layer", "Stateful container", or "Action sealed interface".
  - **Zero comments on self-explanatory `Sealed Action` branches and small helpers**: Let clear names and signatures speak for themselves.
- **High-Signal Comments Only** (1–2 concise sentences explaining *Why* or non-obvious constraints):
  1. Implicit format/unit contracts (e.g., 6-digit `#RRGGBB` without alpha, wall-clock ms vs uptime ticks, sandbox-relative paths vs URIs).
  2. Physics, geometry, or math rationale (drag damping formulas, bunko silver ratio `1:sqrt(2)`, Gaussian blur `1.25f` edge-bleed scale, `40dp` exclusion threshold to avoid system back-gesture conflict).
  3. Architecture & concurrency invariants (repository SSOT double-checked singleton, `https://book-{uuid}.epub.local/` sandbox interception, Chromium JavaBridge cross-thread posting, epoch monotonicity).
  4. Low-level resource/kernel safety (`pfd.use` immediate close, rollback file cleanup on failure, Perfetto panic avoidance).
- **Constants & Top-Level Initialization**: Extract magic numbers and bare paths into `companion object` or file-private constants (`SANDBOX_BOOKS_DIR`, `COVERS_DIR`, `UUID_COLLISION_SUFFIX_LENGTH`). Never initialize file-level `val` properties via helper calls that reference `val`s declared later in the same file (JVM `<clinit>` evaluates forward references as `null`, bypassing Kotlin null-safety); declare dependencies top-down or use `get()` / `lazy`. Refactor unclear expressions instead of writing explanatory `//` inline comments.

### 2. File Layout & Top-Down Ordering

Organize every source file from **highest abstraction at the top to lowest-level implementation at the bottom**, so intent is clear within the first two screens:
1. **Layer 1 — Entry & Contracts**: File-level constants / `Defaults`, `public` / `internal` Composables, primary class or core interfaces.
2. **Layer 2 — State & Interaction**: Child Composables, gesture/event handlers, input mapping and hit-testing.
3. **Layer 3 — Core Execution / Rendering**: Palettes, caches, primary drawing or orchestration flow.
4. **Layer 4 — Low-Level Implementation**: Procedural geometry/path builders, complex algorithms, `private` math and extension helpers.

- **`// region` Threshold**: **Prohibited** in files `< 300` lines. Only use concise `// region <N>. <Name>` / `// endregion` blocks in files `> 300` lines with heavy low-level logic (custom `Canvas` drawing, parsers); never add prose headers around regions.
- **Reorder Before Splitting**: Prefer top-down reordering and `// region` folding over splitting cohesive files into fragments unless explicitly requested.

### 3. Internationalization, Testing & Parallel Worktrees

- **i18n**: 100% of user-facing strings must use `R.string.*` across `values/`, `values-zh-rCN/`, and `values-ja/` ([.agents/skills/i18n-advisor/SKILL.md](.agents/skills/i18n-advisor/SKILL.md)).
- **Test Mapping**: Unit tests mirror production packages under `app/src/test/java/` as `{ClassName}Test.kt`; headless JVM Compose UI tests live alongside them as `{FeatureOrComponent}UiTest.kt` (no ADB/device required).
- **Headless Compose UI Tests (Robolectric)**:
  - **Harness**: Annotate with `@RunWith(RobolectricTestRunner::class)` and `@Config(sdk = [34], qualifiers = "w411dp-h915dp-xxhdpi")`, and use `androidx.compose.ui.test.junit4.v2.createComposeRule()`.
  - **Scope**: Target shared `ui/designsystem/kit/` primitives and stateless Compose `*Content` panels (`ui/reader/settings/`, `ui/reader/chrome/`, `ui/components/`, `ui/settings/`, `ui/library/`). Do **not** use Robolectric UI tests for `ui/reader/engine/` (`WebView`), `ReaderHardwareEffects`, `SoraEditor` internals, or full `ReaderScreen` hosting—cover those via `just test-web`, controller unit tests, and manual device verification.
  - **Input Reliability**: Under Robolectric + Compose BOM, use `performTouchInput` for isolated single-component gesture tests (e.g., slider drag + peek), and prefer `performSemanticsAction(SemanticsActions.OnClick / SetProgress)` inside multi-`PointerInput` lists/sheets (`LazyColumn`, modal scrims) to avoid touch-routing drift.
- **Worktree Isolation**: Keep edits, `just check`, and `just build-web` strictly scoped to the current worktree; never touch files in sibling worktrees or mutate shared external configs unexpectedly.
