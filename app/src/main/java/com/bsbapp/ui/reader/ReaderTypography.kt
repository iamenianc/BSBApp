package com.bsbapp.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReaderBounds
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.ui.theme.BsbFonts
import kotlin.math.ceil

internal const val LARGE_PRINT_THRESHOLD_SP = 24f
internal const val BEZEL_DEAD_ZONE_DP = 16f

internal const val INDENT_TAPER_START_SP = 18f
internal const val INDENT_MAX_BASE_DP = 21f
internal const val INDENT_COLUMN_WIDTH_RATIO = 0.068f

internal const val POETRY_STEP_MAX_DP = 28f
internal const val POETRY_STEP_COLUMN_WIDTH_RATIO = 0.10f

internal const val DROP_NUMERAL_LINE1_GAP_FACTOR = 0.30f
internal const val DROP_NUMERAL_REST_GAP_FACTOR = 0.34f

internal const val MARGIN_NUMERAL_SIZE_FACTOR = 1.05f
internal const val MARGIN_NUMERAL_END_GAP_DP = 9f

/**
 * Computes how far a margin chapter numeral overflows past [leftGutterDp] when its left edge
 * is kept inside the gutter (never pushed off-screen). When > 0, the opening paragraph's
 * first line is indented by this amount so the numeral sits cleanly to the left of line 1
 * without shifting any gutters.
 */
internal fun computeMarginNumeralOverflowDp(
    chapterNumber: Int,
    effectiveSp: Float,
    leftGutterDp: Float,
    extraStartIndentDp: Float = 0f,
): Float {
    val digits = chapterNumber.toString().length
    val numeralWidthDp = digits * (effectiveSp * MARGIN_NUMERAL_SIZE_FACTOR) * 0.58f
    val rawOverflow = (numeralWidthDp + MARGIN_NUMERAL_END_GAP_DP - leftGutterDp).coerceAtLeast(0f)
    return (rawOverflow - extraStartIndentDp).coerceAtLeast(0f)
}

internal val PROSE_BLOCK_STYLES = setOf("p", "pmo", "nb")
internal val HEADING_BLOCK_STYLES = setOf("s1", "s2", "ms", "mr", "qa")
internal val SLICABLE_BLOCK_STYLES = setOf("p", "pmo", "nb", "pi", "li1", "li2")
internal val POETRY_OR_LIST_BLOCK_STYLES = setOf("q1", "q2", "qr", "li1", "li2")
internal val NON_OPENING_BLOCK_STYLES = setOf("b", "ms", "mr", "qa", "d")
internal val SUBHEAD_OR_STRUCTURAL_BLOCK_STYLES = setOf("s1", "s2", "ms", "mr", "d", "qa", "b")

internal fun containsHebrew(text: String): Boolean = text.any { it in '\u0590'..'\u05FF' }

/**
 * Shared typography metrics derived from ReaderSettings and Android fontScale.
 * Enforces Graceful Degradation Thresholds at effectiveSp >= 24sp (Design Rule 2),
 * viewport-responsive margins + dedicated foot margin, river-safe justification gating,
 * and exact fontScale-aware baseline-grid vertical rhythm (Design Rule 4).
 */
data class ReaderTypographyMetrics(
    val fontSizeSp: Float,
    val effectiveSp: Float,
    val lineHeightSp: Float,
    val baselineStepDp: Dp,
    val isLargePrintMode: Boolean,
    val allowJustification: Boolean,
    val allowTwoPageSpread: Boolean,
    val maxMeasureDp: Dp,
    val outerHorizontalMarginDp: Dp = 16.dp,
    val footMarginDp: Dp = 26.dp,
    val actualColumnTextWidthDp: Dp = 320.dp,
    val estimatedCharsPerLine: Float = 55f,
)

internal data class ReaderGutterWidths(
    val leftDp: Float,
    val rightDp: Float,
) {
    val totalDp: Float get() = leftDp + rightDp
}

internal fun computeGutterWidthsDp(
    narrowPortraitGutters: Boolean,
    fontScale: Float = 1f,
): ReaderGutterWidths {
    val gutterScale = fontScale.coerceIn(1f, 1.45f)
    val leftDp = (if (narrowPortraitGutters) 20f else 26f) * gutterScale
    val rightDp = if (narrowPortraitGutters) 20f else 24f
    return ReaderGutterWidths(leftDp = leftDp, rightDp = rightDp)
}

