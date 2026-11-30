package com.ks.utility.playbackui.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ks.utility.playbackengine.player.AudioNotice
import com.ks.utility.playbackengine.player.MAX_SPEED
import com.ks.utility.playbackengine.player.MIN_SPEED
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.PlayerError
import com.ks.utility.playbackengine.player.SEEK_STEP_MS
import com.ks.utility.playbackengine.player.Track
import com.ks.utility.playbackengine.player.playbackSpeeds
import com.ks.utility.playbackui.MarkKind
import com.ks.utility.playbackui.PlaybackMark
import com.ks.utility.playbackui.PlayerConfig
import com.ks.utility.playbackui.PlayerEvent
import com.ks.utility.playbackui.PlayerFormFactor
import com.ks.utility.playbackui.PlayerSlots
import com.ks.utility.playbackui.PlayerTheme
import com.ks.utility.playbackui.PlayerUiState
import com.ks.utility.playbackui.player.PlayerAction
import com.ks.utility.playbackui.player.PlayerController
import com.ks.utility.playbackui.player.formatPlaybackTime
import com.ks.utility.playbackui.player.formatSpeed
import com.ks.utility.playbackui.player.stepSpeed
import com.ks.utility.playbackui.resources.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val HIDE_AFTER_MS = 3_000L
private const val SCROLL_HINT_MS = 700L

/** A skip button nobody uses fades after this; it comes back with the controls. */
private const val SKIP_FADES_MS = 8_000L

/**
 * Turns desktop scrolling into seeking and volume. Sideways movement (a trackpad swipe) adds up
 * and seeks 2 seconds per step, vertical movement changes the volume 5 per step; the stronger
 * direction of each event wins, so a slightly diagonal swipe does one thing.
 */
internal class DesktopScroll {
    private var sideways = 0f
    private var vertical = 0f

    fun handle(dx: Float, dy: Float, state: PlaybackState, onEvent: (PlayerEvent) -> Unit): GestureHint? {
        if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
            if (!state.canSeek) return null
            sideways += dx
            val steps = sideways.toInt()
            if (steps == 0) return null
            sideways -= steps
            val target = (state.positionMs + steps * SEEK_PER_STEP_MS).coerceIn(0, state.durationMs)
            onEvent(PlayerEvent.SeekTo(target))
            return GestureHint.Seek(target, target - state.positionMs)
        }
        vertical += dy
        val steps = vertical.toInt()
        if (steps == 0) return null
        vertical -= steps
        val level = (state.volume - steps * VOLUME_PER_STEP).coerceIn(0, PlayerController.MAX_VOLUME)
        onEvent(PlayerEvent.SetVolume(level))
        return GestureHint.Volume(level)
    }

    private companion object {
        const val SEEK_PER_STEP_MS = 2_000L
        const val VOLUME_PER_STEP = 5
    }
}

/** The event a key's [action] stands for; null for Back and for volume keys on TV. */
internal fun eventFor(action: PlayerAction, playback: PlaybackState, form: PlayerFormFactor): PlayerEvent? = when (action) {
    PlayerAction.TogglePlay -> PlayerEvent.TogglePlay
    PlayerAction.SeekBack -> PlayerEvent.SeekStep(forward = false)
    PlayerAction.SeekForward -> PlayerEvent.SeekStep(forward = true)
    PlayerAction.SeekBackLong -> PlayerEvent.SeekBy(-PlayerController.SEEK_LONG_STEP_MS)
    PlayerAction.SeekForwardLong -> PlayerEvent.SeekBy(PlayerController.SEEK_LONG_STEP_MS)
    // TV: the remote has its own volume keys for the TV.
    PlayerAction.VolumeUp -> PlayerEvent.SetVolume(playback.volume + PlayerController.VOLUME_STEP).takeIf { form != PlayerFormFactor.Tv }
    PlayerAction.VolumeDown -> PlayerEvent.SetVolume(playback.volume - PlayerController.VOLUME_STEP).takeIf { form != PlayerFormFactor.Tv }
    PlayerAction.ToggleMute -> PlayerEvent.SetMuted(!playback.muted)
    PlayerAction.ToggleFullScreen -> PlayerEvent.ToggleFullScreen
    PlayerAction.Slower -> PlayerEvent.SetSpeed(com.ks.utility.playbackui.player.nextSpeed(playback.speed, faster = false))
    PlayerAction.Faster -> PlayerEvent.SetSpeed(com.ks.utility.playbackui.player.nextSpeed(playback.speed, faster = true))
    PlayerAction.NextItem -> PlayerEvent.Next
    PlayerAction.PreviousItem -> PlayerEvent.Previous
    PlayerAction.Skip -> PlayerEvent.Skip
    PlayerAction.Back -> null
}

