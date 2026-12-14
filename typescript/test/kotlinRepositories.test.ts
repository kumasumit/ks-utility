// Where ks-utility's Kotlin builds take their Gradle plugins from (D45 dependency verification).
import { test } from "node:test";
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";

const root = new URL("../../", import.meta.url).pathname;
const settings = execFileSync("git", ["ls-files", "kotlin/settings.gradle.kts", "kotlin/**/settings.gradle.kts"], { cwd: root, encoding: "utf8" }).split("\n").filter(Boolean);

// issue: KU-068
test("every Kotlin build takes plugins from Maven Central, then its mirror, and JetBrains' never from the Plugin Portal", () => {
  assert.ok(settings.length >= 8, settings.join(" "));
  for (const f of settings) {
    const text = readFileSync(root + f, "utf8");
    const block = /pluginManagement \{\n    repositories \{\n([\s\S]*?)\n    \}\n\}/.exec(text)?.[1];
    assert.ok(block, `${f}: pluginManagement repositories`);
    const central = block.indexOf("mavenCentral()");
    const mirror = block.indexOf('maven("https://maven-central.storage-download.googleapis.com/maven2/")');
    const portal = block.indexOf("gradlePluginPortal");
    assert.ok(central >= 0 && mirror > central && portal > mirror, `${f}: Central, then the mirror, then the Portal`);
    assert.match(block.slice(portal), /gradlePluginPortal \{\n\s+content \{ excludeGroupByRegex\("org\\\\\.jetbrains\(\\\\\.\.\*\)\?"\) \}/, `${f}: no JetBrains plugin from the Portal`);
  }
});

// issue: KU-070
test("no workflow saves a Gradle home from a failed job", () => {
  const workflows = execFileSync("git", ["ls-files", ".github/workflows/*.yml"], { cwd: root, encoding: "utf8" }).split("\n").filter(Boolean);
  let n = 0;
  for (const f of workflows) {
    for (const m of readFileSync(root + f, "utf8").matchAll(/cache-read-only: (.*)/g)) {
      if (m[1] === "true") continue;
      n += 1;
      assert.match(m[1], /\|\| job\.status != 'success' \}\}$/, `${f}: ${m[1]}`);
    }
  }
  assert.ok(n >= 16, `${n} setup-gradle caches`);
});
