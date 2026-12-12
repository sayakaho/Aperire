#!/usr/bin/env bun
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { basename, join, resolve } from "node:path";

interface IconEntry {
  symbol: string;
  fill?: boolean;
  autoMirror?: boolean;
  svgPath?: string;
}

interface IconManifest {
  style: string;
  weight: number;
  opticalSize: number;
  icons: Record<string, IconEntry>;
}

interface ParsedSvg {
  minX: number;
  minY: number;
  width: number;
  height: number;
  paths: Array<{ d: string; evenOdd: boolean }>;
}

const REPO_ROOT = resolve(import.meta.dir, "..");
const MANIFEST_PATH = join(REPO_ROOT, "scripts", "icons-manifest.json");
const ICONS_PACKAGE = "com.dollchestra.aperire.ui.designsystem.icons";
const SYMBOLS_PACKAGE = `${ICONS_PACKAGE}.symbols`;
const ICONS_DIR = join(
  REPO_ROOT,
  "core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/icons",
);
const SYMBOLS_DIR = join(ICONS_DIR, "symbols");
const APERIRE_ICONS_FILE = join(ICONS_DIR, "AperireIcons.kt");
const SOURCE_DIRS = [
  join(REPO_ROOT, "app/src"),
  join(REPO_ROOT, "core/designsystem/src"),
];

function loadManifest(): IconManifest {
  return JSON.parse(readFileSync(MANIFEST_PATH, "utf8")) as IconManifest;
}

function saveManifest(manifest: IconManifest): void {
  const sortedIcons: Record<string, IconEntry> = {};
  for (const key of Object.keys(manifest.icons).sort()) {
    const entry = manifest.icons[key];
    const clean: IconEntry = { symbol: entry.symbol };
    if (entry.fill) clean.fill = true;
    if (entry.autoMirror) clean.autoMirror = true;
    if (entry.svgPath) clean.svgPath = entry.svgPath;
    sortedIcons[key] = clean;
  }
  const normalized: IconManifest = {
    style: manifest.style,
    weight: manifest.weight,
    opticalSize: manifest.opticalSize,
    icons: sortedIcons,
  };
  writeFileSync(MANIFEST_PATH, `${JSON.stringify(normalized, null, 2)}\n`, "utf8");
}

function toPascalCase(snake: string): string {
  return snake
    .split(/[_\-\s]+/)
    .filter(Boolean)
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join("");
}

function formatFloat(value: number): string {
  const rounded = Math.abs(value) < 1e-6 ? 0 : Math.round(value * 1000) / 1000;
  return Number.isInteger(rounded) ? `${rounded}f` : `${rounded}f`;
}

function buildSymbolUrl(manifest: IconManifest, entry: IconEntry): string {
  const variant = entry.fill ? "fill1" : "default";
  return `https://fonts.gstatic.com/s/i/short-term/release/${manifest.style}/${entry.symbol}/${variant}/${manifest.opticalSize}px.svg`;
}

async function fetchSvg(manifest: IconManifest, entry: IconEntry): Promise<string> {
  if (entry.svgPath) {
    return readFileSync(resolve(REPO_ROOT, entry.svgPath), "utf8");
  }
  const url = buildSymbolUrl(manifest, entry);
  const response = await fetch(url);
  if (!response.ok) {
    throw new Error(`Failed to fetch ${entry.symbol} (${response.status}): ${url}`);
  }
  return await response.text();
}

