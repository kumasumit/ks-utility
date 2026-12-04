---
type: Plan
title: Theme mode
description: A shared light, dark and system-default theme choice in ks-utility (Kotlin, TypeScript, Rust), with its text in the shared catalogue, so every app offers it the same way.
tags: [theme, dark-mode, settings, plan]
---

# Theme mode

**Status:** Approved by the owner, 2026-12-04. Implemented on `dev`, untagged (2026-12-04): Kotlin module `utility-theme`, `typescript/src/theme.ts` (subpath `ks-utility/theme`), Rust `theme`, and the four `common.theme.*` keys; the Hindi words (System default, Light, Dark) are marked owner review in the [Hindi style guide](hindi-style.md). No app uses it yet.

## The rule (same shape as the language rule)
- Three choices: **System default** (the starting value), **Light** and **Dark**.
- System default follows the OS and changes with it while the app runs, without a restart.
- A choice applies at once and is remembered per OS user. DEV and PROD keep their own choice.
- Where to find it: Settings, then Appearance, then Theme, as three options (radio buttons or a segmented control), never a toggle.

## What ks-utility gives (mode only, never colours)
Each app keeps its own palette, so ks-utility decides only which of the app's two palettes is in use.

- **Kotlin** (new module `utility-theme`, standard library only): `enum class ThemeMode { SYSTEM, LIGHT, DARK }`, `ThemeMode.parse(stored: String?)` (unknown or missing gives `SYSTEM`), `mode.storedValue` (`"system"`, `"light"`, `"dark"`) and `mode.isDark(systemIsDark: Boolean)`. A Compose app passes `isSystemInDarkTheme()`, which changes with the OS.
- **TypeScript** (`theme.ts`, its own export): the same type and `parse`. `applyTheme(mode, root = document.documentElement)` sets `data-theme="light|dark"` and CSS `color-scheme`. While the mode is `system`, it follows `matchMedia("(prefers-color-scheme: dark)")` and its changes. It returns a function that stops listening.
- **Rust** (`theme` module, standard library only): the same enum, `parse` and `stored_value`, for a Tauri app's settings file. The app sets its window with Tauri's own `set_theme` (`None` for system), so the title bar matches.
- **Catalogue** (`lang/`): `common.theme.title`, `common.theme.system`, `common.theme.light`, `common.theme.dark`, in English and Hindi. The Hindi follows the [Hindi style guide](hindi-style.md) ("Theme थीम" is already there), and its new terms go to the owner for review.

## Per platform
- **Android, Google TV:** Compose `MaterialTheme` with the app's light and dark colour schemes. Google TV apps may stay dark-only. Each app's own spec says which apps do.
- **macOS, Windows (Compose Desktop):** the same, and the Windows title bar follows the mode (known gap in `specs/plan-per-platform.md`).
- **Tauri apps:** CSS variables under `[data-theme]` plus the window's `set_theme`.
- **Chrome extension:** `applyTheme` in its pages.

## Tests
Parse and stored values both ways; `isDark` for all six combinations; `applyTheme` with a fake `matchMedia` (system change followed, stop listening, a fixed mode ignores the system); the language-file check covers the four keys.

## Open (owner)
- Which apps first: the active group (JaiPlayer, StreamFlix) or Download Manager with the signed updates?
- Should it become a suite rule ("every app offers System, Light, Dark through ks-utility"), checked by `ks-suite-check` like the updater?
