import assert from "node:assert/strict";
import { execFileSync, spawnSync } from "node:child_process";
import { generateKeyPairSync } from "node:crypto";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, statSync, symlinkSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
// @ts-expect-error: a plain JavaScript tool
import { accepted, publicKeyText, signed, SUITE_PUBLIC_KEYS } from "../tools/update-sign.mjs";

const root = fileURLToPath(new URL("../../", import.meta.url));
const tool = fileURLToPath(new URL("../tools/update-sign.mjs", import.meta.url));
const pem = () => generateKeyPairSync("ed25519").privateKey.export({ type: "pkcs8", format: "pem" }) as string;
const throwaway = pem();
const data = Buffer.from("0".repeat(64) + "  app-v1.1.0-macos-arm64.dmg\n");

test("the signature the Kotlin updater is tested with is accepted here too", () => {
  assert.ok(accepted(data, "S6o+U7nXGylc93/t0kcNjWQ1c3hqsHATBnor6ZPN+5IL1SJP7NduI7ADDJ4mewxj/ckrncxIC/m1SRTGQ8hnBQ==", "MCowBQYDK2VwAyEAlFYTQacfaDH6y9oMzAmjE0HVBSCJtveKCUlU4FZmz6A="));
  assert.ok(!accepted(Buffer.from("other"), "S6o+U7nXGylc93/t0kcNjWQ1c3hqsHATBnor6ZPN+5IL1SJP7NduI7ADDJ4mewxj/ckrncxIC/m1SRTGQ8hnBQ==", "MCowBQYDK2VwAyEAlFYTQacfaDH6y9oMzAmjE0HVBSCJtveKCUlU4FZmz6A="));
});

test("a signature is made only when the apps' keys would accept it", () => {
  const key = pem();
  const spare = pem();
  const list = publicKeyText(key) + " " + publicKeyText(spare);
  assert.ok(accepted(data, signed(data, key, list), list));
  assert.ok(accepted(data, signed(data, spare, list), list));
  assert.throws(() => signed(data, pem(), list), /would refuse/);
  assert.throws(() => signed(data, key, ""), /no public key/);
  assert.throws(() => signed(data, "not a key", list), /not a private key/);
});

