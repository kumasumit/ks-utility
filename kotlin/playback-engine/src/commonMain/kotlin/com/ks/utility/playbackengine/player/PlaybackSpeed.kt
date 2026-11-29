package com.ks.utility.playbackengine.player

/** The slowest and fastest speeds; both engines keep sound and picture going across this range. */
const val MIN_SPEED = 0.25f
const val MAX_SPEED = 4f

/** The speeds offered, slowest first. */
val playbackSpeeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f)

/** [speed] kept within [MIN_SPEED]..[MAX_SPEED], rounded to hundredths. */
fun clampSpeed(speed: Float): Float = kotlin.math.round(speed.coerceIn(MIN_SPEED, MAX_SPEED) * 100) / 100

/** How far a seek step goes, forwards or back. */
const val SEEK_STEP_MS = 10_000L
