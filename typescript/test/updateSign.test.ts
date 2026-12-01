import assert from "node:assert/strict";
import { execFileSync, spawnSync } from "node:child_process";
import { generateKeyPairSync } from "node:crypto";
import { mkdtempSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
// @ts-expect-error: a plain JavaScript tool
import { accepted, publicKeyText, signed } from "../tools/update-sign.mjs";

const tool = fileURLToPath(new URL("../tools/update-sign.mjs", import.meta.url));
const pem = () => generateKeyPairSync("ed25519").privateKey.export({ type: "pkcs8", format: "pem" }) as string;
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
    execFileSync(process.execPath, [tool, "sign", sums, sums + ".sig", ...keys], { env: { ...process.env, UPDATE_SIGNING_KEY: key } });
    execFileSync(process.execPath, [tool, "verify", sums, sums + ".sig", ...keys]);
    const unset = spawnSync(process.execPath, [tool, "sign", sums, sums + ".sig", ...keys], { env: { ...process.env, UPDATE_SIGNING_KEY: "" }, encoding: "utf8" });
    assert.equal(unset.status, 1);
    assert.match(unset.stderr, /UPDATE_SIGNING_KEY is not set/);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});
