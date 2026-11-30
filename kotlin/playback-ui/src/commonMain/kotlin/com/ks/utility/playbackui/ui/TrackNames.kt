package com.ks.utility.playbackui.ui

/** A language code as its name in the interface's language (`hin` → Hindi), or the code when unknown. */
internal expect fun languageName(code: String): String

/**
 * Audio and subtitle tracks as the menus list them: the language's name first, then what the file
 * calls the track ("English · SDH"). [tracks] are (language, title) pairs. A track with neither
 * is [unnamed] with its number; equal names are numbered, so no two tracks share one.
 */
internal fun trackNames(tracks: List<Pair<String?, String?>>, unnamed: (number: Int) -> String): List<String> {
    val names = tracks.mapIndexed { i, (language, title) ->
        val known = language?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
        val spoken = known?.let(::languageName)
        val extra = title?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals(known, ignoreCase = true) && !it.equals(spoken, ignoreCase = true)
        }
        listOfNotNull(spoken, extra).joinToString(" · ").ifEmpty { unnamed(i + 1) }
    }
    val taken = mutableSetOf<String>()
    return names.map { name ->
        var unique = name
        var n = 1
        if (names.count { it == name } > 1) unique = "$name ($n)"
        while (!taken.add(unique)) unique = "$name (${++n})"
        unique
    }
}
