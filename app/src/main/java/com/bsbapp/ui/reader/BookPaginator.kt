package com.bsbapp.ui.reader

import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BookContent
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
 * Anchor-First Incremental Reflow pagination engine (Design Rule 15).
 *
 * 1. Synchronously lays out the anchored page/window FIRST so font-size changes,
 *    orientation shifts, and foldable unfolds keep the exact reading line locked
 *    with zero frame drops or loading spinners.
 * 2. Asynchronously computes the complete book's pages on Default dispatcher.
 */
object BookPaginator {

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
     * Estimates vertical height (in dp) of a single USX block factoring per-font advance width
     * and conservative safety padding so lines never clip at the bottom of a paginated viewport.
     */
    private fun estimateBlockHeightDp(
        block: BlockEntity,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        columnWidthDp: Float,
        isFirstOfChapter: Boolean,
    ): Float {
        val lineH = metrics.lineHeightSp
        return when (block.style) {
            "b" -> lineH * 0.62f
            "ms", "mr" -> 54f
            "qa" -> if (block.text.any { it in '\u0590'..'\u05FF' }) 46f else 26f
            "s1" -> 44f
            "s2" -> 34f
            else -> {
                val usableWidth = (columnWidthDp - 50f).coerceAtLeast(160f)
                val avgCharWidth = metrics.effectiveSp * fontWidthFactor(settings.fontChoice)
                val charsPerLine = (usableWidth / avgCharWidth).coerceAtLeast(16f)
                val extraIndentChars = when (block.style) {
                    "q2", "li2" -> 4
                    "q1", "pmo", "li1" -> 2
                    else -> 0
                }
                val effectiveCpl = (charsPerLine - extraIndentChars).coerceAtLeast(14f)
                val lines = ceil((block.text.length.coerceAtLeast(1) + 4) / effectiveCpl).toInt().coerceAtLeast(1)
                val pad = when {
                    isFirstOfChapter && block.chapterNumber > 1 && block.continuesFromPrevChapter == 0 -> 18f
                    block.style == "d" -> 20f
                    block.style == "pc" -> 20f
                    block.style == "p" -> 8f
                    else -> 3f
                }
                lines * lineH * 1.08f + pad
            }
        }
    }

    /**
     * Step 1 (Synchronous): Builds a local anchored page immediately around [anchorBlockId]
     * so the screen settles on the exact reading line in < 2ms with zero blank frames.
     */
    fun buildAnchoredPageImmediate(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        columnWidthDp: Float,
        pageHeightDp: Float,
        anchorBlockId: Int,
    ): PaginatedBookResult {
        val visible = visibleBlocks(content, settings)
        if (visible.isEmpty()) {
            return PaginatedBookResult(emptyList(), 0, isFullBookComplete = true)
        }
        val anchorIdx = visible.indexOfFirst { it.id == anchorBlockId }
            .takeIf { it >= 0 }
            ?: 0

        val pageBudget = (pageHeightDp - 40f).coerceAtLeast(200f)
        val pageBlocks = ArrayList<BlockEntity>()
        var used = if (anchorIdx == 0) 120f else 0f
        var idx = anchorIdx
        while (idx < visible.size) {
            val b = visible[idx]
            val prevCh = visible.getOrNull(idx - 1)?.chapterNumber ?: -1
            val h = estimateBlockHeightDp(b, settings, metrics, columnWidthDp, isFirstOfChapter = b.chapterNumber != prevCh)
            if (pageBlocks.isNotEmpty() && used + h > pageBudget) break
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
     * Step 2 (Background): Paginates the entire book cleanly and resolves the exact page
     * containing [anchorBlockId] so the anchored line stays locked without jumping.
     */
    suspend fun paginateFullBook(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        columnWidthDp: Float,
        pageHeightDp: Float,
        anchorBlockId: Int,
    ): PaginatedBookResult = withContext(Dispatchers.Default) {
        val visible = visibleBlocks(content, settings)
        if (visible.isEmpty()) {
            return@withContext PaginatedBookResult(emptyList(), 0, isFullBookComplete = true)
        }

        val pageBudget = (pageHeightDp - 40f).coerceAtLeast(200f)
        val pages = ArrayList<BookPage>()
        var currentBlocks = ArrayList<BlockEntity>()
        var used = 120f // Book opening header on page 0
        var pageStartIsBookStart = true

        for (i in visible.indices) {
            val b = visible[i]
            val prevCh = visible.getOrNull(i - 1)?.chapterNumber ?: -1
            val isFirstOfCh = b.chapterNumber != prevCh
            val h = estimateBlockHeightDp(b, settings, metrics, columnWidthDp, isFirstOfCh)

            if (currentBlocks.isNotEmpty() && used + h > pageBudget) {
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

        PaginatedBookResult(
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
