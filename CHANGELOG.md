# Changelog

All notable changes to KS Utility. Versions follow [Semantic Versioning](https://semver.org/) and come from git tags.

## [0.29.0] - Unreleased

### Added

- **File engine (`kotlin/file-engine/`):** standalone plain Kotlin/JVM module (`com.ks:file-engine`, package `com.ks.utility.file`) with `FileTypeDetector` (`PDF`, `TXT`, `MD`, `CSV`, `DOCX`, `XLSX`, `DOC`, `XLS`, `IMAGE`, `AUDIO`, `VIDEO`, `ARCHIVE`, `UNKNOWN`), safe read-only parsers (`TXT`, `MD`, RFC-4180 `CSV`, clean-room OOXML `DOCX`/`XLSX` using `ArchiveEngine` + hardened SAX XML (no StAX, so Android can use it; KU-041) blocking DTD/XXE/macros/zip bombs with 200 MiB default cap), legacy OLE2 `DOC`/`XLS` `DocumentResult.UnsupportedLegacyFormat`, `extractSearchableText`, `FileEngineError`, seekable chunked `AES-256-GCM` store (`ChunkedAesGcm` `KSENC1` + `KeyWrapper`), unified `FileEngine` facade (archive delegation, atomic writes, symlink-loop-safe traversal), and `.github/workflows/file-engine.yml`.
- **PDF in the file engine (`kotlin/file-engine/`, `kotlin/file-engine-android/`):** `com.ks.utility.file.pdf` opens PDFs from a file or bytes under `PdfLimits` (200 MiB, 10,000 pages, 40 MP / 16,384 px renders, 30 s open and render timeouts), gives page count and sizes, and renders a page to PNG (`PdfEngine.thumbnail` for page 1) through each OS's own renderer, no PDF library: macOS CoreGraphics (a small C helper built at build time), Windows `Windows.Data.Pdf` (through Windows PowerShell), Android `android.graphics.pdf.PdfRenderer` (`AndroidPdfRenderer`, new module `com.ks:file-engine-android`); password-protected, malformed, zero-page and over-limit PDFs fail with `MalformedDocument`, `SizeLimitExceeded` or the new `FileEngineError.PdfFailure`.
- **Windows PDF renderer keeps one process per open document (`kotlin/file-engine/`):** `PdfEngine.desktop()` on Windows now starts one long-lived Windows PowerShell process when a document opens (never at app start) and speaks a length-prefixed protocol over stdin/stdout (open the PDF once, then page sizes and PNG renders), instead of a process per call; a request over its time limit kills the process (`TIMEOUT`, the next call reopens), `close()`, a JVM shutdown hook and a `Cleaner` end it, and a blocked PowerShell is `RENDERER_UNAVAILABLE`. On the owner's laptop the first thumbnail drops from about 6 s to about 0.6 s and further pages from about 5.3 s to about 11 ms (the old per-call exit crashed in the AMD graphics driver, `RENDER_FAILED`). No public API change; the macOS helper stays one process per call. Also documents the packaging exclude that keeps the macOS helper out of Android apps and records the owner's 2026-12-14 decisions (see `specs/file-engine.md`).
- **Encrypted store for offline downloads (`kotlin/file-engine/`, `kotlin/file-engine-android/`):** `EncryptedFileWriter` writes a download chunk by chunk into a `KSENC1` part file, resumes after a crash at the last whole chunk (`resumeOffset` for an HTTP `Range`), and finishes atomically; a resumed chunk whose bytes differ from the torn chunk on disk fails with the new `CryptoErrorReason.RESUME_MISMATCH` before anything is written, so a GCM nonce is never reused. `ChunkedAesGcm` gains `verify`, `openDecryptedInputStream` and `decryptToBytes(path)` (thumbnails, photos). Device keys per app and OS user: `MasterKeyWrapper` (AES-256-GCM key wrap with a context), `DeviceMasterKey` (macOS Keychain or Windows DPAPI through `OsSecretStore`; only a reference on disk), and `AndroidKeystoreKeyWrapper` (non-exportable Android Keystore key). JCA only, no new dependency. See `specs/encrypted-store.md`.
- **Playback engine encrypted media source (`kotlin/playback-engine/`):** added `EncryptedMediaSource`, `SeekableDataSource`, `SeekableDataSourceFactory`, `ChannelSeekableDataSource`, Android Media3 `SeekableEncryptedDataSource`, and Desktop libVLC `libvlc_media_new_callbacks` integration (`CallbackMediaSession`) so host apps can stream/seek encrypted media in memory with zero plaintext written to disk.

### Changed

- **Selective app notifications (`typescript/tools/affected-apps.mjs`, `.github/workflows/notify-apps.yml`):** added `FILE_APPS = ["ks-streamflix"]` and routed `kotlin/file-engine/` and `.github/workflows/file-engine.yml` to `FILE_APPS`; added `repoFullName`/`APP_REPOS` (`--repos-json`) mapping `ks-tv-launcher` to `kumarsumit17/ks-tv-launcher` and all other apps to `kumasumit/<app>`, handling external-owner token permission failures gracefully.
- **CI, workflow & cache speedups (`.github/workflows/`):** aligned `file-engine.yml` UnRAR cache key (`archive-engine-unrar-...`) with `archive-engine.yml`; replaced `kotlin-app-release.yml` post-job Gradle dependency cache downloads with a `lookup-only: true` probe + `actions/cache/save` on miss only; switched `android`/`mac`/`windows`/`sizes` checkouts in `kotlin-app-release.yml` to `fetch-depth: 1` (`sparse-checkout: specs/` in `sizes`); taught `ci-passed` in `kotlin-app-release.yml` and `tauri-app-release-check.yml` to accept the latest non-docs commit's green CI run when only `specs/**`, `**/*.md`, or `docs/**` changed since; added pinned `Swatinem/rust-cache` to `ci.yml` (`rust` job) and `ks-utility-bump.yml` (`kind == 'tauri'`).
- **Size budgets (`typescript/tools/size-check.mjs`):** mapped `-windows-x64-setup.exe` NSIS installers to `windowsSetupExe` (and `infix:windowsSetupExe`).

### Fixed

- **Android: Matroska with Tracks after the clusters no longer hangs (`KU-042`, `kotlin/playback-engine/`, `kotlin/playback-ui/`):** a Matroska/WebM file whose Tracks element stands after its first Cluster (old Lavf58.29 muxes) never got a decoder and showed the audio-only placeholder for ever; the extractor wrapper (`ChainedCues.kt`) now looks at the file's first 64 KB and fails at once with `PlayerError.Unsupported` and the new `PlaybackState.unsupportedLayout = true` (no new `PlayerError` value, so no host breaks; the public API dump gains the field). `playback-ui` shows the new `error.unsupportedLayout` ("This file can't be played on this device.", with Hindi). Desktop is unaffected. Not built: playing such files, and a no-track timeout (see `specs/playback-contract.md`).
- **Desktop player title wrapping (`KU-040` / `JP-021`, `kotlin/playback-ui/`):** switched `DesktopControlsAt` top bar to weighted `Row` layout with `softWrap = false, maxLines = 1, overflow = TextOverflow.Ellipsis` and added single-line ellipsis bounds to `AudioOnly` (`PlayerScreen.kt`) so titles at `480x360` dp never wrap or overlap.
- **macOS `dev-loop.sh` install safety (`typescript/tools/dev-loop.sh`):** changed default `KS_APPLICATIONS` root from `/Applications` to `$HOME/Applications/aiDevTest`, enforced strict refusal of any `/Applications*` or `/System*` install target (including symlink resolution), and gated all `rm -rf` calls behind `safe_rm_rf` restricting deletions to non-empty paths inside `$HOME/Applications/aiDevTest` or `$HOME/`.

## [0.28.0] - 2026-12-14

### Added

- **Archive engine (`kotlin/archive-engine/`):** standalone plain Kotlin/JVM module (`com.ks:archive-engine`, package `com.ks.utility.archive`) supporting ZIP/ZIP64/ZipCrypto/WinZip-AES, `.7z` (including `.7z.001` split volumes), `.tar`/`.tar.gz`/`.tar.bz2`/`.tar.xz`, `.gz`/`.bz2`/`.xz`, `SecurityGuards`, `SmartExtractPlanner`, and `.github/workflows/archive-engine.yml` (Phase 1).
- **Archive engine UnRAR JNI bridge (Phase 2):** official RARLAB UnRAR `7.3.2` C++ library compiled per host OS (`macos-arm64`, `windows-x64`, `linux-x64`) with streaming `RAR_TEST` + `UCM_PROCESSDATA` callback isolation (zero C++ disk writes), RAR4/RAR5/solid/multi-volume/encrypted/`-hp` support, `UCM_LARGEDICT` guard, and `ArchiveError.NativeLibraryUnavailable`.
- **Hindi glossary (`lang/hindi-terms.json`, `specs/hindi-style.md`):** added 8 owner-approved terms (`Workflow`, `Autocomplete`, `Command block`, `Workspace`, `Broadcast`, `Preview`, `Composer`, `Branch (Git)`) and 4 archive-domain terms (`Archive`, `Extract`, `Compress`, `Overwrite`, owner-approved).

### Changed

- **Selective app notifications (`typescript/tools/affected-apps.mjs`):** registered `"ks-zipextractor"` in `KOTLIN_APPS`, added `ARCHIVE_APPS = ["ks-zipextractor"]`, and routed `kotlin/archive-engine/` and `.github/workflows/archive-engine.yml` to `ARCHIVE_APPS`.

### Fixed

- **Windows release verification (`typescript/tools/release-verify.mjs`):** wait for full process tree exit after `taskkill /PID ... /T /F` in `stopProcessTree` before uninstalling, and pass `/l*v` to `msiexec /x` in `uninstallWindows` with actionable log capture on failure.

## [0.27.0] - 2026-12-13

### Changed

- **Release & CI speedups:** merged Windows verification into the Kotlin `windows` job, reused packaged `ks-tools` across downstream release jobs, cached read-only PROD Gradle dependencies and the Android API 34 emulator system image, folded `baseline` into `publish` using `release-meta`, set `compression-level: 0` on Tauri `release-files`, and added path-aware selective `notify-apps.yml` via `typescript/tools/affected-apps.mjs`.
