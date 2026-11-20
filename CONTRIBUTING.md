# Contributing to Aperire

Thank you for your interest in contributing to **Aperire**! This document provides guidelines for setting up your environment, following architectural standards, using project tools, and submitting contributions.

---

## 1. Prerequisites & Environment Setup

Ensure the following tools are installed on your workstation:

| Tool | Version / Requirement | Purpose |
| :--- | :--- | :--- |
| **JDK** | Java 21 (Gradle toolchain compatible) | Kotlin / Android compilation |
| **Android SDK** | `compileSdk 37`, `targetSdk 36`, `minSdk 31` | Android framework runtime |
| **Bun** | `>= 1.0` | TypeScript compilation & Web Reader testing |
| **just** | Any recent release | Centralized project task runner |
| **Android Studio** | Meerkat / Narwhal or newer recommended | Recommended IDE |

Configure your local Android SDK location in `local.properties`:

```properties
sdk.dir=/path/to/your/Android/sdk
```

---

## 2. Git Branching & Worktree Workflow

### Branch Naming Conventions

- `feature/<name>` — New capabilities or UX enhancements.
- `bugfix/<name>` — Defect resolutions and stability fixes.
- `refactor/<name>` — Code cleanup and architectural alignment without functional change.
- `docs/<name>` — Documentation updates and additions.

### Parallel Worktree Management via `Justfile`

To avoid branch switching overhead and maintain clean build caches, use the built-in worktree recipes:

```bash
# Create an isolated worktree with synchronized local configurations
just wt my-feature

# List all active worktrees
just wt-ls

# Re-synchronize ignored configs (local.properties, docs symlink, assets)
just wt-sync ../Aperire-wt-my-feature

# Remove a worktree safely once merged
just wt-rm my-feature
```

---

## 3. Developer Task Recipes (`Justfile`)

All build, test, and typecheck commands are standardized in [`Justfile`](Justfile):

| Task | Command | Description |
| :--- | :--- | :--- |
| **Fast Kotlin Check** | `just check` | Incremental compilation check (`./gradlew compileDebugKotlin`) (~1s) |
| **Web Reader Typecheck** | `just check-web` | Typechecks Web Reader TypeScript code (`bun run typecheck`) (~0.3s) |
| **Bundle Web Reader JS** | `just build-web` | Bundles `web-reader/src/index.ts` to `app/src/main/assets/reader/reader-bridge.js` (~30ms) |
| **Web Reader Unit Tests** | `just test-web` | Runs TypeScript test suite with `bun test` (~50ms) |
| **All Kotlin Tests** | `just test` | Runs all JUnit / Robolectric unit tests (`./gradlew testDebugUnitTest`) |
| **Targeted Kotlin Test** | `just test-class <Name>` | Runs specific test class, e.g. `just test-class TxtParserTest` |
| **Build Debug APK** | `just build` | Rebuilds Web assets and packages Debug APK (`./gradlew assembleDebug`) |
| **Install & Relaunch** | `just run` | Builds assets, installs debug APK to connected device, and launches `MainActivity` |

---

## 4. Architecture Invariants & Standards

Every contribution must respect the core invariants defined in [`AGENTS.md`](AGENTS.md) and [`docs/architecture/overview.md`](docs/architecture/overview.md):

1. **Unidirectional Dependency Flow**:
   - `UI Layer` (`ui/`) -> `Domain Layer` (`domain/`) -> `Data Layer` (`data/`).
   - Domain layer is **100% pure Kotlin** with zero Android Framework imports (`Context`, `Bitmap`, `View`).
   - UI and ViewModels must **never** touch Room DAOs or execute raw file I/O directly; route all operations through repositories.
2. **SAF Sandboxing Invariant**:
   - External SAF streams must be copied to app-private storage (`context.filesDir/books/{uuid}.*`) during import before parsing.
3. **Terminal Structured HTML Invariant**:
   - Ingestion parsers (`TxtParser`, `EpubChapterPipeline`) must deliver pre-structured, render-ready `<section class="mr-chapter">` HTML directly. No intermediate AST reconstruction on the client stage.
4. **State Single Source of Truth**:
   - Reading progress and position belong strictly to ViewModel / Room. The Web Reader canvas reports positions to native code and never maintains independent persistent state.
5. **No Split-Brain or Unbounded Handshakes**:
   - Cross-boundary communication must use monotonic generation epochs and watchdogs with coroutine timeouts.

---

## 5. Coding Conventions & Quality

### Kotlin & Compose Standards

- **Top-Down File Organization**: Place highest abstractions, public Composables, and interfaces at the top; implementation details, math helpers, and private extensions at the bottom.
- **KDoc Discipline**:
  - High-signal comments only (explaining non-obvious constraints, physics rationale, or concurrency contracts).
  - Do not write boilerplate `@param` tags or restate obvious method signatures.
- **Design Tokens**: Never hardcode colors (`Color(0xFF...)`) or arbitrary paddings; always resolve via `MaterialTheme.colorScheme` and design tokens.
- **Internationalization (i18n)**: All user-facing strings must use string resources (`R.string.*`) synchronized across `values/`, `values-zh-rCN/`, and `values-ja/`. Follow [`.agents/skills/i18n-advisor/SKILL.md`](.agents/skills/i18n-advisor/SKILL.md) for UX copy and token conventions.

### Commit Message Guidelines

Aperire follows the [Conventional Commits](https://www.conventionalcommits.org/) specification:

```text
<type>(<scope>): <short imperative summary>

[optional body explaining WHY, not WHAT]
```

**Common types**:
- `feat`: A new feature or user-facing capability.
- `fix`: A bug fix.
- `perf`: Performance improvement (e.g. jank reduction, memory optimization).
- `refactor`: Code change that neither fixes a bug nor adds a feature.
- `docs`: Documentation updates.
- `test`: Adding or correcting tests.
- `chore`: Build system, dependencies, or configuration changes.

**Examples**:
- `feat(ui/history): redesign history screen into botanical zine layout`
- `fix(data/parser): resolve regex chapter split on double whitespace titles`
- `refactor(ui/reader): streamline typography controls and panel layout`

---

## 6. Pull Request Process

1. **Create a Topic Branch**: Branch off `main` with an appropriate prefix (`feature/`, `bugfix/`).
2. **Implement & Validate**:
   - Run `just check` to verify static compilation.
   - Run `just test-web` and `just check-web` if modifying `web-reader/`.
   - Run relevant unit tests (`just test-class <Name>` or `just test`).
3. **Ensure Clean History**: Rebase against the latest `main`. Squash noisy checkpoint commits into logical, well-described commits.
4. **Submit PR**: Provide a clear summary of changes, rationale, and manual test steps completed.

---

## 7. Release & Packaging Commands

For maintainers producing release artifacts:

```bash
# 1. Ensure latest minified Web Reader bundle
just build-web

# 2. Build Release APK (requires keystore.properties or uses debug fallback)
./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release.apk

# 3. Build Google Play Bundle (AAB)
./gradlew bundleRelease
# Output: app/build/outputs/bundle/release/app-release.aab
```
