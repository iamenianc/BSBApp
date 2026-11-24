package com.bsbapp

import androidx.compose.ui.unit.dp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.ui.reader.BookPaginator
import com.bsbapp.ui.reader.ReaderTypographyMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookPaginatorTest {

    private val defaultSettings = ReaderSettings(showSectionHeadings = true)
    private val defaultMetrics = ReaderTypographyMetrics(
        fontSizeSp = 19f,
        effectiveSp = 19f,
        lineHeightSp = 19f * 1.58f,
        baselineStepDp = (19f * 1.58f).dp,
        isLargePrintMode = false,
        allowJustification = true,
        allowDropCaps = true,
        allowTwoPageSpread = false,
        maxMeasureDp = 520.dp,
    )

    private fun block(
        id: Int,
        chapter: Int,
        style: String,
        text: String,
        startVerse: Int? = 1,
        endVerse: Int? = startVerse,
        isHeading: Int = if (style in setOf("s1", "s2", "s3")) 1 else 0,
    ) = BlockEntity(
        id = id,
        bookId = 19,
        chapterNumber = chapter,
        blockIndex = id,
        style = style,
        text = text,
        startVerse = startVerse,
        endVerse = endVerse,
        continuesFromPrevChapter = 0,
        isHeading = isHeading,
        isParallelRef = 0,
        hasFootnotes = 0,
        hasCrossRefs = 0,
    )

    private fun syntheticBook(blocks: List<BlockEntity>): BookContent = BookContent(
        book = BookEntity(
            id = 19,
            code = "PSA",
            name = "Psalms",
            shortName = "Ps",
            toc1 = "The Book of Psalms",
            toc2 = "Psalms",
            toc3 = "Ps",
            mt1 = "The Book of",
            mt2 = "Psalms",
            testament = "OT",
            genre = "Poetry",
            protestantOrder = 19,
            tanakhOrder = 25,
            tanakhSection = "Ketuvim",
            chapterCount = 150,
            verseCount = 2461,
        ),
        chapters = emptyList(),
        blocks = blocks,
        segmentsByBlock = emptyMap(),
        segmentCountByVerse = emptyMap(),
        spansByBlock = emptyMap(),
        footnotesByBlock = emptyMap(),
        footnotesByVerse = emptyMap(),
        crossRefsByBlock = emptyMap(),
        crossRefsByVerse = emptyMap(),
        headings = blocks.filter { it.isHeading == 1 },
    )

    @Test
    fun paginates2500PsalmBlocksFastAndPreservesAnchor() {
        val blocks = (1..2500).map { i ->
            val ch = ((i - 1) / 17) + 1
            val v = ((i - 1) % 17) + 1
            val style = when (i % 5) {
                0 -> "b"
                1 -> "q1"
                2 -> "q2"
                else -> "p"
            }
            block(
                id = i,
                chapter = ch,
                style = style,
                text = if (style == "b") "" else "The LORD is my shepherd; I shall not want. He makes me lie down in green pastures.",
                startVerse = if (style == "b") null else v,
                endVerse = if (style == "b") null else v,
            )
        }
        val content = syntheticBook(blocks)
        val cal = BookPaginator.defaultCalibratedMetrics(content.book, defaultSettings, defaultMetrics)
        val anchorId = 1234

        val immediate = BookPaginator.buildAnchoredPageImmediate(
            content = content,
            settings = defaultSettings,
            metrics = defaultMetrics,
            calibrated = cal,
            bookNotes = emptyList(),
            expandedNoteIds = emptySet(),
            columnWidthDp = 360f,
            pageHeightDp = 640f,
            narrowPortrait = true,
            anchorBlockId = anchorId,
        )
        assertFalse(immediate.isFullBookComplete)
        assertEquals(1, immediate.pages.size)
        assertEquals(anchorId, immediate.pages[0].slices.first().block.id)

        // Warmup once, then verify full-book pagination speed
        BookPaginator.paginateFullBookSync(
            content = content, settings = defaultSettings, metrics = defaultMetrics, calibrated = cal,
            bookNotes = emptyList(), expandedNoteIds = emptySet(),
            columnWidthDp = 360f, pageHeightDp = 640f, narrowPortrait = true, anchorBlockId = anchorId,
        )

        val t0 = System.nanoTime()
        val full = BookPaginator.paginateFullBookSync(
            content = content, settings = defaultSettings, metrics = defaultMetrics, calibrated = cal,
            bookNotes = emptyList(), expandedNoteIds = emptySet(),
            columnWidthDp = 360f, pageHeightDp = 640f, narrowPortrait = true, anchorBlockId = anchorId,
        )
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0

        assertTrue("Expected < 40 ms for 2500 blocks, took $elapsedMs ms", elapsedMs < 40.0)
        assertTrue(full.isFullBookComplete)
        assertTrue(full.pages.size > 100)
        assertTrue(full.pages[full.anchoredPageIndex].slices.any { it.block.id == anchorId })
    }

    @Test
    fun midParagraphSlicingSplitsLongProseWithWidowOrphanProtection() {
        // Direct widow/orphan split rules
        assertNull("1 fitting line on non-empty page must push to next page (orphan guard)",
            BookPaginator.chooseSafeSplitLines(maxFitLines = 1, totalRemainingLines = 5, allowSingleOnEmptyPage = false))
        assertEquals("Widow guard: 4 of 5 lines must pull 1 line over -> 3 + 2",
            3, BookPaginator.chooseSafeSplitLines(maxFitLines = 4, totalRemainingLines = 5, allowSingleOnEmptyPage = false))
        assertNull("Widow guard: 2 of 3 lines cannot leave 1-line widow -> push whole block",
            BookPaginator.chooseSafeSplitLines(maxFitLines = 2, totalRemainingLines = 3, allowSingleOnEmptyPage = false))

        // Long narrative paragraph (like Ephesians 1 / Esther 8) splits seamlessly across multiple pages
        val longProse = "Blessed be the God and Father of our Lord Jesus Christ, who has blessed us in Christ with every spiritual blessing in the heavenly realms. ".repeat(14)
        val content = syntheticBook(listOf(block(1, 1, "p", longProse, 1, 14)))
        val cal = BookPaginator.defaultCalibratedMetrics(content.book, defaultSettings, defaultMetrics)

        val res = BookPaginator.paginateFullBookSync(
            content = content,
            settings = defaultSettings,
            metrics = defaultMetrics,
            calibrated = cal,
            bookNotes = emptyList(),
            expandedNoteIds = emptySet(),
            columnWidthDp = 340f,
            pageHeightDp = 440f,
            narrowPortrait = true,
            anchorBlockId = 1,
        )
        assertTrue("Long prose paragraph should slice cleanly across >= 2 pages", res.pages.size >= 2)
        assertFalse(res.pages[0].slices.first().isContinuationSlice)
        assertTrue(res.pages[1].slices.first().isContinuationSlice)
        assertEquals(longProse.length, res.pages.last().slices.last().charEnd)
    }

    @Test
    fun expandedMarginNoteAndDynamicHeaderScalingAffectPagination() {
        val blocks = (1..10).map { i ->
            block(
                id = i,
                chapter = 1,
                style = "p",
                text = "Blessed is the man who does not walk in the counsel of the wicked, or set foot on the path of sinners.",
                startVerse = i,
                endVerse = i,
            )
        }
        val content = syntheticBook(blocks)
        val cal = BookPaginator.defaultCalibratedMetrics(content.book, defaultSettings, defaultMetrics)
        val vid = VerseId.of(19, 1, 2)
        val longNote = NoteEntity(
            id = 99L,
            verseId = vid,
            endVerseId = vid,
            startWordIdx = 0,
            endWordIdx = 5,
            prefixQuote = "",
            exactQuote = "Blessed is the man",
            suffixQuote = "",
            body = "This meditation reflects deeply on delighting in the law of the LORD day and night.\n".repeat(12),
            createdAt = 1L,
            updatedAt = 1L,
        )

        val collapsed = BookPaginator.paginateFullBookSync(
            content = content, settings = defaultSettings, metrics = defaultMetrics, calibrated = cal,
            bookNotes = listOf(longNote), expandedNoteIds = emptySet(),
            columnWidthDp = 340f, pageHeightDp = 420f, narrowPortrait = true, anchorBlockId = 1,
        )
        val expanded = BookPaginator.paginateFullBookSync(
            content = content, settings = defaultSettings, metrics = defaultMetrics, calibrated = cal,
            bookNotes = listOf(longNote), expandedNoteIds = setOf(99L),
            columnWidthDp = 340f, pageHeightDp = 420f, narrowPortrait = true, anchorBlockId = 1,
        )
        assertTrue(
            "Expanding a tall margin note must increase page count (${expanded.pages.size} vs ${collapsed.pages.size})",
            expanded.pages.size > collapsed.pages.size,
        )

        // Dynamic BookTitleHeader height scales with fontSizeSp (not hardcoded 118f)
        val smallH = BookPaginator.estimateBookHeaderHeightDp(content.book, ReaderSettings(fontSizeSp = 14f))
        val largeH = BookPaginator.estimateBookHeaderHeightDp(content.book, ReaderSettings(fontSizeSp = 26f))
        assertTrue("Header height should scale dynamically ($largeH > $smallH)", largeH > smallH * 1.4f)
    }
}
