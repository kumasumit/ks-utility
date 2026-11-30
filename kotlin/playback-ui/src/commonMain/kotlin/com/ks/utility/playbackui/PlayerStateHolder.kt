package com.ks.utility.playbackui

import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.PlayerEngine
import com.ks.utility.playbackui.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/**
 * Makes the screen's [PlayerUiState] from the engine and the app's episodes and marks, and acts
 * on its events. One holder belongs to one engine; it works as long as [scope] does, which must
 * run on one thread (the interface's), as [onEvent] must be called from it.
 */
public class PlayerStateHolder internal constructor(
    private val engine: PlayerEngine,
    scope: CoroutineScope,
    private val navigator: EpisodeNavigator?,
    private val marks: PlaybackMarks?,
    settings: () -> EpisodeSettings,
    private val debugLog: PlayerDebugLog?,
    private val now: () -> Long,
) {
    public constructor(
        engine: PlayerEngine,
        scope: CoroutineScope,
        navigator: EpisodeNavigator? = null,
        marks: PlaybackMarks? = null,
        settings: () -> EpisodeSettings = { EpisodeSettings() },
        debugLog: PlayerDebugLog? = null,
    ) : this(engine, scope, navigator, marks, settings, debugLog, monotonic())

    private val controller = PlayerController(engine, now)
    private val logic = EpisodeLogic(settings)
    private val uiState = MutableStateFlow(PlayerUiState(engine.state.value, navigator?.episodes?.value))
    public val state: StateFlow<PlayerUiState> = uiState

    private var itemId: String? = null
    private var itemMarks: List<PlaybackMark> = emptyList()
    private var marksJob: Job? = null
    private var logged: Any? = null
    /** Where playback was last, for Retry: a failed engine may report no position. */
    private var lastPosition = 0L
    private val owner = scope

    init {
        scope.launch { engine.state.collect { refresh() } }
        navigator?.let { n -> scope.launch { n.episodes.collect { refresh() } } }
        // The countdown moves while nothing else does.
        scope.launch {
            while (isActive) {
                delay(TICK_MS)
                refresh()
            }
        }
    }

    public fun onEvent(event: PlayerEvent) {
        debugLog?.takeUnless { event is PlayerEvent.UserInput }?.add("event ${event::class.simpleName}")
        when (event) {
            PlayerEvent.Skip -> perform(logic.skip())
            PlayerEvent.Previous -> perform(logic.previous())
            PlayerEvent.Next, PlayerEvent.PlayNextNow -> perform(logic.next())
            PlayerEvent.WatchCredits -> logic.watchCredits()
            else -> {
                val answered = logic.input()
                perform(answered)
                // The press that answers "Are you still watching?" does nothing else.
                if (answered.isEmpty()) playback(event)
            }
        }
        refresh()
    }

    private fun playback(event: PlayerEvent) {
        when (event) {
            PlayerEvent.TogglePlay -> controller.togglePlay()
            is PlayerEvent.SeekTo -> controller.seekTo(event.positionMs)
            is PlayerEvent.SeekBy -> controller.seekBy(event.deltaMs)
            is PlayerEvent.SeekStep -> controller.seekStep(event.forward)
            is PlayerEvent.SetVolume -> controller.setVolume(event.volume)
            is PlayerEvent.SetMuted -> engine.setMuted(event.muted)
            is PlayerEvent.SetSpeed -> engine.setSpeed(event.speed)
            is PlayerEvent.SelectAudioTrack -> engine.selectAudioTrack(event.id)
            is PlayerEvent.SelectSubtitleTrack -> engine.selectSubtitleTrack(event.id)
            is PlayerEvent.PlayEpisode -> navigator?.play(event.id)
            PlayerEvent.Retry -> engine.state.value.media?.let { engine.open(it, lastPosition) }
            // Handled above, or the app's.
            else -> Unit
        }
    }

    private fun perform(actions: List<EpisodeAction>) {
        for (action in actions) {
            debugLog?.add("episode ${action::class.simpleName}")
            when (action) {
                is EpisodeAction.Seek -> controller.seekTo(action.positionMs)
                is EpisodeAction.Play -> navigator?.play(action.id)
                EpisodeAction.Pause -> engine.pause()
                EpisodeAction.Resume -> engine.play()
            }
        }
    }

    private fun refresh() {
        val playback = engine.state.value
        val episodes = navigator?.episodes?.value
        val item = episodes?.current?.id ?: playback.media?.uri
        if (item != itemId) {
            itemId = item
            // The last item's marks never apply to this one.
            itemMarks = emptyList()
            lastPosition = 0
            marksJob?.cancel()
            marksJob = if (item == null || marks == null) null else owner.launch {
                marks.marks(item).collectLatest {
                    itemMarks = it
                    refresh()
                }
            }
        }
        if (playback.status == PlaybackStatus.Playing || playback.status == PlaybackStatus.Paused) lastPosition = playback.positionMs
        log(playback.status, playback.error, playback.timedOut, playback.buffering)
        val actions = logic.update(item, playback, episodes, itemMarks, now())
        uiState.value = PlayerUiState(engine.state.value, episodes, logic.skippable, logic.card, logic.asking)
        if (actions.isNotEmpty()) perform(actions)
    }

    private fun log(vararg what: Any?) {
        val log = debugLog ?: return
        val line = what.toList()
        if (line == logged) return
        logged = line
        val s = engine.state.value
        log.add("state ${s.status} error=${s.error} timedOut=${s.timedOut} buffering=${s.buffering} at=${s.positionMs}/${s.durationMs}")
    }

    private companion object {
        const val TICK_MS = 250L

        fun monotonic(): () -> Long {
            val start = TimeSource.Monotonic.markNow()
            return { start.elapsedNow().inWholeMilliseconds }
        }
    }
}
