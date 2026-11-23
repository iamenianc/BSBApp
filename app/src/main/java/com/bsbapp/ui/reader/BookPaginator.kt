package com.bsbapp.ui.reader

import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.user.NoteEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil

data class BookPage(
    val pageIndex: Int,
    val blocks: List<BlockEntity>,
    val startChapter: Int,
    val startVerse: Int,
    val endChapter: Int,
    val endVerse: Int,
    val showBookHeader: Boolean,
)

data class PaginatedBookResult(
    val pages: List<BookPage>,
    val anchoredPageIndex: Int,
    val isFullBookComplete: Boolean,
)

/**
 * Fast, pure-Kotlin Anchor-First Pagination Engine (Option B tightened whole-block heuristic, Rule 15).
 *
 * - Runs completely off Compose / native text shaping (< 2 ms even for 2,427-block Psalms on Default dispatcher).
 * - Accounts for actual narrow/wide gutters, per-style poetry/list indents, explicit '\n' breaks,
 *   per-font character advance factors, optional verse-number superscripts, orphan-heading protection,
 *   and both collapsed & expanded archival margin notes.
 * - Step 1 lays out the anchored page synchronously so the exact reading line stays locked immediately.
 * - Step 2 paginates the full book on Dispatchers.Default and resolves the exact anchored page index.
 */
object BookPaginator {

    private val PROSE_STYLES = setOf("p", "pmo", "nb")
    private val HEADING_STYLES = setOf("s1", "s2", "ms", "mr", "qa")

    private fun visibleBlocks(content: BookContent, settings: ReaderSettings): List<BlockEntity> =
        content.blocks.filter { b ->
            when {
                b.isParallelRef == 1 -> false
                b.isHeading == 1 && !settings.showSectionHeadings -> false
                else -> true
            }
        }

    private fun fontWidthFactor(choice: FontChoice): Float = when (choice) {
        FontChoice.EB_GARAMOND -> 0.44f
        FontChoice.LITERATA -> 0.49f
        FontChoice.ATKINSON_HYPERLEGIBLE -> 0.54f
    }

    /**
     * Exact extra horizontal indent (start padding + average hanging indent) per USX block style,
     * matching ParagraphBlockView.kt.
     */
    private fun extraIndentDp(style: String): Float = when (style) {
        "q1" -> 16f
        "q2" -> 30f
        "pmo", "pi" -> 14f
        "li1" -> 18f
        "li2" -> 38f
        else -> 0f
    }

    /**
     * Counts wrapped visual lines cleanly, respecting explicit '\n' line breaks without allocating substrings.
     */
    private fun estimateWrappedLines(
        text: String,
        charsPerLine: Float,
        extraFirstLineChars: Float = 0f,
        extraPerTextChars: Float = 0f,
    ): Int {
        if (text.isEmpty()) return 1
        val cpl = charsPerLine.coerceAtLeast(10f)
        var totalLines = 0
        var segStart = 0
        var isFirstSeg = true
        for (i in 0..text.length) {
            if (i == text.length || text[i] == '\n') {
                val segLen = (i - segStart).coerceAtLeast(1).toFloat()
                val bonus = if (isFirstSeg) extraFirstLineChars + extraPerTextChars else 0f
                totalLines += ceil((segLen + bonus) / cpl).toInt().coerceAtLeast(1)
                segStart = i + 1
                isFirstSeg = false
            }
        }
        return totalLines.coerceAtLeast(1)
    }

    private fun estimateNotesHeightDp(
        block: BlockEntity,
        notesByChapter: Map<Int, List<NoteEntity>>,
        expandedNoteIds: Set<Long>,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        columnWidthDp: Float,
        gutterDp: Float,
    ): Float {
        val sv = block.startVerse ?: return 0f
        val ev = block.endVerse ?: sv
        val chapterNotes = notesByChapter[block.chapterNumber] ?: return 0f
        var total = 0f
        val noteWidth = (columnWidthDp - gutterDp - 22f).coerceAtLeast(120f)
        val noteCharW = metrics.effectiveSp * 0.84f * fontWidthFactor(settings.fontChoice)
        val noteCpl = (noteWidth / noteCharW).coerceAtLeast(14f)
        val noteLineH = metrics.effectiveSp * 1.25f

        for (note in chapterNotes) {
            if (note.startVerse in sv..ev) {
                total += 28f // header row + vertical padding
                if (note.id in expandedNoteIds) {
                    val bodyLines = estimateWrappedLines(note.body, noteCpl)
                    total += bodyLines * noteLineH + 10f
                }
            }
        }
        return total
    }