internal fun fontAverageWidthFactor(choice: FontChoice): Float = when (choice) {
    FontChoice.EB_GARAMOND -> 0.44f
    FontChoice.ALEGREYA -> 0.45f
    FontChoice.SOURCE_SERIF_4 -> 0.47f
    FontChoice.SPECTRAL -> 0.47f
    FontChoice.LITERATA -> 0.49f
    FontChoice.ATKINSON_HYPERLEGIBLE -> 0.54f
}

internal fun snapToBaselineGridDp(rawDp: Float, baselineStepDp: Float): Float {
    if (baselineStepDp <= 0.1f) return rawDp
    return ceil((rawDp / baselineStepDp).toDouble()).toFloat() * baselineStepDp
}

internal fun computeLandscapeMeasureDp(
    availableWidthDp: Float,
    landscapeWidthFraction: Float,
    isCompactLandscape: Boolean,
): Float {
    val railReserve = if (isCompactLandscape) COMPACT_LANDSCAPE_TOTAL_IDLE_RAIL_WIDTH.value else 0f
    val usableW = (availableWidthDp - railReserve).coerceAtLeast(240f)
    val clampedFraction = landscapeWidthFraction.coerceIn(
        ReaderBounds.MIN_LANDSCAPE_WIDTH_FRACTION,
        ReaderBounds.MAX_LANDSCAPE_WIDTH_FRACTION,
    )
    return (usableW * clampedFraction).coerceIn(minOf(280f, usableW), usableW)
}

@Composable
fun rememberReaderTypographyMetrics(
    settings: ReaderSettings,
    availableWidthDp: Dp,
    availableHeightDp: Dp,
    isCompactLandscape: Boolean = false,
): ReaderTypographyMetrics {
    val density = LocalDensity.current
    val fontScale = density.fontScale
    return remember(
        settings.fontChoice,
        settings.fontSizeSp,
        settings.lineHeightMultiplier,
        settings.marginScale,
        settings.landscapeWidthFraction,
        settings.justifyText,
        fontScale,
        availableWidthDp,
        availableHeightDp,
        isCompactLandscape,
    ) {
        val effectiveSp = settings.fontSizeSp * fontScale
        val isLargePrint = effectiveSp >= LARGE_PRINT_THRESHOLD_SP // Rule 2 threshold
        val lineHeightSp = settings.fontSizeSp * settings.lineHeightMultiplier
        val baselineStepDp = with(density) { lineHeightSp.sp.toDp() }

        val baseOuterMargin = (availableWidthDp.value * 0.055f).coerceIn(14f, 36f)
        val maxOuterMargin = minOf(availableWidthDp.value * 0.24f, 108f).coerceAtLeast(16f)
        val outerHorizontalMarginDp = if (isCompactLandscape) {
            ((settings.marginScale - ReaderBounds.MIN_MARGIN_SCALE).coerceAtLeast(0f) * 6f)
                .coerceIn(0f, 14f).dp
        } else {
            (baseOuterMargin * settings.marginScale).coerceIn(0f, maxOuterMargin).dp
        }
        val footMarginDp = if (isCompactLandscape) {
            6.dp
        } else {
            (26f * settings.marginScale.coerceIn(0.65f, 1.55f)).coerceIn(20f, 52f).dp
        }

        val widthFactor = fontAverageWidthFactor(settings.fontChoice)
        val narrowGutters = availableWidthDp < 400.dp
        val guttersDp = computeGutterWidthsDp(narrowGutters, fontScale = 1f).totalDp

        val halfColTextW = ((availableWidthDp.value - 2f * outerHorizontalMarginDp.value - 24f) / 2f - guttersDp)
            .coerceAtLeast(100f)
        val halfColChars = halfColTextW / (effectiveSp * widthFactor).coerceAtLeast(4f)
        val allowSpread = !isLargePrint &&
            !isCompactLandscape &&
            availableWidthDp >= 640.dp &&
            availableHeightDp >= 500.dp &&
            halfColChars >= 42f

        val isLandscapeSingleColumn = !allowSpread &&
            availableWidthDp > availableHeightDp &&
            availableWidthDp >= 520.dp

        val targetMeasureDp = when {
            isLandscapeSingleColumn -> computeLandscapeMeasureDp(
                availableWidthDp = availableWidthDp.value,
                landscapeWidthFraction = settings.landscapeWidthFraction,
                isCompactLandscape = isCompactLandscape,
            ).dp
            availableWidthDp < 600.dp -> availableWidthDp
            isLargePrint -> (effectiveSp * 24f).dp.coerceIn(480.dp, 560.dp)
            else -> (effectiveSp * 33f).dp.coerceIn(480.dp, 640.dp)
        }

        val railReserveDp = if (isCompactLandscape) COMPACT_LANDSCAPE_TOTAL_IDLE_RAIL_WIDTH.value else 0f
        val usableSingleColWidthDp = (availableWidthDp.value - railReserveDp).coerceAtLeast(240f)
        val actualColTextW = if (allowSpread) {
            minOf(halfColTextW, targetMeasureDp.value - guttersDp).coerceAtLeast(120f)
        } else {
            (minOf(usableSingleColWidthDp - 2f * outerHorizontalMarginDp.value, targetMeasureDp.value) - guttersDp)
                .coerceAtLeast(120f)
        }
        val estimatedCharsPerLine = actualColTextW / (effectiveSp * widthFactor).coerceAtLeast(4f)
        val allowJustify = settings.justifyText && !isLargePrint && estimatedCharsPerLine >= 45f

        ReaderTypographyMetrics(
            fontSizeSp = settings.fontSizeSp,
            effectiveSp = effectiveSp,
            lineHeightSp = lineHeightSp,
            baselineStepDp = baselineStepDp,
            isLargePrintMode = isLargePrint,
            allowJustification = allowJustify,
            allowTwoPageSpread = allowSpread,
            maxMeasureDp = targetMeasureDp,
            outerHorizontalMarginDp = outerHorizontalMarginDp,
            footMarginDp = footMarginDp,
            actualColumnTextWidthDp = actualColTextW.dp,
            estimatedCharsPerLine = estimatedCharsPerLine,
        )
    }
}

