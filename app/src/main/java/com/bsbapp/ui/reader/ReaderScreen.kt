package com.bsbapp.ui.reader

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.repository.BookContent
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun ReaderScreen(
    uiState: ReaderUiState,
    isImmersive: Boolean,
    onOpenPicker: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: ReaderViewModel,
) {
    val palette = LocalBsbPalette.current
    val instantCut = LocalInstantCutMotion.current
    val context = LocalContext.current
    val view = LocalView.current

    // Gentle screen-awake only during active reading touches, then yields to normal idle timeout (Rule 18)
    var lastInteractionMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(uiState.settings.keepScreenAwake, lastInteractionMillis) {
        if (uiState.settings.keepScreenAwake) {
            view.keepScreenOn = true
            delay(180_000L)
            view.keepScreenOn = false
        } else {
            view.keepScreenOn = false
        }
    }
    DisposableEffect(Unit) {
        onDispose { view.keepScreenOn = false }
    }

    // Window brightness override inside settings sheet (Rule 15)
    LaunchedEffect(uiState.settings.brightnessOverride) {
        val act = context as? Activity ?: return@LaunchedEffect
        val lp = act.window.attributes
        lp.screenBrightness = if (uiState.settings.brightnessOverride < 0f) {
            android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            uiState.settings.brightnessOverride.coerceIn(0.05f, 1.0f)
        }
        act.window.attributes = lp
    }

    // Rule 14: System back gesture cleanly dismisses active sheets, selection, peek, or chrome first
    BackHandler(
        enabled = uiState.noteEditor != null ||
            uiState.referenceSheet != null ||
            uiState.activeSelection != null ||
            uiState.chromeVisible ||
            uiState.versePeek != null
    ) {
        when {
            uiState.noteEditor != null -> viewModel.dismissNoteEditor()
            uiState.referenceSheet != null -> viewModel.dismissReferenceSheet()
            uiState.activeSelection != null -> viewModel.clearSelection()
            uiState.chromeVisible -> viewModel.dismissChrome()
            uiState.versePeek != null -> viewModel.dismissVersePeek()
        }
    }

    val bookContent = uiState.bookContent

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.paper)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when {
                        ev.isCtrlPressed && ev.key == Key.K -> {
                            onOpenSearch()
                            true
                        }
                        ev.key == Key.Escape -> {
                            when {
                                uiState.noteEditor != null -> viewModel.dismissNoteEditor()
                                uiState.referenceSheet != null -> viewModel.dismissReferenceSheet()
                                uiState.activeSelection != null -> viewModel.clearSelection()
                                uiState.chromeVisible -> viewModel.dismissChrome()
                                uiState.versePeek != null -> viewModel.dismissVersePeek()
                            }
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
    ) {
        val availableWidthDp = maxWidth
        val availableHeightDp = maxHeight
        val isLandscapeSideSheet = availableWidthDp >= 600.dp
        val isCompactLandscape = availableWidthDp >= 600.dp && availableHeightDp < 500.dp
        val metrics = rememberReaderTypographyMetrics(uiState.settings, availableWidthDp, availableHeightDp)

        // When side-sheet is open in landscape, gently shift reading canvas width so text reads side-by-side!
        val sideSheetWidth = if (isLandscapeSideSheet && uiState.referenceSheet != null) 340.dp else 0.dp
        val canvasWidthDp = (availableWidthDp - sideSheetWidth).coerceAtLeast(280.dp)

        if (bookContent != null) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(canvasWidthDp)
                    .align(Alignment.CenterStart)
            ) {
                when (uiState.settings.readingMode) {
                    ReadingMode.SCROLL -> {
                        ScrollReaderCanvas(
                            uiState = uiState,
                            bookContent = bookContent,
                            metrics = metrics,
                            availableWidthDp = canvasWidthDp,
                            isImmersive = isImmersive,
                            onTouchActivity = { lastInteractionMillis = System.currentTimeMillis() },
                            viewModel = viewModel,
                        )
                    }
                    ReadingMode.PAGINATED -> {
                        PaginatedReaderCanvas(
                            uiState = uiState,
                            bookContent = bookContent,
                            metrics = metrics,
                            availableWidthDp = canvasWidthDp,
                            availableHeightDp = availableHeightDp,
                            isImmersive = isImmersive,
                            onTouchActivity = { lastInteractionMillis = System.currentTimeMillis() },
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }

        val enterAnim = if (instantCut) EnterTransition.None else fadeIn(tween(180))
        val exitAnim = if (instantCut) ExitTransition.None else fadeOut(tween(160))

        // Dissolving top chrome bar (Rule 14)
        AnimatedVisibility(
            visible = uiState.chromeVisible && uiState.activeSelection == null,
            enter = enterAnim,
            exit = exitAnim,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopChromeBar(
                headerReference = uiState.headerReference,
                returnPoint = uiState.returnPoint,
                fontChoice = uiState.settings.fontChoice,
                onReturnClick = { viewModel.returnToPreviousLocation() },
                onOpenPicker = onOpenPicker,
            )
        }

        // Contemplative VersePeekPill with 1-tap Ribbon drop & Menu button (Rule 6)
        AnimatedVisibility(
            visible = uiState.versePeek != null && uiState.activeSelection == null && uiState.referenceSheet == null,
            enter = enterAnim,
            exit = exitAnim,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .then(if (isImmersive) Modifier else Modifier.navigationBarsPadding())
                .padding(bottom = if (uiState.chromeVisible) 70.dp else 20.dp),
        ) {
            uiState.versePeek?.let { peek ->
                VersePeekPill(
                    peek = peek,
                    ribbons = uiState.ribbons,
                    fontChoice = uiState.settings.fontChoice,
                    onOpenReferences = { viewModel.openReferencesForVerse(peek.chapterNumber, peek.verseNumber) },
                    onAddNote = { viewModel.openNoteEditorForCurrentVerse() },
                    onDropRibbon = { ribbon ->
                        viewModel.dropRibbonAtVerse(ribbon, peek.chapterNumber, peek.verseNumber, peek.blockId)
                    },
                    onSummonChrome = { viewModel.showChrome() },
                    onDismiss = { viewModel.dismissVersePeek() },
                )
            }
        }

        // Quiet transient status notice
        if (uiState.transientMessage != null && uiState.activeSelection == null && uiState.referenceSheet == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(if (isImmersive) Modifier else Modifier.navigationBarsPadding())
                    .padding(bottom = if (uiState.chromeVisible) 72.dp else 18.dp)
                    .background(palette.surface)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                BasicText(
                    text = uiState.transientMessage,
                    style = TextStyle(
                        fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice),
                        fontSize = 12.5.sp,
                        color = palette.ink,
                    ),
                )
            }
        }

        // Dissolving thumb-reach bottom dock (Rule 14)
        AnimatedVisibility(
            visible = uiState.chromeVisible && uiState.activeSelection == null && uiState.referenceSheet == null && uiState.noteEditor == null,
            enter = enterAnim,
            exit = exitAnim,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderBottomDock(
                bookName = uiState.currentBook?.shortName ?: "BSB",
                chapterNumber = uiState.currentChapter,
                fontChoice = uiState.settings.fontChoice,
                onOpenPicker = onOpenPicker,
                onOpenLibrary = onOpenLibrary,
                onOpenSearch = onOpenSearch,
                onOpenSettings = onOpenSettings,
            )
        }

        // Compact multi-word / multi-verse selection action bar (Rule 17)
        uiState.activeSelection?.let { sel ->
            CompactSelectionBar(
                bookName = uiState.currentBook?.name ?: "",
                selection = sel,
                copyFormat = uiState.settings.copyFormat,
                fontChoice = uiState.settings.fontChoice,
                isCompactLandscape = isCompactLandscape,
                onNudgeStart = { viewModel.nudgeSelectionStart(it) },
                onNudgeEnd = { viewModel.nudgeSelectionEnd(it) },
                onExpandWholeVerse = { viewModel.expandSelectionWholeVerse() },
                onNudgeVerseRange = { viewModel.nudgeSelectionVerseRange(it) },
                onApplyHighlight = { color, style -> viewModel.applyHighlight(color, style) },
                onRemoveHighlight = { viewModel.removeSelectedHighlight() },
                onAddNote = { viewModel.openNoteEditorFromSelection() },
                onCopy = { fmt ->
                    val formatted = viewModel.formatSelectionForCopy(fmt)
                    if (formatted != null) {
                        copyTextToClipboard(context, formatted)
                        viewModel.clearSelection()
                        viewModel.showMessage("Copied (${fmt.label})")
                    }
                },
                onShare = { fmt ->
                    val formatted = viewModel.formatSelectionForCopy(fmt)
                    if (formatted != null) {
                        shareText(context, formatted)
                        viewModel.clearSelection()
                    }
                },
                onBookmark = { viewModel.toggleBookmarkForSelection() },
                onChangeCopyFormat = { viewModel.updateCopyFormat(it) },
                onClose = { viewModel.clearSelection() },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // Anchored Footnote & Cross-Reference Sheet: side-drawer in landscape, 55% bottom sheet in portrait!
        uiState.referenceSheet?.let { refSheet ->
            AnchoredReferenceSheet(
                sheet = refSheet,
                fontChoice = uiState.settings.fontChoice,
                isSideSheet = isLandscapeSideSheet,
                maxPortraitHeightDp = (availableHeightDp * 0.55f).coerceAtMost(460.dp),
                onJumpToTarget = { bId, ch, v ->
                    viewModel.dismissReferenceSheet()
                    viewModel.jumpToPassage(bId, ch, v, pushBackStack = true)
                },
                onDismiss = { viewModel.dismissReferenceSheet() },
                modifier = Modifier.align(if (isLandscapeSideSheet) Alignment.CenterEnd else Alignment.BottomCenter),
            )
        }

        // Margin Note Editor Sheet (Rule 17)
        uiState.noteEditor?.let { editor ->
            MarginNoteEditorSheet(
                editor = editor,
                bookName = uiState.currentBook?.name ?: "",
                fontChoice = uiState.settings.fontChoice,
                onBodyChange = { viewModel.updateNoteEditorBody(it) },
                onSave = { viewModel.saveActiveNote() },
                onDelete = { viewModel.deleteNote(editor.existingNoteId) },
                onDismiss = { viewModel.dismissNoteEditor() },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * Continuous Vertical Scroll Reader: renders chapters paragraph-by-paragraph in LazyColumn
 * with contemplative single-tap verse peek, rotation line anchoring, and immersive fullscreen.
 */
@Composable
private fun ScrollReaderCanvas(
    uiState: ReaderUiState,
    bookContent: BookContent,
    metrics: ReaderTypographyMetrics,
    availableWidthDp: Dp,
    isImmersive: Boolean,
    onTouchActivity: () -> Unit,
    viewModel: ReaderViewModel,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice)
    val listState = rememberLazyListState()

    val blocks = bookContent.blocks
    val firstContentBlockIdsByChapter = remember(bookContent.book.id, blocks.size) {
        val map = HashMap<Int, Int>()
        for (b in blocks) {
            if (b.isHeading == 0 && b.isParallelRef == 0 && b.style != "b" && b.style != "ms" && b.style != "mr" && b.style != "qa") {
                map.putIfAbsent(b.chapterNumber, b.id)
            }
        }
        map
    }
    val bookOpeningBlockId = firstContentBlockIdsByChapter[1]
    val widthBucket = (availableWidthDp.value / 80f).toInt()

    // Anchor scroll from live currentBlockId across jumps, mode toggles, font changes, and Portrait<->Landscape rotation
    LaunchedEffect(
        bookContent.book.id,
        uiState.scrollRequestNonce,
        uiState.settings.fontSizeSp,
        uiState.settings.showSectionHeadings,
        widthBucket,
    ) {
        val activeIdx = if (uiState.currentBlockId > 0) {
            blocks.indexOfFirst { it.id == uiState.currentBlockId }.takeIf { it >= 0 } ?: uiState.targetBlockIndex
        } else {
            uiState.targetBlockIndex
        }
        val targetItemIndex = if (uiState.currentChapter == 1 && uiState.currentVerse <= 1 && activeIdx <= 4) {
            0
        } else {
            (activeIdx + 1).coerceIn(0, blocks.size)
        }
        listState.scrollToItem(targetItemIndex)
    }

    LaunchedEffect(listState, bookContent.book.id) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (firstIdx, scrolling) ->
                if (scrolling) onTouchActivity()
                val blockIdx = (firstIdx - 1).coerceIn(0, (blocks.lastIndex).coerceAtLeast(0))
                val blk = blocks.getOrNull(blockIdx)
                if (blk != null) {
                    val v = blk.startVerse ?: 1
                    viewModel.onReadingPositionChanged(
                        chapterNumber = blk.chapterNumber,
                        verseNumber = v,
                        blockId = blk.id,
                        dissolveChrome = scrolling,
                    )
                }
            }
    }

    val narrowPortrait = availableWidthDp < 400.dp
    val baseH = if (narrowPortrait) 6.dp else 10.dp
    val horizontalMargin = (baseH * uiState.settings.marginScale).coerceIn(4.dp, 26.dp)
    val insetsMod = if (isImmersive) {
        Modifier.displayCutoutPadding().padding(top = 6.dp)
    } else {
        Modifier.displayCutoutPadding().statusBarsPadding().navigationBarsPadding()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(insetsMod),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Understated running margin header (tapping header summons navigation chrome directly!)
        Row(
            modifier = Modifier
                .widthIn(max = metrics.maxMeasureDp)
                .fillMaxWidth()
                .clickable { viewModel.toggleChrome() }
                .padding(horizontal = horizontalMargin + (if (narrowPortrait) 18.dp else 24.dp), vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "${bookContent.book.name.uppercase()}  ·  CH. ${uiState.currentChapter}",
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 0.14.sp,
                    color = palette.inkMuted,
                ),
            )
            val rp = uiState.returnPoint
            if (rp != null) {
                BasicText(
                    text = "↩ ${rp.label}",
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 11.5.sp,
                        color = palette.accent,
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = Modifier
                        .background(palette.surface)
                        .clickable { viewModel.returnToPreviousLocation() }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            } else {
                BasicText(
                    text = "BSB",
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 10.sp,
                        letterSpacing = 0.14.sp,
                        color = palette.inkMuted,
                    ),
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = metrics.maxMeasureDp)
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = horizontalMargin,
                end = horizontalMargin,
                top = 2.dp,
                bottom = 84.dp,
            ),
        ) {
            item(key = "book_header_${bookContent.book.id}") {
                BookTitleHeader(book = bookContent.book, settings = uiState.settings)
            }

            itemsIndexed(
                items = blocks,
                key = { _, blk -> blk.id },
            ) { index, block ->
                val prev = if (index > 0) blocks[index - 1] else null
                ScriptureParagraphBlock(
                    block = block,
                    previousBlock = prev,
                    bookContent = bookContent,
                    settings = uiState.settings,
                    metrics = metrics,
                    highlights = uiState.bookHighlights,
                    notes = uiState.bookNotes,
                    expandedNoteIds = uiState.expandedNoteIds,
                    activeSelection = uiState.activeSelection,
                    arrivalHighlightVerse = uiState.arrivalHighlightVerse,
                    narrowPortraitGutters = narrowPortrait,
                    isFirstContentBlockOfChapter = firstContentBlockIdsByChapter[block.chapterNumber] == block.id,
                    isBookOpeningBlock = block.id == bookOpeningBlockId,
                    onVerseTapped = { blk, rawOff ->
                        onTouchActivity()
                        viewModel.onVerseTapped(blk, rawOff)
                    },
                    onWordLongPressed = { blk, rawOff ->
                        onTouchActivity()
                        viewModel.startWordSelection(blk, rawOff)
                    },
                    onOpenReferences = { blk ->
                        onTouchActivity()
                        viewModel.openReferencesForBlock(blk)
                    },
                    onToggleNoteExpanded = { noteId -> viewModel.toggleMarginNoteExpanded(noteId) },
                    onEditNote = { note -> viewModel.openNoteEditorForExisting(note) },
                )
            }

            item(key = "book_footer_${bookContent.book.id}") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 28.dp, bottom = 24.dp, start = 24.dp, end = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = "← Previous Book",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, color = palette.inkSecondary),
                        modifier = Modifier.clickable { viewModel.navigateAdjacentBook(-1) }.padding(8.dp),
                    )
                    BasicText(
                        text = "Next Book →",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, color = palette.accent, fontWeight = FontWeight.Medium),
                        modifier = Modifier.clickable { viewModel.navigateAdjacentBook(1) }.padding(8.dp),
                    )
                }
            }
        }
    }
}

