package com.ks.utility.playbackengine.matroska

/**
 * Finds a Matroska file's Cues (its seek index) when only a second, chained SeekHead names them
 * (specs/playback-contract.md). mkvmerge-style muxers write such files; Media3 reads the first
 * SeekHead only and then calls the file unseekable.
 */
internal object SeekHeads {
    const val EBML = 0x1A45DFA3L
    const val SEGMENT = 0x18538067L
    const val SEEK_HEAD = 0x114D9B74L
    const val SEEK = 0x4DBBL
    const val SEEK_ID = 0x53ABL
    const val SEEK_POSITION = 0x53ACL
    const val CUES = 0x1C53BB6BL
    private const val CLUSTER = 0x1F43B675L
    const val TRACKS = 0x1654AE6BL

    /** How much of the file's start is looked at; the first SeekHead stands right at its front. */
    const val HEAD_BYTES = 64 * 1024

    /** The most of a chained SeekHead that is read (real ones are a few hundred bytes). */
    const val SEEK_HEAD_BYTES = 16 * 1024

    /** The most chained SeekHeads that are followed. */
    const val MAX_HOPS = 4

    /** One SeekHead's entries: positions are counted from the start of the segment's data. */
    data class Entries(val cues: Long?, val seekHeads: List<Long>)

    /** The file's start: where the segment's data begins, and what its first SeekHeads list. */
    data class Head(val segmentStart: Long, val entries: Entries)

    private class Element(val id: Long, val dataStart: Int, val size: Long) {
        /** The end of the content, when all of it is within [limit]. */
        fun end(limit: Int): Int? = if (size >= 0 && size <= limit - dataStart) dataStart + size.toInt() else null
    }

    /** Null unless [bytes], the start of a file, hold a segment with a SeekHead before its first cluster. */
    fun head(bytes: ByteArray, length: Int = bytes.size): Head? {
        val ebml = element(bytes, 0, length)?.takeIf { it.id == EBML } ?: return null
        val segment = element(bytes, ebml.end(length) ?: return null, length)?.takeIf { it.id == SEGMENT } ?: return null
        var at = segment.dataStart
        var cues: Long? = null
        val seekHeads = mutableListOf<Long>()
        var found = false
        while (true) {
            val child = element(bytes, at, length) ?: break
            if (child.id == CLUSTER) break
            val end = child.end(length) ?: break
            if (child.id == SEEK_HEAD) {
                val entries = entries(bytes, child.dataStart, end)
                found = true
                cues = cues ?: entries.cues
                seekHeads += entries.seekHeads
            }
            at = end
        }
        return if (found) Head(segment.dataStart.toLong(), Entries(cues, seekHeads)) else null
    }

    /** Where a file's Tracks stand, as far as its first bytes show (KU-042). */
    enum class TracksLayout {
        /** Tracks come before the first Cluster, as players expect. */
        BeforeClusters,

        /** The first Cluster comes with no Tracks before it: the Tracks stand later (a second SeekHead names them), or are missing. */
        AfterClusters,

        /** Not a Matroska file, or its start does not reach a Cluster within [bytes]: nothing is claimed. */
        Unknown,
    }

    /**
     * Where the Tracks stand in the file whose first [length] bytes are [bytes]. Media3's Matroska
     * extractor reads Clusters as they come and drops the samples of tracks it has not heard of,
     * so a file whose Tracks stand after its Clusters (old Lavf 58.29 muxes) never gets a decoder
     * and never errors. Only the top-level elements up to the first Cluster are walked.
     */
    fun tracksLayout(bytes: ByteArray, length: Int = bytes.size): TracksLayout {
        val ebml = element(bytes, 0, length)?.takeIf { it.id == EBML } ?: return TracksLayout.Unknown
        val segment = element(bytes, ebml.end(length) ?: return TracksLayout.Unknown, length)
            ?.takeIf { it.id == SEGMENT } ?: return TracksLayout.Unknown
        var at = segment.dataStart
        while (true) {
            val child = element(bytes, at, length) ?: return TracksLayout.Unknown
            if (child.id == TRACKS) return TracksLayout.BeforeClusters
            if (child.id == CLUSTER) return TracksLayout.AfterClusters
            at = child.end(length) ?: return TracksLayout.Unknown
        }
    }

