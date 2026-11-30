package com.ks.utility.playbackui

import com.ks.utility.playbackengine.audio.AudioChain
import com.ks.utility.playbackengine.audio.AudioSupport
import com.ks.utility.playbackengine.audio.MediaKind
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.Track
import com.ks.utility.playbackengine.player.playbackSpeeds
import com.ks.utility.playbackui.testkit.FakeEngine
import com.ks.utility.playbackui.ui.subtitleFileExtension
import com.ks.utility.playbackui.ui.trackNames
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val FILM = 2_080_000L
private val media = MediaRef("file:///film.mkv", "film.mkv")

/** An engine that takes a moment to open, as a real one does: [arrive] gives it the length. */
private class SlowEngine : com.ks.utility.playbackengine.player.PlayerEngine by FakeEngine() {
    val fake = FakeEngine()
    override val state get() = fake.state
    override fun open(media: MediaRef, startPositionMs: Long) {
        fake.calls += "open at $startPositionMs"
        fake.state.value = PlaybackState(PlaybackStatus.Opening, media, startPositionMs, muted = fake.state.value.muted)
    }
    override fun play() = fake.play()
    override fun pause() = fake.pause()
    override fun seekTo(positionMs: Long) = fake.seekTo(positionMs)
    override fun setMuted(muted: Boolean) = fake.setMuted(muted)
    override val audioSupport = AudioSupport.Full
    override fun setAudioEffects(video: AudioChain?, music: AudioChain?) {
        fake.calls += "effects ${video != null} ${music != null}"
        videoChain = video
        musicChain = music
    }
    var videoChain: AudioChain? = null
    var musicChain: AudioChain? = null
    override fun compareOriginal(held: Boolean) { fake.calls += "compare $held" }
    override fun addSubtitle(uri: String) {
        fake.calls += "addSubtitle $uri"
        val tracks = fake.state.value.subtitleTracks
        fake.state.value = fake.state.value.copy(subtitleTracks = tracks + Track(10 + tracks.size), subtitleTrackId = 10 + tracks.size)
    }
    fun arrive(durationMs: Long = FILM) {
        fake.state.value = fake.state.value.copy(status = PlaybackStatus.Playing, durationMs = durationMs)
    }
}

/** What the plan promises both apps (U2a, U2b). */
@OptIn(ExperimentalCoroutinesApi::class)
class ContractTest {
    private class Setup(val scope: TestScope, policy: ResumePolicy, outside: List<ExternalSubtitle>) {
        val engine = SlowEngine()
        var kept = SoundSettings()
        private val store = object : SoundStore {
            override fun load() = kept
            override fun save(settings: SoundSettings) { kept = settings }
        }
        val reports = mutableListOf<Triple<String, Long, Long>>()
        val holder = PlayerStateHolder(
            engine, scope.backgroundScope, null, null, { EpisodeSettings() }, null, { policy },
            { item, at, length -> reports += Triple(item, at, length) }, { flowOf(outside) }, store, { scope.testScheduler.currentTime },
        )
        val ui get() = holder.state.value
        val calls get() = engine.fake.calls
        fun open(saved: Long, duration: Long = 0, choice: ResumeChoice? = null) {
            holder.open(media, saved, duration, choice); scope.runCurrent()
        }
        fun arrive(duration: Long = FILM) { engine.arrive(duration); scope.runCurrent() }
        fun at(position: Long, status: PlaybackStatus = PlaybackStatus.Playing) {
            engine.fake.state.value = engine.fake.state.value.copy(positionMs = position, status = status); scope.runCurrent()
        }
        fun send(event: PlayerEvent) { holder.onEvent(event); scope.runCurrent() }
        fun pass(ms: Long) { scope.advanceTimeBy(ms); scope.runCurrent() }
    }

    private fun player(policy: ResumePolicy = ResumePolicy.Ask, outside: List<ExternalSubtitle> = emptyList(), test: Setup.() -> Unit) =
        runTest { Setup(this, policy, outside).apply { runCurrent(); test() } }

    @Test fun theSpeedsAreTheOwnersList() {
        assertEquals(listOf(0.25f, 0.5f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.25f, 2.5f, 2.75f, 3f, 3.25f, 3.5f, 3.75f, 4f), playbackSpeeds)
    }