function parseSvg(svgText: string, iconName: string): ParsedSvg {
  const viewBoxMatch = svgText.match(/viewBox="([^"]+)"/);
  if (!viewBoxMatch) {
    throw new Error(`Missing viewBox in SVG for ${iconName}`);
  }
  const vb = viewBoxMatch[1].trim().split(/[\s,]+/).map(Number);
  if (vb.length !== 4 || vb.some(Number.isNaN)) {
    throw new Error(`Invalid viewBox "${viewBoxMatch[1]}" for ${iconName}`);
  }
  const [minX, minY, width, height] = vb;

  const paths: Array<{ d: string; evenOdd: boolean }> = [];
  const pathTagRegex = /<path\b[^>]*>/g;
  for (const match of svgText.matchAll(pathTagRegex)) {
    const tag = match[0];
    const dMatch = tag.match(/\bd="([^"]+)"/);
    if (!dMatch) continue;
    const evenOdd = /fill-rule="evenodd"/i.test(tag);
    paths.push({ d: dMatch[1], evenOdd });
  }
  if (paths.length === 0) {
    throw new Error(`No <path> found in SVG for ${iconName}`);
  }

  return { minX, minY, width, height, paths };
}

class PathScanner {
  private index = 0;

  constructor(private readonly input: string) {}

  skipSeparators(): void {
    while (this.index < this.input.length) {
      const ch = this.input[this.index];
      if (ch === " " || ch === "\t" || ch === "\n" || ch === "\r" || ch === ",") {
        this.index++;
      } else {
        break;
      }
    }
  }

  hasMore(): boolean {
    this.skipSeparators();
    return this.index < this.input.length;
  }

  peek(): string {
    this.skipSeparators();
    return this.input[this.index] ?? "";
  }

  readCommand(): string {
    this.skipSeparators();
    const ch = this.input[this.index];
    if (!/[A-Za-z]/.test(ch ?? "")) {
      throw new Error(`Expected path command at ${this.index} in "${this.input}"`);
    }
    this.index++;
    return ch;
  }

  hasNumberNext(): boolean {
    this.skipSeparators();
    if (this.index >= this.input.length) return false;
    const ch = this.input[this.index];
    return ch === "+" || ch === "-" || ch === "." || (ch >= "0" && ch <= "9");
  }

