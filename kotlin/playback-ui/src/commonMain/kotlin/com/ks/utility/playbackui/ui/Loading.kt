package com.ks.utility.playbackui.ui

import com.ks.utility.playbackengine.player.PlaybackState

/** A picture is on its way (the media opened, or came back after Home) and no frame is on the screen yet. */
internal val PlaybackState.loadingPicture: Boolean get() = hasVideo && !pictureReady && error == null

/** Play may be offered: not while the picture is loading, so the screen does not start black. */
internal val PlaybackState.pictureLoaded: Boolean get() = !loadingPicture
