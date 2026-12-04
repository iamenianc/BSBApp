package com.bsbapp.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion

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
    tappedVerseIndicator: TappedVerseIndicator? = null,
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
    onDragPointerRootYChanged: ((Float?) -> Unit)? = null,
    onReferenceAnchorCaptured: ((Offset) -> Unit)? = null,
    hasHighlightAt: ((BlockEntity, Int) -> Boolean)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = settings.fontSizeSp)
    val haptics = LocalHapticFeedback.current
    val instantCut = LocalInstantCutMotion.current
    val density = LocalDensity.current
    val grid = metrics.baselineStepDp
    val halfGrid = grid * 0.5f
    val gutters = computeGutterWidthsDp(narrowPortraitGutters, density.fontScale)
    val leftGutterW = gutters.leftDp.dp
    val rightGutterW = gutters.rightDp.dp
    val isPsalmBook = isPoetryChapterHeadingBook(bookContent.book.code)
    val activePsalmHeading = showPsalmChapterHeading && isPsalmBook && !isContinuationSlice && charSliceStart == 0
    val isAfterPsalmBookDiv = isPsalmHeadingAfterBookOrDivisionHeader(block.chapterNumber, previousBlock)

    if (block.isParallelRef == 1) return

    if (block.isHeading == 1) {
        EditorialSectionHeadingBlock(
            block = block,
            previousBlock = previousBlock,
            bookCode = bookContent.book.code,
            showSectionHeadings = settings.showSectionHeadings,
            activePsalmHeading = activePsalmHeading,
            isAfterPsalmBookDiv = isAfterPsalmBookDiv,
            settings = settings,
            metrics = metrics,
            fontFamily = fontFamily,
            grid = grid,
            leftGutterW = leftGutterW,
            rightGutterW = rightGutterW,
            modifier = modifier,
        )
        return
    }

    if (block.style == "b") {
        Spacer(modifier = modifier.height(grid))
        return
    }

    if (block.style == "ms" || block.style == "mr") {
        PsalmDivisionBlock(
            block = block,
            settings = settings,
            metrics = metrics,
            fontFamily = fontFamily,
            grid = grid,
            halfGrid = halfGrid,
            leftGutterW = leftGutterW,
            rightGutterW = rightGutterW,
            modifier = modifier,
        )
        return
    }

    if (block.style == "qa") {
        PsalmAcrosticBlock(
            block = block,
            bookCode = bookContent.book.code,
            previousBlock = previousBlock,
            nextBlock = nextBlock,
            activePsalmHeading = activePsalmHeading,
            isAfterPsalmBookDiv = isAfterPsalmBookDiv,
            settings = settings,
            metrics = metrics,
            fontFamily = fontFamily,
            grid = grid,
            halfGrid = halfGrid,
            leftGutterW = leftGutterW,
            rightGutterW = rightGutterW,
            modifier = modifier,
        )
        return
    }

    val segments = bookContent.segmentsByBlock[block.id].orEmpty()
    val inlineSpans = bookContent.spansByBlock[block.id].orEmpty()
    val isLastSliceOfBlock = charSliceEnd >= block.text.length
    val primaryCueVerses = remember(block.id, block.chapterNumber, block.startVerse, block.endVerse, segments) {
        val verses = LinkedHashSet<Int>()
        for (seg in segments) {
            if (bookContent.firstContentBlockIdByVerse[block.chapterNumber to seg.verseNumber] == block.id) {
                verses.add(seg.verseNumber)
            }
        }
        if (verses.isEmpty()) {
            val sv = block.startVerse
            val ev = block.endVerse ?: sv
            if (sv != null && ev != null) {
                for (v in sv..ev) {
                    if (bookContent.firstContentBlockIdByVerse[block.chapterNumber to v] == block.id) {
                        verses.add(v)
                    }
                }
            }
        }
        verses
    }
    val blockFootnotes = remember(block.id, block.chapterNumber, primaryCueVerses) {
        primaryCueVerses.flatMap { v -> bookContent.footnotesByVerse[block.chapterNumber to v].orEmpty() }
    }
    val blockCrossRefs = remember(block.id, block.chapterNumber, primaryCueVerses) {
        primaryCueVerses.flatMap { v -> bookContent.crossRefsByVerse[block.chapterNumber to v].orEmpty() }
    }
    val cueNotes = remember(notes, block.id, block.chapterNumber, primaryCueVerses) {
        if (primaryCueVerses.isEmpty()) return@remember emptyList()
        notes.filter { note ->
            note.chapterNumber == block.chapterNumber && note.startVerse in primaryCueVerses
        }
    }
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
        blockStyle = block.style,
    )
    val showChapterDropNumeral = chapterMarkerMode == ChapterMarkerMode.DROP_NUMERAL
    val showMarginChapterNumeral = chapterMarkerMode == ChapterMarkerMode.MARGIN_NUMERAL

    val selectionForBlock = activeSelection?.takeIf { it.chapterNumber == block.chapterNumber }
    val arrivalForBlock = arrivalHighlightVerse?.takeIf { it.first == block.chapterNumber }
    val tappedVerseForBlock = tappedVerseIndicator?.takeIf {
        it.bookId == block.bookId && it.chapterNumber == block.chapterNumber
    }?.verseNumber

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
        tappedVerseForBlock,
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
            tappedVerseNumber = tappedVerseForBlock,
            sliceStart = charSliceStart,
            sliceEnd = charSliceEnd,
            segmentWordOffset = { bookContent.wordOffsetForSegment(it) },
        )
    }

    val extraStartIndentDp = computeBlockExtraStartIndentDp(block.style, metrics, showChapterDropNumeral)
    val marginNumeralOverflowDp = if (showMarginChapterNumeral) {
        computeMarginNumeralOverflowDp(
            chapterNumber = block.chapterNumber,
            effectiveSp = metrics.effectiveSp,
            leftGutterDp = gutters.leftDp,
            extraStartIndentDp = extraStartIndentDp,
        )
    } else 0f
    val textStyle = buildScriptureBlockTextStyle(
        block = block,
        prevBlock = previousBlock,
        isFirstContentBlockOfChapter = isFirstContentBlockOfChapter,
        isContinuationSlice = isContinuationSlice,
        hasLeadWrap = showChapterDropNumeral,
        settings = settings,
        metrics = metrics,
        inkColor = palette.ink,
        secondaryInkColor = palette.inkSecondary,
        marginNumeralOverflowDp = marginNumeralOverflowDp,
    )
    val (topPadDp, botPadDp) = computeBlockVerticalPaddingDp(
        block = block,
        prevBlock = previousBlock,
        nextBlock = nextBlock,
        isPsalmBook = isPsalmBook,
        isFirstContentBlockOfChapter = isFirstContentBlockOfChapter,
        showPsalmChapterHeading = activePsalmHeading,
        isContinuationSlice = isContinuationSlice,
        gridDp = grid.value,
    )
    val extraStartIndent = extraStartIndentDp.dp

    val hasAnyMarginCue = blockFootnotes.isNotEmpty() || blockCrossRefs.isNotEmpty()
    // Key on plain text string (NOT builtText.annotated) so highlight/selection SpanStyle updates
    // NEVER wipe textGeometry to null or interrupt active selection/handle drags!
    var textGeometry by remember(block.id, charSliceStart, charSliceEnd, builtText.annotated.text) {
        mutableStateOf<BlockTextGeometry?>(null)
    }

    val minCueGapPx = with(density) { 18.dp.toPx() }
    val lineCues = remember(
        textGeometry,
        blockFootnotes,
        blockCrossRefs,
        cueNotes,
        charSliceStart,
        charSliceEnd,
    ) {
        computeLineAlignedMarginCues(
            geometry = textGeometry,
            builtText = builtText,
            segments = segments,
            blockFootnotes = blockFootnotes,
            blockCrossRefs = blockCrossRefs,
            blockNotes = cueNotes,
            charSliceStart = charSliceStart,
            minCueGapPx = minCueGapPx,
        )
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
            .padding(top = topPadDp.dp, bottom = botPadDp.dp)
    ) {
        if (activePsalmHeading) {
            PsalmChapterHeading(
                chapterNumber = block.chapterNumber,
                isAfterBookDivision = isAfterPsalmBookDiv,
                settings = settings,
                metrics = metrics,
                leftGutterW = leftGutterW,
                rightGutterW = rightGutterW,
                bookCode = bookContent.book.code,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.Top,
        ) {
            LeftGutterColumn(
                leftGutterW = leftGutterW,
                chapterNumber = block.chapterNumber,
                showMarginChapterNumeral = showMarginChapterNumeral,
                textGeometry = textGeometry,
                builtText = builtText,
                fontChoice = settings.fontChoice,
                fontFamily = fontFamily,
                fontSizeSp = settings.fontSizeSp,
            )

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

            val latestBuiltText by rememberUpdatedState(builtText)
            val latestHasActiveSelection by rememberUpdatedState(activeSelection != null)
            val latestOnPaginationEdgeTap by rememberUpdatedState(onPaginationEdgeTap)
            val latestAllowLeftEdgeTap by rememberUpdatedState(allowLeftEdgeTap)
            val latestAllowRightEdgeTap by rememberUpdatedState(allowRightEdgeTap)
            val latestPaginatedViewport by rememberUpdatedState(paginatedViewport)
            val latestHasHighlightAt by rememberUpdatedState(hasHighlightAt)
            val latestOnVerseTapped by rememberUpdatedState(onVerseTapped)
            val latestOnWordLongPressed by rememberUpdatedState(onWordLongPressed)
            val latestOnDragSelectRange by rememberUpdatedState(onDragSelectRange)
            val latestOnCrossBlockDragSelect by rememberUpdatedState(onCrossBlockDragSelect)
            val latestOnDragPointerRootYChanged by rememberUpdatedState(onDragPointerRootYChanged)
            val latestOnReferenceAnchorCaptured by rememberUpdatedState(onReferenceAnchorCaptured)
            val latestIsScrollInProgress by rememberUpdatedState(isScrollInProgress)
            val latestLayoutRegistry by rememberUpdatedState(layoutRegistry)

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
                        drawTappedVerseDottedUnderline(
                            geometry = textGeometry,
                            ranges = builtText.tappedVerseRenderedRanges,
                            color = palette.inkMuted.copy(alpha = 0.58f),
                        )
                        drawSelectionHairpinTerminals(
                            geometry = textGeometry,
                            selRange = selRange,
                            showStartHandle = showStartHandle,
                            showEndHandle = showEndHandle,
                            accentColor = palette.accent,
                        )
                    }
                    .scriptureBlockPointerGestures(
                        block = block,
                        charSliceStart = charSliceStart,
                        charSliceEnd = charSliceEnd,
                        builtTextProvider = { latestBuiltText },
                        hasActiveSelectionProvider = { latestHasActiveSelection },
                        haptics = haptics,
                        textGeometryProvider = { textGeometry },
                        textBoxCoordsProvider = { textBoxCoords },
                        isScrollInProgressProvider = { latestIsScrollInProgress() },
                        layoutRegistryProvider = { latestLayoutRegistry },
                        paginatedViewportProvider = { latestPaginatedViewport },
                        allowLeftEdgeTapProvider = { latestAllowLeftEdgeTap },
                        allowRightEdgeTapProvider = { latestAllowRightEdgeTap },
                        onPaginationEdgeTapProvider = { latestOnPaginationEdgeTap },
                        hasHighlightAtProvider = { latestHasHighlightAt },
                        onVerseTappedProvider = { latestOnVerseTapped },
                        onWordLongPressedProvider = { latestOnWordLongPressed },
                        onDragSelectRangeProvider = { latestOnDragSelectRange },
                        onCrossBlockDragSelectProvider = { latestOnCrossBlockDragSelect },
                        onDragPointerRootYChangedProvider = { latestOnDragPointerRootYChanged },
                        onReferenceAnchorCapturedProvider = { latestOnReferenceAnchorCaptured },
                    )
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
            }

            RightGutterSiglaColumn(
                rightGutterW = rightGutterW,
                lineCues = lineCues,
                block = block,
                blockNotes = cueNotes,
                onOpenReferences = onOpenReferences,
                onToggleNoteExpanded = onToggleNoteExpanded,
                onReferenceAnchorCaptured = onReferenceAnchorCaptured,
            )
        }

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
private fun EditorialSectionHeadingBlock(
    block: BlockEntity,
    previousBlock: BlockEntity?,
    bookCode: String,
    showSectionHeadings: Boolean,
    activePsalmHeading: Boolean,
    isAfterPsalmBookDiv: Boolean,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics,
    fontFamily: FontFamily,
    grid: Dp,
    leftGutterW: Dp,
    rightGutterW: Dp,
    modifier: Modifier = Modifier,
) {
    // Editorial headings (s1, s2): hidden visually by default per Rule 6, preserved in Accessibility Tree
    if (!showSectionHeadings) {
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
    val palette = LocalBsbPalette.current
    val (topPadDp, bottomPadDp) = computeEditorialHeadingPaddingDp(
        block = block,
        prevBlock = previousBlock,
        showPsalmHeading = activePsalmHeading,
        gridDp = grid.value,
    )
    Column(modifier = modifier.fillMaxWidth()) {
        if (activePsalmHeading) {
            PsalmChapterHeading(
                chapterNumber = block.chapterNumber,
                isAfterBookDivision = isAfterPsalmBookDiv,
                settings = settings,
                metrics = metrics,
                leftGutterW = leftGutterW,
                rightGutterW = rightGutterW,
                bookCode = bookCode,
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
                .padding(start = leftGutterW, end = rightGutterW, top = topPadDp.dp, bottom = bottomPadDp.dp)
                .semantics { heading() },
        )
    }
}

@Composable
private fun PsalmDivisionBlock(
    block: BlockEntity,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics,
    fontFamily: FontFamily,
    grid: Dp,
    halfGrid: Dp,
    leftGutterW: Dp,
    rightGutterW: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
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
}

@Composable
private fun PsalmAcrosticBlock(
    block: BlockEntity,
    bookCode: String,
    previousBlock: BlockEntity?,
    nextBlock: BlockEntity?,
    activePsalmHeading: Boolean,
    isAfterPsalmBookDiv: Boolean,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics,
    fontFamily: FontFamily,
    grid: Dp,
    halfGrid: Dp,
    leftGutterW: Dp,
    rightGutterW: Dp,
    modifier: Modifier = Modifier,
) {
    // Psalm 119 unified acrostic lockup (א · ALEPH) snapped to baseline grid
    val isHebrew = containsHebrew(block.text)
    val prevWasHebrewQa = previousBlock?.style == "qa" && containsHebrew(previousBlock.text)
    if (!isHebrew && prevWasHebrewQa) return

    val pairedLatin = if (isHebrew && nextBlock?.style == "qa" && !containsHebrew(nextBlock.text)) {
        nextBlock.text.trim()
    } else {
        null
    }
    val palette = LocalBsbPalette.current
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
                bookCode = bookCode,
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
}

private fun Modifier.scriptureBlockPointerGestures(
    block: BlockEntity,
    charSliceStart: Int,
    charSliceEnd: Int,
    builtTextProvider: () -> BuiltBlockText,
    hasActiveSelectionProvider: () -> Boolean,
    haptics: HapticFeedback,
    textGeometryProvider: () -> BlockTextGeometry?,
    textBoxCoordsProvider: () -> LayoutCoordinates?,
    isScrollInProgressProvider: () -> Boolean,
    layoutRegistryProvider: () -> ReaderBlockLayoutRegistry?,
    paginatedViewportProvider: () -> PaginatedTapViewport?,
    allowLeftEdgeTapProvider: () -> Boolean,
    allowRightEdgeTapProvider: () -> Boolean,
    onPaginationEdgeTapProvider: () -> ((Int) -> Unit)?,
    hasHighlightAtProvider: () -> ((BlockEntity, Int) -> Boolean)?,
    onVerseTappedProvider: () -> (BlockEntity, Int) -> Unit,
    onWordLongPressedProvider: () -> (BlockEntity, Int) -> Unit,
    onDragSelectRangeProvider: () -> (BlockEntity, Int, Int) -> Unit,
    onCrossBlockDragSelectProvider: () -> ((BlockEntity, Int, BlockEntity, Int) -> Unit)?,
    onDragPointerRootYChangedProvider: () -> ((Float?) -> Unit)?,
    onReferenceAnchorCapturedProvider: () -> ((Offset) -> Unit)?,
): Modifier = pointerInput(
    block.id,
    charSliceStart,
    charSliceEnd,
) {
    val bezelDeadZonePx = BEZEL_DEAD_ZONE_DP.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val wasScrollingOnDown = isScrollInProgressProvider()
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
            if (!wasScrollingOnDown && !isScrollInProgressProvider()) {
                longPressed = true
            } else {
                cancelled = true
            }
        }

        if (longPressed) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            val initialBuilt = builtTextProvider()
            val anchorRendered = textGeometryProvider()?.offsetForPosition(downPos) ?: 0
            val anchorRaw = initialBuilt.rawOffsetFor(anchorRendered)
            onWordLongPressedProvider()(block, anchorRaw)

            var lastHapticKey = block.id * 100_003 + anchorRaw
            var hasDraggedPastSlop = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                    if (!hasDraggedPastSlop) {
                        if ((change.position - downPos).getDistance() <= slop) continue
                        hasDraggedPastSlop = true
                    }
                    val coords = textBoxCoordsProvider()
                    val registry = layoutRegistryProvider()
                    val crossHandler = onCrossBlockDragSelectProvider()
                    if (registry != null && crossHandler != null && coords != null && coords.isAttached) {
                        val rootPos = coords.localToRoot(change.position)
                        onDragPointerRootYChangedProvider()?.invoke(rootPos.y)
                        val hit = registry.hitTest(rootPos)
                        if (hit != null) {
                            val key = hit.first.id * 100_003 + hit.second
                            if (key != lastHapticKey) {
                                lastHapticKey = key
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            crossHandler(block, anchorRaw, hit.first, hit.second)
                            continue
                        }
                    }
                    val curRendered = textGeometryProvider()?.offsetForPosition(change.position) ?: anchorRendered
                    val curRaw = builtTextProvider().rawOffsetFor(curRendered)
                    val key = block.id * 100_003 + curRaw
                    if (key != lastHapticKey) {
                        lastHapticKey = key
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onDragSelectRangeProvider()(block, anchorRaw, curRaw)
                }
            } finally {
                onDragPointerRootYChangedProvider()?.invoke(null)
            }
        } else {
            val tapPos = upPosition
            if (!cancelled && tapPos != null) {
                val renderedOff = textGeometryProvider()?.offsetForPosition(tapPos) ?: 0
                val rawOff = builtTextProvider().rawOffsetFor(renderedOff)
                val edgeHandler = onPaginationEdgeTapProvider()
                val hasActiveSel = hasActiveSelectionProvider()
                val tappedExistingHighlight = hasHighlightAtProvider()?.invoke(block, rawOff) == true
                if (edgeHandler != null && !hasActiveSel && !tappedExistingHighlight) {
                    val coords = textBoxCoordsProvider()
                    val vp = paginatedViewportProvider()
                    val allowLeft = allowLeftEdgeTapProvider()
                    val allowRight = allowRightEdgeTapProvider()
                    val zone = if (coords != null && coords.isAttached && vp != null && vp.widthPx > 0f) {
                        evaluatePaginationTapZone(
                            rootTapX = coords.localToRoot(tapPos).x,
                            viewportRootLeft = vp.rootLeftPx,
                            viewportWidthPx = vp.widthPx,
                            bezelDeadZonePx = bezelDeadZonePx,
                            allowLeftEdge = allowLeft,
                            allowRightEdge = allowRight,
                        )
                    } else {
                        val boxW = size.width.toFloat()
                        if (boxW > 0f) {
                            evaluatePaginationTapZone(
                                rootTapX = tapPos.x,
                                viewportRootLeft = 0f,
                                viewportWidthPx = boxW,
                                bezelDeadZonePx = 0f,
                                allowLeftEdge = allowLeft,
                                allowRightEdge = allowRight,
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
                val coords = textBoxCoordsProvider()
                if (coords != null && coords.isAttached) {
                    onReferenceAnchorCapturedProvider()?.invoke(coords.localToRoot(tapPos))
                }
                onVerseTappedProvider()(block, rawOff)
            }
        }
    }
}