/**
 * Single-source-of-truth filter removing parallel reference blocks, hidden section headings,
 * and redundant stanza breaks (`b`) immediately following a Psalm superscription (`d`, which
 * already provides its own `0.5 × grid` bottom spacing).
 */
internal fun filterVisibleBlocks(
    blocks: List<BlockEntity>,
    showSectionHeadings: Boolean,
): List<BlockEntity> {
    val result = ArrayList<BlockEntity>(blocks.size)
    for (b in blocks) {
        if (b.isParallelRef == 1) continue
        if (b.isHeading == 1 && !showSectionHeadings) continue
        if (b.style == "b" && result.lastOrNull()?.style == "d") continue
        result.add(b)
    }
    return result
}

/**
 * Maps each chapter number to the first visible scripture content block id eligible to carry
 * the chapter numeral (skipping headings, parallel refs, stanza breaks, Psalm divisions/superscriptions).
 */
internal fun firstContentBlockIdsByChapter(visibleBlocks: List<BlockEntity>): Map<Int, Int> {
    val map = HashMap<Int, Int>()
    for (b in visibleBlocks) {
        if (b.isHeading == 0 && b.isParallelRef == 0 && b.style !in NON_OPENING_BLOCK_STYLES && b.text.isNotBlank()) {
            map.putIfAbsent(b.chapterNumber, b.id)
        }
    }
    return map
}

internal fun isPrecededByProseParagraph(
    block: BlockEntity,
    prevBlock: BlockEntity?,
    isContinuationSlice: Boolean,
): Boolean {
    if (isContinuationSlice || prevBlock == null) return false
    val prevIsSubhead = prevBlock.style in SUBHEAD_OR_STRUCTURAL_BLOCK_STYLES || prevBlock.isHeading == 1
    return !prevIsSubhead &&
        prevBlock.chapterNumber == block.chapterNumber &&
        prevBlock.style in PROSE_BLOCK_STYLES
}

/**
 * Shared USX paragraph TextStyle builder used by BOTH [ScriptureParagraphBlock] and [BookPaginator]
 * so pagination measurement and rendered typography never drift.
 */
