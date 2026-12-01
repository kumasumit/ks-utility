---
type: Reference
title: Progress
description: The checkpoint of ks-utility's work, where a new session starts.
tags: [progress]
---

# Progress

## Checkpoint 2026-11-30 (end of phase 1)

- **Released:** `v0.22.0` at `d937932` ([usage](usage.md)); `main` is there. The suite's orchestrator reports all eight app releases published.
- **On `dev`, untagged:** `5b01922` and later.
  - [Release workflow](release-workflow.md): one Mac job per Kotlin release (build, then verify the dmg), a named "macOS runner" failure when none comes, and the engine's Mac check left out of the release pull request (`ce3e477`).
  - The Windows build makes the app image the version check reads (`5f4f96f`).
  - A DEV build fails on the release's version check, allowing for its own DEV version (`5b01922`).
- **Checked:** CI, and the Playback engine check on all three systems at `5b01922` (run 46473333804, the Mac job on its runner).
- **Not yet verified:** the release workflow's changes have not run in an app's build. Try them in a DEV build with the app pinned at the `dev` commit and its caller at `@dev`.

## Phase 2

Checkpoint 2026-12-01: the candidate is the `dev` commit "fix(playback-ui): the TV resume hint follows the focus" (after `3dfb211`), untagged, for StreamFlix and JaiPlayer to pin. Checked: the repository's tests; the phone emulator (MKV seek, a file that cannot be sought, songs); the real Mac with the bundled libVLC (subtitles above the controls, the song screen) and a packaged probe app (a foreign signature refused, a signed update installed and reopened). The candidate to pin is `68c0a27` (CI green): the controls are measured on every layout so subtitles stand above them (KS JaiPlayer's finding), the resume answers stack on an upright phone, and Sound level names are no longer cut; checked on the phone sideways and upright and on the 32, 55 and 100 inch emulators. Before it, `fae0a69` (TV resume hint, openssl key tests; CI green). Emulator rounds on it with `sample-host` (release, R8), 2026-12-01, no crash: the API 36 phone (MKV resume at 5:00 and skip, a file that cannot be sought, songs and their queue, the Sound panel opens); Google TV at 55 inch (resume hint by focus, songs, the next song by itself, cannot-seek notice, Sound panel with Auto reached by Right, hint on its own line) and at 32, 43, 50, 65, 75, 85 and 100 inch (resume hint both ways, Sound panel, song screen; 43 and 65 inch had a system font scale of 1.3 left by another session, where the Sound panel scrolls and nothing overlaps). The Pixel and the TV were not available (owner, 2026-12-01). Tag only after the owner passes both apps' hand tests. After the owner's Pixel test that evening, a file's only audio track names no language ("fix(playback-ui): an only audio track names no language", which widens the song-only `4b54319`): that commit replaces `68c0a27` as the one to pin; checked by the module's tests and their pictures, not on a device. Then KS JaiPlayer's Pixel finding: "fix(playback-ui): a swipe from the top or bottom edge is the system's", now the one to pin; on the API 36 phone emulator with the system bars hidden, JaiPlayer's swipe from the bottom edge changed the volume before the fix and not after, and a swipe inside the picture still does. The picture-in-picture part was not tried. Then the built-in Fit/Fill button (the owner), "feat(playback-ui): a Fit/Fill button wherever there is a picture", now the one to pin: pressed on the phone emulator (fills and fits back) and with the remote on the 55 inch TV emulator (a 16:9 file, so only the button changes there); not tried on a Mac window or with a music video on a device. Then the Pixel batch (hold: the apps get one commit after the TV findings): the four-corner icon, a pause for phone calls, opaque Queue panel, controls clear of revealed system bars. On the phone emulator with a simulated call: ringing paused, play during it and a file opened during it stayed paused, nothing resumed after it; revealed bars cover no row. Unexplained pauses (one in each app on the Pixel, not reproduced): no cause found in the engine; it now logs why playback stopped (`playback-engine` in logcat). One path found and closed (not proven to be the cause): the media Play and Pause keys both toggled, so a headset's Play while playing paused; now each only does its own. Sent to the phone emulator: Play while playing and Pause while paused do nothing, Play/Pause toggles. TV findings (KS StreamFlix): Android subtitles are now laid out against the screen in Fill (phone emulator: same size and place as in Fit); on desktop libVLC still zooms them. A thin green line at the bottom of 3840x2026 VP9 on a MediaTek TV: not reproduced here and no fault found in the surface code (sized from the cropped video size; the system crops the buffer); likely the decoder's padding sampled at the edge when composed, unproven, nothing changed.

