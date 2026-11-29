---
type: Policy
title: Dependencies
description: Utilities use only the standard library; no third-party dependencies.
tags: [dependencies, policy]
---

# Dependencies

- A utility uses only its language's standard library: the Kotlin standard library (no Android SDK), the Rust standard library, and the JavaScript language and web-standard APIs for TypeScript.
- No third-party libraries. `rust/Cargo.toml` has no `[dependencies]` and `package.json` has no `dependencies`. If a utility cannot be written without one, it does not belong here; it goes into the app that needs it, under that app's own dependency rules.
- Tests use only what ships with the toolchain: `kotlin("test")`, `cargo test`, and Node's built-in test runner.
- Never hand-write TLS, cryptography or other security-critical code as a utility. Apps use a maintained library for those.
- No analytics, crash-reporting or ad SDKs, ever.

## The one exception: the playback engine
`kotlin/playback-engine` (the owner, 2026-11-29) uses what playback needs: Media3, Compose Multiplatform, kotlinx-coroutines and JNA, builds FFmpeg's AC-3 and E-AC-3 decoders from pinned source, and bundles libVLC for desktop hosts from a pinned download ([licences](playback-licences.md)). Nothing else in this repository may use them. A new dependency of the engine still needs the owner's approval.