  readNumber(): number {
    this.skipSeparators();
    const slice = this.input.slice(this.index);
    const match = slice.match(/^[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?/);
    if (!match) {
      throw new Error(`Expected number at ${this.index} ("${slice.slice(0, 20)}")`);
    }
    this.index += match[0].length;
    return Number(match[0]);
  }

  readFlag(): boolean {
    this.skipSeparators();
    const ch = this.input[this.index];
    if (ch !== "0" && ch !== "1") {
      throw new Error(`Expected arc flag 0/1 at ${this.index} (got "${ch}")`);
    }
    this.index++;
    return ch === "1";
  }
}

function convertPathToKotlinCalls(
  d: string,
  offsetX: number,
  offsetY: number,
  viewportWidth: number,
  viewportHeight: number,
  iconName: string,
): string[] {
  const scanner = new PathScanner(d);
  const lines: string[] = [];
  let cx = 0;
  let cy = 0;
  let startX = 0;
  let startY = 0;
  let isFirstCommand = true;

  const assertInBounds = (x: number, y: number) => {
    const margin = Math.max(viewportWidth, viewportHeight) * 0.2;
    if (
      x < -margin ||
      x > viewportWidth + margin ||
      y < -margin ||
      y > viewportHeight + margin
    ) {
      throw new Error(
        `Out-of-bounds point (${x}, ${y}) for ${iconName} in ${viewportWidth}x${viewportHeight}`,
      );
    }
  };

  while (scanner.hasMore()) {
    const cmd = scanner.readCommand();

    if (cmd === "Z" || cmd === "z") {
      lines.push("close()");
      cx = startX;
      cy = startY;
      isFirstCommand = false;
      continue;
    }

    let firstPair = true;
    do {
      switch (cmd) {
        case "M": {
          const x = scanner.readNumber() + offsetX;
          const y = scanner.readNumber() + offsetY;
          if (firstPair) {
            lines.push(`moveTo(${formatFloat(x)}, ${formatFloat(y)})`);
            startX = x;
            startY = y;
          } else {
            lines.push(`lineTo(${formatFloat(x)}, ${formatFloat(y)})`);
          }
          cx = x;
          cy = y;
          assertInBounds(cx, cy);
          break;
        }
        case "m": {
          const rawX = scanner.readNumber();
          const rawY = scanner.readNumber();
          if (firstPair && isFirstCommand) {
            const x = rawX + offsetX;
            const y = rawY + offsetY;
            lines.push(`moveTo(${formatFloat(x)}, ${formatFloat(y)})`);
            cx = x;
            cy = y;
            startX = x;
            startY = y;
          } else if (firstPair) {
            lines.push(`moveToRelative(${formatFloat(rawX)}, ${formatFloat(rawY)})`);
            cx += rawX;
            cy += rawY;
            startX = cx;
            startY = cy;
          } else {
            lines.push(`lineToRelative(${formatFloat(rawX)}, ${formatFloat(rawY)})`);
            cx += rawX;
            cy += rawY;
          }
          assertInBounds(cx, cy);
          break;
        }
        case "L": {
          const x = scanner.readNumber() + offsetX;
          const y = scanner.readNumber() + offsetY;
          lines.push(`lineTo(${formatFloat(x)}, ${formatFloat(y)})`);
          cx = x;
          cy = y;
          assertInBounds(cx, cy);
          break;
        }
        case "l": {
          const dx = scanner.readNumber();
          const dy = scanner.readNumber();
          lines.push(`lineToRelative(${formatFloat(dx)}, ${formatFloat(dy)})`);
          cx += dx;
          cy += dy;
          assertInBounds(cx, cy);
          break;
        }
        case "H": {
          const x = scanner.readNumber() + offsetX;
          lines.push(`horizontalLineTo(${formatFloat(x)})`);
          cx = x;
          assertInBounds(cx, cy);
          break;
        }
        case "h": {
          const dx = scanner.readNumber();
          lines.push(`horizontalLineToRelative(${formatFloat(dx)})`);
          cx += dx;
          assertInBounds(cx, cy);
          break;
        }
        case "V": {
          const y = scanner.readNumber() + offsetY;
          lines.push(`verticalLineTo(${formatFloat(y)})`);
          cy = y;
          assertInBounds(cx, cy);
          break;
        }
        case "v": {
          const dy = scanner.readNumber();
          lines.push(`verticalLineToRelative(${formatFloat(dy)})`);
          cy += dy;
          assertInBounds(cx, cy);
          break;
        }
        case "C": {
          const x1 = scanner.readNumber() + offsetX;
          const y1 = scanner.readNumber() + offsetY;
          const x2 = scanner.readNumber() + offsetX;
          const y2 = scanner.readNumber() + offsetY;
          const x3 = scanner.readNumber() + offsetX;
          const y3 = scanner.readNumber() + offsetY;
          lines.push(
            `curveTo(${formatFloat(x1)}, ${formatFloat(y1)}, ${formatFloat(x2)}, ${formatFloat(y2)}, ${formatFloat(x3)}, ${formatFloat(y3)})`,
          );
          cx = x3;
          cy = y3;
          assertInBounds(cx, cy);
          break;
        }
        case "c": {
          const dx1 = scanner.readNumber();
          const dy1 = scanner.readNumber();
          const dx2 = scanner.readNumber();
          const dy2 = scanner.readNumber();
          const dx3 = scanner.readNumber();
          const dy3 = scanner.readNumber();
          lines.push(
            `curveToRelative(${formatFloat(dx1)}, ${formatFloat(dy1)}, ${formatFloat(dx2)}, ${formatFloat(dy2)}, ${formatFloat(dx3)}, ${formatFloat(dy3)})`,
          );
          cx += dx3;
          cy += dy3;
          assertInBounds(cx, cy);
          break;
        }
        case "S": {
          const x1 = scanner.readNumber() + offsetX;
          const y1 = scanner.readNumber() + offsetY;
          const x2 = scanner.readNumber() + offsetX;
          const y2 = scanner.readNumber() + offsetY;
          lines.push(
            `reflectiveCurveTo(${formatFloat(x1)}, ${formatFloat(y1)}, ${formatFloat(x2)}, ${formatFloat(y2)})`,
          );
          cx = x2;
          cy = y2;
          assertInBounds(cx, cy);
          break;
        }
        case "s": {
          const dx1 = scanner.readNumber();
          const dy1 = scanner.readNumber();
          const dx2 = scanner.readNumber();
          const dy2 = scanner.readNumber();
          lines.push(
            `reflectiveCurveToRelative(${formatFloat(dx1)}, ${formatFloat(dy1)}, ${formatFloat(dx2)}, ${formatFloat(dy2)})`,
          );
          cx += dx2;
          cy += dy2;
          assertInBounds(cx, cy);
          break;
        }
        case "Q": {
          const x1 = scanner.readNumber() + offsetX;
          const y1 = scanner.readNumber() + offsetY;
          const x2 = scanner.readNumber() + offsetX;
          const y2 = scanner.readNumber() + offsetY;
          lines.push(
            `quadTo(${formatFloat(x1)}, ${formatFloat(y1)}, ${formatFloat(x2)}, ${formatFloat(y2)})`,
          );
          cx = x2;
          cy = y2;
          assertInBounds(cx, cy);
          break;
        }
        case "q": {
          const dx1 = scanner.readNumber();
          const dy1 = scanner.readNumber();
          const dx2 = scanner.readNumber();
          const dy2 = scanner.readNumber();
          lines.push(
            `quadToRelative(${formatFloat(dx1)}, ${formatFloat(dy1)}, ${formatFloat(dx2)}, ${formatFloat(dy2)})`,
          );
          cx += dx2;
          cy += dy2;
          assertInBounds(cx, cy);
          break;
        }
        case "T": {
          const x = scanner.readNumber() + offsetX;
          const y = scanner.readNumber() + offsetY;
          lines.push(`reflectiveQuadTo(${formatFloat(x)}, ${formatFloat(y)})`);
          cx = x;
          cy = y;
          assertInBounds(cx, cy);
          break;
        }
        case "t": {
          const dx = scanner.readNumber();
          const dy = scanner.readNumber();
          lines.push(`reflectiveQuadToRelative(${formatFloat(dx)}, ${formatFloat(dy)})`);
          cx += dx;
          cy += dy;
          assertInBounds(cx, cy);
          break;
        }
        case "A": {
          const rx = scanner.readNumber();
          const ry = scanner.readNumber();
          const theta = scanner.readNumber();
          const isMoreThanHalf = scanner.readFlag();
          const isPositiveArc = scanner.readFlag();
          const x = scanner.readNumber() + offsetX;
          const y = scanner.readNumber() + offsetY;
          lines.push(
            `arcTo(${formatFloat(rx)}, ${formatFloat(ry)}, ${formatFloat(theta)}, ${isMoreThanHalf}, ${isPositiveArc}, ${formatFloat(x)}, ${formatFloat(y)})`,
          );
          cx = x;
          cy = y;
          assertInBounds(cx, cy);
          break;
        }
        case "a": {
          const rx = scanner.readNumber();
          const ry = scanner.readNumber();
          const theta = scanner.readNumber();
          const isMoreThanHalf = scanner.readFlag();
          const isPositiveArc = scanner.readFlag();
          const dx = scanner.readNumber();
          const dy = scanner.readNumber();
          lines.push(
            `arcToRelative(${formatFloat(rx)}, ${formatFloat(ry)}, ${formatFloat(theta)}, ${isMoreThanHalf}, ${isPositiveArc}, ${formatFloat(dx)}, ${formatFloat(dy)})`,
          );
          cx += dx;
          cy += dy;
          assertInBounds(cx, cy);
          break;
        }
        default:
          throw new Error(`Unsupported SVG path command "${cmd}" in ${iconName}`);
      }
      firstPair = false;
      isFirstCommand = false;
    } while (scanner.hasNumberNext());
  }

  return lines;
}

function generateSymbolKotlin(name: string, entry: IconEntry, svg: ParsedSvg): string {
  const offsetX = -svg.minX;
  const offsetY = -svg.minY;
  const args: string[] = [`name = "${name}"`];
  if (entry.autoMirror) args.push("autoMirror = true");
  if (svg.width !== 960) args.push(`viewportWidth = ${formatFloat(svg.width)}`);
  if (svg.height !== 960) args.push(`viewportHeight = ${formatFloat(svg.height)}`);

  if (svg.paths.length === 1 && !svg.paths[0].evenOdd) {
    const calls = convertPathToKotlinCalls(
      svg.paths[0].d,
      offsetX,
      offsetY,
      svg.width,
      svg.height,
      name,
    );
    const body = calls.map((line) => `        ${line}`).join("\n");
    return [
      "// Generated by scripts/icons.ts from Material Symbols Rounded (Weight 400). Do not edit manually.",
      `package ${SYMBOLS_PACKAGE}`,
      "",
      "import androidx.compose.ui.graphics.vector.ImageVector",
      `import ${ICONS_PACKAGE}.materialSymbol`,
      "",
      "private var cached: ImageVector? = null",
      "",
      `internal fun getSymbol${name}(): ImageVector =`,
      `    cached ?: materialSymbol(${args.join(", ")}) {`,
      body,
      "    }.also { cached = it }",
      "",
    ].join("\n");
  }

  const pathBlocks = svg.paths.map((p) => {
    const calls = convertPathToKotlinCalls(
      p.d,
      offsetX,
      offsetY,
      svg.width,
      svg.height,
      name,
    );
    const fillArg = p.evenOdd ? "evenOdd = true" : "";
    const inner = calls.map((line) => `            ${line}`).join("\n");
    return `        symbolPath(${fillArg}) {\n${inner}\n        }`;
  });

  return [
    "// Generated by scripts/icons.ts from Material Symbols Rounded (Weight 400). Do not edit manually.",
    `package ${SYMBOLS_PACKAGE}`,
    "",
    "import androidx.compose.ui.graphics.vector.ImageVector",
    `import ${ICONS_PACKAGE}.multiPathMaterialSymbol`,
    `import ${ICONS_PACKAGE}.symbolPath`,
    "",
    "private var cached: ImageVector? = null",
    "",
    `internal fun getSymbol${name}(): ImageVector =`,
    `    cached ?: multiPathMaterialSymbol(${args.join(", ")}) {`,
    pathBlocks.join("\n"),
    "    }.also { cached = it }",
    "",
  ].join("\n");
}

function generateIndexKotlin(iconNames: string[]): string {
  const symbolImports = iconNames
    .map((name) => `import ${SYMBOLS_PACKAGE}.getSymbol${name}`)
    .join("\n");
  const props = iconNames
    .map((name) => `    val ${name}: ImageVector get() = getSymbol${name}()`)
    .join("\n");

  return [
    "// Generated by scripts/icons.ts from scripts/icons-manifest.json. Do not edit manually.",
    `package ${ICONS_PACKAGE}`,
    "",
    "import androidx.compose.ui.graphics.Color",
    "import androidx.compose.ui.graphics.PathFillType",
    "import androidx.compose.ui.graphics.SolidColor",
    "import androidx.compose.ui.graphics.StrokeCap",
    "import androidx.compose.ui.graphics.StrokeJoin",
    "import androidx.compose.ui.graphics.vector.ImageVector",
    "import androidx.compose.ui.graphics.vector.PathBuilder",
    "import androidx.compose.ui.graphics.vector.path",
    "import androidx.compose.ui.unit.dp",
    symbolImports,
    "",
    "object AperireIcons {",
    props,
    "}",
    "",
    "internal inline fun materialSymbol(",
    "    name: String,",
    "    autoMirror: Boolean = false,",
    "    viewportWidth: Float = 960f,",
    "    viewportHeight: Float = 960f,",
    "    pathBlock: PathBuilder.() -> Unit,",
    "): ImageVector = ImageVector.Builder(",
    '    name = "AperireIcons.$name",',
    "    defaultWidth = 24.dp,",
    "    defaultHeight = 24.dp,",
    "    viewportWidth = viewportWidth,",
    "    viewportHeight = viewportHeight,",
    "    autoMirror = autoMirror,",
    ").apply {",
    "    symbolPath(pathBlock = pathBlock)",
    "}.build()",
    "",
    "internal inline fun multiPathMaterialSymbol(",
    "    name: String,",
    "    autoMirror: Boolean = false,",
    "    viewportWidth: Float = 960f,",
    "    viewportHeight: Float = 960f,",
    "    block: ImageVector.Builder.() -> Unit,",
    "): ImageVector = ImageVector.Builder(",
    '    name = "AperireIcons.$name",',
    "    defaultWidth = 24.dp,",
    "    defaultHeight = 24.dp,",
    "    viewportWidth = viewportWidth,",
    "    viewportHeight = viewportHeight,",
    "    autoMirror = autoMirror,",
    ").apply(block).build()",
    "",
    "internal inline fun ImageVector.Builder.symbolPath(",
    "    evenOdd: Boolean = false,",
    "    pathBlock: PathBuilder.() -> Unit,",
    ") {",
    "    path(",
    "        fill = SolidColor(Color.Black),",
    "        fillAlpha = 1.0f,",
    "        stroke = null,",
    "        strokeAlpha = 1.0f,",
    "        strokeLineWidth = 1.0f,",
    "        strokeLineCap = StrokeCap.Butt,",
    "        strokeLineJoin = StrokeJoin.Bevel,",
    "        strokeLineMiter = 1.0f,",
    "        pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,",
    "        pathBuilder = pathBlock,",
    "    )",
    "}",
    "",
  ].join("\n");
}

async function syncIcons(targetNames?: string[]): Promise<void> {
  const manifest = loadManifest();
  mkdirSync(SYMBOLS_DIR, { recursive: true });

  const allNames = Object.keys(manifest.icons).sort();
  const toGenerate = targetNames ?? allNames;

  let nextIdx = 0;
  const concurrency = 16;
  const errors: string[] = [];

  async function worker() {
    while (nextIdx < toGenerate.length) {
      const name = toGenerate[nextIdx++];
      const entry = manifest.icons[name];
      if (!entry) {
        errors.push(`Icon "${name}" not found in manifest`);
        continue;
      }
      try {
        const svgText = await fetchSvg(manifest, entry);
        const parsed = parseSvg(svgText, name);
        const kt = generateSymbolKotlin(name, entry, parsed);
        writeFileSync(join(SYMBOLS_DIR, `${name}.kt`), kt, "utf8");
      } catch (err) {
        errors.push(`${name}: ${err instanceof Error ? err.message : String(err)}`);
      }
    }
  }

  await Promise.all(Array.from({ length: Math.min(concurrency, toGenerate.length) }, worker));

  if (errors.length > 0) {
    console.error("Errors during icon generation:\n" + errors.join("\n"));
    process.exit(1);
  }

  // Remove orphaned generated files when doing a full sync or after removal
  const expectedFiles = new Set(allNames.map((n) => `${n}.kt`));
  if (existsSync(SYMBOLS_DIR)) {
    for (const file of readdirSync(SYMBOLS_DIR)) {
      if (file.endsWith(".kt") && !expectedFiles.has(file)) {
        rmSync(join(SYMBOLS_DIR, file));
      }
    }
  }

  writeFileSync(APERIRE_ICONS_FILE, generateIndexKotlin(allNames), "utf8");
  console.log(`Synced ${toGenerate.length} icon(s). Total in AperireIcons: ${allNames.length}.`);
}

function collectKtFiles(dir: string, out: string[] = []): string[] {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = join(dir, entry.name);
    if (entry.isDirectory()) {
      if (full === SYMBOLS_DIR) continue;
      collectKtFiles(full, out);
    } else if (entry.name.endsWith(".kt") && full !== APERIRE_ICONS_FILE) {
      out.push(full);
    }
  }
  return out;
}

