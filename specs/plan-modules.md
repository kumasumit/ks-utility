---
type: Plan
title: One module per helper
description: Draft, awaiting the owner's approval - restructure ks-utility so that each helper is its own module, feature or export, and an app depends only on the ones it uses, without changing any app.
tags: [plan, modules, layout, build, size]
---

# One module per helper

**Status:** draft, awaiting the owner's approval. Nothing in code, layout or workflows changes until then. Made by Claude Sonnet 5.5 (`claude-sonnet-5-5`), reasoning effort 20 (the session's setting), 2026-11-29, in the ks-utility session.

The owner asked for a folder structure in which each module is exported as its own package, so an app requires only what it needs.

## Today, and the honest size effect

| Language | Today | Depends on | Used by |
|---|---|---|---|
| Kotlin | One library `com.ks:utility` with the packages `appupdate` and `lang` (about 860 lines, a 69 KB jar before shrinking), no outside libraries. `lang` uses `appupdate`'s internal JSON reader | Standard library | All six Kotlin apps use the updater; StreamFlix also calls `lang` directly |
| Kotlin | `kotlin/playback-engine`, already a build of its own, taken only by apps that play media | Media3, Compose, JNA, FFmpeg, libVLC | JaiPlayer, StreamFlix (once switched) |
| Rust | One crate with 12 modules (`app_update`, `atomic`, `backoff`, `content_disposition`, `content_range`, `file_name`, `http_date`, `media_type`, `message`, `ranges`, `sha256`, `token_bucket`), independent of each other, no dependencies. There is no `lang` module: `message` sends codes the interface translates | Standard library | Download Manager (most modules), Forge (`app_update`, `atomic`, `sha256`) |
| TypeScript | One package whose root exports `appUpdate`, `format` and `lang/*`; `appUpdate` takes only a type from `lang` | Web standard APIs | The two Tauri apps |
| Shared | `lang/` (the English and Hindi catalogue, the Hindi terms) | | Every app |

**The size saving is near zero today.** Every app must use the updater and the languages, which are most of what a small app takes, and R8, the Rust linker and the front-end bundlers already drop code nothing calls. The whole Kotlin library is 69 KB before shrinking, against app files of 1 MB and more (KS Beam's phone APK, v1.7.2: 1.07 MB), so the most any split could save is a small part of those 69 KB.

**The gain is for later:** a future helper that is heavy (a library, native code, assets, a long build) can be taken only by the apps that need it, adds nothing to the others' files, builds and licences, and a change to one helper builds and tests only that helper. The playback engine already works this way.

## Layout

### Kotlin
| Module | Coordinates | Holds | Depends on |
|---|---|---|---|
| `kotlin/json` | `com.ks.utility:json` | The small JSON reader both helpers use | |
| `kotlin/app-update` | `com.ks.utility:app-update` | `com.ks.utility.appupdate` | `json` |
| `kotlin/lang` | `com.ks.utility:lang` | `com.ks.utility.lang` | `json` |
| `kotlin/` (the wrapper) | `com.ks:utility`, as today | No code: `api` of `app-update` and `lang` | both |
| `kotlin/playback-engine` | `com.ks.utility:playback-engine`; `com.ks:playback-engine` stays as a wrapper | The engine, unchanged | its libraries |
| A future helper | `com.ks.utility:<helper>` | | |

- Package names do not change, so no import changes.
- The light modules stay in the one `kotlin/` build apps already include. The playback engine **stays a build of its own**: joining it would make every app configure Android and Media3. A future heavy helper is also a build of its own.
- The JSON reader is `internal` today, and `internal` does not cross modules: it becomes public behind an opt-in annotation that says it is for ks-utility only.
- If the engine's new coordinates need a second project only to keep the old ones, keeping `com.ks:playback-engine` alone is acceptable; decide when it is done.

### Rust
One crate, one Cargo feature per module (`app-update`, `atomic`, and so on; `sha256` and the others stay separate), `default` naming all of today's modules, so `ks-utility = { git, tag }` gives the same API as now. An app that wants less sets `default-features = false` and lists its features. A heavy future module is a feature that is **not** in `default`, with its dependencies optional.

### TypeScript
One package. Subpath exports `ks-utility/app-update`, `ks-utility/format`, `ks-utility/lang` (and one per future helper), `"sideEffects": false` (after checking that no module does work on import), and the root export kept as it is.

### Languages
`lang/` stays where it is: the shared catalogue and term list, used by every language's helper and by the language-file check.

## Rules
- One module (Kotlin), feature (Rust) or subpath (TypeScript) per helper.
- A heavy library lives only in its own module, never in the mandatory ones (updater, languages) or in anything they depend on. Today's [no third-party dependencies](dependencies.md) rule is unchanged; a module that needs one needs the owner's exception, as the playback engine has.
- A module may depend on another ks-utility module, never on an app, and never in a circle.
- Each module has its own tests and an API check: Kotlin's binary-compatibility validator for each Kotlin module (the wrapper's API is the sum of its two), the crate's tests per feature (each alone, and all together) for Rust, and a test of each export for TypeScript.
- CI runs on path filters: a change builds and tests the modules it touches and those that depend on them; a change to shared build files builds all. Today only the playback engine has CI of its own.

