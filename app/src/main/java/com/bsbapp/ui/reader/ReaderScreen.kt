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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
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
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ReaderKeyCommand {
    NEXT_PAGE,
    PREV_PAGE,
    SCROLL_DOWN,
    SCROLL_UP,
}

/**
 * Physical hinge posture observed via Jetpack WindowManager FoldingFeature.
 */
data class HingePosture(
    val isTabletopHalfOpened: Boolean = false,
    val topHalfHeightPx: Int = 0,
    val hingeHeightPx: Int = 0,
    val isVerticalFold: Boolean = false,
    val hingeWidthPx: Int = 0,
)

@OptIn(ExperimentalLayoutApi::class)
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

    // Stable, visibility-invariant system bar insets -> ZERO vertical canvas jump when toggling chrome! (Polish #5)
    val rawStatusTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val rawCutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val rawNavBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    var cachedTopInset by remember { mutableStateOf(maxOf(rawStatusTop, rawCutoutTop)) }
    var cachedBottomInset by remember { mutableStateOf(rawNavBottom) }
    val stableTopInsetDp = maxOf(cachedTopInset, rawStatusTop, rawCutoutTop).also { if (it > cachedTopInset) cachedTopInset = it }
    val stableBottomInsetDp = maxOf(cachedBottomInset, rawNavBottom).also { if (it > cachedBottomInset) cachedBottomInset = it }

    val localVolumeEvents = remember { MutableSharedFlow<Int>(extraBufferCapacity = 4) }
    val mergedVolumeEvents = remember(volumeKeyEvents, localVolumeEvents) {
        merge(volumeKeyEvents, localVolumeEvents)
    }
    val keyboardNavEvents = remember { MutableSharedFlow<ReaderKeyCommand>(extraBufferCapacity = 8) }
    val rootFocusRequester = remember { FocusRequester() }

    LaunchedEffect(uiState.noteEditor == null, uiState.referenceSheet == null, uiState.displaySheetVisible) {
        if (uiState.noteEditor == null && uiState.referenceSheet == null && !uiState.displaySheetVisible) {
            runCatching { rootFocusRequester.requestFocus() }
        }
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

    // Keep last active ReferenceSheet & NoteEditor briefly so exit animations play smoothly (Polish #10)
    var lastRefSheet by remember { mutableStateOf<ReferenceSheetState?>(null) }
    if (uiState.referenceSheet != null) lastRefSheet = uiState.referenceSheet
    var lastNoteEditor by remember { mutableStateOf<NoteEditorState?>(null) }
    if (uiState.noteEditor != null) lastNoteEditor = uiState.noteEditor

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
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    val noModalSheet = uiState.noteEditor == null &&
                        uiState.referenceSheet == null &&
                        !uiState.displaySheetVisible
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
                            noModalSheet &&
                            uiState.activeSelection == null &&
                            (ev.key == Key.VolumeDown || ev.key == Key.VolumeUp) -> {
                            localVolumeEvents.tryEmit(if (ev.key == Key.VolumeDown) 1 else -1)
                            true
                        }
                        noModalSheet && uiState.activeSelection == null -> when (ev.key) {
                            Key.DirectionRight, Key.PageDown, Key.Spacebar -> {
                                keyboardNavEvents.tryEmit(ReaderKeyCommand.NEXT_PAGE)
                                true
                            }
                            Key.DirectionLeft, Key.PageUp -> {
                                keyboardNavEvents.tryEmit(ReaderKeyCommand.PREV_PAGE)
                                true
                            }
                            Key.DirectionDown -> {
                                keyboardNavEvents.tryEmit(ReaderKeyCommand.SCROLL_DOWN)
                                true
                            }
                            Key.DirectionUp -> {
                                keyboardNavEvents.tryEmit(ReaderKeyCommand.SCROLL_UP)
                                true
                            }
                            else -> false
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

        val dockEnter = if (instantCut) EnterTransition.None else fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 }
        val dockExit = if (instantCut) ExitTransition.None else fadeOut(tween(140)) + slideOutVertically(tween(150)) { it / 2 }
        val sheetEnterPortrait = if (instantCut) EnterTransition.None else fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 3 }
        val sheetExitPortrait = if (instantCut) ExitTransition.None else fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 3 }
        val sheetEnterSide = if (instantCut) EnterTransition.None else fadeIn(tween(180)) + slideInHorizontally(tween(220)) { it / 3 }
        val sheetExitSide = if (instantCut) ExitTransition.None else fadeOut(tween(140)) + slideOutHorizontally(tween(160)) { it / 3 }

        val anyBottomSheetOpen = !isFlexTabletop && (
            uiState.displaySheetVisible ||
                uiState.referenceSheet != null ||
                uiState.noteEditor != null
            )

        @Composable
        fun ScriptureCanvasContent(
            canvasW: Dp,
            canvasH: Dp,
            topInset: Dp,
            bottomInset: Dp,
        ) {
            if (bookContent != null) {
                when (uiState.settings.readingMode) {
                    ReadingMode.SCROLL -> {
                        ScrollReaderCanvas(
                            uiState = uiState,
                            bookContent = bookContent,
                            metrics = metrics,
                            viewportWidthDp = availableWidthDp,
                            stableTopInsetDp = topInset,
                            stableBottomInsetDp = bottomInset,
                            isFlexTabletop = isFlexTabletop,
                            volumeKeyEvents = mergedVolumeEvents,
                            keyboardNavEvents = keyboardNavEvents,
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
                            stableTopInsetDp = topInset,
                            stableBottomInsetDp = bottomInset,
                            hingeWidthDp = if (hingePosture.isVerticalFold) {
                                with(density) { hingePosture.hingeWidthPx.toDp() }.coerceAtLeast(24.dp)
                            } else {
                                24.dp
                            },
                            volumeKeyEvents = mergedVolumeEvents,
                            keyboardNavEvents = keyboardNavEvents,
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
                        .padding(top = topInset),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = metrics.maxMeasureDp)
                            .fillMaxWidth()
                            .height(44.dp)
                            .padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "${last.bookName.uppercase()}  ·  CH. ${last.chapterNumber}",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, letterSpacing = 0.14.sp, color = palette.inkMuted),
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
            // active sheets / selection / Aa display controls / dock strictly below the crease.
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topHalfHeightDp)
                ) {
                    ScriptureCanvasContent(
                        canvasW = availableWidthDp,
                        canvasH = topHalfHeightDp,
                        topInset = stableTopInsetDp,
                        bottomInset = 4.dp,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(hingeGapDp)
                        .background(palette.surfaceSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                }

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
                                lastHighlightStyle = uiState.settings.lastHighlightStyle,
                                copyFormat = uiState.settings.copyFormat,
                                fontChoice = uiState.settings.fontChoice,
                                isCompactLandscape = false,
                                onNudgeStart = { viewModel.nudgeSelectionStart(it) },
                                onNudgeEnd = { viewModel.nudgeSelectionEnd(it) },
                                onExpandWholeVerse = { viewModel.expandSelectionWholeVerse() },
                                onNudgeVerseRange = { viewModel.nudgeSelectionVerseRange(it) },
                                onSelectHighlightStyle = { viewModel.updateLastHighlightStyle(it) },
                                onApplyHighlight = { color, style -> viewModel.applyHighlight(color, style) },
                                onUpdateHighlightStyle = { style -> viewModel.updateExistingHighlightStyle(style) },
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
                                    CoordinatedBottomStatusSlot(
                                        transientMessage = uiState.transientMessage,
                                        versePeek = uiState.versePeek,
                                        ribbons = uiState.ribbons,
                                        fontChoice = uiState.settings.fontChoice,
                                        isNarrowScreen = isNarrowScreen,
                                        onOpenPicker = {
                                            viewModel.dismissVersePeek()
                                            onOpenPicker()
                                        },
                                        onOpenReferences = { cue ->
                                            viewModel.openReferencesForVerse(cue.chapterNumber, cue.verseNumber)
                                        },
                                        onAddNote = { viewModel.openNoteEditorForCurrentVerse(forceNew = false) },
                                        onDropRibbon = { ribbon, cue ->
                                            viewModel.dropRibbonAtVerse(ribbon, cue.chapterNumber, cue.verseNumber, cue.blockId)
                                        },
                                        onSummonChrome = { viewModel.showChrome() },
                                    )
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
                    topInset = stableTopInsetDp,
                    bottomInset = stableBottomInsetDp,
                )
            }

            // Coordinated non-colliding bottom status slot (VersePeekPill + Toast — Polish #7)
            if (uiState.activeSelection == null && !anyBottomSheetOpen) {
                CoordinatedBottomStatusSlot(
                    transientMessage = uiState.transientMessage,
                    versePeek = uiState.versePeek,
                    ribbons = uiState.ribbons,
                    fontChoice = uiState.settings.fontChoice,
                    isNarrowScreen = isNarrowScreen,
                    onOpenPicker = {
                        viewModel.dismissVersePeek()
                        onOpenPicker()
                    },
                    onOpenReferences = { cue ->
                        viewModel.openReferencesForVerse(cue.chapterNumber, cue.verseNumber)
                    },
                    onAddNote = { viewModel.openNoteEditorForCurrentVerse(forceNew = false) },
                    onDropRibbon = { ribbon, cue ->
                        viewModel.dropRibbonAtVerse(ribbon, cue.chapterNumber, cue.verseNumber, cue.blockId)
                    },
                    onSummonChrome = { viewModel.showChrome() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = stableBottomInsetDp + if (uiState.chromeVisible) 68.dp else 18.dp),
                )
            }

            AnimatedVisibility(
                visible = uiState.chromeVisible &&
                    uiState.activeSelection == null &&
                    !anyBottomSheetOpen,
                enter = dockEnter,
                exit = dockExit,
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
                    lastHighlightStyle = uiState.settings.lastHighlightStyle,
                    copyFormat = uiState.settings.copyFormat,
                    fontChoice = uiState.settings.fontChoice,
                    isCompactLandscape = isCompactLandscape,
                    onNudgeStart = { viewModel.nudgeSelectionStart(it) },
                    onNudgeEnd = { viewModel.nudgeSelectionEnd(it) },
                    onExpandWholeVerse = { viewModel.expandSelectionWholeVerse() },
                    onNudgeVerseRange = { viewModel.nudgeSelectionVerseRange(it) },
                    onSelectHighlightStyle = { viewModel.updateLastHighlightStyle(it) },
                    onApplyHighlight = { color, style -> viewModel.applyHighlight(color, style) },
                                onUpdateHighlightStyle = { style -> viewModel.updateExistingHighlightStyle(style) },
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

            // Outside tap-dismiss scrim behind portrait bottom sheets so tapping Scripture above
            // cleanly closes the sheet instead of accidentally peeking another verse (Polish #8 & #10)
            val showDismissScrim = (!isLandscapeSideSheet && (uiState.displaySheetVisible || uiState.referenceSheet != null)) ||
                uiState.noteEditor != null
            AnimatedVisibility(
                visible = showDismissScrim,
                enter = if (instantCut) EnterTransition.None else fadeIn(tween(160)),
                exit = if (instantCut) ExitTransition.None else fadeOut(tween(130)),
                modifier = Modifier.fillMaxSize(),
            ) {
                // Keep scrim ultra-light (or transparent for Live Aa sheet so live paper palette contrast stays true!)
                val scrimAlpha = when {
                    uiState.displaySheetVisible -> 0.04f
                    palette.isDark -> 0.28f
                    else -> 0.12f
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimAlpha))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            when {
                                uiState.noteEditor != null -> viewModel.dismissNoteEditor()
                                uiState.referenceSheet != null -> viewModel.dismissReferenceSheet()
                                uiState.displaySheetVisible -> viewModel.dismissDisplaySheet()
                            }
                        }
                )
            }

            // Animated Live Aa Display Sheet (Polish #8)
            AnimatedVisibility(
                visible = uiState.displaySheetVisible,
                enter = if (isLandscapeSideSheet) sheetEnterSide else sheetEnterPortrait,
                exit = if (isLandscapeSideSheet) sheetExitSide else sheetExitPortrait,
                modifier = Modifier.align(if (isLandscapeSideSheet) Alignment.CenterEnd else Alignment.BottomCenter),
            ) {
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
                )
            }

            // Animated Anchored Reference Sheet (Polish #10)
            AnimatedVisibility(
                visible = uiState.referenceSheet != null,
                enter = if (isLandscapeSideSheet) sheetEnterSide else sheetEnterPortrait,
                exit = if (isLandscapeSideSheet) sheetExitSide else sheetExitPortrait,
                modifier = Modifier.align(if (isLandscapeSideSheet) Alignment.CenterEnd else Alignment.BottomCenter),
            ) {
                lastRefSheet?.let { refSheet ->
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
                    )
                }
            }

            // Animated Margin Note Editor Sheet (Polish #10)
            AnimatedVisibility(
                visible = uiState.noteEditor != null,
                enter = sheetEnterPortrait,
                exit = sheetExitPortrait,
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                lastNoteEditor?.let { editor ->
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
                    )
                }
            }
        }
    }
}

