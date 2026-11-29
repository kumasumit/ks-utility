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

Tags `playback-vMAJOR.MINOR.PATCH`, on the commit of a production release; they build and publish
nothing by themselves. MAJOR: a breaking change to anything these two specs list (a removed or
changed call, field, error code meaning or security rule, or a new `PlayerError` value, since hosts
match them all). MINOR: an addition that breaks no host, such as desktop pinned streams. PATCH: a
fix. `playback-v1.0.0` is made only with a stable production release and the owner's approval; until
then a host pins a `dev` commit, in DEV builds only.

## Pinned streams

`MediaRef(uri, title, serverPins, headers)`: `serverPins` is the set of server keys the host accepts, each a
`ServerPin` - the SHA-256 of the certificate's public key (SubjectPublicKeyInfo), as 64 hex digits
(colons and capitals allowed). The host decides which keys; the module enforces them.

With pins set:

- Every request for the media is made over TLS to a server holding a pinned key: the first one,
  byte ranges, HLS playlists, every segment and key, subtitle links and every redirect.
- A wrong key is refused during the TLS handshake, before the request is sent: error `Untrusted`.
- Plain `http`, including a redirect to it, is refused: `Untrusted`.
- The pin replaces the certificate authority, host name and expiry checks, so a self-signed
  certificate on a bare address works. Rotating a key is the host's job: pass the old and new pins.
- `headers` (an authorization header, say) go with every one of those requests. They are refused
  without pins, so they never travel to an unchecked server; with several pins, every pinned server
  gets them. `MediaRef.toString()` leaves their values out.
- Local files the host hands over (subtitle files) are read as usual.
- Verification cannot be switched off.

| Engine | Pinned streams (`capabilities().pinnedStreams`) |
|---|---|
| Android, Google TV | Yes |
| macOS, Windows | **No**: media with pins is refused with `Untrusted`, never played unchecked ([Desktop](#desktop-pinned-streams)) |

Without pins, https is checked by the platform's own certificate rules, as before, and no custom
headers can be set: use signed links.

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
With a server that demands an authorization header: HLS and MP4 play with it on every request (no
request refused), and without it `Unauthorized`.
Media3 asks a refused address up to four times before reporting. Desktop: unit tests of the TLS
checks, and the bundled libVLC reporting `Untrusted` and `Network` without sending a request to an
untrusted server. Not checked: subtitle links under pins, a real device, Windows.

## Desktop pinned streams

Whether libVLC 3 can be told to trust one key: **no**. Its TLS options are a directory of trusted
certificates (`gnutls-dir-trust`) and the system's trust (`gnutls-system-trust`, and Secure
Transport on macOS); none takes a key hash, each still checks the host name, and a certificate
accepted that way is not a pin. Then, in the hand-off's order:

1. **libVLC's media callbacks fed by a checked host connection:** carry one stream, so they could
   play a single file with seeking but cannot fetch HLS playlists' segments. Not enough alone.
2. **A loopback proxy** (recommended, **not built**: a security design the owner decides): in the
   module, on `127.0.0.1`, a random port and a secret per session in the path; fetches with the same
   pin check, passes byte ranges through, rewrites absolute links in HLS playlists.

## Size a desktop host adds

On macOS: the bundled libVLC 50 MB on disk (measured 2026-11-29), the module's jar 0.2 MB, JNA
1.9 MB, the video layer 60 KB, and about 21 MB of Compose and coroutine jars for a host that has
none ([Playback module](playback-module.md#what-the-host-app-inherits)). Android: a minimal host app
with R8 is 2.5 MB.
