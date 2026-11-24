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
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.prefs.PageTapMode
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.repository.BookContent
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlin.math.abs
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
    val haptics = LocalHapticFeedback.current

    var isPinchingFontSize by remember { mutableStateOf(false) }
    var pinchHudVisible by remember { mutableStateOf(false) }
    LaunchedEffect(isPinchingFontSize, pinchHudVisible) {
        if (!isPinchingFontSize && pinchHudVisible) {
            delay(850L)
            pinchHudVisible = false
        }
    }

    // Stable, visibility-invariant system bar insets keyed by orientation so Portrait -> Landscape never retains stale insets
    val orientation = LocalConfiguration.current.orientation
    val rawStatusTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val rawCutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val rawNavBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    var cachedTopInset by remember(orientation) { mutableStateOf(maxOf(rawStatusTop, rawCutoutTop)) }
    var cachedBottomInset by remember(orientation) { mutableStateOf(rawNavBottom) }
    val stableTopInsetDp = maxOf(cachedTopInset, rawStatusTop, rawCutoutTop)
    val stableBottomInsetDp = maxOf(cachedBottomInset, rawNavBottom)
    SideEffect {
        if (stableTopInsetDp > cachedTopInset) cachedTopInset = stableTopInsetDp
        if (stableBottomInsetDp > cachedBottomInset) cachedBottomInset = stableBottomInsetDp
    }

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

    var lastRefSheet by remember { mutableStateOf<ReferenceSheetState?>(null) }
    if (uiState.referenceSheet != null) lastRefSheet = uiState.referenceSheet
    var lastNoteEditor by remember { mutableStateOf<NoteEditorState?>(null) }
    if (uiState.noteEditor != null) lastNoteEditor = uiState.noteEditor
    var noteDiscardPrompt by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.noteEditor == null) {
        if (uiState.noteEditor == null) noteDiscardPrompt = false
    }

    fun requestNoteEditorDismiss() {
        val ed = uiState.noteEditor ?: return
        if (ed.hasUnsavedChanges) {
            noteDiscardPrompt = true
        } else {
            noteDiscardPrompt = false
            viewModel.dismissNoteEditor()
        }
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
            uiState.noteEditor != null -> requestNoteEditorDismiss()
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
                                uiState.noteEditor != null -> requestNoteEditorDismiss()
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

        val hasActiveSideSheet = isLandscapeSideSheet &&
            (uiState.referenceSheet != null || uiState.displaySheetVisible)
        val sideSheetWidth = if (hasActiveSideSheet) minOf(340.dp, availableWidthDp * 0.45f) else 0.dp
        val canvasWidthDp = (availableWidthDp - sideSheetWidth).coerceAtLeast(240.dp)

        val activeCanvasHeightDp = if (isFlexTabletop) topHalfHeightDp else availableHeightDp
        val metrics = rememberReaderTypographyMetrics(uiState.settings, canvasWidthDp, activeCanvasHeightDp)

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

        val canPinchFontSize = uiState.settings.pinchToResizeFont &&
            bookContent != null &&
            uiState.activeSelection == null &&
            uiState.noteEditor == null &&
            uiState.referenceSheet == null &&
            (!uiState.displaySheetVisible || isLandscapeSideSheet)

        @Composable
        fun ScriptureCanvasContent(
            canvasW: Dp,
            canvasH: Dp,
            topInset: Dp,
            bottomInset: Dp,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pinchToResizeFont(
                        enabled = canPinchFontSize,
                        currentFontSizeSp = uiState.settings.fontSizeSp,
                        onPinchStart = {
                            isPinchingFontSize = true
                            pinchHudVisible = true
                            lastInteractionMillis = System.currentTimeMillis()
                            viewModel.onPinchFontSizeStart()
                        },
                        onPinchFontSizeChange = { nextSp ->
                            lastInteractionMillis = System.currentTimeMillis()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.onPinchFontSizePreview(nextSp)
                        },
                        onPinchEnd = { finalSp ->
                            isPinchingFontSize = false
                            viewModel.commitPinchFontSize(finalSp)
                        },
                    )
            ) {
                if (bookContent != null) {
                    when (uiState.settings.readingMode) {
                        ReadingMode.SCROLL -> {
                            ScrollReaderCanvas(
                                uiState = uiState,
                                bookContent = bookContent,
                                metrics = metrics,
                                viewportWidthDp = canvasW,
                                stableTopInsetDp = topInset,
                                stableBottomInsetDp = bottomInset,
                                isFlexTabletop = isFlexTabletop,
                                isPinchingFontSize = isPinchingFontSize,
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
                                isPinchingFontSize = isPinchingFontSize,
                                volumeKeyEvents = mergedVolumeEvents,
                                keyboardNavEvents = keyboardNavEvents,
                                onOpenPicker = onOpenPicker,
                                onTouchActivity = { lastInteractionMillis = System.currentTimeMillis() },
                                viewModel = viewModel,
                            )
                        }
                    }
                } else {
                    // Zero blank cream flash & zero spinners on cold start
                    val last = uiState.settings.lastRead
                    val fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice, opticalSizeSp = 10f)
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
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = last.bookName.uppercase(),
                                style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, letterSpacing = 0.14.em, color = palette.inkMuted),
                            )
                            BasicText(
                                text = "${last.chapterNumber}:${last.verseNumber}",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted),
                            )
                        }
                        BookTitleHeaderRaw(
                            bookName = last.bookName,
                            subtitle = if (last.chapterNumber > 1) {
                                if (last.bookName == "Psalms") "Psalm ${last.chapterNumber}" else "Chapter ${last.chapterNumber}"
                            } else null,
                            settings = uiState.settings,
                            metrics = metrics,
                        )
                    }
                }

                PinchFontSizeHud(
                    visible = pinchHudVisible,
                    fontSizeSp = uiState.settings.fontSizeSp,
                    effectiveSp = metrics.effectiveSp,
                    fontChoice = uiState.settings.fontChoice,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topInset + 52.dp),
                )
            }
        }

        if (isFlexTabletop) {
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
                                bookName = uiState.bookNameFor(uiState.noteEditor.bookId),
                                fontChoice = uiState.settings.fontChoice,
                                isFlexBottomDeck = true,
                                onBodyChange = { viewModel.updateNoteEditorBody(it) },
                                onStartNewNote = { viewModel.startFreshNoteInActiveEditor() },
                                onSave = { viewModel.saveActiveNote() },
                                onDelete = { viewModel.deleteNote(uiState.noteEditor.existingNoteId) },
                                onDismiss = { viewModel.dismissNoteEditor() },
                                showDiscardPrompt = noteDiscardPrompt,
                                onRequestDismiss = { requestNoteEditorDismiss() },
                                onCancelDiscardPrompt = { noteDiscardPrompt = false },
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
                                bookName = uiState.bookNameFor(uiState.activeSelection.bookId),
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
                                        fontChoice = uiState.settings.fontChoice,
                                        isNarrowScreen = isNarrowScreen,
                                        onOpenPicker = {
                                            viewModel.dismissVersePeek()
                                            onOpenPicker()
                                        },
                                        onOpenReferences = { cue ->
                                            viewModel.openReferencesForVerse(
                                                chapterNumber = cue.chapterNumber,
                                                verseNumber = cue.verseNumber,
                                                bookId = cue.bookId,
                                            )
                                        },
                                        onAddNote = { viewModel.openNoteEditorForCurrentVerse(forceNew = false) },
                                        onSummonChrome = { viewModel.showChrome() },
                                        pendingUndo = uiState.pendingUndo,
                                        onUndoDelete = { viewModel.undoLastDelete() },
                                    )
                                }
                                ReaderBottomDock(
                                    bookName = uiState.currentBook?.shortName ?: "BSB",
                                    chapterNumber = uiState.currentChapter,
                                    chapterCount = uiState.currentBook?.chapterCount ?: 1,
                                    fontChoice = uiState.settings.fontChoice,
                                    onOpenPicker = onOpenPicker,
                                    onOpenLibrary = onOpenLibrary,
                                    onOpenSearch = onOpenSearch,
                                    onOpenDisplay = { viewModel.openDisplaySheet() },
                                    onStepChapter = { delta -> viewModel.navigateAdjacentChapter(delta) },
                                    onScrubToChapter = { ch ->
                                        uiState.currentBook?.let { b ->
                                            viewModel.jumpToPassage(b.id, ch, 1, pushBackStack = false)
                                        }
                                    },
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

            // Coordinated bottom status slot stacked cleanly above ReaderBottomDock so scrubbing & 200% fontScale never collide
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (uiState.activeSelection == null && !anyBottomSheetOpen) {
                    CoordinatedBottomStatusSlot(
                        transientMessage = uiState.transientMessage,
                        versePeek = uiState.versePeek,
                        fontChoice = uiState.settings.fontChoice,
                        isNarrowScreen = isNarrowScreen,
                        onOpenPicker = {
                            viewModel.dismissVersePeek()
                            onOpenPicker()
                        },
                        onOpenReferences = { cue ->
                            viewModel.openReferencesForVerse(
                                chapterNumber = cue.chapterNumber,
                                verseNumber = cue.verseNumber,
                                bookId = cue.bookId,
                            )
                        },
                        onAddNote = { viewModel.openNoteEditorForCurrentVerse(forceNew = false) },
                        onSummonChrome = { viewModel.showChrome() },
                        pendingUndo = uiState.pendingUndo,
                        onUndoDelete = { viewModel.undoLastDelete() },
                        modifier = Modifier.padding(
                            bottom = if (uiState.chromeVisible) 10.dp else stableBottomInsetDp + 18.dp
                        ),
                    )
                }

                AnimatedVisibility(
                    visible = uiState.chromeVisible &&
                        uiState.activeSelection == null &&
                        !anyBottomSheetOpen,
                    enter = dockEnter,
                    exit = dockExit,
                ) {
                    ReaderBottomDock(
                        bookName = uiState.currentBook?.shortName ?: "BSB",
                        chapterNumber = uiState.currentChapter,
                        chapterCount = uiState.currentBook?.chapterCount ?: 1,
                        fontChoice = uiState.settings.fontChoice,
                        onOpenPicker = onOpenPicker,
                        onOpenLibrary = onOpenLibrary,
                        onOpenSearch = onOpenSearch,
                        onOpenDisplay = { viewModel.openDisplaySheet() },
                        onStepChapter = { delta -> viewModel.navigateAdjacentChapter(delta) },
                        onScrubToChapter = { ch ->
                            uiState.currentBook?.let { b ->
                                viewModel.jumpToPassage(b.id, ch, 1, pushBackStack = false)
                            }
                        },
                    )
                }
            }

            uiState.activeSelection?.let { sel ->
                CompactSelectionBar(
                    bookName = uiState.bookNameFor(sel.bookId),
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

            val showDismissScrim = (!isLandscapeSideSheet && (uiState.displaySheetVisible || uiState.referenceSheet != null)) ||
                uiState.noteEditor != null
            AnimatedVisibility(
                visible = showDismissScrim,
                enter = if (instantCut) EnterTransition.None else fadeIn(tween(160)),
                exit = if (instantCut) ExitTransition.None else fadeOut(tween(130)),
                modifier = Modifier.fillMaxSize(),
            ) {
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
                                uiState.noteEditor != null -> requestNoteEditorDismiss()
                                uiState.referenceSheet != null -> viewModel.dismissReferenceSheet()
                                uiState.displaySheetVisible -> viewModel.dismissDisplaySheet()
                            }
                        }
                )
            }

            // Resizable Live Aa Display Sheet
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
                    maxPortraitHeightDp = availableHeightDp,
                    onOpenFullSettings = {
                        viewModel.dismissDisplaySheet()
                        onOpenSettings()
                    },
                    onDismiss = { viewModel.dismissDisplaySheet() },
                )
            }

            // Resizable Anchored Reference Sheet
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
                        maxPortraitHeightDp = availableHeightDp,
                        onJumpToTarget = { bId, ch, v ->
                            viewModel.dismissReferenceSheet()
                            viewModel.jumpToPassage(bId, ch, v, pushBackStack = true)
                        },
                        onDismiss = { viewModel.dismissReferenceSheet() },
                    )
                }
            }

            // Scrollable, Discard-Guarded Margin Note Editor Sheet
            AnimatedVisibility(
                visible = uiState.noteEditor != null,
                enter = sheetEnterPortrait,
                exit = sheetExitPortrait,
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                lastNoteEditor?.let { editor ->
                    MarginNoteEditorSheet(
                        editor = editor,
                        bookName = uiState.bookNameFor(editor.bookId),
                        fontChoice = uiState.settings.fontChoice,
                        isFlexBottomDeck = false,
                        onBodyChange = { viewModel.updateNoteEditorBody(it) },
                        onStartNewNote = { viewModel.startFreshNoteInActiveEditor() },
                        onSave = { viewModel.saveActiveNote() },
                        onDelete = { viewModel.deleteNote(editor.existingNoteId) },
                        onDismiss = { viewModel.dismissNoteEditor() },
                        showDiscardPrompt = noteDiscardPrompt,
                        onRequestDismiss = { requestNoteEditorDismiss() },
                        onCancelDiscardPrompt = { noteDiscardPrompt = false },
                    )
                }
            }
        }
    }
}