/** Whether the skip button shows: while the controls do, or for a while after it appeared unless sent away. */
internal fun skipButtonShows(mark: PlaybackMark?, controlsShown: Boolean, faded: Boolean): Boolean =
    mark != null && (controlsShown || !faded)

/**
 * The player: the picture, its controls and menus, the skip and next episode buttons, errors and
 * waiting. It draws [state] and reports what the viewer does through [onEvent]
 * (specs/playback-ui.md).
 */
@Composable
public fun PlayerScreen(
    state: PlayerUiState,
    onEvent: (PlayerEvent) -> Unit,
    config: PlayerConfig,
    slots: PlayerSlots,
    modifier: Modifier = Modifier,
    theme: PlayerTheme = PlayerTheme(),
) {
    val metrics = metricsFor(config.formFactor)
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalMetrics provides metrics,
        LocalFormFactor provides config.formFactor,
        LocalDensity provides Density(density.density, density.fontScale * metrics.fontScale),
    ) {
        MaterialTheme(colorScheme = theme.colors, typography = theme.typography) {
            Player(state, onEvent, config, slots, modifier)
        }
    }
}

@Composable
private fun Player(state: PlayerUiState, onEvent: (PlayerEvent) -> Unit, config: PlayerConfig, slots: PlayerSlots, modifier: Modifier) {
    val playback = state.playback
    val form = config.formFactor
    val latest by rememberUpdatedState(state)
    val send by rememberUpdatedState(onEvent)

    // Every interaction bumps the counter; the controls hide 3 s after the last one while playing.
    var interaction by remember { mutableIntStateOf(0) }
    var controlsShown by remember { mutableStateOf(true) }
    fun poke() { controlsShown = true; interaction++ }
    var menuOpen by remember { mutableStateOf(false) }
    // Phone: pinch switches between fitting and filling the screen; gestures show a hint.
    var fill by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<GestureHint?>(null) }
    var fastSpeedBefore by remember { mutableStateOf<Float?>(null) }
    // Desktop: a hint from the trackpad or wheel fades a moment after the last scroll.
    var scrollHintAt by remember { mutableIntStateOf(0) }
    LaunchedEffect(scrollHintAt) {
        if (scrollHintAt > 0) { delay(SCROLL_HINT_MS); if (fastSpeedBefore == null) hint = null }
    }
    val scroll = remember { DesktopScroll() }
    LaunchedEffect(interaction, playback.isPlaying, menuOpen) {
        if (playback.isPlaying && !menuOpen) {
            delay(HIDE_AFTER_MS)
            controlsShown = false
        } else {
            controlsShown = true
        }
    }

    var skipFaded by remember(state.skippable) { mutableStateOf(false) }
    LaunchedEffect(state.skippable) {
        if (state.skippable != null) { delay(SKIP_FADES_MS); skipFaded = true }
    }
    val skipShown = skipButtonShows(state.skippable, controlsShown, skipFaded)
    val offers = skipShown || state.nextEpisode != null || state.askStillWatching

    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    val offerFocus = remember { FocusRequester() }
    // Desktop: Tab moves through the buttons; Enter presses the focused one, Space stays play/pause.
    var controlFocused by remember { mutableStateOf(false) }
    var offerFocused by remember { mutableStateOf(false) }
    // TV: controls brought up by a seek key open on the seek bar, so holding the key keeps seeking.
    var focusSeekBar by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
    LaunchedEffect(controlsShown, state.skippable, state.nextEpisode?.episode, state.askStillWatching) {
        // Desktop: when the controls hide, a button that had focus goes with them; the player takes it back.
        if (form == PlayerFormFactor.Desktop && !controlsShown) runCatching { rootFocus.requestFocus() }
        if (form == PlayerFormFactor.Tv) runCatching {
            when {
                // TV: a button that appears takes the focus, so OK presses it.
                offers && !focusSeekBar -> offerFocus.requestFocus()
                !controlsShown -> rootFocus.requestFocus()
                focusSeekBar -> seekFocus.requestFocus()
                else -> playFocus.requestFocus()
            }
            focusSeekBar = false
        }
    }

    /** Back: what is on top goes first. */
    fun back() {
        when {
            state.nextEpisode != null -> send(PlayerEvent.WatchCredits)
            // The skip button alone is hidden by Back.
            form == PlayerFormFactor.Tv && skipShown && !controlsShown -> skipFaded = true
            config.fullScreen && form == PlayerFormFactor.Desktop -> send(PlayerEvent.ToggleFullScreen)
            form == PlayerFormFactor.Tv && controlsShown && playback.isPlaying -> { controlsShown = false; skipFaded = true }
            else -> send(PlayerEvent.Close)
        }
    }

    fun handle(event: KeyEvent, tvControlsShown: Boolean): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val action = actionForKey(event.key, event.isShiftPressed, tvControlsShown)
        if (action == null) {
            if (tvControlsShown || !slots.onKey(event.key)) return false
            send(PlayerEvent.UserInput)
            poke()
            return true
        }
        if (action == PlayerAction.Back) { send(PlayerEvent.UserInput); back(); return true }
        if (form == PlayerFormFactor.Tv && !tvControlsShown && !controlsShown &&
            action in setOf(PlayerAction.SeekBack, PlayerAction.SeekForward, PlayerAction.SeekBackLong, PlayerAction.SeekForwardLong)
        ) focusSeekBar = true
        poke()
        send(eventFor(action, latest.playback, form) ?: PlayerEvent.UserInput)
        return true
    }

    Box(
        modifier.then(slots.modifier).fillMaxSize()
            .background(Color.Black)
            // Desktop: keys always drive the player, whatever has focus. TV: while the controls
            // or an offered button are shown, the remote moves focus between them first.
            .onPreviewKeyEvent {
                val enterOnButton = form == PlayerFormFactor.Desktop && (controlFocused || offerFocused) &&
                    it.key in setOf(Key.Enter, Key.NumPadEnter)
                if (enterOnButton) false else if (form != PlayerFormFactor.Tv || (!controlsShown && !offerFocused)) handle(it, false) else false
            }
            .onKeyEvent { if (form == PlayerFormFactor.Tv) handle(it, true) else false }
            .focusRequester(rootFocus)
            .focusable()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type == PointerEventType.Move || e.type == PointerEventType.Press) {
                            if (e.type == PointerEventType.Press) send(PlayerEvent.UserInput)
                            poke()
                        }
                        // Desktop: a two-finger sideways swipe seeks; the wheel or a vertical swipe changes the volume.
                        if (form == PlayerFormFactor.Desktop && config.gestures && e.type == PointerEventType.Scroll) {
                            val delta = e.changes.first().scrollDelta
                            scroll.handle(delta.x, delta.y, latest.playback, send)?.let { hint = it; scrollHintAt++ }
                            e.changes.forEach { it.consume() }
                        }
                    }
                }
            }
            .then(
                if (form == PlayerFormFactor.Phone && config.gestures) Modifier.phoneGestures(
                    state = { latest.playback }, onEvent = { send }, brightness = config.brightness,
                    fill = { fill }, onFill = { fill = it }, onHint = { hint = it },
                ) else Modifier,
            )
            .pointerInput(form, config.gestures) {
                detectTapGestures(
                    // Phone: a long press plays at 2× until the finger lifts.
                    onPress = {
                        tryAwaitRelease()
                        fastSpeedBefore?.let { send(PlayerEvent.SetSpeed(it)); fastSpeedBefore = null; hint = null }
                    },
                    onLongPress = {
                        if (form == PlayerFormFactor.Phone && config.gestures && latest.playback.isPlaying && fastSpeedBefore == null) {
                            fastSpeedBefore = latest.playback.speed
                            send(PlayerEvent.SetSpeed(2f))
                            hint = GestureHint.Fast
                        }
                    },
                    onDoubleTap = { offset ->
                        when {
                            form == PlayerFormFactor.Desktop -> send(PlayerEvent.ToggleFullScreen)
                            config.gestures -> send(PlayerEvent.SeekBy(if (offset.x < size.width / 2) -SEEK_STEP_MS else SEEK_STEP_MS))
                        }
                    },
                )
            },
    ) {
        slots.video(Modifier.fillMaxSize(), fill)
        if (!playback.hasVideo && playback.status == PlaybackStatus.Playing) AudioOnly(playback)
        if (playback.buffering && playback.error == null) {
            Panel(Modifier.align(Alignment.Center)) { Text(stringResource(Res.string.common_loading), color = Color.White) }
        }
        slots.overlay(this, state)
        playback.error?.let { ErrorView(playback, it, send, Modifier.align(Alignment.Center)) }
        // Above the controls, and shown even when they are hidden.
        AudioNoticeBanner(playback, Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 72.dp))
        hint?.let { GestureHintBadge(it, Modifier.align(Alignment.Center)) }

        // Reduce Motion (a system setting): the controls appear and go without fading.
        val reduce = config.reduceMotion
        AnimatedVisibility(
            // In a picture-in-picture window the system draws the buttons; the screen's would be tiny.
            controlsShown && !config.inPictureInPicture,
            enter = if (reduce) EnterTransition.None else fadeIn(),
            exit = if (reduce) ExitTransition.None else fadeOut(),
            modifier = Modifier.fillMaxSize().onFocusChanged { controlFocused = it.hasFocus },
        ) {
            CompositionLocalProvider(LocalMenuOpen provides { open: Boolean -> menuOpen = open; poke() }) {
                Controls(state, send, config, slots, playFocus, seekFocus)
            }
        }
        if (offers && !config.inPictureInPicture) {
            Offers(
                state, skipShown, send, offerFocus,
                Modifier.align(if (state.askStillWatching) Alignment.Center else Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(metricsFor(form).safe)
                    // Above the control bar while it shows.
                    .padding(bottom = if (controlsShown && !state.askStillWatching) controlBarHeight(form) else 0.dp)
                    .onFocusChanged { offerFocused = it.hasFocus },
            )
        }
    }
}

