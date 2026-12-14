package com.ks.utility.appupdate

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the app does to confirm an update, and the swap script's launcher (KU-067). */
class UpdateConfirmTest {
    private val folder: File = Files.createTempDirectory("ks-confirm").toFile().canonicalFile
    private val mac = System.getProperty("os.name").startsWith("Mac")

    @AfterTest fun clean() {
        ProcessBuilder("rm", "-rf", folder.path).start().waitFor()
    }

    private fun app(version: String): File {
        val app = File(File(folder, "Applications").apply { mkdirs() }, "Player.app")
        File(app, "Contents/MacOS").mkdirs()
        File(app, "Contents/Info.plist").writeText(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?><plist version=\"1.0\"><dict><key>CFBundleIdentifier</key><string>com.example.player</string>" +
                "<key>CFBundleShortVersionString</key><string>$version</string></dict></plist>",
        )
        return app
    }

    private fun folderWith(vararg names: String, at: File) = names.forEach { File(at, "$it/x").apply { parentFile.mkdirs() }.writeText(it) }

    private fun stateLines(app: File) = File(app.parentFile, ".Player.app.update-state").readLines()

    // issue: KU-067
    @Test fun theNewAppConfirmsAndTheOldOneGoesAndOnlyTheNewAppConfirms() {
        if (!mac) return
        val new = app("1.1.0")
        UpdateConfirm.writeState(new, "abc123", "1.1.0")
        val previous = UpdateConfirm.previousFile(new).apply { mkdirs() }
        File(previous, "x").writeText("old app")
        // Not the app the update brings (the old one, left running when its swap script was killed): nothing happens.
        val oldApp = File(folder, "other/Player.app").also { File(it, "Contents").mkdirs() }
        File(new.parentFile, ".Player.app.update-state").copyTo(File(oldApp.parentFile, ".Player.app.update-state"))
        File(new, "Contents/Info.plist").copyTo(File(oldApp, "Contents/Info.plist"))
        File(oldApp, "Contents/Info.plist").writeText(File(oldApp, "Contents/Info.plist").readText().replace("1.1.0", "1.0.0"))
        assertFalse(UpdateConfirm.confirmStartup(oldApp))
        assertEquals(listOf("nonce abc123", "version 1.1.0"), stateLines(new))
        assertTrue(previous.exists())
        // The new app: started, then confirmed; the previous copy is removed; the state file stays for the script.
        assertEquals(UpdateConfirm.Cleaned(staging = false, previous = false, state = false), UpdateConfirm.onStart(new, System.currentTimeMillis()))
        assertEquals(listOf("nonce abc123", "version 1.1.0", "started abc123"), stateLines(new))
        UpdateConfirm.onStart(new, System.currentTimeMillis())
        assertEquals(3, stateLines(new).size, "started is written once")
        assertTrue(UpdateConfirm.confirmStartup(new))
        assertEquals("confirmed abc123", stateLines(new).last())
        assertFalse(previous.exists())
        assertTrue(UpdateConfirm.confirmStartup(new), "a second call is harmless")
        assertEquals(1, stateLines(new).count { it.startsWith("confirmed") })
        // Nothing pending, nothing to do.
        File(new.parentFile, ".Player.app.update-state").delete()
        assertFalse(UpdateConfirm.confirmStartup(new))
        assertFalse(UpdateConfirm.confirmStartup(null))
    }

