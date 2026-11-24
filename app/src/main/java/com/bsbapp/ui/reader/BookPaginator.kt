package com.bsbapp.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.BsbPalettes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.floor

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
    fun formatVerseRange(): String = when {
        startChapter != endChapter -> "$startChapter:$startVerse–$endChapter:$endVerse"
        endVerse > startVerse -> "$startChapter:$startVerse–$endVerse"
        else -> "$startChapter:$startVerse"
    }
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

/**
 * Production Android measurer backed by Compose's real Skia/Android TextMeasurer.
 * Produces exact line counts, exact word-boundary `getLineEnd(line)` offsets, and exact dp heights.
 */
class ComposeTextMeasurerPageMeasurer(
    private val textMeasurer: TextMeasurer,
    private val density: Density,
) : PageBlockMeasurer {

    override fun measureBookHeaderHeightDp(
        book: BookEntity,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        columnWidthDp: Float,
    ): Float {
        val resolved = resolveBookTitleHeader(book)
        val scale = (settings.fontSizeSp / 17.5f).coerceIn(0.82f, 1.55f)
        val displayFont = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = 42f)
        val microFont = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = 10f)
        val titleWidthPx = with(density) { (columnWidthDp - 40f).coerceAtLeast(120f).dp.roundToPx() }

        val titleProbe = textMeasurer.measure(
            text = resolved.mainTitle,
            style = TextStyle(
                fontFamily = displayFont,
                fontSize = (settings.fontSizeSp * 1.55f).sp,
                letterSpacing = 0.03.em,
                lineBreak = LineBreak.Heading,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            constraints = Constraints(maxWidth = titleWidthPx),
        )
        val titleHeightDp = with(density) { titleProbe.size.height.toDp().value }

        val eyebrowHeightDp = if (!resolved.eyebrow.isNullOrEmpty()) {
            val ebProbe = textMeasurer.measure(
                text = resolved.eyebrow.uppercase(),
                style = TextStyle(
                    fontFamily = microFont,
                    fontSize = (10.5f * scale).coerceIn(9.5f, 15f).sp,
                    letterSpacing = 0.22.em,
                    lineBreak = LineBreak.Heading,
                ),
                constraints = Constraints(maxWidth = titleWidthPx),
            )
            with(density) { ebProbe.size.height.toDp().value } + (6f * scale)
        } else {
            0f
        }

        val rawH = (22f * scale) + (18f * scale) + eyebrowHeightDp + titleHeightDp + (26f * scale)
        return if (!metrics.isLargePrintMode) {
            snapToBaselineGridDp(rawH, metrics.baselineStepDp.value)
        } else {
            rawH
        }
    }

    override fun measureBlockLines(
        block: BlockEntity,
        annotatedText: AnnotatedString,
        renderedToRawOffset: IntArray,
        sliceStart: Int,
        style: TextStyle,
        columnWidthDp: Float,
        dropNumeralWrapLines: Int,
        dropNumeralLine1IndentDp: Float,
        dropNumeralRestIndentDp: Float,
    ): MeasuredBlockLayout {
        if (annotatedText.isEmpty()) {
            return MeasuredBlockLayout(
                lineCount = 0,
                totalHeightDp = 0f,
                lineEndOffsets = intArrayOf(sliceStart),
                lineBottomsDp = floatArrayOf(0f),
            )
        }
        val widthPx = with(density) { columnWidthDp.coerceAtLeast(80f).dp.roundToPx() }

        fun renderedToRaw(renderedIdx: Int): Int {
            if (renderedToRawOffset.isEmpty()) return sliceStart
            return renderedToRawOffset[renderedIdx.coerceIn(0, renderedToRawOffset.lastIndex)]
        }

        if (dropNumeralWrapLines > 0 && dropNumeralRestIndentDp > 0f) {
            val l1Sp = with(density) { dropNumeralLine1IndentDp.dp.toSp() }
            val restSp = with(density) { dropNumeralRestIndentDp.dp.toSp() }
            val topStyle = style.copy(textIndent = TextIndent(firstLine = l1Sp, restLine = restSp))
            val topResult = textMeasurer.measure(
                text = annotatedText,
                style = topStyle,
                constraints = Constraints(maxWidth = widthPx),
            )
            if (topResult.lineCount <= dropNumeralWrapLines) {
                val n = topResult.lineCount
                val ends = IntArray(n) { l -> renderedToRaw(topResult.getLineEnd(l, visibleEnd = false)) }
                val bottoms = FloatArray(n) { l -> with(density) { topResult.getLineBottom(l).toDp().value } }
                val rawH = with(density) { topResult.size.height.toDp().value }
                val minWrapH = if (n in 1 until dropNumeralWrapLines) {
                    (rawH / n.toFloat()) * dropNumeralWrapLines
                } else {
                    rawH
                }
                return MeasuredBlockLayout(n, maxOf(rawH, minWrapH), ends, bottoms)
            }
            var tailStart = topResult.getLineEnd(dropNumeralWrapLines - 1, visibleEnd = false)
                .coerceIn(0, annotatedText.length)
            while (tailStart < annotatedText.length && annotatedText[tailStart] == ' ') tailStart++
            val topHeightDp = with(density) { topResult.getLineBottom(dropNumeralWrapLines - 1).toDp().value }

            val tailText = annotatedText.subSequence(tailStart, annotatedText.length)
            val tailResult = textMeasurer.measure(
                text = tailText,
                style = style.copy(textIndent = TextIndent.None),
                constraints = Constraints(maxWidth = widthPx),
            )
            val totalLines = dropNumeralWrapLines + tailResult.lineCount
            val ends = IntArray(totalLines)
            val bottoms = FloatArray(totalLines)
            for (l in 0 until dropNumeralWrapLines) {
                ends[l] = renderedToRaw(topResult.getLineEnd(l, visibleEnd = false))
                bottoms[l] = with(density) { topResult.getLineBottom(l).toDp().value }
            }
            for (l in 0 until tailResult.lineCount) {
                val renderedEnd = (tailStart + tailResult.getLineEnd(l, visibleEnd = false))
                    .coerceIn(0, annotatedText.length)
                ends[dropNumeralWrapLines + l] = renderedToRaw(renderedEnd)
                bottoms[dropNumeralWrapLines + l] = topHeightDp + with(density) { tailResult.getLineBottom(l).toDp().value }
            }
            val totalH = topHeightDp + with(density) { tailResult.size.height.toDp().value }
            return MeasuredBlockLayout(totalLines, totalH, ends, bottoms)
        }

        val result = textMeasurer.measure(
            text = annotatedText,
            style = style,
            constraints = Constraints(maxWidth = widthPx),
        )
        val n = result.lineCount
        val ends = IntArray(n) { l -> renderedToRaw(result.getLineEnd(l, visibleEnd = false)) }
        val bottoms = FloatArray(n) { l -> with(density) { result.getLineBottom(l).toDp().value } }
        val totalH = with(density) { result.size.height.toDp().value }
        return MeasuredBlockLayout(n, totalH, ends, bottoms)
    }
}

