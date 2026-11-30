package com.ks.utility.playbackui

import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.PlayerEngine
import com.ks.utility.playbackui.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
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
    private val resumePolicy: () -> ResumePolicy,
    progress: ProgressListener?,
    private val subtitles: ((itemId: String) -> Flow<List<ExternalSubtitle>>)?,
    private val now: () -> Long,
) {
    public constructor(
        engine: PlayerEngine,
        scope: CoroutineScope,
        navigator: EpisodeNavigator? = null,
        marks: PlaybackMarks? = null,
        settings: () -> EpisodeSettings = { EpisodeSettings() },
        debugLog: PlayerDebugLog? = null,
        /** The viewer's choice for videos started before. */
        resumePolicy: () -> ResumePolicy = { ResumePolicy.Ask },
        /** Where the app keeps positions. */
        progress: ProgressListener? = null,
        /** Subtitle files from outside the video, for one item (the id [marks] gets). */
        subtitles: ((itemId: String) -> Flow<List<ExternalSubtitle>>)? = null,
    ) : this(engine, scope, navigator, marks, settings, debugLog, resumePolicy, progress, subtitles, monotonic())

    private val controller = PlayerController(engine, now)
    private val logic = EpisodeLogic(settings)
    private val uiState = MutableStateFlow(PlayerUiState(engine.state.value, navigator?.episodes?.value))
    public val state: StateFlow<PlayerUiState> = uiState

    private val reporter = ProgressReporter(progress)
    private var outside: List<ExternalSubtitle> = emptyList()
    private var subtitlesJob: Job? = null
    private val loaded = mutableMapOf<Int, ExternalSubtitle>()
    /** A file given to the engine whose track has not appeared yet, and the tracks there were. */
    private var loading: Pair<ExternalSubtitle, Set<Int>>? = null

    /** A saved position not settled yet: [prompt] waits for the viewer, or for the length. */
    private class Saved(val uri: String, val positionMs: Long, var asking: Boolean, var prompt: ResumePrompt?, val muted: Boolean)
    private var saved: Saved? = null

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

    /**
     * Opens [media] where the viewer's choice says. With a saved position worth asking about
     * (30 s in and not at the end) and the policy [ResumePolicy.Ask], playback waits for
     * [PlayerEvent.Resume] or [PlayerEvent.StartOver]. [choice] is one the viewer already made, so
     * nothing is asked. [durationMs], if the app knows it, lets the question show at once.
     * Episodes the navigator opens start at their beginning: this is for what the viewer picked.
     */
    public fun open(media: MediaRef, savedPositionMs: Long = 0, durationMs: Long = 0, choice: ResumeChoice? = null) {
        dropSaved()
        val worth = isResumable(savedPositionMs, durationMs)
        val policy = resumePolicy()
        val over = choice == ResumeChoice.StartOver || (choice == null && policy == ResumePolicy.AlwaysStartOver)
        val ask = choice == null && policy == ResumePolicy.Ask
        if (!worth || over) {
            engine.open(media)
        } else {
            if (ask) {
                // Silent until the viewer has answered.
                val muted = engine.state.value.muted
                engine.setMuted(true)
                saved = Saved(media.uri, savedPositionMs, asking = true, prompt = ResumePrompt(savedPositionMs, durationMs).takeIf { durationMs > 0 }, muted)
            }
            engine.open(media, savedPositionMs)
        }
        refresh()
    }

    /** Pauses at the saved position once the media is there, and asks. */
    private fun settleSaved() {
        val s = saved ?: return
        val playback = engine.state.value
        // Failed, or something else was opened over it: there is nothing left to ask.
        if (playback.status == PlaybackStatus.Error || (playback.media != null && playback.media?.uri != s.uri)) {
            dropSaved()
            return
        }
        if (!s.asking || playback.status != PlaybackStatus.Playing || playback.durationMs <= 0) return
        s.asking = false
        if (isResumable(s.positionMs, playback.durationMs)) {
            s.prompt = ResumePrompt(s.positionMs, playback.durationMs)
            engine.pause()
        } else {
            // So near the end it has been watched.
            saved = null
            engine.setMuted(s.muted)
            engine.seekTo(0)
        }
    }

    private fun dropSaved() {
        val s = saved ?: return
        saved = null
        engine.setMuted(s.muted)
    }

    private fun answer(resume: Boolean) {
        val s = saved ?: return
        saved = null
        engine.setMuted(s.muted)
        if (!resume) engine.seekTo(0)
        engine.play()
    }

    public fun onEvent(event: PlayerEvent) {
        debugLog?.takeUnless { event is PlayerEvent.UserInput }?.add("event ${event::class.simpleName}")
        if (event == PlayerEvent.Background || event == PlayerEvent.Close) {
            reporter.report()
            // Leaving with the question up leaves the sound as it was.
            if (event == PlayerEvent.Close) dropSaved()
            return
        }
        if (saved?.prompt != null) {
            // Only the two answers do anything while the question is up.
            if (event == PlayerEvent.Resume || event == PlayerEvent.TogglePlay) answer(resume = true)
            if (event == PlayerEvent.StartOver) answer(resume = false)
            refresh()
            return
        }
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
            is PlayerEvent.SelectOutsideSubtitle -> outside.firstOrNull { it.uri == event.uri }?.let { file ->
                loading = file to engine.state.value.subtitleTracks.map { it.id }.toSet()
                engine.addSubtitle(file.uri)
            }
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
            outside = emptyList()
            loaded.clear()
            loading = null
            subtitlesJob?.cancel()
            subtitlesJob = if (item == null || subtitles == null) null else owner.launch {
                subtitles.invoke(item).collectLatest {
                    outside = it
                    refresh()
                }
            }
            marksJob = if (item == null || marks == null) null else owner.launch {
                marks.marks(item).collectLatest {
                    itemMarks = it
                    refresh()
                }
            }
        }
        if (playback.status == PlaybackStatus.Playing || playback.status == PlaybackStatus.Paused) lastPosition = playback.positionMs
        log(playback.status, playback.error, playback.timedOut, playback.buffering)
        settleSaved()
        loading?.let { (file, before) ->
            engine.state.value.subtitleTracks.firstOrNull { it.id !in before }?.let { loaded[it.id] = file; loading = null }
        }
        val waiting = saved != null
        reporter.update(
            item, playback.positionMs, playback.durationMs, playback.status == PlaybackStatus.Playing,
            active = !waiting && (playback.status == PlaybackStatus.Playing || playback.status == PlaybackStatus.Paused || playback.status == PlaybackStatus.Ended),
            nowMs = now(),
        )
        val actions = if (waiting) emptyList() else logic.update(item, playback, episodes, itemMarks, now())
        uiState.value = PlayerUiState(
            engine.state.value, episodes, logic.skippable.takeUnless { waiting }, logic.card.takeUnless { waiting }, logic.asking,
            resume = saved?.prompt, marks = itemMarks,
            outsideSubtitles = outside.filter { file -> file !in loaded.values }, loadedSubtitles = loaded.toMap(),
        )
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
