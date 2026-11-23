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
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.platform.LocalDensity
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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.merge
import kotlin.math.roundToInt

/**
 * Physical hinge posture observed via Jetpack WindowManager FoldingFeature (Refinement 7.2).
 */
data class HingePosture(
    val isTabletopHalfOpened: Boolean = false,
    val topHalfHeightPx: Int = 0,
    val hingeHeightPx: Int = 0,
    val isVerticalFold: Boolean = false,
    val hingeWidthPx: Int = 0,
)

@Composable
fun ReaderScreen(
    uiState: ReaderUiState,
    isImmersive: Boolean,
    hingePosture: HingePosture,
    volumeKeyEvents: SharedFlow<Int>,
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
    val density = LocalDensity.current

    // Local preview-key volume channel merged with Activity-level hardware dispatchKeyEvent
    val localVolumeEvents = remember { MutableSharedFlow<Int>(extraBufferCapacity = 4) }
    val mergedVolumeEvents = remember(volumeKeyEvents, localVolumeEvents) {
        merge(volumeKeyEvents, localVolumeEvents)
    }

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

    BackHandler(
        enabled = uiState.noteEditor != null ||
            uiState.referenceSheet != null ||
            uiState.displaySheetVisible ||
            uiState.activeSelection != null ||
            uiState.chromeVisible ||
            uiState.versePeek != null
    ) {
        when {
            uiState.noteEditor != null -> viewModel.dismissNoteEditor()
            uiState.referenceSheet != null -> viewModel.dismissReferenceSheet()
            uiState.displaySheetVisible -> viewModel.dismissDisplaySheet()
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
                                uiState.displaySheetVisible -> viewModel.dismissDisplaySheet()
                                uiState.activeSelection != null -> viewModel.clearSelection()
                                uiState.chromeVisible -> viewModel.dismissChrome()
                                uiState.versePeek != null -> viewModel.dismissVersePeek()
                            }
                            true
                        }
                        uiState.settings.volumeKeyPageTurn &&
                            uiState.noteEditor == null &&
                            uiState.referenceSheet == null &&
                            !uiState.displaySheetVisible &&
                            uiState.activeSelection == null &&
                            (ev.key == Key.VolumeDown || ev.key == Key.VolumeUp) -> {
                            localVolumeEvents.tryEmit(if (ev.key == Key.VolumeDown) 1 else -1)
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
        val isFlexTabletop = hingePosture.isTabletopHalfOpened && hingePosture.topHalfHeightPx > 0
        val topHalfHeightDp = if (isFlexTabletop) {
            with(density) { hingePosture.topHalfHeightPx.toDp() }.coerceIn(180.dp, availableHeightDp - 140.dp)
        } else {
            availableHeightDp
        }
        val hingeGapDp = if (isFlexTabletop) {
            with(density) { hingePosture.hingeHeightPx.toDp() }.coerceAtLeast(8.dp)
        } else {
            0.dp
        }

        val isLandscapeSideSheet = !isFlexTabletop && availableWidthDp >= 600.dp
        val isCompactLandscape = !isFlexTabletop && availableWidthDp >= 600.dp && availableHeightDp < 500.dp
        val isNarrowScreen = availableWidthDp < 380.dp

        val activeCanvasHeightDp = if (isFlexTabletop) topHalfHeightDp else availableHeightDp
        val metrics = rememberReaderTypographyMetrics(uiState.settings, availableWidthDp, activeCanvasHeightDp)

        val hasActiveSideSheet = isLandscapeSideSheet &&
            (uiState.referenceSheet != null || uiState.displaySheetVisible)
        val sideSheetWidth = if (hasActiveSideSheet) 340.dp else 0.dp
        val canvasWidthDp = (availableWidthDp - sideSheetWidth).coerceAtLeast(280.dp)

        val enterAnim = if (instantCut) EnterTransition.None else fadeIn(tween(180))
        val exitAnim = if (instantCut) ExitTransition.None else fadeOut(tween(160))

        @Composable
        fun ScriptureCanvasContent(
            canvasW: Dp,
            canvasH: Dp,
            immersive: Boolean,
        ) {
            if (bookContent != null) {
                when (uiState.settings.readingMode) {
                    ReadingMode.SCROLL -> {
                        ScrollReaderCanvas(
                            uiState = uiState,
                            bookContent = bookContent,
                            metrics = metrics,
                            viewportWidthDp = availableWidthDp,
                            isImmersive = immersive,
                            isFlexTabletop = isFlexTabletop,
                            volumeKeyEvents = mergedVolumeEvents,
                            onOpenPicker = onOpenPicker,
                            onTouchActivity = { lastInteractionMillis = System.currentTimeMillis() },
                            viewModel = viewModel,
                        )
                    }
                    ReadingMode.PAGINATED -> {
                        PaginatedReaderCanvas(
                            uiState = uiState,
                            bookContent = bookContent,
                            metrics = metrics,
                            availableWidthDp = canvasW,
                            availableHeightDp = canvasH,
                            isImmersive = immersive,
                            hingeWidthDp = if (hingePosture.isVerticalFold) {
                                with(density) { hingePosture.hingeWidthPx.toDp() }.coerceAtLeast(24.dp)
                            } else {
                                24.dp
                            },
                            volumeKeyEvents = mergedVolumeEvents,
                            onOpenPicker = onOpenPicker,
                            onTouchActivity = { lastInteractionMillis = System.currentTimeMillis() },
                            viewModel = viewModel,
                        )
                    }
                }
            } else {
                // Zero blank cream flash & zero spinners on cold start / first-launch gunzip.
                val last = uiState.settings.lastRead
                val fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .displayCutoutPadding()
                        .padding(top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = metrics.maxMeasureDp)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        BasicText(
                            text = "${last.bookName.uppercase()}  ·  CH. ${last.chapterNumber}",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 10.sp, letterSpacing = 0.14.sp, color = palette.inkMuted),
                        )
                        BasicText(
                            text = "BSB",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 10.sp, letterSpacing = 0.14.sp, color = palette.inkMuted),
                        )
                    }
                    BookTitleHeaderRaw(
                        bookName = last.bookName,
                        subtitle = if (last.chapterNumber > 1) "Chapter ${last.chapterNumber}" else null,
                        settings = uiState.settings,
                    )
                }
            }
        }

        if (isFlexTabletop) {
            // Galaxy Z Flip 6 Tabletop / Flex Mode: Scripture strictly above the physical crease,
            // sheets / selection / Aa display controls / dock strictly below the crease (Refinement 7.2).
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topHalfHeightDp)
                ) {
                    ScriptureCanvasContent(
                        canvasW = availableWidthDp,
                        canvasH = topHalfHeightDp,
                        immersive = isImmersive,
                    )
                    androidx.compose.animation.AnimatedVisibility(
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
                }

                // Hinge dead-zone strip
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(hingeGapDp)
                        .background(palette.surfaceSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                }

                // Bottom half deck below the physical crease
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(palette.surface),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    when {
                        uiState.noteEditor != null -> {
                            MarginNoteEditorSheet(
                                editor = uiState.noteEditor,
                                bookName = uiState.currentBook?.name ?: "",
                                fontChoice = uiState.settings.fontChoice,
                                isFlexBottomDeck = true,
                                onBodyChange = { viewModel.updateNoteEditorBody(it) },
                                onStartNewNote = { viewModel.startFreshNoteInActiveEditor() },
                                onSave = { viewModel.saveActiveNote() },
                                onDelete = { viewModel.deleteNote(uiState.noteEditor.existingNoteId) },
                                onDismiss = { viewModel.dismissNoteEditor() },
                            )
                        }
                        uiState.referenceSheet != null -> {
                            AnchoredReferenceSheet(
                                sheet = uiState.referenceSheet,
                                fontChoice = uiState.settings.fontChoice,
                                isSideSheet = false,
                                isFlexBottomDeck = true,
                                maxPortraitHeightDp = availableHeightDp - topHalfHeightDp,
                                onJumpToTarget = { bId, ch, v ->
                                    viewModel.dismissReferenceSheet()
                                    viewModel.jumpToPassage(bId, ch, v, pushBackStack = true)
                                },
                                onDismiss = { viewModel.dismissReferenceSheet() },
                            )
                        }
                        uiState.displaySheetVisible -> {
                            LiveDisplaySheet(
                                settings = uiState.settings,
                                viewModel = viewModel,
                                isSideSheet = false,
                                isFlexBottomDeck = true,
                                maxPortraitHeightDp = availableHeightDp - topHalfHeightDp,
                                onOpenFullSettings = {
                                    viewModel.dismissDisplaySheet()
                                    onOpenSettings()
                                },
                                onDismiss = { viewModel.dismissDisplaySheet() },
                            )
                        }
                        uiState.activeSelection != null -> {
                            CompactSelectionBar(
                                bookName = uiState.currentBook?.name ?: "",
                                selection = uiState.activeSelection,
                                copyFormat = uiState.settings.copyFormat,
                                fontChoice = uiState.settings.fontChoice,
                                isCompactLandscape = false,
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
                            )
                        }
                        else -> {
                            // Calm Tabletop resting deck: verse peek + transient status + thumb dock below crease
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    when {
                                        uiState.versePeek != null -> {
                                            VersePeekPill(
                                                peek = uiState.versePeek,
                                                ribbons = uiState.ribbons,
                                                fontChoice = uiState.settings.fontChoice,
                                                isNarrowScreen = isNarrowScreen,
                                                onOpenPicker = {
                                                    viewModel.dismissVersePeek()
                                                    onOpenPicker()
                                                },
                                                onOpenReferences = {
                                                    viewModel.openReferencesForVerse(
                                                        uiState.versePeek.chapterNumber,
                                                        uiState.versePeek.verseNumber,
                                                    )
                                                },
                                                onAddNote = { viewModel.openNoteEditorForCurrentVerse(forceNew = false) },
                                                onDropRibbon = { ribbon ->
                                                    viewModel.dropRibbonAtVerse(
                                                        ribbon,
                                                        uiState.versePeek.chapterNumber,
                                                        uiState.versePeek.verseNumber,
                                                        uiState.versePeek.blockId,
                                                    )
                                                },
                                                onSummonChrome = { viewModel.showChrome() },
                                            )
                                        }
                                        uiState.transientMessage != null -> {
                                            BasicText(
                                                text = uiState.transientMessage,
                                                style = TextStyle(
                                                    fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice),
                                                    fontSize = 13.sp,
                                                    color = palette.inkSecondary,
                                                ),
                                            )
                                        }
                                        else -> {
                                            BasicText(
                                                text = uiState.headerReference,
                                                style = TextStyle(
                                                    fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice),
                                                    fontSize = 13.sp,
                                                    color = palette.inkMuted,
                                                ),
                                            )
                                        }
                                    }
                                }
                                ReaderBottomDock(
                                    bookName = uiState.currentBook?.shortName ?: "BSB",
                                    chapterNumber = uiState.currentChapter,
                                    fontChoice = uiState.settings.fontChoice,
                                    onOpenPicker = onOpenPicker,
                                    onOpenLibrary = onOpenLibrary,
                                    onOpenSearch = onOpenSearch,
                                    onOpenDisplay = { viewModel.openDisplaySheet() },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Standard Portrait, Landscape, & Unfolded Tablet / Z Fold 6 layout
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(canvasWidthDp)
                    .align(Alignment.CenterStart)
            ) {
                ScriptureCanvasContent(
                    canvasW = canvasWidthDp,
                    canvasH = availableHeightDp,
                    immersive = isImmersive,
                )
            }

            AnimatedVisibility(
                visible = uiState.chromeVisible && uiState.activeSelection == null && !uiState.displaySheetVisible,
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

            AnimatedVisibility(
                visible = uiState.versePeek != null &&
                    uiState.activeSelection == null &&
                    uiState.referenceSheet == null &&
                    !uiState.displaySheetVisible,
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
                        isNarrowScreen = isNarrowScreen,
                        onOpenPicker = {
                            viewModel.dismissVersePeek()
                            onOpenPicker()
                        },
                        onOpenReferences = { viewModel.openReferencesForVerse(peek.chapterNumber, peek.verseNumber) },
                        onAddNote = { viewModel.openNoteEditorForCurrentVerse(forceNew = false) },
                        onDropRibbon = { ribbon ->
                            viewModel.dropRibbonAtVerse(ribbon, peek.chapterNumber, peek.verseNumber, peek.blockId)
                        },
                        onSummonChrome = { viewModel.showChrome() },
                    )
                }
            }

            if (uiState.transientMessage != null &&
                uiState.activeSelection == null &&
                uiState.referenceSheet == null &&
                !uiState.displaySheetVisible
            ) {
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

            AnimatedVisibility(
                visible = uiState.chromeVisible &&
                    uiState.activeSelection == null &&
                    uiState.referenceSheet == null &&
                    uiState.noteEditor == null &&
                    !uiState.displaySheetVisible,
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
                    onOpenDisplay = { viewModel.openDisplaySheet() },
                )
            }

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

            if (uiState.displaySheetVisible) {
                LiveDisplaySheet(
                    settings = uiState.settings,
                    viewModel = viewModel,
                    isSideSheet = isLandscapeSideSheet,
                    isFlexBottomDeck = false,
                    maxPortraitHeightDp = (availableHeightDp * 0.48f).coerceIn(260.dp, 460.dp),
                    onOpenFullSettings = {
                        viewModel.dismissDisplaySheet()
                        onOpenSettings()
                    },
                    onDismiss = { viewModel.dismissDisplaySheet() },
                    modifier = Modifier.align(if (isLandscapeSideSheet) Alignment.CenterEnd else Alignment.BottomCenter),
                )
            }

            uiState.referenceSheet?.let { refSheet ->
                AnchoredReferenceSheet(
                    sheet = refSheet,
                    fontChoice = uiState.settings.fontChoice,
                    isSideSheet = isLandscapeSideSheet,
                    isFlexBottomDeck = false,
                    maxPortraitHeightDp = (availableHeightDp * 0.55f).coerceAtMost(460.dp),
                    onJumpToTarget = { bId, ch, v ->
                        viewModel.dismissReferenceSheet()
                        viewModel.jumpToPassage(bId, ch, v, pushBackStack = true)
                    },
                    onDismiss = { viewModel.dismissReferenceSheet() },
                    modifier = Modifier.align(if (isLandscapeSideSheet) Alignment.CenterEnd else Alignment.BottomCenter),
                )
            }

            uiState.noteEditor?.let { editor ->
                MarginNoteEditorSheet(
                    editor = editor,
                    bookName = uiState.currentBook?.name ?: "",
                    fontChoice = uiState.settings.fontChoice,
                    isFlexBottomDeck = false,
                    onBodyChange = { viewModel.updateNoteEditorBody(it) },
                    onStartNewNote = { viewModel.startFreshNoteInActiveEditor() },
                    onSave = { viewModel.saveActiveNote() },
                    onDelete = { viewModel.deleteNote(editor.existingNoteId) },
                    onDismiss = { viewModel.dismissNoteEditor() },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

/**
 * Continuous Vertical Scroll Reader:
 * - Persists & restores exact proportional blockScrollFraction inside long narrative paragraphs
 *   (with clean index 0 BookTitleHeader handling — Refinement 5).
 * - Tapping the 36dp+ top running book/chapter header opens the Passage Picker in 1 tap (Refinement 2).
 * - Supports hardware Volume Up/Down ~85% viewport scrolling when enabled (Refinement 6.3).
 */
@Composable
private fun ScrollReaderCanvas(
    uiState: ReaderUiState,
    bookContent: BookContent,
    metrics: ReaderTypographyMetrics,
    viewportWidthDp: Dp,
    isImmersive: Boolean,
    isFlexTabletop: Boolean,
    volumeKeyEvents: kotlinx.coroutines.flow.Flow<Int>,
    onOpenPicker: () -> Unit,
    onTouchActivity: () -> Unit,
    viewModel: ReaderViewModel,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice)
    val instantCut = LocalInstantCutMotion.current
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
    val isLandscapeViewport = viewportWidthDp >= 600.dp

    // Hardware Volume Keys step smoothly by ~85% viewport height (Refinement 6.3)
    LaunchedEffect(volumeKeyEvents, instantCut) {
        volumeKeyEvents.collect { delta ->
            onTouchActivity()
            val vpH = listState.layoutInfo.viewportSize.height.coerceAtLeast(240)
            val stepPx = delta * vpH * 0.85f
            if (instantCut) {
                listState.scrollBy(stepPx)
            } else {
                listState.animateScrollBy(stepPx)
            }
        }
    }

    // Restore exact proportional position inside the anchored paragraph block (Refinement 5).
    // Keyed on typography settings & orientation (NOT side-sheet width) so opening the 340dp
    // landscape side-sheet never yanks scroll position while live Aa slider drags stay locked!
    LaunchedEffect(
        bookContent.book.id,
        uiState.scrollRequestNonce,
        uiState.settings.fontChoice,
        uiState.settings.fontSizeSp,
        uiState.settings.lineHeightMultiplier,
        uiState.settings.marginScale,
        uiState.settings.showSectionHeadings,
        uiState.settings.showVerseNumbers,
        isLandscapeViewport,
        isFlexTabletop,
    ) {
        val activeIdx = if (uiState.currentBlockId > 0) {
            blocks.indexOfFirst { it.id == uiState.currentBlockId }.takeIf { it >= 0 } ?: uiState.targetBlockIndex
        } else {
            uiState.targetBlockIndex
        }
        val fraction = uiState.currentBlockScrollFraction.coerceIn(0f, 0.95f)
        val isBookTop = uiState.currentChapter == 1 &&
            uiState.currentVerse <= 1 &&
            activeIdx <= 4 &&
            fraction < 0.01f
        val targetItemIndex = if (isBookTop) {
            0
        } else {
            (activeIdx + 1).coerceIn(1, blocks.size.coerceAtLeast(1))
        }

        val currentVisible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItemIndex }
        if (currentVisible != null && currentVisible.size > 0 && targetItemIndex > 0) {
            val initialPx = (currentVisible.size * fraction).roundToInt()
                .coerceIn(0, (currentVisible.size - 1).coerceAtLeast(0))
            listState.scrollToItem(targetItemIndex, initialPx)
        } else {
            listState.scrollToItem(targetItemIndex, 0)
        }

        if (fraction > 0.005f && targetItemIndex > 0) {
            // Re-sync on the very next frame after new font/line-height layout completes
            withFrameNanos { }
            val measuredItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItemIndex }
            if (measuredItem != null && measuredItem.size > 0) {
                val offsetPx = (measuredItem.size * fraction).roundToInt()
                    .coerceIn(0, (measuredItem.size - 1).coerceAtLeast(0))
                listState.scrollToItem(targetItemIndex, offsetPx)
            }
        }
    }

    // Track exact first visible block & proportional offset (explicitly handles item 0 BookTitleHeader!)
    LaunchedEffect(listState, bookContent.book.id) {
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOff = listState.firstVisibleItemScrollOffset
            val itemH = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstIdx }?.size ?: 0
            val mappedBlockIdx: Int
            val frac: Float
            when {
                firstIdx == 0 -> {
                    // Still viewing BookTitleHeader (item 0): do not leak header scroll into blocks[0]
                    mappedBlockIdx = 0
                    frac = 0f
                }
                firstIdx <= blocks.size -> {
                    mappedBlockIdx = firstIdx - 1
                    frac = if (itemH > 0) (firstOff.toFloat() / itemH.toFloat()).coerceIn(0f, 0.98f) else 0f
                }
                else -> {
                    mappedBlockIdx = (blocks.lastIndex).coerceAtLeast(0)
                    frac = 0f
                }
            }
            Triple(mappedBlockIdx, (frac * 100f).roundToInt() / 100f, listState.isScrollInProgress)
        }
            .distinctUntilChanged()
            .collect { (blockIdx, quantizedFrac, scrolling) ->
                if (scrolling) onTouchActivity()
                val blk = blocks.getOrNull(blockIdx)
                if (blk != null) {
                    val v = blk.startVerse ?: 1
                    viewModel.onReadingPositionChanged(
                        chapterNumber = blk.chapterNumber,
                        verseNumber = v,
                        blockId = blk.id,
                        scrollFraction = quantizedFrac,
                        dissolveChrome = scrolling,
                    )
                }
            }
    }

    val narrowPortrait = viewportWidthDp < 400.dp
    val baseH = if (narrowPortrait) 6.dp else 10.dp
    val horizontalMargin = (baseH * uiState.settings.marginScale).coerceIn(4.dp, 26.dp)
    val insetsMod = if (isImmersive) {
        Modifier.displayCutoutPadding().padding(top = 4.dp)
    } else if (isFlexTabletop) {
        Modifier.displayCutoutPadding().statusBarsPadding()
    } else {
        Modifier.displayCutoutPadding().statusBarsPadding().navigationBarsPadding()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(insetsMod),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Running Margin Header (Refinement 2: >= 36dp hit target; left opens Picker in 1 tap, right Return/Chrome)
        Row(
            modifier = Modifier
                .widthIn(max = metrics.maxMeasureDp)
                .fillMaxWidth()
                .padding(horizontal = horizontalMargin + (if (narrowPortrait) 14.dp else 20.dp)),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clickable(onClick = onOpenPicker)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicText(
                    text = "${bookContent.book.name.uppercase()}  ·  CH. ${uiState.currentChapter}",
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.14.sp,
                        color = palette.inkMuted,
                    ),
                )
            }
            val rp = uiState.returnPoint
            if (rp != null) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clickable { viewModel.returnToPreviousLocation() }
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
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
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
                        .clickable { viewModel.toggleChrome() }
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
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
                    onDragSelectRange = { blk, anchorRaw, curRaw ->
                        onTouchActivity()
                        viewModel.updateDragSelection(blk, anchorRaw, curRaw)
                    },
                    onOpenReferences = { blk, verseNum ->
                        onTouchActivity()
                        viewModel.openReferencesForBlock(blk, verseNum)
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
 * Spatial Pagination Reader backed by fast, pure-Kotlin tightened whole-block pagination (Refinement 6):
 * - Zero TextMeasurer UI-thread stalls (< 2 ms even for 2,427-block Psalms).
 * - Inner center-spine taps on two-page spreads NEVER turn pages (only outer edges turn pages).
 * - Vertical scroll locked (`userScrollEnabled = false`) so horizontal swipes never leak scroll.
 * - Supports hardware Volume Up/Down page turning when enabled.
 */
@Composable
private fun PaginatedReaderCanvas(
    uiState: ReaderUiState,
    bookContent: BookContent,
    metrics: ReaderTypographyMetrics,
    availableWidthDp: Dp,
    availableHeightDp: Dp,
    isImmersive: Boolean,
    hingeWidthDp: Dp,
    volumeKeyEvents: kotlinx.coroutines.flow.Flow<Int>,
    onOpenPicker: () -> Unit,
    onTouchActivity: () -> Unit,
    viewModel: ReaderViewModel,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice)

    val isTwoPageSpread = metrics.allowTwoPageSpread
    val narrowPortrait = availableWidthDp < 400.dp
    val baseH = if (narrowPortrait) 6.dp else 10.dp
    val horizontalMargin = (baseH * uiState.settings.marginScale).coerceIn(4.dp, 26.dp)

    val spineW = if (isTwoPageSpread) hingeWidthDp.coerceIn(24.dp, 48.dp) else 0.dp
    val columnWidthDp = if (isTwoPageSpread) {
        ((availableWidthDp.value - spineW.value - horizontalMargin.value * 2f) / 2f).coerceAtMost(metrics.maxMeasureDp.value)
    } else {
        minOf(availableWidthDp.value - horizontalMargin.value * 2f, metrics.maxMeasureDp.value)
    }
    val chromeAllowance = if (isImmersive) 72f else 108f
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
        uiState.settings.showVerseNumbers,
        metrics.effectiveSp,
        uiState.bookNotes.size,
        uiState.expandedNoteIds,
        columnWidthDp.roundToInt(),
        pageHeightDp.roundToInt(),
    ) {
        mutableStateOf(
            BookPaginator.buildAnchoredPageImmediate(
                content = bookContent,
                settings = uiState.settings,
                metrics = metrics,
                bookNotes = uiState.bookNotes,
                expandedNoteIds = uiState.expandedNoteIds,
                columnWidthDp = columnWidthDp,
                pageHeightDp = pageHeightDp,
                narrowPortrait = narrowPortrait,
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
        uiState.settings.showVerseNumbers,
        metrics.effectiveSp,
        uiState.bookNotes.size,
        uiState.expandedNoteIds,
        columnWidthDp.roundToInt(),
        pageHeightDp.roundToInt(),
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
        uiState.settings.showVerseNumbers,
        metrics.effectiveSp,
        uiState.bookNotes.size,
        uiState.expandedNoteIds,
        columnWidthDp.roundToInt(),
        pageHeightDp.roundToInt(),
    ) {
        val full = BookPaginator.paginateFullBook(
            content = bookContent,
            settings = uiState.settings,
            metrics = metrics,
            bookNotes = uiState.bookNotes,
            expandedNoteIds = uiState.expandedNoteIds,
            columnWidthDp = columnWidthDp,
            pageHeightDp = pageHeightDp,
            narrowPortrait = narrowPortrait,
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
                val firstBlock = targetPage.blocks.firstOrNull()
                viewModel.onReadingPositionChanged(
                    chapterNumber = targetPage.startChapter,
                    verseNumber = targetPage.startVerse,
                    blockId = firstBlock?.id ?: 0,
                    scrollFraction = 0f,
                    dissolveChrome = true,
                )
            }
        }
    }

    // Hardware Volume Up/Down page turning (Refinement 6.3)
    LaunchedEffect(volumeKeyEvents, paginated.pages.size, isTwoPageSpread) {
        volumeKeyEvents.collect { delta ->
            turnPage(delta)
        }
    }

    var dragAccum by remember { mutableFloatStateOf(0f) }
    val insetsMod = if (isImmersive) {
        Modifier.displayCutoutPadding().padding(top = 4.dp, bottom = 4.dp)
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
            // Running Header (>= 36dp hit target; left opens Picker directly in 1 tap — Refinement 2)
            Row(
                modifier = Modifier
                    .widthIn(max = if (isTwoPageSpread) availableWidthDp else metrics.maxMeasureDp)
                    .fillMaxWidth()
                    .padding(horizontal = horizontalMargin + (if (narrowPortrait) 14.dp else 20.dp)),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clickable(onClick = onOpenPicker)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicText(
                        text = if (leftPage != null) "${bookContent.book.name.uppercase()}  ·  CH. ${leftPage.startChapter}" else bookContent.book.name.uppercase(),
                        style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, letterSpacing = 0.14.sp, color = palette.inkMuted),
                    )
                }
                val rp = uiState.returnPoint
                if (rp != null) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .clickable { viewModel.returnToPreviousLocation() }
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        BasicText(
                            text = "↩ ${rp.label}",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, color = palette.accent, fontWeight = FontWeight.Medium),
                            modifier = Modifier
                                .background(palette.surface)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
                            .clickable { viewModel.toggleChrome() }
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        BasicText(
                            text = "BSB",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 10.sp, letterSpacing = 0.14.sp, color = palette.inkMuted),
                        )
                    }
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
                        allowLeftEdgeTap = true,
                        allowRightEdgeTap = !isTwoPageSpread,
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
                            .width(spineW)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, palette.spineShadow, Color.Transparent)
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
                            allowLeftEdgeTap = false,
                            allowRightEdgeTap = true,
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
                    style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                )
                BasicText(
                    text = folioLabel,
                    style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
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
    allowLeftEdgeTap: Boolean,
    allowRightEdgeTap: Boolean,
    firstContentBlockIdsByChapter: Map<Int, Int>,
    bookOpeningBlockId: Int?,
    onTouchActivity: () -> Unit,
    onTurnPage: (Int) -> Unit,
    viewModel: ReaderViewModel,
    modifier: Modifier = Modifier,
) {
    // Locked static page canvas (userScrollEnabled = false) so horizontal swipes never leak scroll (Refinement 6.2)
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(top = 2.dp, bottom = 6.dp),
        userScrollEnabled = false,
    ) {
        if (page.showBookHeader) {
            item(key = "page_header_${page.pageIndex}") {
                BookTitleHeader(book = bookContent.book, settings = uiState.settings)
            }
        }
        itemsIndexed(
            items = page.blocks,
            key = { _, blk -> "${page.pageIndex}_${blk.id}" },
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
                onDragSelectRange = { blk, anchorRaw, curRaw ->
                    onTouchActivity()
                    viewModel.updateDragSelection(blk, anchorRaw, curRaw)
                },
                onOpenReferences = { blk, verseNum ->
                    onTouchActivity()
                    viewModel.openReferencesForBlock(blk, verseNum)
                },
                onToggleNoteExpanded = { noteId -> viewModel.toggleMarginNoteExpanded(noteId) },
                onEditNote = { note -> viewModel.openNoteEditorForExisting(note) },
                onPaginationEdgeTap = { delta -> onTurnPage(delta) },
                allowLeftEdgeTap = allowLeftEdgeTap,
                allowRightEdgeTap = allowRightEdgeTap,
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