### Owner's hand check on real devices
In each app's DEV build on the candidate:
- **TV (55 inch, remote):** the resume question (the hint says "OK resumes" or "OK starts over" by the focused button); the Sound panel (Auto beside Custom equalizer, Left and Right between them, the hint on its own line, all readable from the sofa); an MKV that could not be sought before (for example "The Vvaan") skips and resumes; a video that cannot be sought says so and still plays; a song without a picture (cover, names, queue, Previous and Next, controls stay, Back leaves) and a music video; the next song follows by itself.
- **Pixel:** the same MKV and songs; a song goes on playing with the screen off or the app in the background, with its media notification (the app's own part); the song screen held upright and on its side, with real cover art.
- **Mac:** subtitles stand above the controls while they show and go back after, in a window, full screen, and with the video filling the window; songs.
- **Mac in-app update:** only from the second signed release: the first signed version installs by dragging; then Update installs in `/Applications` and reopens. Check the release page lists `SHA256SUMS.sig` (a warning in the run says why if not).
- **Windows (not tried on real hardware):** subtitles with controls shown; an update still opens the installer.

Known limit seen on the Mac: for a web server that ignores byte ranges, libVLC says it can seek, and a seek ends playback (as before this phase).

- [x] Mac-runner and Windows fixes (on `dev`, above; still to be seen in an app's DEV build).
- [x] In-app updates with our own signature ([app updates](app-update.md#signed-updates), [release workflow](release-workflow.md#update-signature)): `DesktopInstaller.install` (Mac in place; Windows checked, then its installer), `UpdateSignature`, `update-sign.mjs`, signing after the approval. Tried end to end with a packaged probe app on the Mac. The suite's two public keys are in `DesktopInstaller`; the owner set `KS_UPDATE_KEY` in ks-streamflix and ks-jaiplayer (2026-12-01). **Not tried:** the signing steps in a real run (a production rehearsal shows the key path), an app's own build, `/Applications`. Android, Google TV and Windows without a prompt were not built; Rust later.
- [x] MKV seek (`972df28`): Media3 1.12.0-rc01 does the same, so a wrapper hands Media3 the Cues position ([playback contract](playback-contract.md), "Seeking"). Upstream already has open pull requests (androidx/media 3588 among them), so no report was filed.
- [x] Seeking said and refused seeks shown (`cb34a63`): `PlaybackState.seekable`, `refusedSeeks`.
- [x] U21 songs (`e94a7b1`): `EpisodeItem.song`; media session and background stay the apps' ([shared player screen](playback-ui.md)).
- [x] The Audio button always shown (done in `v0.22.0`).
- [x] TV Sound panel overlap (`a3a5636`).
- [x] Mac: subtitles above the controls (`61f81b0`), through libVLC's core; checked with the bundled libVLC.
- [ ] Phone: playback goes on after returning from the app switcher (see the suite's plan).
- [ ] TV resume question: the hint says "OK resumes" while Start over has the focus.
- [ ] Open from earlier: desktop sound modes are not matched in loudness; a Windows HLS stall; `download-baseline.json`'s `earlier` list is for the suite's download report to take off.
- Left alone until the owner asks: the DEV build profile's other speed options.