## ks-suite-check
Added with the modules:
- an app depends only on published names: a Kotlin coordinate, a Cargo feature or an export that ks-utility's list declares (a typo or an internal module such as `json` fails);
- the mandatory helpers are present: the updater (as today, with its stated exception) and the languages (language files, as today, and the `lang` module or its wrapper where the app translates in code). A Rust app with `default-features = false` must keep `app-update`.

## Versions
One ks-utility tag for all modules, as today: no module has a version of its own. The change is **MINOR** (new coordinates, features and exports). It is **not breaking**: `com.ks:utility`, the default features and the root export give what they give today, with the same package and function names. That is a claim to prove before the tag, not to assume: the public API of the wrapper matches the library's before the split, and every app builds and passes its tests with only its pin moved.

## Migration
1. Inside ks-utility on `dev`: split the modules, add the wrapper, features and exports, the API checks and CI. Apps change nothing.
2. Prove it: the checks above, and each app built against that commit (the active group in a DEV build, the others by build and tests).
3. The `ks-suite-check` rules, accepting both the wrapper and named modules.
4. Release it as a ks-utility tag with the owner's approval.
5. Each app moves to named modules **only when it is next worked on**, in its own commit. The wrapper stays; removing it would be a breaking change and is not planned.

## Timing
After the playback-engine switch and StreamFlix's phase 1 release, in a **later** ks-utility release than the one that carries the engine, the DEV speed work and the Apple silicon rule. Work on it does not start on `dev` before that release is tagged, so it cannot delay either.

## Costs and risks
| Cost or risk | Mitigation |
|---|---|
| Work and a retest of every app's build for a size gain near zero | Do it only for the future gain; skip or postpone if no heavy helper is expected |
| A split changes behaviour or the API by accident | API checks, unchanged package names, tests move with their code |
| Gradle configures more modules in every app's build | The light modules are tiny; heavy ones are separate builds; measure the configuration time before and after |
| Duplicate classes if an app takes both the wrapper and a module | Both resolve to the same projects in one included build; checked by building a host that does |
| A Rust feature combination that does not compile | Test each feature alone and all together |
| More files, CI jobs and rules to keep | One catalogue, one tag, one list of published names |
| An app moves late and depends on the wrapper for long | Allowed: the wrapper is permanent |

## What the owner approves
1. The restructure itself, knowing the size saving today is near zero and the value is for future helpers.
2. The layout: the coordinates above (including the extra `json` module), all of today's modules in Rust's `default`, the TypeScript subpaths.
3. The new `ks-suite-check` rules.
4. The timing, and a MINOR release for it. The release itself is approved separately, like every ks-utility tag.