    /** The entries of the SeekHead at the start of [bytes]; null when something else stands there. */
    fun seekHead(bytes: ByteArray, length: Int = bytes.size): Entries? {
        val element = element(bytes, 0, length)?.takeIf { it.id == SEEK_HEAD } ?: return null
        return entries(bytes, element.dataStart, element.end(length) ?: return null)
    }

    private fun entries(bytes: ByteArray, from: Int, to: Int): Entries {
        var cues: Long? = null
        val seekHeads = mutableListOf<Long>()
        forEachChild(bytes, from, to) { seek, end ->
            if (seek.id != SEEK) return@forEachChild
            var id: Long? = null
            var position: Long? = null
            forEachChild(bytes, seek.dataStart, end) { field, fieldEnd ->
                if (field.id == SEEK_ID) id = unsigned(bytes, field.dataStart, fieldEnd)
                if (field.id == SEEK_POSITION) position = unsigned(bytes, field.dataStart, fieldEnd)
            }
            val at = position?.takeIf { it >= 0 } ?: return@forEachChild
            if (id == CUES && cues == null) cues = at
            if (id == SEEK_HEAD) seekHeads += at
        }
        return Entries(cues, seekHeads)
    }

    private inline fun forEachChild(bytes: ByteArray, from: Int, to: Int, action: (Element, Int) -> Unit) {
        var at = from
        while (at < to) {
            val child = element(bytes, at, to) ?: return
            val end = child.end(to) ?: return
            action(child, end)
            at = end
        }
    }

    private fun unsigned(bytes: ByteArray, from: Int, to: Int): Long? {
        if (to - from !in 1..8) return null
        var value = 0L
        for (i in from until to) value = (value shl 8) or (bytes[i].toLong() and 0xFF)
        return value
    }

    /** The element header at [at], or null when it is not whole or not valid. */
    private fun element(bytes: ByteArray, at: Int, limit: Int): Element? {
        val idLength = vintLength(bytes, at, limit, 4) ?: return null
        val id = unsigned(bytes, at, at + idLength) ?: return null
        val sizeAt = at + idLength
        val sizeLength = vintLength(bytes, sizeAt, limit, 8) ?: return null
        val marker = 1L shl (7 * sizeLength)
        val raw = unsigned(bytes, sizeAt, sizeAt + sizeLength) ?: return null
        val size = raw - marker
        // All ones means "size unknown", which only the segment and clusters use.
        return Element(id, sizeAt + sizeLength, if (size == marker - 1) -1 else size)
    }

    private fun vintLength(bytes: ByteArray, at: Int, limit: Int, longest: Int): Int? {
        if (at < 0 || at >= limit) return null
        val first = bytes[at].toInt() and 0xFF
        if (first == 0) return null
        val length = first.countLeadingZeroBits() - 24 + 1
        return length.takeIf { it <= longest && at + it <= limit }
    }
}

/**
 * The walk from a file's first SeekHead to its Cues: [next] is the position in the file to read a
 * SeekHead from, until it is null; [cues] is then the Cues' position in the segment, if found.
 * Nothing is walked when the first SeekHead names the Cues itself (Media3 handles that), and no
 * position outside [fileLength] is ever asked for.
 */
internal class CuesSearch(head: SeekHeads.Head?, private val fileLength: Long) {
    private val segmentStart = head?.segmentStart ?: 0
    private val pending = ArrayDeque<Long>()
    private val seen = mutableSetOf<Long>()
    private var hops = 0

    var cues: Long? = null
        private set
    var next: Long? = null
        private set

    init {
        if (head != null && head.entries.cues == null) {
            pending += head.entries.seekHeads
            advance()
        }
    }

    /** The bytes read at [next]. */
    fun read(bytes: ByteArray, length: Int = bytes.size) {
        val entries = SeekHeads.seekHead(bytes, length)
        val found = entries?.cues?.takeIf { inFile(it) }
        if (found != null) {
            cues = found
            next = null
            return
        }
        if (entries != null) pending += entries.seekHeads
        advance()
    }

    private fun inFile(inSegment: Long) = inSegment < fileLength - segmentStart

    private fun advance() {
        next = null
        while (hops < SeekHeads.MAX_HOPS) {
            val candidate = pending.removeFirstOrNull() ?: return
            if (inFile(candidate) && seen.add(candidate)) {
                hops++
                next = segmentStart + candidate
                return
            }
        }
    }
}