/** About how high the seek bar and buttons stand: a phone has two rows of buttons, a TV large ones. */
private fun controlBarHeight(form: PlayerFormFactor) = when (form) {
    PlayerFormFactor.Desktop -> 112.dp
    PlayerFormFactor.Phone -> 164.dp
    PlayerFormFactor.Tv -> 128.dp
}

@Composable
private fun Panel(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(modifier, color = Color(0xCC1D2025), shape = RoundedCornerShape(12.dp)) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { content() }
    }
}

/** Skip intro or recap, the next episode card, and "Are you still watching?". */
@Composable
private fun Offers(state: PlayerUiState, skipShown: Boolean, send: (PlayerEvent) -> Unit, focus: FocusRequester, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val card = state.nextEpisode
        when {
            state.askStillWatching -> Panel(Modifier) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(Res.string.player_still_watching), color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.size(16.dp))
                    OfferButton(stringResource(Res.string.player_continue_watching), Modifier.focusRequester(focus)) { send(PlayerEvent.ContinueWatching) }
                }
            }
            card != null -> Panel(Modifier.widthIn(max = 420.dp)) {
                Column {
                    val seconds = card.secondsLeft
                    Text(
                        if (seconds == null) stringResource(Res.string.player_next) else stringResource(Res.string.player_next_up, seconds.toString()),
                        color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge,
                    )
                    Text(card.episode.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.size(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OfferButton(stringResource(Res.string.player_next_now), Modifier.focusRequester(focus)) { send(PlayerEvent.PlayNextNow) }
                        OfferButton(stringResource(Res.string.player_watch_credits)) { send(PlayerEvent.WatchCredits) }
                    }
                }
            }
            skipShown -> {
                val recap = state.skippable?.kind == MarkKind.Recap
                OfferButton(stringResource(if (recap) Res.string.player_skip_recap else Res.string.player_skip_intro), Modifier.focusRequester(focus)) {
                    send(PlayerEvent.Skip)
                }
            }
        }
    }
}