function checkIcons(): void {
  const manifest = loadManifest();
  const manifestNames = Object.keys(manifest.icons).sort();
  const manifestSet = new Set(manifestNames);

  const missingFiles = manifestNames.filter((name) => !existsSync(join(SYMBOLS_DIR, `${name}.kt`)));
  const extraFiles = existsSync(SYMBOLS_DIR)
    ? readdirSync(SYMBOLS_DIR)
        .filter((f) => f.endsWith(".kt") && !manifestSet.has(basename(f, ".kt")))
    : [];

  const used = new Set<string>();
  const refRegex = /\bAperireIcons\.([A-Z][A-Za-z0-9_]*)\b/g;
  for (const srcDir of SOURCE_DIRS) {
    if (!existsSync(srcDir)) continue;
    for (const file of collectKtFiles(srcDir)) {
      const content = readFileSync(file, "utf8");
      for (const match of content.matchAll(refRegex)) {
        used.add(match[1]);
      }
    }
  }

  const unused = manifestNames.filter((name) => !used.has(name));
  const unknown = [...used].filter((name) => !manifestSet.has(name)).sort();

  let hasError = false;
  if (missingFiles.length > 0) {
    console.error(`Missing generated files (${missingFiles.length}): ${missingFiles.join(", ")}`);
    hasError = true;
  }
  if (extraFiles.length > 0) {
    console.error(`Orphan generated files (${extraFiles.length}): ${extraFiles.join(", ")}`);
    hasError = true;
  }
  if (unknown.length > 0) {
    console.error(`Referenced but missing in manifest (${unknown.length}): ${unknown.join(", ")}`);
    hasError = true;
  }
  if (unused.length > 0) {
    console.error(`Unused icons in manifest (${unused.length}): ${unused.join(", ")}`);
    hasError = true;
  }

  if (hasError) {
    process.exit(1);
  }
  console.log(`OK: All ${manifestNames.length} AperireIcons are generated and referenced.`);
}

