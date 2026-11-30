package com.ks.utility.playbackui.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ks.utility.playbackui.PlayerFormFactor

/** Sizes that change with the form factor: TV is read from three metres away. */
internal data class Metrics(
    val icon: Dp,
    val button: Dp,
    val gap: Dp,
    /** Margins kept clear on every screen; TV uses the suite's 48 dp / 27 dp overscan margins. */
    val safe: PaddingValues,
    val fontScale: Float,
)

internal val LocalMetrics = staticCompositionLocalOf { metricsFor(PlayerFormFactor.Desktop) }
internal val LocalFormFactor = staticCompositionLocalOf { PlayerFormFactor.Desktop }

internal fun metricsFor(form: PlayerFormFactor) = when (form) {
    PlayerFormFactor.Desktop -> Metrics(20.dp, 36.dp, 12.dp, PaddingValues(16.dp), 1f)
    PlayerFormFactor.Phone -> Metrics(24.dp, 44.dp, 12.dp, PaddingValues(16.dp), 1f)
    PlayerFormFactor.Tv -> Metrics(32.dp, 56.dp, 20.dp, PaddingValues(horizontal = 48.dp, vertical = 27.dp), 1.4f)
}