private val NON_OPENING_STYLES = setOf("b", "ms", "mr", "qa", "d")

private sealed interface ScrollStreamItem {
    val key: String
    val bookContent: BookContent

    data class BookHeader(
        override val bookContent: BookContent,
    ) : ScrollStreamItem {
        override val key: String get() = "book_header_${bookContent.book.id}"
    }

    data class BlockItem(
        override val bookContent: BookContent,
        val block: BlockEntity,
        val previousBlock: BlockEntity?,
        val nextBlock: BlockEntity?,
        val isFirstContentBlockOfChapter: Boolean,
        val showPsalmChapterHeading: Boolean,
    ) : ScrollStreamItem {
        override val key: String get() = "block_${block.id}"
    }

    data class BookEndOrnament(
        override val bookContent: BookContent,
    ) : ScrollStreamItem {
        override val key: String get() = "book_ornament_${bookContent.book.id}"
    }
}

private const val SCROLL_TOP_SENTINEL_COUNT = 1

/**
 * Smooth, gradually decelerating fling behavior for [ScrollReaderCanvas]:
 * - Uses exponential decay with gentle paper-like friction so flings gradually slow down
 *   without abrupt stops.
 * - Detects upcoming chapter and book boundaries in the viewport and smoothly decelerates
 *   to a complete stop at the boundary, requiring fresh user input to continue into the
 *   next chapter or book.
 */
private class BoundaryDampedFlingBehavior(
    private val listState: androidx.compose.foundation.lazy.LazyListState,
    private val isBoundaryItem: (lazyItemIndex: Int) -> Boolean,
    private val boundarySlopPx: Float,
    private val bottomStopMarginPx: Float,
) : FlingBehavior {

    private val decaySpec = exponentialDecay<Float>(
        frictionMultiplier = 1.55f,
        absVelocityThreshold = 0.5f,
    )
    private val boundaryEasing = CubicBezierEasing(0.16f, 0.84f, 0.30f, 1.0f)

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (abs(initialVelocity) < 15f) return initialVelocity

        val direction = if (initialVelocity > 0f) 1f else -1f
        var velocityLeft = initialVelocity
        var lastValue = 0f
        var boundaryTargetOffsetPx: Float? = null

        AnimationState(
            initialValue = 0f,
            initialVelocity = initialVelocity,
        ).animateDecay(decaySpec) {
            val delta = value - lastValue
            val consumed = scrollBy(delta)
            lastValue = value
            velocityLeft = velocity

            if (abs(delta - consumed) > 0.5f) {
                cancelAnimation()
                return@animateDecay
            }

            // Check if a chapter or book boundary is ahead in the fling direction
            // and would be overshot by the remaining momentum.
            val layoutInfo = listState.layoutInfo
            val visItems = layoutInfo.visibleItemsInfo
            val upcomingOffset = if (direction > 0f) {
                // Stop when the end of the chapter (just before the boundary item) appears at the bottom.
                val stopY = (layoutInfo.viewportEndOffset - bottomStopMarginPx)
                    .coerceAtLeast(boundarySlopPx)
                visItems
                    .filter { isBoundaryItem(it.index) && it.offset > stopY + 4f }
                    .minByOrNull { it.offset }
                    ?.let { (it.offset - stopY).coerceAtLeast(0f) }
            } else {
                visItems
                    .filter { isBoundaryItem(it.index) && it.offset < -boundarySlopPx }
                    .maxByOrNull { it.offset }
                    ?.offset?.toFloat()
            }

            if (upcomingOffset != null) {
                val projectedRemaining = decaySpec.calculateTargetValue(0f, velocity)
                val willOvershoot = if (direction > 0f) {
                    projectedRemaining >= upcomingOffset * 0.92f
                } else {
                    projectedRemaining <= upcomingOffset * 0.92f
                }
                if (willOvershoot) {
                    boundaryTargetOffsetPx = upcomingOffset
                    cancelAnimation()
                }
            }
        }

        // Smoothly decelerate to a complete stop right at the chapter/book boundary.
        val stopDist = boundaryTargetOffsetPx
        if (stopDist != null && abs(stopDist) > 1f) {
            val speed = abs(velocityLeft).coerceAtLeast(180f)
            val durationMs = ((abs(stopDist) / speed) * 1450f).roundToInt().coerceIn(180, 480)
            var prev = 0f
            AnimationState(initialValue = 0f).animateTo(
                targetValue = stopDist,
                animationSpec = tween(durationMillis = durationMs, easing = boundaryEasing),
            ) {
                val step = value - prev
                val consumed = scrollBy(step)
                prev = value
                if (abs(step - consumed) > 0.5f) {
                    cancelAnimation()
                }
            }
            return 0f
        }

        return velocityLeft
    }
}

