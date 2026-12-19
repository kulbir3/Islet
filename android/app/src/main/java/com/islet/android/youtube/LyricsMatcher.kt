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
    fun score(song: Song, candidate: Candidate): Int? = evaluate(song, candidate).score

    /** Why [candidate] was rejected, in words. Null when it fits. */
    fun rejectReason(song: Song, candidate: Candidate): String? = evaluate(song, candidate).reason

    private class Verdict(val score: Int?, val reason: String?)

    private fun reject(reason: String) = Verdict(null, reason)

    private fun evaluate(song: Song, candidate: Candidate): Verdict {
        if (!candidate.hasSynced && !candidate.hasPlain) return reject("it has no lyrics")
        if (versionsOf(song.title) != versionsOf(candidate.title)) return reject("a different version (live, remix, instrumental...)")

        val songTitle = SongNames.simplifyTitle(song.title)
        val candidateTitle = SongNames.simplifyTitle(candidate.title)
        val a = SongNames.normalize(songTitle)
        val b = SongNames.normalize(candidateTitle)
        if (a.isEmpty() || b.isEmpty()) return reject("no title")

        val titleScore = when {
            a == b -> 70
            (a.contains(b) || b.contains(a)) && minOf(a.length, b.length) >= 4 -> 50
            else -> {
                val x = SongNames.tokens(songTitle)
                val y = SongNames.tokens(candidateTitle)
                val shared = x.intersect(y).size.toDouble()
                val all = x.union(y).size.toDouble()
                if (all > 0 && shared / all >= 0.6) 40 else return reject("a different title")
            }
        }

        val known = song.durationSec > 0 && candidate.durationSec > 0
        val diff = if (known) abs(song.durationSec - candidate.durationSec) else 0.0

        val artistScore = if (SongNames.isUnknown(song.artist)) {
            // Nothing else confirms the song, so only an exact title is trusted
            if (titleScore < 70) return reject("the artist is unknown and the title is not exact")
            0
        } else {
            val songArtist = SongNames.simplifyArtist(song.artist)
            val sameWords = SongNames.tokens(songArtist).intersect(SongNames.tokens(candidate.artist)).isNotEmpty()
            val x = SongNames.normalize(songArtist)
            val y = SongNames.normalize(candidate.artist)
            val contained = x.isNotEmpty() && y.isNotEmpty() && (x.contains(y) || y.contains(x))
            when {
                sameWords || contained -> 30
                // "BOL4" and its Korean name can't be compared letter by letter. When the writing differs, an exact title with
                // the same length (within three seconds) is accepted. Two Latin names that differ are two artists.
                SongNames.isLatin(songArtist) != SongNames.isLatin(candidate.artist) &&
                    titleScore == 70 && known && diff <= 3.0 -> 0
                // Some LRCLIB entries use a featured artist or an alternate romanisation.
                // An exact title and virtually identical runtime are a safe fallback.
                titleScore == 70 && known && diff <= 2.0 -> 0
                else -> return reject("a different artist (\"${candidate.artist}\")")
            }
        }

        val durationScore = if (known) {
            val tolerance = (song.durationSec * 0.03).coerceIn(4.0, 10.0) * (if (candidate.hasSynced) 1.0 else 1.5)
            if (diff > tolerance) {
                return reject("a different length (${candidate.durationSec.toInt()} s, not ${song.durationSec.toInt()} s)")
            }
            (tolerance - diff).toInt()
        } else {
            0
        }

        return Verdict(titleScore + artistScore + durationScore + (if (candidate.hasSynced) 10 else 0), null)
    }

    /** The index of the best acceptable result, or null if none is good enough. */
    fun bestIndex(song: Song, candidates: List<Candidate>): Int? =
        candidates.mapIndexedNotNull { index, c -> score(song, c)?.let { index to it } }
            .filter { it.second >= MIN_SCORE }
            .maxByOrNull { it.second }
            ?.first
}
