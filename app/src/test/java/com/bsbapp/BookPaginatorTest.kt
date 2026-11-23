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
    fun paginates2500PsalmBlocksInUnder25msAndPreservesAnchor() {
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
        val anchorId = 1234

        val immediate = BookPaginator.buildAnchoredPageImmediate(
            content = content,
            settings = defaultSettings,
            metrics = defaultMetrics,
            bookNotes = emptyList(),
            expandedNoteIds = emptySet(),
            columnWidthDp = 360f,
            pageHeightDp = 640f,
            narrowPortrait = true,
            anchorBlockId = anchorId,
        )
        assertFalse(immediate.isFullBookComplete)
        assertEquals(1, immediate.pages.size)
        assertEquals(anchorId, immediate.pages[0].blocks.first().id)

        // Warmup JIT once, then time full-book pagination
        BookPaginator.paginateFullBookSync(
            content = content,
            settings = defaultSettings,
            metrics = defaultMetrics,
            bookNotes = emptyList(),
            expandedNoteIds = emptySet(),
            columnWidthDp = 360f,
            pageHeightDp = 640f,
            narrowPortrait = true,
            anchorBlockId = anchorId,
        )

        val t0 = System.nanoTime()
        val full = BookPaginator.paginateFullBookSync(
            content = content,
            settings = defaultSettings,
            metrics = defaultMetrics,
            bookNotes = emptyList(),
            expandedNoteIds = emptySet(),
            columnWidthDp = 360f,
            pageHeightDp = 640f,
            narrowPortrait = true,
            anchorBlockId = anchorId,
        )
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0

        assertTrue("Expected < 25 ms for 2500 blocks, took $elapsedMs ms", elapsedMs < 25.0)
        assertTrue(full.isFullBookComplete)
        assertTrue(full.pages.size > 100)
        assertTrue(full.pages[full.anchoredPageIndex].blocks.any { it.id == anchorId })
    }

    @Test
    fun expandedMarginNoteIncreasesPageBudgetAndReflows() {
        val blocks = (1..12).map { i ->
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
            content = content,
            settings = defaultSettings,
            metrics = defaultMetrics,
            bookNotes = listOf(longNote),
            expandedNoteIds = emptySet(),
            columnWidthDp = 340f,
            pageHeightDp = 420f,
            narrowPortrait = true,
            anchorBlockId = 1,
        )
        val expanded = BookPaginator.paginateFullBookSync(
            content = content,
            settings = defaultSettings,
            metrics = defaultMetrics,
            bookNotes = listOf(longNote),
            expandedNoteIds = setOf(99L),
            columnWidthDp = 340f,
            pageHeightDp = 420f,
            narrowPortrait = true,
            anchorBlockId = 1,
        )
        assertTrue(
            "Expanding a tall margin note must increase page count (${expanded.pages.size} vs ${collapsed.pages.size})",
            expanded.pages.size > collapsed.pages.size,
        )
    }

    @Test
    fun explicitNewlinesAndOrphanHeadingProtectionAreRespected() {
        val singleLineBlock = block(
            id = 1, chapter = 1, style = "p",
            text = "Line one Line two Line three Line four",
        )
        val multiLineBlock = singleLineBlock.copy(id = 2, text = "Line one\nLine two\nLine three\nLine four")

        val hSingle = BookPaginator.estimateBlockHeightDp(
            block = singleLineBlock, prevBlock = null, settings = defaultSettings, metrics = defaultMetrics,
            notesByChapter = emptyMap(), expandedNoteIds = emptySet(), columnWidthDp = 360f,
            narrowPortrait = false, isFirstOfChapter = true,
        )
        val hMulti = BookPaginator.estimateBlockHeightDp(
            block = multiLineBlock, prevBlock = null, settings = defaultSettings, metrics = defaultMetrics,
            notesByChapter = emptyMap(), expandedNoteIds = emptySet(), columnWidthDp = 360f,
            narrowPortrait = false, isFirstOfChapter = true,
        )
        assertTrue("Explicit newlines must increase estimated height ($hMulti > $hSingle)", hMulti > hSingle * 1.8f)

        // Orphan heading protection: heading near page bottom moves onto page 2 with its paragraph
        val blocks = listOf(
            block(1, 1, "p", "Word ".repeat(48), startVerse = 1, endVerse = 1),
            block(2, 2, "s1", "The Reign of the LORD’s Anointed", startVerse = 1, endVerse = null),
            block(3, 2, "p", "Why do the nations rage and the peoples plot in vain?", startVerse = 1, endVerse = 1),
        )
        val res = BookPaginator.paginateFullBookSync(
            content = syntheticBook(blocks),
            settings = defaultSettings,
            metrics = defaultMetrics,
            bookNotes = emptyList(),
            expandedNoteIds = emptySet(),
            columnWidthDp = 360f,
            pageHeightDp = 420f,
            narrowPortrait = true,
            anchorBlockId = 1,
        )
        assertTrue(res.pages.size >= 2)
        assertFalse("Heading should not be orphaned alone as the last block on page 0", res.pages[0].blocks.last().style == "s1")
        assertEquals("s1", res.pages[1].blocks.first().style)
    }
}
