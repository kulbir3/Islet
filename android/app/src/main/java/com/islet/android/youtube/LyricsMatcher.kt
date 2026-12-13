package com.islet.android.youtube

import kotlin.math.abs

/**
 * Decides whether a search result really is the song, so a wrong match is dropped instead of
 * showing lyrics of another song. Title, artist and length all have to agree.
 */
object LyricsMatcher {
    data class Song(val title: String, val artist: String, val durationSec: Double)

    data class Candidate(
        val title: String,
        val artist: String,
        val durationSec: Double,
        val hasSynced: Boolean,
        val hasPlain: Boolean
    )

    /** A score below this is not accepted. */
    const val MIN_SCORE = 60

    // Versions that are a different recording: a live take must not get the studio lyrics' timing
    private val VERSIONS = setOf("live", "remix", "acoustic", "instrumental", "karaoke", "cover", "demo", "sped", "slowed", "reverb", "nightcore", "8d")

    private fun versionsOf(title: String): Set<String> = SongNames.tokens(title).intersect(VERSIONS)

    /** "live", "remix" and so on found in a title, in a fixed order. Empty for a normal studio version. */
    fun versionTag(title: String): String = versionsOf(title).sorted().joinToString(",")

    /** How well [candidate] fits [song], or null if it must not be used. */
    fun score(song: Song, candidate: Candidate): Int? {
        if (!candidate.hasSynced && !candidate.hasPlain) return null
        if (versionsOf(song.title) != versionsOf(candidate.title)) return null

        val songTitle = SongNames.simplifyTitle(song.title)
        val candidateTitle = SongNames.simplifyTitle(candidate.title)
        val a = SongNames.normalize(songTitle)
        val b = SongNames.normalize(candidateTitle)
        if (a.isEmpty() || b.isEmpty()) return null

        val titleScore = when {
            a == b -> 70
            (a.contains(b) || b.contains(a)) && minOf(a.length, b.length) >= 4 -> 50
            else -> {
                val x = SongNames.tokens(songTitle)
                val y = SongNames.tokens(candidateTitle)
                val shared = x.intersect(y).size.toDouble()
                val all = x.union(y).size.toDouble()
                if (all > 0 && shared / all >= 0.6) 40 else return null
            }
        }

        val artistScore = if (SongNames.isUnknown(song.artist)) {
            // Nothing else confirms the song, so only an exact title is trusted
            if (titleScore < 70) return null
            0
        } else {
            val songArtist = SongNames.simplifyArtist(song.artist)
            val sameWords = SongNames.tokens(songArtist).intersect(SongNames.tokens(candidate.artist)).isNotEmpty()
            val x = SongNames.normalize(songArtist)
            val y = SongNames.normalize(candidate.artist)
            val contained = x.isNotEmpty() && y.isNotEmpty() && (x.contains(y) || y.contains(x))
            if (sameWords || contained) 30 else return null
        }

        val durationScore = if (song.durationSec > 0 && candidate.durationSec > 0) {
            val tolerance = (song.durationSec * 0.03).coerceIn(4.0, 10.0) * (if (candidate.hasSynced) 1.0 else 1.5)
            val diff = abs(song.durationSec - candidate.durationSec)
            if (diff > tolerance) return null
            (tolerance - diff).toInt()
        } else {
            0
        }

        return titleScore + artistScore + durationScore + (if (candidate.hasSynced) 10 else 0)
    }

    /** The index of the best acceptable result, or null if none is good enough. */
    fun bestIndex(song: Song, candidates: List<Candidate>): Int? =
        candidates.mapIndexedNotNull { index, c -> score(song, c)?.let { index to it } }
            .filter { it.second >= MIN_SCORE }
            .maxByOrNull { it.second }
            ?.first
}
