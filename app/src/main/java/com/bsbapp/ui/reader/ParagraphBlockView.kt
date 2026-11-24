package com.bsbapp.ui.reader

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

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
    val allowDropNumerals: Boolean,
    val allowTwoPageSpread: Boolean,
    val maxMeasureDp: Dp,
    val outerHorizontalMarginDp: Dp = 16.dp,
    val footMarginDp: Dp = 26.dp,
    val actualColumnTextWidthDp: Dp = 320.dp,
    val estimatedCharsPerLine: Float = 55f,
)

internal fun fontAverageWidthFactor(choice: FontChoice): Float = when (choice) {
    FontChoice.EB_GARAMOND -> 0.44f
    FontChoice.LITERATA -> 0.49f
    FontChoice.ATKINSON_HYPERLEGIBLE -> 0.54f
}

internal fun snapToBaselineGridDp(rawDp: Float, baselineStepDp: Float): Float {
    if (baselineStepDp <= 0.1f) return rawDp
    return ceil((rawDp / baselineStepDp).toDouble()).toFloat() * baselineStepDp
}

@Composable
fun rememberReaderTypographyMetrics(
    settings: ReaderSettings,
    availableWidthDp: Dp,
    availableHeightDp: Dp,
): ReaderTypographyMetrics {
    val density = LocalDensity.current
    val fontScale = density.fontScale
    return remember(
        settings.fontChoice,
        settings.fontSizeSp,
        settings.lineHeightMultiplier,
        settings.marginScale,
        settings.justifyText,
        fontScale,
        availableWidthDp,
        availableHeightDp,
    ) {
        val effectiveSp = settings.fontSizeSp * fontScale
        val isLargePrint = effectiveSp >= 24f // Rule 2 threshold
        val lineHeightSp = settings.fontSizeSp * settings.lineHeightMultiplier
        val baselineStepDp = with(density) { lineHeightSp.sp.toDp() }

        val baseOuterMargin = (availableWidthDp.value * 0.055f).coerceIn(14f, 36f)
        val maxOuterMargin = minOf(availableWidthDp.value * 0.24f, 108f).coerceAtLeast(16f)
        val outerHorizontalMarginDp = (baseOuterMargin * settings.marginScale).coerceIn(4f, maxOuterMargin).dp
        val footMarginDp = (26f * settings.marginScale.coerceIn(0.65f, 1.55f)).coerceIn(20f, 52f).dp

        val targetMeasureDp = if (isLargePrint) {
            (effectiveSp * 24f).dp.coerceIn(280.dp, 560.dp)
        } else {
            (effectiveSp * 33f).dp.coerceIn(330.dp, 640.dp)
        }

        val widthFactor = fontAverageWidthFactor(settings.fontChoice)
        val narrowGutters = availableWidthDp < 400.dp
        val guttersDp = if (narrowGutters) 40f else 50f

        val halfColTextW = ((availableWidthDp.value - 2f * outerHorizontalMarginDp.value - 24f) / 2f - guttersDp)
            .coerceAtLeast(100f)
        val halfColChars = halfColTextW / (effectiveSp * widthFactor).coerceAtLeast(4f)
        val allowSpread = !isLargePrint &&
            availableWidthDp >= 640.dp &&
            availableHeightDp >= 500.dp &&
            halfColChars >= 42f

        val actualColTextW = if (allowSpread) {
            minOf(halfColTextW, targetMeasureDp.value - guttersDp).coerceAtLeast(120f)
        } else {
            (minOf(availableWidthDp.value - 2f * outerHorizontalMarginDp.value, targetMeasureDp.value) - guttersDp)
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
            allowDropNumerals = !isLargePrint,
            allowTwoPageSpread = allowSpread,
            maxMeasureDp = targetMeasureDp,
            outerHorizontalMarginDp = outerHorizontalMarginDp,
            footMarginDp = footMarginDp,
            actualColumnTextWidthDp = actualColTextW.dp,
            estimatedCharsPerLine = estimatedCharsPerLine,
        )
    }
}

data class ResolvedBookTitle(
    val eyebrow: String?,
    val mainTitle: String,
)

private val NUMBERED_HISTORY_BOOKS = setOf("1SA", "2SA", "1KI", "2KI", "1CH", "2CH")
private val SELF_CONTAINED_MT2_BOOKS = setOf("ACT", "REV")

/**
 * Deterministic title hierarchy resolver for all 66 USX books (Item #2):
 * - Epistles & Gospels (`2PE`, `MAT`, `ROM`, `ECC`, `SNG`, etc.): eyebrow = `mt2` lead-in
 *   ("The Second Letter of"), mainTitle = `mt1` climax ("Peter").
 * - 1–2 Samuel / Kings / Chronicles: `eyebrow = null`, `mainTitle = book.name` ("1 Samuel").
 * - Acts & Revelation: `eyebrow = null`, `mainTitle = mt2` ("The Acts of the Apostles").
 * - Single-title books (`GEN`, `PSA`, `ISA`, etc.): `eyebrow = null`, `mainTitle = book.name`.
 */
fun resolveBookTitleHeader(book: BookEntity): ResolvedBookTitle {
    val mt1 = book.mt1.trim()
    val mt2 = book.mt2.trim()
    return when {
        book.code in NUMBERED_HISTORY_BOOKS -> ResolvedBookTitle(
            eyebrow = null,
            mainTitle = book.name,
        )
        book.code in SELF_CONTAINED_MT2_BOOKS -> ResolvedBookTitle(
            eyebrow = null,
            mainTitle = mt2.ifEmpty { book.name },
        )
        mt1.isNotEmpty() && mt2.isNotEmpty() -> ResolvedBookTitle(
            eyebrow = mt2,
            mainTitle = mt1,
        )
        else -> ResolvedBookTitle(
            eyebrow = null,
            mainTitle = book.name,
        )
    }
}

@Composable
fun BookTitleHeader(
    book: BookEntity,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics? = null,
    modifier: Modifier = Modifier,
) {
    val resolved = remember(book.id, book.code, book.name, book.mt1, book.mt2) {
        resolveBookTitleHeader(book)
    }
    BookTitleHeaderRaw(
        bookName = resolved.mainTitle,
        subtitle = resolved.eyebrow,
        settings = settings,
        metrics = metrics,
        modifier = modifier,
    )
}

/**
 * Proportionally scaled editorial book title header with Literata Display optical sizing
 * (`opsz = 42` display / `opsz = 10` eyebrow) and baseline-grid height snapping so facing
 * Verso and Recto pages lock horizontally across spreads.
 */
