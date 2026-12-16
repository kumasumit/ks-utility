package com.ks.utility.selftest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SelfTestEnvironmentTest {
    @Test fun anEmptyEnvironmentIsOffWithTheDefaultTimeout() {
        val e = SelfTestEnvironment.read(emptyMap())
        assertFalse(e.enabled); assertNull(e.out); assertNull(e.shots); assertEquals(180, e.timeoutSeconds)
    }

    @Test fun readsEveryVariable() {
        val e = SelfTestEnvironment.read(mapOf("KS_SELFTEST" to "1", "KS_SELFTEST_OUT" to "/t/r.txt", "KS_SELFTEST_SHOTS" to "/t/s", "KS_SELFTEST_TIMEOUT" to "240"))
        assertTrue(e.enabled); assertEquals("/t/r.txt", e.out); assertEquals("/t/s", e.shots); assertEquals(240, e.timeoutSeconds)
    }

    @Test fun onlyOneOrTrueTurnsItOn() {
        for (v in listOf("0", "", "yes", "2", "false")) assertFalse(SelfTestEnvironment.read(mapOf("KS_SELFTEST" to v)).enabled, v)
        for (v in listOf("1", "true", "TRUE", " 1 ")) assertTrue(SelfTestEnvironment.read(mapOf("KS_SELFTEST" to v)).enabled, v)
    }

    @Test fun aBadTimeoutIsRefusedAndABlankOneIsTheDefault() {
        for (v in listOf("0", "-5", "abc", "1.5", "86401")) assertFailsWith<IllegalArgumentException>(v) { SelfTestEnvironment.read(mapOf("KS_SELFTEST_TIMEOUT" to v)) }
        assertEquals(180, SelfTestEnvironment.read(mapOf("KS_SELFTEST_TIMEOUT" to " ", "KS_SELFTEST_OUT" to "")).timeoutSeconds)
        assertNull(SelfTestEnvironment.read(mapOf("KS_SELFTEST_OUT" to "")).out)
    }
}