private val NON_OPENING_STYLES = setOf("b", "ms", "mr", "qa", "d")

/**
 * Continuous Vertical Scroll Reader:
 * - Zero vertical jump when toggling system bars/chrome (fixed stableTopInsetDp & UnifiedReaderHeader).
 * - Excludes Psalm `d` superscriptions from firstContentBlockIdsByChapter so verse 1 opens with a true drop cap!
 * - Passes nextBlock into ScriptureParagraphBlock for unified Psalm 119 `א · ALEPH` lockups.
 */
@Composable
private fun ScrollReaderCanvas(
    uiState: ReaderUiState,
    bookContent: BookContent,
    metrics: ReaderTypographyMetrics,
    viewportWidthDp: Dp,
    stableTopInsetDp: Dp,
    stableBottomInsetDp: Dp,
    isFlexTabletop: Boolean,
    volumeKeyEvents: kotlinx.coroutines.flow.Flow<Int>,
    keyboardNavEvents: kotlinx.coroutines.flow.Flow<ReaderKeyCommand>,
    onOpenPicker: () -> Unit,
    onTouchActivity: () -> Unit,
    viewModel: ReaderViewModel,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice)
    val instantCut = LocalInstantCutMotion.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val layoutRegistry = remember(bookContent.book.id) { ReaderBlockLayoutRegistry() }

    val blocks = bookContent.blocks
    val firstContentBlockIdsByChapter = remember(bookContent.book.id, blocks.size) {
        val map = HashMap<Int, Int>()
        for (b in blocks) {
            if (b.isHeading == 0 && b.isParallelRef == 0 && b.style !in NON_OPENING_STYLES) {
                map.putIfAbsent(b.chapterNumber, b.id)
            }
        }
        map
    }
    val bookOpeningBlockId = firstContentBlockIdsByChapter[1]
    val isLandscapeViewport = viewportWidthDp >= 600.dp

    LaunchedEffect(volumeKeyEvents, instantCut) {
        volumeKeyEvents.collect { delta ->
            onTouchActivity()
            val vpH = listState.layoutInfo.viewportSize.height.coerceAtLeast(240)
            val stepPx = delta * vpH * 0.85f
            if (instantCut) listState.scrollBy(stepPx) else listState.animateScrollBy(stepPx)
        }
    }

    // Item 8: Hardware keyboard scrolling (Up/Down, PageUp/PageDown, Spacebar) in Scroll Mode
    LaunchedEffect(keyboardNavEvents, instantCut) {
        keyboardNavEvents.collect { cmd ->
            onTouchActivity()
            val vpH = listState.layoutInfo.viewportSize.height.coerceAtLeast(240)
            val stepPx = when (cmd) {
                ReaderKeyCommand.SCROLL_DOWN -> vpH * 0.25f
                ReaderKeyCommand.SCROLL_UP -> -vpH * 0.25f
                ReaderKeyCommand.NEXT_PAGE -> vpH * 0.85f
                ReaderKeyCommand.PREV_PAGE -> -vpH * 0.85f
            }
            if (instantCut) listState.scrollBy(stepPx) else listState.animateScrollBy(stepPx)
        }
    }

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
        val targetItemIndex = if (isBookTop) 0 else (activeIdx + 1).coerceIn(1, blocks.size.coerceAtLeast(1))

        val currentVisible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItemIndex }
        if (currentVisible != null && currentVisible.size > 0 && targetItemIndex > 0) {
            val initialPx = (currentVisible.size * fraction).roundToInt()
                .coerceIn(0, (currentVisible.size - 1).coerceAtLeast(0))
            listState.scrollToItem(targetItemIndex, initialPx)
        } else {
            listState.scrollToItem(targetItemIndex, 0)
        }

        if (fraction > 0.005f && targetItemIndex > 0) {
            withFrameNanos { }
            val measuredItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItemIndex }
            if (measuredItem != null && measuredItem.size > 0) {
                val offsetPx = (measuredItem.size * fraction).roundToInt()
                    .coerceIn(0, (measuredItem.size - 1).coerceAtLeast(0))
                listState.scrollToItem(targetItemIndex, offsetPx)
            }
        }
    }

    LaunchedEffect(listState, bookContent.book.id) {
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOff = listState.firstVisibleItemScrollOffset
            val itemH = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstIdx }?.size ?: 0
            val mappedBlockIdx: Int
            val frac: Float
            when {
                firstIdx == 0 -> {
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
                    // Item 6: Interpolate active verse inside multi-verse prose paragraphs using quantizedFrac
                    val segs = bookContent.segmentsByBlock[blk.id].orEmpty()
                    val v = if (segs.size > 1 && blk.text.isNotEmpty() && quantizedFrac > 0.01f) {
                        val approxChar = (blk.text.length * quantizedFrac).roundToInt().coerceIn(0, blk.text.length)
                        segs.firstOrNull { approxChar in it.startChar..it.endChar }?.verseNumber
                            ?: segs.minByOrNull { seg ->
                                when {
                                    approxChar < seg.startChar -> seg.startChar - approxChar
                                    approxChar > seg.endChar -> approxChar - seg.endChar
                                    else -> 0
                                }
                            }?.verseNumber
                            ?: blk.startVerse
                            ?: 1
                    } else {
                        blk.startVerse ?: 1
                    }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .padding(top = stableTopInsetDp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Unified zero-shift running margin header <-> interactive top bar (Polish #5)
        UnifiedReaderHeader(
            bookName = bookContent.book.name,
            chapterNumber = uiState.currentChapter,
            chromeVisible = uiState.chromeVisible && uiState.activeSelection == null && !uiState.displaySheetVisible,
            returnPoint = uiState.returnPoint,
            fontChoice = uiState.settings.fontChoice,
            horizontalPadding = horizontalMargin + (if (narrowPortrait) 16.dp else 22.dp),
            onOpenPicker = onOpenPicker,
            onReturnClick = { viewModel.returnToPreviousLocation() },
            onToggleChrome = { viewModel.toggleChrome() },
            modifier = Modifier.widthIn(max = metrics.maxMeasureDp),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = metrics.maxMeasureDp)
                    .fillMaxWidth()
                    .fillMaxHeight(),
                contentPadding = PaddingValues(
                    start = horizontalMargin,
                    end = horizontalMargin,
                    top = 2.dp,
                    bottom = stableBottomInsetDp + 84.dp,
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
                    val next = blocks.getOrNull(index + 1)
                    ScriptureParagraphBlock(
                        block = block,
                        previousBlock = prev,
                        nextBlock = next,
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
                        isScrollInProgress = { listState.isScrollInProgress },
                        layoutRegistry = layoutRegistry,
                        onCrossBlockDragSelect = { anchorBlk, anchorRaw, targetBlk, targetRaw ->
                            onTouchActivity()
                            viewModel.updateCrossBlockDragSelection(anchorBlk, anchorRaw, targetBlk, targetRaw)
                        },
                        onDragStartHandle = { targetBlk, targetRaw ->
                            onTouchActivity()
                            viewModel.updateSelectionStartHandle(targetBlk, targetRaw)
                        },
                        onDragEndHandle = { targetBlk, targetRaw ->
                            onTouchActivity()
                            viewModel.updateSelectionEndHandle(targetBlk, targetRaw)
                        },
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
                            modifier = Modifier.clickable { viewModel.navigateAdjacentBook(-1, openAtBookEnd = true) }.padding(8.dp),
                        )
                        BasicText(
                            text = "Next Book →",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, color = palette.accent, fontWeight = FontWeight.Medium),
                            modifier = Modifier.clickable { viewModel.navigateAdjacentBook(1) }.padding(8.dp),
                        )
                    }
                }
            }

            // Item 4: Quiet thumb-draggable right-margin Chapter Scrubber when chrome is visible in multi-chapter books
            val chapterCount = bookContent.book.chapterCount
            if (uiState.chromeVisible && chapterCount > 1 && uiState.activeSelection == null) {
                var isScrubbing by remember { mutableStateOf(false) }
                var scrubChapter by remember(uiState.currentChapter) { mutableIntStateOf(uiState.currentChapter.coerceIn(1, chapterCount)) }
                var trackHeightPx by remember { mutableFloatStateOf(1f) }
                val activeCh = if (isScrubbing) scrubChapter else uiState.currentChapter.coerceIn(1, chapterCount)
                val progress = ((activeCh - 1).toFloat() / (chapterCount - 1).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

                fun jumpScrubToY(yPx: Float) {
                    val h = trackHeightPx.coerceAtLeast(1f)
                    val frac = (yPx / h).coerceIn(0f, 1f)
                    val targetCh = (1 + (frac * (chapterCount - 1)).roundToInt()).coerceIn(1, chapterCount)
                    if (targetCh != scrubChapter || !isScrubbing) {
                        scrubChapter = targetCh
                        val idx = bookContent.firstBlockIndexFor(targetCh, 1)
                        val itemIdx = if (targetCh == 1) 0 else (idx + 1).coerceIn(1, blocks.size.coerceAtLeast(1))
                        scope.launch {
                            listState.scrollToItem(itemIdx, 0)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight(0.74f)
                        .padding(end = 2.dp, top = 12.dp, bottom = stableBottomInsetDp + 58.dp),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    val thumbY = (progress * (trackHeightPx - 28f).coerceAtLeast(1f)).roundToInt()

                    if (isScrubbing) {
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(x = (-36).dp.roundToPx(), y = (thumbY - 6).coerceAtLeast(0)) }
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.surface)
                                .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            BasicText(
                                text = "${bookContent.book.shortName} $scrubChapter",
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accent,
                                ),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(30.dp)
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                trackHeightPx = coords.size.height.toFloat().coerceAtLeast(1f)
                            }
                            .pointerInput(bookContent.book.id, chapterCount) {
                                detectTapGestures { offset ->
                                    onTouchActivity()
                                    jumpScrubToY(offset.y)
                                }
                            }
                            .pointerInput(bookContent.book.id, chapterCount) {
                                detectVerticalDragGestures(
                                    onDragStart = { offset ->
                                        onTouchActivity()
                                        isScrubbing = true
                                        jumpScrubToY(offset.y)
                                    },
                                    onVerticalDrag = { change, _ ->
                                        change.consume()
                                        jumpScrubToY(change.position.y)
                                    },
                                    onDragEnd = { isScrubbing = false },
                                    onDragCancel = { isScrubbing = false },
                                )
                            },
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(palette.hairline.copy(alpha = 0.75f))
                        )
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(0, thumbY) }
                                .width(6.dp)
                                .height(28.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (isScrubbing) palette.accent else palette.inkMuted.copy(alpha = 0.75f))
                        )
                    }
                }
            }
        }
    }
}

