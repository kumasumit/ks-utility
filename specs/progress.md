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

The plan is the suite's [shared player screen](https://github.com/kumasumit/ks-suite/blob/main/specs/plan-playback-ui.md), "After tonight's release: phase 2": all of ks-utility's items in one candidate, then StreamFlix, then JaiPlayer.

- [x] Mac-runner and Windows fixes (on `dev`, above; still to be seen in an app's DEV build).
- [ ] In-app updates with our own signature (the suite's [versioning and signing](https://github.com/kumasumit/ks-suite/blob/main/specs/versioning-signing.md), "Mac in-app updates"): one click, install and reopen. The owner approved in the ks-utility session that an in-app Mac update may skip macOS's check when it passes the signature and checksum checks; the first manual install keeps it. `SHA256SUMS` is signed (Ed25519) in the release workflow with a GitHub secret behind the production approval. Design points: a new `DesktopInstaller` function (the old one unchanged); check signature, checksum, bundle ID and a newer version; swap after quitting, with a backup restored on failure; fall back to open-and-drag when the folder is not writable, the app is translocated or runs from the disk image, or it is a DEV build; two public keys in the app for rotation; the packaged runtime must hold the Ed25519 module; publishing may add the signature file and nothing else. Rust (the Tauri apps) later: Ed25519 needs an approved dependency. What Windows, Android and Google TV allow without a system prompt is to be checked.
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
