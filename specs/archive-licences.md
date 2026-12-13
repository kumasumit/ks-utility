---
type: Reference
title: Archive engine licences
description: The licence of every library used or planned in kotlin/archive-engine and their transitive dependencies.
tags: [licences, dependencies, archive]
---

# Archive engine licences

`ks-utility` and KS-Suite apps are MIT-licensed. Every dependency in `kotlin/archive-engine` is verified against the suite rule that third-party components must allow MIT distribution without copyleft propagation. Checked 2026-12-13.

| Component | Version | Used for | Licence | Fits MIT | Scope |
|---|---|---|---|---|---|
| Clean-room ZIP/ZIP64, ZipCrypto decrypt, WinZip AES-128/192/256 | In-tree | `.zip` parsing, creation, and encryption via JDK `Inflater`/`Deflater` and JCE (`PBKDF2WithHmacSHA1`, `AES/ECB/NoPadding`, `HmacSHA1`) | MIT | Yes | Production (`main`) |
| `org.jetbrains.kotlin:kotlin-stdlib` | `2.4.21` | Kotlin standard library | Apache-2.0 | Yes | Production (`main`) |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core` | `1.11.0` | Cooperative cancellation & `Dispatchers.IO` suspending engine API | Apache-2.0 | Yes | Production (`main`) |
| `org.apache.commons:commons-compress` | `1.28.0` | `.7z` (`SevenZFile`/`SevenZOutputFile`), `.tar*`, `.gz`/`.bz2` codecs, ZIP `Deflate64`/`BZip2` decode, `MultiReadOnlySeekableByteChannel` | Apache-2.0 | Yes | Production (`main`) |
| `commons-codec:commons-codec` (transitive of `commons-compress`) | `1.19.0` | Checksum / codec utilities inside `commons-compress` | Apache-2.0 | Yes | Production (transitive) |
| `commons-io:commons-io` (transitive of `commons-compress`) | `2.20.0` | Stream builders and I/O helpers inside `commons-compress` | Apache-2.0 | Yes | Production (transitive) |
| `org.apache.commons:commons-lang3` (transitive of `commons-compress`) | `3.18.0` | String/reflection utilities inside `commons-compress` | Apache-2.0 | Yes | Production (transitive) |
| `org.tukaani:xz` | `1.12` | `.xz`, `.tar.xz`, 7z LZMA2, and ZIP LZMA (method 14) codecs | 0BSD / Public Domain | Yes | Production (`main`) |
| `org.jetbrains:annotations` | `23.0.0` | JetBrains nullability annotations (transitive) | Apache-2.0 | Yes | Compile/runtime (transitive) |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` & `kotlin("test")` | `1.11.0` / `2.4.21` | Unit test suite only | Apache-2.0 | Yes | Test-only (`test`) |
| `org.jetbrains.kotlinx.binary-compatibility-validator` | `0.18.2` | Build-time public ABI validation (`apiCheck` / `apiDump`) | Apache-2.0 | Yes | Build plugin only (not shipped) |

## Planned Phase 2 component (RAR extraction)

- **RARLAB official UnRAR C++ source (`native/unrar/`, not yet added in Phase 1):** Source-available UnRAR license (freeware, permits bundling for RAR decompression provided UnRAR source/restrictions are respected and RAR compression algorithm is not reverse-engineered to create RAR archives). Exact upstream version, tarball SHA-256, and unmodified `license.txt` will be pinned and recorded here when Phase 2 is implemented.
- **Not used:** `junrar` (only supports RAR4, lacks RAR5), `sevenzipjbinding` (LGPL/unmaintained multi-arch JNI), `zip4j` (replaced by our clean-room ZIP/WinZip-AES implementation to avoid extra third-party footprint and keep WinZip AE-1/AE-2 + Zip-Slip guards fully transparent).