    @Test fun tracksAreNamedLanguageFirstAndNeverAlike() {
        val names = trackNames(listOf("hin" to null, "en" to "SDH", "en" to "English", "hin" to "Hindi", null to "Commentary", null to null, "und" to null)) { "Track $it" }
        assertEquals(names.size, names.toSet().size, names.toString())
        assertTrue(names[1].endsWith(" · SDH"), names.toString())
        assertTrue(names[0].endsWith("(1)") && names[3].endsWith("(2)"), names.toString())
        assertEquals(listOf("Commentary", "Track 6", "Track 7"), names.takeLast(3))
        assertEquals("srt", subtitleFileExtension("file:///a/b.en.SRT?x=1"))
    }

    @Test fun whichSavedPositionsAreAskedAbout() {
        assertFalse(isResumable(29_999, FILM))
        assertTrue(isResumable(30_000, FILM))
        // Watched with less than 2 minutes left, however small a part that is...
        assertTrue(isResumable(FILM - 120_000, FILM))
        assertFalse(isResumable(FILM - 119_000, FILM))
        // ...or with less than 5% left, however long that is: 6 minutes of a two-hour film.
        assertFalse(isResumable(7_200_000 - 350_000, 7_200_000))
        assertTrue(isResumable(7_200_000 - 360_000, 7_200_000))
        assertTrue(isResumable(45_000, 0))
    }

    @Test fun itAsksSilentlyPausedAndResumes() = player {
        open(754_000, FILM)
        assertEquals(ResumePrompt(754_000, FILM), ui.resume, "shown at once with a known length")
        assertTrue(engine.state.value.muted)
        arrive()
        assertEquals(PlaybackStatus.Paused, engine.state.value.status)
        send(PlayerEvent.SeekBy(10_000))
        assertNotNull(ui.resume, "only the two answers do anything")
        send(PlayerEvent.Resume)
        assertNull(ui.resume)
        assertEquals(754_000, engine.state.value.positionMs)
        assertEquals(PlaybackStatus.Playing, engine.state.value.status)
        assertFalse(engine.state.value.muted)
    }

    @Test fun startOverGoesToTheBeginning() = player {
        open(754_000)
        assertNull(ui.resume, "the length is not known yet")
        arrive()
        assertEquals(ResumePrompt(754_000, FILM), ui.resume)
        send(PlayerEvent.StartOver)
        assertEquals(0, engine.state.value.positionMs)
        assertEquals(PlaybackStatus.Playing, engine.state.value.status)
    }

    @Test fun nothingIsAskedNearTheStartOrTheEndOrWhenAlreadyChosen() = player {
        open(10_000, FILM)
        assertEquals("open at 0", calls.last()); assertNull(ui.resume)
        open(754_000, FILM, ResumeChoice.Resume)
        assertEquals("open at 754000", calls.last()); assertNull(ui.resume)
        open(754_000, FILM, ResumeChoice.StartOver)
        assertEquals("open at 0", calls.last()); assertNull(ui.resume)
        // The length turns out to put the position at the end: watched, from the beginning.
        open(FILM - 60_000)
        arrive()
        assertNull(ui.resume)
        assertEquals(0, engine.state.value.positionMs)
        assertFalse(engine.state.value.muted)
    }

    @Test fun theViewersPolicyAnswers() {
        player(ResumePolicy.AlwaysResume) { open(754_000, FILM); assertEquals("open at 754000", calls.last()); assertNull(ui.resume) }
        player(ResumePolicy.AlwaysStartOver) { open(754_000, FILM); assertEquals("open at 0", calls.last()); assertNull(ui.resume) }
    }

    @Test fun theQuestionKeepsTheSavedPositionAndLeavingRestoresTheSound() = player {
        open(754_000, FILM); arrive()
        pass(60_000)
        send(PlayerEvent.Close)
        assertTrue(reports.isEmpty(), "$reports")
        assertFalse(engine.state.value.muted)
    }

    @Test fun thePositionIsReportedEveryTenSecondsOnPauseOnLeavingAndInTheBackground() = player {
        open(0); arrive()
        at(5_000); pass(9_000); assertTrue(reports.isEmpty())
        at(11_000); pass(1_500)
        assertEquals(listOf(Triple(media.uri, 11_000L, FILM)), reports)
        at(13_000, PlaybackStatus.Paused)
        assertEquals(13_000, reports.last().second)
        pass(60_000); assertEquals(2, reports.size, "nothing more while paused")
        send(PlayerEvent.Background); assertEquals(3, reports.size)
        at(14_000); send(PlayerEvent.Close); assertEquals(14_000, reports.last().second)
    }