@Composable
fun BookTitleHeaderRaw(
    bookName: String,
    subtitle: String? = null,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val displayFontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = 42f)
    val microFontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = 10f)
    val scale = (settings.fontSizeSp / 17.5f).coerceIn(0.82f, 1.55f)

    val rawEstimateDp = (24f * scale) + (20f * scale) +
        (if (!subtitle.isNullOrEmpty()) 10.5f * scale * 1.45f + 6f * scale else 0f) +
        (settings.fontSizeSp * 1.55f * 1.25f) + (26f * scale)
    val snappedMinHeightDp = if (metrics != null && !metrics.isLargePrintMode) {
        snapToBaselineGridDp(rawEstimateDp, metrics.baselineStepDp.value).dp
    } else {
        0.dp
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (snappedMinHeightDp > 0.dp) Modifier.defaultMinSize(minHeight = snappedMinHeightDp) else Modifier)
            .padding(top = (22f * scale).dp, bottom = (18f * scale).dp, start = 20.dp, end = 20.dp)
            .semantics { heading() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (!subtitle.isNullOrEmpty()) {
            BasicText(
                text = subtitle.uppercase(),
                style = TextStyle(
                    fontFamily = microFontFamily,
                    fontSize = (10.5f * scale).coerceIn(9.5f, 15f).sp,
                    letterSpacing = 0.22.em,
                    color = palette.inkSecondary,
                    textAlign = TextAlign.Center,
                    lineBreak = LineBreak.Heading,
                ),
            )
            Spacer(Modifier.height((6f * scale).dp))
        }
        BasicText(
            text = bookName,
            style = TextStyle(
                fontFamily = displayFontFamily,
                fontSize = (settings.fontSizeSp * 1.55f).sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.03.em,
                color = palette.ink,
                textAlign = TextAlign.Center,
                lineBreak = LineBreak.Heading,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
        Spacer(Modifier.height((10f * scale).dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.width((32f * scale).dp).height(0.75.dp).background(palette.hairline))
            BasicText(
                text = "  ✦  ",
                style = TextStyle(
                    fontFamily = microFontFamily,
                    fontSize = (10f * scale).coerceIn(9f, 14f).sp,
                    color = palette.accent.copy(alpha = 0.72f),
                ),
            )
            Box(Modifier.width((32f * scale).dp).height(0.75.dp).background(palette.hairline))
        }
    }
}

internal const val PSALMS_BOOK_CODE = "PSA"
internal const val DROP_NUMERAL_WRAP_LINES = 2

enum class ChapterMarkerMode {
    NONE,
    MARGIN_NUMERAL,
    DROP_NUMERAL,
}

/**
 * Returns true for Psalm Book I–V division headers (`ms`, `mr`, and range `d` with `startVerse == null`,
 * e.g., `"Psalms 1–41"`), which precede the individual `"PSALM X"` heading line.
 */
internal fun isPsalmBookDivisionBlock(block: BlockEntity): Boolean =
    block.style == "ms" || block.style == "mr" || (block.style == "d" && block.startVerse == null)

internal fun isPsalmHeadingAfterBookOrDivisionHeader(
    chapterNumber: Int,
    previousBlock: BlockEntity?,
): Boolean = (previousBlock != null && isPsalmBookDivisionBlock(previousBlock)) ||
    (chapterNumber == 1 && previousBlock == null)

/**
 * Canonical small-caps heading text introducing each chapter in the Psalms (e.g., `"PSALM 96"`).
 */
fun formatPsalmChapterHeadingText(chapterNumber: Int): String = "PSALM $chapterNumber"

/**
 * Maps each Psalm chapter number to the first visible non-division block that should render
 * the small-caps `"PSALM X"` heading immediately above it. Returns an empty map for non-Psalms books.
 */
fun psalmHeadingBlockIdsByChapter(
    book: BookEntity,
    visibleBlocks: List<BlockEntity>,
): Map<Int, Int> {
    if (book.code != PSALMS_BOOK_CODE) return emptyMap()
    val map = HashMap<Int, Int>()
    for (b in visibleBlocks) {
        if (b.isParallelRef == 1) continue
        if (b.style == "b") continue
        if (isPsalmBookDivisionBlock(b)) continue
        if (b.text.isBlank()) continue
        map.putIfAbsent(b.chapterNumber, b.id)
    }
    return map
}

/**
 * Resolves chapter-numeral presentation for a block:
 * - Letter drop caps on words are strictly banned everywhere in the app.
 * - Drop-cap styling is restricted exclusively to chapter numerals in multi-chapter books
 *   outside the Psalms (`PSA`), suspended in Large-Print mode (`>= 24sp`) and on mid-sentence
 *   chapter continuations.
 * - Psalms use a dedicated small-caps heading line (`"PSALM X"`) instead of margin or drop numerals.
 * - Single-chapter books omit chapter numerals.
 */
private val NON_DROP_NUMERAL_STYLES = setOf("q1", "q2", "qr", "li1", "li2")

fun resolveChapterNumeralMode(
    bookCode: String,
    chapterCount: Int,
    continuesFromPrevChapter: Boolean,
    isFirstContentBlockOfChapter: Boolean,
    isContinuationSlice: Boolean,
    charSliceStart: Int,
    chapterNumeralStyle: ChapterNumeralStyle,
    allowDropNumerals: Boolean,
    blockStyle: String = "p",
): ChapterMarkerMode {
    if (bookCode == PSALMS_BOOK_CODE) return ChapterMarkerMode.NONE
    if (chapterCount <= 1) return ChapterMarkerMode.NONE
    if (isContinuationSlice || charSliceStart != 0 || !isFirstContentBlockOfChapter) {
        return ChapterMarkerMode.NONE
    }
    return if (
        chapterNumeralStyle == ChapterNumeralStyle.DROP &&
        allowDropNumerals &&
        !continuesFromPrevChapter &&
        blockStyle !in NON_DROP_NUMERAL_STYLES
    ) {
        ChapterMarkerMode.DROP_NUMERAL
    } else {
        ChapterMarkerMode.MARGIN_NUMERAL
    }
}

/**
 * Exact baseline-grid height (in dp) of [PsalmChapterHeading]:
 * - After a Book I–V division header (or at book start): `0.5g + 1.0g + 0.5g = 2.0 * grid`.
 * - Standard inter-Psalm transition: `1.5g + 1.0g + 0.5g = 3.0 * grid`.
 */
internal fun psalmChapterHeadingHeightDp(
    isAfterBookDivision: Boolean,
    metrics: ReaderTypographyMetrics,
): Float {
    val grid = metrics.baselineStepDp.value
    val topPad = if (isAfterBookDivision) grid * 0.5f else grid * 1.5f
    val botPad = grid * 0.5f
    return topPad + grid + botPad
}

/**
 * Quiet small-caps chapter heading line introducing each chapter in the Book of Psalms
 * (e.g., `"PSALM 96"`), locked to the vertical baseline grid and rendered with true OpenType
 * small caps (`c2sc`) on Literata / EB Garamond and optically compensated scaled caps on Atkinson.
 */
@Composable
fun PsalmChapterHeading(
    chapterNumber: Int,
    isAfterBookDivision: Boolean,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics,
    leftGutterW: Dp,
    rightGutterW: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = settings.fontSizeSp)
    val supportsSmcp = BsbFonts.supportsSmallCapsFeature(settings.fontChoice)
    val grid = metrics.baselineStepDp
    val topPad = if (isAfterBookDivision) grid * 0.5f else grid * 1.5f
    val botPad = grid * 0.5f

    BasicText(
        text = formatPsalmChapterHeadingText(chapterNumber),
        style = TextStyle(
            fontFamily = fontFamily,
            fontSize = if (supportsSmcp) settings.fontSizeSp.sp else (settings.fontSizeSp * 0.82f).sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = if (supportsSmcp) 0.14.em else 0.16.em,
            lineHeight = metrics.lineHeightSp.sp,
            lineBreak = LineBreak.Heading,
            color = palette.accent,
            fontFeatureSettings = if (supportsSmcp) {
                BsbFonts.smallCapsFromCapsFeatureSettings(settings.fontChoice)
            } else {
                BsbFonts.liningNumeralFeatureSettings(settings.fontChoice)
            },
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(start = leftGutterW, end = rightGutterW, top = topPad, bottom = botPad)
            .semantics {
                heading()
                contentDescription = "Psalm $chapterNumber"
            },
    )
}

private data class LineAlignedMarginCue(
    val lineIndex: Int,
    val centerYPx: Float,
    val verseNumber: Int,
    val hasFootnote: Boolean,
    val hasCrossRef: Boolean,
    val hasNote: Boolean,
)

/**
 * Unified geometry facade supporting BOTH standard full-width blocks AND two-part
 * wrap-around Drop Chapter Numeral blocks so hit-testing, left-gutter highlight bars,
 * right-gutter typographic sigla, and on-canvas selection handles align to exact pixel lines!
 */
internal data class BlockTextGeometry(
    val topLayout: TextLayoutResult,
    val topLineCount: Int,
    val topHeightPx: Float,
    val topIndentPx: Float,
    val bottomLayout: TextLayoutResult? = null,
    val bottomStartOffset: Int = Int.MAX_VALUE,
    val totalLength: Int = topLayout.layoutInput.text.length,
) {
    fun offsetForPosition(pos: Offset): Int {
        if (bottomLayout != null && pos.y >= topHeightPx) {
            val local = bottomLayout.getOffsetForPosition(Offset(pos.x, pos.y - topHeightPx))
            return (bottomStartOffset + local).coerceIn(0, totalLength)
        }
        val adjX = (pos.x - topIndentPx).coerceAtLeast(0f)
        val raw = topLayout.getOffsetForPosition(Offset(adjX, pos.y.coerceAtLeast(0f)))
        return raw.coerceIn(0, (bottomStartOffset - 1).coerceAtLeast(0).coerceAtMost(totalLength))
    }

    fun lineTop(renderedOffset: Int): Float {
        if (bottomLayout != null && renderedOffset >= bottomStartOffset) {
            val local = (renderedOffset - bottomStartOffset).coerceIn(0, (bottomLayout.layoutInput.text.length - 1).coerceAtLeast(0))
            val line = bottomLayout.getLineForOffset(local).coerceIn(0, bottomLayout.lineCount - 1)
            return topHeightPx + bottomLayout.getLineTop(line)
        }
        val clamped = renderedOffset.coerceIn(0, (topLayout.layoutInput.text.length - 1).coerceAtLeast(0))
        val line = topLayout.getLineForOffset(clamped).coerceIn(0, (topLineCount - 1).coerceAtLeast(0))
        return topLayout.getLineTop(line)
    }

    fun lineBottom(renderedOffset: Int): Float {
        if (bottomLayout != null && renderedOffset >= bottomStartOffset) {
            val local = (renderedOffset - bottomStartOffset).coerceIn(0, (bottomLayout.layoutInput.text.length - 1).coerceAtLeast(0))
            val line = bottomLayout.getLineForOffset(local).coerceIn(0, bottomLayout.lineCount - 1)
            return topHeightPx + bottomLayout.getLineBottom(line)
        }
        val clamped = renderedOffset.coerceIn(0, (topLayout.layoutInput.text.length - 1).coerceAtLeast(0))
        val line = topLayout.getLineForOffset(clamped).coerceIn(0, (topLineCount - 1).coerceAtLeast(0))
        return topLayout.getLineBottom(line)
    }

    fun globalLineIndex(renderedOffset: Int): Int {
        if (bottomLayout != null && renderedOffset >= bottomStartOffset) {
            val local = (renderedOffset - bottomStartOffset).coerceIn(0, (bottomLayout.layoutInput.text.length - 1).coerceAtLeast(0))
            return topLineCount + bottomLayout.getLineForOffset(local).coerceIn(0, bottomLayout.lineCount - 1)
        }
        val clamped = renderedOffset.coerceIn(0, (topLayout.layoutInput.text.length - 1).coerceAtLeast(0))
        return topLayout.getLineForOffset(clamped).coerceIn(0, (topLineCount - 1).coerceAtLeast(0))
    }

    fun charStartHandle(renderedOffset: Int): Triple<Float, Float, Float>? {
        if (totalLength == 0) return null
        if (renderedOffset >= bottomStartOffset) {
            val bl = bottomLayout ?: return null
            val maxI = (bl.layoutInput.text.length - 1).coerceAtLeast(0)
            val box = bl.getBoundingBox((renderedOffset - bottomStartOffset).coerceIn(0, maxI))
            return Triple(box.left, topHeightPx + box.top, topHeightPx + box.bottom)
        }
        val maxI = (topLayout.layoutInput.text.length - 1).coerceAtLeast(0)
        val box = topLayout.getBoundingBox(renderedOffset.coerceIn(0, maxI))
        return Triple(topIndentPx + box.left, box.top, box.bottom)
    }

    fun charEndHandle(renderedOffsetInclusive: Int): Triple<Float, Float, Float>? {
        if (totalLength == 0) return null
        if (renderedOffsetInclusive >= bottomStartOffset) {
            val bl = bottomLayout ?: return null
            val maxI = (bl.layoutInput.text.length - 1).coerceAtLeast(0)
            val box = bl.getBoundingBox((renderedOffsetInclusive - bottomStartOffset).coerceIn(0, maxI))
            return Triple(box.right, topHeightPx + box.top, topHeightPx + box.bottom)
        }
        val maxI = (topLayout.layoutInput.text.length - 1).coerceAtLeast(0)
        val box = topLayout.getBoundingBox(renderedOffsetInclusive.coerceIn(0, maxI))
        return Triple(topIndentPx + box.right, box.top, box.bottom)
    }
}

/**
 * Viewport-global horizontal bounds of the paginated canvas for unified bezel rejection
 * and left/right edge-tap evaluation (Item 2).
 */
data class PaginatedTapViewport(
    val rootLeftPx: Float = 0f,
    val widthPx: Float = 0f,
)

/**
 * Evaluates bezel-rejection (outer dead zone) and left/right pagination tap zones (0..22% and 78..100%)
 * in viewport-global X coordinates.
 *
 * Returns:
 * - `null` if the tap falls inside the bezel dead zone (must be ignored)
 * - `-1` for left page-turn zone
 * - `+1` for right page-turn zone
 * - `0` for center reading zone
 */
internal fun evaluatePaginationTapZone(
    rootTapX: Float,
    viewportRootLeft: Float,
    viewportWidthPx: Float,
    bezelDeadZonePx: Float,
    allowLeftEdge: Boolean = true,
    allowRightEdge: Boolean = true,
): Int? {
    if (viewportWidthPx <= 0f) return 0
    val localX = rootTapX - viewportRootLeft
    if (localX < bezelDeadZonePx || localX > viewportWidthPx - bezelDeadZonePx) {
        return null
    }
    val frac = localX / viewportWidthPx
    return when {
        allowLeftEdge && frac < 0.22f -> -1
        allowRightEdge && frac > 0.78f -> 1
        else -> 0
    }
}

/**
 * Shared reader-level coordinate registry of currently visible blocks' LayoutCoordinates,
 * BlockTextGeometry, and BuiltBlockText offset maps (Items 9 & 11).
 */
class ReaderBlockLayoutRegistry {
    private data class Entry(
        val block: BlockEntity,
        val coordinates: LayoutCoordinates?,
        val geometry: BlockTextGeometry?,
        val builtText: BuiltBlockText,
    )

    private val entries = LinkedHashMap<String, Entry>()

    internal fun update(
        key: String,
        block: BlockEntity,
        coordinates: LayoutCoordinates?,
        geometry: BlockTextGeometry?,
        builtText: BuiltBlockText,
    ) {
        entries[key] = Entry(block, coordinates, geometry, builtText)
    }

    fun remove(key: String) {
        entries.remove(key)
    }

    fun clear() {
        entries.clear()
    }

    fun hitTest(rootPosition: Offset): Pair<BlockEntity, Int>? {
        var bestEntry: Entry? = null
        var bestDistY = Float.MAX_VALUE

        for (entry in entries.values) {
            val coords = entry.coordinates ?: continue
            if (!coords.isAttached) continue
            if (entry.geometry == null) continue

            val topLeft = coords.positionInRoot()
            val top = topLeft.y
            val bottom = top + coords.size.height.toFloat()
            val distY = when {
                rootPosition.y < top -> top - rootPosition.y
                rootPosition.y > bottom -> rootPosition.y - bottom
                else -> 0f
            }
            if (distY < bestDistY) {
                bestDistY = distY
                bestEntry = entry
                if (distY == 0f) break
            }
        }

        val target = bestEntry ?: return null
        val coords = target.coordinates ?: return null
        val geom = target.geometry ?: return null
        val local = rootPosition - coords.positionInRoot()
        val clampedLocal = Offset(
            x = local.x.coerceIn(0f, coords.size.width.toFloat().coerceAtLeast(1f)),
            y = local.y.coerceIn(0f, coords.size.height.toFloat().coerceAtLeast(1f)),
        )
        val renderedOff = geom.offsetForPosition(clampedLocal)
        val rawOff = target.builtText.rawOffsetFor(renderedOff)
        return target.block to rawOff
    }
}

/**
 * Renders a single USX paragraph block (or mid-paragraph paginated slice) with:
 * - Quiet margin numerals or wrap-around numeric Drop Chapter Numerals (never letter drop caps),
 *   and small-caps `"PSALM X"` chapter heading lines in the Book of Psalms
 * - Typographic right-margin sigla († / ‡ / note nib), rounded left highlight bars,
 *   and quiet full-height editorial inline margin notes (Polish #2)
 * - Harmonized poetic indents, LineBreak.Heading/Balanced, and paired Psalm 119 א · ALEPH lockup (Polish #3)
 * - Real Long-Press + Cross-Block Drag selection & interactive on-canvas selection handles (Polish #6 + Items 9, 11)
 */
@Composable
fun ScriptureParagraphBlock(
    block: BlockEntity,
    previousBlock: BlockEntity?,
    nextBlock: BlockEntity? = null,
    bookContent: BookContent,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics,
    highlights: List<HighlightEntity>,
    notes: List<NoteEntity>,
    expandedNoteIds: Set<Long>,
    activeSelection: ActiveWordSelection?,
    arrivalHighlightVerse: Pair<Int, Int>?,
    narrowPortraitGutters: Boolean,
    isFirstContentBlockOfChapter: Boolean,
    showPsalmChapterHeading: Boolean = false,
    onVerseTapped: (BlockEntity, Int) -> Unit,
    onWordLongPressed: (BlockEntity, Int) -> Unit,
    onDragSelectRange: (BlockEntity, Int, Int) -> Unit,
    onOpenReferences: (BlockEntity, Int?) -> Unit,
    onToggleNoteExpanded: (Long) -> Unit,
    onEditNote: (NoteEntity) -> Unit,
    onPaginationEdgeTap: ((Int) -> Unit)? = null,
    allowLeftEdgeTap: Boolean = true,
    allowRightEdgeTap: Boolean = true,
    charSliceStart: Int = 0,
    charSliceEnd: Int = block.text.length,
    isContinuationSlice: Boolean = false,
    paginatedViewport: PaginatedTapViewport? = null,
    isScrollInProgress: () -> Boolean = { false },
    layoutRegistry: ReaderBlockLayoutRegistry? = null,
    onCrossBlockDragSelect: ((BlockEntity, Int, BlockEntity, Int) -> Unit)? = null,
    onDragStartHandle: ((BlockEntity, Int) -> Unit)? = null,
    onDragEndHandle: ((BlockEntity, Int) -> Unit)? = null,
    hasHighlightAt: ((BlockEntity, Int) -> Boolean)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = settings.fontSizeSp)
    val bodyFeatures = BsbFonts.bodyFeatureSettings(settings.fontChoice)
    val haptics = LocalHapticFeedback.current
    val instantCut = LocalInstantCutMotion.current
    val density = LocalDensity.current
    val grid = metrics.baselineStepDp
    val halfGrid = grid * 0.5f
    val gutterScale = density.fontScale.coerceIn(1f, 1.45f)
    val leftGutterW = (if (narrowPortraitGutters) 20f else 26f).let { (it * gutterScale).dp }
    val rightGutterW = if (narrowPortraitGutters) 20.dp else 24.dp
    val isPsalmBook = bookContent.book.code == PSALMS_BOOK_CODE
    val activePsalmHeading = showPsalmChapterHeading && isPsalmBook && !isContinuationSlice && charSliceStart == 0
    val isAfterPsalmBookDiv = isPsalmHeadingAfterBookOrDivisionHeader(block.chapterNumber, previousBlock)

    if (block.isParallelRef == 1) return

    // Editorial headings (s1, s2): hidden visually by default per Rule 6, preserved in Accessibility Tree
    if (block.isHeading == 1) {
        if (!settings.showSectionHeadings) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.dp)
                    .semantics {
                        heading()
                        contentDescription = block.text
                    }
            )
            return
        }
        val topPad = if (activePsalmHeading) 0.dp else if (block.style == "s1") grid else halfGrid
        val botPad = halfGrid
        Column(modifier = modifier.fillMaxWidth()) {
            if (activePsalmHeading) {
                PsalmChapterHeading(
                    chapterNumber = block.chapterNumber,
                    isAfterBookDivision = isAfterPsalmBookDiv,
                    settings = settings,
                    metrics = metrics,
                    leftGutterW = leftGutterW,
                    rightGutterW = rightGutterW,
                )
            }
            BasicText(
                text = block.text,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = if (block.style == "s1") (settings.fontSizeSp * 0.96f).sp else (settings.fontSizeSp * 0.88f).sp,
                    fontWeight = if (block.style == "s1") FontWeight.SemiBold else FontWeight.Medium,
                    fontStyle = if (block.style == "s2") FontStyle.Italic else FontStyle.Normal,
                    lineHeight = metrics.lineHeightSp.sp,
                    lineBreak = LineBreak.Heading,
                    color = palette.inkSecondary,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = leftGutterW, end = rightGutterW, top = topPad, bottom = botPad)
                    .semantics { heading() },
            )
        }
        return
    }

    if (block.style == "b") {
        Spacer(modifier = modifier.height(grid))
        return
    }

    if (block.style == "ms" || block.style == "mr") {
        val snappedMinH = if (!metrics.isLargePrintMode) grid * 3f else 0.dp
        Column(
            modifier = modifier
                .fillMaxWidth()
                .then(if (snappedMinH > 0.dp) Modifier.defaultMinSize(minHeight = snappedMinH) else Modifier)
                .padding(top = grid, bottom = halfGrid, start = leftGutterW, end = rightGutterW)
                .semantics { heading() },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (block.style == "ms") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(24.dp).height(0.75.dp).background(palette.hairline))
                    BasicText(text = "  ❦  ", style = TextStyle(fontSize = 11.sp, color = palette.accent.copy(alpha = 0.7f)))
                    Box(Modifier.width(24.dp).height(0.75.dp).background(palette.hairline))
                }
                Spacer(Modifier.height(6.dp))
            }
            BasicText(
                text = block.text,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = if (block.style == "ms") (settings.fontSizeSp * 0.9f).sp else (settings.fontSizeSp * 0.86f).sp,
                    fontWeight = if (block.style == "ms") FontWeight.Medium else FontWeight.Normal,
                    fontStyle = if (block.style == "mr") FontStyle.Italic else FontStyle.Normal,
                    letterSpacing = if (block.style == "ms") 0.18.em else 0.01.em,
                    lineHeight = metrics.lineHeightSp.sp,
                    lineBreak = LineBreak.Heading,
                    color = palette.inkSecondary,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
        }
        return
    }

    // Psalm 119 unified acrostic lockup (א · ALEPH) snapped to baseline grid
    if (block.style == "qa") {
        val isHebrew = block.text.any { it in '\u0590'..'\u05FF' }
        val prevWasHebrewQa = previousBlock?.style == "qa" && previousBlock.text.any { it in '\u0590'..'\u05FF' }
        if (!isHebrew && prevWasHebrewQa) {
            return
        }
        val pairedLatin = if (isHebrew && nextBlock?.style == "qa" && nextBlock.text.none { it in '\u0590'..'\u05FF' }) {
            nextBlock.text.trim()
        } else {
            null
        }
        val qaMinH = if (!metrics.isLargePrintMode) grid * 2f else 0.dp
        Column(modifier = modifier.fillMaxWidth()) {
            if (activePsalmHeading) {
                PsalmChapterHeading(
                    chapterNumber = block.chapterNumber,
                    isAfterBookDivision = isAfterPsalmBookDiv,
                    settings = settings,
                    metrics = metrics,
                    leftGutterW = leftGutterW,
                    rightGutterW = rightGutterW,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (qaMinH > 0.dp) Modifier.defaultMinSize(minHeight = qaMinH) else Modifier)
                    .padding(start = leftGutterW, end = rightGutterW, top = halfGrid, bottom = halfGrid)
                    .semantics {
                        heading()
                        contentDescription = if (pairedLatin != null) "${block.text} $pairedLatin" else block.text
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(18.dp).height(0.75.dp).background(palette.hairline))
                Spacer(Modifier.width(10.dp))
                BasicText(
                    text = block.text.trim(),
                    style = TextStyle(
                        fontFamily = if (isHebrew) BsbFonts.frankRuhlHebrew else fontFamily,
                        fontSize = if (isHebrew) (settings.fontSizeSp * 1.42f).sp else (settings.fontSizeSp * 0.80f).sp,
                        letterSpacing = if (isHebrew) 0.em else 0.20.em,
                        color = if (isHebrew) palette.accent else palette.inkSecondary,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
                if (pairedLatin != null) {
                    BasicText(
                        text = "  ·  ",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = (settings.fontSizeSp * 0.82f).sp,
                            color = palette.inkMuted,
                        ),
                    )
                    BasicText(
                        text = pairedLatin.uppercase(),
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = (settings.fontSizeSp * 0.78f).sp,
                            letterSpacing = 0.22.em,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkSecondary,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(Modifier.width(18.dp).height(0.75.dp).background(palette.hairline))
            }
        }
        return
    }

    val segments = bookContent.segmentsByBlock[block.id].orEmpty()
    val inlineSpans = bookContent.spansByBlock[block.id].orEmpty()
    val blockFootnotes = bookContent.footnotesByBlock[block.id].orEmpty()
    val blockCrossRefs = bookContent.crossRefsByBlock[block.id].orEmpty()
    val isLastSliceOfBlock = charSliceEnd >= block.text.length
    val blockNotes = remember(notes, block.id, block.chapterNumber, block.startVerse, block.endVerse, isLastSliceOfBlock) {
        if (!isLastSliceOfBlock) return@remember emptyList()
        val sv = block.startVerse ?: return@remember emptyList()
        val ev = block.endVerse ?: sv
        notes.filter { note ->
            note.chapterNumber == block.chapterNumber &&
                note.startVerse in sv..ev &&
                (bookContent.lastContentBlockIdByVerse[block.chapterNumber to note.startVerse]?.let { it == block.id } ?: true)
        }
    }

    val chapterMarkerMode = resolveChapterNumeralMode(
        bookCode = bookContent.book.code,
        chapterCount = bookContent.book.chapterCount,
        continuesFromPrevChapter = block.continuesFromPrevChapter != 0,
        isFirstContentBlockOfChapter = isFirstContentBlockOfChapter,
        isContinuationSlice = isContinuationSlice,
        charSliceStart = charSliceStart,
        chapterNumeralStyle = settings.chapterNumeralStyle,
        allowDropNumerals = metrics.allowDropNumerals,
        blockStyle = block.style,
    )
    val showChapterDropNumeral = chapterMarkerMode == ChapterMarkerMode.DROP_NUMERAL
    val showMarginChapterNumeral = chapterMarkerMode == ChapterMarkerMode.MARGIN_NUMERAL

    val selectionForBlock = activeSelection?.takeIf { it.chapterNumber == block.chapterNumber }
    val arrivalForBlock = arrivalHighlightVerse?.takeIf { it.first == block.chapterNumber }

    val builtText = remember(
        block.id,
        charSliceStart,
        charSliceEnd,
        highlights,
        palette.theme,
        settings.fontChoice,
        settings.redLetterEnabled,
        settings.showVerseNumbers,
        selectionForBlock,
        arrivalForBlock,
    ) {
        ScriptureAnnotatedBuilder.buildBlockText(
            block = block,
            segments = segments,
            segmentCountByVerse = bookContent.segmentCountByVerse,
            inlineSpans = inlineSpans,
            highlights = highlights,
            palette = palette,
            fontChoice = settings.fontChoice,
            redLetterEnabled = settings.redLetterEnabled,
            showVerseNumbers = settings.showVerseNumbers,
            activeSelection = selectionForBlock,
            arrivalHighlightVerse = arrivalForBlock,
            sliceStart = charSliceStart,
            sliceEnd = charSliceEnd,
            segmentWordOffset = { bookContent.wordOffsetForSegment(it) },
        )
    }

    val prevIsVisibleSubheadOrStructural = previousBlock != null && (
        previousBlock.style in setOf("s1", "s2", "ms", "mr", "d", "qa", "b") ||
            previousBlock.isHeading == 1
        )
    val prevWasProse = !isContinuationSlice &&
        previousBlock != null &&
        !prevIsVisibleSubheadOrStructural &&
        previousBlock.chapterNumber == block.chapterNumber &&
        previousBlock.style in setOf("p", "pmo", "nb")

    // Strict classical prose rule (Item #3): indent ONLY consecutive prose paragraphs;
    // ALWAYS flush-left directly beneath subheads, book titles, chapter openings, or poetry.
    val shouldFirstLineIndent = !isContinuationSlice &&
        block.style == "p" &&
        prevWasProse &&
        !showChapterDropNumeral &&
        !isFirstContentBlockOfChapter &&
        block.continuesFromPrevChapter == 0

    val lineHeight = metrics.lineHeightSp.sp
    val baseLineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val basePlatformStyle = PlatformTextStyle(includeFontPadding = false)
    val fs = settings.fontSizeSp

    val balancedLineBreak = LineBreak(
        strategy = LineBreak.Strategy.Balanced,
        strictness = LineBreak.Strictness.Normal,
        wordBreak = LineBreak.WordBreak.Default,
    )
    val textStyle = when (block.style) {
        "q1" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = fs.sp,
            lineHeight = lineHeight,
            color = palette.ink,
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
            color = palette.ink,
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
            color = palette.inkSecondary,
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
            color = palette.inkSecondary,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
        )
        "pc" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = (fs * 0.94f).sp,
            letterSpacing = 0.08.em,
            lineHeight = lineHeight,
            lineBreak = balancedLineBreak,
            color = palette.ink,
            textAlign = TextAlign.Center,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
        )
        "li1" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = fs.sp,
            lineHeight = lineHeight,
            color = palette.ink,
            lineBreak = LineBreak.Paragraph,
            textIndent = TextIndent(firstLine = 0.sp, restLine = (fs * 0.85f).sp),
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = bodyFeatures,
        )
        "li2" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = fs.sp,
            lineHeight = lineHeight,
            color = palette.ink,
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
            color = palette.ink,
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
            color = palette.ink,
            textAlign = if (metrics.allowJustification) TextAlign.Justify else TextAlign.Start,
            hyphens = if (metrics.allowJustification) Hyphens.Auto else Hyphens.None,
            lineBreak = LineBreak.Paragraph,
            textIndent = if (shouldFirstLineIndent) TextIndent(firstLine = (fs * 1.50f).sp) else TextIndent.None,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = bodyFeatures,
        )
    }

    // Shared Baseline-Grid Vertical Rhythm (Items #3 & #4):
    // - Consecutive indented prose paragraphs: 0.dp top + 0.dp bottom (indent-only signaling!)
    // - New chapter: 1.0 × grid
    // - Prose <-> poetry/list transitions: 0.5 × grid top + 0.5 × grid bottom (sum = 1.0 × grid)
    val isPoetryOrList = block.style in setOf("q1", "q2", "qr", "li1", "li2")
    val prevWasPoetryOrList = previousBlock?.style in setOf("q1", "q2", "qr", "li1", "li2")
    val nextIsPoetryOrList = nextBlock?.style in setOf("q1", "q2", "qr", "li1", "li2")

    val topPadding = when {
        isContinuationSlice -> 0.dp
        activePsalmHeading -> 0.dp
        !isPsalmBook && isFirstContentBlockOfChapter && block.chapterNumber > 1 && block.continuesFromPrevChapter == 0 -> grid
        block.style == "d" -> halfGrid
        block.style == "pc" -> halfGrid
        isPoetryOrList && prevWasProse -> halfGrid
        block.style == "p" && prevWasPoetryOrList -> halfGrid
        else -> 0.dp
    }
    val bottomPadding = when {
        isContinuationSlice -> 0.dp
        block.style == "d" -> halfGrid
        block.style == "pc" -> halfGrid
        block.style in setOf("p", "pmo", "nb") && nextIsPoetryOrList -> halfGrid
        isPoetryOrList && nextBlock?.style in setOf("p", "pmo", "nb") -> halfGrid
        else -> 0.dp
    }
    val rawExtraStartIndent = when (block.style) {
        "q1", "q2" -> (fs * 0.45f).dp
        "pmo", "pi" -> (fs * 0.72f).dp
        "li1" -> (fs * 0.55f).dp
        "li2" -> (fs * 1.00f).dp
        else -> 0.dp
    }
    // Strip extraStartIndent on drop-numeral openings so ink aligns flush with left prose margin!
    val extraStartIndent = if (showChapterDropNumeral) 0.dp else rawExtraStartIndent

    val hasAnyMarginCue = blockFootnotes.isNotEmpty() || blockCrossRefs.isNotEmpty()
    var textGeometry by remember(block.id, charSliceStart, charSliceEnd, builtText.annotated) {
        mutableStateOf<BlockTextGeometry?>(null)
    }

    // Line-aligned right-gutter sigla with >= 18dp vertical collision de-duplication (Polish #2)
    val minCueGapPx = with(density) { 18.dp.toPx() }
    val lineCues: List<LineAlignedMarginCue> = remember(
        textGeometry,
        blockFootnotes,
        blockCrossRefs,
        blockNotes,
        charSliceStart,
        charSliceEnd,
    ) {
        val geom = textGeometry ?: return@remember emptyList()
        if (builtText.annotated.isEmpty()) return@remember emptyList()
        val byLine = LinkedHashMap<Int, LineAlignedMarginCue>()

        fun addCue(rawChar: Int, verseNum: Int, fn: Boolean, xr: Boolean, nt: Boolean) {
            val renderedOff = builtText.renderedOffsetForRaw(rawChar) ?: return
            val clampedOff = renderedOff.coerceIn(0, (builtText.annotated.length - 1).coerceAtLeast(0))
            val line = geom.globalLineIndex(clampedOff)
            val centerY = (geom.lineTop(clampedOff) + geom.lineBottom(clampedOff)) * 0.5f
            val prevCue = byLine[line]
            byLine[line] = if (prevCue == null) {
                LineAlignedMarginCue(line, centerY, verseNum, fn, xr, nt)
            } else {
                prevCue.copy(
                    hasFootnote = prevCue.hasFootnote || fn,
                    hasCrossRef = prevCue.hasCrossRef || xr,
                    hasNote = prevCue.hasNote || nt,
                )
            }
        }

        for (fn in blockFootnotes) {
            addCue(fn.anchorChar, fn.verseNumber, fn = true, xr = false, nt = false)
        }
        for (xr in blockCrossRefs) {
            val segStart = segments.firstOrNull { it.verseNumber == xr.sourceVerse }?.startChar ?: charSliceStart
            addCue(segStart, xr.sourceVerse, fn = false, xr = true, nt = false)
        }
        for (nt in blockNotes) {
            val segStart = segments.firstOrNull { it.verseNumber == nt.startVerse }?.startChar ?: charSliceStart
            addCue(segStart, nt.startVerse, fn = false, xr = false, nt = true)
        }

        // De-duplicate vertically overlapping cues on tight adjacent lines
        val sorted = byLine.values.sortedBy { it.centerYPx }
        val deduped = ArrayList<LineAlignedMarginCue>(sorted.size)
        for (cue in sorted) {
            val last = deduped.lastOrNull()
            if (last != null && abs(cue.centerYPx - last.centerYPx) < minCueGapPx) {
                deduped[deduped.lastIndex] = last.copy(
                    hasFootnote = last.hasFootnote || cue.hasFootnote,
                    hasCrossRef = last.hasCrossRef || cue.hasCrossRef,
                    hasNote = last.hasNote || cue.hasNote,
                )
            } else {
                deduped.add(cue)
            }
        }
        deduped
    }

    val a11yActions = remember(block.id, hasAnyMarginCue, blockNotes.size) {
        buildList {
            add(CustomAccessibilityAction("Peek verse reference") { onVerseTapped(block, charSliceStart); true })
            if (hasAnyMarginCue) {
                add(CustomAccessibilityAction("Open footnotes and cross-references") { onOpenReferences(block, null); true })
            }
            add(CustomAccessibilityAction("Highlight or add note") { onWordLongPressed(block, charSliceStart); true })
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = topPadding, bottom = bottomPadding)
    ) {
        if (activePsalmHeading) {
            PsalmChapterHeading(
                chapterNumber = block.chapterNumber,
                isAfterBookDivision = isAfterPsalmBookDiv,
                settings = settings,
                metrics = metrics,
                leftGutterW = leftGutterW,
                rightGutterW = rightGutterW,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.Top,
        ) {
            // Left margin gutter: Quiet baseline-locked Chapter Numeral + Rounded-cap Multi-Highlight Margin Bars
            Box(
                modifier = Modifier
                    .width(leftGutterW)
                    .fillMaxHeight()
                    .drawBehind {
                        val geom = textGeometry
                        val bars = builtText.marginBarSpans
                        if (geom != null && bars.isNotEmpty() && builtText.annotated.isNotEmpty()) {
                            val maxIdx = (builtText.annotated.length - 1).coerceAtLeast(0)
                            val usedLanes = ArrayList<Triple<Float, Float, Int>>()
                            for (bar in bars) {
                                val topY = (geom.lineTop(bar.renderedStart.coerceIn(0, maxIdx)) + 3.dp.toPx())
                                    .coerceIn(2.dp.toPx(), size.height)
                                val botY = (geom.lineBottom((bar.renderedEnd - 1).coerceIn(0, maxIdx)) - 3.dp.toPx())
                                    .coerceIn(topY + 4f, (size.height - 2.dp.toPx()).coerceAtLeast(topY + 4f))
                                var lane = 0
                                while (usedLanes.any { it.third == lane && it.first < botY && it.second > topY }) {
                                    lane++
                                }
                                usedLanes.add(Triple(topY, botY, lane))
                                val xPos = (size.width - 7.dp.toPx() - lane * 4.5.dp.toPx()).coerceAtLeast(4.dp.toPx())
                                val alpha = if (lane == 0) 0.86f else 0.66f
                                drawLine(
                                    color = palette.highlightFor(bar.colorKey).pen.copy(alpha = alpha),
                                    start = Offset(xPos, topY),
                                    end = Offset(xPos, botY),
                                    strokeWidth = 2.6.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                    },
            ) {
                if (showMarginChapterNumeral) {
                    val baselineY = textGeometry?.topLayout?.let { tl ->
                        if (tl.lineCount > 0) tl.getLineBaseline(0) else null
                    }
                    // Keep margin numeral crisp on a single line even at 180%-200% fontScale (never stacks digits or double-scales!)
                    val targetNumDp = (settings.fontSizeSp * 0.72f).coerceIn(11f, 17f) * density.fontScale.coerceIn(1f, 1.25f)
                    val numFontSizeSp = targetNumDp / density.fontScale.coerceAtLeast(1f)
                    val numOffsetYPx = if (baselineY != null) {
                        (baselineY - with(density) { numFontSizeSp.sp.toPx() } * 0.82f).roundToInt().coerceAtLeast(0)
                    } else {
                        0
                    }
                    BasicText(
                        text = block.chapterNumber.toString(),
                        maxLines = 1,
                        softWrap = false,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = numFontSizeSp.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent,
                            fontFeatureSettings = BsbFonts.liningNumeralFeatureSettings(settings.fontChoice),
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 5.dp)
                            .offset { IntOffset(0, numOffsetYPx) }
                            .semantics {
                                heading()
                                contentDescription = "Chapter ${block.chapterNumber}"
                            },
                    )
                }
            }

            // Main scripture paragraph column: Tap + Long-Press-and-Drag + On-Canvas Draggable Selection Handles
            val selRange = builtText.selectionRenderedRange
            var textBoxCoords by remember(block.id, charSliceStart, charSliceEnd) { mutableStateOf<LayoutCoordinates?>(null) }
            val registryKey = "${block.id}_${charSliceStart}_${charSliceEnd}"
            SideEffect {
                layoutRegistry?.update(registryKey, block, textBoxCoords, textGeometry, builtText)
            }
            DisposableEffect(layoutRegistry, registryKey) {
                onDispose { layoutRegistry?.remove(registryKey) }
            }
            val showStartHandle = activeSelection != null && selRange != null && !selRange.isEmpty() && activeSelection.startBlockId == block.id
            val showEndHandle = activeSelection != null && selRange != null && !selRange.isEmpty() && activeSelection.endBlockId == block.id

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = extraStartIndent)
                    .onGloballyPositioned { coords ->
                        textBoxCoords = coords
                        layoutRegistry?.update(registryKey, block, coords, textGeometry, builtText)
                    }
                    .semantics {
                        val vTag = block.startVerse?.let { "Chapter ${block.chapterNumber}, verse $it. " } ?: ""
                        contentDescription = vTag + block.text.substring(
                            charSliceStart.coerceIn(0, block.text.length),
                            charSliceEnd.coerceIn(0, block.text.length),
                        )
                        customActions = a11yActions
                    }
                    .drawWithContent {
                        drawContent()
                        // Subtle on-canvas start & end editorial hairpin selection terminal markers (Polish #6 + Item 11)
                        val geom = textGeometry
                        if (geom != null && selRange != null && !selRange.isEmpty()) {
                            val strokeW = 1.8.dp.toPx()
                            val dotR = 4.5.dp.toPx()
                            if (showStartHandle) {
                                geom.charStartHandle(selRange.first)?.let { (x, top, bot) ->
                                    drawLine(
                                        color = palette.accent,
                                        start = Offset(x, top),
                                        end = Offset(x, bot),
                                        strokeWidth = strokeW,
                                        cap = StrokeCap.Round,
                                    )
                                    drawCircle(
                                        color = palette.accent,
                                        radius = dotR,
                                        center = Offset(x, top),
                                    )
                                }
                            }
                            if (showEndHandle) {
                                geom.charEndHandle(selRange.last)?.let { (x, top, bot) ->
                                    drawLine(
                                        color = palette.accent,
                                        start = Offset(x, top),
                                        end = Offset(x, bot),
                                        strokeWidth = strokeW,
                                        cap = StrokeCap.Round,
                                    )
                                    drawCircle(
                                        color = palette.accent,
                                        radius = dotR,
                                        center = Offset(x, bot),
                                    )
                                }
                            }
                        }
                    }
                    .pointerInput(
                        block.id,
                        charSliceStart,
                        charSliceEnd,
                        builtText,
                        onPaginationEdgeTap,
                        allowLeftEdgeTap,
                        allowRightEdgeTap,
                        paginatedViewport,
                        activeSelection == null,
                    ) {
                        val bezelDeadZonePx = 16.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val wasScrollingOnDown = isScrollInProgress()
                            val downPos = down.position
                            val slop = viewConfiguration.touchSlop
                            val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                            var upPosition: Offset? = null
                            var longPressed = false
                            var cancelled = false

                            try {
                                withTimeout(longPressTimeout) {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.changes.size > 1) {
                                            cancelled = true
                                            break
                                        }
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null || change.isConsumed) {
                                            cancelled = true
                                            break
                                        }
                                        if (!change.pressed) {
                                            if ((change.position - downPos).getDistance() <= slop) {
                                                upPosition = change.position
                                                change.consume()
                                            } else {
                                                cancelled = true
                                            }
                                            break
                                        }
                                        if ((change.position - downPos).getDistance() > slop) {
                                            cancelled = true
                                            break
                                        }
                                    }
                                }
                            } catch (_: PointerEventTimeoutCancellationException) {
                                // Item 4: Never trigger accidental long-press selection while catching/running a scroll
                                if (!wasScrollingOnDown && !isScrollInProgress()) {
                                    longPressed = true
                                } else {
                                    cancelled = true
                                }
                            }

                            if (longPressed) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                val anchorRendered = textGeometry?.offsetForPosition(downPos) ?: 0
                                val anchorRaw = builtText.rawOffsetFor(anchorRendered)
                                onWordLongPressed(block, anchorRaw)

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    change.consume()
                                    if (!change.pressed) break
                                    val coords = textBoxCoords
                                    val crossHandler = onCrossBlockDragSelect
                                    if (layoutRegistry != null && crossHandler != null && coords != null && coords.isAttached) {
                                        val rootPos = coords.localToRoot(change.position)
                                        val hit = layoutRegistry.hitTest(rootPos)
                                        if (hit != null) {
                                            crossHandler(block, anchorRaw, hit.first, hit.second)
                                            continue
                                        }
                                    }
                                    val curRendered = textGeometry?.offsetForPosition(change.position) ?: anchorRendered
                                    val curRaw = builtText.rawOffsetFor(curRendered)
                                    onDragSelectRange(block, anchorRaw, curRaw)
                                }
                            } else if (!cancelled && upPosition != null) {
                                val tapPos = upPosition!!
                                val renderedOff = textGeometry?.offsetForPosition(tapPos) ?: 0
                                val rawOff = builtText.rawOffsetFor(renderedOff)
                                val edgeHandler = onPaginationEdgeTap
                                val tappedExistingHighlight = hasHighlightAt?.invoke(block, rawOff) == true
                                if (edgeHandler != null && activeSelection == null && !tappedExistingHighlight) {
                                    val coords = textBoxCoords
                                    val vp = paginatedViewport
                                    val zone = if (coords != null && coords.isAttached && vp != null && vp.widthPx > 0f) {
                                        evaluatePaginationTapZone(
                                            rootTapX = coords.localToRoot(tapPos).x,
                                            viewportRootLeft = vp.rootLeftPx,
                                            viewportWidthPx = vp.widthPx,
                                            bezelDeadZonePx = bezelDeadZonePx,
                                            allowLeftEdge = allowLeftEdgeTap,
                                            allowRightEdge = allowRightEdgeTap,
                                        )
                                    } else {
                                        val boxW = size.width.toFloat()
                                        if (boxW > 0f) {
                                            evaluatePaginationTapZone(
                                                rootTapX = tapPos.x,
                                                viewportRootLeft = 0f,
                                                viewportWidthPx = boxW,
                                                bezelDeadZonePx = 0f,
                                                allowLeftEdge = allowLeftEdgeTap,
                                                allowRightEdge = allowRightEdgeTap,
                                            )
                                        } else 0
                                    }
                                    when (zone) {
                                        null -> return@awaitEachGesture // Bezel dead zone: ignore
                                        -1, 1 -> {
                                            edgeHandler(zone)
                                            return@awaitEachGesture
                                        }
                                    }
                                }
                                onVerseTapped(block, rawOff)
                            }
                        }
                    }
            ) {
                if (showChapterDropNumeral) {
                    WrapAroundDropNumeralParagraph(
                        builtText = builtText,
                        chapterNumber = block.chapterNumber,
                        textStyle = textStyle,
                        fontChoice = settings.fontChoice,
                        fontSizeSp = settings.fontSizeSp,
                        lineHeightMultiplier = settings.lineHeightMultiplier,
                        estimatedColumnWidthDp = metrics.actualColumnTextWidthDp,
                        onGeometryUpdated = { textGeometry = it },
                    )
                } else {
                    BasicText(
                        text = builtText.annotated,
                        style = textStyle,
                        onTextLayout = { lr ->
                            textGeometry = BlockTextGeometry(
                                topLayout = lr,
                                topLineCount = lr.lineCount,
                                topHeightPx = lr.size.height.toFloat(),
                                topIndentPx = 0f,
                                totalLength = builtText.annotated.length,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Item 11: Interactive draggable on-canvas start & end selection handles
                SelectionHandleOverlays(
                    blockId = block.id,
                    geometry = textGeometry,
                    selRange = selRange,
                    showStartHandle = showStartHandle,
                    showEndHandle = showEndHandle,
                    layoutRegistry = layoutRegistry,
                    onDragStartHandle = onDragStartHandle,
                    onDragEndHandle = onDragEndHandle,
                )
            }

            // Right margin gutter: Crisp typographic sigla († / ‡ / archival nib) optically centered (Polish #2)
            RightGutterSiglaColumn(
                rightGutterW = rightGutterW,
                lineCues = lineCues,
                block = block,
                blockNotes = blockNotes,
                onOpenReferences = onOpenReferences,
                onToggleNoteExpanded = onToggleNoteExpanded,
            )
        }

        // Quiet editorial inline margin-note callouts with IntrinsicSize.Min full-height rule (Polish #2)
        if (blockNotes.isNotEmpty()) {
            InlineMarginNotesSection(
                blockNotes = blockNotes,
                expandedNoteIds = expandedNoteIds,
                leftGutterW = leftGutterW,
                rightGutterW = rightGutterW,
                fontFamily = fontFamily,
                fontSizeSp = settings.fontSizeSp,
                instantCut = instantCut,
                onToggleNoteExpanded = onToggleNoteExpanded,
                onEditNote = onEditNote,
            )
        }
    }
}

@Composable
private fun WrapAroundDropNumeralParagraph(
    builtText: BuiltBlockText,
    chapterNumber: Int,
    textStyle: TextStyle,
    fontChoice: FontChoice,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    estimatedColumnWidthDp: Dp,
    onGeometryUpdated: (BlockTextGeometry) -> Unit,
) {
    val palette = LocalBsbPalette.current
    val density = LocalDensity.current
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 8)
    val numeralText = chapterNumber.toString()
    val liningFeatures = BsbFonts.liningNumeralFeatureSettings(fontChoice)
    val displayFontFamily = BsbFonts.forChoice(fontChoice, opticalSizeSp = 42f)
    val bodyFontFamily = BsbFonts.forChoice(fontChoice, opticalSizeSp = fontSizeSp)

    // Resolve actual Android Typefaces for exact Paint.getTextBounds ink metrics (fontScale-safe!)
    val bodyTypeface = remember(bodyFontFamily, fontFamilyResolver) {
        fontFamilyResolver.resolve(bodyFontFamily, FontWeight.Normal, FontStyle.Normal).value as? Typeface
            ?: Typeface.SERIF
    }
    val leadTypeface = remember(displayFontFamily, fontFamilyResolver) {
        fontFamilyResolver.resolve(displayFontFamily, FontWeight.SemiBold, FontStyle.Normal).value as? Typeface
            ?: Typeface.SERIF
    }

    val bodyFontSizePx = with(density) { fontSizeSp.sp.toPx() }
    val unitMetrics = remember(bodyTypeface, leadTypeface, numeralText, liningFeatures, bodyFontSizePx) {
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bodyTypeface
            textSize = bodyFontSizePx
        }
        val hRect = Rect()
        bodyPaint.getTextBounds("H", 0, 1, hRect)
        val bodyCapH = (-hRect.top).toFloat().coerceAtLeast(bodyFontSizePx * 0.68f)

        val probeSize = 1000f
        val leadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = leadTypeface
            textSize = probeSize
            fontFeatureSettings = liningFeatures
        }
        val lRect = Rect()
        leadPaint.getTextBounds(numeralText, 0, numeralText.length, lRect)
        val unitTop = (-lRect.top / probeSize).coerceAtLeast(0.65f)
        val unitBottom = (lRect.bottom / probeSize).coerceAtLeast(0f)
        val unitLeft = lRect.left / probeSize
        val unitRight = (lRect.right / probeSize).coerceAtLeast(unitLeft + 0.25f)
        FloatArray(5).apply {
            this[0] = bodyCapH
            this[1] = unitTop
            this[2] = unitBottom
            this[3] = unitLeft
            this[4] = unitRight
        }
    }
    val bodyCapHPx = unitMetrics[0]
    val unitInkTop = unitMetrics[1]
    val unitInkBottom = unitMetrics[2]
    val unitInkLeft = unitMetrics[3]
    val unitInkRight = unitMetrics[4]

    val wrapLines = DROP_NUMERAL_WRAP_LINES

    // IntrinsicSize.Min-safe width tracking: exact frame-1 estimate refined via onSizeChanged
    val initialWidthPx = with(density) { estimatedColumnWidthDp.toPx().roundToInt().coerceAtLeast(120) }
    var measuredWidthPx by remember(estimatedColumnWidthDp) { mutableIntStateOf(0) }
    val maxWidthPx = (if (measuredWidthPx > 0) measuredWidthPx else initialWidthPx).coerceAtLeast(120)

    // Probe baseline spacing using body lineHeight
    val lineStepPx = with(density) { (fontSizeSp * lineHeightMultiplier).sp.toPx() }
    val approxTargetSpanPx = (wrapLines - 1) * lineStepPx + bodyCapHPx
    val effectiveUnitSpan = if (unitInkBottom > 0.04f) {
        unitInkTop + unitInkBottom
    } else {
        unitInkTop
    }
    val initialDropNumeralPx = (approxTargetSpanPx / effectiveUnitSpan)
        .coerceIn(bodyFontSizePx * 1.45f, bodyFontSizePx * 4.2f)
    val inkWidthPx = ((unitInkRight - unitInkLeft) * initialDropNumeralPx)
        .coerceAtMost(maxWidthPx * 0.42f)

    val line1GapPx = bodyFontSizePx * 0.30f
    val restGapPx = bodyFontSizePx * 0.34f
    val line1IndentPx = (inkWidthPx + line1GapPx).coerceAtMost(maxWidthPx * 0.45f)
    val restIndentPx = (inkWidthPx + restGapPx).coerceAtMost(maxWidthPx * 0.48f)

    val line1IndentSp = with(density) { line1IndentPx.toSp() }
    val restIndentSp = with(density) { restIndentPx.toSp() }
    val topTextStyle = remember(textStyle, line1IndentSp, restIndentSp) {
        textStyle.copy(textIndent = TextIndent(firstLine = line1IndentSp, restLine = restIndentSp))
    }

    val topLayout = remember(builtText.annotated, topTextStyle, maxWidthPx) {
        textMeasurer.measure(
            text = builtText.annotated,
            style = topTextStyle,
            constraints = Constraints(maxWidth = maxWidthPx),
        )
    }

    val hasWrappedTail = topLayout.lineCount > wrapLines

    // Lock exact cap-height to line 0 top and baseline to line (wrapLines - 1) baseline!
    val b0 = if (topLayout.lineCount > 0) topLayout.getLineBaseline(0) else lineStepPx * 0.78f
    val bLast = if (topLayout.lineCount >= wrapLines) {
        topLayout.getLineBaseline(wrapLines - 1)
    } else {
        b0 + (wrapLines - 1) * lineStepPx
    }
    val exactTargetSpanPx = (bLast - b0) + bodyCapHPx
    val dropNumeralFontSizePx = (exactTargetSpanPx / effectiveUnitSpan)
        .coerceIn(bodyFontSizePx * 1.45f, bodyFontSizePx * 4.2f)
    val leadBaselineY = if (unitInkBottom > 0.04f) {
        (b0 - bodyCapHPx) + unitInkTop * dropNumeralFontSizePx
    } else {
        bLast
    }
    val leadDrawX = -(unitInkLeft * dropNumeralFontSizePx)

    val topClipHeightPx = if (hasWrappedTail) {
        topLayout.getLineBottom(wrapLines - 1)
    } else {
        maxOf(topLayout.size.height.toFloat(), leadBaselineY + unitInkBottom * dropNumeralFontSizePx + 2f)
    }
    val topClipHeightDp = with(density) { topClipHeightPx.toDp() }

    val bottomStartOffset = remember(topLayout, hasWrappedTail, wrapLines, builtText.annotated) {
        if (!hasWrappedTail) {
            builtText.annotated.length
        } else {
            var cut = topLayout.getLineEnd(wrapLines - 1, visibleEnd = false)
                .coerceIn(0, builtText.annotated.length)
            while (cut < builtText.annotated.length && builtText.annotated[cut] == ' ') cut++
            cut
        }
    }
    val bottomAnnotated = remember(builtText.annotated, bottomStartOffset, hasWrappedTail) {
        if (hasWrappedTail && bottomStartOffset < builtText.annotated.length) {
            builtText.annotated.subSequence(bottomStartOffset, builtText.annotated.length)
        } else {
            null
        }
    }
    var bottomLayout by remember(bottomAnnotated?.text, textStyle, maxWidthPx) {
        mutableStateOf<TextLayoutResult?>(null)
    }

    SideEffect {
        onGeometryUpdated(
            BlockTextGeometry(
                topLayout = topLayout,
                topLineCount = if (hasWrappedTail) wrapLines else topLayout.lineCount,
                topHeightPx = topClipHeightPx,
                topIndentPx = 0f,
                bottomLayout = bottomLayout,
                bottomStartOffset = if (hasWrappedTail) bottomStartOffset else Int.MAX_VALUE,
                totalLength = builtText.annotated.length,
            )
        )
    }

    val accentArgb = palette.accent.toArgb()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { sz ->
                if (sz.width > 0 && sz.width != measuredWidthPx) {
                    measuredWidthPx = sz.width
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(topClipHeightDp)
                .semantics {
                    heading()
                    contentDescription = "Chapter $chapterNumber"
                }
                .clipToBounds()
        ) {
            drawIntoCanvas { canvas ->
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    typeface = leadTypeface
                    textSize = dropNumeralFontSizePx
                    color = accentArgb
                    fontFeatureSettings = liningFeatures
                }
                canvas.nativeCanvas.drawText(numeralText, leadDrawX, leadBaselineY, paint)
            }
            drawText(textLayoutResult = topLayout, topLeft = Offset.Zero)
        }
        if (bottomAnnotated != null && bottomAnnotated.isNotEmpty()) {
            BasicText(
                text = bottomAnnotated,
                style = textStyle.copy(textIndent = TextIndent.None),
                onTextLayout = { bottomLayout = it },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SelectionHandleOverlays(
    blockId: Int,
    geometry: BlockTextGeometry?,
    selRange: IntRange?,
    showStartHandle: Boolean,
    showEndHandle: Boolean,
    layoutRegistry: ReaderBlockLayoutRegistry?,
    onDragStartHandle: ((BlockEntity, Int) -> Unit)?,
    onDragEndHandle: ((BlockEntity, Int) -> Unit)?,
) {
    if (geometry == null) return
    val palette = LocalBsbPalette.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val handleHitHalfPx = with(density) { 24.dp.toPx() }
    val lineHitLiftPx = with(density) { 18.dp.toPx() }
    var lastHapticRaw by remember(blockId) { mutableIntStateOf(-1) }
    var draggingStart by remember(blockId) { mutableStateOf(false) }
    var draggingEnd by remember(blockId) { mutableStateOf(false) }

    val startVisible = showStartHandle && selRange != null && !selRange.isEmpty()
    val endVisible = showEndHandle && selRange != null && !selRange.isEmpty()
    if (!startVisible && !endVisible && !draggingStart && !draggingEnd) return

    if ((startVisible || draggingStart) && onDragStartHandle != null) {
        val anchorPos = if (startVisible) geometry.charStartHandle(selRange!!.first) else null
        var lastAnchor by remember(blockId, "start_anchor") { mutableStateOf<Triple<Float, Float, Float>?>(null) }
        if (anchorPos != null) lastAnchor = anchorPos
        lastAnchor?.let { (hx, _, hBot) ->
            var handleCoords by remember(blockId, "start_handle") { mutableStateOf<LayoutCoordinates?>(null) }
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (hx - handleHitHalfPx).roundToInt(),
                            y = (hBot - 8.dp.toPx()).roundToInt(),
                        )
                    }
                    .size(48.dp)
                    .onGloballyPositioned { handleCoords = it }
                    .drawBehind {
                        if (!startVisible) return@drawBehind
                        // Tactile below-baseline archival teardrop pin (pointing up-right to start)
                        val cx = size.width * 0.5f
                        val cy = 14.dp.toPx()
                        val r = 7.dp.toPx()
                        val path = Path().apply {
                            moveTo(cx, cy - r * 1.45f)
                            lineTo(cx + r, cy)
                            lineTo(cx - r, cy)
                            close()
                        }
                        drawPath(path, color = palette.accent)
                        drawCircle(color = palette.accent, radius = r, center = Offset(cx, cy + 1.dp.toPx()))
                    }
                    .pointerInput(blockId, layoutRegistry, onDragStartHandle) {
                        detectDragGestures(
                            onDragStart = { draggingStart = true },
                            onDragEnd = { draggingStart = false },
                            onDragCancel = { draggingStart = false },
                        ) { change, _ ->
                            change.consume()
                            val hc = handleCoords
                            if (hc != null && hc.isAttached && layoutRegistry != null) {
                                val rawRoot = hc.localToRoot(change.position)
                                val hitPos = Offset(rawRoot.x, rawRoot.y - lineHitLiftPx)
                                layoutRegistry.hitTest(hitPos)?.let { (hitBlk, hitRaw) ->
                                    if (hitRaw != lastHapticRaw) {
                                        lastHapticRaw = hitRaw
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onDragStartHandle(hitBlk, hitRaw)
                                }
                            }
                        }
                    }
            )
        }
    }
    if ((endVisible || draggingEnd) && onDragEndHandle != null) {
        val anchorPos = if (endVisible) geometry.charEndHandle(selRange!!.last) else null
        var lastAnchor by remember(blockId, "end_anchor") { mutableStateOf<Triple<Float, Float, Float>?>(null) }
        if (anchorPos != null) lastAnchor = anchorPos
        lastAnchor?.let { (hx, _, hBot) ->
            var handleCoords by remember(blockId, "end_handle") { mutableStateOf<LayoutCoordinates?>(null) }
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (hx - handleHitHalfPx).roundToInt(),
                            y = (hBot - 8.dp.toPx()).roundToInt(),
                        )
                    }
                    .size(48.dp)
                    .onGloballyPositioned { handleCoords = it }
                    .drawBehind {
                        if (!endVisible) return@drawBehind
                        // Tactile below-baseline archival teardrop pin (pointing up-left to end)
                        val cx = size.width * 0.5f
                        val cy = 14.dp.toPx()
                        val r = 7.dp.toPx()
                        val path = Path().apply {
                            moveTo(cx, cy - r * 1.45f)
                            lineTo(cx + r, cy)
                            lineTo(cx - r, cy)
                            close()
                        }
                        drawPath(path, color = palette.accent)
                        drawCircle(color = palette.accent, radius = r, center = Offset(cx, cy + 1.dp.toPx()))
                    }
                    .pointerInput(blockId, layoutRegistry, onDragEndHandle) {
                        detectDragGestures(
                            onDragStart = { draggingEnd = true },
                            onDragEnd = { draggingEnd = false },
                            onDragCancel = { draggingEnd = false },
                        ) { change, _ ->
                            change.consume()
                            val hc = handleCoords
                            if (hc != null && hc.isAttached && layoutRegistry != null) {
                                val rawRoot = hc.localToRoot(change.position)
                                val hitPos = Offset(rawRoot.x, rawRoot.y - lineHitLiftPx)
                                layoutRegistry.hitTest(hitPos)?.let { (hitBlk, hitRaw) ->
                                    if (hitRaw != lastHapticRaw) {
                                        lastHapticRaw = hitRaw
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onDragEndHandle(hitBlk, hitRaw)
                                }
                            }
                        }
                    }
            )
        }
    }
}