@Composable
private fun OfferButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick, modifier.tvFocusRing(RoundedCornerShape(24.dp))) { Text(text) }
}

@Composable
private fun GestureHintBadge(hint: GestureHint, modifier: Modifier) {
    val text = when (hint) {
        is GestureHint.Seek -> {
            val sign = if (hint.deltaMs < 0) "−" else "+"
            "${formatPlaybackTime(hint.targetMs)}   ($sign${formatPlaybackTime(kotlin.math.abs(hint.deltaMs))})"
        }
        is GestureHint.Volume -> "${stringResource(Res.string.player_volume)}  ${hint.level}"
        is GestureHint.Brightness -> "${stringResource(Res.string.player_brightness)}  ${(hint.level * 100).toInt()}"
        is GestureHint.Fill -> stringResource(if (hint.fill) Res.string.player_fill_screen else Res.string.player_fit_screen)
        GestureHint.Fast -> "2×  ▶▶"
    }
    Panel(modifier) { Text(text, color = Color.White, style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun AudioOnly(state: PlaybackState) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(PlayerIcons.Audio, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(16.dp))
            Text(state.media?.title.orEmpty(), fontSize = 22.sp, color = Color.White)
        }
    }
}

/** The sentence for each error; a stream that took too long has its own. */
internal fun errorMessage(error: PlayerError, timedOut: Boolean): StringResource = when {
    timedOut -> Res.string.error_timed_out
    else -> when (error) {
        PlayerError.EngineMissing -> Res.string.error_vlc_missing_title
        PlayerError.CannotOpen -> Res.string.error_cannot_open
        PlayerError.Playback -> Res.string.error_playback
        PlayerError.Network -> Res.string.error_network
        PlayerError.Unauthorized -> Res.string.error_unauthorized
        PlayerError.Untrusted -> Res.string.error_untrusted
        PlayerError.Decoder -> Res.string.error_decoder
        PlayerError.Unsupported -> Res.string.error_unsupported
    }
}

