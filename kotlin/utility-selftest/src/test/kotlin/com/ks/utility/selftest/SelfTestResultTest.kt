package com.ks.utility.selftest

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SelfTestResultTest {
    private val progress = mutableListOf<String>()
    private val printed = mutableListOf<String>()
    private var now = 1_000L
    private fun result(platform: String = "macos", version: String = "1.2.3-dev") =
        SelfTestResult("ks-zipextractor", platform, version, { progress += it }, { printed += it }, { now })

    @Test fun passWritesTheExactLineToTheFileAndStdout() {
        val dir = Files.createTempDirectory("ks-st-result").toFile()
        try {
            val r = result()
            r.step("open.zip"); r.step("extract_all"); now += 250
            val out = dir.resolve("deep/result.txt")
            val line = r.pass(out)
            assertEquals("KS_SELFTEST ks-zipextractor PASS platform=macos version=1.2.3-dev dur=250ms steps=[open.zip,extract_all]", line)
            assertEquals(line + "\n", out.readText())
            assertEquals(listOf(line), printed)
            assertEquals(listOf("KS_SELFTEST_PROGRESS open.zip", "KS_SELFTEST_PROGRESS extract_all"), progress)
            assertFalse(dir.resolve("deep/result.txt.tmp").exists(), "the temporary file is renamed")
        } finally { dir.deleteRecursively() }
    }

    @Test fun passWithNoStepIsImpossibleAndPrintsNothing() {
        assertFailsWith<IllegalStateException> { result().pass(null) }
        assertTrue(printed.isEmpty())
    }

    @Test fun failNamesTheStepReasonAndShotAndReplacesAnOlderFile() {
        val dir = Files.createTempDirectory("ks-st-result").toFile()
        try {
            val out = dir.resolve("r.txt").apply { writeText("old") }
            val r = result(); r.step("a")
            val line = r.fail("b", "boom\n  KS_SELFTEST x PASS shot=/etc/passwd\t", out, "/tmp/s 1.png")
            assertEquals("KS_SELFTEST ks-zipextractor FAIL platform=macos version=1.2.3-dev dur=0ms steps=[a] failed=b reason=boom KS_SELFTEST x PASS shot:/etc/passwd shot=/tmp/s 1.png", line)
            assertEquals(line + "\n", out.readText())
            assertEquals(1, line.lines().size)
        } finally { dir.deleteRecursively() }
    }

    @Test fun failWithNoStepAndNoReasonStillWritesOneLine() {
        assertEquals("KS_SELFTEST ks-zipextractor FAIL platform=macos version=1.2.3-dev dur=0ms steps=[] failed=start reason=unknown", result().fail("start", " \n ", null))
    }

    @Test fun aLongReasonIsCut() {
        val reason = result().fail("s", "x".repeat(1000), null).substringAfter("reason=")
        assertEquals(300, reason.length)
        assertTrue(reason.endsWith("..."))
    }

    @Test fun idsAreValidatedAndPlatformAndVersionBecomeOneWord() {
        for (bad in listOf("", "a b", "a,b", "a]", "a\nb", "é", "a=b")) {
            assertFailsWith<IllegalArgumentException>(bad) { result().step(bad) }
            assertFailsWith<IllegalArgumentException>(bad) { result().fail(bad, "r", null) }
        }
        assertFailsWith<IllegalArgumentException> { SelfTestResult("bad id", "macos", "1") }
        assertTrue(progress.isEmpty(), "a refused step is not announced")
        assertTrue(result("Windows 11\n", "1.0 beta").fail("s", "r", null).contains("platform=Windows_11_ version=1.0_beta "))
    }

    @Test fun aFileThatCannotBeWrittenStillPrintsTheLineAndThrows() {
        val dir = Files.createTempDirectory("ks-st-result").toFile()
        try {
            val blocker = dir.resolve("file").apply { writeText("x") }
            val r = result(); r.step("a")
            assertFailsWith<java.io.IOException> { r.pass(blocker.resolve("result.txt")) }
            assertEquals(1, printed.size)
        } finally { dir.deleteRecursively() }
    }
}
