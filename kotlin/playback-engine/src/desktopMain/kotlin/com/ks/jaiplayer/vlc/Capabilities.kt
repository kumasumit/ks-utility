package com.ks.jaiplayer.vlc

import com.ks.jaiplayer.player.AudioCodecSupport
import com.ks.jaiplayer.player.HdrOutput
import com.ks.jaiplayer.player.PlaybackCapabilities
import com.ks.jaiplayer.player.VideoCodecSupport

/**
 * What the bundled libVLC plays: software decoders (FFmpeg and dav1d) with no fixed size limit.
 * [platformHdr]: the macOS video layer hands HDR to the system; the frame path converts it to SDR.
 */
internal fun desktopCapabilities(platformHdr: Boolean) = PlaybackCapabilities(
    containers = setOf("mp4", "mkv", "webm", "avi", "ts", "ps", "flv", "ogg", "wav", "mp3", "flac", "aac", "hls"),
    video = listOf("h264", "hevc", "vp8", "vp9", "av1", "mpeg2", "mpeg4").map { VideoCodecSupport(it, hdr = it in setOf("hevc", "vp9", "av1")) },
    audio = listOf("aac", "mp3", "ac3", "eac3", "dts", "truehd", "flac", "opus", "vorbis", "pcm").map { AudioCodecSupport(it, decode = true) },
    hdrOutput = if (platformHdr) HdrOutput.Platform else HdrOutput.ToneMapped,
    // Through the module's local route (PinnedProxy).
    pinnedStreams = true,
)
