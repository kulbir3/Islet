package com.islet.android

import android.icu.text.Transliterator

/**
 * Produces a readable Latin-script pronunciation for lyrics written in another script.
 *
 * Korean, Hindi, Punjabi, Cyrillic, Chinese (pinyin) and Japanese (read with the kuromoji dictionary,
 * fetched once on an unmetered connection) are done by [MultiLangRomanizer], copied from PixelPlay.
 * Other scripts (Arabic, Thai, Greek and so on) use the transliteration data bundled with Android.
 * No API key is needed.
 */
object LyricsRomanizer {
    private val transliterator: Transliterator by lazy {
        Transliterator.getInstance("Any-Latin; Latin-ASCII")
    }

    /** Scripts [MultiLangRomanizer] reads itself; the Android fallback would only do worse on these. */
    private val HANDLED = setOf(
        Character.UnicodeScript.LATIN, Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED,
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.HANGUL, Character.UnicodeScript.DEVANAGARI, Character.UnicodeScript.GURMUKHI,
        Character.UnicodeScript.CYRILLIC
    )

    /**
     * The pronunciation of a line, or null when it is already in Latin letters or can't be read.
     * [songHasKana] tells that the whole song is Japanese, so a line of only kanji is read as Japanese, not Chinese.
     */
    fun romanize(text: String, songHasKana: Boolean = false): String? {
        val line = text.trim()
        if (line.isBlank()) return null

        val own = runCatching { MultiLangRomanizer.romanizeLine(line, songHasKana) }.getOrNull()
        if (own != null) return own.takeIf { !it.equals(line, ignoreCase = true) }

        // Scripts it doesn't know: let Android try
        val unknownScript = line.codePoints().anyMatch { cp ->
            Character.isLetter(cp) && Character.UnicodeScript.of(cp) !in HANDLED
        }
        if (!unknownScript) return null
        return runCatching {
            transliterator.transliterate(line)
                .replace(Regex("\\s+"), " ")
                .trim()
                .takeIf { it.isNotBlank() && !it.equals(line, ignoreCase = true) }
        }.getOrNull()
    }

    /** True when any of the lines has kana: that makes a line of only kanji Japanese. */
    fun hasKana(lines: Iterable<String>): Boolean =
        lines.any { line -> line.any { it in '\u3040'..'\u309F' || it in '\u30A0'..'\u30FF' } }

    /** The same lines, each with its pronunciation where it has none yet. */
    fun fill(lines: List<LyricLine>): List<LyricLine> {
        val kana = hasKana(lines.map { it.text })
        return lines.map { if (it.romanized == null) it.copy(romanized = romanize(it.text, kana)) else it }
    }
}
