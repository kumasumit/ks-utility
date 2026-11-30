---
type: Specification
title: Shared player screen
description: What ks-utility's playback-ui module gives an app - the player screen, episode controls, its small public API, its test kit and what is not done yet.
tags: [playback, ui, api, player-screen]
---

# Shared player screen

`kotlin/playback-ui` (`com.ks:playback-ui`), the player screen of the suite's [shared player screen plan](https://github.com/kumasumit/ks-suite/blob/dev/specs/plan-playback-ui.md), made from KS JaiPlayer's screen with its history. Built on the [playback engine](playback-module.md). **Not in any release yet:** it ships in a tag only after both apps' DEV builds have used it and the owner has tested them (the plan's U9). No app uses it today.

## Adding it to an app

Both builds are included: `includeBuild("ks-utility/kotlin/playback-engine")` and `includeBuild("ks-utility/kotlin/playback-ui")`; dependencies `com.ks:playback-ui` and, for tests, `com.ks:playback-ui-testkit`. The build needs Node 23.6 or later (the language files).

```kotlin
val holder = PlayerStateHolder(engine, scope, navigator, marks, { settings })
// in the interface
val state by holder.state.collectAsState()
PlayerScreen(
    state,
    onEvent = { if (it == PlayerEvent.Close) leave() else holder.onEvent(it) },
    config = PlayerConfig(PlayerFormFactor.Tv),
    slots = PlayerSlots(video = { m, fill -> VideoSurface(engine, m, fill) }),
    theme = PlayerTheme(appColors),
)
```

## API

The checked file is `kotlin/playback-ui/api/desktop/playback-ui.api`; `apiCheck` fails on a change to it.

| Type | What it is |
|---|---|
| `PlayerScreen(state, onEvent, config, slots, modifier, theme)` | The screen (package `…playbackui.ui`) |
| `PlayerUiState`, `NextEpisodeCard` | What the screen draws |
| `PlayerEvent` (sealed) | What the viewer did. `Close`, `ToggleFullScreen` and `AddSubtitle` are the app's; handle with `else`, later versions may add events |
| `PlayerConfig`, `PlayerFormFactor`, `BrightnessControl` | What is switched on, per device |
| `PlayerSlots`; `PlayerControlButton`, `PlayerControlMenu`, `PlayerMenuChoice` | The app's picture, buttons, panels and keys |
| `PlayerTheme` | The app's colours and type |
| `PlayerStateHolder` | Makes the state from the engine and the app's data, and acts on events |
| `EpisodeNavigator`, `EpisodeList`, `EpisodeItem`, `EpisodeSettings` | The app's episodes and the viewer's choices |
| `PlaybackMarks`, `PlaybackMark`, `MarkKind`, `MarkSource` | The app's intro, recap and credits marks |
| `markKindOfChapter`, `marksFromChapters` | Marks from chapter names, English and Hindi |
| `PlayerDebugLog`, `redactForLog` | An opt-in log without addresses or keys |
| Test kit: `navigatorProblems`, `marksProblems`, `markProblems`, `FakeEngine` | Contract tests an app runs on its own data |

A replaced function stays at least one MINOR release, `@Deprecated` with its replacement.

## Episode behaviour

- **Skip intro, Skip recap:** while inside the mark; the button fades after 8 s unused and returns with the controls; Back hides it. "Skip automatically" skips once.
- The next episode's intro is skipped only when Skip intro was pressed on the one before.
- **Next episode card:** at the credits mark, else 20 s before the end; counts 10 s of playing time; Watch credits (or Back) keeps this episode. Without "play next automatically" it only offers. None on the last episode.
- **Previous:** in the first 5 s the earlier episode, later the start; no button on the first episode.
- **Are you still watching?** After three episodes in a row that played on with no input, the third's successor pauses and asks; the answering press only resumes.
- On TV a button that appears takes the focus.

## Chapters

`PlaybackState.chapters` is read by the desktop engine. **Android and Google TV give none** (Media3 does not report container chapters), so there an app's marks come from its own data.

## Dependencies

Compose Multiplatform (runtime, UI, foundation, Material 3 and resources) on top of the engine's ([Dependencies](dependencies.md)).

## Checked and not checked

Desktop tests on the Mac: the episode rules, the state holder with a stand-in engine, the test kit, redaction, keys on desktop and TV, and the screen drawn at phone, TV and desktop sizes. The Android library compiles.

Not done or not checked: no app uses it; nothing was run on a phone or TV (focus, gestures, touch); the pictures are not compared with approved ones; menus are not driven by tests; the engine writes nothing to the debug log itself (U19); first frame, seek, memory and idle CPU are not measured (U20); Picture-in-Picture and background play stay in the apps.
