package com.bsbapp.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.prefs.ReaderSettings

data class PageSlice(
    val block: BlockEntity,
    val charStart: Int = 0,
    val charEnd: Int = block.text.length,
    val isContinuationSlice: Boolean = false,
    val precedingBlock: BlockEntity? = null,
) {
    val sliceKey: String get() = "${block.id}_${charStart}_${charEnd}"
}

data class BookPage(
    val pageIndex: Int,
    val slices: List<PageSlice>,
    val startChapter: Int,
    val startVerse: Int,
    val endChapter: Int,
    val endVerse: Int,
    val showBookHeader: Boolean,
) {
    /** Convenience accessor returning distinct blocks on this page. */
    val blocks: List<BlockEntity> get() = slices.map { it.block }

    /** Concise non-redundant verse span string (e.g. "1:1–9" or "1:18–2:3"). */
    fun formatVerseRange(): String = formatVerseSpanLabel(startChapter, startVerse, endChapter, endVerse)
}

internal fun formatVerseSpanLabel(
    startChapter: Int,
    startVerse: Int,
    endChapter: Int,
    endVerse: Int,
): String = when {
    startChapter != endChapter -> "$startChapter:$startVerse–$endChapter:$endVerse"
    endVerse > startVerse -> "$startChapter:$startVerse–$endVerse"
    else -> "$startChapter:$startVerse"
}

data class PaginatedBookResult(
    val pages: List<BookPage>,
    val anchoredPageIndex: Int,
    val isFullBookComplete: Boolean,
)

/**
 * Calibrated typography metrics used for fallback measurement and unit tests.
 */
data class CalibratedPageMetrics(
    val avgCharWidthDp: Float,
    val lineHeightDp: Float,
    val bookHeaderHeightDp: Float,
)

/**
 * Exact measured line layout of a block (or slice) for zero-clipping pagination.
 */
data class MeasuredBlockLayout(
    val lineCount: Int,
    val totalHeightDp: Float,
    /** Raw block.text exclusive end character offset for each visual line. */
    val lineEndOffsets: IntArray,
    /** Bottom Y coordinate in dp for each visual line (relative to top of block text). */
    val lineBottomsDp: FloatArray,
)

/**
 * Measurement abstraction allowing real Compose TextMeasurer on Android and deterministic
 * pure-Kotlin estimation in JVM unit tests.
 */
interface PageBlockMeasurer {
    fun measureBookHeaderHeightDp(
        book: BookEntity,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        columnWidthDp: Float,
    ): Float

    fun measureBlockLines(
        block: BlockEntity,
        annotatedText: AnnotatedString,
        renderedToRawOffset: IntArray,
        sliceStart: Int,
        style: TextStyle,
        columnWidthDp: Float,
        dropNumeralWrapLines: Int = 0,
        dropNumeralLine1IndentDp: Float = 0f,
        dropNumeralRestIndentDp: Float = 0f,
    ): MeasuredBlockLayout
}
