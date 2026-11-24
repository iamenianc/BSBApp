package com.bsbapp

import androidx.compose.ui.unit.dp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.bible.VerseSegmentEntity
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.ui.reader.BookPaginator
import com.bsbapp.ui.reader.FallbackPageMeasurer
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
        allowDropNumerals = true,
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

    private fun syntheticBook(
        blocks: List<BlockEntity>,
        segmentsByBlock: Map<Int, List<VerseSegmentEntity>> = emptyMap(),
    ): BookContent = BookContent(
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
            genre = "Poetry & Wisdom",
            protestantOrder = 19,
            tanakhOrder = 25,
            tanakhSection = "Ketuvim",
            chapterCount = 150,
            verseCount = 2461,
        ),
        chapters = emptyList(),
        blocks = blocks,
        segmentsByBlock = segmentsByBlock,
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

    @Test
    fun sliceAwareVerseRangesAndCrossPagePrecedingBlockAreExact() {
        // Multi-verse paragraph (verses 1..9) that slices across 2 pages
        val verseText = "Grace and peace be multiplied to you through the knowledge of God and of Jesus our Lord. "
        val fullText = verseText.repeat(9)
        val segs = (1..9).map { v ->
            val s = (v - 1) * verseText.length
            VerseSegmentEntity(
                id = v,
                blockId = 1,
                bookId = 61,
                chapterNumber = 1,
                verseNumber = v,
                segmentIndex = 0,
                startChar = s,
                endChar = s + verseText.length,
            )
        }
        val blocks = listOf(
            block(id = 1, chapter = 1, style = "p", text = fullText, startVerse = 1, endVerse = 9),
            block(id = 2, chapter = 1, style = "s1", text = "Confirming Your Calling", startVerse = 10, endVerse = 10, isHeading = 1),
            block(id = 3, chapter = 1, style = "p", text = "Therefore, brothers, be all the more eager to make your calling and election sure.", startVerse = 10, endVerse = 10),
        )
        val content = syntheticBook(blocks, segmentsByBlock = mapOf(1 to segs))
        val cal = BookPaginator.defaultCalibratedMetrics(content.book, defaultSettings, defaultMetrics)
        val res = BookPaginator.paginateFullBookSync(
            content = content,
            settings = defaultSettings,
            metrics = defaultMetrics,
            calibrated = cal,
            bookNotes = emptyList(),
            expandedNoteIds = emptySet(),
            columnWidthDp = 320f,
            pageHeightDp = 420f,
            narrowPortrait = true,
            anchorBlockId = 1,
            anchorCharOffset = verseText.length * 6,
            measurer = FallbackPageMeasurer(cal),
        )
        assertTrue("Expected >= 2 pages", res.pages.size >= 2)
        // Page 1 must NOT falsely claim 1:1-9 if sliced mid-paragraph
        val p0 = res.pages[0]
        val p1 = res.pages[1]
        assertEquals(1, p0.startVerse)
        assertTrue("Page 1 endVerse (${p0.endVerse}) should be < 9", p0.endVerse < 9)
        assertTrue("Page 2 startVerse (${p1.startVerse}) should continue near Page 1 endVerse (${p0.endVerse})", p1.startVerse >= p0.endVerse)
        // Anchoring to charOffset inside verse 7 lands on page 2, not page 1
        assertTrue("Expected anchoredPageIndex >= 1 for charOffset in verse 7", res.anchoredPageIndex >= 1)
        // Cross-page precedingBlock preserves the s1 heading before block 3
        val blk3Slice = res.pages.flatMap { it.slices }.first { it.block.id == 3 }
        assertEquals("s1", blk3Slice.precedingBlock?.style)

        // findAnchoredPageIndex resolves exact slice page when re-anchoring after background refinement
        assertEquals(0, BookPaginator.findAnchoredPageIndex(res.pages, anchorBlockId = 1, anchorCharOffset = 0))
        assertEquals(res.anchoredPageIndex, BookPaginator.findAnchoredPageIndex(res.pages, anchorBlockId = 1, anchorCharOffset = verseText.length * 6))
        assertEquals(res.pages.lastIndex, BookPaginator.findAnchoredPageIndex(res.pages, anchorBlockId = 3, anchorCharOffset = 0))
    }

    @Test
    fun psalmsPaginationIgnoresDropNumeralStyleAndReservesSmallCapsHeadingHeight() {
        val multiChapterBlocks = (1..24).map { ch ->
            block(
                id = ch,
                chapter = ch,
                style = "q1",
                text = "Sing to the LORD a new song; sing to the LORD, all the earth.",
                startVerse = 1,
                endVerse = 1,
            )
        }
        val psaContent = syntheticBook(multiChapterBlocks)
        val marginSettings = ReaderSettings(showSectionHeadings = false, chapterNumeralStyle = ChapterNumeralStyle.MARGIN)
        val dropSettings = ReaderSettings(showSectionHeadings = false, chapterNumeralStyle = ChapterNumeralStyle.DROP)
        val cal = BookPaginator.defaultCalibratedMetrics(psaContent.book, marginSettings, defaultMetrics)

        val psaMargin = BookPaginator.paginateFullBookSync(
            content = psaContent, settings = marginSettings, metrics = defaultMetrics, calibrated = cal,
            bookNotes = emptyList(), expandedNoteIds = emptySet(),
            columnWidthDp = 340f, pageHeightDp = 440f, narrowPortrait = true, anchorBlockId = 1,
        )
        val psaDrop = BookPaginator.paginateFullBookSync(
            content = psaContent, settings = dropSettings, metrics = defaultMetrics, calibrated = cal,
            bookNotes = emptyList(), expandedNoteIds = emptySet(),
            columnWidthDp = 340f, pageHeightDp = 440f, narrowPortrait = true, anchorBlockId = 1,
        )

        // Psalms never use drop numerals, so MARGIN vs DROP chapter numeral setting produces identical pagination
        assertEquals(psaMargin.pages.size, psaDrop.pages.size)

        // Small-caps PSALM X headings reserve vertical space per Psalm chapter (more pages than a single chapter)
        val singleChapterBlocks = multiChapterBlocks.map { it.copy(chapterNumber = 1) }
        val singleChPsa = syntheticBook(singleChapterBlocks)
        val singleRes = BookPaginator.paginateFullBookSync(
            content = singleChPsa, settings = marginSettings, metrics = defaultMetrics, calibrated = cal,
            bookNotes = emptyList(), expandedNoteIds = emptySet(),
            columnWidthDp = 340f, pageHeightDp = 440f, narrowPortrait = true, anchorBlockId = 1,
        )
        assertTrue(
            "Expected 24 Psalms with PSALM X headings (${psaMargin.pages.size} pages) to require more pages than 1 chapter (${singleRes.pages.size} pages)",
            psaMargin.pages.size > singleRes.pages.size,
        )
    }

    @Test
    fun paginatorHandlesEmptyBooksHiddenHeadingAnchorsLeadingStanzaBreaksAndRangeFormatting() {
        // 1. Empty / all-filtered book returns complete empty result
        val onlyParallelRef = syntheticBook(listOf(block(1, 1, "r", "(Parallel)").copy(isParallelRef = 1)))
        val cal = BookPaginator.defaultCalibratedMetrics(onlyParallelRef.book, defaultSettings, defaultMetrics)
        val emptyRes = BookPaginator.paginateFullBookSync(
            onlyParallelRef, defaultSettings, defaultMetrics, cal, emptyList(), emptySet(), 340f, 440f, true, 1
        )
        assertTrue(emptyRes.pages.isEmpty())
        assertTrue(emptyRes.isFullBookComplete)
        assertEquals(0, BookPaginator.findAnchoredPageIndex(emptyList(), 1))

        // 2. Hidden heading anchorBlockId snaps to next visible block in same chapter (not book start)
        val noHeadingSettings = ReaderSettings(showSectionHeadings = false)
        val ch1Block = block(10, 1, "p", "Chapter 1 text.", startVerse = 1, endVerse = 1)
        val ch2Heading = block(20, 2, "s1", "Chapter 2 Heading", startVerse = 1, endVerse = 1, isHeading = 1)
        val ch2Block = block(21, 2, "p", "Chapter 2 content.", startVerse = 1, endVerse = 1)
        val hiddenHeadingBook = syntheticBook(listOf(ch1Block, ch2Heading, ch2Block))
        val snapped = BookPaginator.buildAnchoredPageImmediate(
            hiddenHeadingBook, noHeadingSettings, defaultMetrics, cal, emptyList(), emptySet(),
            columnWidthDp = 340f, pageHeightDp = 440f, narrowPortrait = true, anchorBlockId = 20,
        )
        assertEquals(21, snapped.pages.single().slices.first().block.id)

        // 3. Leading stanza break "b" at start of book/page is skipped (never creates wasted top blank)
        val leadingBreakBook = syntheticBook(
            listOf(
                block(1, 1, "b", "", startVerse = null, endVerse = null),
                block(2, 1, "q1", "Blessed is the man.", startVerse = 1, endVerse = 1),
            )
        )
        val breakRes = BookPaginator.paginateFullBookSync(
            leadingBreakBook, defaultSettings, defaultMetrics, cal, emptyList(), emptySet(), 340f, 440f, true, 2
        )
        assertEquals(listOf(2), breakRes.pages.single().blocks.map { it.id })

        // 4. BookPage.formatVerseRange formats single verse, same-chapter range, and cross-chapter range
        val pSingle = breakRes.pages.single()
        assertEquals("1:1", pSingle.formatVerseRange())
        assertEquals("1:1–5", pSingle.copy(endVerse = 5).formatVerseRange())
        assertEquals("1:18–2:3", pSingle.copy(startVerse = 18, endChapter = 2, endVerse = 3).formatVerseRange())

        // 5. computeWrappedLineEnds handles explicit newlines and unbroken long tokens
        val nlEnds = BookPaginator.computeWrappedLineEnds("Alpha\nBeta", 0, 10, charsPerLine = 40f)
        assertEquals(2, nlEnds.size)
        assertEquals("Alpha", "Alpha\nBeta".substring(0, nlEnds[0]))

        val longWord = "Supercalifragilisticexpialidocious"
        val forcedBreak = BookPaginator.computeWrappedLineEnds(longWord, 0, longWord.length, charsPerLine = 12f)
        assertTrue(forcedBreak.size >= 2)
        assertEquals(longWord.length, forcedBreak.last())

        // 6. chooseSafeSplitLines allows 1 line on empty page when >= 3 lines remain
        assertEquals(1, BookPaginator.chooseSafeSplitLines(maxFitLines = 1, totalRemainingLines = 3, allowSingleOnEmptyPage = true))
        assertEquals(5, BookPaginator.chooseSafeSplitLines(maxFitLines = 6, totalRemainingLines = 5, allowSingleOnEmptyPage = false))
    }
}
