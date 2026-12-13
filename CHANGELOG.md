# Changelog

All notable changes to KS Utility. Versions follow [Semantic Versioning](https://semver.org/) and come from git tags.

## [0.28.0] - Unreleased

### Added

- **Archive engine (`kotlin/archive-engine/`):** standalone plain Kotlin/JVM module (`com.ks:archive-engine`, package `com.ks.utility.archive`) supporting ZIP/ZIP64/ZipCrypto/WinZip-AES, `.7z` (including `.7z.001` split volumes), `.tar`/`.tar.gz`/`.tar.bz2`/`.tar.xz`, `.gz`/`.bz2`/`.xz`, `SecurityGuards`, `SmartExtractPlanner`, and `.github/workflows/archive-engine.yml` (Phase 1).
- **Archive engine UnRAR JNI bridge (Phase 2):** official RARLAB UnRAR `7.3.2` C++ library compiled per host OS (`macos-arm64`, `windows-x64`, `linux-x64`) with streaming `RAR_TEST` + `UCM_PROCESSDATA` callback isolation (zero C++ disk writes), RAR4/RAR5/solid/multi-volume/encrypted/`-hp` support, `UCM_LARGEDICT` guard, and `ArchiveError.NativeLibraryUnavailable`.
- **Hindi glossary (`lang/hindi-terms.json`, `specs/hindi-style.md`):** added 8 owner-approved terms (`Workflow`, `Autocomplete`, `Command block`, `Workspace`, `Broadcast`, `Preview`, `Composer`, `Branch (Git)`) and 4 archive-domain terms (`Archive`, `Extract`, `Compress`, `Overwrite`, marked `owner review`).

### Changed

- **Selective app notifications (`typescript/tools/affected-apps.mjs`):** registered `"ks-zipextractor"` in `KOTLIN_APPS`, added `ARCHIVE_APPS = ["ks-zipextractor"]`, and routed `kotlin/archive-engine/` and `.github/workflows/archive-engine.yml` to `ARCHIVE_APPS`.

### Fixed

- **Windows release verification (`typescript/tools/release-verify.mjs`):** wait for full process tree exit after `taskkill /PID ... /T /F` in `stopProcessTree` before uninstalling, and pass `/l*v` to `msiexec /x` in `uninstallWindows` with actionable log capture on failure.

## [0.27.0] - 2026-12-13

### Changed

- **Release & CI speedups:** merged Windows verification into the Kotlin `windows` job, reused packaged `ks-tools` across downstream release jobs, cached read-only PROD Gradle dependencies and the Android API 34 emulator system image, folded `baseline` into `publish` using `release-meta`, set `compression-level: 0` on Tauri `release-files`, and added path-aware selective `notify-apps.yml` via `typescript/tools/affected-apps.mjs`.