/** The one error view: what went wrong, Retry, and a way out. The app sees the error in the state. */
@Composable
private fun ErrorView(state: PlaybackState, error: PlayerError, send: (PlayerEvent) -> Unit, modifier: Modifier) {
    Panel(modifier.padding(horizontal = 16.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(errorMessage(error, state.timedOut), state.media?.title.orEmpty()), color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.size(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // A missing engine does not come back by trying again.
                if (error != PlayerError.EngineMissing) OfferButton(stringResource(Res.string.common_retry)) { send(PlayerEvent.Retry) }
                OfferButton(stringResource(Res.string.player_close)) { send(PlayerEvent.Close) }
            }
        }
    }
}

/** How long the message about unplayable audio stays on screen. */
private const val AUDIO_NOTICE_MS = 8_000L

@Composable
private fun AudioNoticeBanner(state: PlaybackState, modifier: Modifier) {
    val notice = state.audioNotice ?: return
    var shown by remember(state.media, notice) { mutableStateOf(true) }
    LaunchedEffect(state.media, notice) { delay(AUDIO_NOTICE_MS); shown = false }
    if (!shown) return
    val message = when (notice) {
        AudioNotice.OtherTrack -> Res.string.audio_notice_other_track
        AudioNotice.NoAudio -> Res.string.audio_notice_no_audio
    }
    Panel(modifier.padding(horizontal = 16.dp)) { Text(stringResource(message), color = Color.White) }
}