/**
 * Exact-Calibrated Spatial Pagination Reader with mid-paragraph slicing, 2-line widow/orphan protection,
 * and independent Verso (left) / Recto (right) running headers, folios, and page framing on spreads (Polish #4 & #5).
 */
@Composable
private fun PaginatedReaderCanvas(
    uiState: ReaderUiState,
    bookContent: BookContent,
    metrics: ReaderTypographyMetrics,
    availableWidthDp: Dp,
    availableHeightDp: Dp,
    stableTopInsetDp: Dp,
    stableBottomInsetDp: Dp,
    hingeWidthDp: Dp,
    volumeKeyEvents: kotlinx.coroutines.flow.Flow<Int>,
    keyboardNavEvents: kotlinx.coroutines.flow.Flow<ReaderKeyCommand>,
    onOpenPicker: () -> Unit,
    onTouchActivity: () -> Unit,
    viewModel: ReaderViewModel,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice)
    val instantCut = LocalInstantCutMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer(cacheSize = 16)
    val layoutRegistry = remember(bookContent.book.id) { ReaderBlockLayoutRegistry() }

    val isTwoPageSpread = metrics.allowTwoPageSpread
    val narrowPortrait = availableWidthDp < 400.dp
    val baseH = if (narrowPortrait) 6.dp else 10.dp
    val horizontalMargin = (baseH * uiState.settings.marginScale).coerceIn(4.dp, 26.dp)

    val spineW = if (isTwoPageSpread) hingeWidthDp.coerceIn(24.dp, 48.dp) else 0.dp
    val columnWidthDp = if (isTwoPageSpread) {
        ((availableWidthDp.value - spineW.value - horizontalMargin.value * 2f - 16f) / 2f)
            .coerceAtMost(metrics.maxMeasureDp.value)
    } else {
        minOf(availableWidthDp.value - horizontalMargin.value * 2f, metrics.maxMeasureDp.value)
    }
    val headerAndFolioAllowance = stableTopInsetDp.value + stableBottomInsetDp.value + 78f
    val pageHeightDp = (availableHeightDp.value - headerAndFolioAllowance).coerceAtLeast(160f)

    // Calibrate real active-font glyph metrics & dynamic BookTitleHeader height (< 0.5 ms probe!)
    val calibrated = remember(
        bookContent.book.id,
        uiState.settings.fontChoice,
        uiState.settings.fontSizeSp,
        uiState.settings.lineHeightMultiplier,
        metrics.effectiveSp,
        columnWidthDp.roundToInt(),
    ) {
        BookPaginator.calibrateWithTextMeasurer(
            textMeasurer = textMeasurer,
            density = density,
            book = bookContent.book,
            settings = uiState.settings,
            metrics = metrics,
            columnWidthDp = columnWidthDp,
        )
    }

    val anchorBlockId = uiState.currentBlockId.takeIf { it > 0 }
        ?: bookContent.blocks.getOrNull(uiState.targetBlockIndex)?.id
        ?: bookContent.blocks.firstOrNull()?.id
        ?: 0

    var paginated by remember(
        bookContent.book.id,
        uiState.scrollRequestNonce,
        calibrated,
        uiState.settings.showSectionHeadings,
        uiState.settings.showVerseNumbers,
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
                calibrated = calibrated,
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
        calibrated,
        uiState.settings.showSectionHeadings,
        uiState.settings.showVerseNumbers,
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
        calibrated,
        uiState.settings.showSectionHeadings,
        uiState.settings.showVerseNumbers,
        uiState.bookNotes.size,
        uiState.expandedNoteIds,
        columnWidthDp.roundToInt(),
        pageHeightDp.roundToInt(),
    ) {
        val full = BookPaginator.paginateFullBook(
            content = bookContent,
            settings = uiState.settings,
            metrics = metrics,
            calibrated = calibrated,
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
            if (b.isHeading == 0 && b.isParallelRef == 0 && b.style !in NON_OPENING_STYLES) {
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
            // Item 3: Swiping backward past Page 1 lands on the final page of the preceding book
            next < 0 -> viewModel.navigateAdjacentBook(-1, openAtBookEnd = true)
            next >= pages.size -> viewModel.navigateAdjacentBook(1)
            else -> {
                currentPageIdx = next
                val targetPage = pages[next]
                val firstSlice = targetPage.slices.firstOrNull()
                viewModel.onReadingPositionChanged(
                    chapterNumber = targetPage.startChapter,
                    verseNumber = targetPage.startVerse,
                    blockId = firstSlice?.block?.id ?: 0,
                    scrollFraction = 0f,
                    dissolveChrome = true,
                )
            }
        }
    }

    LaunchedEffect(volumeKeyEvents, paginated.pages.size, isTwoPageSpread) {
        volumeKeyEvents.collect { delta -> turnPage(delta) }
    }

    // Item 8: Hardware keyboard navigation in Paginated Mode
    LaunchedEffect(keyboardNavEvents, paginated.pages.size, isTwoPageSpread) {
        keyboardNavEvents.collect { cmd ->
            when (cmd) {
                ReaderKeyCommand.NEXT_PAGE, ReaderKeyCommand.SCROLL_DOWN -> turnPage(1)
                ReaderKeyCommand.PREV_PAGE, ReaderKeyCommand.SCROLL_UP -> turnPage(-1)
            }
        }
    }

    // Item 1: Interactive page-follow drag offset + density-aware threshold (48.dp) + VelocityTracker fling
    val dragOffsetX = remember { Animatable(0f) }
    var tapViewport by remember { mutableStateOf(PaginatedTapViewport()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                tapViewport = PaginatedTapViewport(
                    rootLeftPx = coords.positionInRoot().x,
                    widthPx = coords.size.width.toFloat(),
                )
            }
            .pointerInput(paginated.pages.size, currentPageIdx, isTwoPageSpread, instantCut, uiState.activeSelection == null) {
                if (uiState.activeSelection != null) return@pointerInput
                val swipeThresholdPx = 48.dp.toPx()
                val flingVelocityPx = 300.dp.toPx()
                val maxFollowPx = size.width.toFloat().coerceAtLeast(200f) * 0.42f
                val slideInPx = 44.dp.toPx()
                var totalDrag = 0f
                val velocityTracker = VelocityTracker()

                detectHorizontalDragGestures(
                    onDragStart = {
                        totalDrag = 0f
                        velocityTracker.resetTracking()
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        totalDrag += dragAmount
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        if (!instantCut) {
                            val clamped = (dragOffsetX.value + dragAmount).coerceIn(-maxFollowPx, maxFollowPx)
                            scope.launch { dragOffsetX.snapTo(clamped) }
                        }
                    },
                    onDragEnd = {
                        val vx = velocityTracker.calculateVelocity().x
                        val delta = when {
                            totalDrag < -swipeThresholdPx || vx < -flingVelocityPx -> 1
                            totalDrag > swipeThresholdPx || vx > flingVelocityPx -> -1
                            else -> 0
                        }
                        totalDrag = 0f
                        if (delta != 0) {
                            turnPage(delta)
                            if (instantCut) {
                                scope.launch { dragOffsetX.snapTo(0f) }
                            } else {
                                scope.launch {
                                    dragOffsetX.snapTo(delta * slideInPx)
                                    dragOffsetX.animateTo(0f, tween(170))
                                }
                            }
                        } else {
                            scope.launch {
                                if (instantCut) dragOffsetX.snapTo(0f)
                                else dragOffsetX.animateTo(0f, tween(150))
                            }
                        }
                    },
                    onDragCancel = {
                        totalDrag = 0f
                        scope.launch {
                            if (instantCut) dragOffsetX.snapTo(0f)
                            else dragOffsetX.animateTo(0f, tween(140))
                        }
                    },
                )
            }
            .pointerInput(paginated.pages.size, currentPageIdx, isTwoPageSpread, uiState.activeSelection, tapViewport) {
                val bezelDeadZonePx = 16.dp.toPx()
                detectTapGestures { tapOffset ->
                    onTouchActivity()
                    if (uiState.activeSelection != null) {
                        viewModel.clearSelection()
                        return@detectTapGestures
                    }
                    // Item 2: Unified bezel-rejection (16.dp) and 0..22% / 78..100% zones matching ParagraphBlockView
                    val totalW = size.width.toFloat()
                    val zone = evaluatePaginationTapZone(
                        rootTapX = tapViewport.rootLeftPx + tapOffset.x,
                        viewportRootLeft = tapViewport.rootLeftPx,
                        viewportWidthPx = if (tapViewport.widthPx > 0f) tapViewport.widthPx else totalW,
                        bezelDeadZonePx = bezelDeadZonePx,
                        allowLeftEdge = true,
                        allowRightEdge = true,
                    )
                    when (zone) {
                        null -> return@detectTapGestures // Bezel dead zone
                        -1 -> turnPage(-1)
                        1 -> turnPage(1)
                        else -> viewModel.toggleChrome()
                    }
                }
            }
    ) {
        val leftPage = paginated.pages.getOrNull(currentPageIdx)
        val rightPage = if (isTwoPageSpread) paginated.pages.getOrNull(currentPageIdx + 1) else null
        val totalPages = paginated.pages.size
        val chromeActive = uiState.chromeVisible && uiState.activeSelection == null && !uiState.displaySheetVisible

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(top = stableTopInsetDp, bottom = stableBottomInsetDp)
                .graphicsLayer {
                    translationX = if (instantCut) 0f else dragOffsetX.value
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!isTwoPageSpread) {
                // Single-page unified zero-shift running header
                UnifiedReaderHeader(
                    bookName = bookContent.book.name,
                    chapterNumber = leftPage?.startChapter ?: uiState.currentChapter,
                    chromeVisible = chromeActive,
                    returnPoint = uiState.returnPoint,
                    fontChoice = uiState.settings.fontChoice,
                    horizontalPadding = horizontalMargin + (if (narrowPortrait) 16.dp else 22.dp),
                    onOpenPicker = onOpenPicker,
                    onReturnClick = { viewModel.returnToPreviousLocation() },
                    onToggleChrome = { viewModel.toggleChrome() },
                    modifier = Modifier.widthIn(max = metrics.maxMeasureDp),
                )

                if (leftPage != null) {
                    PageColumnContent(
                        page = leftPage,
                        bookContent = bookContent,
                        uiState = uiState,
                        metrics = metrics,
                        narrowPortrait = narrowPortrait,
                        allowLeftEdgeTap = true,
                        allowRightEdgeTap = true,
                        paginatedViewport = tapViewport,
                        layoutRegistry = layoutRegistry,
                        firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                        bookOpeningBlockId = bookOpeningBlockId,
                        onTouchActivity = onTouchActivity,
                        onTurnPage = ::turnPage,
                        viewModel = viewModel,
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(max = metrics.maxMeasureDp)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalMargin),
                    )
                }

                // Single-page folio footer
                Row(
                    modifier = Modifier
                        .widthIn(max = metrics.maxMeasureDp)
                        .fillMaxWidth()
                        .padding(horizontal = horizontalMargin + (if (narrowPortrait) 18.dp else 24.dp), vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = leftPage?.let { "${bookContent.book.shortName} ${it.startChapter}:${it.startVerse}" } ?: "",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                    )
                    BasicText(
                        text = if (paginated.isFullBookComplete && totalPages > 0) "${currentPageIdx + 1} / $totalPages" else "",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                    )
                }
            } else {
                // Independent Two-Page Spread (Verso left + refined Spine + Recto right — Polish #4)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = horizontalMargin, vertical = 4.dp)
                        .border(0.75.dp, palette.hairline.copy(alpha = 0.65f)),
                ) {
                    // VERSO (Left Book Page)
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        UnifiedReaderHeader(
                            bookName = bookContent.book.name,
                            chapterNumber = leftPage?.startChapter ?: uiState.currentChapter,
                            chromeVisible = chromeActive,
                            returnPoint = null,
                            fontChoice = uiState.settings.fontChoice,
                            horizontalPadding = 20.dp,
                            onOpenPicker = onOpenPicker,
                            onReturnClick = {},
                            onToggleChrome = { viewModel.toggleChrome() },
                        )
                        if (leftPage != null) {
                            PageColumnContent(
                                page = leftPage,
                                bookContent = bookContent,
                                uiState = uiState,
                                metrics = metrics,
                                narrowPortrait = false,
                                allowLeftEdgeTap = true,
                                allowRightEdgeTap = false,
                                paginatedViewport = tapViewport,
                                layoutRegistry = layoutRegistry,
                                firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                                bookOpeningBlockId = bookOpeningBlockId,
                                onTouchActivity = onTouchActivity,
                                onTurnPage = ::turnPage,
                                viewModel = viewModel,
                                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        // Verso independent folio (outer-left page number, inner verse range)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BasicText(
                                text = if (paginated.isFullBookComplete && totalPages > 0) "${currentPageIdx + 1}" else "",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                            )
                            BasicText(
                                text = leftPage?.let { "${bookContent.book.shortName} ${it.startChapter}:${it.startVerse}" } ?: "",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                            )
                        }
                    }

                    // Refined multi-stop archival center book spine shadow
                    Box(
                        modifier = Modifier
                            .width(spineW)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to Color.Transparent,
                                    0.35f to palette.spineShadow.copy(alpha = palette.spineShadow.alpha * 0.45f),
                                    0.5f to palette.spineShadow,
                                    0.65f to palette.spineShadow.copy(alpha = palette.spineShadow.alpha * 0.45f),
                                    1.0f to Color.Transparent,
                                )
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.width(0.75.dp).fillMaxHeight().background(palette.hairline.copy(alpha = 0.7f)))
                    }

                    // RECTO (Right Book Page)
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        UnifiedReaderHeader(
                            bookName = bookContent.book.name,
                            chapterNumber = rightPage?.startChapter ?: leftPage?.endChapter ?: uiState.currentChapter,
                            chromeVisible = chromeActive,
                            returnPoint = uiState.returnPoint,
                            fontChoice = uiState.settings.fontChoice,
                            horizontalPadding = 20.dp,
                            onOpenPicker = onOpenPicker,
                            onReturnClick = { viewModel.returnToPreviousLocation() },
                            onToggleChrome = { viewModel.toggleChrome() },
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
                                paginatedViewport = tapViewport,
                                layoutRegistry = layoutRegistry,
                                firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                                bookOpeningBlockId = bookOpeningBlockId,
                                onTouchActivity = onTouchActivity,
                                onTurnPage = ::turnPage,
                                viewModel = viewModel,
                                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        // Recto independent folio (inner verse end, outer-right page number / total)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BasicText(
                                text = rightPage?.let { "${bookContent.book.shortName} ${it.endChapter}:${it.endVerse}" } ?: "",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                            )
                            BasicText(
                                text = if (paginated.isFullBookComplete && rightPage != null && totalPages > 0) {
                                    "${currentPageIdx + 2} / $totalPages"
                                } else {
                                    ""
                                },
                                style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                            )
                        }
                    }
                }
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
    paginatedViewport: PaginatedTapViewport,
    layoutRegistry: ReaderBlockLayoutRegistry,
    firstContentBlockIdsByChapter: Map<Int, Int>,
    bookOpeningBlockId: Int?,
    onTouchActivity: () -> Unit,
    onTurnPage: (Int) -> Unit,
    viewModel: ReaderViewModel,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(top = 2.dp, bottom = 4.dp),
        userScrollEnabled = false,
    ) {
        if (page.showBookHeader) {
            item(key = "page_header_${page.pageIndex}") {
                BookTitleHeader(book = bookContent.book, settings = uiState.settings)
            }
        }
        itemsIndexed(
            items = page.slices,
            key = { _, slice -> "${page.pageIndex}_${slice.sliceKey}" },
        ) { idx, slice ->
            val prev = if (idx > 0) page.slices[idx - 1].block else null
            val next = page.slices.getOrNull(idx + 1)?.block
            ScriptureParagraphBlock(
                block = slice.block,
                previousBlock = prev,
                nextBlock = next,
                bookContent = bookContent,
                settings = uiState.settings,
                metrics = metrics,
                highlights = uiState.bookHighlights,
                notes = uiState.bookNotes,
                expandedNoteIds = uiState.expandedNoteIds,
                activeSelection = uiState.activeSelection,
                arrivalHighlightVerse = uiState.arrivalHighlightVerse,
                narrowPortraitGutters = narrowPortrait,
                isFirstContentBlockOfChapter = !slice.isContinuationSlice &&
                    firstContentBlockIdsByChapter[slice.block.chapterNumber] == slice.block.id,
                isBookOpeningBlock = !slice.isContinuationSlice && slice.block.id == bookOpeningBlockId,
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
                charSliceStart = slice.charStart,
                charSliceEnd = slice.charEnd,
                isContinuationSlice = slice.isContinuationSlice,
                paginatedViewport = paginatedViewport,
                layoutRegistry = layoutRegistry,
                onCrossBlockDragSelect = { anchorBlk, anchorRaw, targetBlk, targetRaw ->
                    onTouchActivity()
                    viewModel.updateCrossBlockDragSelection(anchorBlk, anchorRaw, targetBlk, targetRaw)
                },
                onDragStartHandle = { targetBlk, targetRaw ->
                    onTouchActivity()
                    viewModel.updateSelectionStartHandle(targetBlk, targetRaw)
                },
                onDragEndHandle = { targetBlk, targetRaw ->
                    onTouchActivity()
                    viewModel.updateSelectionEndHandle(targetBlk, targetRaw)
                },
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
