package com.ks.jaiplayer.mac

import com.ks.jaiplayer.vlc.NativeVideoOutput
import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.io.File

/**
 * macOS's video output (specs/plan-macos-playback.md, "Native video layer"): the helper built from
 * `desktop/mac/native/JaiVideoLayer.m` shows libVLC's frames in an AVSampleBufferDisplayLayer
 * under the Compose window, so macOS converts the colours, shows HDR and tone-maps it, and the
 * app neither converts nor uploads frames. Its C functions are libVLC's video callbacks.
 */
internal class MacVideoLayer private constructor(private val helper: NativeLibrary) : NativeVideoOutput {
    private val handle: Pointer = fn("jvl_create").invokePointer(emptyArray())

    private fun fn(name: String): Function = helper.getFunction(name)

    override fun install(libDir: File, player: Pointer): Boolean = runCatching {
        val vlc = NativeLibrary.getInstance(File(libDir, "libvlc.dylib").path)
        vlc.getFunction("libvlc_video_set_format_callbacks").invokeVoid(arrayOf(player, fn("jvl_format"), fn("jvl_cleanup")))
        // The format callback receives a pointer to this opaque pointer.
        vlc.getFunction("libvlc_video_set_callbacks").invokeVoid(arrayOf(player, fn("jvl_lock"), fn("jvl_unlock"), fn("jvl_display"), handle))
        true
    }.getOrDefault(false)

    override fun prepare(primaries: Int, transfer: Int, matrix: Int, fullRange: Boolean, mastering: ByteArray?, lightLevel: ByteArray?) {
        fn("jvl_prepare").invokeVoid(arrayOf(handle, primaries, transfer, matrix, if (fullRange) 1 else 0,
            native(mastering), mastering?.size ?: 0, native(lightLevel), lightLevel?.size ?: 0))
    }

    override fun show(visible: Boolean, fill: Boolean) {
        fn("jvl_show").invokeVoid(arrayOf(handle, if (visible) 1 else 0, if (fill) 1 else 0))
    }

    override val videoWidth: Int get() = stats()[3].toInt()

    override fun frameCounts(): LongArray = stats().copyOf(3)

    /** Decoded, shown, skipped, width, height, attached (1 under Compose, 2 at the window root). */
    private fun stats(): LongArray {
        val out = Memory(6 * 8)
        fn("jvl_stats").invokeVoid(arrayOf(handle, out))
        return LongArray(6) { out.getLong(it * 8L) }
    }

    private fun native(bytes: ByteArray?): Memory? = bytes?.let { Memory(it.size.toLong()).apply { write(0, it, 0, it.size) } }

    companion object {
        /**
         * The video layer from the app's resources, or null: then the app draws frames itself, as on
         * Windows. `JAIPLAYER_VIDEO_LAYER=0` turns it off, for diagnosis.
         */
        fun load(): MacVideoLayer? {
            if (System.getenv("JAIPLAYER_VIDEO_LAYER") == "0") return null
            val resources = System.getProperty("compose.application.resources.dir") ?: return null
            val file = File(resources, "libjaivideolayer.dylib").takeIf { it.isFile } ?: return null
            return runCatching { MacVideoLayer(NativeLibrary.getInstance(file.path)) }
                .onFailure { System.err.println("Video layer not loaded, drawing frames in the app: $it") }
                .getOrNull()
        }
    }
}