@Composable
private fun RightGutterSiglaColumn(
    rightGutterW: Dp,
    lineCues: List<LineAlignedMarginCue>,
    block: BlockEntity,
    blockNotes: List<NoteEntity>,
    onOpenReferences: (BlockEntity, Int?) -> Unit,
    onToggleNoteExpanded: (Long) -> Unit,
) {
    val palette = LocalBsbPalette.current
    val density = LocalDensity.current
    val zeroIntrinsicHeightPolicy = remember {
        object : MeasurePolicy {
            override fun MeasureScope.measure(
                measurables: List<Measurable>,
                constraints: Constraints,
            ): MeasureResult {
                val childConstraints = constraints.copy(
                    minWidth = 0,
                    minHeight = 0,
                    maxWidth = Constraints.Infinity,
                    maxHeight = Constraints.Infinity,
                )
                val placeables = measurables.map { it.measure(childConstraints) }
                val w = constraints.minWidth
                val h = constraints.minHeight
                return layout(w, h) {
                    placeables.forEach { it.place(0, 0) }
                }
            }

            override fun IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int = 0

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int = 0
        }
    }
    Layout(
        modifier = Modifier
            .width(rightGutterW)
            .fillMaxHeight()
            .systemGestureExclusion(),
        measurePolicy = zeroIntrinsicHeightPolicy,
        content = {
            val hitHalfPx = with(density) { 24.dp.toPx() }
            val inwardExtendPx = with(density) { (48.dp - rightGutterW).coerceAtLeast(0.dp).toPx() }
            for (cue in lineCues) {
                val topOffsetPx = (cue.centerYPx - hitHalfPx).roundToInt()
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .offset { IntOffset(-inwardExtendPx.roundToInt(), topOffsetPx) }
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = if (cue.hasFootnote || cue.hasCrossRef) {
                            "Open footnotes for verse ${cue.verseNumber}"
                        } else {
                            "Toggle margin note"
                        },
                    ) {
                        if (cue.hasFootnote || cue.hasCrossRef) {
                            onOpenReferences(block, cue.verseNumber)
                        } else {
                            blockNotes.firstOrNull { it.startVerse == cue.verseNumber }
                                ?.let { onToggleNoteExpanded(it.id) }
                        }
                    }
                    .padding(start = (48.dp - rightGutterW).coerceAtLeast(0.dp)),
            ) {
                when {
                    cue.hasFootnote && cue.hasCrossRef -> {
                        Icon(
                            imageVector = EditorialIcons.DoubleDaggerCrossRef,
                            contentDescription = null,
                            tint = palette.accent.copy(alpha = 0.80f),
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    cue.hasFootnote -> {
                        Icon(
                            imageVector = EditorialIcons.DaggerFootnote,
                            contentDescription = null,
                            tint = palette.accent.copy(alpha = 0.78f),
                            modifier = Modifier.size(11.5.dp),
                        )
                    }
                    cue.hasCrossRef -> {
                        Icon(
                            imageVector = EditorialIcons.DoubleDaggerCrossRef,
                            contentDescription = null,
                            tint = palette.inkSecondary.copy(alpha = 0.72f),
                            modifier = Modifier.size(11.5.dp),
                        )
                    }
                }
                if (cue.hasNote) {
                    Icon(
                        imageVector = EditorialIcons.MarginNoteMark,
                        contentDescription = null,
                        tint = palette.accent.copy(alpha = 0.88f),
                        modifier = Modifier
                            .padding(top = if (cue.hasFootnote || cue.hasCrossRef) 2.dp else 0.dp)
                            .size(10.5.dp),
                    )
                }
            }
        }
        },
    )
}

