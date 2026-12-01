package com.ks.utility.playbackengine.vlc

import kotlin.test.Test
import kotlin.test.assertEquals

class SubtitleClearanceTest {
    @Test
    fun onlyWhatIsCoveredOfThePictureCounts() {
        // A 1280 × 720 video in a 1280 × 720 window: 150 covered, 150 up.
        assertEquals(150, subtitleLift(SubtitleClearance(1280f, 720f, 150f, fill = false), 1280, 720))
        // Twice as large on screen: half as many pixels of the video.
        assertEquals(75, subtitleLift(SubtitleClearance(2560f, 1440f, 150f, fill = false), 1280, 720))
        // A taller window has 40 pixels of bar below the picture.
        assertEquals(110, subtitleLift(SubtitleClearance(1280f, 800f, 150f, fill = false), 1280, 720))
        // The controls end in the bar: the subtitles stay.
        assertEquals(0, subtitleLift(SubtitleClearance(1280f, 1100f, 150f, fill = false), 1280, 720))
    }

    @Test
    fun aCroppedPictureAlsoLosesWhatIsBelowTheWindow() {
        // Filling 1280 × 600 crops 60 below.
        assertEquals(210, subtitleLift(SubtitleClearance(1280f, 600f, 150f, fill = true), 1280, 720))
    }

    @Test
    fun nothingCoveredOrUnknownMovesNothingAndNeverPastHalf() {
        assertEquals(0, subtitleLift(SubtitleClearance(1280f, 720f, 0f, fill = false), 1280, 720))
        assertEquals(0, subtitleLift(SubtitleClearance(0f, 0f, 150f, fill = false), 1280, 720))
        assertEquals(0, subtitleLift(SubtitleClearance(1280f, 720f, 150f, fill = false), 0, 0))
        assertEquals(360, subtitleLift(SubtitleClearance(1280f, 200f, 150f, fill = false), 1280, 720))
    }
}