/**
 * Spatial Pagination Reader with Anchor-First Reflow, true tablet/foldable Two-Page Spread
 * (single centered column on landscape phones!), and accurate non-clipping viewport height.
 */
@Composable
private fun PaginatedReaderCanvas(
    uiState: ReaderUiState,
    bookContent: BookContent,
    metrics: ReaderTypographyMetrics,
    availableWidthDp: Dp,
    availableHeightDp: Dp,
    isImmersive: Boolean,
    onTouchActivity: () -> Unit,
    viewModel: ReaderViewModel,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice)
    val isTwoPageSpread = metrics.allowTwoPageSpread
    val narrowPortrait = availableWidthDp < 400.dp
    val baseH = if (narrowPortrait) 6.dp else 10.dp
    val horizontalMargin = (baseH * uiState.settings.marginScale).coerceIn(4.dp, 26.dp)

    val columnWidthDp = if (isTwoPageSpread) {
        ((availableWidthDp.value - 52f) / 2f).coerceAtMost(metrics.maxMeasureDp.value)
    } else {
        minOf(availableWidthDp.value - horizontalMargin.value * 2f, metrics.maxMeasureDp.value)
    }
    // Never clamp pageHeightDp above actual landscape viewport height!
    val chromeAllowance = if (isImmersive) 62f else 96f
    val pageHeightDp = (availableHeightDp.value - chromeAllowance).coerceAtLeast(160f)

    val anchorBlockId = uiState.currentBlockId.takeIf { it > 0 }
        ?: bookContent.blocks.getOrNull(uiState.targetBlockIndex)?.id
        ?: bookContent.blocks.firstOrNull()?.id
        ?: 0

    var paginated by remember(
        bookContent.book.id,
        uiState.scrollRequestNonce,
        uiState.settings.fontChoice,
        uiState.settings.fontSizeSp,
        uiState.settings.lineHeightMultiplier,
        uiState.settings.showSectionHeadings,
        columnWidthDp.toInt(),
        pageHeightDp.toInt(),
    ) {
        mutableStateOf(
            BookPaginator.buildAnchoredPageImmediate(
                content = bookContent,
                settings = uiState.settings,
                metrics = metrics,
                columnWidthDp = columnWidthDp,
                pageHeightDp = pageHeightDp,
                anchorBlockId = anchorBlockId,
            )
        )
    }
    var currentPageIdx by remember(
        bookContent.book.id,
        uiState.scrollRequestNonce,
        uiState.settings.fontChoice,
        uiState.settings.fontSizeSp,
        uiState.settings.lineHeightMultiplier,
        uiState.settings.showSectionHeadings,
        columnWidthDp.toInt(),
        pageHeightDp.toInt(),
    ) {
        mutableIntStateOf(paginated.anchoredPageIndex)
    }

    LaunchedEffect(
        bookContent.book.id,
        uiState.scrollRequestNonce,
        uiState.settings.fontChoice,
        uiState.settings.fontSizeSp,
        uiState.settings.lineHeightMultiplier,
        uiState.settings.showSectionHeadings,
        columnWidthDp.toInt(),
        pageHeightDp.toInt(),
    ) {
        val full = BookPaginator.paginateFullBook(
            content = bookContent,
            settings = uiState.settings,
            metrics = metrics,
            columnWidthDp = columnWidthDp,
            pageHeightDp = pageHeightDp,
            anchorBlockId = anchorBlockId,
        )
        paginated = full
        currentPageIdx = if (isTwoPageSpread) (full.anchoredPageIndex / 2) * 2 else full.anchoredPageIndex
    }

    val firstContentBlockIdsByChapter = remember(bookContent.book.id) {
        val map = HashMap<Int, Int>()
        for (b in bookContent.blocks) {
            if (b.isHeading == 0 && b.isParallelRef == 0 && b.style != "b" && b.style != "ms" && b.style != "mr" && b.style != "qa") {
                map.putIfAbsent(b.chapterNumber, b.id)
            }
        }
        map
    }
    val bookOpeningBlockId = firstContentBlockIdsByChapter[1]
    val pageStep = if (isTwoPageSpread) 2 else 1

    fun turnPage(delta: Int) {
        onTouchActivity()
        val pages = paginated.pages
        if (pages.isEmpty()) return
        val next = currentPageIdx + delta * pageStep
        when {
            next < 0 -> viewModel.navigateAdjacentBook(-1)
            next >= pages.size -> viewModel.navigateAdjacentBook(1)
            else -> {
                currentPageIdx = next
                val targetPage = pages[next]
                val firstBlk = targetPage.blocks.firstOrNull()
                viewModel.onReadingPositionChanged(
                    chapterNumber = targetPage.startChapter,
                    verseNumber = targetPage.startVerse,
                    blockId = firstBlk?.id ?: 0,
                    dissolveChrome = true,
                )
            }
        }
    }

    var dragAccum by remember { mutableFloatStateOf(0f) }
    val insetsMod = if (isImmersive) {
        Modifier.displayCutoutPadding().padding(top = 6.dp, bottom = 4.dp)
    } else {
        Modifier.displayCutoutPadding().statusBarsPadding().navigationBarsPadding()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.key) {
                        Key.DirectionRight, Key.PageDown, Key.Spacebar -> { turnPage(1); true }
                        Key.DirectionLeft, Key.PageUp -> { turnPage(-1); true }
                        else -> false
                    }
                } else false
            }
            .pointerInput(paginated.pages.size, currentPageIdx, isTwoPageSpread) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                    onDragEnd = {
                        if (dragAccum < -64f) turnPage(1)
                        else if (dragAccum > 64f) turnPage(-1)
                        dragAccum = 0f
                    },
                )
            }
            .pointerInput(paginated.pages.size, currentPageIdx, isTwoPageSpread, uiState.activeSelection) {
                detectTapGestures { tapOffset ->
                    onTouchActivity()
                    if (uiState.activeSelection != null) {
                        viewModel.clearSelection()
                        return@detectTapGestures
                    }
                    val totalW = size.width.toFloat()
                    val bezelDeadZonePx = 16.dp.toPx()
                    if (tapOffset.x < bezelDeadZonePx || tapOffset.x > totalW - bezelDeadZonePx) {
                        return@detectTapGestures
                    }
                    val frac = tapOffset.x / totalW
                    when {
                        frac < 0.24f -> turnPage(-1)
                        frac > 0.76f -> turnPage(1)
                        else -> viewModel.toggleChrome()
                    }
                }
            }
    ) {
        val leftPage = paginated.pages.getOrNull(currentPageIdx)
        val rightPage = if (isTwoPageSpread) paginated.pages.getOrNull(currentPageIdx + 1) else null

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(insetsMod),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = if (isTwoPageSpread) availableWidthDp else metrics.maxMeasureDp)
                    .fillMaxWidth()
                    .clickable { viewModel.toggleChrome() }
                    .padding(horizontal = horizontalMargin + (if (narrowPortrait) 18.dp else 24.dp), vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = if (leftPage != null) "${bookContent.book.name.uppercase()}  ·  CH. ${leftPage.startChapter}" else bookContent.book.name.uppercase(),
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 10.sp,
                        letterSpacing = 0.14.sp,
                        color = palette.inkMuted,
                    ),
                )
                val rp = uiState.returnPoint
                if (rp != null) {
                    BasicText(
                        text = "↩ ${rp.label}",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 11.5.sp,
                            color = palette.accent,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = Modifier
                            .background(palette.surface)
                            .clickable { viewModel.returnToPreviousLocation() }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = if (isTwoPageSpread) availableWidthDp else metrics.maxMeasureDp)
                    .fillMaxWidth()
                    .padding(horizontal = horizontalMargin),
            ) {
                if (leftPage != null) {
                    PageColumnContent(
                        page = leftPage,
                        bookContent = bookContent,
                        uiState = uiState,
                        metrics = metrics,
                        narrowPortrait = narrowPortrait,
                        firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                        bookOpeningBlockId = bookOpeningBlockId,
                        onTouchActivity = onTouchActivity,
                        onTurnPage = ::turnPage,
                        viewModel = viewModel,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }

                if (isTwoPageSpread) {
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        palette.spineShadow,
                                        Color.Transparent,
                                    )
                                )
                            )
                    )
                    if (rightPage != null) {
                        PageColumnContent(
                            page = rightPage,
                            bookContent = bookContent,
                            uiState = uiState,
                            metrics = metrics,
                            narrowPortrait = false,
                            firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                            bookOpeningBlockId = bookOpeningBlockId,
                            onTouchActivity = onTouchActivity,
                            onTurnPage = ::turnPage,
                            viewModel = viewModel,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            Row(
                modifier = Modifier
                    .widthIn(max = if (isTwoPageSpread) availableWidthDp else metrics.maxMeasureDp)
                    .fillMaxWidth()
                    .padding(horizontal = horizontalMargin + (if (narrowPortrait) 18.dp else 24.dp), vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val folioLabel = if (paginated.isFullBookComplete && paginated.pages.isNotEmpty()) {
                    if (isTwoPageSpread && rightPage != null) {
                        "${currentPageIdx + 1}–${currentPageIdx + 2} / ${paginated.pages.size}"
                    } else {
                        "${currentPageIdx + 1} / ${paginated.pages.size}"
                    }
                } else {
                    ""
                }
                BasicText(
                    text = leftPage?.let { "${bookContent.book.shortName} ${it.startChapter}:${it.startVerse}" } ?: "",
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 10.5.sp,
                        color = palette.inkMuted,
                        fontFeatureSettings = "onum",
                    ),
                )
                BasicText(
                    text = folioLabel,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 10.5.sp,
                        color = palette.inkMuted,
                        fontFeatureSettings = "onum",
                    ),
                )
            }
        }
    }
}

