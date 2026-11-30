package com.ks.utility.playbackui.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.Density
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.PlayerError
import com.ks.utility.playbackengine.player.Track
import com.ks.utility.playbackui.EpisodeItem
import com.ks.utility.playbackui.EpisodeList
import com.ks.utility.playbackui.MarkKind
import com.ks.utility.playbackui.NextEpisodeCard
import com.ks.utility.playbackui.PlaybackMark
import com.ks.utility.playbackui.PlayerConfig
import com.ks.utility.playbackui.PlayerEvent
import com.ks.utility.playbackui.PlayerFormFactor
import com.ks.utility.playbackui.PlayerSlots
import com.ks.utility.playbackui.PlayerUiState
import com.ks.utility.playbackui.player.PlayerAction
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The screen drawn without a window, at phone, TV and desktop sizes, and driven by keys.
 * The pictures are written to build/screens for a person to look at.
 */
@OptIn(InternalComposeUiApi::class)
class ScreenTest {
    private val playing = PlaybackState(
        PlaybackStatus.Playing, MediaRef("file:///e2.mkv", "e2.mkv"), 70_000, 600_000, hasVideo = true,
        audioTracks = listOf(Track(1, "English"), Track(2, "Hindi")), subtitleTracks = listOf(Track(3, "English")),
    )
    private val list = EpisodeList((1..3).map { EpisodeItem("e$it", "Episode $it") }, 1)
    private val intro = PlaybackMark(MarkKind.Intro, 58_000, 148_000)

    private class Screen(form: PlayerFormFactor, state: PlayerUiState) : AutoCloseable {
        val events = mutableListOf<PlayerEvent>()
        private val size = when (form) {
            PlayerFormFactor.Phone -> 915 to 412
            PlayerFormFactor.Tv -> 960 to 540
            PlayerFormFactor.Desktop -> 1120 to 720
        }
        private var time = 0L
        val scene = ImageComposeScene(size.first, size.second, Density(1f)) {
            PlayerScreen(state, { events += it }, PlayerConfig(form, reduceMotion = true), PlayerSlots(video = { m, _ -> Box(m.background(Color(0xFF203040))) }))
        }

        fun frames(count: Int = 20): org.jetbrains.skia.Image {
            repeat(count) { time += 16_000_000; scene.render(time); Thread.sleep(5) }
            return scene.render(time)
        }

        fun press(key: Key) {
            scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(key, KeyEventType.KeyDown))
            scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(key, KeyEventType.KeyUp))
            frames(5)
        }

        val actions get() = events.filter { it != PlayerEvent.UserInput }
        override fun close() = scene.close()
    }

    private fun draw(name: String, form: PlayerFormFactor, state: PlayerUiState) = Screen(form, state).use { screen ->
        val image = screen.frames(60)
        val out = File("build/screens").apply { mkdirs() }
        val png = checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).bytes
        File(out, "$name-${form.name.lowercase()}.png").writeBytes(png)
        assertTrue(png.size > 5_000, "$name on $form drew almost nothing")
    }

    @Test fun everyStateDrawsAtEverySize() {
        for (form in PlayerFormFactor.entries) {
            draw("playing", form, PlayerUiState(playing, list))
            draw("skip-intro", form, PlayerUiState(playing, list, skippable = intro))
            draw("next-card", form, PlayerUiState(playing, list, nextEpisode = NextEpisodeCard(list.items[2], 7)))
            draw("still-watching", form, PlayerUiState(playing, list, askStillWatching = true))
            draw("error", form, PlayerUiState(playing.copy(status = PlaybackStatus.Error, error = PlayerError.Network, timedOut = true), list))
        }
    }

    @Test fun desktopKeysSendEvents() {
        Screen(PlayerFormFactor.Desktop, PlayerUiState(playing, list)).use { s ->
            s.frames()
            s.press(Key.Spacebar); s.press(Key.DirectionRight); s.press(Key.S); s.press(Key.N); s.press(Key.P); s.press(Key.Escape)
            assertEquals(
                listOf(PlayerEvent.TogglePlay, PlayerEvent.SeekStep(true), PlayerEvent.Skip, PlayerEvent.Next, PlayerEvent.Previous, PlayerEvent.Close),
                s.actions,
            )
        }
    }

    @Test fun onTvOkPressesTheSkipButtonThatAppeared() {
        Screen(PlayerFormFactor.Tv, PlayerUiState(playing, list, skippable = intro)).use { s ->
            s.frames(40)
            s.press(Key.DirectionCenter)
            assertEquals(listOf<PlayerEvent>(PlayerEvent.Skip), s.actions)
        }
    }

    @Test fun onTvTheNextCardTakesTheFocusAndBackKeepsTheCredits() {
        val state = PlayerUiState(playing, list, nextEpisode = NextEpisodeCard(list.items[2], 9))
        Screen(PlayerFormFactor.Tv, state).use { s ->
            s.frames(40)
            s.press(Key.DirectionCenter)
            s.press(Key.Back)
            assertEquals(listOf(PlayerEvent.PlayNextNow, PlayerEvent.WatchCredits), s.actions)
        }
    }

    @Test fun rulesOfTheButtons() {
        assertTrue(skipButtonShows(intro, controlsShown = false, faded = false))
        assertTrue(skipButtonShows(intro, controlsShown = true, faded = true))
        assertFalse(skipButtonShows(intro, controlsShown = false, faded = true))
        assertFalse(skipButtonShows(null, controlsShown = true, faded = false))
        assertEquals(1_000 + 265_000, endTimeMs(1_000, playing.copy(speed = 2f)))
        assertNull(endTimeMs(1_000, playing.copy(durationMs = 0)))
        assertNull(eventFor(PlayerAction.VolumeUp, playing, PlayerFormFactor.Tv))
        assertNull(actionForKey(Key.DirectionLeft, tvControlsShown = true))
    }
}
