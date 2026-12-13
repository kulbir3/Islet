package com.islet.android.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The same song must get the same saved lyrics wherever it plays from. */
class LyricsKeyTest {
    @Test fun extrasInTheTitleDoNotChangeTheKey() {
        assertEquals(
            LyricsRepository.keyFor("Radiohead", "Creep"),
            LyricsRepository.keyFor("Radiohead", "Creep (Official Video) [HD]")
        )
    }

    @Test fun featuredArtistsDoNotChangeTheKey() {
        assertEquals(
            LyricsRepository.keyFor("Calvin Harris", "Blame"),
            LyricsRepository.keyFor("Calvin Harris feat. John Newman", "Blame (feat. John Newman)")
        )
    }

    @Test fun caseAndPunctuationDoNotChangeTheKey() {
        assertEquals(LyricsRepository.keyFor("RADIOHEAD", "creep!"), LyricsRepository.keyFor("radiohead", "Creep"))
    }

    @Test fun differentSongsGetDifferentKeys() {
        assertNotEquals(LyricsRepository.keyFor("Radiohead", "Creep"), LyricsRepository.keyFor("Radiohead", "Karma Police"))
        assertNotEquals(LyricsRepository.keyFor("Radiohead", "Creep"), LyricsRepository.keyFor("Stone Temple Pilots", "Creep"))
    }

    @Test fun aLiveVersionIsNotTheStudioVersion() {
        assertNotEquals(LyricsRepository.keyFor("Radiohead", "Creep"), LyricsRepository.keyFor("Radiohead", "Creep (Live)"))
    }

    @Test fun anUnknownArtistStillGivesAKey() {
        assertEquals("|creep", LyricsRepository.keyFor("<unknown>", "Creep"))
        assertEquals("|creep", LyricsRepository.keyFor("", "Creep"))
    }
}
