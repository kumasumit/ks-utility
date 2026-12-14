---
type: Specification
title: File engine
description: The ks-utility module kotlin/file-engine - type detection, safe read-only document parsing (TXT, MD, CSV, DOCX, XLSX), PDF through each OS's own renderer, legacy DOC/XLS rejection, seekable chunked AES-256-GCM storage, and archive delegation.
tags: [file, document, markdown, csv, docx, xlsx, pdf, crypto, aes-gcm, module, security]
---

# File engine

`kotlin/file-engine` is a standalone plain Kotlin/JVM Gradle module (`com.ks:file-engine`, package `com.ks.utility.file`) targeting JDK 17 (`jvmToolchain(17)`, Kotlin `2.4.21`). It builds cleanly with zero Android SDK, Compose, Apache POI, or LibreOffice dependencies — relying strictly on the JDK 17 standard library, `kotlin-stdlib`, `kotlinx-coroutines-core`, and `com.ks:archive-engine` (`includeBuild("../archive-engine")`).

Hosts such as `KS HomeHub` (`ks-streamflix`) include it via Gradle `includeBuild` to index and inspect documents, verify uploads safely, manage chunk-encrypted offline media/documents without touching disk in plaintext, and delegate archive formats cleanly.

## Capabilities & public API

| Area | Public entry points | Notes |
|---|---|---|
| Type detection | `FileTypeDetector.detect`, `FileEngine.detect`, `FileType` | Inspects magic bytes + OOXML `.zip` contents (`word/document.xml`, `xl/workbook.xml`), OLE2 (`D0 CF 11 E0`), PDF, text heuristics, and extension fallback (`PDF`, `TXT`, `MD`, `CSV`, `DOCX`, `XLSX`, `DOC`, `XLS`, `IMAGE`, `AUDIO`, `VIDEO`, `ARCHIVE`, `UNKNOWN`). |
| Document parsers | `DocumentReader.read`, `DocumentReader.readStream`, `FileEngine.readDocument`, `FileEngine.readEncryptedDocument`, `DocumentReadOptions` | Safe read-only parsing with configurable `maxBytes` (default `200 MiB`), row/column/cell limits (`100_000` rows, `1_024` columns, `65_536` chars/cell), and zip limits (`10_000` entries, `100.0` compression ratio). |
| Search indexing | `DocumentReader.extractSearchableText`, `FileEngine.extractSearchableText` | Flattens headings, paragraphs, lists, code fences, table cells, and sheets across `TXT`, `MD`, `CSV`, `DOCX`, and `XLSX`. |
| Encrypted store | `ChunkedAesGcm` (`KSENC1`), `KeyWrapper`, `EncryptedHeader`, `EncryptedFileInfo` | Seekable chunked `AES-256-GCM` format with per-chunk authenticated decryption directly in memory (zero plaintext temp files on disk). |
| Archive & FS helpers | `FileEngine` archive delegates, `writeAtomically`, `writeBytesAtomically`, `walkDirectorySafely` | Delegates `.zip`/`.cbz`/`.rar`/`.7z`/`.tar*` to `ArchiveEngine`; writes via sibling temp files + `ATOMIC_MOVE`; traverses directories tracking canonical inode/path sets to stop symlink loops. |
| PDF | `PdfEngine.desktop`, `PdfEngine.thumbnail`, `PdfRenderer`, `PdfDocument`, `PdfLimits`, `PdfSafety`; Android: `AndroidPdfRenderer` in `kotlin/file-engine-android` | Page count, page sizes, render page N to PNG through the OS's own renderer, no PDF library (see "PDF" below). |
| Error model | `FileResult<T>`, `DocumentResult`, `FileEngineError` | Sealed `UnsupportedFormat`, `MalformedDocument`, `SizeLimitExceeded`, `ZipBomb`, `XxeAttempt`, `SecurityViolation`, `CryptoError`, `ArchiveFailure`, `IoError`, `PdfFailure` (with a `PdfFailureReason`). |

## Read-only document parsing (`com.ks.utility.file.doc`)