@Composable
private fun Controls(
    state: PlayerUiState, send: (PlayerEvent) -> Unit, config: PlayerConfig, slots: PlayerSlots,
    playFocus: FocusRequester, seekFocus: FocusRequester,
) {
    val m = LocalMetrics.current
    val form = config.formFactor
    val playback = state.playback
    val list = state.episodes?.takeIf { it.items.size > 1 }
    val scrim = Color.Black.copy(alpha = 0.65f)

    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        // Top: back and the title.
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(scrim, Color.Transparent)))
                // macOS: the traffic lights sit in a transparent title bar above this row.
                .padding(top = config.titleBarInset)
                .padding(m.safe),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (form != PlayerFormFactor.Tv) {
                PlayerControlButton(PlayerIcons.ArrowBack, stringResource(Res.string.player_close), { send(PlayerEvent.Close) })
                Spacer(Modifier.width(8.dp))
            }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    state.episodes?.current?.title ?: playback.media?.title.orEmpty(),
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (list != null) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(Res.string.player_episode_of, (list.index + 1).toString(), list.items.size.toString()),
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            slots.top(this, state)
            if (config.clock) Clock(playback)
        }

        // Bottom: seek bar and buttons.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, scrim)))
                .padding(m.safe),
        ) {
            SeekBar(playback, send, seekFocus)
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The first episode has no Previous button; the last has no Next.
                if (list?.previous != null) {
                    PlayerControlButton(PlayerIcons.Previous, stringResource(Res.string.player_previous), { send(PlayerEvent.Previous) })
                }
                PlayerControlButton(
                    if (playback.isPlaying) PlayerIcons.Pause else PlayerIcons.Play,
                    stringResource(if (playback.isPlaying) Res.string.common_pause else Res.string.player_play),
                    { send(PlayerEvent.TogglePlay) },
                    Modifier.focusRequester(playFocus),
                )
                if (list?.next != null) {
                    PlayerControlButton(PlayerIcons.Next, stringResource(Res.string.player_next), { send(PlayerEvent.Next) })
                }
                PlayerControlButton(
                    PlayerIcons.Back10,
                    pluralStringResource(Res.plurals.player_seek_back, 10, "10"),
                    { send(PlayerEvent.SeekBy(-SEEK_STEP_MS)) },
                )
                PlayerControlButton(
                    PlayerIcons.Forward10,
                    pluralStringResource(Res.plurals.player_seek_forward, 10, "10"),
                    { send(PlayerEvent.SeekBy(SEEK_STEP_MS)) },
                )
                Spacer(Modifier.width(m.gap))
                if (config.volumeControls) {
                    PlayerControlButton(
                        if (playback.muted || playback.volume == 0) PlayerIcons.Muted else PlayerIcons.Volume,
                        stringResource(if (playback.muted) Res.string.player_unmute else Res.string.player_mute),
                        { send(PlayerEvent.SetMuted(!playback.muted)) },
                    )
                    if (form == PlayerFormFactor.Desktop) VolumeSlider(playback, send)
                }
                slots.controlsStart(this, state)
                Spacer(Modifier.weight(1f))
                // A phone has no room for everything in one row: the rest goes in a row of its own.
                if (form != PlayerFormFactor.Phone) EndControls(state, send, config, slots)
                if (form == PlayerFormFactor.Desktop && config.fullScreenButton) {
                    PlayerControlButton(
                        if (config.fullScreen) PlayerIcons.ExitFullScreen else PlayerIcons.FullScreen,
                        stringResource(if (config.fullScreen) Res.string.player_exit_full_screen else Res.string.player_full_screen),
                        { send(PlayerEvent.ToggleFullScreen) },
                    )
                }
            }
            if (form == PlayerFormFactor.Phone) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    EndControls(state, send, config, slots)
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.EndControls(
    state: PlayerUiState, send: (PlayerEvent) -> Unit, config: PlayerConfig, slots: PlayerSlots,
) {
    val playback = state.playback
    if (config.trackMenus) {
        if (playback.audioTracks.size > 1) AudioMenu(playback, send)
        if (playback.subtitleTracks.isNotEmpty() || config.addSubtitle) SubtitleMenu(playback, send, config.addSubtitle)
    }
    if (config.speedMenu) SpeedMenu(playback, send)
    val list = state.episodes
    if (config.episodeMenu && list != null && list.items.size > 1) {
        PlayerControlMenu(PlayerIcons.Episodes, stringResource(Res.string.player_episodes)) { close ->
            list.items.forEachIndexed { i, item ->
                PlayerMenuChoice("${i + 1}.  ${item.title}", i == list.index) { send(PlayerEvent.PlayEpisode(item.id)); close() }
            }
        }
    }
    slots.controlsEnd(this, state)
}

