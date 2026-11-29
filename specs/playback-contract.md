---
type: Specification
title: Playback contract
description: What a host app may rely on from the playback module - version, transport security, error codes and the capability report.
tags: [playback, api, security, contract]
---

# Playback contract

Version 1, for the [playback module](playback-module.md) (whose API table is part of it). From the
StreamFlix architecture review's hand-off to JaiPlayer (2026-11-29). A host depends only on what the
two specs list.

## Versions

Tags `playback-vMAJOR.MINOR.PATCH`; a breaking change raises MAJOR. `playback-v1.0.0` is made only
with a stable production release and the owner's approval; until then a host pins a commit.

## Pinned streams

`MediaRef(uri, title, serverPins)`: `serverPins` is the set of server keys the host accepts, each a
`ServerPin` - the SHA-256 of the certificate's public key (SubjectPublicKeyInfo), as 64 hex digits
(colons and capitals allowed). The host decides which keys; the module enforces them.

With pins set:

- Every request for the media is made over TLS to a server holding a pinned key: the first one,
  byte ranges, HLS playlists, every segment and key, subtitle links and every redirect.
- A wrong key is refused during the TLS handshake, before the request is sent: error `Untrusted`.
- Plain `http`, including a redirect to it, is refused: `Untrusted`.
- The pin replaces the certificate authority, host name and expiry checks, so a self-signed
  certificate on a bare address works. Rotating a key is the host's job: pass the old and new pins.
- Local files the host hands over (subtitle files) are read as usual.
- Verification cannot be switched off.

| Engine | Pinned streams (`capabilities().pinnedStreams`) |
|---|---|
| Android, Google TV | Yes |
| macOS, Windows | **No**: media with pins is refused with `Untrusted`, never played unchecked ([Desktop](#desktop-pinned-streams)) |

Without pins, https is checked by the platform's own certificate rules, as before. Custom request
headers are not part of version 1: use signed links.

## Errors

`PlaybackState.error` with `status == Error`:

| Code | Meaning | A host may |
|---|---|---|
| `EngineMissing` | Desktop: libVLC cannot be loaded | ask for a reinstall |
| `Network` | The server cannot be reached, or the connection failed | retry |
| `Unauthorized` | The server answered 401 or 403 | renew the link or sign in again |
| `Untrusted` | The server's key or certificate is not accepted, or pins cannot be enforced | pair again; never retry unpinned |
| `Decoder` | Android: a decoder failed or the format exceeds the device | ask the server for a transcode |
| `Unsupported` | The container or codec cannot be played | ask the server for a transcode |
| `CannotOpen` | Any other failure to open (a missing file or page) | show the message |
| `Playback` | Any other failure after playback began | retry from the position |

On desktop libVLC does not say why a stream failed, so after a failed stream the engine asks the
server once for its first byte and reports `Network`, `Unauthorized`, `Untrusted`, `Unsupported`
(the server answers but libVLC cannot play it) or `CannotOpen`. Desktop never reports `Decoder`.
An audio failure alone is not an error: see `audioNotice`.

## Capability report

`PlayerEngine.capabilities()` returns `PlaybackCapabilities`:

| Field | Content |
|---|---|
| `containers` | `mp4`, `mkv`, `webm`, `ts`, ... and `hls` |
| `video` | per codec (`h264`, `hevc`, `vp9`, `av1`, ...): largest width and height (0: no fixed limit), whether HDR profiles decode, hardware or software |
| `audio` | per codec (`aac`, `ac3`, `eac3`, `dts`, `truehd`, ...): decoded here (platform or the app's decoder) and/or passed through to the current output |
| `hdrOutput` | `Platform` (the system shows or tone-maps it) or `ToneMapped` (the app converts to SDR) |
| `pinnedStreams` | whether `serverPins` can be enforced |

Android reads the device's decoders and audio output when called, so passthrough follows what is
connected. Desktop reports the bundled libVLC's software decoders.

## Checked

2026-11-29, a minimal host app with R8 on the API 36 phone emulator, against local https servers
with self-signed keys: the right key plays MP4 (with a seek by byte range) and HLS (playlist and
segments); another key gives `Untrusted` with **no request reaching the server**; so does plain
http, and a redirect to a server with another key (nothing reached it); 403 gives `Unauthorized`,
a self-signed server without pins `Untrusted`, no server `Network`, a missing file `CannotOpen`.
Media3 asks a refused address up to four times before reporting. Desktop: unit tests of the TLS
checks, and the bundled libVLC reporting `Untrusted` and `Network` without sending a request to an
untrusted server. Not checked: subtitle links under pins, a real device, Windows.

## Desktop pinned streams

libVLC 3's public API offers no way to check a server key chosen by the host. Recommended, not yet
built (owner's decision): a loopback proxy in the module, on `127.0.0.1` with a random one-time
path, that fetches with the same pin check, passes byte ranges through and rewrites absolute links
in HLS playlists. libVLC's media callbacks were set aside: they carry one stream and cannot fetch
HLS segments.
