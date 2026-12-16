package com.ks.utility.selftest

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * Records the steps of one self-test run and writes its one-line result (D61 section 1):
 * `KS_SELFTEST <app_id> <PASS|FAIL> platform=<os> version=<ver> dur=<ms>ms steps=[a,b] [failed=<id> reason=<msg>] [shot=<path>]`.
 * Every step sends `KS_SELFTEST_PROGRESS <id>` to [progress] (standard error; Android passes a logcat call),
 * so a timeout shows where the run stopped. [pass] and [fail] write the line to the file (a temporary
 * file, then a rename) and to [stdout], and return it. A run that passed no step cannot pass.
 */
class SelfTestResult(
    appId: String,
    platform: String,
    version: String,
    private val progress: (String) -> Unit = { System.err.println(it) },
    private val stdout: (String) -> Unit = { println(it) },
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private val appId = id(appId)
    private val platform = token(platform)
    private val version = token(version)
    private val started = clockMillis()
    private val steps = mutableListOf<String>()

    /** The steps passed so far, in order. */
    val passedSteps: List<String> get() = steps.toList()

    /** Records a step that passed. [id] is letters, digits, dot, dash and underscore. */
    fun step(id: String) {
        steps += id(id)
        progress("KS_SELFTEST_PROGRESS $id")
    }

    fun pass(out: File?): String {
        check(steps.isNotEmpty()) { "a self-test with no passed step cannot pass" }
        return finish("PASS", "", out)
    }

    /** [reason] is cut to one safe line; [shot] is the failure screenshot, if any. */
    fun fail(failedStep: String, reason: String, out: File?, shot: String? = null): String =
        finish("FAIL", " failed=${id(failedStep)} reason=${oneLine(reason).ifEmpty { "unknown" }}", out, shot?.let { " shot=${oneLine(it, 500)}" }.orEmpty())

    private fun finish(verdict: String, failure: String, out: File?, shot: String = ""): String {
        val line = "KS_SELFTEST $appId $verdict platform=$platform version=$version dur=${clockMillis() - started}ms steps=[${steps.joinToString(",")}]$failure$shot"
        try {
            if (out != null) writeAtomically(out, line)
        } finally {
            stdout(line)
        }
        return line
    }

    private companion object {
        private val ID = Regex("[A-Za-z0-9._-]+")

        private fun id(value: String): String = value.also { require(ID.matches(it)) { "not a valid self-test id: \"$it\"" } }

        /** A platform or version: one word, anything else becomes `_`. */
        private fun token(value: String): String = value.replace(Regex("[^A-Za-z0-9._+-]"), "_").ifEmpty { "_" }

        /** One line of at most [max] characters: control characters become spaces, and `shot=` cannot be faked. */
        fun oneLine(text: String, max: Int = 300): String {
            val line = text.map { if (it.isISOControl() || it == ' ' || it == ' ') ' ' else it }.joinToString("")
                .replace(Regex("\\s+"), " ").trim().replace("shot=", "shot:")
            return if (line.length > max) line.take(max - 3) + "..." else line
        }

        private fun writeAtomically(out: File, line: String) {
            val target = out.absoluteFile.toPath()
            Files.createDirectories(target.parent)
            val tmp = target.resolveSibling(target.fileName.toString() + ".tmp")
            Files.write(tmp, (line + "\n").toByteArray(Charsets.UTF_8))
            try {
                Files.move(tmp, target, ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, target, REPLACE_EXISTING)
            }
        }
    }
}