@Composable
private fun trackName(track: Track, index: Int): String =
    listOfNotNull(track.name, track.language).distinct().joinToString(" · ").ifEmpty { stringResource(Res.string.player_track, (index + 1).toString()) }

@Composable
private fun AudioMenu(state: PlaybackState, send: (PlayerEvent) -> Unit) {
    PlayerControlMenu(PlayerIcons.Audio, stringResource(Res.string.player_audio)) { close ->
        state.audioTracks.forEachIndexed { i, track ->
            PlayerMenuChoice(trackName(track, i), track.id == state.audioTrackId) { send(PlayerEvent.SelectAudioTrack(track.id)); close() }
        }
    }
}

@Composable
private fun SubtitleMenu(state: PlaybackState, send: (PlayerEvent) -> Unit, canAdd: Boolean) {
    PlayerControlMenu(PlayerIcons.Subtitles, stringResource(Res.string.player_subtitles)) { close ->
        PlayerMenuChoice(stringResource(Res.string.player_subtitles_off), state.subtitleTrackId == null) { send(PlayerEvent.SelectSubtitleTrack(null)); close() }
        state.subtitleTracks.forEachIndexed { i, track ->
            PlayerMenuChoice(trackName(track, i), track.id == state.subtitleTrackId) { send(PlayerEvent.SelectSubtitleTrack(track.id)); close() }
        }
        if (canAdd) PlayerMenuChoice(stringResource(Res.string.player_subtitle_add), false) { send(PlayerEvent.AddSubtitle); close() }
    }
}

@Composable
private fun SpeedMenu(state: PlaybackState, send: (PlayerEvent) -> Unit) {
    val speed by rememberUpdatedState(state.speed)
    TextControlMenu(formatSpeed(state.speed), stringResource(Res.string.player_speed)) { close ->
        // Fine control first: − and + move by 0.05× and keep the menu open, so any speed from
        // 0.25× to 4× can be set; the usual speeds follow as one-tap choices.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            SpeedStepButton("−", stringResource(Res.string.player_speed_slower), speed > MIN_SPEED) {
                send(PlayerEvent.SetSpeed(stepSpeed(speed, faster = false)))
            }
            Text(
                formatSpeed(speed),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(72.dp),
            )
            SpeedStepButton("+", stringResource(Res.string.player_speed_faster), speed < MAX_SPEED) {
                send(PlayerEvent.SetSpeed(stepSpeed(speed, faster = true)))
            }
        }
        HorizontalDivider()
        playbackSpeeds.forEach { choice ->
            val text = if (choice == 1f) "${formatSpeed(choice)}  ·  ${stringResource(Res.string.player_speed_normal)}" else formatSpeed(choice)
            PlayerMenuChoice(text, kotlin.math.abs(speed - choice) < 0.001f) { send(PlayerEvent.SetSpeed(choice)); close() }
        }
    }
}

