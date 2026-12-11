# Aperire Documentation Portal

Welcome to the **Aperire** technical documentation. This portal provides an exhaustive reference to the system architecture, core subsystem designs, and structural invariants across the Kotlin and TypeScript layers.

---

## Documentation Index

### 1. Architecture

Core subsystem designs, lifecycle contracts, and structural invariants across the Kotlin and TypeScript layers:

- [**System Overview**](architecture/overview.md) — High-level architecture, dependency rules, layered contracts, and subsystem roles.
- [**Directory Structure**](architecture/directory-structure.md) — Codebase package topology, package responsibilities, and placement decision tree.
- [**Web Reader Engine**](architecture/web-reader-engine.md) — Unified TypeScript reading canvas, virtualized WebView lifecycle, two-tier `ChapterCache`, online streaming chapters, and monotonic generation epochs.
- [**Extension Engine**](architecture/extensions.md) — Neutral TypeScript Extension SDK, user-managed external HTTPS repositories, sandboxed QuickJS runtime, domain-whitelisted HTTP bridge, Keystore-encrypted WebView cookies, and EPUB3 offline caching.
- [**TXT Pipeline**](architecture/txt-pipeline.md) — Charset sniffing, regex chapter chunking, O(1) byte offset seeking, and terminal structured HTML generation.
- [**Data Persistence & Database Architecture**](architecture/data-persistence.md) — 14-table Room ER diagram (including remote book bindings and chapter cache), schema specifications, companion table partitioning (`book_manifests`), and dual-track progress.
- [**Cloud Synchronization & Convergence**](architecture/cloud-sync.md) — Multi-device convergence protocol, clock-drift guarded LWW, idempotent annotation merging, and Google Drive / OneDrive / WebDAV / S3-compatible gateways.

---

## Meta Documents

- [**README**](../README.md) — Project overview, feature showcase, and quick start.
- [**AGENTS.md**](../AGENTS.md) — AI coding agent rules, architectural invariants, and verification boundaries.
- [**CONTRIBUTING.md**](../.github/CONTRIBUTING.md) — Contribution workflow, code conventions, and pull request procedures.
