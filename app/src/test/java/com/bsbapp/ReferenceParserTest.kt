package com.bsbapp

import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.repository.ReferenceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ReferenceParserTest {

    private val sampleBooks = listOf(
        book(1, "GEN", "Genesis", "Gen", 50),
        book(19, "PSA", "Psalms", "Ps", 150),
        book(22, "SNG", "Song of Solomon", "Song", 8),
        book(40, "MAT", "Matthew", "Matt", 28),
        book(43, "JHN", "John", "John", 21),
        book(45, "ROM", "Romans", "Rom", 16),
        book(46, "1CO", "1 Corinthians", "1 Cor", 16),
        book(65, "JUD", "Jude", "Jude", 1),
        book(66, "REV", "Revelation", "Rev", 22),
    )

    private fun book(id: Int, code: String, name: String, short: String, chapters: Int) = BookEntity(
        id = id, code = code, name = name, shortName = short,
        toc1 = name, toc2 = name, toc3 = short, mt1 = "", mt2 = name,
        testament = if (id < 40) "OT" else "NT", genre = "Test",
        protestantOrder = id, tanakhOrder = id, tanakhSection = "Test",
        chapterCount = chapters, verseCount = chapters * 20,
    )

    @Test
    fun parsesCompactShorthandReferences() {
        val r1 = ReferenceParser.parse("1co 13 4", sampleBooks)
        assertNotNull(r1)
        assertEquals("1CO", r1!!.book.code)
        assertEquals(13, r1.startChapter)
        assertEquals(4, r1.startVerse)

        val r2 = ReferenceParser.parse("jn 3:16", sampleBooks)
        assertNotNull(r2)
        assertEquals("JHN", r2!!.book.code)
        assertEquals(3, r2.startChapter)
        assertEquals(16, r2.startVerse)

        val r3 = ReferenceParser.parse("ps 23", sampleBooks)
        assertNotNull(r3)
        assertEquals("PSA", r3!!.book.code)
        assertEquals(23, r3.startChapter)
        assertEquals(1, r3.startVerse)
    }

    @Test
    fun parsesRangesAndSingleChapterBooks() {
        val rRange = ReferenceParser.parse("gen 1:1-5", sampleBooks)
        assertNotNull(rRange)
        assertEquals(1, rRange!!.startChapter)
        assertEquals(1, rRange.startVerse)
        assertEquals(5, rRange.endVerse)
        assertEquals("Genesis 1:1–5", rRange.formatDisplay())

        val rJude = ReferenceParser.parse("jude 24", sampleBooks)
        assertNotNull(rJude)
        assertEquals("JUD", rJude!!.book.code)
        assertEquals(1, rJude.startChapter)
        assertEquals(24, rJude.startVerse)

        val rOmitted = ReferenceParser.parse("mt 17:21", sampleBooks)
        assertNotNull(rOmitted)
        assertEquals("MAT", rOmitted!!.book.code)
        assertEquals(17, rOmitted.startChapter)
        assertEquals(21, rOmitted.startVerse)
    }

    @Test
    fun returnsNullForPlainSearchQueries() {
        assertNull(ReferenceParser.parse("in the beginning", sampleBooks))
        assertNull(ReferenceParser.parse("shepherd", sampleBooks))
        assertNull(ReferenceParser.parse("", sampleBooks))
        // Single-char prefix must not hijack search
        assertNull(ReferenceParser.parse("g 1:1", sampleBooks))
    }

    @Test
    fun parsesBookOnlyCrossChapterRangesSeparatorsAndClampsOutOfBoundsChapters() {
        // Book-only jumps to chapter 1 verse 1
        val bookOnly = ReferenceParser.parse("Romans", sampleBooks)
        assertNotNull(bookOnly)
        assertEquals("ROM", bookOnly!!.book.code)
        assertEquals(1, bookOnly.startChapter)
        assertEquals(1, bookOnly.startVerse)

        // Cross-chapter range with en-dash
        val crossCh = ReferenceParser.parse("Gen 1:26–2:3", sampleBooks)
        assertNotNull(crossCh)
        assertEquals("Genesis 1:26–2:3", crossCh!!.formatDisplay())
        assertEquals(1, crossCh.startChapter)
        assertEquals(26, crossCh.startVerse)
        assertEquals(2, crossCh.endChapter)
        assertEquals(3, crossCh.endVerse)

        // Chapter-only range (em-dash)
        val chRange = ReferenceParser.parse("Gen 1—3", sampleBooks)
        assertNotNull(chRange)
        assertEquals(1, chRange!!.startChapter)
        assertEquals(3, chRange.endChapter)
        assertEquals(1, chRange.startVerse)

        // Period abbreviations & dot verse separator
        val dotted = ReferenceParser.parse("1 Cor. 13.4", sampleBooks)
        assertNotNull(dotted)
        assertEquals("1CO", dotted!!.book.code)
        assertEquals(13, dotted.startChapter)
        assertEquals(4, dotted.startVerse)

        // Single-chapter book verse range ("jude 24-25") & explicit chapter:verse ("jude 1:24")
        val judeRange = ReferenceParser.parse("jude 24-25", sampleBooks)
        assertNotNull(judeRange)
        assertEquals("Jude 1:24–25", judeRange!!.formatDisplay())

        val judeExplicit = ReferenceParser.parse("jude 1:24", sampleBooks)
        assertNotNull(judeExplicit)
        assertEquals("Jude 1:24", judeExplicit!!.formatDisplay())

        // Out-of-bounds chapter clamps to book.chapterCount (Genesis = 50), 0 clamps to 1
        val highCh = ReferenceParser.parse("gen 99:1", sampleBooks)
        assertEquals(50, highCh!!.startChapter)
        val zeroCh = ReferenceParser.parse("gen 0:0", sampleBooks)
        assertEquals(1, zeroCh!!.startChapter)
        assertEquals(1, zeroCh.startVerse)

        // Song of Songs alias
        val song = ReferenceParser.parse("Song of Songs 2:1-4", sampleBooks)
        assertNotNull(song)
        assertEquals("SNG", song!!.book.code)
        assertEquals("Song of Solomon 2:1–4", song.formatDisplay())
    }
}