@Composable
private fun InlineMarginNotesSection(
    blockNotes: List<NoteEntity>,
    expandedNoteIds: Set<Long>,
    leftGutterW: Dp,
    rightGutterW: Dp,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    fontSizeSp: Float,
    instantCut: Boolean,
    onToggleNoteExpanded: (Long) -> Unit,
    onEditNote: (NoteEntity) -> Unit,
) {
    val palette = LocalBsbPalette.current
    for (note in blockNotes) {
        val isExpanded = note.id in expandedNoteIds
        val vLabel = if (note.endVerse > note.startVerse) {
            "${note.chapterNumber}:${note.startVerse}–${note.endVerse}"
        } else {
            "${note.chapterNumber}:${note.startVerse}"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = leftGutterW + 2.dp, end = rightGutterW + 2.dp, top = 7.dp, bottom = 5.dp)
                .animateContentSize(animationSpec = if (instantCut) snap() else tween(180))
                .clip(RoundedCornerShape(4.dp))
                .background(palette.surfaceSubtle.copy(alpha = 0.75f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    onToggleNoteExpanded(note.id)
                }
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .height(IntrinsicSize.Min),
        ) {
            // Full-height rounded editorial accent rule automatically spanning all note lines
            Box(
                modifier = Modifier
                    .width(2.2.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.accent.copy(alpha = if (isExpanded) 0.78f else 0.48f))
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "NOTE · $vLabel",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.14.em,
                            fontWeight = FontWeight.Medium,
                            color = palette.accent,
                        ),
                    )
                    if (isExpanded) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable { onEditNote(note) }
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            BasicText(
                                text = "Edit",
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.accent,
                                ),
                            )
                        }
                    } else {
                        BasicText(
                            text = note.body.replace('\n', ' ').take(44) + if (note.body.length > 44) "…" else "",
                            maxLines = 1,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 11.5.sp,
                                fontStyle = FontStyle.Italic,
                                color = palette.inkMuted,
                            ),
                            modifier = Modifier.padding(start = 8.dp).weight(1f, fill = false),
                        )
                    }
                }
                if (isExpanded) {
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        text = note.body,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = (fontSizeSp * 0.85f).sp,
                            lineHeight = (fontSizeSp * 1.30f).sp,
                            color = palette.ink,
                        ),
                    )
                }
            }
        }
    }
}
