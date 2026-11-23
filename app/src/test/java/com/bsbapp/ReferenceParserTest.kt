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
    }
}
