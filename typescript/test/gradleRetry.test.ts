// One bounded retry of a release build step, only for a dependency-resolution failure on an
// issue: KU-054
// unchanged candidate (AST-030, D45; typescript/tools/gradle-retry.mjs). Fixture logs in
// fixtures/gradle-retry/.
import { test } from "node:test";
import assert from "node:assert/strict";
import { chmodSync, existsSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { spawnSync } from "node:child_process";
import { tmpdir } from "node:os";
import { join } from "node:path";
// @ts-ignore: a plain .mjs tool
import { MAX_ATTEMPTS, decide, evidenceLine, retryArgs, run, scrub } from "../tools/gradle-retry.mjs";

const fixture = (name: string) => readFileSync(new URL(`./fixtures/gradle-retry/${name}`, import.meta.url), "utf8");
const same = { head: "a".repeat(40), tracked: "" };

test("only a dependency-resolution failure on the first attempt of an unchanged candidate is retried", () => {
  for (const name of ["plugin-not-found.log", "read-timeout.log"]) {
    assert.deepEqual(decide({ log: fixture(name), attempt: 1, before: same, after: same }).retry, true, name);
    assert.equal(decide({ log: fixture(name), attempt: 2, before: same, after: same }).retry, false, `${name}: never a second retry`);
    assert.equal(decide({ log: fixture(name), attempt: 1, before: same, after: { ...same, head: "b".repeat(40) } }).retry, false, `${name}: HEAD moved`);
    assert.equal(decide({ log: fixture(name), attempt: 1, before: same, after: { ...same, tracked: " M a.kt\n" } }).retry, false, `${name}: a tracked file changed`);
    assert.equal(decide({ log: fixture(name), attempt: 1, before: null, after: same }).retry, false, `${name}: no git, no proof`);
  }
  for (const name of ["compile-error.log", "verification-mismatch.log", "missing-artifact.log", "failing-test.log"]) {
    const d = decide({ log: fixture(name), attempt: 1, before: same, after: same });
    assert.equal(d.retry, false, name);
    assert.equal(d.cls, "deterministic", name);
  }
  assert.equal(decide({ log: "BUILD FAILED\nsomething else", attempt: 1, before: same, after: same }).retry, false, "an unknown failure is not retried");
  assert.equal(MAX_ATTEMPTS, 2);
});

test("the record names the line that made the class", () => {
  assert.match(evidenceLine(fixture("plugin-not-found.log")), /org\.jetbrains\.kotlin\.jvm/);
  assert.match(evidenceLine(fixture("read-timeout.log")), /Read timed out/);
  assert.match(evidenceLine(fixture("plugin-not-found.log")), /was not found|could not resolve plugin artifact/);
});

test("kept logs carry no secret-looking value", () => {
  const env = { KEYSTORE_PASSWORD: "hunter22secret", SIGNING_KEY_ALIAS: "ks-release", TMDB_API_KEY: "abcdef123456", PATH: "/usr/bin/longpath" };
  const out = scrub("pw hunter22secret alias ks-release tmdb abcdef123456 path /usr/bin/longpath", env);
  assert.doesNotMatch(out, /hunter22secret|ks-release|abcdef123456/);
  assert.match(out, /\/usr\/bin\/longpath/, "only secret-looking names");
});

/** run() with a scripted runner: each call returns the next {code, log}. */
async function scripted(results: { code: number; log: string }[], cand = () => same) {
  const dir = mkdtempSync(join(tmpdir(), "ks-retry-"));
  let calls = 0;
  const code = await run({
    label: "android-build", logDir: dir, cmd: "./gradlew", args: ["assembleRelease"], pause: 0,
    sleep: async () => {}, runner: async () => results[calls++], cand,
  });
  const records = readFileSync(join(dir, "attempts.jsonl"), "utf8").trim().split("\n").map((l) => JSON.parse(l));
  return { code, calls, records, dir };
}

test("a download failure then a pass: two runs, both logs kept, the step passes", async () => {
  const r = await scripted([{ code: 1, log: fixture("plugin-not-found.log") }, { code: 0, log: "BUILD SUCCESSFUL" }]);
  assert.equal(r.code, 0);
  assert.equal(r.calls, 2);
  assert.deepEqual(r.records.map((x) => [x.attempt, x.result, x.retried ?? null]), [[1, "fail", true], [2, "pass", null]]);
  assert.ok(existsSync(join(r.dir, "android-build-attempt1.log")) && existsSync(join(r.dir, "android-build-attempt2.log")));
  assert.match(readFileSync(join(r.dir, "android-build-attempt1.log"), "utf8"), /was not found/);
});

test("a download failure twice: two runs only, the step fails", async () => {
  const r = await scripted([{ code: 1, log: fixture("read-timeout.log") }, { code: 1, log: fixture("read-timeout.log") }, { code: 0, log: "never" }]);
  assert.equal(r.code, 1);
  assert.equal(r.calls, 2);
  assert.equal(r.records.at(-1).reason, "already retried once");
});

test("a deterministic failure: one run, never retried", async () => {
  for (const name of ["compile-error.log", "verification-mismatch.log", "failing-test.log"]) {
    const r = await scripted([{ code: 1, log: fixture(name) }, { code: 0, log: "never" }]);
    assert.equal(r.code, 1, name);
    assert.equal(r.calls, 1, name);
    assert.equal(r.records[0].class, "deterministic", name);
  }
});

test("a changed candidate is not retried", async () => {
  let n = 0;
  const r = await scripted([{ code: 1, log: fixture("plugin-not-found.log") }, { code: 0, log: "never" }], () => ({ ...same, head: String(n++) }));
  assert.equal(r.calls, 1);
  assert.equal(r.records[0].reason, "the candidate changed during the run");
});

test("the command line runs a real command through bash and returns its code", { skip: process.platform === "win32" }, () => {
  const dir = mkdtempSync(join(tmpdir(), "ks-retry-cli-"));
  const tool = new URL("../tools/gradle-retry.mjs", import.meta.url).pathname;
  const script = join(dir, "fake-gradle");
  writeFileSync(script, `#!/usr/bin/env bash\ncount_file="${dir}/count"\nn=$(cat "$count_file" 2>/dev/null || echo 0); n=$((n+1)); echo $n > "$count_file"\nif [ $n -eq 1 ]; then cat "${new URL("./fixtures/gradle-retry/read-timeout.log", import.meta.url).pathname}"; exit 1; fi\necho BUILD SUCCESSFUL\n`);
  chmodSync(script, 0o755);
  // A checkout: the retry needs proof that the candidate did not change.
  for (const a of [["init", "-q"], ["add", "fake-gradle"], ["-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "c"]]) assert.equal(spawnSync("git", a, { cwd: dir }).status, 0);
  const r = spawnSync("node", [tool, "--label", "t", "--log-dir", join(dir, "logs"), "--", script, "x y"], { cwd: dir, encoding: "utf8", env: { ...process.env, KS_RETRY_PAUSE: "0", GITHUB_STEP_SUMMARY: "" } });
  assert.equal(r.status, 0, r.stdout + r.stderr);
  assert.match(r.stdout, /::warning::t: dependency resolution failed/);
  assert.equal(readFileSync(join(dir, "count"), "utf8").trim(), "2");
  const bad = spawnSync("node", [tool, "--label", "t"], { encoding: "utf8" });
  assert.equal(bad.status, 2);
});

test("the Gradle retry asks again with --stacktrace --refresh-dependencies; other commands unchanged", async () => {
  assert.deepEqual(retryArgs("./gradlew", ["build"]), ["build", "--stacktrace", "--refresh-dependencies"]);
  assert.deepEqual(retryArgs("./gradlew", ["build", "-s", "--refresh-dependencies"]), ["build", "-s", "--refresh-dependencies"]);
  assert.deepEqual(retryArgs("gradlew.bat", ["x"]), ["x", "--stacktrace", "--refresh-dependencies"]);
  assert.deepEqual(retryArgs("npm", ["ci"]), ["ci"]);
  const seen: string[][] = [];
  const dir = mkdtempSync(join(tmpdir(), "ks-retry-args-"));
  const log = readFileSync(new URL("./fixtures/gradle-retry/plugin-not-found.log", import.meta.url), "utf8");
  await run({ label: "x", logDir: dir, cmd: "./gradlew", args: ["build"], pause: 0, sleep: async () => {}, cand: () => "same", runner: async (_c: string, a: string[]) => { seen.push(a); return { code: 1, log }; } });
  assert.deepEqual(seen, [["build"], ["build", "--stacktrace", "--refresh-dependencies"]]);
});
