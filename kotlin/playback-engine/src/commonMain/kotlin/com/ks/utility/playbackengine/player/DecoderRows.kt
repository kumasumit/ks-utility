package com.ks.utility.playbackengine.player

/**
 * Rows at the bottom of the picture that a video decoder leaves unwritten, to be covered.
 *
 * MediaTek's VP9 decoder (seen on a MediaTek Google TV, `c2.mtk.vp9.decoder`) shows green rows
 * in the right part of the bottom edge when the height is not a multiple of 16: 3840x2026 files,
 * never 3840x2160 ones, while the same frames decode cleanly elsewhere. The rows past the last
 * whole 16 are the broken ones. Zero for every other decoder and height.
 */
internal fun brokenBottomRows(decoder: String?, height: Int): Int {
    val mediaTekVp9 = decoder != null && decoder.contains("mtk", ignoreCase = true) && decoder.contains("vp9", ignoreCase = true)
    return if (mediaTekVp9 && height > 0) height % 16 else 0
}
