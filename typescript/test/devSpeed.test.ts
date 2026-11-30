// The faster DEV builds of kotlin-app-release.yml (specs/release-workflow.md, "Faster DEV
// builds"): every shortcut is for a DEV build only, and none of them touches a check.
import { test } from "node:test";
import assert from "node:assert/strict";
import { chmodSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { spawnSync } from "node:child_process";
import { tmpdir } from "node:os";
import { join } from "node:path";

const text = readFileSync(new URL("../../.github/workflows/kotlin-app-release.yml", import.meta.url), "utf8");
const count = (re: RegExp) => text.match(re)?.length ?? 0;

test("production builds use no cache; only dev writes Gradle's", () => {
  assert.equal(count(/uses: gradle\/actions\/setup-gradle@/g), 3);
  assert.equal(count(/cache-disabled: \$\{\{ needs\.version\.outputs\.prod == 'true' \}\}/g), 3);
  assert.equal(count(/cache-read-only: \$\{\{ github\.ref != 'refs\/heads\/dev' \}\}/g), 3);
  assert.equal(count(/if: needs\.version\.outputs\.prod != 'true' && \(inputs\.native-cache-paths != '' \|\| inputs\.native-cache-env != ''\)/g), 3);
  assert.equal(count(/if: needs\.version\.outputs\.prod != 'true' && inputs\.native-cache-env != ''/g), 3, "the variable too is for DEV builds only");
  assert.equal(count(/if: needs\.version\.outputs\.prod != 'true' && github\.ref == 'refs\/heads\/dev' && steps\.native\.outcome == 'success'/g), 3);
});

test("tests are left out only in a DEV build, per build, when CI passed for the commit", () => {
  assert.match(text, /id: ci\n\s+if: steps\.variant\.outputs\.prod != 'true' && inputs\.ci-workflow != '' && inputs\.ci-tested != ''/);
  assert.match(text, /head_sha=\$GITHUB_SHA&status=success/);
  for (const [job, times] of [["android", 2], ["mac", 2], ["windows", 2]] as const) {
    assert.equal(count(new RegExp(`!\\(needs\\.version\\.outputs\\.ci_passed == 'true' && contains\\(inputs\\.ci-tested, '${job}'\\)\\)`, "g")), times, job);
  }
  assert.equal(count(/echo "passed=true"/g), 1, "nothing else sets it");
});

/** The steps of one job, by name (an unnamed step by its action). */
const steps = (job: string) => {
  const from = text.indexOf(`\n  ${job}:\n`);
  const rest = text.slice(from + 1).split("\n");
  const end = rest.findIndex((l, i) => i > 0 && /^  \S/.test(l));
  return rest.slice(0, end).join("\n").split(/^(?=      - )/m).slice(1).map((s) => ({ name: /(?:name|uses): (.*)/.exec(s)![1], text: s }));
};

test("a release tests before it builds; a DEV build tests after its files are uploaded", () => {
  for (const [job, build] of [["android", "Build release APK"], ["mac", "Build the dmg"], ["windows", "Build the msi"]]) {
    const all = steps(job);
    const at = (name: string) => all.findIndex((s) => s.name === name);
    const upload = all.findIndex((s) => s.name.startsWith("actions/upload-artifact@"));
    const first = at("Tests");
    const after = at("Tests after the upload (DEV)");
    assert.ok(first >= 0 && first < at(build) && at(build) < at("Check the built version") && at("Check the built version") < upload && upload < after, job);
    assert.match(all[first].text, /if: needs\.version\.outputs\.prod == 'true' && /, job);
    assert.match(all[after].text, /if: needs\.version\.outputs\.prod != 'true' && /, job);
    // The two run the same tests on the same condition, and neither may fail quietly.
    const rest = (s: string) => s.slice(s.indexOf(" && ")).split("\n      #")[0].trim();
    assert.equal(rest(all[first].text.slice(all[first].text.indexOf("if:"))), rest(all[after].text.slice(all[after].text.indexOf("if:"))), job);
    assert.doesNotMatch(all[after].text, /continue-on-error|always\(\)|cancelled\(\)|\|\| true/, job);
  }
  assert.doesNotMatch(text, /continue-on-error/);
  // The keystore is gone before a DEV build's tests run.
  const android = steps("android").map((s) => s.name);
  assert.ok(android.indexOf("Remove keystore") < android.indexOf("Tests after the upload (DEV)"));
});

test("an AAB is built only with build-aab, and in a DEV build after the APKs are uploaded", () => {
  assert.match(text, /\n      build-aab:\n(?:        .*\n)*?        default: false\n/);
  assert.equal(text.match(/BUNDLE: \$\{\{ inputs\.build-aab && needs\.version\.outputs\.prod == 'true' \}\}/g)?.length, 5);
  const all = steps("android");
  const upload = all.findIndex((s) => s.name.startsWith("actions/upload-artifact@"));
  const aab = all.slice(upload + 1, upload + 4);
  assert.deepEqual(aab.map((s) => s.name.split("@")[0]), ["Build the AAB (DEV)", "Verify and collect the AAB (DEV)", "actions/upload-artifact"]);
  for (const s of aab) assert.match(s.text, /if: inputs\.build-aab && needs\.version\.outputs\.prod != 'true'/);
  assert.match(aab[1].text, /verify-release-signing\.sh" "\$mode" "\$2" "\$aab"/);
  assert.match(text, /pattern: "\{,dev-,rehearsal-\}\{android,android-aab,macos-\*,windows\}"/);
});

test("the signing check takes - for no AAB, never an empty argument, and still judges the APK", () => {
  const body = text.slice(text.indexOf("<<'VERIFY_SCRIPT'\n") + "<<'VERIFY_SCRIPT'\n".length, text.indexOf("\n          VERIFY_SCRIPT"));
  const dir = mkdtempSync(join(tmpdir(), "ks-sign-"));
  const tool = (name: string, script: string) => {
    writeFileSync(join(dir, name), `#!/bin/sh\n${script}\n`);
    chmodSync(join(dir, name), 0o755);
  };
  writeFileSync(join(dir, "check.sh"), body.split("\n").map((l) => l.slice(10)).join("\n"));
  writeFileSync(join(dir, "a.apk"), "apk");
  const sha = "ab".repeat(32);
  tool("apksigner", `echo Verifies; echo "Signer #1 certificate SHA-256 digest: ${sha}"; echo "Signer #1 certificate DN: CN=KS"`);
  tool("jarsigner", "exit 1");
  tool("keytool", "exit 1");
  const run = (...args: string[]) =>
    spawnSync("bash", [join(dir, "check.sh"), ...args], { cwd: dir, encoding: "utf8", env: { PATH: `${dir}:${process.env.PATH}`, APKSIGNER: join(dir, "apksigner") } });
  const ok = run("signed", "a.apk", "-", sha);
  assert.equal(ok.status, 0, ok.stdout + ok.stderr);
  assert.notEqual(run("signed", "a.apk", "-", "cd".repeat(32)).status, 0, "another certificate");
  assert.notEqual(run("signed", "a.apk", "").status, 0, "an empty AAB argument");
  assert.notEqual(run("signed", "a.apk", "missing.aab").status, 0);
  assert.notEqual(run("unsigned", "a.apk", "-").status, 0, "a signed APK is not unsigned");
});
