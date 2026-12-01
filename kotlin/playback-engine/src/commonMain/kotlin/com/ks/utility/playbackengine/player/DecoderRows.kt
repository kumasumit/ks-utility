package com.ks.utility.playbackengine.player

/**
 * Rows at the bottom of a decoded picture that are not part of it, to be covered.
 *
 * For MediaTek's VP9 decoder (green rows seen on a MediaTek Google TV, 3840x2026 files, never
 * 3840x2160 ones, while the same frames decode cleanly elsewhere): when what it puts out is
 * taller than the stream, the extra rows are its padding. A correctly cropped picture, as tall
 * as the stream, never loses a row. Zero for every other decoder, for a rotated picture, and
 * for a difference too large to be padding (a stream changing its size).
 */
internal fun paddedBottomRows(decoder: String?, streamHeight: Int, outputHeight: Int, rotated: Boolean = false): Int {
    val mediaTekVp9 = decoder != null && decoder.contains("mtk", ignoreCase = true) && decoder.contains("vp9", ignoreCase = true)
    if (!mediaTekVp9 || rotated || streamHeight <= 0) return 0
    return (outputHeight - streamHeight).takeIf { it in 1 until MOST_PADDING } ?: 0
}

private const val MOST_PADDING = 64
