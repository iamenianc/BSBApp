package com.bsbapp.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import kotlin.math.roundToInt

/**
 * Shared typography metrics derived from ReaderSettings and Android fontScale.
 * Enforces Graceful Degradation Thresholds at effectiveSp >= 24sp (Design Rule 2)
 * and exact baseline-grid vertical rhythm (Design Rule 4).
 */
data class ReaderTypographyMetrics(
    val fontSizeSp: Float,
    val effectiveSp: Float,
    val lineHeightSp: Float,
    val baselineStepDp: Dp,
    val isLargePrintMode: Boolean,
    val allowJustification: Boolean,
    val allowDropCaps: Boolean,
    val allowTwoPageSpread: Boolean,
    val maxMeasureDp: Dp,
)

@Composable
fun rememberReaderTypographyMetrics(
    settings: ReaderSettings,
    availableWidthDp: Dp,
    availableHeightDp: Dp,
): ReaderTypographyMetrics {
    val density = LocalDensity.current
    val fontScale = density.fontScale
    return remember(
        settings.fontSizeSp,
        settings.lineHeightMultiplier,
        settings.justifyText,
        fontScale,
        availableWidthDp,
        availableHeightDp,
    ) {
        val effectiveSp = settings.fontSizeSp * fontScale
        val isLargePrint = effectiveSp >= 24f // Rule 2 threshold
        val lineHeightSp = settings.fontSizeSp * settings.lineHeightMultiplier
        val baselineStepDp = (lineHeightSp * fontScale).dp
        val targetMeasureDp = if (isLargePrint) {
            (effectiveSp * 22f).dp.coerceIn(280.dp, 540.dp)
        } else {
            (effectiveSp * 32f).dp.coerceIn(330.dp, 620.dp)
        }
        val estimatedCharsPerLine = (minOf(availableWidthDp.value, targetMeasureDp.value) / (effectiveSp * 0.48f))
        val allowJustify = settings.justifyText && !isLargePrint && estimatedCharsPerLine >= 44f
        val allowSpread = !isLargePrint && availableWidthDp >= 600.dp && availableHeightDp >= 520.dp

        ReaderTypographyMetrics(
            fontSizeSp = settings.fontSizeSp,
            effectiveSp = effectiveSp,
            lineHeightSp = lineHeightSp,
            baselineStepDp = baselineStepDp,
            isLargePrintMode = isLargePrint,
            allowJustification = allowJustify,
            allowDropCaps = !isLargePrint,
            allowTwoPageSpread = allowSpread,
            maxMeasureDp = targetMeasureDp,
        )
    }
}

@Composable
fun BookTitleHeader(
    book: BookEntity,
    settings: ReaderSettings,
    modifier: Modifier = Modifier,
) {
    BookTitleHeaderRaw(
        bookName = if (book.mt2.trim().isNotEmpty() && book.code != "PSA") book.mt2.trim() else book.name,
        subtitle = book.mt1.trim().takeIf { it.isNotEmpty() && !it.equals(book.name, ignoreCase = true) },
        settings = settings,
        modifier = modifier,
    )
}

@Composable
fun BookTitleHeaderRaw(
    bookName: String,
    subtitle: String? = null,
    settings: ReaderSettings,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(settings.fontChoice)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 26.dp, bottom = 22.dp)
            .semantics { heading() },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!subtitle.isNullOrEmpty()) {
            BasicText(
                text = subtitle.uppercase(),
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 11.sp,
                    letterSpacing = 0.22.em,
                    color = palette.inkSecondary,
                    textAlign = TextAlign.Center,
                ),
            )
            Spacer(Modifier.height(6.dp))
        }
        BasicText(
            text = bookName,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = (settings.fontSizeSp * 1.55f).sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.04.em,
                color = palette.ink,
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.width(32.dp).height(0.75.dp).background(palette.hairline))
            BasicText(
                text = "  ✦  ",
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 10.sp,
                    color = palette.accent.copy(alpha = 0.72f),
                ),
            )
            Box(Modifier.width(32.dp).height(0.75.dp).background(palette.hairline))
        }
    }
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
 * Renders a single USX paragraph block (or mid-paragraph page slice) with:
 * - Real Long-Press + Drag phrase selection with haptic cue (Fix 3)
 * - Line-aligned multi-highlight Margin Bars (Fix 5)
 * - Line-aligned Footnote & Cross-Ref margin ticks keyed to FootnoteEntity.anchorChar (Fix 6)
 */
