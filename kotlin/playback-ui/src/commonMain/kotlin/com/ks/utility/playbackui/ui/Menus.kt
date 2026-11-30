package com.ks.utility.playbackui.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import com.ks.utility.playbackengine.player.MAX_SPEED
import com.ks.utility.playbackengine.player.MIN_SPEED
import com.ks.utility.playbackengine.player.playbackSpeeds
import com.ks.utility.playbackui.ExternalSubtitle
import com.ks.utility.playbackui.PlayerConfig
import com.ks.utility.playbackui.PlayerEvent
import com.ks.utility.playbackui.PlayerUiState
import com.ks.utility.playbackui.player.formatSpeed
import com.ks.utility.playbackui.player.stepSpeed
import com.ks.utility.playbackui.resources.*
import org.jetbrains.compose.resources.stringResource

/** The screen's own lists: one at a time, over the picture; Back closes it. */
internal enum class Menu { Speed, Audio, Subtitles, Episodes, Sound }

/** One line of a list: what it says, a quieter note after it, whether it is the one in use. */
internal data class Choice(val name: String, val note: String? = null, val selected: Boolean, val event: PlayerEvent)

@Composable
private fun unnamedTrack(): (Int) -> String {
    val pattern = stringResource(Res.string.player_track, "%n%")
    return { pattern.replace("%n%", it.toString()) }
}

internal fun subtitleFileExtension(uri: String): String = uri.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()

/** The audio tracks, as the list and the button name them. */
@Composable
internal fun audioChoices(state: PlayerUiState): List<Choice> {
    val tracks = state.playback.audioTracks
    val names = trackNames(tracks.map { it.language to it.name }, unnamedTrack())
    return tracks.mapIndexed { i, t -> Choice(names[i], selected = t.id == state.playback.audioTrackId, event = PlayerEvent.SelectAudioTrack(t.id)) }
}

/** Off, then every subtitle track, then the outside files not loaded yet. */
@Composable
internal fun subtitleChoices(state: PlayerUiState): List<Choice> {
    val tracks = state.playback.subtitleTracks
    val outside: List<Pair<Int?, ExternalSubtitle>> =
        tracks.mapNotNull { t -> state.loadedSubtitles[t.id]?.let { t.id to it } } + state.outsideSubtitles.map { null to it }
    val inside = tracks.filter { it.id !in state.loadedSubtitles }
    // Named together, so that no two lines read the same.
    val names = trackNames(inside.map { it.language to it.name } + outside.map { it.second.language to it.second.label }, unnamedTrack())
    val off = Choice(stringResource(Res.string.player_subtitles_off), selected = state.playback.subtitleTrackId == null, event = PlayerEvent.SelectSubtitleTrack(null))
    val own = inside.mapIndexed { i, t -> Choice(names[i], selected = t.id == state.playback.subtitleTrackId, event = PlayerEvent.SelectSubtitleTrack(t.id)) }
    val files = outside.mapIndexed { i, (id, file) ->
        val extension = subtitleFileExtension(file.uri)
        Choice(
            names[inside.size + i],
            note = if (extension.isEmpty()) null else stringResource(Res.string.player_from_file, extension),
            selected = id != null && id == state.playback.subtitleTrackId,
            event = if (id != null) PlayerEvent.SelectSubtitleTrack(id) else PlayerEvent.SelectOutsideSubtitle(file.uri),
        )
    }
    return listOf(off) + own + files
}

