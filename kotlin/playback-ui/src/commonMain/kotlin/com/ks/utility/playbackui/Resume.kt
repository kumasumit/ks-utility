package com.ks.utility.playbackui

/** A video this far in has been started: nearer the beginning it just starts there. */
internal const val RESUME_FROM_MS = 30_000L
private const val END_MS = 2 * 60_000L

/**
 * Whether a saved position is worth asking about (the owner's rule): at least 30 s in, and not
 * near the end. With less than 2 minutes or less than 5% of the length left the video counts as
 * watched. Without a length only the beginning is judged.
 */
internal fun isResumable(positionMs: Long, durationMs: Long): Boolean {
    if (positionMs < RESUME_FROM_MS) return false
    if (durationMs <= 0) return true
    val left = durationMs - positionMs
    return left >= END_MS && left >= durationMs / 20
}

/** Reports the position to the app at the moments the screen promises ([ProgressListener]). */
internal class ProgressReporter(private val listener: ProgressListener?) {
    private var item: String? = null
    private var position = 0L
    private var duration = 0L
    private var playing = false
    private var reportedAt: Long? = null

    /** [position] is where [item] is now; [active] false while there is no position to keep. */
    fun update(item: String?, positionMs: Long, durationMs: Long, isPlaying: Boolean, active: Boolean, nowMs: Long) {
        if (item != this.item) {
            report()
            this.item = item
            position = 0
            duration = 0
            playing = false
            reportedAt = null
        }
        if (!active || item == null) return
        position = positionMs
        duration = durationMs
        val paused = playing && !isPlaying
        playing = isPlaying
        if (isPlaying && reportedAt == null) reportedAt = nowMs
        val due = isPlaying && nowMs - (reportedAt ?: nowMs) >= EVERY_MS
        if (paused || due) {
            report()
            reportedAt = if (isPlaying) nowMs else null
        }
    }

    /** Now: on leaving, on going to the background, and for the item that is left behind. */
    fun report() {
        val id = item ?: return
        if (duration > 0) listener?.progress(id, position, duration)
    }

    private companion object {
        const val EVERY_MS = 10_000L
    }
}