@Composable
fun ScriptureParagraphBlock(
    block: BlockEntity,
    previousBlock: BlockEntity?,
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
    isBookOpeningBlock: Boolean,
    onVerseTapped: (BlockEntity, Int) -> Unit,
    onWordLongPressed: (BlockEntity, Int) -> Unit,
    onDragSelectRange: (BlockEntity, Int, Int) -> Unit,
    onOpenReferences: (BlockEntity, Int?) -> Unit,
    onToggleNoteExpanded: (Long) -> Unit,
    onEditNote: (NoteEntity) -> Unit,
    onPaginationEdgeTap: ((Int) -> Unit)? = null,
    allowLeftEdgeTap: Boolean = true,
    allowRightEdgeTap: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(settings.fontChoice)
    val haptics = LocalHapticFeedback.current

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
        val topPad = if (block.style == "s1") 20.dp else 14.dp
        BasicText(
            text = block.text,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = if (block.style == "s1") (settings.fontSizeSp * 0.96f).sp else (settings.fontSizeSp * 0.88f).sp,
                fontWeight = if (block.style == "s1") FontWeight.SemiBold else FontWeight.Medium,
                fontStyle = if (block.style == "s2") FontStyle.Italic else FontStyle.Normal,
                lineHeight = (settings.fontSizeSp * 1.35f).sp,
                color = palette.inkSecondary,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            modifier = modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 20.dp, top = topPad, bottom = 6.dp)
                .semantics { heading() },
        )
        return
    }

    if (block.style == "b") {
        Spacer(modifier = modifier.height((metrics.lineHeightSp * 0.58f).dp))
        return
    }

    if (block.style == "ms" || block.style == "mr") {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 22.dp, bottom = 12.dp, start = 24.dp, end = 20.dp)
                .semantics { heading() },
            horizontalAlignment = Alignment.CenterHorizontally,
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
                    color = palette.inkSecondary,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
        }
        return
    }

    if (block.style == "qa") {
        val isHebrew = block.text.any { it in '\u0590'..'\u05FF' }
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(
                    start = 24.dp,
                    end = 20.dp,
                    top = if (isHebrew) 18.dp else 2.dp,
                    bottom = if (isHebrew) 0.dp else 8.dp,
                )
                .semantics { heading() },
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = block.text,
                style = TextStyle(
                    fontFamily = if (isHebrew) BsbFonts.frankRuhlHebrew else fontFamily,
                    fontSize = if (isHebrew) (settings.fontSizeSp * 1.45f).sp else (settings.fontSizeSp * 0.78f).sp,
                    letterSpacing = if (isHebrew) 0.em else 0.20.em,
                    color = if (isHebrew) palette.accent else palette.inkSecondary,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
        }
        return
    }

    val segments = bookContent.segmentsByBlock[block.id].orEmpty()
    val inlineSpans = bookContent.spansByBlock[block.id].orEmpty()
    val blockFootnotes = bookContent.footnotesByBlock[block.id].orEmpty()
    val blockCrossRefs = bookContent.crossRefsByBlock[block.id].orEmpty()
    val blockNotes = remember(notes, block.chapterNumber, block.startVerse, block.endVerse) {
        val sv = block.startVerse ?: return@remember emptyList()
        val ev = block.endVerse ?: sv
        notes.filter { it.chapterNumber == block.chapterNumber && it.startVerse in sv..ev }
    }

    val isPsalmBook = bookContent.book.code == "PSA"
    val useDropCap = metrics.allowDropCaps &&
        block.style in setOf("p", "q1", "pmo") &&
        block.continuesFromPrevChapter == 0 &&
        block.text.isNotEmpty() &&
        block.text.first().isLetter() &&
        (isBookOpeningBlock || (isPsalmBook && isFirstContentBlockOfChapter && block.style == "q1" && block.startVerse == 1))

    val showMarginChapterNumeral = isFirstContentBlockOfChapter &&
        block.chapterNumber > 1 &&
        !useDropCap

    val selectionForBlock = activeSelection?.takeIf { it.chapterNumber == block.chapterNumber }
    val arrivalForBlock = arrivalHighlightVerse?.takeIf { it.first == block.chapterNumber }

    val builtText = remember(
        block.id,
        highlights,
        palette.theme,
        settings.fontChoice,
        settings.redLetterEnabled,
        settings.showVerseNumbers,
        selectionForBlock,
        arrivalForBlock,
        useDropCap,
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
            omitLeadingCharForDropCap = useDropCap,
        )
    }

    val prevWasProse = previousBlock != null &&
        previousBlock.chapterNumber == block.chapterNumber &&
        previousBlock.style in setOf("p", "pmo", "nb")

    val shouldFirstLineIndent = block.style == "p" &&
        prevWasProse &&
        !useDropCap &&
        !showMarginChapterNumeral &&
        block.continuesFromPrevChapter == 0

    val lineHeight = metrics.lineHeightSp.sp
    val baseLineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val basePlatformStyle = PlatformTextStyle(includeFontPadding = false)

    val textStyle = when (block.style) {
        "q1" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = settings.fontSizeSp.sp,
            lineHeight = lineHeight,
            color = palette.ink,
            textIndent = TextIndent(firstLine = 0.sp, restLine = 18.sp),
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = "onum, liga, kern",
        )
        "q2" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = settings.fontSizeSp.sp,
            lineHeight = lineHeight,
            color = palette.ink,
            textIndent = TextIndent(firstLine = 18.sp, restLine = 32.sp),
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = "onum, liga, kern",
        )
        "qr" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = (settings.fontSizeSp * 0.92f).sp,
            fontStyle = FontStyle.Italic,
            lineHeight = lineHeight,
            color = palette.inkSecondary,
            textAlign = TextAlign.End,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
        )
        "d" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = (settings.fontSizeSp * 0.90f).sp,
            fontStyle = FontStyle.Italic,
            lineHeight = (metrics.lineHeightSp * 0.94f).sp,
            color = palette.inkSecondary,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
        )
        "pc" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = (settings.fontSizeSp * 0.94f).sp,
            letterSpacing = 0.08.em,
            lineHeight = lineHeight,
            color = palette.ink,
            textAlign = TextAlign.Center,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
        )
        "li1" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = settings.fontSizeSp.sp,
            lineHeight = lineHeight,
            color = palette.ink,
            textIndent = TextIndent(firstLine = 0.sp, restLine = 16.sp),
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = "onum, liga, kern",
        )
        "li2" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = settings.fontSizeSp.sp,
            lineHeight = lineHeight,
            color = palette.ink,
            textIndent = TextIndent(firstLine = 16.sp, restLine = 28.sp),
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = "onum, liga, kern",
        )
        "pmo", "pi" -> TextStyle(
            fontFamily = fontFamily,
            fontSize = settings.fontSizeSp.sp,
            lineHeight = lineHeight,
            color = palette.ink,
            textAlign = if (metrics.allowJustification) TextAlign.Justify else TextAlign.Start,
            hyphens = if (metrics.allowJustification) Hyphens.Auto else Hyphens.None,
            lineBreak = LineBreak.Paragraph,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = "onum, liga, kern",
        )
        else -> TextStyle(
            fontFamily = fontFamily,
            fontSize = settings.fontSizeSp.sp,
            lineHeight = lineHeight,
            color = palette.ink,
            textAlign = if (metrics.allowJustification) TextAlign.Justify else TextAlign.Start,
            hyphens = if (metrics.allowJustification) Hyphens.Auto else Hyphens.None,
            lineBreak = LineBreak.Paragraph,
            textIndent = if (shouldFirstLineIndent) TextIndent(firstLine = (settings.fontSizeSp * 1.45f).sp) else TextIndent.None,
            lineHeightStyle = baseLineHeightStyle,
            platformStyle = basePlatformStyle,
            fontFeatureSettings = "onum, liga, kern",
        )
    }

    val topPadding = when {
        isFirstContentBlockOfChapter && block.chapterNumber > 1 && block.continuesFromPrevChapter == 0 -> 16.dp
        block.style == "d" -> 12.dp
        block.style == "pmo" -> 6.dp
        block.style == "pc" -> 10.dp
        block.style in setOf("q1", "q2", "qr") -> 0.dp
        block.style in setOf("li1", "li2") -> 2.dp
        block.style == "p" && !prevWasProse && block.continuesFromPrevChapter == 0 -> 8.dp
        else -> 0.dp
    }
    val bottomPadding = when (block.style) {
        "d" -> 8.dp
        "pc" -> 10.dp
        "pmo" -> 4.dp
        "q1", "q2", "qr", "li1", "li2" -> 1.dp
        else -> 3.dp
    }
    val extraStartIndent = when (block.style) {
        "q1", "q2" -> 10.dp
        "pmo", "pi" -> 14.dp
        "li1" -> 12.dp
        "li2" -> 20.dp
        else -> 0.dp
    }

    val hasAnyMarginCue = blockFootnotes.isNotEmpty() || blockCrossRefs.isNotEmpty()
    var layoutResult by remember(block.id, builtText.annotated) { mutableStateOf<TextLayoutResult?>(null) }

    // Compute exact line-aligned margin cues from FootnoteEntity.anchorChar & CrossRef verse starts (Fix 6)
    val lineCues: List<LineAlignedMarginCue> = remember(
        layoutResult,
        blockFootnotes,
        blockCrossRefs,
        blockNotes,
    ) {
        val lr = layoutResult ?: return@remember emptyList()
        if (lr.lineCount == 0 || builtText.annotated.isEmpty()) return@remember emptyList()
        val byLine = LinkedHashMap<Int, LineAlignedMarginCue>()

        fun addCue(rawChar: Int, verseNum: Int, fn: Boolean, xr: Boolean, nt: Boolean) {
            val renderedOff = builtText.renderedOffsetForRaw(rawChar)
            val clampedOff = renderedOff.coerceIn(0, (builtText.annotated.length - 1).coerceAtLeast(0))
            val line = lr.getLineForOffset(clampedOff).coerceIn(0, lr.lineCount - 1)
            val centerY = (lr.getLineTop(line) + lr.getLineBottom(line)) * 0.5f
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
            val segStart = segments.firstOrNull { it.verseNumber == xr.sourceVerse }?.startChar ?: 0
            addCue(segStart, xr.sourceVerse, fn = false, xr = true, nt = false)
        }
        for (nt in blockNotes) {
            val segStart = segments.firstOrNull { it.verseNumber == nt.startVerse }?.startChar ?: 0
            addCue(segStart, nt.startVerse, fn = false, xr = false, nt = true)
        }
        byLine.values.toList()
    }

    val a11yActions = remember(block.id, hasAnyMarginCue, blockNotes.size) {
        buildList {
            add(CustomAccessibilityAction("Peek verse reference") { onVerseTapped(block, 0); true })
            if (hasAnyMarginCue) {
                add(CustomAccessibilityAction("Open footnotes and cross-references") { onOpenReferences(block, null); true })
            }
            add(CustomAccessibilityAction("Highlight or add note") { onWordLongPressed(block, 0); true })
        }
    }

    val leftGutterW = if (narrowPortraitGutters) 18.dp else 24.dp
    val rightGutterW = if (narrowPortraitGutters) 16.dp else 20.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = topPadding, bottom = bottomPadding)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.Top,
        ) {
            // Left margin gutter: exact line-aligned Multi-Highlight Margin Bars (Fix 5)
            Box(
                modifier = Modifier
                    .width(leftGutterW)
                    .fillMaxHeight()
                    .drawBehind {
                        val lr = layoutResult
                        val bars = builtText.marginBarSpans
                        if (lr != null && bars.isNotEmpty() && lr.lineCount > 0 && builtText.annotated.isNotEmpty()) {
                            val maxIdx = (builtText.annotated.length - 1).coerceAtLeast(0)
                            val usedLanes = ArrayList<Triple<Float, Float, Int>>()
                            for (bar in bars) {
                                val sLine = lr.getLineForOffset(bar.renderedStart.coerceIn(0, maxIdx))
                                val eLine = lr.getLineForOffset((bar.renderedEnd - 1).coerceIn(0, maxIdx))
                                val topY = (lr.getLineTop(sLine) + 2.dp.toPx()).coerceIn(0f, size.height)
                                val botY = (lr.getLineBottom(eLine) - 2.dp.toPx()).coerceIn(topY + 4f, size.height)
                                var lane = 0
                                while (usedLanes.any { it.third == lane && it.first < botY && it.second > topY }) {
                                    lane++
                                }
                                usedLanes.add(Triple(topY, botY, lane))
                                val xPos = (size.width - 4.5.dp.toPx() - lane * 4.dp.toPx()).coerceAtLeast(2.dp.toPx())
                                drawLine(
                                    color = palette.highlightFor(bar.colorKey).pen,
                                    start = Offset(xPos, topY),
                                    end = Offset(xPos, botY),
                                    strokeWidth = 2.4.dp.toPx(),
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.TopEnd,
            ) {}

            // Main scripture paragraph column with unified Tap + Real Long-Press-and-Drag Phrase Selection (Fix 3)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = extraStartIndent)
                    .semantics {
                        val vTag = block.startVerse?.let { "Chapter ${block.chapterNumber}, verse $it. " } ?: ""
                        contentDescription = vTag + block.text
                        customActions = a11yActions
                    }
                    .pointerInput(
                        block.id,
                        builtText,
                        onPaginationEdgeTap,
                        allowLeftEdgeTap,
                        allowRightEdgeTap,
                        activeSelection == null,
                    ) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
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
                                            // Yield immediately to parent scroll / horizontal page swipe
                                            cancelled = true
                                            break
                                        }
                                    }
                                }
                            } catch (_: PointerEventTimeoutCancellationException) {
                                longPressed = true
                            }

                            if (longPressed) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                val anchorRendered = layoutResult?.getOffsetForPosition(downPos) ?: 0
                                val anchorRaw = builtText.rawOffsetFor(anchorRendered)
                                onWordLongPressed(block, anchorRaw)

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    change.consume()
                                    if (!change.pressed) break
                                    val curRendered = layoutResult?.getOffsetForPosition(change.position) ?: anchorRendered
                                    val curRaw = builtText.rawOffsetFor(curRendered)
                                    onDragSelectRange(block, anchorRaw, curRaw)
                                }
                            } else if (!cancelled && upPosition != null) {
                                val tapPos = upPosition!!
                                val edgeHandler = onPaginationEdgeTap
                                val boxW = size.width.toFloat()
                                if (edgeHandler != null && boxW > 0f && activeSelection == null) {
                                    val frac = tapPos.x / boxW
                                    if (allowLeftEdgeTap && frac < 0.18f) {
                                        edgeHandler(-1)
                                        return@awaitEachGesture
                                    } else if (allowRightEdgeTap && frac > 0.82f) {
                                        edgeHandler(1)
                                        return@awaitEachGesture
                                    }
                                }
                                val renderedOff = layoutResult?.getOffsetForPosition(tapPos) ?: 0
                                val rawOff = builtText.rawOffsetFor(renderedOff)
                                onVerseTapped(block, rawOff)
                            }
                        }
                    }
            ) {
                if (useDropCap) {
                    val dropCapChar = block.text.first().uppercase()
                    val opticalEndPad = if (dropCapChar == "I" || dropCapChar == "J") 2.dp else 4.dp
                    Row(verticalAlignment = Alignment.Top) {
                        BasicText(
                            text = dropCapChar,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = (settings.fontSizeSp * 2.25f).sp,
                                lineHeight = (settings.fontSizeSp * 2.05f).sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.accent,
                                platformStyle = basePlatformStyle,
                                lineHeightStyle = LineHeightStyle(
                                    alignment = LineHeightStyle.Alignment.Top,
                                    trim = LineHeightStyle.Trim.Both,
                                ),
                            ),
                            modifier = Modifier.padding(end = opticalEndPad, top = 1.dp),
                        )
                        BasicText(
                            text = builtText.annotated,
                            style = textStyle,
                            onTextLayout = { layoutResult = it },
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else if (showMarginChapterNumeral) {
                    // Classic printed Reader's Bible rubric drop-numeral (cleanly handles 1-3 digits including Ps 119)
                    Row(verticalAlignment = Alignment.Top) {
                        BasicText(
                            text = block.chapterNumber.toString(),
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = (settings.fontSizeSp * 1.45f).sp,
                                lineHeight = (settings.fontSizeSp * 1.38f).sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accent,
                                fontFeatureSettings = "lnum",
                                platformStyle = basePlatformStyle,
                                lineHeightStyle = LineHeightStyle(
                                    alignment = LineHeightStyle.Alignment.Top,
                                    trim = LineHeightStyle.Trim.Both,
                                ),
                            ),
                            modifier = Modifier
                                .padding(end = 9.dp, top = 1.dp)
                                .semantics {
                                    heading()
                                    contentDescription = "Chapter ${block.chapterNumber}"
                                },
                        )
                        BasicText(
                            text = builtText.annotated,
                            style = textStyle,
                            onTextLayout = { layoutResult = it },
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    BasicText(
                        text = builtText.annotated,
                        style = textStyle,
                        onTextLayout = { layoutResult = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Right margin gutter: Line-Aligned footnote / cross-ref / note cues (Fix 6)
            Box(
                modifier = Modifier
                    .width(rightGutterW)
                    .fillMaxHeight(),
            ) {
                val hitHalfPx = with(LocalDensity.current) { 18.dp.toPx() }
                for (cue in lineCues) {
                    val topOffsetPx = (cue.centerYPx - hitHalfPx).roundToInt().coerceAtLeast(0)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .offset { IntOffset(0, topOffsetPx) }
                            .defaultMinSize(minWidth = rightGutterW, minHeight = 36.dp)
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
                            },
                    ) {
                        if (cue.hasFootnote) {
                            BasicText(
                                text = "·",
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.accent.copy(alpha = 0.80f),
                                    platformStyle = basePlatformStyle,
                                ),
                            )
                        }
                        if (cue.hasCrossRef) {
                            Box(
                                modifier = Modifier
                                    .padding(top = if (cue.hasFootnote) 1.dp else 0.dp)
                                    .width(7.dp)
                                    .height(1.2.dp)
                                    .background(palette.inkMuted.copy(alpha = 0.75f))
                            )
                        }
                        if (cue.hasNote) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .width(4.5.dp)
                                    .height(4.5.dp)
                                    .background(palette.accent.copy(alpha = 0.88f))
                            )
                        }
                    }
                }
            }
        }

        // Collapsible archival margin notes (supports multiple distinct notes per verse — Fix 4)
        for (note in blockNotes) {
            val isExpanded = note.id in expandedNoteIds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = leftGutterW + 6.dp, end = rightGutterW + 4.dp, top = 6.dp, bottom = 4.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (isExpanded) onEditNote(note) else onToggleNoteExpanded(note.id)
                    },
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(if (isExpanded) 40.dp else 18.dp)
                        .background(palette.accent.copy(alpha = 0.55f))
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val vLabel = if (note.endVerse > note.startVerse) {
                        "${note.chapterNumber}:${note.startVerse}–${note.endVerse}"
                    } else {
                        "${note.chapterNumber}:${note.startVerse}"
                    }
                    BasicText(
                        text = if (isExpanded) {
                            "Note ($vLabel) — tap to edit"
                        } else {
                            "Margin note on $vLabel — tap to expand"
                        },
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 11.5.sp,
                            fontStyle = FontStyle.Italic,
                            color = palette.inkSecondary,
                        ),
                    )
                    if (isExpanded) {
                        Spacer(Modifier.height(3.dp))
                        BasicText(
                            text = note.body,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = (settings.fontSizeSp * 0.84f).sp,
                                lineHeight = (settings.fontSizeSp * 1.25f).sp,
                                color = palette.ink,
                            ),
                        )
                    }
                }
            }
        }
    }
}
