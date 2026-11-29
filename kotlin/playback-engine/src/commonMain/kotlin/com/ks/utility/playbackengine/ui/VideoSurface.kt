package com.ks.utility.playbackengine.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ks.utility.playbackengine.player.PlayerEngine

/**
 * Draws the engine's picture. Each platform draws its own engine's frames. With [fill] the
 * picture covers the whole area and its edges are cut off; otherwise it fits inside.
 */
@Composable
expect fun VideoSurface(engine: PlayerEngine, modifier: Modifier = Modifier, fill: Boolean = false)