/**
 * Deterministic pure-Kotlin proportional measurer for JVM unit tests and fallback paths.
 */
class FallbackPageMeasurer(
    private val calibrated: CalibratedPageMetrics,
) : PageBlockMeasurer {

    override fun measureBookHeaderHeightDp(
        book: BookEntity,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        columnWidthDp: Float,
    ): Float {
        val raw = BookPaginator.estimateBookHeaderHeightDp(book, settings)
        return if (!metrics.isLargePrintMode) {
            snapToBaselineGridDp(raw, metrics.baselineStepDp.value)
        } else {
            raw
        }
    }

    override fun measureBlockLines(
        block: BlockEntity,
        annotatedText: AnnotatedString,
        renderedToRawOffset: IntArray,
        sliceStart: Int,
        style: TextStyle,
        columnWidthDp: Float,
        dropNumeralWrapLines: Int,
        dropNumeralLine1IndentDp: Float,
        dropNumeralRestIndentDp: Float,
    ): MeasuredBlockLayout {
        val rawEnd = block.text.length
        if (sliceStart >= rawEnd) {
            return MeasuredBlockLayout(0, 0f, intArrayOf(sliceStart), floatArrayOf(0f))
        }
        val styleScale = when (block.style) {
            "d" -> 0.90f
            "qr" -> 0.92f
            "pc" -> 0.94f
            else -> 1.0f
        }
        val cpl = (columnWidthDp / (calibrated.avgCharWidthDp * styleScale)).coerceAtLeast(10f)
        val firstLineBonus = when {
            dropNumeralWrapLines > 0 -> (dropNumeralRestIndentDp / calibrated.avgCharWidthDp.coerceAtLeast(1f)).coerceAtLeast(3f)
            style.textIndent != null && style.textIndent != TextIndent.None -> 2.5f
            else -> 0f
        }
        val ends = BookPaginator.computeWrappedLineEnds(block.text, sliceStart, rawEnd, cpl, firstLineBonus)
        val lineH = calibrated.lineHeightDp
        val bottoms = FloatArray(ends.size) { i -> (i + 1) * lineH }
        val effectiveLines = if (dropNumeralWrapLines > 0) maxOf(ends.size, dropNumeralWrapLines) else ends.size
        return MeasuredBlockLayout(
            lineCount = ends.size,
            totalHeightDp = effectiveLines * lineH,
            lineEndOffsets = ends,
            lineBottomsDp = bottoms,
        )
    }
}

/**
 * Exact TextMeasurer-Backed Mid-Paragraph Slicing Pagination Engine:
 * - Measures real active-font lines, word-boundary splits, drop-numeral wraps, Psalms small-caps
 *   chapter headings, inline verse numbers, and baseline-snapped BookTitleHeader via [PageBlockMeasurer].
 * - Computes exact slice-aware visible verse ranges (e.g. `1:1–9`, `1:18–2:3`) on every page.
 * - Preserves cross-page `precedingBlock` context so prose indentation and post-subhead flush-left
 *   alignment never drift across page breaks.
 * - Enforces typographic widow & orphan line protection (minimum 2 lines at top/bottom of a page).
 * - Anchors reflow by `(anchorBlockId, anchorCharOffset)` so font/margin/orientation changes hold the sentence.
 */
object BookPaginator {

    private val PROSE_STYLES = setOf("p", "pmo", "nb")
    private val HEADING_STYLES = setOf("s1", "s2", "ms", "mr", "qa")
    private val SLICABLE_STYLES = setOf("p", "pmo", "nb", "pi", "li1", "li2")
    private val POETRY_OR_LIST_STYLES = setOf("q1", "q2", "qr", "li1", "li2")
    private val NON_OPENING_STYLES = setOf("b", "ms", "mr", "qa", "d")

    private const val PROBE_SAMPLE = "In the beginning God created the heavens and the earth. Now the earth was formless and void."

    private fun visibleBlocks(content: BookContent, settings: ReaderSettings): List<BlockEntity> =
        content.blocks.filter { b ->
            when {
                b.isParallelRef == 1 -> false
                b.isHeading == 1 && !settings.showSectionHeadings -> false
                else -> true
            }
        }

    private fun firstContentBlockIdsByChapter(visible: List<BlockEntity>): Map<Int, Int> {
        val map = HashMap<Int, Int>()
        for (b in visible) {
            if (b.isHeading == 0 && b.isParallelRef == 0 && b.style !in NON_OPENING_STYLES && b.text.isNotBlank()) {
                map.putIfAbsent(b.chapterNumber, b.id)
            }
        }
        return map
    }