test("keygen writes a private file once and prints only the public key; sign reads the environment", () => {
  const dir = mkdtempSync(join(tmpdir(), "ks-sign-"));
  try {
    const file = join(dir, "key.pem");
    const printed = execFileSync(process.execPath, [tool, "keygen", file], { encoding: "utf8" }).trim();
    const key = readFileSync(file, "utf8");
    assert.equal(printed, publicKeyText(key));
    assert.ok(!printed.includes("PRIVATE"));
    if (process.platform !== "win32") assert.equal(statSync(file).mode & 0o777, 0o600);
    assert.notEqual(spawnSync(process.execPath, [tool, "keygen", file]).status, 0);
    assert.equal(readFileSync(file, "utf8"), key);
    const sums = join(dir, "SHA256SUMS");
    writeFileSync(sums, data);
    const keys = ["--public-keys", printed];
    execFileSync(process.execPath, [tool, "sign", sums, sums + ".sig", ...keys], { env: { ...process.env, KS_UPDATE_KEY: key } });
    execFileSync(process.execPath, [tool, "verify", sums, sums + ".sig", ...keys]);
    const unset = spawnSync(process.execPath, [tool, "sign", sums, sums + ".sig", ...keys], { env: { ...process.env, KS_UPDATE_KEY: "" }, encoding: "utf8" });
    assert.equal(unset.status, 1);
    assert.match(unset.stderr, /KS_UPDATE_KEY is not set/);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test("the tool and the Kotlin updater hold the same two suite keys", () => {
  const kotlin = readFileSync(join(root, "kotlin/utility-app-update/src/main/kotlin/com/ks/utility/appupdate/DesktopInstaller.kt"), "utf8");
  const held = [...kotlin.matchAll(/"(MCowBQYDK2VwAyEA[A-Za-z0-9+/]+=)"/g)].map((m) => m[1]);
  assert.deepEqual(held, SUITE_PUBLIC_KEYS.split(" "));
  assert.equal(held.length, 2);
  // Each is a readable Ed25519 key, and a stranger's signature is not accepted.
  assert.ok(!accepted(data, signed(data, throwaway, publicKeyText(throwaway)), SUITE_PUBLIC_KEYS));
});

/** The publishing job's signing step, run as the workflow would. */
function signingStep(env: Record<string, string>, tools = true) {
  const workflow = readFileSync(join(root, ".github/workflows/kotlin-app-release.yml"), "utf8");
  const step = workflow.slice(workflow.indexOf("      - name: Sign SHA256SUMS\n"), workflow.indexOf("      - name: Attach the signature\n"));
  const script = step.slice(step.indexOf("        run: |\n") + "        run: |\n".length).split("\n").map((line) => line.slice(10)).join("\n");
  const dir = mkdtempSync(join(tmpdir(), "ks-step-"));
  mkdirSync(join(dir, "release/meta"), { recursive: true });
  writeFileSync(join(dir, "release/meta/SHA256SUMS"), data);
  if (tools) symlinkSync(root, join(dir, "ks-utility-tools"));
  const summary = join(dir, "summary");
  const run = spawnSync("bash", ["-eo", "pipefail", "-c", script], {
    cwd: dir, encoding: "utf8", env: { PATH: process.env.PATH!, RUNNER_TEMP: dir, GITHUB_STEP_SUMMARY: summary, KS_UPDATE_KEY: "", KEYS: "", ...env },
  });
  const file = join(dir, "release/meta/SHA256SUMS.sig");
  const result = { status: run.status, out: run.stdout + run.stderr, signature: existsSync(file) ? readFileSync(file, "utf8") : null, summary: existsSync(summary) ? readFileSync(summary, "utf8") : "" };
  rmSync(dir, { recursive: true, force: true });
  return result;
}

test("the publishing step signs with the key, and releases unsigned without it", { skip: process.platform === "win32" }, () => {
  const keys = publicKeyText(throwaway);
  const done = signingStep({ KS_UPDATE_KEY: throwaway, KEYS: keys });
  assert.equal(done.status, 0, done.out);
  assert.ok(accepted(data, done.signature!, keys));
  assert.ok(!done.out.includes("PRIVATE"));
  const missing = signingStep({});
  assert.equal(missing.status, 0, missing.out);
  assert.equal(missing.signature, null);
  assert.match(missing.summary, /not signed: no KS_UPDATE_KEY/);
  const old = signingStep({ KS_UPDATE_KEY: throwaway }, false);
  assert.equal(old.status, 0, old.out);
  assert.match(old.summary, /pin cannot sign/);
  // A key the apps do not carry stops the publishing: here the suite's keys, by default.
  const foreign = signingStep({ KS_UPDATE_KEY: throwaway });
  assert.notEqual(foreign.status, 0);
  assert.equal(foreign.signature, null);
  assert.ok(!foreign.out.includes("PRIVATE"));
});

/** An openssl that makes Ed25519 keys (the Mac's own LibreSSL does not). */
const openssl = ["openssl", "/opt/homebrew/bin/openssl"].find((path) => spawnSync(path, ["genpkey", "-algorithm", "ed25519"]).status === 0);

// The suite's keys are made with openssl (ks-suite-private/scripts/make-update-keys.sh).
test("a key made by openssl signs, and its public key in base64 DER accepts the signature", { skip: openssl === undefined && process.platform !== "linux" }, () => {
  assert.ok(openssl, "no openssl with Ed25519");
  const dir = mkdtempSync(join(tmpdir(), "ks-openssl-"));
  try {
    const file = join(dir, "key.pem");
    execFileSync(openssl, ["genpkey", "-algorithm", "ed25519", "-out", file]);
    const der = execFileSync(openssl, ["pkey", "-in", file, "-pubout", "-outform", "DER"]);
    assert.equal(der.length, 44);
    const publicKey = der.toString("base64");
    const key = readFileSync(file, "utf8");
    assert.match(key, /^-----BEGIN PRIVATE KEY-----/);
    const sums = join(dir, "SHA256SUMS");
    writeFileSync(sums, data);
    execFileSync(process.execPath, [tool, "sign", sums, sums + ".sig", "--public-keys", publicKey], { env: { ...process.env, KS_UPDATE_KEY: key } });
    assert.ok(accepted(data, readFileSync(sums + ".sig", "utf8"), publicKey));
    // openssl agrees with the signature.
    writeFileSync(join(dir, "sig.bin"), Buffer.from(readFileSync(sums + ".sig", "utf8").trim(), "base64"));
    writeFileSync(join(dir, "pub.der"), der);
    execFileSync(openssl, ["pkeyutl", "-verify", "-rawin", "-pubin", "-keyform", "DER", "-inkey", join(dir, "pub.der"), "-in", sums, "-sigfile", join(dir, "sig.bin")]);
    // What keygen makes for a later rotation has the same two forms.
    const own = join(dir, "own.pem");
    const printed = execFileSync(process.execPath, [tool, "keygen", own], { encoding: "utf8" }).trim();
    assert.equal(execFileSync(openssl, ["pkey", "-in", own, "-pubout", "-outform", "DER"]).toString("base64"), printed);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});
