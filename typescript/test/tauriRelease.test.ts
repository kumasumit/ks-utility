// The release-tag script of .github/workflows/tauri-app-release-check.yml, run as the workflow
// runs it: which tag a run releases, and which tags are refused.
import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { chmodSync, mkdirSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const workflow = readFileSync(new URL("../../.github/workflows/tauri-app-release-check.yml", import.meta.url), "utf8");
const begin = workflow.indexOf("// release-tag script: begin");
const end = workflow.indexOf("// release-tag script: end");
const script = workflow.slice(begin, end);

interface Run {
  event?: string;
  ref?: string;
  version?: string;
  platform?: string;
  platforms?: string;
  tags?: string[];
}

function run(r: Run): { ok: boolean; out: Record<string, string>; text: string } {
  const dir = mkdtempSync(join(tmpdir(), "ks-tauri-"));
  const tags = join(dir, "tags.txt");
  writeFileSync(tags, (r.tags ?? []).join("\n") + "\n");
  const p = spawnSync(process.execPath, ["--input-type=module", "-e", script], {
    encoding: "utf8",
    env: {
      PATH: process.env.PATH ?? "",
      KS_EVENT: r.event ?? "push",
      KS_REF_NAME: r.ref ?? "",
      KS_INPUT_VERSION: r.version ?? "",
      KS_INPUT_PLATFORM: r.platform ?? "all",
      KS_PLATFORMS: r.platforms ?? "mac windows",
      KS_TAGS_FILE: tags,
    },
  });
  const out: Record<string, string> = {};
  for (const line of p.stdout.split("\n")) {
    const m = /^(\w+)=(.*)$/.exec(line);
    if (m) out[m[1]] = m[2];
  }
  return { ok: p.status === 0, out, text: p.stdout + p.stderr };
}

test("the script is found in the workflow", () => {
  assert.ok(begin > 0 && end > begin, "markers around the release-tag script");
});

test("a plain tag releases every platform; a platform tag one", () => {
  assert.deepEqual(run({ ref: "v1.2.0", tags: ["v1.1.0", "v1.2.0"] }).out, {
    tag: "v1.2.0", version: "1.2.0", platform: "all", heading: "1.2.0", rehearsal: "false",
  });
  const mac = run({ ref: "mac-v1.3.0", tags: ["v1.2.0", "windows-v1.4.0", "mac-v1.3.0"] }).out;
  assert.equal(mac.platform, "mac");
  assert.equal(mac.heading, "macOS 1.3.0", "another platform's higher tag does not count");
  const chrome = run({ ref: "chrome-v2.0.0", platforms: "mac windows chrome", tags: ["v1.2.0"] }).out;
  assert.equal(chrome.heading, "Chrome 2.0.0");
});

test("refused tags", () => {
  const cases: [Run, RegExp][] = [
    [{ ref: "v1.2" }, /not a release tag/],
    [{ ref: "v01.2.0" }, /not a release tag/],
    [{ ref: "mac-1.2.0" }, /not a release tag/],
    [{ ref: "chrome-v1.0.0" }, /not a release tag/],
    [{ ref: "google-tv-v1.0.0" }, /not a release tag/],
    [{ ref: "v1.2.0", tags: ["mac-v1.2.0"] }, /must be higher than mac-v1\.2\.0/],
    [{ ref: "mac-v1.2.0", tags: ["v1.3.0"] }, /must be higher than v1\.3\.0/],
    [{ ref: "windows-v1.0.0", tags: ["windows-v1.0.1"] }, /must be higher/],
    [{ ref: "v1.0.0", platforms: "mac linux" }, /"linux" is not one of/],
  ];
  for (const [r, why] of cases) {
    const res = run(r);
    assert.equal(res.ok, false, JSON.stringify(r));
    assert.match(res.text, why, JSON.stringify(r));
  }
});

test("a manual run rehearses the version and platform given", () => {
  const r = run({ event: "workflow_dispatch", version: "1.4.0", platform: "windows", tags: ["v1.3.0"] });
  assert.equal(r.ok, true, r.text);
  assert.deepEqual(r.out, { tag: "windows-v1.4.0", version: "1.4.0", platform: "windows", heading: "Windows 1.4.0", rehearsal: "true" });
  assert.equal(run({ event: "workflow_dispatch", version: "v1.4.0" }).out.tag, "v1.4.0");
  assert.equal(run({ event: "workflow_dispatch", version: "1.4.0", platform: "chrome" }).ok, false, "chrome is not in platforms");
  assert.equal(run({ event: "workflow_dispatch", version: "1.3.0", tags: ["v1.3.0"] }).ok, true, "rehearsing a tag that exists is not refused");
});

// ---- Faster Tauri DEV builds (specs/release-workflow.md) ----
import { existsSync } from "node:fs";

test("the Tauri DEV caches: rust-cache and WiX, for a DEV build only, saved from dev", () => {
  const file = new URL("../../.github/actions/tauri-dev-cache/action.yml", import.meta.url);
  assert.ok(existsSync(file));
  const action = readFileSync(file, "utf8");
  for (const step of action.split("\n    - name: ").slice(1)) assert.match(step, /if: inputs\.variant == 'dev'/, "every cache step is DEV only");
  assert.match(action, /uses: Swatinem\/rust-cache@[0-9a-f]{40} # v2\./);
  assert.match(action, /uses: actions\/cache@[0-9a-f]{40}/);
  assert.match(action, /save-if: \$\{\{ github\.ref == 'refs\/heads\/dev' \}\}/);
});

test("ci-passed is only for a DEV build, and any doubt means false", () => {
  const w = readFileSync(new URL("../../.github/workflows/tauri-app-release-check.yml", import.meta.url), "utf8");
  assert.match(w, /id: ci\n        if: steps\.variant\.outputs\.variant == 'dev' && inputs\.ci-workflow != ''/);
  assert.match(w, /ci_passed: \$\{\{ steps\.ci\.outputs\.passed \|\| 'false' \}\}/);
  assert.match(w, /ci_passed_mac: \$\{\{ steps\.ci\.outputs\.passed_mac \|\| 'false' \}\}/);
  assert.match(w, /actions\/runs\/\$\{url##\*\/\}\/jobs/, "a Mac job of that very run");
  assert.match(w, /actions: read/);
  // The query takes the same commit's successful push or manual runs only.
  assert.match(w, /head_sha=\$GITHUB_SHA&status=success/);
  assert.match(w, /\|\| true\)"/, "an unreadable answer is not a pass");
  assert.equal(w.match(/echo "passed=true"/g)?.length, 1);
  if (process.platform !== "win32") {
    const ciScript = w.slice(w.indexOf("# ci-passed script: begin"), w.indexOf("# ci-passed script: end"));
    const dir = mkdtempSync(join(tmpdir(), "ks-tauri-cipass-"));
    const git = (...a: string[]) => {
      const r = spawnSync("git", ["-C", dir, "-c", "user.name=t", "-c", "user.email=t@t", ...a], { encoding: "utf8" });
      assert.equal(r.status, 0, r.stderr);
      return r.stdout.trim();
    };
    git("init", "-q");
    mkdirSync(join(dir, "src-tauri"), { recursive: true });
    writeFileSync(join(dir, "src-tauri/lib.rs"), "fn a() {}");
    git("add", "-A"); git("commit", "-qm", "rust");
    const code = git("rev-parse", "HEAD");
    writeFileSync(join(dir, "CHANGELOG.md"), "notes");
    mkdirSync(join(dir, "specs"), { recursive: true });
    writeFileSync(join(dir, "specs/p.md"), "p");
    git("add", "-A"); git("commit", "-qm", "docs");
    const gh = join(dir, "gh");
    writeFileSync(gh, `#!/bin/sh
case "$*" in
  *"head_sha=${code}&"*) echo "https://github.com/kumasumit/app/actions/runs/77" ;;
  *) echo "" ;;
esac
`);
    chmodSync(gh, 0o755);
    const out = join(dir, "out");
    writeFileSync(out, "");
    const res = spawnSync("bash", ["-euo", "pipefail", "-c", ciScript], {
      cwd: dir,
      encoding: "utf8",
      env: {
        PATH: `${dir}:${process.env.PATH}`,
        GITHUB_REPOSITORY: "kumasumit/app",
        GITHUB_SHA: git("rev-parse", "HEAD"),
        GITHUB_OUTPUT: out,
        GH_TOKEN: "t",
        CI: "ci.yml",
      },
    });
    assert.equal(res.status, 0, res.stdout + res.stderr);
    assert.match(readFileSync(out, "utf8"), /passed=true/);
    assert.match(res.stdout, /only docs\/specs changed since/);

    // Code commit after docs must not inherit the earlier code run.
    writeFileSync(join(dir, "src-tauri/lib.rs"), "fn b() {}");
    git("add", "-A"); git("commit", "-qm", "more rust");
    writeFileSync(out, "");
    const miss = spawnSync("bash", ["-euo", "pipefail", "-c", ciScript], {
      cwd: dir,
      encoding: "utf8",
      env: {
        PATH: `${dir}:${process.env.PATH}`,
        GITHUB_REPOSITORY: "kumasumit/app",
        GITHUB_SHA: git("rev-parse", "HEAD"),
        GITHUB_OUTPUT: out,
        GH_TOKEN: "t",
        CI: "ci.yml",
      },
    });
    assert.equal(miss.status, 0, miss.stdout + miss.stderr);
    assert.doesNotMatch(readFileSync(out, "utf8"), /passed=true/);
  }
});

test("ci.yml rust job and ks-utility-bump.yml tauri path pin Swatinem/rust-cache to the suite SHA", () => {
  const pinned = "Swatinem/rust-cache@2201cc584a476d1b508be977bbe4b7d1c7a52e9c # v2.9.3";
  const action = readFileSync(new URL("../../.github/actions/tauri-dev-cache/action.yml", import.meta.url), "utf8");
  const ci = readFileSync(new URL("../../.github/workflows/ci.yml", import.meta.url), "utf8");
  const bump = readFileSync(new URL("../../.github/workflows/ks-utility-bump.yml", import.meta.url), "utf8");
  assert.ok(action.includes(pinned));
  assert.ok(ci.includes(pinned) && ci.includes("workspaces: rust -> target"));
  assert.ok(bump.includes(pinned) && bump.includes("inputs.kind == 'tauri'"));
});

test("a docs-only push starts no CI, and a pull request or a release is not filtered", () => {
  const ci = readFileSync(new URL("../../.github/workflows/ci.yml", import.meta.url), "utf8");
  const on = ci.slice(ci.indexOf("\non:\n"), ci.indexOf("\npermissions:"));
  assert.match(on, /push:\n    branches: \[dev\]\n(    #.*\n)?    paths-ignore: \["specs\/\*\*", "\*\*\/\*\.md", "docs\/\*\*"\]\n/);
  assert.doesNotMatch(on.slice(on.indexOf("pull_request:")), /paths-ignore/);
});

// ---- The draft job of tauri-app-release-publish.yml ----
const publish = readFileSync(new URL("../../.github/workflows/tauri-app-release-publish.yml", import.meta.url), "utf8");
const part = (name: string) => publish.slice(publish.indexOf(`# ${name} script: begin`), publish.indexOf(`# ${name} script: end`));
const bash = (script: string, cwd: string, env: Record<string, string>) => spawnSync("bash", ["-eo", "pipefail", "-c", script], { cwd, encoding: "utf8", env: { PATH: process.env.PATH, ...env } });

test("collecting the release files: exactly one of each, and a re-run ignores its own earlier upload", { skip: process.platform === "win32" }, () => {
  const collect = (layout: Record<string, string>, files: string) => {
    const dir = mkdtempSync(join(tmpdir(), "ks-collect-"));
    for (const [path, text] of Object.entries(layout)) {
      mkdirSync(join(dir, "artifacts", path, ".."), { recursive: true });
      writeFileSync(join(dir, "artifacts", path), text);
    }
    const r = bash(part("release-collect"), dir, { KS_FILES: files });
    return { ...r, sums: r.status === 0 ? readFileSync(join(dir, "release/meta/SHA256SUMS"), "utf8") : "" };
  };
  const dmg = "a-v1.2.0-macos-arm64.dmg", exe = "a-v1.2.0-windows-x64-setup.exe";
  const built = { [`mac/${dmg}`]: "new dmg", [`windows/${exe}`]: "new exe", "ks-tools/typescript/x.mjs": "" };
  const first = collect(built, `${dmg} ${exe}`);
  assert.equal(first.status, 0, first.stdout + first.stderr);
  for (const earlier of ["release-files", "dev-release-files", "rehearsal-release-files"]) {
    const again = collect({ ...built, [`${earlier}/files/${dmg}`]: "old dmg", [`${earlier}/files/${exe}`]: "old exe" }, `${dmg} ${exe}`);
    assert.equal(again.status, 0, again.stdout + again.stderr);
    assert.equal(again.sums, first.sums, "the builds' files, not the earlier attempt's");
  }
  assert.match(collect({ ...built, [`other/${dmg}`]: "x" }, dmg).stdout, /expected exactly one/, "two builds with the same file still stop the release");
  assert.match(collect(built, "missing.dmg").stdout, /found: none/);
  assert.match(collect(built, `${dmg} ${dmg}`).stdout, /listed twice/);
  assert.match(collect(built, "").stdout, /no release files given/);
});
