package com.islet.android.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongNamesTest {
    // ----- file names

    @Test fun fileNameWithArtistAndTitle() {
        assertEquals(SongNames.Parsed("Radiohead", "Creep"), SongNames.fromFileName("Radiohead - Creep.mp3"))
    }

    @Test fun trackNumbersAreRemoved() {
        assertEquals(SongNames.Parsed("", "Creep"), SongNames.fromFileName("01 Creep.m4a"))
        assertEquals(SongNames.Parsed("", "Creep"), SongNames.fromFileName("01. Creep.flac"))
        assertEquals(SongNames.Parsed("Radiohead", "Creep"), SongNames.fromFileName("03 - Radiohead - Creep.mp3"))
        assertEquals(SongNames.Parsed("", "Creep"), SongNames.fromFileName("(04) Creep.mp3"))
    }

    @Test fun titlesThatStartWithANumberAreLeftAlone() {
        assertEquals("7 rings", SongNames.fromFileName("7 rings.mp3").title)
        assertEquals("21 Guns", SongNames.fromFileName("21 Guns.mp3").title)
        assertEquals("1999", SongNames.fromFileName("1999.mp3").title)
    }

    @Test fun underscoresBecomeSpaces() {
        assertEquals(SongNames.Parsed("Radiohead", "Creep"), SongNames.fromFileName("Radiohead_-_Creep.mp3"))
        assertEquals("Creep Live", SongNames.fromFileName("Creep_Live.mp3").title)
    }

    @Test fun aQualifierIsNotATitle() {
        assertEquals(null, SongNames.splitArtistTitle("Creep - Remastered 2011"))
        assertEquals(null, SongNames.splitArtistTitle("Creep - Live"))
        assertEquals(SongNames.Parsed("Joji", "Sanctuary"), SongNames.splitArtistTitle("Joji - Sanctuary"))
        assertEquals(null, SongNames.splitArtistTitle("No separator here"))
        assertEquals(null, SongNames.splitArtistTitle(" - Title only"))
    }

    // ----- picking the artist and the title

    @Test fun tagsWinWhenTheyAreThere() {
        val r = SongNames.resolve("Alive", "Empire Of The Sun", null, null, "alive.mp3")
        assertEquals(SongNames.Parsed("Empire Of The Sun", "Alive"), r)
    }

    @Test fun aTitleWithTheArtistInItIsSplitWhenThereIsNoArtistTag() {
        val r = SongNames.resolve("Vaundy - 踊り子 - odoriko", "<unknown>", null, null, "x.mp3")
        assertEquals(SongNames.Parsed("Vaundy", "踊り子 - odoriko"), r)
    }

    @Test fun aRemasterTitleIsNotSplit() {
        val r = SongNames.resolve("Creep - Remastered 2009", null, null, null, "x.mp3")
        assertEquals("Creep - Remastered 2009", r.title)
        assertEquals("", r.artist)
    }

    @Test fun theDownloadListFillsGaps() {
        val r = SongNames.resolve(null, "<unknown>", "Sanctuary", "Joji", "file.m4a")
        assertEquals(SongNames.Parsed("Joji", "Sanctuary"), r)
    }

    @Test fun theFileNameIsTheLastResort() {
        val r = SongNames.resolve(null, null, null, null, "04 - Joji - Sanctuary.mp3")
        assertEquals(SongNames.Parsed("Joji", "Sanctuary"), r)
    }

    @Test fun unknownArtistsAreRecognised() {
        listOf(null, "", "  ", "<unknown>", "Unknown", "unknown artist").forEach { assertTrue(SongNames.isUnknown(it)) }
        assertFalse(SongNames.isUnknown("Joji"))
    }

    // ----- search terms

    @Test fun extrasAreRemovedFromTitles() {
        assertEquals("Song", SongNames.cleanTitle("Song (Official Video) [HD]"))
        assertEquals("Song (Live)", SongNames.cleanTitle("Song (Live)")) // live is a different recording
        assertEquals("Blame", SongNames.simplifyTitle("Blame (feat. John Newman)"))
        assertEquals("Blame", SongNames.simplifyTitle("Blame feat. John Newman"))
    }

    @Test fun onlyTheFirstArtistIsUsed() {
        assertEquals("Calvin Harris", SongNames.simplifyArtist("Calvin Harris feat. John Newman"))
        assertEquals("Calvin Harris", SongNames.simplifyArtist("Calvin Harris & John Newman"))
        assertEquals("Calvin Harris", SongNames.simplifyArtist("Calvin Harris, John Newman"))
        assertEquals("Joji", SongNames.simplifyArtist("Joji"))
    }

    @Test fun theSmartTitleIsTheShortestSensibleOne() {
        assertEquals("Creep", SongNames.smartTitle("03 - Creep (Live at Glastonbury)"))
        assertEquals("Creep", SongNames.smartTitle("Creep - Remastered"))
        assertEquals("A", SongNames.smartTitle("A"))
    }

    // ----- album names that are really folder names

    @Test fun anAlbumThatIsJustTheFolderNameIsNotAnAlbum() {
        assertTrue(SongNames.isFolderName("Music", "Music/"))
        assertTrue(SongNames.isFolderName("Download", "Download/"))
        assertTrue(SongNames.isFolderName("Islet", "Music/Islet/"))
        assertTrue(SongNames.isFolderName("my songs", "Music/My Songs/"))
    }

    @Test fun aRealAlbumIsKept() {
        assertFalse(SongNames.isFolderName("OK Computer", "Music/Radiohead/"))
        assertFalse(SongNames.isFolderName("Music", null))
        assertFalse(SongNames.isFolderName("Music", ""))
    }

    // ----- Chinese, Japanese and Korean titles

    @Test fun aBracketCutsTheTitleEvenWithNoSpaceBeforeIt() {
        assertEquals("我有喜欢的人了", SongNames.simplifyTitle("我有喜欢的人了(电视剧《偷偷藏不住》插曲)"))
        assertEquals("我有喜欢的人了", SongNames.smartTitle("我有喜欢的人了(电视剧《偷偷藏不住》插曲)"))
    }

    @Test fun fullWidthBracketsCountToo() {
        assertEquals("夜に駆ける", SongNames.simplifyTitle("夜に駆ける（Official Video）"))
        assertEquals("夜に駆ける", SongNames.smartTitle("夜に駆ける【TV size】"))
        assertEquals("Song", SongNames.cleanTitle("Song（Official Video）"))
    }

    @Test fun theArtistOfAChineseYoutubeTitleIsSplitOff() {
        val r = SongNames.resolve("赵露思 - 我有喜欢的人了(电视剧《偷偷藏不住》插曲)", "<unknown>", null, null, "x.m4a")
        assertEquals("赵露思", r.artist)
        assertEquals("我有喜欢的人了(电视剧《偷偷藏不住》插曲)", r.title)
    }

    @Test fun latinAndOtherScriptsAreToldApart() {
        assertTrue(SongNames.isLatin("BOL4"))
        assertTrue(SongNames.isLatin("Beyoncé"))
        assertTrue(SongNames.isLatin("TOMIOKA AI 2"))
        assertFalse(SongNames.isLatin("볼빨간사춘기"))
        assertFalse(SongNames.isLatin("富岡愛"))
        assertFalse(SongNames.isLatin("Vaundy ヴァンディ"))
    }
}