@Composable
private fun PageColumnContent(
    page: BookPage,
    bookContent: BookContent,
    uiState: ReaderUiState,
    metrics: ReaderTypographyMetrics,
    narrowPortrait: Boolean,
    firstContentBlockIdsByChapter: Map<Int, Int>,
    bookOpeningBlockId: Int?,
    onTouchActivity: () -> Unit,
    onTurnPage: (Int) -> Unit,
    viewModel: ReaderViewModel,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        userScrollEnabled = true,
        contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
    ) {
        if (page.showBookHeader) {
            item(key = "pg_header_${bookContent.book.id}") {
                BookTitleHeader(book = bookContent.book, settings = uiState.settings)
            }
        }
        itemsIndexed(
            items = page.blocks,
            key = { _, blk -> blk.id },
        ) { idx, block ->
            val prev = if (idx > 0) page.blocks[idx - 1] else null
            ScriptureParagraphBlock(
                block = block,
                previousBlock = prev,
                bookContent = bookContent,
                settings = uiState.settings,
                metrics = metrics,
                highlights = uiState.bookHighlights,
                notes = uiState.bookNotes,
                expandedNoteIds = uiState.expandedNoteIds,
                activeSelection = uiState.activeSelection,
                arrivalHighlightVerse = uiState.arrivalHighlightVerse,
                narrowPortraitGutters = narrowPortrait,
                isFirstContentBlockOfChapter = firstContentBlockIdsByChapter[block.chapterNumber] == block.id,
                isBookOpeningBlock = block.id == bookOpeningBlockId,
                onVerseTapped = { blk, rawOff ->
                    onTouchActivity()
                    viewModel.onVerseTapped(blk, rawOff)
                },
                onWordLongPressed = { blk, rawOff ->
                    onTouchActivity()
                    viewModel.startWordSelection(blk, rawOff)
                },
                onOpenReferences = { blk ->
                    onTouchActivity()
                    viewModel.openReferencesForBlock(blk)
                },
                onToggleNoteExpanded = { noteId -> viewModel.toggleMarginNoteExpanded(noteId) },
                onEditNote = { note -> viewModel.openNoteEditorForExisting(note) },
                onPaginationEdgeTap = { delta -> onTurnPage(delta) },
            )
        }
    }
}

private fun copyTextToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("BSB Scripture", text))
}

private fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share passage"))
}