    @Test fun autoIsCinemaForVideosAndMusicForSongsAndEachKindKeepsItsChoice() = player {
        open(0); arrive()
        assertEquals(SoundMode.Auto, ui.sound!!.mode)
        assertEquals(SoundMode.Cinema, ui.sound!!.playing)
        assertNotNull(engine.videoChain); assertNotNull(engine.musicChain)
        assertTrue(engine.videoChain != engine.musicChain)
        engine.fake.state.value = engine.fake.state.value.copy(hasVideo = true)
        send(PlayerEvent.SelectSound(SoundMode.Night))
        assertEquals(SoundSettings(video = SoundMode.Night), kept)
        send(PlayerEvent.SelectSound(SoundMode.Original))
        assertNull(engine.videoChain, "Original leaves the sound alone")
        engine.fake.state.value = engine.fake.state.value.copy(hasVideo = false, positionMs = 2_000)
        scope.runCurrent()
        assertTrue(ui.sound!!.music)
        send(PlayerEvent.SelectSound(SoundMode.Vocals))
        assertEquals(SoundSettings(video = SoundMode.Original, music = SoundMode.Vocals), kept)
    }

    @Test fun aToneOnlyEngineOffersAndPlaysOnlyWhatItsEqualizerDoesWell() {
        val settings = SoundSettings(video = SoundMode.Night, music = SoundMode.Auto)
        assertEquals(SoundMode.Original, settings.playing(MediaKind.Video, toneOnly = true))
        assertNull(settings.chain(MediaKind.Video, toneOnly = true))
        assertEquals(SoundMode.Night, settings.playing(MediaKind.Video))
        assertEquals(SoundMode.Music, settings.playing(MediaKind.Music, toneOnly = true))
        assertEquals(SoundMode.ClearDialogue, SoundSettings(video = SoundMode.ClearDialogue).playing(MediaKind.Video, toneOnly = true))
        for (hidden in listOf(SoundMode.Cinema, SoundMode.Night, SoundMode.LoudClear)) assertFalse(hidden in TONE_ONLY_MODES)
    }

    @Test fun theCustomEqualizerIsKeptBandByBandAndApplied() = player {
        open(0); arrive()
        engine.fake.state.value = engine.fake.state.value.copy(hasVideo = true)
        send(PlayerEvent.SelectSound(SoundMode.Custom))
        send(PlayerEvent.SetBand(0, 20)); send(PlayerEvent.SetBand(9, -5)); send(PlayerEvent.SetBand(10, 3))
        assertEquals(listOf(12, 0, 0, 0, 0, 0, 0, 0, 0, -5), kept.equalizer)
        assertEquals(kept.equalizer, ui.sound!!.equalizer)
        assertEquals(12f, engine.videoChain!!.bandsDb.first())
        assertEquals(-5f, engine.videoChain!!.bandsDb.last())
        send(PlayerEvent.ResetEqualizer)
        assertEquals(List(10) { 0 }, kept.equalizer)
        assertEquals(0f, engine.videoChain!!.bandsDb.first())
    }

    @Test fun theLevelsAreKeptAndComparingEndsOnLeaving() = player {
        open(0); arrive()
        send(PlayerEvent.SetBass(14))
        assertEquals(10, kept.bass)
        send(PlayerEvent.CompareSound(true))
        assertTrue(ui.sound!!.comparing)
        send(PlayerEvent.Close)
        assertEquals("compare false", calls.last { it.startsWith("compare") })
    }

    @Test fun anOutsideSubtitleBecomesATrackWhenChosen() = player(outside = listOf(ExternalSubtitle("file:///film.hi.srt", "hi"))) {
        open(0); arrive()
        assertEquals(1, ui.outsideSubtitles.size)
        send(PlayerEvent.SelectOutsideSubtitle("file:///film.hi.srt"))
        assertEquals("addSubtitle file:///film.hi.srt", calls.last())
        assertTrue(ui.outsideSubtitles.isEmpty())
        assertEquals("file:///film.hi.srt", ui.loadedSubtitles.getValue(10).uri)
    }
}