/**
 * Continuous Vertical Scroll Reader across all chapters and books:
 * - Scrolls seamlessly across chapter boundaries AND into adjacent books without buttons.
 * - Uses a 1dp top sentinel so prepending the previous book preserves scroll position atomically by key.
 * - Dedicated footMarginDp bottom screen margin with soft 14dp paper fade (crisp edge in E-Ink mode).
 * - Excludes blank-text blocks from firstContentBlockIdsByChapter (fixes Zephaniah 1 chapter numeral).
 * - Resolves previousVisibleBlock skipping invisible `r` and hidden `s1`/`s2`.
 * - Computes live visible verse span for UnifiedReaderHeader.
 * - Background tap handler routes empty margin/whitespace taps to `viewModel.onMarginOrWhitespaceTapped()`.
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
    isPinchingFontSize: Boolean,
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
    val layoutRegistry = remember { ReaderBlockLayoutRegistry() }

    val loadedBooks = uiState.loadedScrollBooks.ifEmpty { listOf(bookContent) }

    val streamItems = remember(loadedBooks, uiState.settings.showSectionHeadings) {
        val result = ArrayList<ScrollStreamItem>()
        for (bc in loadedBooks) {
            result.add(ScrollStreamItem.BookHeader(bc))
            val firstContentByChapter = HashMap<Int, Int>()
            for (b in bc.blocks) {
                if (b.isHeading == 0 && b.isParallelRef == 0 && b.style !in NON_OPENING_STYLES && b.text.isNotBlank()) {
                    firstContentByChapter.putIfAbsent(b.chapterNumber, b.id)
                }
            }
            val visible = bc.blocks.filter { b ->
                b.isParallelRef == 0 && (b.isHeading == 0 || uiState.settings.showSectionHeadings)
            }
            val psalmHeadingByChapter = psalmHeadingBlockIdsByChapter(bc.book, visible)
            for (i in visible.indices) {
                val blk = visible[i]
                result.add(
                    ScrollStreamItem.BlockItem(
                        bookContent = bc,
                        block = blk,
                        previousBlock = if (i > 0) visible[i - 1] else null,
                        nextBlock = visible.getOrNull(i + 1),
                        isFirstContentBlockOfChapter = firstContentByChapter[blk.chapterNumber] == blk.id,
                        showPsalmChapterHeading = psalmHeadingByChapter[blk.chapterNumber] == blk.id,
                    )
                )
            }
            result.add(ScrollStreamItem.BookEndOrnament(bc))
        }
        result
    }

    val boundaryLazyIndices = remember(streamItems) {
        val set = HashSet<Int>()
        var prevBookId: Int? = null
        var prevChapter: Int? = null
        for (i in streamItems.indices) {
            when (val item = streamItems[i]) {
                is ScrollStreamItem.BookHeader -> {
                    set.add(SCROLL_TOP_SENTINEL_COUNT + i)
                    prevBookId = item.bookContent.book.id
                    prevChapter = 1
                }
                is ScrollStreamItem.BlockItem -> {
                    val bId = item.bookContent.book.id
                    val ch = item.block.chapterNumber
                    if (prevBookId == bId && prevChapter != null && ch != prevChapter) {
                        set.add(SCROLL_TOP_SENTINEL_COUNT + i)
                    }
                    prevBookId = bId
                    prevChapter = ch
                }
                is ScrollStreamItem.BookEndOrnament -> Unit
            }
        }
        set
    }
    val density = LocalDensity.current
    val boundarySlopPx = with(density) { 24.dp.toPx() }
    val bottomStopMarginPx = with(density) { 88.dp.toPx() }
    val latestBoundaryLazyIndices by rememberUpdatedState(boundaryLazyIndices)
    val boundaryFlingBehavior = remember(listState, boundarySlopPx, bottomStopMarginPx) {
        BoundaryDampedFlingBehavior(
            listState = listState,
            isBoundaryItem = { lazyIdx -> lazyIdx in latestBoundaryLazyIndices },
            boundarySlopPx = boundarySlopPx,
            bottomStopMarginPx = bottomStopMarginPx,
        )
    }

    val isLandscapeViewport = viewportWidthDp >= 600.dp
    var hasInitializedScroll by remember(uiState.scrollRequestNonce) { mutableStateOf(false) }

    LaunchedEffect(volumeKeyEvents, instantCut) {
        volumeKeyEvents.collect { delta ->
            onTouchActivity()
            val vpH = listState.layoutInfo.viewportSize.height.coerceAtLeast(240)
            val stepPx = delta * vpH * 0.85f
            if (instantCut) listState.scrollBy(stepPx)
            else listState.animateScrollBy(stepPx, tween(durationMillis = 320, easing = FastOutSlowInEasing))
        }
    }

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
            if (instantCut) listState.scrollBy(stepPx)
            else listState.animateScrollBy(stepPx, tween(durationMillis = 320, easing = FastOutSlowInEasing))
        }
    }

    // Live anchor snapshot locked at pinch start so every 0.5sp step reflows in place with zero drift.
    var pinchAnchorStreamKey by remember { mutableStateOf<String?>(null) }
    var pinchAnchorFraction by remember { mutableFloatStateOf(0f) }

    fun captureLiveScrollAnchor(): Pair<String, Float>? {
        if (streamItems.isEmpty()) return null
        val firstIdx = listState.firstVisibleItemIndex
        val firstOff = listState.firstVisibleItemScrollOffset
        val itemH = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstIdx }?.size ?: 0
        val mappedIdx = (firstIdx - SCROLL_TOP_SENTINEL_COUNT).coerceIn(0, streamItems.lastIndex)
        val firstItem = streamItems[mappedIdx]
        val frac = if (firstItem is ScrollStreamItem.BlockItem && itemH > 0) {
            (firstOff.toFloat() / itemH.toFloat()).coerceIn(0f, 0.95f)
        } else {
            0f
        }
        return firstItem.key to frac
    }

    LaunchedEffect(isPinchingFontSize) {
        if (isPinchingFontSize) {
            if (pinchAnchorStreamKey == null) {
                captureLiveScrollAnchor()?.let { (key, frac) ->
                    pinchAnchorStreamKey = key
                    pinchAnchorFraction = frac
                }
            }
        } else if (pinchAnchorStreamKey != null) {
            val settledKey = pinchAnchorStreamKey
            val settledFrac = pinchAnchorFraction
            withFrameNanos { }
            pinchAnchorStreamKey = null
            pinchAnchorFraction = 0f
            val settledItem = streamItems.firstOrNull { it.key == settledKey }
            if (settledItem is ScrollStreamItem.BlockItem) {
                val blk = settledItem.block
                val segs = settledItem.bookContent.segmentsByBlock[blk.id].orEmpty()
                val v = if (segs.size > 1 && blk.text.isNotEmpty() && settledFrac > 0.01f) {
                    val approxChar = (blk.text.length * settledFrac).roundToInt().coerceIn(0, blk.text.length)
                    segs.firstOrNull { approxChar in it.startChar..it.endChar }?.verseNumber
                        ?: blk.startVerse
                        ?: 1
                } else {
                    blk.startVerse ?: 1
                }
                viewModel.onReadingPositionChanged(
                    chapterNumber = blk.chapterNumber,
                    verseNumber = v,
                    blockId = blk.id,
                    scrollFraction = settledFrac,
                    dissolveChrome = false,
                    bookId = settledItem.bookContent.book.id,
                )
            }
        }
    }

    // Programmatic scroll ONLY on explicit jumps (scrollRequestNonce) or typography/viewport reflows;
    // NEVER re-triggered when scrolling naturally across chapters or books!
    LaunchedEffect(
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
        if (streamItems.isEmpty()) return@LaunchedEffect

        val activePinchKey = pinchAnchorStreamKey ?: if (isPinchingFontSize) {
            captureLiveScrollAnchor()?.let { (key, frac) ->
                pinchAnchorStreamKey = key
                pinchAnchorFraction = frac
                key
            }
        } else {
            null
        }

        val targetBookId = uiState.currentBook?.id ?: bookContent.book.id
        val streamIdx: Int
        val fraction: Float
        val isBookTop: Boolean

        val matchedPinchIdx = activePinchKey?.let { key -> streamItems.indexOfFirst { it.key == key } }
            ?.takeIf { it >= 0 }
        if (matchedPinchIdx != null) {
            streamIdx = matchedPinchIdx
            fraction = pinchAnchorFraction.coerceIn(0f, 0.95f)
            isBookTop = streamItems[matchedPinchIdx] is ScrollStreamItem.BookHeader && fraction < 0.01f
        } else {
            val derivedCharFraction = if (uiState.currentBlockScrollFraction <= 0.005f && uiState.currentCharOffset > 0 && uiState.currentBlockId > 0) {
                val blk = streamItems.firstOrNull { it is ScrollStreamItem.BlockItem && it.block.id == uiState.currentBlockId }
                    ?.let { (it as ScrollStreamItem.BlockItem).block }
                if (blk != null && blk.text.isNotEmpty()) {
                    (uiState.currentCharOffset.toFloat() / blk.text.length.toFloat()).coerceIn(0f, 0.95f)
                } else 0f
            } else 0f
            fraction = maxOf(uiState.currentBlockScrollFraction, derivedCharFraction).coerceIn(0f, 0.95f)
            isBookTop = uiState.currentChapter <= 1 && uiState.currentVerse <= 1 && fraction < 0.01f

            streamIdx = if (isBookTop) {
                streamItems.indexOfFirst { it is ScrollStreamItem.BookHeader && it.bookContent.book.id == targetBookId }
                    .takeIf { it >= 0 } ?: 0
            } else {
                val blockMatch = if (uiState.currentBlockId > 0) {
                    streamItems.indexOfFirst { it is ScrollStreamItem.BlockItem && it.block.id == uiState.currentBlockId }
                        .takeIf { it >= 0 }
                } else null
                blockMatch
                    ?: streamItems.indexOfFirst {
                        it is ScrollStreamItem.BlockItem &&
                            it.bookContent.book.id == targetBookId &&
                            it.block.chapterNumber == uiState.currentChapter
                    }.takeIf { it >= 0 }
                    ?: streamItems.indexOfFirst { it is ScrollStreamItem.BookHeader && it.bookContent.book.id == targetBookId }
                        .takeIf { it >= 0 }
                    ?: 0
            }
        }
        val targetItemIndex = (SCROLL_TOP_SENTINEL_COUNT + streamIdx)
            .coerceIn(SCROLL_TOP_SENTINEL_COUNT, SCROLL_TOP_SENTINEL_COUNT + streamItems.lastIndex)

        val currentVisible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItemIndex }
        if (!isBookTop && currentVisible != null && currentVisible.size > 0) {
            val initialPx = (currentVisible.size * fraction).roundToInt()
                .coerceIn(0, (currentVisible.size - 1).coerceAtLeast(0))
            listState.scrollToItem(targetItemIndex, initialPx)
        } else {
            listState.scrollToItem(targetItemIndex, 0)
        }

        if (!isBookTop && fraction > 0.005f) {
            withFrameNanos { }
            val measuredItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItemIndex }
            if (measuredItem != null && measuredItem.size > 0) {
                val offsetPx = (measuredItem.size * fraction).roundToInt()
                    .coerceIn(0, (measuredItem.size - 1).coerceAtLeast(0))
                listState.scrollToItem(targetItemIndex, offsetPx)
            }
        }
        withFrameNanos { }
        hasInitializedScroll = true
    }

    var visibleVerseSpanLabel by remember(bookContent.book.id) {
        mutableStateOf("${uiState.currentChapter}:${uiState.currentVerse}")
    }
    var isAtBookHeaderTop by remember(bookContent.book.id) {
        mutableStateOf(uiState.currentChapter == 1 && uiState.currentVerse <= 1)
    }

    val latestChromeOrPeekVisible by rememberUpdatedState(uiState.chromeVisible || uiState.versePeek != null)
    val latestIsPinchingFontSize by rememberUpdatedState(isPinchingFontSize || pinchAnchorStreamKey != null)

    LaunchedEffect(listState, streamItems, hasInitializedScroll) {
        if (streamItems.isEmpty() || !hasInitializedScroll) return@LaunchedEffect
        var lastReportedBookId = -1
        var lastReportedChapter = -1
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOff = listState.firstVisibleItemScrollOffset
            val visItems = listState.layoutInfo.visibleItemsInfo
            val itemH = visItems.firstOrNull { it.index == firstIdx }?.size ?: 0
            val mappedStreamIdx = (firstIdx - SCROLL_TOP_SENTINEL_COUNT).coerceIn(0, streamItems.lastIndex)
            val firstItem = streamItems[mappedStreamIdx]
            val activeBookId = firstItem.bookContent.book.id
            val atHeader = firstItem is ScrollStreamItem.BookHeader && firstOff < 120
            val scrolling = listState.isScrollInProgress
            val frac = if (!scrolling && firstItem is ScrollStreamItem.BlockItem && itemH > 0) {
                (firstOff.toFloat() / itemH.toFloat()).coerceIn(0f, 0.98f)
            } else 0f

            // Compute live visible verse span from visible blocks belonging to the active book
            var sCh: Int? = null
            var sV: Int? = null
            var eCh: Int? = null
            var eV: Int? = null
            for (info in visItems) {
                val sIdx = info.index - SCROLL_TOP_SENTINEL_COUNT
                val item = streamItems.getOrNull(sIdx) as? ScrollStreamItem.BlockItem ?: continue
                if (item.bookContent.book.id != activeBookId) continue
                val b = item.block
                if (b.startVerse != null) {
                    if (sCh == null) {
                        sCh = b.chapterNumber
                        sV = b.startVerse
                    }
                    eCh = b.chapterNumber
                    eV = b.endVerse ?: b.startVerse
                }
            }
            val spanStr = when {
                sCh == null || sV == null -> "1:1"
                eCh != null && eCh != sCh -> "$sCh:$sV–$eCh:${eV ?: sV}"
                eV != null && eV > sV -> "$sCh:$sV–$eV"
                else -> "$sCh:$sV"
            }

            val lastVisIdx = visItems.lastOrNull()?.index ?: 0
            val nearEnd = lastVisIdx >= SCROLL_TOP_SENTINEL_COUNT + streamItems.lastIndex - 16
            val nearStart = firstIdx <= SCROLL_TOP_SENTINEL_COUNT + 12

            listOf(
                mappedStreamIdx,
                (frac * 100f).roundToInt(),
                if (scrolling) 1 else 0,
                if (atHeader) 1 else 0,
                spanStr,
                if (nearEnd) 1 else 0,
                if (nearStart) 1 else 0,
            )
        }
            .distinctUntilChanged()
            .collect { tuple ->
                val streamIdx = tuple[0] as Int
                val quantizedFrac = (tuple[1] as Int) / 100f
                val scrolling = (tuple[2] as Int) == 1
                isAtBookHeaderTop = (tuple[3] as Int) == 1
                visibleVerseSpanLabel = tuple[4] as String
                val nearEnd = (tuple[5] as Int) == 1
                val nearStart = (tuple[6] as Int) == 1

                if (scrolling) onTouchActivity()
                if (hasInitializedScroll) {
                    if (nearEnd) viewModel.ensureNextBookLoadedForScroll()
                    if (nearStart) viewModel.ensurePreviousBookLoadedForScroll()
                }

                val item = streamItems.getOrNull(streamIdx)
                val itemBookId = item?.bookContent?.book?.id ?: -1
                val itemChapter = when (item) {
                    is ScrollStreamItem.BookHeader -> 1
                    is ScrollStreamItem.BlockItem -> item.block.chapterNumber
                    is ScrollStreamItem.BookEndOrnament -> item.bookContent.book.chapterCount
                    null -> -1
                }
                // Avoid hammering ViewModel StateFlow on every pixel while flinging (eliminates scroll jank)
                // and preserve locked reading anchor throughout pinch-to-resize reflows;
                // commit immediately when settled, when book/chapter changes, or to dissolve open chrome/peek.
                val shouldCommit = !latestIsPinchingFontSize && (
                    !scrolling ||
                        itemBookId != lastReportedBookId ||
                        itemChapter != lastReportedChapter ||
                        latestChromeOrPeekVisible
                    )
                if (!shouldCommit) return@collect
                lastReportedBookId = itemBookId
                lastReportedChapter = itemChapter
                when (item) {
                    is ScrollStreamItem.BookHeader -> {
                        val firstBlk = item.bookContent.blocks.firstOrNull { it.isParallelRef == 0 }
                        viewModel.onReadingPositionChanged(
                            chapterNumber = 1,
                            verseNumber = 1,
                            blockId = firstBlk?.id ?: 0,
                            scrollFraction = 0f,
                            dissolveChrome = scrolling,
                            bookId = item.bookContent.book.id,
                        )
                    }
                    is ScrollStreamItem.BlockItem -> {
                        val blk = item.block
                        val segs = item.bookContent.segmentsByBlock[blk.id].orEmpty()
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
                            bookId = item.bookContent.book.id,
                        )
                    }
                    is ScrollStreamItem.BookEndOrnament -> {
                        val lastBlk = item.bookContent.blocks.lastOrNull { it.isParallelRef == 0 }
                        if (lastBlk != null) {
                            viewModel.onReadingPositionChanged(
                                chapterNumber = lastBlk.chapterNumber,
                                verseNumber = lastBlk.endVerse ?: lastBlk.startVerse ?: 1,
                                blockId = lastBlk.id,
                                scrollFraction = 0f,
                                dissolveChrome = scrolling,
                                bookId = item.bookContent.book.id,
                            )
                        }
                    }
                    null -> Unit
                }
            }
    }

    val narrowPortrait = viewportWidthDp < 400.dp
    val horizontalMargin = metrics.outerHorizontalMarginDp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .padding(top = stableTopInsetDp)
            .pointerInput(Unit) {
                detectTapGestures {
                    onTouchActivity()
                    viewModel.onMarginOrWhitespaceTapped()
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        UnifiedReaderHeader(
            bookName = bookContent.book.name,
            backStack = uiState.backStack,
            fontChoice = uiState.settings.fontChoice,
            horizontalPadding = horizontalMargin + (if (narrowPortrait) 16.dp else 22.dp),
            onSelectBackStackIndex = { viewModel.returnToBackStackIndex(it) },
            rightLocatorText = visibleVerseSpanLabel,
            suppressBookTitleInIdle = isAtBookHeaderTop,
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
                flingBehavior = boundaryFlingBehavior,
                modifier = Modifier
                    .widthIn(max = metrics.maxMeasureDp)
                    .fillMaxWidth()
                    .fillMaxHeight(),
                contentPadding = PaddingValues(
                    start = horizontalMargin,
                    end = horizontalMargin,
                    top = 0.dp,
                    bottom = 44.dp,
                ),
            ) {
                // 1dp sentinel so firstVisibleItemIndex >= 1 allows atomic key-based anchor retention when prepending previous book
                item(key = "scroll_top_sentinel") {
                    Spacer(Modifier.height(1.dp))
                }

                items(
                    items = streamItems,
                    key = { it.key },
                ) { item ->
                    when (item) {
                        is ScrollStreamItem.BookHeader -> {
                            BookTitleHeader(
                                book = item.bookContent.book,
                                settings = uiState.settings,
                                metrics = metrics,
                            )
                        }
                        is ScrollStreamItem.BlockItem -> {
                            val itemBookId = item.bookContent.book.id
                            val itemSel = uiState.activeSelection?.takeIf { it.bookId == itemBookId }
                            val isHandleBlock = itemSel != null &&
                                (itemSel.startBlockId == item.block.id || itemSel.endBlockId == item.block.id)
                            ScriptureParagraphBlock(
                                block = item.block,
                                previousBlock = item.previousBlock,
                                nextBlock = item.nextBlock,
                                bookContent = item.bookContent,
                                settings = uiState.settings,
                                metrics = metrics,
                                highlights = uiState.highlightsByBook[itemBookId].orEmpty(),
                                notes = uiState.notesByBook[itemBookId].orEmpty(),
                                expandedNoteIds = uiState.expandedNoteIds,
                                activeSelection = itemSel,
                                arrivalHighlightVerse = uiState.arrivalHighlightVerse?.takeIf { itemBookId == bookContent.book.id },
                                narrowPortraitGutters = narrowPortrait,
                                isFirstContentBlockOfChapter = item.isFirstContentBlockOfChapter,
                                showPsalmChapterHeading = item.showPsalmChapterHeading,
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
                                modifier = Modifier.zIndex(if (isHandleBlock) 1f else 0f),
                            )
                        }
                        is ScrollStreamItem.BookEndOrnament -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 30.dp, bottom = 26.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Box(Modifier.width(34.dp).height(0.75.dp).background(palette.hairline))
                                BasicText(
                                    text = "  ❦  ",
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.sp, color = palette.accent.copy(alpha = 0.7f)),
                                )
                                Box(Modifier.width(34.dp).height(0.75.dp).background(palette.hairline))
                            }
                        }
                    }
                }
            }

            // Soft 14dp paper-edge fade at bottom of scroll viewport (crisp edge in E-Ink mode — Item #9)
            if (!instantCut) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(14.dp)
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                1.0f to palette.paper,
                            )
                        )
                )
            }
        }

        // Dedicated classic bottom foot margin above system navigation bar (Item #9)
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(metrics.footMarginDp + stableBottomInsetDp)
                .background(palette.paper)
        )
    }
}

/**
 * Exact TextMeasurer-Backed Spatial Pagination Reader (Items #4, #6, #7, #9, #13):
 * - Real Compose TextMeasurer measurement via [ComposeTextMeasurerPageMeasurer].
 * - Exact non-redundant slice-aware verse ranges (`1:1–9`) and suppressed opening-page running heads.
 * - Baseline-locked Verso/Recto two-page spreads with Van de Graaf asymmetric margins (no wireframe border!).
 * - Dedicated footMarginDp bottom margin deducted from pageHeightDp.
 * - Default Swipe-Only page turns (opt-in Left/Right or One-Handed with strict Rule 15 priority).
 * - Stationary UnifiedReaderHeader during horizontal page swipes & debounced live slider repagination.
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
    isPinchingFontSize: Boolean,
    volumeKeyEvents: kotlinx.coroutines.flow.Flow<Int>,
    keyboardNavEvents: kotlinx.coroutines.flow.Flow<ReaderKeyCommand>,
    onOpenPicker: () -> Unit,
    onTouchActivity: () -> Unit,
    viewModel: ReaderViewModel,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice, opticalSizeSp = 10f)
    val instantCut = LocalInstantCutMotion.current
    val density = LocalDensity.current
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val layoutDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer(cacheSize = 16)
    val layoutRegistry = remember(bookContent.book.id) { ReaderBlockLayoutRegistry() }

    val pageMeasurer = remember(fontFamilyResolver, density, layoutDirection) {
        val dedicatedMeasurer = TextMeasurer(
            defaultFontFamilyResolver = fontFamilyResolver,
            defaultDensity = density,
            defaultLayoutDirection = layoutDirection,
            cacheSize = 0,
        )
        ComposeTextMeasurerPageMeasurer(dedicatedMeasurer, density)
    }

    val isTwoPageSpread = metrics.allowTwoPageSpread
    val narrowPortrait = availableWidthDp < 400.dp
    val horizontalMargin = metrics.outerHorizontalMarginDp
    val spineW = if (isTwoPageSpread) hingeWidthDp.coerceIn(24.dp, 48.dp) else 0.dp
    // Van de Graaf asymmetric inner/outer spread margins (wider outer thumb margin, tighter spine)
    val spreadOuterMargin = horizontalMargin.coerceAtLeast(16.dp)
    val spreadInnerMargin = (horizontalMargin * 0.45f).coerceIn(6.dp, 20.dp)

    var measuredHeaderHeightDp by remember { mutableStateOf(49.dp) }
    val folioHeightDp = 24.dp
    val footMarginDp = metrics.footMarginDp

    val cutoutPadding = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal).asPaddingValues()
    val cutoutHorizontalDp = cutoutPadding.calculateLeftPadding(layoutDirection) +
        cutoutPadding.calculateRightPadding(layoutDirection)
    val usableViewportWidthDp = (availableWidthDp - cutoutHorizontalDp).coerceAtLeast(240.dp)
    val leftGutterScale = density.fontScale.coerceIn(1f, 1.45f)

    val columnWidthDp = if (isTwoPageSpread) {
        ((usableViewportWidthDp.value - spineW.value - (spreadOuterMargin.value + spreadInnerMargin.value) * 2f) / 2f)
            .coerceAtMost(metrics.maxMeasureDp.value)
            .coerceAtLeast(140f)
    } else {
        minOf(usableViewportWidthDp.value - horizontalMargin.value * 2f, metrics.maxMeasureDp.value)
            .coerceAtLeast(160f)
    }

    val verticalChromeAllowance = stableTopInsetDp.value +
        stableBottomInsetDp.value +
        measuredHeaderHeightDp.value +
        folioHeightDp.value +
        footMarginDp.value
    val pageHeightDp = (availableHeightDp.value - verticalChromeAllowance).coerceAtLeast(160f)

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
    val anchorCharOffset = if (uiState.currentCharOffset > 0) {
        uiState.currentCharOffset
    } else if (uiState.currentBlockScrollFraction > 0.01f) {
        val blk = bookContent.blocks.firstOrNull { it.id == anchorBlockId }
        if (blk != null && blk.text.isNotEmpty()) {
            (blk.text.length * uiState.currentBlockScrollFraction).roundToInt().coerceIn(0, blk.text.length)
        } else 0
    } else 0

    val latestAnchorBlockId by rememberUpdatedState(anchorBlockId)
    val latestAnchorCharOffset by rememberUpdatedState(anchorCharOffset)

    val paginationKey = listOf(
        bookContent.book.id,
        uiState.scrollRequestNonce,
        calibrated,
        uiState.settings.justifyText,
        uiState.settings.showSectionHeadings,
        uiState.settings.showVerseNumbers,
        uiState.settings.chapterNumeralStyle,
        uiState.bookNotes,
        uiState.expandedNoteIds,
        columnWidthDp.roundToInt(),
        pageHeightDp.roundToInt(),
        leftGutterScale,
    )
    var lastPaginationKey by remember { mutableStateOf<List<Any?>?>(null) }
    var paginated by remember {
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
                anchorCharOffset = anchorCharOffset,
                measurer = pageMeasurer,
                leftGutterScale = leftGutterScale,
            )
        )
    }
    var currentPageIdx by remember { mutableIntStateOf(paginated.anchoredPageIndex) }

    if (lastPaginationKey != null && lastPaginationKey != paginationKey) {
        val immediate = BookPaginator.buildAnchoredPageImmediate(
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
            anchorCharOffset = anchorCharOffset,
            measurer = pageMeasurer,
            leftGutterScale = leftGutterScale,
        )
        paginated = immediate
        currentPageIdx = immediate.anchoredPageIndex
    }
    lastPaginationKey = paginationKey
    var lastCompletedFullPaginationKey by remember { mutableStateOf<List<Any?>?>(null) }

    // Two-stage background full-book pagination:
    // Stage 1: Instant (<15ms) calibrated full-book layout so page turning is IMMEDIATELY responsive.
    // Stage 2: Exact Skia TextMeasurer refinement re-anchored to the reader's live position.
    // During an active pinch gesture, defer expensive full-book Skia passes until fingers lift
    // while buildAnchoredPageImmediate keeps the current page anchored synchronously in < 2ms.
    LaunchedEffect(paginationKey, isPinchingFontSize) {
        if (!isPinchingFontSize && lastCompletedFullPaginationKey == paginationKey && paginated.isFullBookComplete) {
            return@LaunchedEffect
        }
        if (isPinchingFontSize) {
            if (isTwoPageSpread) {
                delay(80)
                val fastFull = BookPaginator.paginateFullBook(
                    content = bookContent,
                    settings = uiState.settings,
                    metrics = metrics,
                    calibrated = calibrated,
                    bookNotes = uiState.bookNotes,
                    expandedNoteIds = uiState.expandedNoteIds,
                    columnWidthDp = columnWidthDp,
                    pageHeightDp = pageHeightDp,
                    narrowPortrait = narrowPortrait,
                    anchorBlockId = latestAnchorBlockId,
                    anchorCharOffset = latestAnchorCharOffset,
                    measurer = FallbackPageMeasurer(calibrated),
                    leftGutterScale = leftGutterScale,
                )
                paginated = fastFull
                val fastIdx = BookPaginator.findAnchoredPageIndex(fastFull.pages, latestAnchorBlockId, latestAnchorCharOffset)
                currentPageIdx = (fastIdx / 2) * 2
            }
            return@LaunchedEffect
        }
        if (uiState.displaySheetVisible) {
            delay(120)
        }
        val fastFull = BookPaginator.paginateFullBook(
            content = bookContent,
            settings = uiState.settings,
            metrics = metrics,
            calibrated = calibrated,
            bookNotes = uiState.bookNotes,
            expandedNoteIds = uiState.expandedNoteIds,
            columnWidthDp = columnWidthDp,
            pageHeightDp = pageHeightDp,
            narrowPortrait = narrowPortrait,
            anchorBlockId = latestAnchorBlockId,
            anchorCharOffset = latestAnchorCharOffset,
            measurer = FallbackPageMeasurer(calibrated),
            leftGutterScale = leftGutterScale,
        )
        paginated = fastFull
        val fastIdx = BookPaginator.findAnchoredPageIndex(fastFull.pages, latestAnchorBlockId, latestAnchorCharOffset)
        currentPageIdx = if (isTwoPageSpread) (fastIdx / 2) * 2 else fastIdx

        val exactFull = try {
            BookPaginator.paginateFullBook(
                content = bookContent,
                settings = uiState.settings,
                metrics = metrics,
                calibrated = calibrated,
                bookNotes = uiState.bookNotes,
                expandedNoteIds = uiState.expandedNoteIds,
                columnWidthDp = columnWidthDp,
                pageHeightDp = pageHeightDp,
                narrowPortrait = narrowPortrait,
                anchorBlockId = latestAnchorBlockId,
                anchorCharOffset = latestAnchorCharOffset,
                measurer = pageMeasurer,
                leftGutterScale = leftGutterScale,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
        if (exactFull != null && exactFull.pages.isNotEmpty()) {
            paginated = exactFull
            lastCompletedFullPaginationKey = paginationKey
            val exactIdx = BookPaginator.findAnchoredPageIndex(exactFull.pages, latestAnchorBlockId, latestAnchorCharOffset)
            currentPageIdx = if (isTwoPageSpread) (exactIdx / 2) * 2 else exactIdx
        }
    }

    val firstContentBlockIdsByChapter = remember(bookContent.book.id) {
        val map = HashMap<Int, Int>()
        for (b in bookContent.blocks) {
            if (b.isHeading == 0 && b.isParallelRef == 0 && b.style !in NON_OPENING_STYLES && b.text.isNotBlank()) {
                map.putIfAbsent(b.chapterNumber, b.id)
            }
        }
        map
    }
    val psalmHeadingBlockIdsByChapter = remember(bookContent.book.id, uiState.settings.showSectionHeadings) {
        val visible = bookContent.blocks.filter { b ->
            b.isParallelRef == 0 && (b.isHeading == 0 || uiState.settings.showSectionHeadings)
        }
        psalmHeadingBlockIdsByChapter(bookContent.book, visible)
    }
    val pageStep = if (isTwoPageSpread) 2 else 1
    val dragOffsetX = remember { Animatable(0f) }
    var slideWidthPx by remember { mutableFloatStateOf(0f) }
    var activeTurnJob by remember { mutableStateOf<Job?>(null) }
    var pendingTurnTargetIdx by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(paginationKey) {
        activeTurnJob?.cancel()
        activeTurnJob = null
        pendingTurnTargetIdx = null
        dragOffsetX.snapTo(0f)
    }

    fun commitPageTurn(targetIdx: Int) {
        val pages = paginated.pages
        val targetPage = pages.getOrNull(targetIdx) ?: return
        currentPageIdx = targetIdx
        val firstSlice = targetPage.slices.firstOrNull()
        viewModel.onReadingPositionChanged(
            chapterNumber = targetPage.startChapter,
            verseNumber = targetPage.startVerse,
            blockId = firstSlice?.block?.id ?: 0,
            scrollFraction = 0f,
            dissolveChrome = true,
            charOffset = firstSlice?.charStart ?: 0,
        )
    }

    fun settleInFlightTurn() {
        if (activeTurnJob?.isActive == true) {
            activeTurnJob?.cancel()
            activeTurnJob = null
            val pending = pendingTurnTargetIdx
            pendingTurnTargetIdx = null
            if (pending != null && pending in paginated.pages.indices) {
                commitPageTurn(pending)
            }
            scope.launch { dragOffsetX.snapTo(0f) }
        }
    }

    fun turnPage(delta: Int) {
        onTouchActivity()
        settleInFlightTurn()
        val pages = paginated.pages
        if (pages.isEmpty()) return
        val next = currentPageIdx + delta * pageStep
        when {
            next < 0 -> {
                if (paginated.isFullBookComplete) viewModel.navigateAdjacentBook(-1, openAtBookEnd = true)
                scope.launch {
                    if (instantCut) dragOffsetX.snapTo(0f)
                    else dragOffsetX.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
                }
            }
            next >= pages.size -> {
                if (paginated.isFullBookComplete) viewModel.navigateAdjacentBook(1)
                scope.launch {
                    if (instantCut) dragOffsetX.snapTo(0f)
                    else dragOffsetX.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
                }
            }
            else -> {
                val widthPx = slideWidthPx
                if (instantCut || widthPx <= 0f) {
                    commitPageTurn(next)
                    scope.launch { dragOffsetX.snapTo(0f) }
                } else {
                    val targetX = -delta * widthPx
                    pendingTurnTargetIdx = next
                    activeTurnJob = scope.launch {
                        try {
                            val remainingFraction = (abs(targetX - dragOffsetX.value) / widthPx).coerceIn(0.25f, 1f)
                            val durationMs = (220f * remainingFraction).roundToInt().coerceIn(110, 240)
                            dragOffsetX.animateTo(
                                targetValue = targetX,
                                animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
                            )
                            pendingTurnTargetIdx = null
                            commitPageTurn(next)
                            dragOffsetX.snapTo(0f)
                        } catch (ce: CancellationException) {
                            throw ce
                        }
                    }
                }
            }
        }
    }

    val latestTurnPage by rememberUpdatedState { delta: Int -> turnPage(delta) }
    val latestSettleInFlightTurn by rememberUpdatedState { settleInFlightTurn() }
    val latestCanSlideNext by rememberUpdatedState(currentPageIdx + pageStep < paginated.pages.size)
    val latestCanSlidePrev by rememberUpdatedState(currentPageIdx - pageStep >= 0)
    val latestSlideWidthPx by rememberUpdatedState(slideWidthPx)
    val latestPageTapMode by rememberUpdatedState(uiState.settings.pageTapMode)
    val latestHasActiveSelection by rememberUpdatedState(uiState.activeSelection != null)
    val latestHasOpenOverlay by rememberUpdatedState(
        uiState.chromeVisible || uiState.versePeek != null || uiState.activeSelection != null ||
            uiState.displaySheetVisible || uiState.referenceSheet != null || uiState.noteEditor != null
    )

    val allowEdgeTaps = uiState.settings.pageTapMode != PageTapMode.SWIPE_ONLY && !latestHasOpenOverlay

    fun handleEdgeZoneTap(zone: Int) {
        when (latestPageTapMode) {
            PageTapMode.SWIPE_ONLY -> viewModel.onMarginOrWhitespaceTapped()
            PageTapMode.STANDARD -> latestTurnPage(zone)
            PageTapMode.ONE_HANDED -> latestTurnPage(1) // Either edge advances; swipe right goes back
        }
    }
    val latestHandleEdgeZoneTap by rememberUpdatedState { zone: Int -> handleEdgeZoneTap(zone) }
    val stableEdgeTurnCallback = remember { { zone: Int -> latestHandleEdgeZoneTap(zone) } }

    LaunchedEffect(volumeKeyEvents, isTwoPageSpread) {
        volumeKeyEvents.collect { delta -> latestTurnPage(delta) }
    }

    LaunchedEffect(keyboardNavEvents, isTwoPageSpread) {
        keyboardNavEvents.collect { cmd ->
            when (cmd) {
                ReaderKeyCommand.NEXT_PAGE, ReaderKeyCommand.SCROLL_DOWN -> latestTurnPage(1)
                ReaderKeyCommand.PREV_PAGE, ReaderKeyCommand.SCROLL_UP -> latestTurnPage(-1)
            }
        }
    }

    var tapViewport by remember { mutableStateOf(PaginatedTapViewport()) }
    val latestTapViewport by rememberUpdatedState(tapViewport)

    // Unified single pointerInput handling BOTH horizontal page-turn swipes AND unconsumed whitespace taps
    // without down-event consumption conflicts between separate gesture detectors!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                tapViewport = PaginatedTapViewport(
                    rootLeftPx = coords.positionInRoot().x,
                    widthPx = coords.size.width.toFloat(),
                )
            }
            .pointerInput(bookContent.book.id, isTwoPageSpread, instantCut) {
                val swipeThresholdPx = 40.dp.toPx()
                val flingVelocityPx = 240.dp.toPx()
                val bezelDeadZonePx = 16.dp.toPx()
                val touchSlop = viewConfiguration.touchSlop

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (latestHasActiveSelection) return@awaitEachGesture

                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    val downPos = down.position
                    val viewportW = latestSlideWidthPx.takeIf { it > 0f } ?: size.width.toFloat().coerceAtLeast(200f)
                    val minDragX = if (latestCanSlideNext) -viewportW else -(viewportW * 0.35f)
                    val maxDragX = if (latestCanSlidePrev) viewportW else (viewportW * 0.35f)
                    var isDraggingHorizontally = false
                    var cancelledByMultiTouch = false
                    var totalDragX = 0f
                    var wasConsumedByChild = false
                    var upPos: Offset? = null

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.changes.size > 1) {
                            cancelledByMultiTouch = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!isDraggingHorizontally && !change.isConsumed) {
                                upPos = change.position
                            } else if (change.isConsumed) {
                                wasConsumedByChild = true
                            }
                            break
                        }
                        if (change.isConsumed) {
                            wasConsumedByChild = true
                            if (isDraggingHorizontally) {
                                cancelledByMultiTouch = true
                            }
                            break
                        }
                        val delta = change.position - change.previousPosition
                        val totalDelta = change.position - downPos
                        if (!isDraggingHorizontally) {
                            if (abs(totalDelta.x) > touchSlop && abs(totalDelta.x) > abs(totalDelta.y) * 1.1f) {
                                isDraggingHorizontally = true
                                latestSettleInFlightTurn()
                                change.consume()
                                totalDragX = totalDelta.x
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                if (!instantCut) {
                                    scope.launch {
                                        dragOffsetX.snapTo(totalDragX.coerceIn(minDragX, maxDragX))
                                    }
                                }
                            } else if (abs(totalDelta.y) > touchSlop * 1.5f) {
                                break
                            }
                        } else {
                            change.consume()
                            totalDragX += delta.x
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            if (!instantCut) {
                                val clamped = totalDragX.coerceIn(minDragX, maxDragX)
                                scope.launch { dragOffsetX.snapTo(clamped) }
                            }
                        }
                    }

                    if (isDraggingHorizontally) {
                        if (cancelledByMultiTouch) {
                            scope.launch {
                                if (instantCut) dragOffsetX.snapTo(0f)
                                else dragOffsetX.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
                            }
                        } else {
                            val vx = velocityTracker.calculateVelocity().x
                            val delta = when {
                                totalDragX < -swipeThresholdPx || vx < -flingVelocityPx -> 1
                                totalDragX > swipeThresholdPx || vx > flingVelocityPx -> -1
                                else -> 0
                            }
                            if (delta != 0) {
                                latestTurnPage(delta)
                            } else {
                                scope.launch {
                                    if (instantCut) dragOffsetX.snapTo(0f)
                                    else dragOffsetX.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                                }
                            }
                        }
                    } else if (!cancelledByMultiTouch && !wasConsumedByChild && upPos != null && (upPos - downPos).getDistance() <= touchSlop) {
                        onTouchActivity()
                        // Rule 15 priority: dismiss open chrome/peek/selection BEFORE any edge-tap turn
                        if (latestHasOpenOverlay) {
                            viewModel.onMarginOrWhitespaceTapped()
                        } else if (latestPageTapMode != PageTapMode.SWIPE_ONLY) {
                            val vp = latestTapViewport
                            val totalW = size.width.toFloat()
                            val zone = evaluatePaginationTapZone(
                                rootTapX = vp.rootLeftPx + upPos.x,
                                viewportRootLeft = vp.rootLeftPx,
                                viewportWidthPx = if (vp.widthPx > 0f) vp.widthPx else totalW,
                                bezelDeadZonePx = bezelDeadZonePx,
                                allowLeftEdge = true,
                                allowRightEdge = true,
                            )
                            when (zone) {
                                null -> Unit // Bezel dead zone
                                -1, 1 -> latestHandleEdgeZoneTap(zone)
                                else -> viewModel.onMarginOrWhitespaceTapped()
                            }
                        } else {
                            viewModel.onMarginOrWhitespaceTapped()
                        }
                    }
                }
            }
    ) {
        val leftPage = paginated.pages.getOrNull(currentPageIdx)
        val totalPages = paginated.pages.size
        val chromeActive = uiState.chromeVisible && uiState.activeSelection == null && !uiState.displaySheetVisible
        val offsetX = if (instantCut) 0f else dragOffsetX.value
        val incomingPageIdx = when {
            offsetX < -0.5f -> currentPageIdx + pageStep
            offsetX > 0.5f -> currentPageIdx - pageStep
            else -> -1
        }
        val hasIncomingPage = !instantCut && slideWidthPx > 0f && incomingPageIdx in paginated.pages.indices
        val incomingOffsetX = if (offsetX < 0f) offsetX + slideWidthPx else offsetX - slideWidthPx

        @Composable
        fun SinglePageSlideContent(pageIdx: Int, modifier: Modifier) {
            val page = paginated.pages.getOrNull(pageIdx)
            Column(modifier = modifier) {
                if (page != null) {
                    PageColumnContent(
                        page = page,
                        bookContent = bookContent,
                        uiState = uiState,
                        metrics = metrics,
                        narrowPortrait = narrowPortrait,
                        allowLeftEdgeTap = allowEdgeTaps,
                        allowRightEdgeTap = allowEdgeTaps,
                        paginatedViewport = tapViewport,
                        layoutRegistry = layoutRegistry,
                        firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                        psalmHeadingBlockIdsByChapter = psalmHeadingBlockIdsByChapter,
                        onTouchActivity = onTouchActivity,
                        onTurnPage = stableEdgeTurnCallback,
                        viewModel = viewModel,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalMargin),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }

                // Dedicated foot margin + non-redundant exact verse span & page folio
                Spacer(Modifier.height(footMarginDp * 0.55f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = folioHeightDp)
                        .padding(horizontal = horizontalMargin + (if (narrowPortrait) 20.dp else 26.dp)),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = page?.formatVerseRange().orEmpty(),
                        style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                    )
                    BasicText(
                        text = if (paginated.isFullBookComplete && totalPages > 0) "${pageIdx + 1} / $totalPages" else "",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                    )
                }
                Spacer(Modifier.height(footMarginDp * 0.45f))
            }
        }

        @Composable
        fun TwoPageSpreadSlideContent(basePageIdx: Int, modifier: Modifier) {
            val spreadLeft = paginated.pages.getOrNull(basePageIdx)
            val spreadRight = paginated.pages.getOrNull(basePageIdx + 1)
            Row(modifier = modifier) {
                // VERSO (Left Book Page): wider outer-left margin, tighter inner spine margin
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = spreadOuterMargin, end = spreadInnerMargin),
                ) {
                    UnifiedReaderHeader(
                        bookName = bookContent.book.name,
                        backStack = emptyList(),
                        fontChoice = uiState.settings.fontChoice,
                        horizontalPadding = 26.dp,
                        onSelectBackStackIndex = {},
                        rightLocatorText = null,
                        suppressBookTitleInIdle = spreadLeft?.showBookHeader == true,
                        onMeasuredHeightDp = { h ->
                            if (basePageIdx == currentPageIdx && h > 36.dp) measuredHeaderHeightDp = h
                        },
                    )
                    if (spreadLeft != null) {
                        PageColumnContent(
                            page = spreadLeft,
                            bookContent = bookContent,
                            uiState = uiState,
                            metrics = metrics,
                            narrowPortrait = false,
                            allowLeftEdgeTap = allowEdgeTaps,
                            allowRightEdgeTap = false,
                            paginatedViewport = tapViewport,
                            layoutRegistry = layoutRegistry,
                            firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                            psalmHeadingBlockIdsByChapter = psalmHeadingBlockIdsByChapter,
                            onTouchActivity = onTouchActivity,
                            onTurnPage = stableEdgeTurnCallback,
                            viewModel = viewModel,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(footMarginDp * 0.55f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = folioHeightDp)
                            .padding(horizontal = 26.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = if (paginated.isFullBookComplete && totalPages > 0) "${basePageIdx + 1}" else "",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                        )
                        BasicText(
                            text = spreadLeft?.formatVerseRange().orEmpty(),
                            style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                        )
                    }
                    Spacer(Modifier.height(footMarginDp * 0.45f))
                }

                // Refined archival center book spine shadow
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
                    Box(Modifier.width(0.75.dp).fillMaxHeight().background(palette.hairline.copy(alpha = 0.55f)))
                }

                // RECTO (Right Book Page): tighter inner spine margin, wider outer-right margin
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = spreadInnerMargin, end = spreadOuterMargin),
                ) {
                    UnifiedReaderHeader(
                        bookName = bookContent.book.name,
                        backStack = uiState.backStack,
                        fontChoice = uiState.settings.fontChoice,
                        horizontalPadding = 26.dp,
                        onSelectBackStackIndex = { viewModel.returnToBackStackIndex(it) },
                        rightLocatorText = spreadRight?.formatVerseRange(),
                        suppressBookTitleInIdle = true, // Verso shows book title; Recto shows verse span!
                    )
                    if (spreadRight != null) {
                        PageColumnContent(
                            page = spreadRight,
                            bookContent = bookContent,
                            uiState = uiState,
                            metrics = metrics,
                            narrowPortrait = false,
                            allowLeftEdgeTap = false,
                            allowRightEdgeTap = allowEdgeTaps,
                            paginatedViewport = tapViewport,
                            layoutRegistry = layoutRegistry,
                            firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                            psalmHeadingBlockIdsByChapter = psalmHeadingBlockIdsByChapter,
                            onTouchActivity = onTouchActivity,
                            onTurnPage = stableEdgeTurnCallback,
                            viewModel = viewModel,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(footMarginDp * 0.55f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = folioHeightDp)
                            .padding(horizontal = 26.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(Modifier.width(4.dp))
                        BasicText(
                            text = if (paginated.isFullBookComplete && spreadRight != null && totalPages > 0) {
                                "${basePageIdx + 2} / $totalPages"
                            } else {
                                ""
                            },
                            style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                        )
                    }
                    Spacer(Modifier.height(footMarginDp * 0.45f))
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(top = stableTopInsetDp, bottom = stableBottomInsetDp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!isTwoPageSpread) {
                // Stationary UnifiedReaderHeader (does NOT slide during horizontal page swipes!)
                UnifiedReaderHeader(
                    bookName = bookContent.book.name,
                    backStack = uiState.backStack,
                    fontChoice = uiState.settings.fontChoice,
                    horizontalPadding = horizontalMargin + (if (narrowPortrait) 16.dp else 22.dp),
                    onSelectBackStackIndex = { viewModel.returnToBackStackIndex(it) },
                    rightLocatorText = null,
                    suppressBookTitleInIdle = leftPage?.showBookHeader == true,
                    onMeasuredHeightDp = { h ->
                        if (uiState.backStack.isEmpty() && h > 36.dp) {
                            measuredHeaderHeightDp = h
                        }
                    },
                    modifier = Modifier.widthIn(max = metrics.maxMeasureDp),
                )

                // Sliding page viewport: current page slides out while incoming page slides in flush beside it
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = metrics.maxMeasureDp)
                        .fillMaxWidth()
                        .clipToBounds()
                        .onSizeChanged { slideWidthPx = it.width.toFloat() },
                ) {
                    if (hasIncomingPage) {
                        SinglePageSlideContent(
                            pageIdx = incomingPageIdx,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { translationX = incomingOffsetX },
                        )
                    }
                    SinglePageSlideContent(
                        pageIdx = currentPageIdx,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { translationX = offsetX },
                    )
                }
            } else {
                // Independent Two-Page Spread (Verso left + Spine + Recto right, no wireframe border, Van de Graaf margins)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .onSizeChanged { slideWidthPx = it.width.toFloat() },
                ) {
                    if (hasIncomingPage) {
                        TwoPageSpreadSlideContent(
                            basePageIdx = incomingPageIdx,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { translationX = incomingOffsetX },
                        )
                    }
                    TwoPageSpreadSlideContent(
                        basePageIdx = currentPageIdx,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { translationX = offsetX },
                    )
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
    psalmHeadingBlockIdsByChapter: Map<Int, Int>,
    onTouchActivity: () -> Unit,
    onTurnPage: (Int) -> Unit,
    viewModel: ReaderViewModel,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(0.dp), // Exact 0dp top padding so Verso & Recto baselines lock horizontally!
        userScrollEnabled = false,
    ) {
        if (page.showBookHeader) {
            item(key = "page_header_${page.pageIndex}") {
                BookTitleHeader(
                    book = bookContent.book,
                    settings = uiState.settings,
                    metrics = metrics,
                )
            }
        }
        itemsIndexed(
            items = page.slices,
            key = { _, slice -> "${page.pageIndex}_${slice.sliceKey}" },
        ) { idx, slice ->
            val prev = if (idx > 0) page.slices[idx - 1].block else slice.precedingBlock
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
                showPsalmChapterHeading = !slice.isContinuationSlice &&
                    psalmHeadingBlockIdsByChapter[slice.block.chapterNumber] == slice.block.id,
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
                onPaginationEdgeTap = if (allowLeftEdgeTap || allowRightEdgeTap) ({ delta -> onTurnPage(delta) }) else null,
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
                hasHighlightAt = { blk, rawOff -> viewModel.hasHighlightAt(blk, rawOff) },
                modifier = Modifier.zIndex(
                    if (uiState.activeSelection?.let { it.startBlockId == slice.block.id || it.endBlockId == slice.block.id } == true) 1f else 0f
                ),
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
