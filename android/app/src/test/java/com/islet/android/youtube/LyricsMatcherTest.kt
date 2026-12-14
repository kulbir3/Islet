package com.islet.android.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMatcherTest {
    private fun song(title: String, artist: String = "Radiohead", seconds: Double = 238.0) =
        LyricsMatcher.Song(title, artist, seconds)

    private fun result(
        title: String,
        artist: String = "Radiohead",
        seconds: Double = 238.0,
        synced: Boolean = true,
        plain: Boolean = true
    ) = LyricsMatcher.Candidate(title, artist, seconds, synced, plain)

    private fun accepts(song: LyricsMatcher.Song, c: LyricsMatcher.Candidate) =
        LyricsMatcher.bestIndex(song, listOf(c)) != null

    @Test fun theSameSongIsAccepted() {
        assertTrue(accepts(song("Creep"), result("Creep")))
    }

    @Test fun extrasInTheTitleDoNotMatter() {
        assertTrue(accepts(song("Creep (Official Video)"), result("Creep")))
        assertTrue(accepts(song("Blame (feat. John Newman)", "Calvin Harris", 212.0), result("Blame", "Calvin Harris", 213.0)))
    }

    @Test fun anotherArtistIsRejected() {
        assertTrue(!accepts(song("Creep"), result("Creep", artist = "Stone Temple Pilots")))
    }

    @Test fun anotherSongIsRejected() {
        assertTrue(!accepts(song("Creep"), result("Karma Police")))
    }

    @Test fun aVeryDifferentLengthIsRejected() {
        assertTrue(!accepts(song("Creep", seconds = 238.0), result("Creep", seconds = 305.0)))
        assertTrue(accepts(song("Creep", seconds = 238.0), result("Creep", seconds = 240.0)))
    }

    @Test fun aLiveVersionAndAStudioVersionDoNotMix() {
        assertTrue(!accepts(song("Creep"), result("Creep (Live)")))
        assertTrue(!accepts(song("Creep (Live)"), result("Creep")))
        assertTrue(accepts(song("Creep (Live)"), result("Creep (Live)")))
    }

    @Test fun instrumentalAndKaraokeAreNotTheSong() {
        assertTrue(!accepts(song("Creep"), result("Creep - Instrumental")))
        assertTrue(!accepts(song("Creep"), result("Creep (Karaoke Version)")))
    }

    @Test fun anUnknownArtistStillMatchesAnExactTitle() {
        assertTrue(accepts(song("Creep", artist = "<unknown>"), result("Creep")))
    }

    @Test fun anUnknownArtistDoesNotMatchAVagueTitle() {
        assertTrue(!accepts(song("Creep Show", artist = "<unknown>"), result("The Creep Show Returns")))
    }

    @Test fun anUnknownLengthIsNotHeldAgainstASong() {
        assertTrue(accepts(song("Creep", seconds = 0.0), result("Creep", seconds = 238.0)))
    }

    @Test fun titlesInOtherScriptsMatch() {
        assertTrue(accepts(song("踊り子", "Vaundy", 233.0), result("踊り子", "Vaundy", 233.0)))
        assertTrue(!accepts(song("踊り子", "Vaundy", 233.0), result("怪獣の花唄", "Vaundy", 233.0)))
    }

    @Test fun aResultWithNoLyricsIsRejected() {
        assertTrue(!accepts(song("Creep"), result("Creep", synced = false, plain = false)))
    }

    @Test fun syncedLyricsAreChosenOverPlainOnes() {
        val list = listOf(result("Creep", synced = false), result("Creep", synced = true))
        assertEquals(1, LyricsMatcher.bestIndex(song("Creep"), list))
    }

    @Test fun theClosestLengthWinsBetweenTwoMatches() {
        val list = listOf(result("Creep", seconds = 243.0), result("Creep", seconds = 238.5))
        assertEquals(1, LyricsMatcher.bestIndex(song("Creep"), list))
    }

    @Test fun noGoodResultMeansNull() {
        assertEquals(null, LyricsMatcher.bestIndex(song("Creep"), listOf(result("Karma Police"), result("Creep", artist = "Someone"))))
        assertEquals(null, LyricsMatcher.bestIndex(song("Creep"), emptyList()))
    }

    @Test fun theVersionTagNamesWhatMakesARecordingDifferent() {
        assertEquals("", LyricsMatcher.versionTag("Creep"))
        assertEquals("live", LyricsMatcher.versionTag("Creep (Live)"))
        assertEquals("acoustic,live", LyricsMatcher.versionTag("Creep - Live Acoustic"))
        assertEquals("", LyricsMatcher.versionTag("Creep (Official Video)"))
    }

    // ----- artists written in another script

    @Test fun anArtistInAnotherScriptIsAcceptedWhenTitleAndLengthAgree() {
        // The phone says "BOL4", the lyrics site knows the band by its Korean name
        assertTrue(accepts(song("썸 탈꺼야", "BOL4", 181.0), result("썸 탈꺼야", "볼빨간사춘기", 182.0)))
        assertTrue(accepts(song("夜に駆ける", "YOASOBI", 258.0), result("夜に駆ける", "ヨアソビ", 259.0)))
    }

    @Test fun anArtistInAnotherScriptStillNeedsTheSameLength() {
        assertTrue(!accepts(song("썸 탈꺼야", "BOL4", 181.0), result("썸 탈꺼야", "볼빨간사춘기", 200.0)))
    }

    @Test fun anArtistInAnotherScriptStillNeedsAnExactTitle() {
        assertTrue(!accepts(song("썸 탈꺼야 remix2", "BOL4", 181.0), result("썸 탈꺼야", "볼빨간사춘기", 181.0)))
    }

    @Test fun twoLatinArtistsThatDifferAreStillTwoArtists() {
        assertTrue(!accepts(song("Creep", "Radiohead", 238.0), result("Creep", "Stone Temple Pilots", 238.0)))
    }

    @Test fun theChineseTitleFromARealPhoneMatches() {
        val s = song("我有喜欢的人了(电视剧《偷偷藏不住》插曲)", "赵露思", 210.0)
        assertTrue(accepts(s, result("我有喜欢的人了", "赵露思", 210.0)))
    }

    // ----- saying why

    @Test fun aRejectionHasAReason() {
        val s = song("Creep")
        assertEquals(null, LyricsMatcher.rejectReason(s, result("Creep")))
        assertTrue(LyricsMatcher.rejectReason(s, result("Karma Police"))!!.contains("title"))
        assertTrue(LyricsMatcher.rejectReason(s, result("Creep", artist = "Someone Else"))!!.contains("artist"))
        assertTrue(LyricsMatcher.rejectReason(s, result("Creep", seconds = 400.0))!!.contains("length"))
        assertTrue(LyricsMatcher.rejectReason(s, result("Creep (Live)"))!!.contains("version"))
        assertTrue(LyricsMatcher.rejectReason(s, result("Creep", synced = false, plain = false))!!.contains("no lyrics"))
    }
}
