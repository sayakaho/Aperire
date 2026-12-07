# Changelog

All notable changes to **Aperire** are documented in this file. Subsequent releases after `0.1.0` are generated automatically by [release-please](https://github.com/googleapis/release-please).

This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.1.1](https://github.com/sayakaho/Aperire/compare/v0.1.0...v0.1.1) (2026-12-07)


### Features

* **cloud:** support dual-mode Google Drive scopes and configurable personal releases ([2f748e8](https://github.com/sayakaho/Aperire/commit/2f748e8793a2617ac62ee38d83dc629dfb40d8f3))
* **library:** add long-press drag-to-select for bookshelf ([9f85aa9](https://github.com/sayakaho/Aperire/commit/9f85aa9a40174595d7ed689eea3422ee53503e83))
* **library:** route batch local book imports through transfer queue ([8e9e7ca](https://github.com/sayakaho/Aperire/commit/8e9e7ca0f1cdfa1cb64d966dd8e37ca0f6657dcf))


### Bug Fixes

* **cloud:** use GetSignInWithGoogleOption for explicit Google sign-in ([d84fa1d](https://github.com/sayakaho/Aperire/commit/d84fa1d0629ccb654865c7ee3228e34ec8e94bdf))
* **cloud:** validate and use GoogleIdTokenCredential email for account profile ([299fb50](https://github.com/sayakaho/Aperire/commit/299fb505fc327318e4591ec03b8f3392b2c02d16))
* **epub:** support XML namespace prefixes in OPF, container, NCX, and nav parsing ([d2b6909](https://github.com/sayakaho/Aperire/commit/d2b6909261f2cb7e28e59a02b29c957a5e159162))

## [0.1.0] - 2026-12-07

Initial public release of **Aperire** — a local-first `EPUB`, `MOBI`, `AZW3` & `TXT` reader for Android built with Jetpack Compose, Material 3 Expressive, and a unified TypeScript reading stage.

### Features

- **Unified Web Reading Engine**: Render `EPUB`, `MOBI`, `AZW3`, and `TXT` books inside a persistent TypeScript reading stage (`web-reader`) with paged, continuous vertical scroll, and vertical-RTL layouts.
- **Reading & Study Tools**: Hierarchical TOC tree, illustration gallery, full-text search, bookmarks, text selection actions (copy, search, share, read aloud, and system text actions), right-margin jump trail rail, system Text-to-Speech (TTS), auto page-turn, and Simplified/Traditional Chinese script conversion.
- **Material 3 Expressive UI & Adaptive Layouts**: Dynamic color theming (`material-kolor`), curated light/dark/OLED palettes, custom theme creation, custom font import (`TTF`/`OTF`), Sora-powered custom CSS editor, predictive back, and adaptive medium/expanded screen layouts.
- **Library, Import & Statistics**: Local folder scanning, external **Open with** / **Share** import (`ACTION_VIEW` / `ACTION_SEND`), custom categories and auto-rules, natural & filename sorting, reading history timeline, and reading statistics.
- **Backup & Cloud Sync**: Per-book storage inspector, scheduled local backups (`.aperire`), and optional **Google Drive**, **OneDrive**, **WebDAV**, and **S3-compatible storage** progress sync and cloud directory transfers.
- **Multilingual Support**: English, Simplified Chinese (`zh-rCN`), and Japanese (`ja`).
