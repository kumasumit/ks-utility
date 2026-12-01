package com.ks.utility.playbackengine.player

import kotlin.test.Test
import kotlin.test.assertEquals

class DecoderRowsTest {
    private val mtk = "c2.mtk.vp9.decoder"

    @Test fun aCorrectlyCroppedPictureNeverLosesARow() {
        for (height in listOf(1, 800, 1080, 2026, 2160)) assertEquals(0, paddedBottomRows(mtk, height, height))
        // Output shorter than the stream, or a stream of unknown height.
        assertEquals(0, paddedBottomRows(mtk, 2160, 2026))
        assertEquals(0, paddedBottomRows(mtk, -1, 2032))
    }

    @Test fun onlyPaddingOfMediaTeksVp9DecoderIsCovered() {
        assertEquals(6, paddedBottomRows(mtk, 2026, 2032))
        assertEquals(22, paddedBottomRows("OMX.MTK.VIDEO.DECODER.VP9", 2026, 2048))
        assertEquals(0, paddedBottomRows("c2.mtk.hevc.decoder", 2026, 2032))
        assertEquals(0, paddedBottomRows("c2.android.vp9.decoder", 2026, 2032))
        assertEquals(0, paddedBottomRows(null, 2026, 2032))
        assertEquals(0, paddedBottomRows(mtk, 2026, 2032, rotated = true))
        assertEquals(0, paddedBottomRows(mtk, 1080, 2160))
    }
}