internal fun buildScriptureBlockTextStyle(
    block: BlockEntity,
    prevBlock: BlockEntity?,
    isFirstContentBlockOfChapter: Boolean,
    isContinuationSlice: Boolean,
    hasLeadWrap: Boolean,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics,
    inkColor: Color = Color.Unspecified,
    secondaryInkColor: Color = Color.Unspecified,
    marginNumeralOverflowDp: Float = 0f,
): TextStyle {
    val fontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = settings.fontSizeSp)
    val bodyFeatures = BsbFonts.bodyFeatureSettings(settings.fontChoice)
    val lineHeight = metrics.lineHeightSp.sp
    val baseLineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val basePlatformStyle = PlatformTextStyle(includeFontPadding = false)
    val fs = settings.fontSizeSp
    val indentUnitDp = computeIndentUnitDp(metrics)
    val poetryStepDp = computePoetryStepDp(metrics)
    val fontScale = metrics.effectiveFontScale
    fun indentSp(dpValue: Float): TextUnit = (dpValue / fontScale).sp

    val prevWasProse = isPrecededByProseParagraph(block, prevBlock, isContinuationSlice)
    // Strict classical prose rule (Item #3): indent ONLY consecutive prose paragraphs;
    // ALWAYS flush-left directly beneath subheads, book titles, chapter openings, or poetry.
    val shouldFirstLineIndent = !isContinuationSlice &&
        block.style == "p" &&
        prevWasProse &&
        !hasLeadWrap &&
        !isFirstContentBlockOfChapter &&
        block.continuesFromPrevChapter == 0

    val balancedLineBreak = LineBreak(
        strategy = LineBreak.Strategy.Balanced,
        strictness = LineBreak.Strictness.Normal,
        wordBreak = LineBreak.WordBreak.Default,
    )
    val baseStyle = when (block.style) {
        "q1" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = fs.sp,
            lineHeight = lineHeight,
            color = inkColor,
            lineBreak = balancedLineBreak,
            textIndent = TextIndent(firstLine = 0.sp, restLine = indentSp(poetryStepDp)),
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = bodyFeatures,
        )
        "q2" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = fs.sp,
            lineHeight = lineHeight,
            color = inkColor,
            lineBreak = balancedLineBreak,
            textIndent = TextIndent(
                firstLine = indentSp(poetryStepDp),
                restLine = indentSp(poetryStepDp * 1.50f),
            ),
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
            color = secondaryInkColor,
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
            color = secondaryInkColor,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
        )
        "pc" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = (fs * 0.94f).sp,
            letterSpacing = 0.08.em,
            lineHeight = lineHeight,
            lineBreak = balancedLineBreak,
            color = inkColor,
            textAlign = TextAlign.Center,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
        )
        "li1", "li2" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = fs.sp,
            lineHeight = lineHeight,
            color = inkColor,
            lineBreak = LineBreak.Paragraph,
            textIndent = TextIndent(firstLine = 0.sp, restLine = indentSp(indentUnitDp * 0.85f)),
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = bodyFeatures,
        )
        "pmo", "pi" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = fs.sp,
            lineHeight = lineHeight,
            color = inkColor,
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
            color = inkColor,
            textAlign = if (metrics.allowJustification) TextAlign.Justify else TextAlign.Start,
            hyphens = if (metrics.allowJustification) Hyphens.Auto else Hyphens.None,
            lineBreak = LineBreak.Paragraph,
            textIndent = if (shouldFirstLineIndent) TextIndent(firstLine = indentSp(indentUnitDp * 1.50f)) else TextIndent.None,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = bodyFeatures,
        )
    }
    if (marginNumeralOverflowDp <= 0f) return baseStyle
    val existingIndent = baseStyle.textIndent ?: TextIndent.None
    val minFirstLine = indentSp(marginNumeralOverflowDp)
    val firstLine = if (existingIndent.firstLine.isSp && existingIndent.firstLine.value > minFirstLine.value) {
        existingIndent.firstLine
    } else {
        minFirstLine
    }
    return baseStyle.copy(textIndent = TextIndent(firstLine = firstLine, restLine = existingIndent.restLine))
}

/**
 * Shared vertical padding (topDp, bottomDp) for editorial section headings (`s1`, `s2`, `s3`),
 * used by BOTH [ScriptureParagraphBlock] and [BookPaginator] so layout and pagination stay in sync.
 * Headings already carry body `lineHeight` half-leading, so tighter padding keeps each heading
 * visually attached to the section it introduces rather than floating in excess whitespace.
 */
internal fun computeEditorialHeadingPaddingDp(
    block: BlockEntity,
    prevBlock: BlockEntity?,
    showPsalmHeading: Boolean,
    gridDp: Float,
): Pair<Float, Float> {
    val top = when {
        showPsalmHeading -> 0f
        prevBlock == null -> 0f
        block.style == "s1" -> gridDp * 0.55f
        else -> gridDp * 0.35f
    }
    val bottom = gridDp * 0.15f
    return top to bottom
}

/**
 * Shared baseline-grid vertical padding (topDp, bottomDp) used by BOTH [ScriptureParagraphBlock]
 * and [BookPaginator]:
 * - Consecutive indented prose paragraphs: 0.dp top + 0.dp bottom (indent-only signaling!)
 * - New chapter: 1.0 × grid (suppressed when an editorial heading already opened the chapter)
 * - Prose <-> poetry/list transitions: 0.5 × grid top + 0.5 × grid bottom (sum = 1.0 × grid)
 */
