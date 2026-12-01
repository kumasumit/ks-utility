package com.ks.utility.playbackengine.vlc

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** What covers the bottom of the video's [viewWidth] × [viewHeight] pixels: [covered] of them; [fill] crops the video. */
internal data class SubtitleClearance(val viewWidth: Float, val viewHeight: Float, val covered: Float, val fill: Boolean)

/**
 * How far up, in pixels of the video, its subtitles must move to stand clear of [clearance]: what
 * is covered of the picture itself, not of the bars beside it, and at most half the picture.
 */
internal fun subtitleLift(clearance: SubtitleClearance, videoWidth: Int, videoHeight: Int): Int {
    val (viewWidth, viewHeight, covered, fill) = clearance
    if (covered <= 0 || viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return 0
    val across = viewWidth / videoWidth
    val down = viewHeight / videoHeight
    val scale = if (fill) max(across, down) else min(across, down)
    // Below the picture: a bar, or (cropped) less than nothing.
    val below = (viewHeight - videoHeight * scale) / 2
    return ceil((covered - below) / scale).toInt().coerceIn(0, videoHeight / 2)
}

/**
 * libVLC 3 draws subtitles into the picture and its public API cannot move them while a file
 * plays. libVLC's core can: every video output has a "sub-margin" variable, in pixels of the
 * picture, and is a child of the media player (both read from VLC 3.0's sources; the structures
 * used here are unchanged across 3.0). A core without these functions leaves subtitles where they
 * are.
 */
internal class SubtitleMargin private constructor(private val core: Core) {
    @Suppress("FunctionName")
    private interface Core : Library {
        fun var_Create(obj: Pointer, name: String, type: Int): Int
        fun var_SetChecked(obj: Pointer, name: String, type: Int, value: Long): Int
        fun vlc_list_children(obj: Pointer): Pointer?
        fun vlc_list_release(list: Pointer)
    }

    /** Lets video outputs made later start with the margin set on [player]. Once for each player. */
    fun prepare(player: Pointer) {
        core.var_Create(player, NAME, INTEGER)
    }

    /** Moves [player]'s subtitles up by [pixels], now and in outputs made later. */
    fun set(player: Pointer, pixels: Int) {
        core.var_SetChecked(player, NAME, INTEGER, pixels.toLong())
        val list = core.vlc_list_children(player) ?: return
        try {
            // vlc_list_t: int i_type, int i_count, vlc_value_t *p_values (8 bytes each).
            val count = list.getInt(4)
            val values = list.getPointer(8) ?: return
            for (i in 0 until count) {
                val child = values.getPointer(i * 8L) ?: continue
                // An object starts with the name of its type.
                if (child.getPointer(0)?.getString(0) == VIDEO_OUTPUT) core.var_SetChecked(child, NAME, INTEGER, pixels.toLong())
            }
        } finally {
            core.vlc_list_release(list)
        }
    }

    companion object {
        private const val NAME = "sub-margin"
        private const val VIDEO_OUTPUT = "video output"
        private const val INTEGER = 0x30

        /** From the core library beside libVLC in [libDir]; null when it cannot be used. */
        fun load(libDir: File): SubtitleMargin? = runCatching {
            val windows = System.getProperty("os.name").startsWith("Windows")
            val file = File(libDir, if (windows) "libvlccore.dll" else "libvlccore.dylib")
            val library = com.sun.jna.NativeLibrary.getInstance(file.path)
            // All four, or none is used.
            for (name in listOf("var_Create", "var_SetChecked", "vlc_list_children", "vlc_list_release")) library.getFunction(name)
            SubtitleMargin(Native.load(file.path, Core::class.java))
        }.getOrNull()
    }
}
