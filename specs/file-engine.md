---
type: Specification
title: File engine
description: The ks-utility module kotlin/file-engine - type detection, safe read-only document parsing (TXT, MD, CSV, DOCX, XLSX), legacy DOC/XLS rejection, seekable chunked AES-256-GCM storage, and archive delegation.
tags: [file, document, markdown, csv, docx, xlsx, crypto, aes-gcm, module, security]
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
| Error model | `FileResult<T>`, `DocumentResult`, `FileEngineError` | Sealed `UnsupportedFormat`, `MalformedDocument`, `SizeLimitExceeded`, `ZipBomb`, `XxeAttempt`, `SecurityViolation`, `CryptoError`, `ArchiveFailure`, `IoError`. |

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