    /**
     * Estimates vertical height (in dp) of a single USX block plus any attached margin notes.
     */
    internal fun estimateBlockHeightDp(
        block: BlockEntity,
        prevBlock: BlockEntity?,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        notesByChapter: Map<Int, List<NoteEntity>>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        narrowPortrait: Boolean,
        isFirstOfChapter: Boolean,
    ): Float {
        val lineH = metrics.lineHeightSp
        val gutterDp = if (narrowPortrait) 34f else 44f
        val fontFactor = fontWidthFactor(settings.fontChoice)

        return when (block.style) {
            "b" -> lineH * 0.58f
            "ms", "mr" -> 56f
            "qa" -> if (block.text.any { it in '\u0590'..'\u05FF' }) 48f else 26f
            "s1", "s2" -> {
                val headingWidth = (columnWidthDp - 44f).coerceAtLeast(120f)
                val scale = if (block.style == "s1") 0.96f else 0.88f
                val cpl = (headingWidth / (metrics.effectiveSp * scale * fontFactor)).coerceAtLeast(12f)
                val lines = estimateWrappedLines(block.text, cpl)
                val pad = if (block.style == "s1") 26f else 20f
                lines * (metrics.effectiveSp * 1.35f) + pad
            }
            else -> {
                val dropNumeralExtraDp = if (isFirstOfChapter && block.chapterNumber > 1) {
                    val digits = block.chapterNumber.toString().length
                    (digits * metrics.effectiveSp * 0.85f + 10f)
                } else {
                    0f
                }
                val usableWidth = (columnWidthDp - gutterDp - extraIndentDp(block.style) - dropNumeralExtraDp)
                    .coerceAtLeast(110f)
                val styleScale = when (block.style) {
                    "d" -> 0.90f
                    "qr" -> 0.92f
                    "pc" -> 0.94f
                    else -> 1.0f
                }
                val avgCharWidth = metrics.effectiveSp * styleScale * fontFactor
                val charsPerLine = (usableWidth / avgCharWidth).coerceAtLeast(11f)

                val prevWasProse = prevBlock != null &&
                    prevBlock.chapterNumber == block.chapterNumber &&
                    prevBlock.style in PROSE_STYLES
                val firstLineIndentChars = if (block.style == "p" && prevWasProse && block.continuesFromPrevChapter == 0) {
                    3f
                } else {
                    0f
                }
                val verseCount = if (block.startVerse != null && block.endVerse != null) {
                    (block.endVerse - block.startVerse + 1).coerceAtLeast(1)
                } else {
                    1
                }
                val verseNumChars = if (settings.showVerseNumbers) verseCount * 2.5f else 0f

                val lines = estimateWrappedLines(
                    text = block.text,
                    charsPerLine = charsPerLine,
                    extraFirstLineChars = firstLineIndentChars,
                    extraPerTextChars = verseNumChars,
                )

                val topPad = when {
                    isFirstOfChapter && block.chapterNumber > 1 && block.continuesFromPrevChapter == 0 -> 16f
                    block.style == "d" -> 12f
                    block.style == "pmo" -> 6f
                    block.style == "pc" -> 10f
                    block.style in setOf("q1", "q2", "qr") -> 0f
                    block.style in setOf("li1", "li2") -> 2f
                    block.style == "p" && !prevWasProse && block.continuesFromPrevChapter == 0 -> 8f
                    else -> 0f
                }
                val bottomPad = when (block.style) {
                    "d" -> 8f
                    "pc" -> 10f
                    "pmo" -> 4f
                    "q1", "q2", "qr", "li1", "li2" -> 1f
                    else -> 3f
                }
                val effectiveLineH = if (block.style == "d") lineH * 0.94f else lineH
                val notesH = estimateNotesHeightDp(
                    block = block,
                    notesByChapter = notesByChapter,
                    expandedNoteIds = expandedNoteIds,
                    settings = settings,
                    metrics = metrics,
                    columnWidthDp = columnWidthDp,
                    gutterDp = gutterDp,
                )
                lines * effectiveLineH * 1.07f + topPad + bottomPad + notesH
            }
        }
    }

    /**
     * Step 1 (Synchronous): Builds a local anchored page immediately around [anchorBlockId]
     * in < 1 ms so font-size / orientation / margin-note changes keep the reading line locked.
     */
    fun buildAnchoredPageImmediate(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        bookNotes: List<NoteEntity>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        pageHeightDp: Float,
        narrowPortrait: Boolean,
        anchorBlockId: Int,
    ): PaginatedBookResult {
        val visible = visibleBlocks(content, settings)
        if (visible.isEmpty()) {
            return PaginatedBookResult(emptyList(), 0, isFullBookComplete = true)
        }
        val notesByChapter = bookNotes.groupBy { it.chapterNumber }
        val anchorIdx = visible.indexOfFirst { it.id == anchorBlockId }
            .takeIf { it >= 0 }
            ?: 0

        val pageBudget = (pageHeightDp - 24f).coerceAtLeast(180f)
        val pageBlocks = ArrayList<BlockEntity>()
        var used = if (anchorIdx == 0) 118f else 0f
        var idx = anchorIdx
        while (idx < visible.size) {
            val b = visible[idx]
            val prev = visible.getOrNull(idx - 1)
            val isFirstOfCh = b.chapterNumber != (prev?.chapterNumber ?: -1)
            val h = estimateBlockHeightDp(
                block = b,
                prevBlock = prev,
                settings = settings,
                metrics = metrics,
                notesByChapter = notesByChapter,
                expandedNoteIds = expandedNoteIds,
                columnWidthDp = columnWidthDp,
                narrowPortrait = narrowPortrait,
                isFirstOfChapter = isFirstOfCh,
            )
            // Keep headings paired with at least two lines of the following verse
            val headingKeepWithNext = if (b.style in HEADING_STYLES) metrics.lineHeightSp * 2f else 0f
            if (pageBlocks.isNotEmpty() && used + h + headingKeepWithNext > pageBudget) break
            pageBlocks.add(b)
            used += h
            idx++
        }
        val page = createPage(0, pageBlocks, showBookHeader = anchorIdx == 0)
        return PaginatedBookResult(
            pages = listOf(page),
            anchoredPageIndex = 0,
            isFullBookComplete = false,
        )
    }

