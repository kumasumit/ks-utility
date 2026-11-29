---
type: Plan
title: One module per helper
description: "Draft for the owner's approval: split ks-utility's Kotlin helpers into one module each, add per-helper exports in TypeScript, so apps take only what they use."
tags: [plan, modules, layout, size]
---

# One module per helper

**Status:** draft for the owner's approval (gate 1). Nothing changes until it is approved. Made by Claude Opus 5.5 · medium effort, 2026-11-29, in the KS-Suite orchestrator session.

Goal: each helper is its own module (or export); an app declares only what it uses, and a heavy helper can never reach an app that does not ask for it.

## Today

| Helper | Kotlin | Rust | TypeScript | Used by |
|---|---|---|---|---|
| Updater | inside `com.ks:utility` (`kotlin/`) | `ks_utility::app_update` | `appUpdate.ts` | every app (suite rule) |
| Languages | inside `com.ks:utility` | `ks_utility::lang` | `lang` | every app (suite rule) |
| Formatting | — | — | `format.ts` | some |
| Playback engine | its own build, `kotlin/playback-engine` | — | — | JaiPlayer, Streamflix |

[Dependencies](dependencies.md): every helper uses only the standard library, except the playback engine.

## What it saves, honestly

- **Nearly nothing today.** Every app must ship the updater and languages; they have no libraries; R8 (Android), the Rust compiler and JavaScript bundlers already drop code an app does not call. The only heavy helper, the playback engine, is already separate.
- **The gain is for later:** a future helper that needs more (a larger standard-library area, or an approved exception like the engine) stays out of apps that don't use it, and an app's build compiles and tests only what it takes.

## Decisions

| # | Decision |
|---|---|
| M1 | **Kotlin, standard-library helpers:** `kotlin/` becomes a multi-module build with one module per helper: `app-update` (`com.ks.utility:app-update`) and `lang` (`com.ks.utility:lang`). Future helpers get their own module. |
| M2 | **Wrapper kept:** `com.ks:utility` stays, as an empty module that exposes `app-update` and `lang` (`api(...)`). Every app keeps building unchanged: same `includeBuild("ks-utility/kotlin")`, same dependency line. |
| M3 | **Heavy helpers are separate builds,** like `kotlin/playback-engine`: their own `settings.gradle.kts`, included by an app only when it uses them (`includeBuild("ks-utility/kotlin/playback-engine")`). An app that doesn't include it never configures Android, Compose or native build plugins, so its build stays fast and its plugin versions are not constrained. |
| M4 | **TypeScript:** subpath exports per helper (`ks-utility/app-update`, `ks-utility/lang`, `ks-utility/format`), `"sideEffects": false`, and the root `.` export kept. |
| M5 | **Rust: no change.** Modules (`ks_utility::app_update`, `ks_utility::lang`) already split it, the crate has no dependencies, and unused code is not compiled in. Cargo features are added only if a helper ever needs a dependency (which [Dependencies](dependencies.md) currently forbids). |
| M6 | **No module depends on an app,** and a helper module depends on another only when it must (for example, `app-update` using `lang` for its messages), declared in its build file. |

## Layout after the change

```text
ks-utility/
  kotlin/
    settings.gradle.kts      includes :app-update, :lang, :utility
    app-update/              com.ks.utility:app-update
    lang/                    com.ks.utility:lang
    utility/                 com.ks:utility (wrapper: api app-update, lang)
    playback-engine/         separate build: com.ks.utility:playback-engine (+ internal ffmpeg, sample-host)
  rust/                      unchanged
  typescript/src/            one folder or file per helper, exported by subpath
  lang/                      the shared en/hi catalogue, unchanged
  package.json               subpath exports added
```

## Rules

- One module (Kotlin) or subpath (TypeScript) per helper; new helpers start that way.
- Standard-library helpers live in `kotlin/` as modules; a helper with an approved dependency gets its own build next to it, never a module of `kotlin/`.
- Each module has its own tests and a binary-compatibility check (Kotlin's validator), so an accidental API change fails CI.
- CI path filters: a change builds and tests only the modules and builds it touches, plus the wrapper.
- `ks-suite-check` checks that an app depends only on published ks-utility modules (wrapper, named modules, or separate builds), that the updater and languages are present, and that no app depends on another app.

## Versions

One ks-utility tag for all modules, as today. This change is a **MINOR** (new modules and exports, nothing removed): the wrapper and the root TypeScript export keep every current app building, and the API is unchanged.

## Migration

1. Inside ks-utility on `dev`: move `appupdate` and `lang` sources into their modules with `git mv` (history kept), add the wrapper, the subpath exports, the API checks and the path filters. Package names stay `com.ks.utility.appupdate` and `com.ks.utility.lang`, so app code changes nothing.
2. Try it: one app in the active group pins the `dev` commit in a DEV build, unchanged, to prove the wrapper works.
3. After the owner approves ks-utility's release pull request: tag, and the bump moves every app as usual.
4. Apps switch from the wrapper to named modules only when they are next worked on; nothing forces it. The wrapper is removed only by a later decision, once no app uses it.

**Rollback:** until the tag, nothing in any app changes; after it, the wrapper means no app has to change back.

## Timing

After the playback-engine switch and Streamflix phase 1's release, in a later ks-utility release. It must not delay either.

## Costs and risks

| Cost or risk | Mitigation |
|---|---|
| A layout change inside ks-utility | `git mv` keeps history; packages and API unchanged |
| An app breaks on the new layout | The wrapper keeps the old coordinates; a DEV build proves it before the tag |
| Little size saving now | Stated plainly above; the rule protects future size |
| More build files to look after | Two small modules and a wrapper; new helpers follow the same template |

## For the owner to approve

The decisions M1 to M6, the rules, and the timing.