async function addIcon(args: string[]): Promise<void> {
  const symbol = args.find((a) => !a.startsWith("--"));
  if (!symbol) {
    console.error(
      "Usage: bun run scripts/icons.ts add <symbol_name> [--name PascalName] [--fill] [--auto-mirror] [--svg path]",
    );
    process.exit(1);
  }
  let name = toPascalCase(symbol);
  let fill = false;
  let autoMirror = false;
  let svgPath: string | undefined;

  for (let i = 0; i < args.length; i++) {
    const arg = args[i];
    if (arg === "--fill") fill = true;
    else if (arg === "--auto-mirror") autoMirror = true;
    else if (arg === "--name" && args[i + 1]) {
      name = args[++i];
    } else if (arg === "--svg" && args[i + 1]) {
      svgPath = args[++i];
    }
  }

  const manifest = loadManifest();
  const entry: IconEntry = { symbol };
  if (fill) entry.fill = true;
  if (autoMirror) entry.autoMirror = true;
  if (svgPath) entry.svgPath = svgPath;

  manifest.icons[name] = entry;
  saveManifest(manifest);
  await syncIcons([name]);
}

async function removeIcons(names: string[]): Promise<void> {
  if (names.length === 0) {
    console.error("Usage: bun run scripts/icons.ts remove <PascalName> [...]");
    process.exit(1);
  }
  const manifest = loadManifest();
  for (const name of names) {
    delete manifest.icons[name];
  }
  saveManifest(manifest);
  await syncIcons([]);
}

async function main(): Promise<void> {
  const [command, ...rest] = process.argv.slice(2);
  switch (command) {
    case "sync":
      await syncIcons();
      break;
    case "add":
      await addIcon(rest);
      break;
    case "remove":
      await removeIcons(rest);
      break;
    case "check":
      checkIcons();
      break;
    default:
      console.error("Usage: bun run scripts/icons.ts <sync|add|remove|check>");
      process.exit(1);
  }
}

await main();
