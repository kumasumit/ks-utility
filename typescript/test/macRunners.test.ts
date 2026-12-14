// A release must not compete with its own tests for macOS runners (specs/release-workflow.md,
// "macOS runners").
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const read = (name: string) => readFileSync(new URL(`../../.github/workflows/${name}`, import.meta.url), "utf8");
/** The jobs of a workflow: name and text. */
function jobs(name: string): Map<string, string> {
  const text = read(name);
  const parts = text.slice(text.indexOf("\njobs:\n")).split(/\n  (?=[\w-]+:\n)/).slice(1);
  return new Map(parts.map((p) => [p.slice(0, p.indexOf(":")), p]));
}

test("this repository's checks run for dev and pull requests only, and a newer push cancels the older run", () => {
  for (const [name, group] of [
    ["ci.yml", "ci"],
    ["playback-engine.yml", "playback-engine"],
    ["playback-ui.yml", "playback-ui"],
    ["archive-engine.yml", "archive-engine"],
    ["file-engine.yml", "file-engine"],
    ["media-core.yml", "media-core"],
  ]) {
    const text = read(name);
    const on = text.slice(text.indexOf("\non:\n") + 1, text.indexOf("\npermissions:"));
    assert.match(on, /  push:\n    branches: \[dev\]\n/, name);
    assert.doesNotMatch(on, /tags|\bmain\b(?! \*\*)/, `${name}: no run for a tag or for main`);
    assert.ok(text.includes(`concurrency:\n  group: ${group}-\${{ github.ref }}\n  cancel-in-progress: true\n`), name);
  }
});

test("the engine's Mac job does not run again for the release pull request", () => {
  for (const name of ["playback-engine.yml", "archive-engine.yml", "file-engine.yml"]) {
    const mac = jobs(name).get("macos")!;
    assert.match(mac, /github\.event_name != 'pull_request' \|\| github\.head_ref != 'dev' \|\|\s+github\.event\.pull_request\.head\.repo\.full_name != github\.repository/, name);
  }
});

test("a Kotlin release uses one Mac job, which builds the dmg and then verifies it", () => {
  const all = jobs("kotlin-app-release.yml");
  assert.deepEqual([...all].filter(([, t]) => /runs-on: macos-/.test(t)).map(([n]) => n), ["mac"]);
  const mac = all.get("mac")!;
  const steps = mac.split("\n      - ");
  const at = (re: RegExp) => steps.findIndex((s) => re.test(s));
  const order = [/name: Build the dmg/, /actions\/upload-artifact/, /verify previous /, /verify identity /, /verify start /, /name: Tests after the upload/].map(at);
  assert.deepEqual(order, [...order].sort((a, b) => a - b));
  assert.ok(order[0] > 0);
  assert.match(steps[order[2]], /if: needs\.version\.outputs\.prod == 'true'/);
  assert.doesNotMatch(steps[order[4]], /GH_TOKEN|github\.token|secrets\./, "the app starts without a token or a secret");
  for (const s of steps.slice(order[2], order[4] + 1)) assert.match(s, /KS_MODE: \$\{\{ needs\.version\.outputs\.prod != 'true' && '--report' \|\| '' \}\}/);
  assert.doesNotMatch(mac, /: write\b|continue-on-error/);
  assert.match(all.get("draft")!, /needs\.mac\.result == 'success'/, "a failed check drafts nothing");
});

test("a Kotlin release uses one Windows job, which builds the msi and then verifies it", () => {
  const all = jobs("kotlin-app-release.yml");
  assert.deepEqual([...all].filter(([, t]) => /runs-on: windows-/.test(t)).map(([n]) => n), ["windows"]);
  const win = all.get("windows")!;
  const steps = win.split("\n      - ");
  const at = (re: RegExp) => steps.findIndex((s) => re.test(s));
  const order = [/name: Build the msi/, /actions\/upload-artifact/, /verify previous /, /verify identity /, /verify start /, /name: Tests after the upload/].map(at);
  assert.deepEqual(order, [...order].sort((a, b) => a - b));
  assert.ok(order[0] > 0);
  assert.match(steps[order[2]], /if: needs\.version\.outputs\.prod == 'true'/);
  assert.doesNotMatch(steps[order[4]], /GH_TOKEN|github\.token|secrets\./, "the app starts without a token or a secret");
  for (const s of steps.slice(order[2], order[4] + 1)) assert.match(s, /KS_MODE: \$\{\{ needs\.version\.outputs\.prod != 'true' && '--report' \|\| '' \}\}/);
  assert.doesNotMatch(win, /: write\b|continue-on-error/);
  assert.match(all.get("draft")!, /needs\.windows\.result == 'success'/, "a failed check drafts nothing");
});

test("a Mac job that no runner takes is reported as a failure, not left as a cancelled job", () => {
  for (const [name, mac, reporter] of [
    ["kotlin-app-release.yml", "mac", "mac-runner"],
    ["tauri-app-release-publish.yml", "verify-mac", "mac-runner"],
    ["playback-engine.yml", "macos", "macos-runner"],
    ["archive-engine.yml", "macos", "macos-runner"],
    ["file-engine.yml", "macos", "macos-runner"],
  ]) {
    const all = jobs(name);
    assert.match(all.get(mac)!, /outputs:\n      started: \$\{\{ steps\.started\.outputs\.started \}\}/, name);
    assert.match(all.get(mac)!, /\n    steps:\n(?:      #.*\n)*      - name: The wait for a macOS runner\n        id: started\n/, `${name}: its first step`);
    const text = all.get(reporter)!;
    assert.match(text, new RegExp(`!cancelled\\(\\)[\\s\\S]*needs\\.${mac}\\.result != 'success' && needs\\.${mac}\\.result != 'skipped' &&\\s+needs\\.${mac}\\.outputs\\.started != 'true'`), name);
    assert.match(text, /runs-on: ubuntu-24\.04[\s\S]*permissions: \{\}[\s\S]*::error::[\s\S]*exit 1/, name);
  }
});

test("file-engine reuses archive-engine's warm UnRAR native cache key on all OS jobs", () => {
  const archive = read("archive-engine.yml");
  const file = read("file-engine.yml");
  const expectedKey = "archive-engine-unrar-${{ runner.os }}-${{ runner.arch }}-${{ hashFiles('kotlin/archive-engine/native/**', 'kotlin/archive-engine/build.gradle.kts') }}";
  assert.equal(archive.split(expectedKey).length - 1, 3);
  // Linux, Android (file-engine-android builds file-engine and so archive-engine), macOS, Windows.
  assert.equal(file.split(expectedKey).length - 1, 4);
  assert.doesNotMatch(file, /file-engine-unrar-/);
});
