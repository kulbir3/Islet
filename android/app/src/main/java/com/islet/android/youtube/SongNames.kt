package com.islet.android.youtube

/**
 * Cleans up song names: the tags in a file are often missing or wrong, and YouTube titles carry
 * extras like "(Official Video)". Used to show saved songs properly and to build lyrics searches.
 */
object SongNames {
    data class Parsed(val artist: String, val title: String)

    private val EXTENSION = Regex("\\.[A-Za-z0-9]{2,5}$")

    // "01 - ", "1. ", "03_", "(04) " ... A bare "7 rings" or "21 Guns" must stay as it is.
    private val TRACK_NUMBER = Regex("^\\s*(\\(?\\d{1,3}\\)?\\s*[.\\-_)]+\\s*|0\\d{1,2}\\s+)")

    // A second part like "Remastered 2011" or "Live" is not a song title
    private val QUALIFIER = Regex(
        "^(remaster|live|remix|version|edit|mix|feat|ft\\.?|instrumental|acoustic|demo|bonus|radio|deluxe|mono|stereo|" +
            "\\d{4}|official|lyric|audio|video|karaoke|cover|extended|original|reprise|session|sped|slowed)",
        RegexOption.IGNORE_CASE
    )

    private val EXTRAS = Regex(
        "\\s*[(\\[（【][^)\\]）】]*(official|video|audio|lyric|visuali[sz]er|remaster|hd|4k|mv)[^)\\]）】]*[)\\]）】]",
        RegexOption.IGNORE_CASE
    )

    private val ARTIST_CUT = Regex("\\s+(feat\\.?|ft\\.?|featuring|with|x)\\s+|\\s*[,;&]\\s*", RegexOption.IGNORE_CASE)
    // A bracket cuts the title even without a space before it ("了(插曲)"), and full-width brackets count too
    private val TITLE_CUT = Regex("\\s+(feat\\.?|ft\\.?|featuring)\\s+|\\s*[(\\[（【《]", RegexOption.IGNORE_CASE)

    /** True for a missing artist or one a tag writer left as a placeholder. */
    fun isUnknown(value: String?): Boolean {
        val v = value?.trim()?.lowercase().orEmpty()
        return v.isEmpty() || v == "<unknown>" || v == "unknown" || v == "unknown artist"
    }

    /** "Artist - Title", split at the first " - ". Null when it doesn't look like that. */
    fun splitArtistTitle(text: String): Parsed? {
        val index = text.indexOf(" - ")
        if (index <= 0) return null
        val artist = text.substring(0, index).trim()
        val title = text.substring(index + 3).trim()
        if (artist.isEmpty() || title.isEmpty()) return null
        if (QUALIFIER.containsMatchIn(title)) return null
        return Parsed(artist, title)
    }

    /** A file name such as "03 - Artist - Title.mp3" as an artist and a title. The artist is empty when it can't be told. */
    fun fromFileName(displayName: String): Parsed {
        var name = displayName.replace(EXTENSION, "").trim()
        name = name.replace(TRACK_NUMBER, "").trim()
        if (!name.contains(' ') && name.contains('_')) name = name.replace('_', ' ').trim()
        return splitArtistTitle(name) ?: Parsed("", name)
    }

    /**
     * Picks the best artist and title from what is known: the file's tags first, then the download
     * list, then the file name. A title like "Joji - Sanctuary" with no artist tag is split in two.
     */
    fun resolve(tagTitle: String?, tagArtist: String?, recordTitle: String?, recordArtist: String?, displayName: String): Parsed {
        val fromFile = fromFileName(displayName)
        var title = tagTitle?.takeIf { it.isNotBlank() && it.trim() != "<unknown>" }
            ?: recordTitle?.takeIf { it.isNotBlank() }
            ?: fromFile.title
        var artist = listOf(tagArtist, recordArtist).firstOrNull { !isUnknown(it) }?.trim().orEmpty()
        if (artist.isEmpty()) {
            val split = splitArtistTitle(title)
            if (split != null) {
                artist = split.artist
                title = split.title
            } else if (fromFile.artist.isNotEmpty() && title == fromFile.title) {
                artist = fromFile.artist
            }
        }
        return Parsed(artist, title.ifBlank { fromFile.title })
    }

    /** "Song (Official Video) [HD]" becomes "Song". */
    fun cleanTitle(title: String): String = title.replace(EXTRAS, "").trim()

    /** The first artist of "A feat. B", "A & B" or "A, B". */
    fun simplifyArtist(artist: String): String = artist.split(ARTIST_CUT).first().trim()

    /** The title without "feat." and brackets. */
    fun simplifyTitle(title: String): String = cleanTitle(title).split(TITLE_CUT).first().trim()

    /** The shortest sensible title: no track number, cut at " - " or a bracket. For a last-chance search. */
    fun smartTitle(title: String): String {
        val noNumber = title.replace(TRACK_NUMBER, "").trim()
        val cut = noNumber.split(Regex("\\s+-\\s+|\\s*[(\\[（【《]")).first().trim()
        return if (cut.length >= 2) cut else title.trim()
    }

    /**
     * When a file has no album tag, Android uses the name of its folder as the album. That would put
     * every loose song of a folder into one album, so it is treated as no album at all.
     */
    fun isFolderName(album: String, relativePath: String?): Boolean {
        val folder = relativePath?.trim('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: return false
        return normalize(album) == normalize(folder)
    }

    /** True when every letter is Latin. A name in Hangul, Kana or Han is not, so it can't be compared letter by letter with a Latin spelling. */
    fun isLatin(text: String): Boolean =
        text.all { !Character.isLetter(it) || Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }

    /** Lower case with only letters and digits left, so "Song (Live)!" and "song live" match. */
    fun normalize(text: String): String = buildString {
        for (ch in text.lowercase()) if (Character.isLetterOrDigit(ch)) append(ch)
    }

    /** The words of a text, lower case. */
    fun tokens(text: String): Set<String> =
        text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()
}
