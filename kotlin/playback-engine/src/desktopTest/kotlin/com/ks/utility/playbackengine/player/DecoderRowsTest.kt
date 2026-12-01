package com.ks.utility.playbackengine.player

import kotlin.test.Test
import kotlin.test.assertEquals

class DecoderRowsTest {
    @Test fun onlyMediaTeksVp9DecoderWithAnUnevenHeightLosesRows() {
        assertEquals(10, brokenBottomRows("c2.mtk.vp9.decoder", 2026))
        assertEquals(10, brokenBottomRows("OMX.MTK.VIDEO.DECODER.VP9", 2026))
        assertEquals(0, brokenBottomRows("c2.mtk.vp9.decoder", 2160))
        assertEquals(0, brokenBottomRows("c2.mtk.hevc.decoder", 2026))
        assertEquals(0, brokenBottomRows("c2.android.vp9.decoder", 2026))
        assertEquals(0, brokenBottomRows(null, 2026))
        assertEquals(0, brokenBottomRows("c2.mtk.vp9.decoder", 0))
    }
}
