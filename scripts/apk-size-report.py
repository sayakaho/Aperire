#!/usr/bin/env python3
"""Emit a concise Markdown APK size & composition breakdown for GitHub Step Summary."""

from __future__ import annotations

import argparse
import os
import sys
import zipfile
from collections import defaultdict


CATEGORIES = (
    "DEX",
    "Resources & Manifest",
    "Web Reader Assets",
    "Other Assets",
    "Native Libraries",
    "Kotlin / META-INF / Other",
)


def classify(name: str) -> str:
    if name.endswith(".dex"):
        return "DEX"
    if name == "resources.arsc" or name == "AndroidManifest.xml" or name.startswith("res/"):
        return "Resources & Manifest"
    if name.startswith("assets/reader/"):
        return "Web Reader Assets"
    if name.startswith("assets/"):
        return "Other Assets"
    if name.startswith("lib/"):
        return "Native Libraries"
    return "Kotlin / META-INF / Other"


def fmt_size(num_bytes: int) -> str:
    if num_bytes >= 1024 * 1024:
        return f"{num_bytes / (1024 * 1024):.2f} MB"
    if num_bytes >= 1024:
        return f"{num_bytes / 1024:.1f} KB"
    return f"{num_bytes} B"


def build_report(apk_path: str, title: str) -> str:
    total_apk_bytes = os.path.getsize(apk_path)
    compressed_by_cat: dict[str, int] = defaultdict(int)
    raw_by_cat: dict[str, int] = defaultdict(int)
    entries: list[tuple[int, int, str]] = []

    with zipfile.ZipFile(apk_path, "r") as zf:
        for info in zf.infolist():
            if info.is_dir():
                continue
            cat = classify(info.filename)
            compressed_by_cat[cat] += info.compress_size
            raw_by_cat[cat] += info.file_size
            entries.append((info.compress_size, info.file_size, info.filename))

    total_compressed = sum(compressed_by_cat.values()) or 1
    lines = [
        f"### {title}",
        "",
        f"- **File**: `{os.path.basename(apk_path)}`",
        f"- **Total APK Size**: **{fmt_size(total_apk_bytes)}** (`{total_apk_bytes:,}` bytes)",
        "",
        "| Category | Compressed | Uncompressed | Share |",
        "| :--- | ---: | ---: | ---: |",
    ]
    for cat in CATEGORIES:
        comp = compressed_by_cat[cat]
        raw = raw_by_cat[cat]
        if comp == 0 and raw == 0:
            continue
        pct = (comp / total_compressed) * 100.0
        lines.append(f"| {cat} | {fmt_size(comp)} | {fmt_size(raw)} | {pct:.1f}% |")

    entries.sort(key=lambda item: item[0], reverse=True)
    top_entries = entries[:5]
    if top_entries:
        lines.extend(
            [
                "",
                "<details>",
                "<summary>Top 5 largest entries in APK</summary>",
                "",
                "| Entry | Compressed | Uncompressed |",
                "| :--- | ---: | ---: |",
            ]
        )
        for comp, raw, name in top_entries:
            lines.append(f"| `{name}` | {fmt_size(comp)} | {fmt_size(raw)} |")
        lines.append("</details>")

    lines.append("")
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate Markdown APK size breakdown.")
    parser.add_argument("apk_path", help="Path to the .apk file")
    parser.add_argument("--title", default="Release APK Size Breakdown", help="Markdown section title")
    args = parser.parse_args()

    if not os.path.isfile(args.apk_path):
        print(f"APK not found: {args.apk_path}", file=sys.stderr)
        return 1

    print(build_report(args.apk_path, args.title))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
