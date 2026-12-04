package com.bsbapp

import com.bsbapp.data.bible.BookEntity
import com.bsbapp.ui.reader.BibleScrubberModel
import com.bsbapp.ui.reader.BibleScrubberScope
import com.bsbapp.ui.reader.SCRUB_COMMIT_DEBOUNCE_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BibleChapterScrubberTest {

    private fun book(
        id: Int,
        code: String,
        name: String,
        testament: String,
        chapters: Int,
    ) = BookEntity(
        id = id,
        code = code,
        name = name,
        shortName = name,
        toc1 = name,
        toc2 = name,
        toc3 = code,
        mt1 = name,
        mt2 = "",
        testament = testament,
        genre = "",
        protestantOrder = id,
        tanakhOrder = id,
        tanakhSection = if (testament == "NT") "New Testament" else "Torah",
        chapterCount = chapters,
        verseCount = chapters * 20,
    )

    private fun fullCanonScaleBooks(): List<BookEntity> = listOf(
        // OT totaling 929 chapters
        book(1, "GEN", "Genesis", "OT", 50),
        book(19, "PSA", "Psalms", "OT", 150),
        book(23, "ISA", "Isaiah", "OT", 725),
        book(39, "MAL", "Malachi", "OT", 4),
        // NT totaling 260 chapters
        book(40, "MAT", "Matthew", "NT", 28),
        book(45, "ROM", "Romans", "NT", 16),
        book(57, "PHM", "Philemon", "NT", 1),
        book(66, "REV", "Revelation", "NT", 215),
    )

    @Test
    fun scopeToggleOnlyOffersCurrentTestamentAndAll() {
        // When currently in OT: ALL <-> OT (NT is not offered)
        assertEquals(BibleScrubberScope.OT, BibleScrubberScope.ALL.next(BibleScrubberScope.OT))
        assertEquals(BibleScrubberScope.ALL, BibleScrubberScope.OT.next(BibleScrubberScope.OT))

        // When currently in NT: ALL <-> NT (OT is not offered)
        assertEquals(BibleScrubberScope.NT, BibleScrubberScope.ALL.next(BibleScrubberScope.NT))
        assertEquals(BibleScrubberScope.ALL, BibleScrubberScope.NT.next(BibleScrubberScope.NT))

        assertEquals(500L, SCRUB_COMMIT_DEBOUNCE_MS)
    }

    @Test
    fun activeRangesMatchAllOtAndNtBoundaries() {
        val model = BibleScrubberModel(fullCanonScaleBooks())

        assertEquals(1189, model.totalChapters)
        assertEquals(1, model.otStartChapter)
        assertEquals(929, model.otEndChapter)
        assertEquals(930, model.ntStartChapter)
        assertEquals(1189, model.ntEndChapter)
        assertTrue(model.canToggleTestamentScope)

        assertEquals(1..1189, model.activeRange(BibleScrubberScope.ALL))
        assertEquals(1..929, model.activeRange(BibleScrubberScope.OT))
        assertEquals(930..1189, model.activeRange(BibleScrubberScope.NT))

        assertTrue(model.isInScope(929, BibleScrubberScope.OT))
        assertFalse(model.isInScope(930, BibleScrubberScope.OT))
        assertFalse(model.isInScope(929, BibleScrubberScope.NT))
        assertTrue(model.isInScope(930, BibleScrubberScope.NT))
    }

    @Test
    fun otAndNtScopesMapFullZeroToOneTrackAcrossSelectedTestamentOnly() {
        val model = BibleScrubberModel(fullCanonScaleBooks())

        // OT scope: Genesis 1 = 0.0, Malachi 4 = 1.0
        assertEquals(0f, model.chapterToFraction(1, BibleScrubberScope.OT), 0.0001f)
        assertEquals(1f, model.chapterToFraction(929, BibleScrubberScope.OT), 0.0001f)
        assertEquals(1, model.fractionToChapter(0f, BibleScrubberScope.OT))
        assertEquals(929, model.fractionToChapter(1f, BibleScrubberScope.OT))

        // NT scope: Matthew 1 = 0.0, Revelation final chapter = 1.0
        assertEquals(0f, model.chapterToFraction(930, BibleScrubberScope.NT), 0.0001f)
        assertEquals(1f, model.chapterToFraction(1189, BibleScrubberScope.NT), 0.0001f)
        val ntStart = model.resolveGlobalChapter(model.fractionToChapter(0f, BibleScrubberScope.NT))
        assertEquals("Matthew", ntStart?.first?.name)
        assertEquals(1, ntStart?.second)

        val ntEnd = model.resolveGlobalChapter(model.fractionToChapter(1f, BibleScrubberScope.NT))
        assertEquals("Revelation", ntEnd?.first?.name)
        assertEquals(215, ntEnd?.second)
    }

    @Test
    fun calloutFormattingUsesShortChAndOmitsTestamentPrefix() {
        val books = fullCanonScaleBooks()
        val model = BibleScrubberModel(books)
        val genesis = books.first { it.code == "GEN" }
        val matthew = books.first { it.code == "MAT" }
        val philemon = books.first { it.code == "PHM" }

        assertEquals("Genesis · Ch. 12", model.formatCalloutLabel(genesis, 12))
        assertEquals("Matthew · Ch. 5", model.formatCalloutLabel(matthew, 5))
        assertEquals("Philemon", model.formatCalloutLabel(philemon, 1))
    }

    @Test
    fun singleTestamentCanonsDisableScopeToggleGracefully() {
        val otOnly = BibleScrubberModel(listOf(book(1, "GEN", "Genesis", "OT", 50)))
        assertNull(otOnly.ntStartChapter)
        assertFalse(otOnly.canToggleTestamentScope)
        assertEquals(1..50, otOnly.activeRange(BibleScrubberScope.NT))

        val ntOnly = BibleScrubberModel(listOf(book(40, "MAT", "Matthew", "NT", 28)))
        assertNull(ntOnly.otStartChapter)
        assertFalse(ntOnly.canToggleTestamentScope)
        assertEquals(1..28, ntOnly.activeRange(BibleScrubberScope.OT))
    }
}