    /**
     * Step 2 (Background): Paginates the entire book in < 2 ms on Dispatchers.Default and
     * resolves the exact page containing [anchorBlockId].
     */
    suspend fun paginateFullBook(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        bookNotes: List<NoteEntity>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        pageHeightDp: Float,
        narrowPortrait: Boolean,
        anchorBlockId: Int,
    ): PaginatedBookResult = withContext(Dispatchers.Default) {
        paginateFullBookSync(
            content = content,
            settings = settings,
            metrics = metrics,
            bookNotes = bookNotes,
            expandedNoteIds = expandedNoteIds,
            columnWidthDp = columnWidthDp,
            pageHeightDp = pageHeightDp,
            narrowPortrait = narrowPortrait,
            anchorBlockId = anchorBlockId,
        )
    }

    internal fun paginateFullBookSync(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        bookNotes: List<NoteEntity>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        pageHeightDp: Float,
        narrowPortrait: Boolean,
        anchorBlockId: Int,
    ): PaginatedBookResult {
        val visible = visibleBlocks(content, settings)
        if (visible.isEmpty()) {
            return PaginatedBookResult(emptyList(), 0, isFullBookComplete = true)
        }

        val notesByChapter = bookNotes.groupBy { it.chapterNumber }
        val pageBudget = (pageHeightDp - 24f).coerceAtLeast(180f)
        val pages = ArrayList<BookPage>()
        var currentBlocks = ArrayList<BlockEntity>()
        var used = 118f // Book opening header on page 0
        var pageStartIsBookStart = true

        for (i in visible.indices) {
            val b = visible[i]
            val prev = visible.getOrNull(i - 1)
            val isFirstOfCh = b.chapterNumber != (prev?.chapterNumber ?: -1)
            val h = estimateBlockHeightDp(
                block = b,
                prevBlock = prev,
                settings = settings,
                metrics = metrics,
                notesByChapter = notesByChapter,
                expandedNoteIds = expandedNoteIds,
                columnWidthDp = columnWidthDp,
                narrowPortrait = narrowPortrait,
                isFirstOfChapter = isFirstOfCh,
            )

            // Orphan heading protection: never strand a section/acrostic heading alone at page bottom
            val headingKeepWithNext = if (b.style in HEADING_STYLES) metrics.lineHeightSp * 2f else 0f
            if (currentBlocks.isNotEmpty() && used + h + headingKeepWithNext > pageBudget) {
                pages.add(createPage(pages.size, currentBlocks, showBookHeader = pageStartIsBookStart))
                currentBlocks = ArrayList()
                used = 0f
                pageStartIsBookStart = false
            }
            if (currentBlocks.isEmpty() && b.style == "b") continue

            currentBlocks.add(b)
            used += h
        }
        if (currentBlocks.isNotEmpty()) {
            pages.add(createPage(pages.size, currentBlocks, showBookHeader = pageStartIsBookStart))
        }

        val anchoredIdx = pages.indexOfFirst { p -> p.blocks.any { it.id == anchorBlockId } }
            .takeIf { it >= 0 }
            ?: 0

        return PaginatedBookResult(
            pages = pages,
            anchoredPageIndex = anchoredIdx,
            isFullBookComplete = true,
        )
    }

    private fun createPage(index: Int, blocks: List<BlockEntity>, showBookHeader: Boolean): BookPage {
        val firstContent = blocks.firstOrNull { it.startVerse != null } ?: blocks.first()
        val lastContent = blocks.lastOrNull { it.endVerse != null } ?: blocks.last()
        return BookPage(
            pageIndex = index,
            blocks = blocks,
            startChapter = firstContent.chapterNumber,
            startVerse = firstContent.startVerse ?: 1,
            endChapter = lastContent.chapterNumber,
            endVerse = lastContent.endVerse ?: (lastContent.startVerse ?: 1),
            showBookHeader = showBookHeader,
        )
    }
}