    /**
     * Dynamically calculates BookTitleHeader height using deterministic [resolveBookTitleHeader].
     */
    fun estimateBookHeaderHeightDp(book: BookEntity, settings: ReaderSettings): Float {
        val resolved = resolveBookTitleHeader(book)
        val scale = (settings.fontSizeSp / 17.5f).coerceIn(0.82f, 1.55f)
        val topPad = 22f * scale
        val botPad = 18f * scale
        val subH = if (!resolved.eyebrow.isNullOrEmpty()) (10.5f * scale * 1.45f + 6f * scale) else 0f
        val titleH = settings.fontSizeSp * 1.55f * 1.25f
        val ornamentH = 10f * scale + 16f * scale
        return topPad + subH + titleH + ornamentH + botPad
    }

    /**
     * Pure-Kotlin default calibration (used in JVM unit tests and as instant fallback).
     */
    fun defaultCalibratedMetrics(
        book: BookEntity,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
    ): CalibratedPageMetrics = CalibratedPageMetrics(
        avgCharWidthDp = metrics.effectiveSp * fontAverageWidthFactor(settings.fontChoice),
        lineHeightDp = metrics.baselineStepDp.value,
        bookHeaderHeightDp = estimateBookHeaderHeightDp(book, settings),
    )

    /**
     * Measures exact real-font glyph advance width, baseline line height, and BookTitleHeader height
     * using Compose's TextMeasurer (fixing `.sp.roundToPx()` -> `.dp.roundToPx()`).
     */
    fun calibrateWithTextMeasurer(
        textMeasurer: TextMeasurer,
        density: Density,
        book: BookEntity,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        columnWidthDp: Float,
    ): CalibratedPageMetrics {
        val fontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = settings.fontSizeSp)
        val style = TextStyle(
            fontFamily = fontFamily,
            fontSize = settings.fontSizeSp.sp,
            lineHeight = metrics.lineHeightSp.sp,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
        val singleLineProbe = textMeasurer.measure(
            text = PROBE_SAMPLE,
            style = style,
            maxLines = 1,
            softWrap = false,
        )
        val measuredCharWidthDp = with(density) {
            (singleLineProbe.size.width.toDp().value / PROBE_SAMPLE.length.toFloat())
                .coerceIn(metrics.effectiveSp * 0.36f, metrics.effectiveSp * 0.68f)
        }
        val measuredLineHeightDp = with(density) {
            singleLineProbe.size.height.toDp().value.coerceAtLeast(metrics.baselineStepDp.value * 0.95f)
        }
        val headerH = ComposeTextMeasurerPageMeasurer(textMeasurer, density)
            .measureBookHeaderHeightDp(book, settings, metrics, columnWidthDp)

        return CalibratedPageMetrics(
            avgCharWidthDp = measuredCharWidthDp,
            lineHeightDp = measuredLineHeightDp,
            bookHeaderHeightDp = headerH,
        )
    }

    private fun extraIndentDp(style: String, fontSizeSp: Float, hasLeadWrap: Boolean): Float {
        if (hasLeadWrap) return 0f
        return when (style) {
            "q1", "q2" -> fontSizeSp * 0.45f
            "pmo", "pi" -> fontSizeSp * 0.72f
            "li1" -> fontSizeSp * 0.55f
            "li2" -> fontSizeSp * 1.00f
            else -> 0f
        }
    }

    /**
     * Simulates exact greedy word-wrapped lines for [text] from [startChar] to [endChar],
     * returning the end character index (exclusive) of each visual line.
     */
    internal fun computeWrappedLineEnds(
        text: String,
        startChar: Int,
        endChar: Int,
        charsPerLine: Float,
        firstLineBonusChars: Float = 0f,
    ): IntArray {
        if (startChar >= endChar) return intArrayOf(endChar)
        val maxCols = floor(charsPerLine.coerceAtLeast(10f)).toInt().coerceAtLeast(10)
        val ends = ArrayList<Int>(8)
        var pos = startChar
        var isFirstLine = true

        while (pos < endChar) {
            val nl = text.indexOf('\n', pos).takeIf { it in pos until endChar }
            val segLimit = nl ?: endChar
            val lineCap = (maxCols - if (isFirstLine) firstLineBonusChars.toInt() else 0).coerceAtLeast(8)

            if (segLimit - pos <= lineCap) {
                ends.add(segLimit)
                pos = if (nl != null) nl + 1 else segLimit
                isFirstLine = false
                continue
            }

            val targetEnd = (pos + lineCap).coerceAtMost(segLimit)
            var breakAt = text.lastIndexOf(' ', startIndex = targetEnd)
            if (breakAt <= pos) {
                breakAt = targetEnd
            }
            ends.add(breakAt)
            pos = breakAt
            while (pos < segLimit && text[pos] == ' ') pos++
            isFirstLine = false
        }
        if (ends.isEmpty()) ends.add(endChar)
        return ends.toIntArray()
    }

    private fun buildTextStyleForBlock(
        block: BlockEntity,
        prevBlock: BlockEntity?,
        isFirstOfChapter: Boolean,
        isContinuationSlice: Boolean,
        hasLeadWrap: Boolean,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
    ): TextStyle {
        val fontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = settings.fontSizeSp)
        val bodyFeatures = BsbFonts.bodyFeatureSettings(settings.fontChoice)
        val lineHeight = metrics.lineHeightSp.sp
        val baseLineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        val basePlatformStyle = PlatformTextStyle(includeFontPadding = false)
        val fs = settings.fontSizeSp

        val prevIsSubhead = prevBlock != null && (
            prevBlock.style in setOf("s1", "s2", "ms", "mr", "d", "qa", "b") || prevBlock.isHeading == 1
            )
        val prevWasProse = !isContinuationSlice &&
            prevBlock != null &&
            !prevIsSubhead &&
            prevBlock.chapterNumber == block.chapterNumber &&
            prevBlock.style in PROSE_STYLES
        val shouldFirstLineIndent = !isContinuationSlice &&
            block.style == "p" &&
            prevWasProse &&
            !hasLeadWrap &&
            !isFirstOfChapter &&
            block.continuesFromPrevChapter == 0

