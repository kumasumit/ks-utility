#!/usr/bin/env node
// Decides which KS-Suite app repositories are affected by a list of changed files in ks-utility,
// so notify-apps.yml only dispatches ks-utility-bump to apps whose stack or modules actually
// changed instead of triggering redundant CI across every app on engine-only tags.
// Node's standard library only.
//
//   git diff --name-only <prev-tag> <new-tag> | node typescript/tools/affected-apps.mjs [--json]
//
// Empty input (e.g. first tag or unknown diff) falls back to ALL_APPS so no app is ever missed.

import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

export const KOTLIN_APPS = [
  "ks-beam",
  "ks-jaiplayer",
  "ks-streamflix",
  "ks-tv-launcher",
  "ks-vault",
  "ks-expense-manager",
  "ks-zipextractor",
];

export const TAURI_APPS = [
  "ks-download-manager",
  "ks-forge",
];

export const PLAYBACK_APPS = [
  "ks-jaiplayer",
  "ks-streamflix",
];

export const ARCHIVE_APPS = [
  "ks-zipextractor",
];

export const FILE_APPS = [
  "ks-streamflix",
];

export const ALL_APPS = [...KOTLIN_APPS, ...TAURI_APPS];

export const DEFAULT_OWNER = "kumasumit";

export const APP_OWNERS = {
  "ks-tv-launcher": "kumarsumit17",
};

/** Returns the GitHub `owner/repo` full name for a KS-Suite app repository. */
export function repoFullName(app) {
  return `${APP_OWNERS[app] ?? DEFAULT_OWNER}/${app}`;
}

export const APP_REPOS = Object.fromEntries(ALL_APPS.map((app) => [app, repoFullName(app)]));

/**
 * Maps a single changed path in ks-utility to the apps it can affect, or null for docs-only files
 * that affect no app's code or workflow. Unrecognized paths return ALL_APPS (safe fallback).
 */
export function appsForPath(rawPath) {
  const p = rawPath.trim().replaceAll("\\", "/").replace(/^\.\//, "");
  if (!p) return null;
  // Documentation only: affects no app build or release.
  if (p.startsWith("specs/") || p.startsWith("docs/") || p.endsWith(".md")) return null;
  // Playback engine and shared player screen: only apps that include them.
  if (p.startsWith("kotlin/playback-engine/") || p.startsWith("kotlin/playback-ui/") ||
      p === ".github/workflows/playback-engine.yml" || p === ".github/workflows/playback-ui.yml") {
    return PLAYBACK_APPS;
  }
  // Media core: the playback engine's lower layer (specs/plan-media-engine.md), so the playback apps.
  if (p.startsWith("kotlin/media-core/") || p === ".github/workflows/media-core.yml") {
    return PLAYBACK_APPS;
  }
  // Archive engine: only apps that include it.
  if (p.startsWith("kotlin/archive-engine/") || p === ".github/workflows/archive-engine.yml") {
    return ARCHIVE_APPS;
  }
  // File engine: only apps that include it.
  if (p.startsWith("kotlin/file-engine/") || p.startsWith("kotlin/file-engine-android/") || p === ".github/workflows/file-engine.yml") {
    return FILE_APPS;
  }
  // Kotlin standard-library helpers, desktop shrinking/CDS helpers, Kotlin release workflow.
  if (p.startsWith("kotlin/") || p === ".github/workflows/kotlin-app-release.yml") {
    return KOTLIN_APPS;
  }
  // Rust crate, TypeScript library (shipped to Tauri apps), Tauri release workflows and caches.
  if (p.startsWith("rust/") || p.startsWith("typescript/src/") ||
      p.startsWith(".github/workflows/tauri-") || p.startsWith(".github/actions/tauri-")) {
    return TAURI_APPS;
  }
  // Shared language catalogue, release/check tools, bump workflow, or anything else: all apps.
  return ALL_APPS;
}

/**
 * Returns the deduplicated list of apps (in ALL_APPS order) affected by `paths`.
 * When `paths` is empty/null (diff unavailable), returns ALL_APPS so nothing is missed.
 * When every changed path is docs-only, returns [].
 */
export function affectedApps(paths) {
  const list = (paths ?? []).map((s) => s.trim()).filter(Boolean);
  if (list.length === 0) return [...ALL_APPS];
  const set = new Set();
  for (const p of list) {
    const apps = appsForPath(p);
    if (apps) for (const a of apps) set.add(a);
  }
  return ALL_APPS.filter((a) => set.has(a));
}

function main(argv) {
  const asJson = argv.includes("--json");
  const asReposJson = argv.includes("--repos-json");
  const raw = readFileSync(0, "utf8");
  const paths = raw.split(/\r?\n/).map((s) => s.trim()).filter(Boolean);
  const apps = affectedApps(paths);
  if (asReposJson) {
    console.log(JSON.stringify(Object.fromEntries(apps.map((app) => [app, repoFullName(app)]))));
  } else {
    console.log(asJson ? JSON.stringify(apps) : apps.join(" "));
  }
  return 0;
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) process.exit(main(process.argv.slice(2)));
