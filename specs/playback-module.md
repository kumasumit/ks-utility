---
type: Specification
title: Playback module
description: The playback engine of KS JaiPlayer as a Gradle module that another app can include - its API, how to add it, and what the host app takes on.
tags: [playback, api, module, android, desktop]
---

# Playback module

`:shared:playback` (`shared/playback/`) is the part of KS JaiPlayer that plays media: used by the
app itself and by ks-streamflix. Targets: Android (phone and Google TV) and desktop (macOS,
Windows). It has no screens, navigation, settings storage or plugins. Coordinates for a host:
`com.ks.jaiplayer:playback`. Versions are tags `playback-vMAJOR.MINOR.PATCH`; **none yet** (the first,
`playback-v1.0.0`, waits for the owner's approval), so a host pins a commit.

## API

| | |
|---|---|
| Create | Android: `ExoPlayerEngine(context)`. Desktop: `VlcPlayerEngine.create(locations, extraArgs, hardwareDecoding, videoOutput)` |
| Open | `open(MediaRef(uri, title, serverPins, headers), startPositionMs = 0)`: a `file:` URI (also `content:` on Android) or an `http`/`https` URL, started at once; pins as in the [playback contract](playback-contract.md) |
| Capabilities | `capabilities()`: containers, codecs, HDR output and whether pins work ([contract](playback-contract.md#capability-report)) |
| Control | `play`, `pause`, `seekTo`, `setSpeed` (0.25–4, `playbackSpeeds`), `setVolume`, `setMuted`, `stop`, `release` |
| Tracks | `selectAudioTrack`, `selectSubtitleTrack(id or null)`, `addSubtitle(uri)` (a file or an http(s) URL) |
| Audio presets | `setAudioEffects(video, music)` with `AudioSettings(...).chain(MediaKind)`; what the engine can apply: `audioSupport` ([Audio effects](audio-effects.md)) |
| State | `state: StateFlow<PlaybackState>`: `status` (`Idle`, `Opening`, `Playing`, `Paused`, `Ended`, `Error`), `positionMs`, `durationMs`, `buffering`, `error`, `audioNotice`, `audioPassthrough`, tracks, `speed`, `volume`, `muted`, `hasVideo` |
| Picture | `VideoSurface(engine, modifier, fill)`, a Compose composable the host places in its own screen |
| Media session (Android) | `ExoPlayerEngine.player`, the Media3 player underneath |

Calls return at once and an engine never throws for media it cannot play: it reports `Error`.

**Limits (open):**
- **HLS** plays on Android and Google TV (`media3-exoplayer-hls`, recognised by the `.m3u8` ending;
  checked with a local server on a Pixel 11 and the phone and Google TV emulators). **DASH does not play on
  Android** (it would need `media3-exoplayer-dash`).
- Desktop plays http(s), HLS included (checked with a local server). A stream decodes in software,
  its colours are guessed from the picture's size (no HDR information is read), and a stream that
  never starts is reported as `Error` (`CannotOpen`).
- Custom request headers only with pinned servers (else signed URLs), and no playlist: the host opens the next item.
- Desktop plays pinned media through the module's loopback proxy ([contract](playback-contract.md#desktop-pinned-streams)); a packaged host with its own Java runtime adds the `jdk.crypto.ec` module.

## Adding it to an app

1. Add this repository as a git submodule at `ks-jaiplayer/`, pinned to a commit (its `ks-utility`
   submodule is not needed).
2. In `settings.gradle.kts`: `includeBuild("ks-jaiplayer")`. Included this way, the build offers only
   `:shared:playback` and `:shared:ffmpeg`.
3. `implementation("com.ks.jaiplayer:playback")`. Use the same Kotlin, Compose Multiplatform and
   Android Gradle plugin versions as this repository's `gradle/libs.versions.toml`.
4. Android: set `ndkVersion` to this catalogue's `androidNdk` (to strip the native library); the
   build needs that NDK and CMake, and downloads FFmpeg's source. The host declares the
   `INTERNET` permission, and `usesCleartextTraffic` if it plays plain http. Checked with a minimal
   host app built with R8.
5. Desktop: the app must carry libVLC 3.x with its LGPL plugins and pass its folder to
   `VlcPlayerEngine.create` (`gradle/bundled-vlc.gradle.kts` builds that copy;
   [Bundled libVLC](plan-bundled-vlc-and-plugins.md)). macOS options as in `desktop/mac`'s `Main.kt`
   (`MAC_VLC_ARGS`, `MAC_HARDWARE_DECODING`). For the macOS video layer, build
   `shared/playback/native/JaiVideoLayer.m` as `desktop/mac/build.gradle.kts` does, put the dylib in
   the app's resources, pass `MacVideoLayer.load()` as `videoOutput`, set the system property
   `compose.interop.blending=true` before the window opens, and keep the app's background clear
   where the video is. Without it the surface draws the frames itself.

## What the host app inherits

- **Licences** ([Third-party licences](licences.md)): on Android, FFmpeg's AC-3 and E-AC-3 decoders
  (LGPL 2.1: ship the licence text and offer the source and build script; Dolby patent notes apply);
  on desktop, libVLC and its plugins (LGPL 2.1) and JNA (Apache 2.0 or LGPL). Media3, Compose and
  kotlinx are Apache 2.0. The module's own code is MIT.
- **Added size:** Android: a minimal R8 host app is 2.53 MB (2.47 MB before HLS), of which the FFmpeg libraries are
  0.65 MB (arm64) and 0.52 MB (32-bit ARM) and the code about 0.63 MB compressed. Desktop: the
  module's jar 0.2 MB, JNA 1.9 MB, the Compose and coroutines jars if the host lacks them (about
  21 MB in all for a host with none), the bundled libVLC about 50 MB on disk on macOS, and the video
  layer 60 KB.
