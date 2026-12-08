import { createHash } from "node:crypto";
import { mkdir, readdir, readFile, rm, stat, writeFile } from "node:fs/promises";
import { join, resolve } from "node:path";

interface SourceManifest {
  id: string;
  name: string;
  version: string;
  apiVersion: number;
  lang: string;
  domains: string[];
  description: string;
  homepageUrl?: string;
}

interface BundledExtensionEntry extends SourceManifest {
  entry: string;
  sha256: string;
  sizeBytes: number;
}

interface RepositoryManifest {
  schemaVersion: number;
  extensions: BundledExtensionEntry[];
}

function parseOutDir(): string {
  const arg = process.argv.find((value) => value.startsWith("--out-dir="));
  if (arg) {
    return resolve(arg.slice("--out-dir=".length));
  }
  return resolve(import.meta.dir, "../app/build/generated/extensionAssets/extensions");
}

async function discoverExtensionDirs(rootDir: string): Promise<string[]> {
  const entries = await readdir(rootDir, { withFileTypes: true });
  const dirs: string[] = [];
  for (const entry of entries) {
    if (!entry.isDirectory()) continue;
    if (entry.name === "sdk" || entry.name === "node_modules" || entry.name.startsWith(".")) {
      continue;
    }
    const manifestPath = join(rootDir, entry.name, "manifest.json");
    const entryPath = join(rootDir, entry.name, "src", "index.ts");
    try {
      await stat(manifestPath);
      await stat(entryPath);
      dirs.push(join(rootDir, entry.name));
    } catch {
      // Ignore directories that are not extension packages.
    }
  }
  dirs.sort();
  return dirs;
}

async function buildAll(): Promise<void> {
  const rootDir = import.meta.dir;
  const outDir = parseOutDir();
  await rm(outDir, { recursive: true, force: true });
  await mkdir(outDir, { recursive: true });

  const pluginDirs = await discoverExtensionDirs(rootDir);
  if (pluginDirs.length === 0) {
    throw new Error("No extension packages found under extensions/");
  }

  const bundled: BundledExtensionEntry[] = [];

  for (const pluginDir of pluginDirs) {
    const rawManifest = await readFile(join(pluginDir, "manifest.json"), "utf8");
    const manifest = JSON.parse(rawManifest) as SourceManifest;
    const entryFile = `${manifest.id}.js`;
    const outFile = join(outDir, entryFile);

    const result = await Bun.build({
      entrypoints: [join(pluginDir, "src", "index.ts")],
      outdir: outDir,
      naming: entryFile,
      target: "browser",
      format: "iife",
      minify: true,
    });

    if (!result.success) {
      const details = result.logs.map((log) => log.message).join("\n");
      throw new Error(`Failed to build extension ${manifest.id}:\n${details}`);
    }

    const bytes = await readFile(outFile);
    const sha256 = createHash("sha256").update(bytes).digest("hex");

    bundled.push({
      ...manifest,
      entry: entryFile,
      sha256,
      sizeBytes: bytes.byteLength,
    });
  }

  const repoManifest: RepositoryManifest = {
    schemaVersion: 1,
    extensions: bundled,
  };

  await writeFile(
    join(outDir, "manifest.json"),
    `${JSON.stringify(repoManifest, null, 2)}\n`,
    "utf8",
  );
}

await buildAll();