        val balancedLineBreak = LineBreak(
            strategy = LineBreak.Strategy.Balanced,
            strictness = LineBreak.Strictness.Normal,
            wordBreak = LineBreak.WordBreak.Default,
        )
        return when (block.style) {
            "q1" -> TextStyle(
                fontFamily = fontFamily,
                fontSize = fs.sp,
                lineHeight = lineHeight,
                lineBreak = balancedLineBreak,
                textIndent = TextIndent(firstLine = 0.sp, restLine = (fs * 0.90f).sp),
                lineHeightStyle = baseLineHeightStyle,
                platformStyle = basePlatformStyle,
                fontFeatureSettings = bodyFeatures,
            )
            "q2" -> TextStyle(
                fontFamily = fontFamily,
                fontSize = fs.sp,
                lineHeight = lineHeight,
                lineBreak = balancedLineBreak,
                textIndent = TextIndent(firstLine = (fs * 0.90f).sp, restLine = (fs * 1.45f).sp),
                lineHeightStyle = baseLineHeightStyle,
                platformStyle = basePlatformStyle,
                fontFeatureSettings = bodyFeatures,
            )
            "qr" -> TextStyle(
                fontFamily = fontFamily,
                fontSize = (fs * 0.92f).sp,
                fontStyle = FontStyle.Italic,
                lineHeight = lineHeight,
                lineBreak = balancedLineBreak,
                textAlign = TextAlign.End,
                lineHeightStyle = baseLineHeightStyle,
                platformStyle = basePlatformStyle,
            )
            "d" -> TextStyle(
                fontFamily = fontFamily,
                fontSize = (fs * 0.90f).sp,
                fontStyle = FontStyle.Italic,
                lineHeight = lineHeight,
                lineBreak = balancedLineBreak,
                lineHeightStyle = baseLineHeightStyle,
                platformStyle = basePlatformStyle,
            )
            "pc" -> TextStyle(
                fontFamily = fontFamily,
                fontSize = (fs * 0.94f).sp,
                letterSpacing = 0.08.em,
                lineHeight = lineHeight,
                lineBreak = balancedLineBreak,
                textAlign = TextAlign.Center,
                lineHeightStyle = baseLineHeightStyle,
                platformStyle = basePlatformStyle,
            )
            "li1", "li2" -> TextStyle(
                fontFamily = fontFamily,
                fontSize = fs.sp,
                lineHeight = lineHeight,
                lineBreak = LineBreak.Paragraph,
                textIndent = TextIndent(firstLine = 0.sp, restLine = (fs * 0.85f).sp),
                lineHeightStyle = baseLineHeightStyle,
                platformStyle = basePlatformStyle,
                fontFeatureSettings = bodyFeatures,
            )
            "pmo", "pi" -> TextStyle(
                fontFamily = fontFamily,
                fontSize = fs.sp,
                lineHeight = lineHeight,
                textAlign = if (metrics.allowJustification) TextAlign.Justify else TextAlign.Start,
                hyphens = if (metrics.allowJustification) Hyphens.Auto else Hyphens.None,
                lineBreak = LineBreak.Paragraph,
                lineHeightStyle = baseLineHeightStyle,
                platformStyle = basePlatformStyle,
                fontFeatureSettings = bodyFeatures,
            )
            else -> TextStyle(
                fontFamily = fontFamily,
                fontSize = fs.sp,
                lineHeight = lineHeight,
                textAlign = if (metrics.allowJustification) TextAlign.Justify else TextAlign.Start,
                hyphens = if (metrics.allowJustification) Hyphens.Auto else Hyphens.None,
                lineBreak = LineBreak.Paragraph,
                textIndent = if (shouldFirstLineIndent) TextIndent(firstLine = (fs * 1.50f).sp) else TextIndent.None,
                lineHeightStyle = baseLineHeightStyle,
                platformStyle = basePlatformStyle,
                fontFeatureSettings = bodyFeatures,
            )
        }
    }

    private fun estimateNotesHeightDp(
        block: BlockEntity,
        content: BookContent,
        notesByChapter: Map<Int, List<NoteEntity>>,
        expandedNoteIds: Set<Long>,
        calibrated: CalibratedPageMetrics,
        columnWidthDp: Float,
        gutterDp: Float,
    ): Float {
        val sv = block.startVerse ?: return 0f
        val ev = block.endVerse ?: sv
        val chapterNotes = notesByChapter[block.chapterNumber] ?: return 0f
        var total = 0f
        val noteWidth = (columnWidthDp - gutterDp - 26f).coerceAtLeast(120f)
        val noteCpl = (noteWidth / (calibrated.avgCharWidthDp * 0.85f)).coerceAtLeast(14f)
        val noteLineH = calibrated.lineHeightDp * 0.84f

        for (note in chapterNotes) {
            if (note.startVerse in sv..ev) {
                val anchorBlockId = content.lastContentBlockIdByVerse[block.chapterNumber to note.startVerse]
                if (anchorBlockId != null && anchorBlockId != block.id) continue
                total += 40f
                if (note.id in expandedNoteIds) {
                    val lines = computeWrappedLineEnds(note.body, 0, note.body.length, noteCpl).size
                    total += lines * noteLineH + 16f
                }
            }
        }
        return total
    }

    /**
     * Exact baseline-grid-matching vertical paddings matching [ScriptureParagraphBlock].
     */
    private fun blockPaddingDp(
        block: BlockEntity,
        prevBlock: BlockEntity?,
        nextBlock: BlockEntity?,
        isPsalmBook: Boolean,
        isFirstOfChapter: Boolean,
        showPsalmChapterHeading: Boolean,
        isContinuationSlice: Boolean,
        gridDp: Float,
    ): Pair<Float, Float> {
        if (isContinuationSlice) return 0f to 0f
        val halfGrid = gridDp * 0.5f
        val prevIsSubhead = prevBlock != null && (
            prevBlock.style in setOf("s1", "s2", "ms", "mr", "d", "qa", "b") || prevBlock.isHeading == 1
            )
        val prevWasProse = prevBlock != null &&
            !prevIsSubhead &&
            prevBlock.chapterNumber == block.chapterNumber &&
            prevBlock.style in PROSE_STYLES
        val isPoetryOrList = block.style in POETRY_OR_LIST_STYLES
        val prevWasPoetryOrList = prevBlock?.style in POETRY_OR_LIST_STYLES
        val nextIsPoetryOrList = nextBlock?.style in POETRY_OR_LIST_STYLES

        val top = when {
            showPsalmChapterHeading -> 0f
            !isPsalmBook && isFirstOfChapter && block.chapterNumber > 1 && block.continuesFromPrevChapter == 0 -> gridDp
            block.style == "d" -> halfGrid
            block.style == "pc" -> halfGrid
            isPoetryOrList && prevWasProse -> halfGrid
            block.style == "p" && prevWasPoetryOrList -> halfGrid
            else -> 0f
        }
        val bottom = when {
            block.style == "d" -> halfGrid
            block.style == "pc" -> halfGrid
            block.style in PROSE_STYLES && nextIsPoetryOrList -> halfGrid
            isPoetryOrList && nextBlock?.style in PROSE_STYLES -> halfGrid
            else -> 0f
        }
        return top to bottom
    }

    private fun estimateStructuralHeightDp(
        block: BlockEntity,
        prevBlock: BlockEntity?,
        nextBlock: BlockEntity?,
        showPsalmHeading: Boolean,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        calibrated: CalibratedPageMetrics,
        columnWidthDp: Float,
        gutterDp: Float,
    ): Float? {
        val grid = metrics.baselineStepDp.value
        val halfGrid = grid * 0.5f
        return when (block.style) {
            "b" -> grid
            "ms", "mr" -> if (!metrics.isLargePrintMode) grid * 3f else grid * 2.5f
            "qa" -> {
                val isHebrew = block.text.any { it in '\u0590'..'\u05FF' }
                val prevWasHebrewQa = prevBlock?.style == "qa" && prevBlock.text.any { it in '\u0590'..'\u05FF' }
                if (!isHebrew && prevWasHebrewQa) 0f
                else grid * 2f
            }
            "s1", "s2" -> {
                val w = (columnWidthDp - gutterDp).coerceAtLeast(120f)
                val scale = if (block.style == "s1") 0.96f else 0.88f
                val cpl = (w / (calibrated.avgCharWidthDp * scale)).coerceAtLeast(12f)
                val lines = computeWrappedLineEnds(block.text, 0, block.text.length, cpl).size
                val topPad = if (showPsalmHeading) 0f else if (block.style == "s1") grid else halfGrid
                lines * grid + topPad + halfGrid
            }
            else -> null
        }
    }

    private fun measureSlice(
        block: BlockEntity,
        sliceStart: Int,
        prevBlock: BlockEntity?,
        isFirstOfChapter: Boolean,
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        measurer: PageBlockMeasurer,
        columnWidthDp: Float,
        gutterDp: Float,
    ): MeasuredBlockLayout {
        val isCont = sliceStart > 0
        val markerMode = resolveChapterNumeralMode(
            bookCode = content.book.code,
            chapterCount = content.book.chapterCount,
            continuesFromPrevChapter = block.continuesFromPrevChapter != 0,
            isFirstContentBlockOfChapter = isFirstOfChapter,
            isContinuationSlice = isCont,
            charSliceStart = sliceStart,
            chapterNumeralStyle = settings.chapterNumeralStyle,
            allowDropNumerals = metrics.allowDropNumerals,
            blockStyle = block.style,
        )
        val showDropNumeral = markerMode == ChapterMarkerMode.DROP_NUMERAL

        val wrapLines = if (showDropNumeral) DROP_NUMERAL_WRAP_LINES else 0
        val dropNumeralWidthDp = if (showDropNumeral) {
            val digits = block.chapterNumber.toString().length
            val widthMult = if (digits >= 2) 2.25f else 1.35f
            (metrics.effectiveSp * widthMult).coerceIn(22f, columnWidthDp * 0.42f)
        } else 0f

        val usableW = (columnWidthDp - gutterDp - extraIndentDp(block.style, settings.fontSizeSp, showDropNumeral))
            .coerceAtLeast(100f)

        val built = ScriptureAnnotatedBuilder.buildBlockText(
            block = block,
            segments = content.segmentsByBlock[block.id].orEmpty(),
            segmentCountByVerse = content.segmentCountByVerse,
            inlineSpans = content.spansByBlock[block.id].orEmpty(),
            highlights = emptyList(),
            palette = BsbPalettes.WarmCream,
            fontChoice = settings.fontChoice,
            redLetterEnabled = false,
            showVerseNumbers = settings.showVerseNumbers,
            activeSelection = null,
            arrivalHighlightVerse = null,
            sliceStart = sliceStart,
            sliceEnd = block.text.length,
            segmentWordOffset = { content.wordOffsetForSegment(it) },
        )
        val style = buildTextStyleForBlock(
            block = block,
            prevBlock = prevBlock,
            isFirstOfChapter = isFirstOfChapter,
            isContinuationSlice = isCont,
            hasLeadWrap = showDropNumeral,
            settings = settings,
            metrics = metrics,
        )
        return measurer.measureBlockLines(
            block = block,
            annotatedText = built.annotated,
            renderedToRawOffset = built.renderedToRawOffset,
            sliceStart = sliceStart,
            style = style,
            columnWidthDp = usableW,
            dropNumeralWrapLines = wrapLines,
            dropNumeralLine1IndentDp = if (showDropNumeral) dropNumeralWidthDp + metrics.effectiveSp * 0.30f else 0f,
            dropNumeralRestIndentDp = if (showDropNumeral) dropNumeralWidthDp + metrics.effectiveSp * 0.34f else 0f,
        )
    }

    /**
     * Step 1 (Synchronous Anchor-First): Lays out the anchored page starting at `(anchorBlockId, anchorCharOffset)`
     * in < 2 ms using real [PageBlockMeasurer] line metrics.
     */
    fun buildAnchoredPageImmediate(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        calibrated: CalibratedPageMetrics,
        bookNotes: List<NoteEntity>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        pageHeightDp: Float,
        narrowPortrait: Boolean,
        anchorBlockId: Int,
        anchorCharOffset: Int = 0,
        measurer: PageBlockMeasurer? = null,
        leftGutterScale: Float = 1f,
    ): PaginatedBookResult {
        val visible = visibleBlocks(content, settings)
        if (visible.isEmpty()) return PaginatedBookResult(emptyList(), 0, true)

        val activeMeasurer = measurer ?: FallbackPageMeasurer(calibrated)
        val isPsalmBook = content.book.code == PSALMS_BOOK_CODE
        val firstByChapter = firstContentBlockIdsByChapter(visible)
        val psalmHeadingByChapter = psalmHeadingBlockIdsByChapter(content.book, visible)
        val notesByChapter = bookNotes.groupBy { it.chapterNumber }
        val anchorIdx = visible.indexOfFirst { it.id == anchorBlockId }.takeIf { it >= 0 }
            ?: run {
                // If anchorBlockId was filtered out (e.g. a hidden s1/s2 heading or r parallel ref),
                // snap to the next visible block in the same chapter rather than jumping to book start.
                val rawBlock = content.blocks.firstOrNull { it.id == anchorBlockId }
                if (rawBlock != null) {
                    visible.indexOfFirst { it.id >= rawBlock.id && it.chapterNumber >= rawBlock.chapterNumber }
                        .takeIf { it >= 0 }
                        ?: visible.indexOfFirst { it.chapterNumber == rawBlock.chapterNumber }.takeIf { it >= 0 }
                        ?: 0
                } else 0
            }
        val gutterDp = (if (narrowPortrait) 20f else 26f) * leftGutterScale.coerceIn(1f, 1.45f) +
            (if (narrowPortrait) 20f else 24f)
        val pageBudget = (pageHeightDp - 4f).coerceAtLeast(160f)
        val gridDp = metrics.baselineStepDp.value

        val headerH = if (anchorIdx == 0 && anchorCharOffset == 0) {
            activeMeasurer.measureBookHeaderHeightDp(content.book, settings, metrics, columnWidthDp)
        } else 0f

        val slices = ArrayList<PageSlice>()
        var used = headerH
        var idx = anchorIdx

        while (idx < visible.size) {
            val b = visible[idx]
            val prev = visible.getOrNull(idx - 1)
            val next = visible.getOrNull(idx + 1)
            val isFirstOfCh = firstByChapter[b.chapterNumber] == b.id
            val startOff = if (idx == anchorIdx && anchorCharOffset > 0 && anchorCharOffset < b.text.length) {
                anchorCharOffset
            } else 0
            val isCont = startOff > 0
            val showPsalmHeading = !isCont && psalmHeadingByChapter[b.chapterNumber] == b.id
            val psalmH = if (showPsalmHeading) {
                psalmChapterHeadingHeightDp(
                    isAfterBookDivision = isPsalmHeadingAfterBookOrDivisionHeader(b.chapterNumber, prev),
                    metrics = metrics,
                )
            } else 0f

            val structH = estimateStructuralHeightDp(
                block = b,
                prevBlock = prev,
                nextBlock = next,
                showPsalmHeading = showPsalmHeading,
                settings = settings,
                metrics = metrics,
                calibrated = calibrated,
                columnWidthDp = columnWidthDp,
                gutterDp = gutterDp,
            )
            if (structH != null) {
                val totalStructH = structH + psalmH
                val keepWithNext = if ((b.style in HEADING_STYLES || showPsalmHeading) && totalStructH > 0f) gridDp * 2f else 0f
                if (slices.isNotEmpty() && used + totalStructH + keepWithNext > pageBudget) break
                slices.add(PageSlice(b, precedingBlock = prev))
                used += totalStructH
                idx++
                continue
            }

            val (topP, botP) = blockPaddingDp(b, prev, next, isPsalmBook, isFirstOfCh, showPsalmHeading, isCont, gridDp)
            val notesH = estimateNotesHeightDp(b, content, notesByChapter, expandedNoteIds, calibrated, columnWidthDp, gutterDp)
            val measured = measureSlice(
                block = b,
                sliceStart = startOff,
                prevBlock = prev,
                isFirstOfChapter = isFirstOfCh,
                content = content,
                settings = settings,
                metrics = metrics,
                measurer = activeMeasurer,
                columnWidthDp = columnWidthDp,
                gutterDp = gutterDp,
            )
            val fullH = psalmH + measured.totalHeightDp + topP + botP + notesH
            val psalmKeepWithNext = if (showPsalmHeading && slices.isNotEmpty()) {
                if (b.style == "d") gridDp * 2f else gridDp
            } else 0f

            if (used + fullH + psalmKeepWithNext <= pageBudget) {
                slices.add(PageSlice(b, startOff, b.text.length, isCont, precedingBlock = prev))
                used += fullH
                idx++
            } else if (b.style in SLICABLE_STYLES && measured.lineCount >= 4) {
                val avail = pageBudget - used - topP - psalmH
                val maxFitLines = countFittingLines(measured.lineBottomsDp, avail)
                val chosenLines = chooseSafeSplitLines(maxFitLines, measured.lineCount, allowSingleOnEmptyPage = slices.isEmpty())
                if (chosenLines != null && chosenLines in 1 until measured.lineCount) {
                    val cutChar = measured.lineEndOffsets[chosenLines - 1].coerceIn(startOff + 1, b.text.length)
                    slices.add(PageSlice(b, startOff, cutChar, isCont, precedingBlock = prev))
                } else if (slices.isEmpty()) {
                    slices.add(PageSlice(b, startOff, b.text.length, isCont, precedingBlock = prev))
                }
                break
            } else {
                if (slices.isEmpty()) slices.add(PageSlice(b, startOff, b.text.length, isCont, precedingBlock = prev))
                break
            }
        }

        val page = createPage(0, slices, showBookHeader = anchorIdx == 0 && anchorCharOffset == 0, content = content)
        return PaginatedBookResult(listOf(page), 0, isFullBookComplete = false)
    }

    /**
     * Step 2 (Background): Paginates the entire book cleanly with exact [PageBlockMeasurer] line metrics,
     * mid-paragraph slicing, and strict 2-line widow/orphan protection on Dispatchers.Default.
     */
    suspend fun paginateFullBook(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        calibrated: CalibratedPageMetrics,
        bookNotes: List<NoteEntity>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        pageHeightDp: Float,
        narrowPortrait: Boolean,
        anchorBlockId: Int,
        anchorCharOffset: Int = 0,
        measurer: PageBlockMeasurer? = null,
        leftGutterScale: Float = 1f,
    ): PaginatedBookResult = withContext(Dispatchers.Default) {
        val ctx = currentCoroutineContext()
        paginateFullBookSync(
            content = content,
            settings = settings,
            metrics = metrics,
            calibrated = calibrated,
            bookNotes = bookNotes,
            expandedNoteIds = expandedNoteIds,
            columnWidthDp = columnWidthDp,
            pageHeightDp = pageHeightDp,
            narrowPortrait = narrowPortrait,
            anchorBlockId = anchorBlockId,
            anchorCharOffset = anchorCharOffset,
            measurer = measurer,
            leftGutterScale = leftGutterScale,
            checkActive = { ctx.ensureActive() },
        )
    }

    internal fun paginateFullBookSync(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        calibrated: CalibratedPageMetrics,
        bookNotes: List<NoteEntity>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        pageHeightDp: Float,
        narrowPortrait: Boolean,
        anchorBlockId: Int,
        anchorCharOffset: Int = 0,
        measurer: PageBlockMeasurer? = null,
        leftGutterScale: Float = 1f,
        checkActive: () -> Unit = {},
    ): PaginatedBookResult {
        val visible = visibleBlocks(content, settings)
        if (visible.isEmpty()) return PaginatedBookResult(emptyList(), 0, true)

        val activeMeasurer = measurer ?: FallbackPageMeasurer(calibrated)
        val isPsalmBook = content.book.code == PSALMS_BOOK_CODE
        val firstByChapter = firstContentBlockIdsByChapter(visible)
        val psalmHeadingByChapter = psalmHeadingBlockIdsByChapter(content.book, visible)
        val notesByChapter = bookNotes.groupBy { it.chapterNumber }
        val gutterDp = (if (narrowPortrait) 20f else 26f) * leftGutterScale.coerceIn(1f, 1.45f) +
            (if (narrowPortrait) 20f else 24f)
        val pageBudget = (pageHeightDp - 4f).coerceAtLeast(160f)
        val gridDp = metrics.baselineStepDp.value

        val pages = ArrayList<BookPage>()
        var currentSlices = ArrayList<PageSlice>()
        var used = activeMeasurer.measureBookHeaderHeightDp(content.book, settings, metrics, columnWidthDp)
        var pageStartsBook = true

        fun flushPage() {
            if (currentSlices.isNotEmpty()) {
                pages.add(createPage(pages.size, currentSlices, showBookHeader = pageStartsBook, content = content))
                currentSlices = ArrayList()
                used = 0f
                pageStartsBook = false
            }
        }

        for (i in visible.indices) {
            if ((i and 15) == 0) checkActive()
            val b = visible[i]
            val prev = visible.getOrNull(i - 1)
            val next = visible.getOrNull(i + 1)
            val isFirstOfCh = firstByChapter[b.chapterNumber] == b.id
            val blockHasPsalmHeading = psalmHeadingByChapter[b.chapterNumber] == b.id
            val blockPsalmH = if (blockHasPsalmHeading) {
                psalmChapterHeadingHeightDp(
                    isAfterBookDivision = isPsalmHeadingAfterBookOrDivisionHeader(b.chapterNumber, prev),
                    metrics = metrics,
                )
            } else 0f

            val structH = estimateStructuralHeightDp(
                block = b,
                prevBlock = prev,
                nextBlock = next,
                showPsalmHeading = blockHasPsalmHeading,
                settings = settings,
                metrics = metrics,
                calibrated = calibrated,
                columnWidthDp = columnWidthDp,
                gutterDp = gutterDp,
            )
            if (structH != null) {
                if (currentSlices.isEmpty() && b.style == "b") continue
                val totalStructH = structH + blockPsalmH
                val keepWithNext = if ((b.style in HEADING_STYLES || blockHasPsalmHeading) && totalStructH > 0f) gridDp * 2f else 0f
                if (currentSlices.isNotEmpty() && used + totalStructH + keepWithNext > pageBudget) {
                    flushPage()
                    if (b.style == "b") continue
                }
                currentSlices.add(PageSlice(b, precedingBlock = prev))
                used += totalStructH
                continue
            }

            val notesH = estimateNotesHeightDp(b, content, notesByChapter, expandedNoteIds, calibrated, columnWidthDp, gutterDp)
            val canSlice = b.style in SLICABLE_STYLES && b.text.length > 60
            var sliceOffset = 0
            var guard = 0

            while (sliceOffset < b.text.length && guard++ < 40) {
                val isCont = sliceOffset > 0
                val showPsalmHeading = !isCont && blockHasPsalmHeading
                val psalmH = if (showPsalmHeading) blockPsalmH else 0f
                val (topP, botP) = blockPaddingDp(b, prev, next, isPsalmBook, isFirstOfCh, showPsalmHeading, isCont, gridDp)
                val measured = measureSlice(
                    block = b,
                    sliceStart = sliceOffset,
                    prevBlock = prev,
                    isFirstOfChapter = isFirstOfCh,
                    content = content,
                    settings = settings,
                    metrics = metrics,
                    measurer = activeMeasurer,
                    columnWidthDp = columnWidthDp,
                    gutterDp = gutterDp,
                )
                val fullNeed = psalmH + measured.totalHeightDp + topP + botP + notesH
                val psalmKeepWithNext = if (showPsalmHeading && currentSlices.isNotEmpty()) {
                    if (b.style == "d") gridDp * 2f else gridDp
                } else 0f

                if (used + fullNeed + psalmKeepWithNext <= pageBudget) {
                    currentSlices.add(PageSlice(b, sliceOffset, b.text.length, isCont, precedingBlock = prev))
                    used += fullNeed
                    break
                }

                if (canSlice && measured.lineCount >= 4) {
                    val availForLines = pageBudget - used - topP - psalmH
                    val maxFitLines = countFittingLines(measured.lineBottomsDp, availForLines)
                    val chosenLines = chooseSafeSplitLines(
                        maxFitLines = maxFitLines,
                        totalRemainingLines = measured.lineCount,
                        allowSingleOnEmptyPage = currentSlices.isEmpty(),
                    )
                    if (chosenLines != null && chosenLines in 1 until measured.lineCount) {
                        val cutChar = measured.lineEndOffsets[chosenLines - 1].coerceIn(sliceOffset + 1, b.text.length)
                        currentSlices.add(PageSlice(b, sliceOffset, cutChar, isCont, precedingBlock = prev))
                        flushPage()
                        var nextStart = cutChar
                        while (nextStart < b.text.length && b.text[nextStart].isWhitespace()) nextStart++
                        sliceOffset = nextStart
                        continue
                    }
                }

                if (currentSlices.isNotEmpty()) {
                    flushPage()
                } else {
                    currentSlices.add(PageSlice(b, sliceOffset, b.text.length, isCont, precedingBlock = prev))
                    flushPage()
                    break
                }
            }
        }
        flushPage()

        val anchoredIdx = findAnchoredPageIndex(pages, anchorBlockId, anchorCharOffset)

        return PaginatedBookResult(
            pages = pages,
            anchoredPageIndex = anchoredIdx,
            isFullBookComplete = true,
        )
    }

    /**
     * Resolves the exact page index containing `(anchorBlockId, anchorCharOffset)` across a paginated book.
     */
    fun findAnchoredPageIndex(
        pages: List<BookPage>,
        anchorBlockId: Int,
        anchorCharOffset: Int = 0,
    ): Int {
        if (pages.isEmpty()) return 0
        return pages.indexOfFirst { p ->
            p.slices.any { s ->
                s.block.id == anchorBlockId &&
                    (anchorCharOffset <= 0 || anchorCharOffset in s.charStart..s.charEnd)
            }
        }.takeIf { it >= 0 }
            ?: pages.indexOfFirst { p -> p.slices.any { it.block.id == anchorBlockId } }.takeIf { it >= 0 }
            ?: 0
    }

    private fun countFittingLines(lineBottomsDp: FloatArray, availableDp: Float): Int {
        if (availableDp <= 0f) return 0
        var count = 0
        for (bot in lineBottomsDp) {
            if (bot <= availableDp) count++ else break
        }
        return count
    }

    /**
     * Enforces classic book widow & orphan line rules:
     * - Never leave fewer than 2 lines at the bottom of the current page (orphan guard).
     * - Never push a lone 1-line tail onto the top of the next page (widow guard).
     */
    internal fun chooseSafeSplitLines(
        maxFitLines: Int,
        totalRemainingLines: Int,
        allowSingleOnEmptyPage: Boolean,
    ): Int? {
        if (maxFitLines < 2) {
            return if (allowSingleOnEmptyPage && maxFitLines == 1 && totalRemainingLines >= 3) 1 else null
        }
        if (maxFitLines >= totalRemainingLines) return totalRemainingLines
        val tailLines = totalRemainingLines - maxFitLines
        return if (tailLines == 1) {
            if (maxFitLines - 1 >= 2) maxFitLines - 1 else null
        } else {
            maxFitLines
        }
    }

    /**
     * Computes exact slice-aware visible verse range `(startChapter:startVerse .. endChapter:endVerse)`
     * by checking [VerseSegmentEntity] overlaps with each slice's `[charStart, charEnd)` (Item #7).
     */
    private fun createPage(
        index: Int,
        slices: List<PageSlice>,
        showBookHeader: Boolean,
        content: BookContent,
    ): BookPage {
        var startCh: Int? = null
        var startV: Int? = null
        var endCh: Int? = null
        var endV: Int? = null

        for (slice in slices) {
            val segs = content.segmentsByBlock[slice.block.id].orEmpty()
            val overlapping = if (segs.isNotEmpty()) {
                segs.filter { seg -> seg.endChar > slice.charStart && seg.startChar < slice.charEnd }
            } else {
                emptyList()
            }
            if (overlapping.isNotEmpty()) {
                val firstSeg = overlapping.first()
                val lastSeg = overlapping.last()
                if (startCh == null) {
                    startCh = slice.block.chapterNumber
                    startV = firstSeg.verseNumber
                }
                endCh = slice.block.chapterNumber
                endV = lastSeg.verseNumber
            } else if (slice.block.startVerse != null) {
                if (startCh == null) {
                    startCh = slice.block.chapterNumber
                    startV = slice.block.startVerse
                }
                endCh = slice.block.chapterNumber
                endV = slice.block.endVerse ?: slice.block.startVerse
            }
        }

        val fallbackFirst = slices.first().block
        val fallbackLast = slices.last().block
        return BookPage(
            pageIndex = index,
            slices = slices,
            startChapter = startCh ?: fallbackFirst.chapterNumber,
            startVerse = startV ?: (fallbackFirst.startVerse ?: 1),
            endChapter = endCh ?: fallbackLast.chapterNumber,
            endVerse = endV ?: (fallbackLast.endVerse ?: fallbackLast.startVerse ?: 1),
            showBookHeader = showBookHeader,
        )
    }
}
