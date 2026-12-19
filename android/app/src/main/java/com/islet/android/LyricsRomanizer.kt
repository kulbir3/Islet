package com.islet.android

import android.icu.text.Transliterator

/**
 * Produces a readable Latin-script pronunciation for lyrics written in another script.
 * Uses the transliteration data bundled with Android; no network request or API key is needed.
 */
object LyricsRomanizer {
    private val transliterator: Transliterator by lazy {
        Transliterator.getInstance("Any-Latin; Latin-ASCII")
    }

    fun romanize(text: String): String? {
        if (text.isBlank()) return null
        // Avoid changing lines that are already written in Latin characters.
        val hasNonLatin = text.codePoints().anyMatch { cp ->
            Character.isLetter(cp) && Character.UnicodeScript.of(cp) != Character.UnicodeScript.LATIN
        }
        if (!hasNonLatin) return null

        return runCatching {
            transliterator.transliterate(text)
                .replace(Regex("\\s+"), " ")
                .trim()
                .takeIf { it.isNotBlank() && !it.equals(text.trim(), ignoreCase = true) }
        }.getOrNull()
    }
}
