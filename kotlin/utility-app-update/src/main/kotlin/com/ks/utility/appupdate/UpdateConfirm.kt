package com.ks.utility.appupdate

import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom

/**
 * What the app does so that an update can be undone (specs/app-update.md, "Keeping the previous
 * app", KU-067). The installer keeps the old app beside the new one until the new one has shown
 * that it started: call [onStart] as early as the process can, and [confirmStartup] when the
 * first window has been drawn. An app that calls neither is judged by the swap script alone: its
 * program must still be running [GRACE_SECONDS] after it was opened.
 *
 * Beside the app (`/Applications/`), hidden, the installer leaves `.X.app.update-state` (the
 * update's nonce and version; the app appends `started <nonce>` and `confirmed <nonce>` lines),
 * the new app as `.X.app.update` while it is staged, and the old one as `.X.app.previous` while
 * the new one is unconfirmed. When an update is rolled back, `failed-update.json`
 * (`{version, sha256, at}`) is written in the person's own `~/Library/Application Support/<bundle id>/`,
 * and [DesktopInstaller.install] refuses that file again unless asked ([failedUpdate]).
 * Nothing here runs on another system than macOS, and nothing opens a connection.
 */
object UpdateConfirm {
    /** How long the swap script waits for a sign from an app that does not use this helper. */
    const val GRACE_SECONDS = 15

    /** How long it waits for `confirmed` from an app that did call [onStart]. */
    const val CEILING_SECONDS = 60

    /** A staged `.update` folder or a `.previous` copy older than this is removed by [onStart] (1 hour). */
    const val STALE_AFTER_MS = 60L * 60 * 1000

    /** An unconfirmed update's state file and its `.previous` copy older than this are removed by [onStart] (24 hours). */
    const val STALE_PENDING_AFTER_MS = 24L * 60 * 60 * 1000

    /** The record of an update that was rolled back: the version, the sha256 of its disk image, when (UTC, ISO 8601). */
    data class FailedUpdate(val version: String, val sha256: String, val at: String)

    /** What [onStart] removed. */
    data class Cleaned(val staging: Boolean, val previous: Boolean, val state: Boolean)

    /** Call at process start: tells the swap script that this new app is running the helper, and removes what an update left behind. */
    fun onStart(): Cleaned = onStart(runningBundle(), System.currentTimeMillis())

    /**
     * Call when the first window has been drawn (any screen the person can see counts, a sign-in
     * included): confirms the update to the swap script and removes the previous app at once.
     * True when an update was waiting for it.
     */
    fun confirmStartup(): Boolean = confirmStartup(runningBundle())

    /** The update that was rolled back, if it is the one recorded for [bundleId]; null when none. */
    fun failedUpdate(bundleId: String): FailedUpdate? = failedUpdate(failedFile(bundleId, userHome()))

    /** Forgets the recorded failure of [bundleId], so [DesktopInstaller.install] offers that file again. */
    fun clearFailedUpdate(bundleId: String) {
        failedFile(bundleId, userHome()).delete()
    }

    // ---- The pieces, with the app and the clock given, for the tests. ----

    internal class State(val nonce: String, val version: String, val lines: List<String>) {
        fun has(mark: String) = lines.any { it == "$mark $nonce" }
    }

    internal fun stagedFile(app: File) = File(app.parentFile, ".${app.name}.update")
    internal fun previousFile(app: File) = File(app.parentFile, ".${app.name}.previous")
    internal fun stateFile(app: File) = File(app.parentFile, ".${app.name}.update-state")
    internal fun userHome() = File(System.getProperty("user.home").orEmpty())
    internal fun failedFile(bundleId: String, home: File) = File(home, "Library/Application Support/$bundleId/failed-update.json")

    internal fun newNonce(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    internal fun readState(app: File): State? {
        val lines = runCatching { stateFile(app).readLines() }.getOrNull() ?: return null
        val nonce = lines.firstOrNull { it.startsWith("nonce ") }?.removePrefix("nonce ")?.trim().orEmpty()
        val version = lines.firstOrNull { it.startsWith("version ") }?.removePrefix("version ")?.trim().orEmpty()
        return if (nonce.isEmpty() || version.isEmpty()) null else State(nonce, version, lines.map { it.trim() })
    }

    internal fun writeState(app: File, nonce: String, version: String) {
        stateFile(app).writeText("nonce $nonce\nversion ${version.filter { !it.isWhitespace() }}\n")
    }

    private fun append(file: File, line: String) {
        FileOutputStream(file, true).use { it.write((line + "\n").toByteArray()) }
    }

    private fun remove(file: File) {
        if (file.exists() || java.nio.file.Files.isSymbolicLink(file.toPath())) output("/bin/rm", "-rf", file.path)
    }

    /** Whether the running [app] is the version the pending update brings (an old app left running by a dead script is not). */
    private fun isTheNewApp(app: File, state: State) = bundleInfo(app)?.version == state.version

    internal fun onStart(app: File?, now: Long): Cleaned {
        if (app == null || !app.isDirectory) return Cleaned(staging = false, previous = false, state = false)
        val state = readState(app)
        if (state != null && !state.has("started") && !state.has("confirmed") && isTheNewApp(app, state)) {
            runCatching { append(stateFile(app), "started ${state.nonce}") }
        }
        val old = previousFile(app)
        val stateFile = stateFile(app)
        val staged = stagedFile(app)
        var removedStaging = false
        var removedPrevious = false
        var removedState = false
        if (staged.exists() && now - staged.lastModified() > STALE_AFTER_MS) {
            runCatching { remove(staged) }.onSuccess { removedStaging = true }
        }
        val confirmed = state?.has("confirmed") == true
        val pendingTooOld = state != null && now - stateFile.lastModified() > STALE_PENDING_AFTER_MS
        if (state != null && (confirmed || pendingTooOld)) {
            if (old.exists()) runCatching { remove(old) }.onSuccess { removedPrevious = true }
            runCatching { remove(stateFile) }.onSuccess { removedState = true }
        } else if (state == null) {
            if (stateFile.exists()) runCatching { remove(stateFile) }.onSuccess { removedState = true } // not readable: nothing waits for it
            if (old.exists() && now - ctime(old) > STALE_AFTER_MS) runCatching { remove(old) }.onSuccess { removedPrevious = true }
        }
        return Cleaned(removedStaging, removedPrevious, removedState)
    }

    internal fun confirmStartup(app: File?): Boolean {
        if (app == null || !app.isDirectory) return false
        val state = readState(app) ?: return false
        if (!isTheNewApp(app, state)) return false
        if (!state.has("confirmed")) append(stateFile(app), "confirmed ${state.nonce}")
        remove(previousFile(app))
        return true
    }

    internal fun failedUpdate(file: File): FailedUpdate? {
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        fun field(name: String) = Regex("\"$name\"\\s*:\\s*\"([^\"]*)\"").find(text)?.groupValues?.get(1)
        return FailedUpdate(field("version") ?: return null, field("sha256") ?: return null, field("at") ?: return null)
    }

    /** When the folder last changed its name or place (a renamed folder keeps its contents' times). */
    private fun ctime(file: File): Long = runCatching {
        (java.nio.file.Files.getAttribute(file.toPath(), "unix:ctime", java.nio.file.LinkOption.NOFOLLOW_LINKS) as java.nio.file.attribute.FileTime).toMillis()
    }.getOrDefault(file.lastModified())
}