@Composable
private fun SpeedStepButton(symbol: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = label }.tvFocusRing(RoundedCornerShape(20.dp)),
    ) {
        Text(symbol, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun SeekBar(state: PlaybackState, send: (PlayerEvent) -> Unit, focus: FocusRequester) {
    val form = LocalFormFactor.current
    val focusManager = LocalFocusManager.current
    // While the thumb is dragged the bar shows the drag position and the picture follows it
    // (engines coalesce the seeks); letting go seeks to the exact spot.
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(1)
    val fraction = dragging ?: (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val shownMs = dragging?.let { (it * duration).toLong() } ?: state.positionMs
    val timeOf = stringResource(Res.string.player_time_of, formatPlaybackTime(shownMs), formatPlaybackTime(state.durationMs))
    Row(verticalAlignment = Alignment.CenterVertically) {
        TimeText(formatPlaybackTime(shownMs))
        Slider(
            value = fraction,
            onValueChange = {
                dragging = it
                send(PlayerEvent.SeekTo((it * duration).toLong()))
            },
            onValueChangeFinished = {
                dragging?.let { send(PlayerEvent.SeekTo((it * duration).toLong())) }
                dragging = null
            },
            enabled = state.canSeek,
            colors = SliderDefaults.colors(inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).focusRequester(focus).desktopNoFocus().tvFocusRing(RoundedCornerShape(12.dp))
                // Screen readers say the time ("1:23 of 40:00"), not a percentage.
                .semantics { stateDescription = timeOf }
                .onPreviewKeyEvent { e -> if (form == PlayerFormFactor.Tv) tvSeekBarKey(e, send, focusManager) else false },
        )
        TimeText(formatPlaybackTime(state.durationMs))
    }
}

/** The time of day and, while something with a length plays, when it will end. */
@Composable
private fun Clock(state: PlaybackState) {
    var now by remember { mutableStateOf(currentTimeMs()) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); now = currentTimeMs() } }
    Column(Modifier.padding(start = 16.dp), horizontalAlignment = Alignment.End) {
        Text(clockText(now), color = Color.White, style = MaterialTheme.typography.titleMedium)
        endTimeMs(now, state)?.let {
            Text(stringResource(Res.string.player_ends_at, clockText(it)), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** When playback would end if it went on from [now] at this speed; null without a length. */
internal fun endTimeMs(now: Long, state: PlaybackState): Long? =
    if (state.durationMs <= 0 || state.speed <= 0f) null
    else now + ((state.durationMs - state.positionMs).coerceAtLeast(0) / state.speed).toLong()

@Composable
private fun TimeText(text: String) {
    Text(text, color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(64.dp))
}

@Composable
private fun VolumeSlider(state: PlaybackState, send: (PlayerEvent) -> Unit) {
    val volumeLabel = stringResource(Res.string.player_volume)
    var value by remember { mutableFloatStateOf(state.volume.toFloat()) }
    LaunchedEffect(state.volume) { value = state.volume.toFloat() }
    Slider(
        value = if (state.muted) 0f else value,
        onValueChange = { value = it; send(PlayerEvent.SetVolume(it.toInt())) },
        valueRange = 0f..PlayerController.MAX_VOLUME.toFloat(),
        modifier = Modifier.width(110.dp).desktopNoFocus().semantics { contentDescription = volumeLabel },
        colors = SliderDefaults.colors(inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
    )
    Spacer(Modifier.width(4.dp))
    Text("${if (state.muted) 0 else state.volume}", color = Color.White, style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.width(28.dp))
}

/**
 * TV remote on the seek bar: left/right jump 10 s (the slider's own step would be a tiny fraction
 * of a long film), up/down leave the bar, so focus is never trapped in it.
 */
private fun tvSeekBarKey(e: KeyEvent, send: (PlayerEvent) -> Unit, focusManager: FocusManager): Boolean {
    if (e.type != KeyEventType.KeyDown) return e.key in setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)
    when (e.key) {
        // Holding left or right seeks further the longer it is held, as the keyboard's arrows do.
        Key.DirectionLeft -> send(PlayerEvent.SeekStep(forward = false))
        Key.DirectionRight -> send(PlayerEvent.SeekStep(forward = true))
        Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
        Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
        else -> return false
    }
    return true
}
