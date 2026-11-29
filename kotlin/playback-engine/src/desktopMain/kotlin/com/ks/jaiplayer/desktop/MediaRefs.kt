package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.player.MediaRef
import java.io.File

/** A `file:///` URI, the form libVLC and the recent list use. */
fun fileUri(file: File): String = file.absoluteFile.toPath().toUri().toString()

fun mediaRefOf(file: File) = MediaRef(fileUri(file), file.name)