/** The list that is open, over a dimmed picture: speeds at the left, the others at the right. */
@Composable
internal fun BoxScope.MenuPanel(
    menu: Menu, state: PlayerUiState, config: PlayerConfig, send: (PlayerEvent) -> Unit,
    equalizer: Boolean, showEqualizer: (Boolean) -> Unit, close: () -> Unit,
) {
    // A touch or a click beside the list closes it.
    Box(Modifier.fillMaxSize().background(Overlay.dim.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { close() } })
    if (menu == Menu.Sound) {
        state.sound?.let { SoundPanel(it, equalizer, showEqualizer, send) }
        return
    }
    val speed = state.playback.speed
    val choices = when (menu) {
        Menu.Speed -> playbackSpeeds.map {
            val normal = if (it == 1f) "  ·  ${stringResource(Res.string.player_speed_normal)}" else ""
            Choice(formatSpeed(it) + normal, selected = kotlin.math.abs(speed - it) < 0.001f, event = PlayerEvent.SetSpeed(it))
        }
        Menu.Audio -> audioChoices(state)
        Menu.Subtitles -> subtitleChoices(state)
        Menu.Sound -> emptyList()
        Menu.Episodes -> state.episodes?.let { list ->
            list.items.mapIndexed { i, item -> Choice("${i + 1}.  ${item.title}", selected = i == list.index, event = PlayerEvent.PlayEpisode(item.id)) }
        }.orEmpty()
    }
    val title = stringResource(
        when (menu) {
            Menu.Speed -> Res.string.player_speed
            Menu.Audio -> Res.string.player_audio
            Menu.Subtitles -> Res.string.player_subtitles
            Menu.Episodes -> Res.string.player_episodes
            Menu.Sound -> Res.string.player_sound
        },
    )
    val start = choices.indexOfFirst { it.selected }.coerceAtLeast(0)
    val focus = remember(menu) { FocusRequester() }
    val list = rememberLazyListState((start - 3).coerceAtLeast(0))
    // The lines are laid out a frame after the list appears: ask until one can take the focus.
    LaunchedEffect(menu) {
        for (attempt in 1..5) {
            withFrameNanos { }
            if (runCatching { focus.requestFocus() }.isSuccess) break
        }
    }
    Column(
        Modifier.align(if (menu == Menu.Speed) Alignment.CenterStart else Alignment.CenterEnd)
            .padding(48.px)
            .width(if (menu == Menu.Speed) 300.px else 440.px)
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.px))
            .background(Overlay.panel)
            // Touches on the panel stay on it.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(20.px),
        verticalArrangement = Arrangement.spacedBy(4.px),
    ) {
        Text(title, Modifier.padding(start = 20.px, top = 4.px, bottom = 12.px), color = Color.White, fontSize = 24.text, fontWeight = FontWeight.Bold)
        if (menu == Menu.Speed) {
            // Fine control first: any speed from 0.25× to 4× in steps of 0.05; the list stays open.
            Row(Modifier.padding(horizontal = 12.px), verticalAlignment = Alignment.CenterVertically) {
                Pill("−", { if (speed > MIN_SPEED) send(PlayerEvent.SetSpeed(stepSpeed(speed, faster = false))) }, label = stringResource(Res.string.player_speed_slower), height = 44.px, fontSize = 21.text, padding = 12.px)
                Spacer(Modifier.weight(1f))
                Text(formatSpeed(speed), color = Color.White, fontSize = 21.text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Pill("+", { if (speed < MAX_SPEED) send(PlayerEvent.SetSpeed(stepSpeed(speed, faster = true))) }, label = stringResource(Res.string.player_speed_faster), height = 44.px, fontSize = 21.text, padding = 12.px)
            }
            Spacer(Modifier.height(8.px))
        }
        LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(4.px)) {
            itemsIndexed(choices) { i, choice ->
                Row2(choice, if (i == start) Modifier.focusRequester(focus) else Modifier) {
                    send(choice.event)
                    close()
                }
            }
        }
        if (menu == Menu.Subtitles && config.addSubtitle) {
            Row2(Choice(stringResource(Res.string.player_subtitle_add), selected = false, event = PlayerEvent.AddSubtitle), Modifier) {
                send(PlayerEvent.AddSubtitle)
                close()
            }
        }
    }
}

@Composable
private fun Row2(choice: Choice, modifier: Modifier, onClick: () -> Unit) {
    Pressable(onClick, modifier.fillMaxWidth().height(56.px), corner = 10.px, background = Color.Transparent, arrangement = Arrangement.Start) {
        val normal = LocalContentColor.current == Color.White
        val colour = if (choice.selected && normal) Overlay.accentText(MaterialTheme.colorScheme.primary) else LocalContentColor.current
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.px), verticalAlignment = Alignment.CenterVertically) {
            Text(choice.name, color = colour, fontSize = 21.text, fontWeight = FontWeight.Medium, maxLines = 1)
            choice.note?.let { Text("  · $it", color = if (normal) Overlay.faint else colour, fontSize = 16.text, maxLines = 1) }
            Spacer(Modifier.weight(1f))
            if (choice.selected) Text("✓", color = colour, fontSize = 21.text)
        }
    }
}