    // issue: KU-067
    @Test fun whatAnUpdateLeftBehindIsRemovedWhenItIsStaleAndNotBefore() {
        if (!mac) return
        val app = app("1.1.0")
        val now = System.currentTimeMillis()
        val later = now + 2 * 60 * 60 * 1000L      // 2 hours on
        val muchLater = now + 25 * 60 * 60 * 1000L // 25 hours on
        val staged = UpdateConfirm.stagedFile(app).apply { mkdirs() }
        File(staged, "x").writeText("partial")
        val previous = UpdateConfirm.previousFile(app).apply { mkdirs() }
        // A fresh staging folder and a fresh previous copy stay.
        assertEquals(UpdateConfirm.Cleaned(false, false, false), UpdateConfirm.onStart(app, now))
        assertTrue(staged.exists() && previous.exists())
        // After an hour, with no state file waiting for them, both go.
        assertEquals(UpdateConfirm.Cleaned(staging = true, previous = true, state = false), UpdateConfirm.onStart(app, later))
        assertFalse(staged.exists() || previous.exists())
        // An unconfirmed update that is not a day old keeps its previous copy; a day later it goes with its state file.
        UpdateConfirm.previousFile(app).mkdirs()
        UpdateConfirm.writeState(app, "n1", "1.1.0")
        assertEquals(UpdateConfirm.Cleaned(false, false, false), UpdateConfirm.onStart(app, later))
        assertTrue(previous.exists())
        assertEquals(UpdateConfirm.Cleaned(staging = false, previous = true, state = true), UpdateConfirm.onStart(app, muchLater))
        // A confirmed one goes at once.
        UpdateConfirm.previousFile(app).mkdirs()
        UpdateConfirm.writeState(app, "n2", "1.1.0")
        assertTrue(UpdateConfirm.confirmStartup(app))
        UpdateConfirm.previousFile(app).mkdirs()
        assertEquals(UpdateConfirm.Cleaned(staging = false, previous = true, state = true), UpdateConfirm.onStart(app, now))
        // No app, no bundle: nothing.
        assertEquals(UpdateConfirm.Cleaned(false, false, false), UpdateConfirm.onStart(null, now))
    }

    // issue: KU-067
    @Test fun aFailedUpdateIsReadBackAndForgotten() {
        val home = File(folder, "home")
        val file = UpdateConfirm.failedFile("com.example.player", home)
        assertNull(UpdateConfirm.failedUpdate(file))
        file.parentFile.mkdirs()
        file.writeText("{\"version\":\"1.1.0\",\"sha256\":\"${"a".repeat(64)}\",\"at\":\"2026-12-14T20:00:00Z\"}\n")
        assertEquals(UpdateConfirm.FailedUpdate("1.1.0", "a".repeat(64), "2026-12-14T20:00:00Z"), UpdateConfirm.failedUpdate(file))
        file.writeText("{\"version\":\"1.1.0\"")
        assertNull(UpdateConfirm.failedUpdate(file), "a torn file is no record")
        assertEquals(File(home, "Library/Application Support/com.example.player/failed-update.json"), file)
    }

    // issue: KU-067
    @Test fun theSwapScriptStartsInAGroupOfItsOwnAndIgnoresHangUp() {
        if (!mac) return
        val script = File(folder, "rec.sh").apply {
            writeText("#!/bin/sh\necho \"\$\$ \$(ps -o pgid= -p \$\$ | tr -d ' ')\" > \"${folder.path}/started\"\n/bin/sleep 2\necho alive > \"${folder.path}/alive\"\n")
        }
        output(*detached(listOf("/bin/sh", script.path)).toTypedArray())
        val started = File(folder, "started")
        val until = System.currentTimeMillis() + 10_000
        while (!started.exists() && System.currentTimeMillis() < until) Thread.sleep(50)
        val (pid, pgid) = started.readText().trim().split(' ')
        val mine = output("/bin/ps", "-o", "pgid=", "-p", ProcessHandle.current().pid().toString()).trim()
        assertNotEquals(mine, pgid, "not in this program's process group")
        assertEquals(pid, pgid, "leader of a group of its own")
        output("/bin/kill", "-HUP", pid)
        val alive = File(folder, "alive")
        val end = System.currentTimeMillis() + 10_000
        while (!alive.exists() && System.currentTimeMillis() < end) Thread.sleep(50)
        assertTrue(alive.exists(), "it went on after a hang-up")
    }
}
