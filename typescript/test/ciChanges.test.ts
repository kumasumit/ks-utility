// Which tests ci.yml runs for a change (.github/ci-changes.sh).
import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";

const script = fileURLToPath(new URL("../../.github/ci-changes.sh", import.meta.url));
const run = (...files: string[]) => {
  const r = spawnSync("bash", [script], { input: files.map((f) => `${f}\n`).join(""), encoding: "utf8" });
  assert.equal(r.status, 0, r.stderr);
  return r.stdout.trim().split("\n");
};
const all = "kotlin=utility-json utility-app-update utility-lang utility-theme utility";

test("a change runs its own tests, the modules that use it and the wrapper", () => {
  assert.deepEqual(run("kotlin/utility-app-update/src/main/kotlin/A.kt"), ["kotlin=utility-app-update utility", "rust=false", "typescript=false"]);
  assert.deepEqual(run("kotlin/utility-lang/build.gradle.kts"), ["kotlin=utility-lang utility", "rust=false", "typescript=false"]);
  assert.deepEqual(run("kotlin/utility-theme/src/main/kotlin/ThemeMode.kt"), ["kotlin=utility-theme utility", "rust=false", "typescript=false"]);
  assert.deepEqual(run("kotlin/utility-json/src/main/kotlin/Json.kt"), [all, "rust=false", "typescript=false"]);
  assert.deepEqual(run("kotlin/gradle/libs.versions.toml"), [all, "rust=false", "typescript=false"]);
  assert.deepEqual(run("rust/src/lib.rs", "specs/log.md"), ["kotlin=", "rust=true", "typescript=false"]);
  assert.deepEqual(run("lang/common/hi.json"), ["kotlin=utility-lang utility", "rust=false", "typescript=true"]);
  assert.deepEqual(run(".github/workflows/kotlin-app-release.yml"), ["kotlin=", "rust=false", "typescript=true"]);
  assert.deepEqual(run("kotlin/playback-engine/src/A.kt"), ["kotlin=", "rust=false", "typescript=false"]);
  assert.deepEqual(run("kotlin/file-engine/src/A.kt"), ["kotlin=", "rust=false", "typescript=false"]);
  assert.deepEqual(run(".github/workflows/ci.yml"), [all, "rust=true", "typescript=true"]);
});
