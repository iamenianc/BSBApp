package com.bsbapp

import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.ui.reader.ScriptureAnnotatedBuilder
import org.junit.Assert.assertEquals
import org.junit.Test

class VerseIdAndFtsQueryTest {

    @Test
    fun verseIdEncodesAndDecodesBbcccvvv() {
        val gen1_1 = VerseId.of(1, 1, 1)
        assertEquals(1_001_001, gen1_1)
        assertEquals(1, VerseId.bookId(gen1_1))
        assertEquals(1, VerseId.chapter(gen1_1))
        assertEquals(1, VerseId.verse(gen1_1))

        val psa119_176 = VerseId.of(19, 119, 176)
        assertEquals(19_119_176, psa119_176)
        assertEquals(19, VerseId.bookId(psa119_176))
        assertEquals(119, VerseId.chapter(psa119_176))
        assertEquals(176, VerseId.verse(psa119_176))

        val rev22_21 = VerseId.of(66, 22, 21)
        assertEquals(66_022_021, rev22_21)
        assertEquals(66, VerseId.bookId(rev22_21))
        assertEquals(22, VerseId.chapter(rev22_21))
        assertEquals(21, VerseId.verse(rev22_21))
    }

    @Test
    fun ftsQueryNormalizesCurlyPunctuationAndSupportsPhrases() {
        assertEquals("\"Paul's\"", BibleRepository.buildFtsQuery("Paul’s"))
        assertEquals("\"don't\"", BibleRepository.buildFtsQuery("don’t"))
        assertEquals("\"in the beginning\"", BibleRepository.buildFtsQuery("“in the beginning”"))
        assertEquals("\"shepherd\"*", BibleRepository.buildFtsQuery("shepherd*"))
        assertEquals("\"good\" \"shepherd\"", BibleRepository.buildFtsQuery("good shepherd"))
    }

    @Test
    fun copyFormatterHandlesAllThreeModes() {
        val withCitation = ScriptureAnnotatedBuilder.formatPassageForShare(
            bookName = "Romans",
            chapterNumber = 8,
            startVerse = 1,
            endVerse = 1,
            selectedText = "Therefore there is now no condemnation for those who are in Christ Jesus.",
            numberedVerses = listOf(1 to "Therefore there is now no condemnation for those who are in Christ Jesus."),
            format = CopyFormat.WITH_CITATION,
        )
        assertEquals(
            "“Therefore there is now no condemnation for those who are in Christ Jesus.”\n— Romans 8:1 (BSB)",
            withCitation,
        )

        val plain = ScriptureAnnotatedBuilder.formatPassageForShare(
            bookName = "Romans",
            chapterNumber = 8,
            startVerse = 1,
            endVerse = 1,
            selectedText = "Therefore there is now no condemnation.",
            numberedVerses = listOf(1 to "Therefore there is now no condemnation."),
            format = CopyFormat.PLAIN_PROSE,
        )
        assertEquals("Therefore there is now no condemnation.", plain)

        val numbered = ScriptureAnnotatedBuilder.formatPassageForShare(
            bookName = "Psalms",
            chapterNumber = 23,
            startVerse = 1,
            endVerse = 2,
            selectedText = "The LORD is my shepherd",
            numberedVerses = listOf(1 to "The LORD is my shepherd;", 2 to "He makes me lie down"),
            format = CopyFormat.WITH_VERSE_NUMBERS,
        )
        assertEquals("[1] The LORD is my shepherd; [2] He makes me lie down\n— Psalms 23:1–2 (BSB)", numbered)
    }
}
