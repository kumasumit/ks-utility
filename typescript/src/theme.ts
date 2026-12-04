// The System, Light and Dark choice (specs/plan-theme.md): mode only, never colours. Each app
// keeps its own light and dark palettes, as CSS variables under `[data-theme="light|dark"]`.
// Standard library only; the words are the catalogue's `common.theme.*` keys.

/** Which of an app's two palettes is in use; "system" follows the OS and changes with it. */
export type ThemeMode = "system" | "light" | "dark";

/** The three choices, in the order they are listed (radio buttons or a segmented control, never a toggle). */
export const THEME_MODES: readonly ThemeMode[] = ["system", "light", "dark"];

/** The mode `stored` names (case and surrounding spaces ignored); "system" for a missing or unknown value. */
export function parseThemeMode(stored: unknown): ThemeMode {
  const value = typeof stored === "string" ? stored.trim().toLowerCase() : "";
  return THEME_MODES.find((m) => m === value) ?? "system";
}

/** Whether the app draws its dark palette; `systemIsDark` is what the system says now. */
export function isDarkTheme(mode: ThemeMode, systemIsDark: boolean): boolean {
  return mode === "system" ? systemIsDark : mode === "dark";
}

/** The part of `matchMedia`'s answer that `applyTheme` reads. */
export interface MediaQueryListLike {
  matches: boolean;
  addEventListener(type: "change", listener: (event: { matches: boolean }) => void): void;
  removeEventListener(type: "change", listener: (event: { matches: boolean }) => void): void;
}

/** The part of an element `applyTheme` writes: `data-theme` and CSS `color-scheme`. */
export interface ThemeRoot {
  setAttribute(name: string, value: string): void;
  style: { colorScheme: string };
}

/**
 * Applies `mode` to `root` (the page's `<html>`): sets `data-theme="light|dark"` and CSS
 * `color-scheme`, so form controls and scroll bars match. While the mode is "system" it follows
 * `(prefers-color-scheme: dark)` and its changes. Returns a function that stops listening; call
 * `applyTheme` again, after that, when the choice changes.
 *
 * `root` and `matchMedia` default to the page's; they are parameters for tests and other hosts.
 */
export function applyTheme(
  mode: ThemeMode,
  root: ThemeRoot = (globalThis as { document?: { documentElement: ThemeRoot } }).document!.documentElement,
  matchMedia: ((query: string) => MediaQueryListLike) | undefined = (globalThis as { matchMedia?: (query: string) => MediaQueryListLike }).matchMedia?.bind(globalThis),
): () => void {
  const set = (dark: boolean) => {
    root.setAttribute("data-theme", dark ? "dark" : "light");
    root.style.colorScheme = dark ? "dark" : "light";
  };
  if (mode !== "system" || !matchMedia) {
    set(isDarkTheme(mode, false));
    return () => {};
  }
  const query = matchMedia("(prefers-color-scheme: dark)");
  const follow = (event: { matches: boolean }) => set(event.matches);
  set(query.matches);
  query.addEventListener("change", follow);
  return () => query.removeEventListener("change", follow);
}