- **TXT & Markdown:** Parses UTF-8 text (respecting `charset` option and byte caps) into `PlainTextDocument` or `MarkdownDocument` (`MarkdownBlock`: headings, paragraphs, bullet/ordered lists, fenced code blocks, GFM tables, blockquotes, thematic breaks, and `TextSpan.Link` validating safe URL schemes such as `http`/`https`/`mailto` cleanly with zero network fetches).
- **CSV:** Streaming RFC-4180 parser handling CRLF/LF, quoted fields, escaped `""` quotes, and multiline quoted cells into `TableDocument` (`SheetTable`) with configurable row/column/cell caps.
- **DOCX & XLSX (clean-room OOXML):** Opens `.zip` containers strictly through `ArchiveEngine` (enforcing Zip-Slip checks, `maxBytes` default `200 MiB`, `maxEntries`, and `maxCompressionRatio`), extracts/reads relevant XML parts (`word/document.xml`, `word/_rels/document.xml.rels`, `xl/workbook.xml`, `xl/_rels/workbook.xml.rels`, `xl/sharedStrings.xml`, worksheets), flags presence of `vbaProject.bin` via `hasIgnoredMacros` without executing macros, and parses XML with hardened SAX (`javax.xml.parsers.SAXParserFactory`, present on JDK 17 and Android API 26+; never StAX `javax.xml.stream`, which Android lacks, KU-041): `<!DOCTYPE`/`<!ENTITY` declarations are refused by a byte-level check (UTF-8, and UTF-16 when the bytes say so) before any parser runs -> `FileEngineError.XxeAttempt`; the parser is also set to secure processing, `disallow-doctype-decl`, no external general/parameter entities, no external DTD loading and no XInclude (each feature optional, since Android's parser lacks some), and every DTD, non-predefined entity or entity-resolution callback is refused. Worksheets are streamed (no DOM), with the row, column and cell caps enforced while reading; reading stops at the row cap.
- **Legacy DOC / XLS:** Magic-byte detection of OLE2 (`D0 CF 11 E0`) or `.doc`/`.xls` files returns `DocumentResult.UnsupportedLegacyFormat` cleanly without crashing.

## Seekable chunked AES-256-GCM (`com.ks.utility.file.crypto`)

1. **Header (`KSENC1`, 64 bytes):** Stores 6-byte magic (`KSENC1`), format version (`1`), flags, `chunkSize` (default `64 KiB`), `plaintextSize` (uint64), 16-byte random `fileId`, 12-byte random `baseNonce`, and reserved bytes.
2. **Per-chunk authentication & anti-reordering:** Chunk `i` derives its unique 96-bit GCM nonce by XORing bytes `[4..11]` of `baseNonce` with the big-endian 64-bit `chunkIndex`, and authenticates AAD consisting of the 64-byte header + big-endian `chunkIndex` + `isFinal` flag + `chunkPlaintextLen`. Reordering, swapping chunks between files/positions, flipping bits, truncating final chunks, or passing a wrong key fails GCM tag verification (`CryptoErrorReason.WRONG_KEY_OR_TAMPERED` / `CHUNK_REORDER_OR_SWAP` / `TRUNCATED`).
3. **Random-access streaming:** `openDecryptedChannel(...)` and `readRange(...)` decrypt ONLY the intersecting chunks into bounded memory buffers — plaintexts are never written to disk. Playback integration in `kotlin/playback-engine` wraps this channel via `EncryptedMediaSource` / `ChannelSeekableDataSource` for both Android Media3 (`DataSource`) and Desktop libVLC (`libvlc_media_new_callbacks`).
4. **Key wrapping:** `KeyWrapper` abstracts host OS keystores (Android Keystore, macOS Keychain, Windows DPAPI) so wrapped DEKs can be stored cleanly alongside metadata.

## PDF (`com.ks.utility.file.pdf`)

Each OS's own PDF renderer, no PDF library (owner-approved HomeHub plan: "PDF uses OS renderers (no PDF library)"; no PDFBox, pdf.js, MuPDF, Pdfium build or browser engine).

| Platform | Renderer | How the JVM reaches it |
|---|---|---|
| macOS (Apple silicon) | CoreGraphics `CGPDFDocument` + ImageIO PNG | `native/pdf/ks_pdf_mac.c`, about 200 lines of C built by the Gradle task `compilePdfHelper` with the Mac's `clang` on Apple silicon hosts (ad-hoc signed), bundled as `natives/macos-arm64/ks_pdf_mac` with its SHA-256, staged in `~/Library/Caches/com.ks.utility.file/pdf/` and checked before each use. |
| Windows 10/11 | `Windows.Data.Pdf` (WinRT) | `ks-pdf-windows.ps1` (a resource) run by the Windows PowerShell 5.1 that ships with Windows, from its absolute path, as `-EncodedCommand` (no script file, no execution policy), arguments in environment variables. |
| Android (API 26+) | `android.graphics.pdf.PdfRenderer` | `kotlin/file-engine-android` (`com.ks:file-engine-android`, `AndroidPdfRenderer(scratchDir)`), in-process on one worker thread per document. |
| Linux | none | `PdfEngine.desktop().isAvailable` is false; `open` fails with `RENDERER_UNAVAILABLE`. |

**API.** `PdfRenderer.open(PdfSource.File(path) | PdfSource.Bytes(bytes), PdfLimits)` gives `FileResult<PdfDocument>`; `PdfDocument` has `pageCount`, `pageSize(i)` (points, crop box with `/Rotate` applied), `renderPage(i, targetWidthPx)` (a `PdfPageImage`: PNG on white, height from the aspect ratio) and `close()`. `PdfEngine.thumbnail(renderer, source, widthPx = 256)` is page 1. Desktop hosts call `PdfEngine.desktop()`; Android hosts construct `AndroidPdfRenderer(context.cacheDir)`, which also offers `renderBitmap` (no PNG round trip). A host's `jvmSharedMain` code takes a `PdfRenderer` and its `desktopMain`/`androidMain` pick the implementation.

**Errors.** Over `maxBytes`: `SizeLimitExceeded`. No `%PDF-` header in the first 1 KiB, garbage, a file the OS cannot read, or zero pages: `MalformedDocument(format = PDF)`. Otherwise `FileEngineError.PdfFailure(reason, detail)`: `PASSWORD_PROTECTED` (an empty user password is tried, so permissions-only PDFs open), `TOO_MANY_PAGES`, `RENDER_TOO_LARGE`, `PAGE_OUT_OF_RANGE`, `TIMEOUT`, `RENDER_FAILED`, `RENDERER_UNAVAILABLE`, `CLOSED`. Truncated files are repaired by the OS renderer or refused; either way a result, never a crash.

**Limits (`PdfLimits`, defaults).** `maxBytes` 200 MiB (the plan's preview limit), `maxPages` 10,000, `maxRenderPixels` 40 megapixels, `maxRenderDimension` 16,384 px, `openTimeoutMillis` and `renderTimeoutMillis` 30 s. The size checks (`PdfSafety.preflight`, `PdfSafety.renderSize`) are shared by every platform.

**Why a process per call on desktop.** PDFs are untrusted: a crash or hang inside the OS renderer stays in the helper process, which is killed (with its children) at the time limit; its stdout is capped at the size of the asked bitmap. `PdfSource.Bytes` goes through stdin, so it is never written to disk. On Android the renderer runs in-process (the OS has no other way); a render over time returns `TIMEOUT` and the document closes itself when the stuck call ends. Cost: one process start per call: a few ms on macOS (the whole macOS test class runs in about 0.5 s); Windows PowerShell start-up is slower and not yet measured (expected under about a second per call), to be timed on the Windows laptop.

**No JavaScript, actions or network.** All three renderers only rasterise: none runs PDF JavaScript, follows link, launch or URI actions, or opens a connection (tested with a PDF carrying `/OpenAction` JavaScript, a `/Launch` and a `/URI` link). A self-applied macOS sandbox (`sandbox_init("no-network")`) was tried and left out: the call kills the process when its parent is itself sandboxed.

**Why this structure.** `file-engine` stays a plain JVM module (no Android SDK, as the repository's rule asks): it holds the interface, the shared limits and both desktop renderers, chosen at run time by OS. Android code needs the Android Gradle plugin, so it is a separate small Android library, `kotlin/file-engine-android` (AGP 9.5.2 with its built-in Kotlin at 2.4.21, compileSdk 37, minSdk 26, as `playback-engine`), that depends only on `com.ks:file-engine`. A KMP conversion of `file-engine` was not chosen: it would change how every host includes the module. The Windows helper is PowerShell rather than a compiled C++/WinRT or C# program because it needs no toolchain on any build machine and nothing installed on the user's; a compiled helper can replace it later behind the same protocol.

**Text search.** Not offered yet. What each OS gives: macOS PDFKit has `PDFDocument.findString` (CoreGraphics alone has only a content-stream scanner); Windows.Data.Pdf has no text access; Android's `PdfRenderer` gains text and search only in Android 15+ (`PdfRenderer.Page.getTextContents`/`searchText`). A later step may add search where it exists.

**Tests.** `PdfRendererTest` renders PDFs the tests write themselves (`TestPdfs`: 3 pages with a rotated one, an RC4 password-protected and a permissions-only encrypted PDF, zero pages, garbage, truncated at four points, 14,400 pt and 1 x 100,000 pt pages, 30 pages against a cap of 10, hostile actions) and checks page counts, sizes and pixel colours, for real on macOS (here and on CI) and Windows (CI); on Linux it checks the clean `RENDERER_UNAVAILABLE`. `PdfSafetyTest` covers the shared limits on every host. The `File engine` workflow prints the PDF test counts that ran on macOS and Windows, and builds and lints `file-engine-android` on Linux.

## PDF status (2026-12-14)

- **Done:** API and shared limits in `file-engine`; macOS CoreGraphics helper (8 renderer tests pass on this Mac and CI); Windows.Data.Pdf through PowerShell (the same 8 renderer tests ran and passed on CI's Windows 2025 runner, run 49224691319); Android `AndroidPdfRenderer` in `kotlin/file-engine-android` (builds and lints; CI job `android`).
- **Not yet tested on a device:** the Android renderer has no instrumented test in this repository (none exists here). Next: try it in KS HomeHub's DEV build on the Pixel and Google TV (open, thumbnail, password-protected, broken file, a large scanned PDF), or add an instrumented test with the same `TestPdfs`.
- **Not tested on real hardware:** Windows ran on CI only; run the HomeHub DEV build on the owner's Windows laptop (`ssh win-test`) and time a page (PowerShell start-up).
- **Left for later:** text search where the OS offers it; a compiled Windows helper if PowerShell is too slow or blocked (Constrained Language Mode under AppLocker/WDAC makes WinRT unavailable, so `open` fails with `RENDER_FAILED`); a page-image cache in the host; a public API check for `file-engine-android` (the binary-compatibility validator does not see AGP's built-in Kotlin).
- **Known:** a `file-engine` JAR built on a Mac carries the 53 KB macOS helper, also inside Android apps built there (unused, harmless); Windows and Linux builds do not.
