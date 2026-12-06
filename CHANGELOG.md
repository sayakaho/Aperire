# Changelog

All notable changes to **Aperire** are documented in this file. Subsequent releases after `0.1.0` are generated automatically by [release-please](https://github.com/googleapis/release-please).

This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.1.0] - Unreleased

Initial public release of **Aperire** — a local-first `EPUB`, `MOBI`, `AZW3` & `TXT` reader for Android built with Jetpack Compose, Material 3 Expressive, and a unified TypeScript reading stage.

### Features

- **Unified Web Reading Engine**: Render `EPUB`, `MOBI`, `AZW3`, and `TXT` books inside a persistent TypeScript reading stage (`web-reader`) with paged, continuous vertical scroll, and vertical-RTL layouts.
- **Reading & Study Tools**: Hierarchical TOC tree, illustration gallery, full-text search, bookmarks, text selection actions (copy, search, share, read aloud, and system text actions), right-margin jump trail rail, system Text-to-Speech (TTS), auto page-turn, and Simplified/Traditional Chinese script conversion.
- **Material 3 Expressive UI & Adaptive Layouts**: Dynamic color theming (`material-kolor`), curated light/dark/OLED palettes, custom theme creation, custom font import (`TTF`/`OTF`), Sora-powered custom CSS editor, predictive back, and adaptive medium/expanded screen layouts.
- **Library, Import & Statistics**: Local folder scanning, external **Open with** / **Share** import (`ACTION_VIEW` / `ACTION_SEND`), custom categories and auto-rules, natural & filename sorting, reading history timeline, and reading statistics.
- **Backup & Cloud Sync**: Per-book storage inspector, scheduled local backups (`.aperire`), and optional **Google Drive**, **OneDrive**, **WebDAV**, and **S3-compatible storage** progress sync and cloud directory transfers.
- **Multilingual Support**: English, Simplified Chinese (`zh-rCN`), and Japanese (`ja`).
