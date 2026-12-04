package com.bsbapp.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.ui.theme.BsbFonts
import kotlin.math.floor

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
        val ends = computeGreedyWrappedLineEnds(block.text, sliceStart, rawEnd, cpl, firstLineBonus)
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
 * Simulates exact greedy word-wrapped lines for [text] from [startChar] to [endChar],
 * returning the end character index (exclusive) of each visual line.
 */
internal fun computeGreedyWrappedLineEnds(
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