internal fun computeBlockVerticalPaddingDp(
    block: BlockEntity,
    prevBlock: BlockEntity?,
    nextBlock: BlockEntity?,
    isPsalmBook: Boolean,
    isFirstContentBlockOfChapter: Boolean,
    showPsalmChapterHeading: Boolean,
    isContinuationSlice: Boolean,
    gridDp: Float,
): Pair<Float, Float> {
    if (isContinuationSlice) return 0f to 0f
    val halfGrid = gridDp * 0.5f
    val prevWasHeading = prevBlock?.isHeading == 1
    val prevWasProse = isPrecededByProseParagraph(block, prevBlock, isContinuationSlice = false)
    val isPoetryOrList = block.style in POETRY_OR_LIST_BLOCK_STYLES
    val prevWasPoetryOrList = prevBlock?.style in POETRY_OR_LIST_BLOCK_STYLES
    val nextIsPoetryOrList = nextBlock?.style in POETRY_OR_LIST_BLOCK_STYLES

    val top = when {
        showPsalmChapterHeading -> 0f
        prevWasHeading -> 0f
        !isPsalmBook && isFirstContentBlockOfChapter && block.chapterNumber > 1 && block.continuesFromPrevChapter == 0 -> gridDp
        block.style == "d" -> halfGrid
        block.style == "pc" -> halfGrid
        isPoetryOrList && prevWasProse -> halfGrid
        block.style == "p" && prevWasPoetryOrList -> halfGrid
        else -> 0f
    }
    val bottom = when {
        block.style == "d" -> halfGrid
        block.style == "pc" -> halfGrid
        block.style in PROSE_BLOCK_STYLES && nextIsPoetryOrList -> halfGrid
        isPoetryOrList && nextBlock?.style in PROSE_BLOCK_STYLES -> halfGrid
        else -> 0f
    }
    return top to bottom
}

internal val ReaderTypographyMetrics.effectiveFontScale: Float
    get() = if (fontSizeSp > 0.1f) (effectiveSp / fontSizeSp).coerceAtLeast(0.5f) else 1f

/**
 * Computes the effective horizontal indentation unit (in dp) for poetry, list, embedded-letter,
 * and consecutive-prose indents:
 * - Scales 1:1 with [ReaderTypographyMetrics.effectiveSp] up to 18 sp for classic book proportions.
 * - Tapers gently above 18 sp and caps by both 21 dp and 6.8% of [ReaderTypographyMetrics.actualColumnTextWidthDp]
 *   so Large-Print mode, narrow portrait columns, and high system fontScale never starve wrapped lines.
 */
internal fun computeIndentUnitDp(metrics: ReaderTypographyMetrics): Float {
    val eff = metrics.effectiveSp.coerceAtLeast(8f)
    val tapered = if (eff <= INDENT_TAPER_START_SP) {
        eff
    } else {
        (INDENT_TAPER_START_SP + (eff - INDENT_TAPER_START_SP) * 0.15f)
            .coerceAtMost(INDENT_MAX_BASE_DP)
    }
    val colCap = (metrics.actualColumnTextWidthDp.value * INDENT_COLUMN_WIDTH_RATIO)
        .coerceIn(10f, INDENT_MAX_BASE_DP)
    return minOf(tapered, colCap)
}

/**
 * Computes the poetry step (in dp) for flush-left `q1` / indented `q2` two-stop hierarchy:
 * - Scales 1:1 with [ReaderTypographyMetrics.effectiveSp] up to [POETRY_STEP_MAX_DP] (28 dp),
 *   capped at 10% of [ReaderTypographyMetrics.actualColumnTextWidthDp] so large-print lines
 *   stay legible while preserving clear `q1` vs `q2` separation.
 */
internal fun computePoetryStepDp(metrics: ReaderTypographyMetrics): Float {
    val eff = metrics.effectiveSp.coerceAtLeast(8f)
    val colCap = (metrics.actualColumnTextWidthDp.value * POETRY_STEP_COLUMN_WIDTH_RATIO)
        .coerceIn(12f, POETRY_STEP_MAX_DP)
    return minOf(eff, colCap)
}

/**
 * Shared extra start indent in dp for embedded letters and list blocks.
 * Poetry (`q1`/`q2`) sits flush-left (`0f`) and uses [computePoetryStepDp] for its two-stop
 * `q1` / `q2` / turnover hierarchy. Stripped on drop-numeral openings so ink aligns flush
 * with the left prose margin.
 */
internal fun computeBlockExtraStartIndentDp(
    style: String,
    metrics: ReaderTypographyMetrics,
    hasLeadWrap: Boolean,
): Float {
    if (hasLeadWrap) return 0f
    val indentUnit = computeIndentUnitDp(metrics)
    return when (style) {
        "pmo", "pi" -> indentUnit * 0.72f
        "li1" -> indentUnit * 0.55f
        "li2" -> indentUnit * 1.00f
        else -> 0f
    }
}
