import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { THEME_MODES, applyTheme, isDarkTheme, parseThemeMode, type MediaQueryListLike, type ThemeMode } from "../src/theme.ts";

test("stored values: parse both ways, unknown and missing give the system default", () => {
  assert.deepEqual([...THEME_MODES], ["system", "light", "dark"]);
  for (const mode of THEME_MODES) assert.equal(parseThemeMode(mode), mode);
  for (const bad of [undefined, null, "", " ", "auto", "Black", "dark mode", 0, {}]) assert.equal(parseThemeMode(bad), "system", String(bad));
  assert.equal(parseThemeMode(" DARK "), "dark");
});

test("isDark for all six combinations", () => {
  const table: [ThemeMode, boolean, boolean][] = [
    ["system", false, false], ["system", true, true], ["light", false, false], ["light", true, false], ["dark", false, true], ["dark", true, true],
  ];
  for (const [mode, system, dark] of table) assert.equal(isDarkTheme(mode, system), dark, `${mode} ${system}`);
});

/** A fake page and `matchMedia`, so the OS can change under the test. */
function fake(dark: boolean) {
  const attributes: Record<string, string> = {};
  const root = { setAttribute: (n: string, v: string) => void (attributes[n] = v), style: { colorScheme: "" } };
  const listeners = new Set<(e: { matches: boolean }) => void>();
  const query: MediaQueryListLike & { queries: string[] } = {
    matches: dark,
    queries: [],
    addEventListener: (_t, l) => void listeners.add(l),
    removeEventListener: (_t, l) => void listeners.delete(l),
  };
  const matchMedia = (q: string) => (query.queries.push(q), query);
  const os = (now: boolean) => {
    query.matches = now;
    for (const l of [...listeners]) l({ matches: now });
  };
  return { root, attributes, listeners, matchMedia, os, query };
}

test("system follows the OS while the app runs, and stops when told to", () => {
  const f = fake(false);
  const stop = applyTheme("system", f.root, f.matchMedia);
  assert.deepEqual(f.query.queries, ["(prefers-color-scheme: dark)"]);
  assert.equal(f.attributes["data-theme"], "light");
  assert.equal(f.root.style.colorScheme, "light");
  f.os(true);
  assert.equal(f.attributes["data-theme"], "dark");
  assert.equal(f.root.style.colorScheme, "dark");
  f.os(false);
  assert.equal(f.attributes["data-theme"], "light");
  stop();
  assert.equal(f.listeners.size, 0);
  f.os(true);
  assert.equal(f.attributes["data-theme"], "light", "no longer followed");
});

test("a fixed mode ignores the system and listens to nothing", () => {
  for (const [mode, expected] of [["light", "light"], ["dark", "dark"]] as const) {
    const f = fake(mode === "light");
    const stop = applyTheme(mode, f.root, f.matchMedia);
    assert.equal(f.attributes["data-theme"], expected);
    assert.equal(f.root.style.colorScheme, expected);
    assert.equal(f.listeners.size, 0);
    f.os(mode === "dark" ? false : true);
    assert.equal(f.attributes["data-theme"], expected);
    stop();
  }
});

test("changing the choice: the old listener is stopped, the new mode applies at once", () => {
  const f = fake(true);
  const stop = applyTheme("system", f.root, f.matchMedia);
  assert.equal(f.attributes["data-theme"], "dark");
  stop();
  const next = applyTheme("light", f.root, f.matchMedia);
  assert.equal(f.attributes["data-theme"], "light");
  assert.equal(f.listeners.size, 0);
  next();
});

test("without matchMedia the system default is light", () => {
  const f = fake(true);
  applyTheme("system", f.root, undefined);
  assert.equal(f.attributes["data-theme"], "light");
});

test("the catalogue has the four theme keys in English and Hindi", () => {
  for (const lang of ["en", "hi"]) {
    const messages = JSON.parse(readFileSync(new URL(`../../lang/common/${lang}.json`, import.meta.url), "utf8"));
    for (const key of ["title", "system", "light", "dark"]) assert.ok(String(messages[`common.theme.${key}`] ?? "").length > 0, `${lang} common.theme.${key}`);
  }
});
