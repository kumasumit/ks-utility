// The faster DEV builds of kotlin-app-release.yml (specs/release-workflow.md, "Faster DEV
// builds"): every shortcut is for a DEV build only, and none of them touches a check.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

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
  for (const [job, times] of [["android", 1], ["mac", 1], ["windows", 1]] as const) {
    assert.equal(count(new RegExp(`!\\(needs\\.version\\.outputs\\.ci_passed == 'true' && contains\\(inputs\\.ci-tested, '${job}'\\)\\)`, "g")), times, job);
  }
  assert.equal(count(/echo "passed=true"/g), 1, "nothing else sets it");
});
