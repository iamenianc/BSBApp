package com.bsbapp.ui.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.merge
import kotlin.math.abs

internal fun isBottomEdgeSwipeUpTrigger(
    startYPx: Float,
    viewportHeightPx: Float,
    edgeZoneHeightPx: Float,
    deltaXPx: Float,
    deltaYPx: Float,
    minSwipeUpPx: Float,
): Boolean {
    if (viewportHeightPx <= 0f) return false
    if (startYPx < viewportHeightPx - edgeZoneHeightPx) return false
    return deltaYPx <= -minSwipeUpPx && -deltaYPx > abs(deltaXPx) * 1.25f
}

internal enum class ReaderKeyCommand {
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
    var selectionAnchorRootBounds by remember { mutableStateOf<SelectionAnchorBounds?>(null) }
    var readerRootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var referenceAnchorRootPos by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(uiState.activeSelection == null) {
        if (uiState.activeSelection == null) selectionAnchorRootBounds = null
    }
    val onSelectionAnchorBoundsChanged: (SelectionAnchorBounds?) -> Unit = { bounds ->
        if (bounds != selectionAnchorRootBounds) {
            selectionAnchorRootBounds = bounds
        }
    }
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

    fun dismissActiveOverlay() {
        when {
            uiState.noteEditor != null -> requestNoteEditorDismiss()
            uiState.referenceSheet != null -> viewModel.dismissReferenceSheet()
            uiState.displaySheetVisible -> viewModel.dismissDisplaySheet()
            uiState.activeSelection != null -> viewModel.clearSelection()
            uiState.chromeVisible -> viewModel.dismissChrome()
            uiState.versePeek != null || uiState.tappedVerseIndicator != null -> viewModel.dismissVersePeek()
        }
    }

    BackHandler(
        enabled = uiState.noteEditor != null ||
            uiState.referenceSheet != null ||
            uiState.displaySheetVisible ||
            uiState.activeSelection != null ||
            uiState.chromeVisible ||
            uiState.versePeek != null ||
            uiState.tappedVerseIndicator != null
    ) {
        dismissActiveOverlay()
    }

    val bookContent = uiState.bookContent

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { readerRootCoords = it }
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
                            dismissActiveOverlay()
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

        val isCompactLandscape = !isFlexTabletop &&
            availableWidthDp >= 520.dp &&
            availableWidthDp > availableHeightDp &&
            availableHeightDp < 500.dp
        val isLandscapeSideSheet = !isFlexTabletop && (availableWidthDp >= 600.dp || isCompactLandscape)
        val isNarrowScreen = availableWidthDp < 380.dp

        val resolvedSideSheetWidth = minOf(340.dp, availableWidthDp * 0.45f)
        val noteEditorSideWidth = minOf(340.dp, availableWidthDp * 0.48f)

        val hasActiveSideSheet = isLandscapeSideSheet && uiState.displaySheetVisible
        val sideSheetWidth = if (hasActiveSideSheet) resolvedSideSheetWidth else 0.dp
        val canvasWidthDp = (availableWidthDp - sideSheetWidth).coerceAtLeast(240.dp)

        val activeCanvasHeightDp = if (isFlexTabletop) topHalfHeightDp else availableHeightDp
        val metrics = rememberReaderTypographyMetrics(
            settings = uiState.settings,
            availableWidthDp = canvasWidthDp,
            availableHeightDp = activeCanvasHeightDp,
            isCompactLandscape = isCompactLandscape,
        )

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
                                isCompactLandscape = isCompactLandscape,
                                isPinchingFontSize = isPinchingFontSize,
                                volumeKeyEvents = mergedVolumeEvents,
                                keyboardNavEvents = keyboardNavEvents,
                                onOpenPicker = onOpenPicker,
                                onTouchActivity = { lastInteractionMillis = System.currentTimeMillis() },
                                onSelectionAnchorBoundsChanged = onSelectionAnchorBoundsChanged,
                                onReferenceAnchorCaptured = { referenceAnchorRootPos = it },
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
                                isCompactLandscape = isCompactLandscape,
                                isPinchingFontSize = isPinchingFontSize,
                                volumeKeyEvents = mergedVolumeEvents,
                                keyboardNavEvents = keyboardNavEvents,
                                onOpenPicker = onOpenPicker,
                                onTouchActivity = { lastInteractionMillis = System.currentTimeMillis() },
                                onSelectionAnchorBoundsChanged = onSelectionAnchorBoundsChanged,
                                onReferenceAnchorCaptured = { referenceAnchorRootPos = it },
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
                        if (!isCompactLandscape) {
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
                        .padding(top = topInset + if (isCompactLandscape) 8.dp else 52.dp),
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
                            ReaderSelectionBarHost(
                                uiState = uiState,
                                selection = uiState.activeSelection,
                                isFlexBottomDeck = true,
                                availableWidthDp = availableWidthDp,
                                context = context,
                                viewModel = viewModel,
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
                                    ReaderStatusSlotHost(
                                        uiState = uiState,
                                        isNarrowScreen = isNarrowScreen,
                                        onOpenPicker = onOpenPicker,
                                        viewModel = viewModel,
                                    )
                                }
                                ReaderBottomDockHost(
                                    uiState = uiState,
                                    onOpenPicker = onOpenPicker,
                                    onOpenLibrary = onOpenLibrary,
                                    onOpenSearch = onOpenSearch,
                                    viewModel = viewModel,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Standard Portrait, Compact Landscape (Edge-Docked), & Unfolded Tablet / Z Fold 6 layout
            val canvasTopInset = if (isCompactLandscape) maxOf(6.dp, rawCutoutTop) else stableTopInsetDp
            val canvasBottomInset = if (isCompactLandscape) 6.dp else stableBottomInsetDp
            val canSwipeUpForChrome by rememberUpdatedState(
                !uiState.chromeVisible && !anyBottomSheetOpen && uiState.activeSelection == null
            )
            val bottomEdgeZoneDp = stableBottomInsetDp + 44.dp

            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(canvasWidthDp)
                    .align(Alignment.CenterStart)
                    .pointerInput(bottomEdgeZoneDp) {
                        val edgeZonePx = bottomEdgeZoneDp.toPx()
                        val minSwipeUpPx = 24.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (!canSwipeUpForChrome) return@awaitEachGesture
                            val viewportH = size.height.toFloat()
                            if (down.position.y < viewportH - edgeZonePx) return@awaitEachGesture
                            val startPos = down.position
                            var triggered = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.size > 1) break
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (triggered) change.consume()
                                    break
                                }
                                if (triggered) {
                                    change.consume()
                                    continue
                                }
                                val dx = change.position.x - startPos.x
                                val dy = change.position.y - startPos.y
                                if (isBottomEdgeSwipeUpTrigger(
                                        startYPx = startPos.y,
                                        viewportHeightPx = viewportH,
                                        edgeZoneHeightPx = edgeZonePx,
                                        deltaXPx = dx,
                                        deltaYPx = dy,
                                        minSwipeUpPx = minSwipeUpPx,
                                    )
                                ) {
                                    triggered = true
                                    change.consume()
                                    lastInteractionMillis = System.currentTimeMillis()
                                    viewModel.showChrome()
                                } else if (abs(dx) > minSwipeUpPx || dy > minSwipeUpPx) {
                                    break
                                }
                            }
                        }
                    }
            ) {
                ScriptureCanvasContent(
                    canvasW = canvasWidthDp,
                    canvasH = availableHeightDp,
                    topInset = canvasTopInset,
                    bottomInset = canvasBottomInset,
                )
            }

            if (isCompactLandscape) {
                // Edge-docked nav overlay: left vertical chapter scrubber + right action rail
                CompactLandscapeNavOverlay(
                    visible = uiState.chromeVisible &&
                        uiState.activeSelection == null &&
                        !anyBottomSheetOpen,
                    bookName = uiState.currentBook?.shortName ?: "BSB",
                    currentBookId = uiState.currentBook?.id ?: uiState.settings.lastRead.bookId,
                    chapterNumber = uiState.currentChapter,
                    allBooks = uiState.allBooks,
                    fontChoice = uiState.settings.fontChoice,
                    onOpenPicker = onOpenPicker,
                    onOpenLibrary = onOpenLibrary,
                    onOpenSearch = onOpenSearch,
                    onOpenDisplay = { viewModel.openDisplaySheet() },
                    onStepChapter = { delta -> viewModel.navigateAdjacentChapter(delta) },
                    onScrubToPassage = { bookId, ch ->
                        viewModel.jumpToPassage(bookId, ch, 1, pushBackStack = false)
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                // Edge-corner anchored status slot (VersePeek / Toast / Undo)
                if (uiState.activeSelection == null && !anyBottomSheetOpen) {
                    val rightEdgeOffset = if (uiState.chromeVisible) {
                        COMPACT_LANDSCAPE_ACTION_RAIL_WIDTH + 8.dp
                    } else {
                        COMPACT_LANDSCAPE_IDLE_RAIL_WIDTH + 8.dp
                    }
                    val bottomEdgeOffset = if (uiState.chromeVisible) {
                        COMPACT_LANDSCAPE_SCRUBBER_BAR_HEIGHT + stableBottomInsetDp + 10.dp
                    } else {
                        10.dp
                    }
                    ReaderStatusSlotHost(
                        uiState = uiState,
                        isNarrowScreen = false,
                        onOpenPicker = onOpenPicker,
                        onBeforeOpenReferences = { referenceAnchorRootPos = null },
                        viewModel = viewModel,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = rightEdgeOffset, bottom = bottomEdgeOffset),
                    )
                }
            } else {
                // Coordinated bottom status slot stacked cleanly above ReaderBottomDock so scrubbing & 200% fontScale never collide
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (uiState.activeSelection == null && !anyBottomSheetOpen) {
                        ReaderStatusSlotHost(
                            uiState = uiState,
                            isNarrowScreen = isNarrowScreen,
                            onOpenPicker = onOpenPicker,
                            onBeforeOpenReferences = { referenceAnchorRootPos = null },
                            viewModel = viewModel,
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
                        ReaderBottomDockHost(
                            uiState = uiState,
                            onOpenPicker = onOpenPicker,
                            onOpenLibrary = onOpenLibrary,
                            onOpenSearch = onOpenSearch,
                            viewModel = viewModel,
                        )
                    }
                }
            }

            val selectionAnchorLocalBounds = remember(selectionAnchorRootBounds, readerRootCoords) {
                val rootBounds = selectionAnchorRootBounds ?: return@remember null
                val coords = readerRootCoords?.takeIf { it.isAttached } ?: return@remember rootBounds
                val origin = coords.positionInRoot()
                SelectionAnchorBounds(
                    topRootY = rootBounds.topRootY - origin.y,
                    bottomRootY = rootBounds.bottomRootY - origin.y,
                    centerRootX = rootBounds.centerRootX - origin.x,
                )
            }
            uiState.activeSelection?.let { sel ->
                ReaderSelectionBarHost(
                    uiState = uiState,
                    selection = sel,
                    isFlexBottomDeck = false,
                    availableWidthDp = availableWidthDp,
                    safeTopInsetDp = canvasTopInset,
                    safeBottomInsetDp = canvasBottomInset,
                    anchorLocalBounds = selectionAnchorLocalBounds,
                    context = context,
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            val showDismissScrim = (!isLandscapeSideSheet && uiState.displaySheetVisible) ||
                uiState.referenceSheet != null ||
                uiState.noteEditor != null
            AnimatedVisibility(
                visible = showDismissScrim,
                enter = if (instantCut) EnterTransition.None else fadeIn(tween(160)),
                exit = if (instantCut) ExitTransition.None else fadeOut(tween(130)),
                modifier = Modifier.fillMaxSize(),
            ) {
                val scrimAlpha = when {
                    uiState.displaySheetVisible -> 0.04f
                    uiState.referenceSheet != null -> 0f
                    isCompactLandscape && uiState.noteEditor != null -> 0.08f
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
                    sideSheetWidthDp = resolvedSideSheetWidth,
                    onOpenFullSettings = {
                        viewModel.dismissDisplaySheet()
                        onOpenSettings()
                    },
                    onDismiss = { viewModel.dismissDisplaySheet() },
                )
            }

            // Moveable, adaptive-height Notes & References pop-out box
            val refPopupEnter = if (instantCut) EnterTransition.None else fadeIn(tween(150)) + scaleIn(tween(160), initialScale = 0.94f)
            val refPopupExit = if (instantCut) ExitTransition.None else fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.96f)
            val anchorLocalPos = remember(referenceAnchorRootPos, readerRootCoords) {
                val rootPos = referenceAnchorRootPos ?: return@remember null
                val coords = readerRootCoords?.takeIf { it.isAttached } ?: return@remember rootPos
                rootPos - coords.positionInRoot()
            }
            AnimatedVisibility(
                visible = uiState.referenceSheet != null,
                enter = refPopupEnter,
                exit = refPopupExit,
                modifier = Modifier.fillMaxSize(),
            ) {
                lastRefSheet?.let { refSheet ->
                    AnchoredReferenceSheet(
                        sheet = refSheet,
                        fontChoice = uiState.settings.fontChoice,
                        isSideSheet = isLandscapeSideSheet,
                        isFlexBottomDeck = false,
                        maxPortraitHeightDp = availableHeightDp,
                        availableWidthDp = availableWidthDp,
                        safeTopInsetDp = canvasTopInset,
                        safeBottomInsetDp = canvasBottomInset,
                        anchorLocalPos = anchorLocalPos,
                        sideSheetWidthDp = resolvedSideSheetWidth,
                        onJumpToTarget = { bId, ch, v ->
                            viewModel.dismissReferenceSheet()
                            viewModel.jumpToPassage(bId, ch, v, pushBackStack = true)
                        },
                        onDismiss = { viewModel.dismissReferenceSheet() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // Scrollable, Discard-Guarded Margin Note Editor Sheet (Right-edge side panel in compact landscape)
            AnimatedVisibility(
                visible = uiState.noteEditor != null,
                enter = if (isCompactLandscape) sheetEnterSide else sheetEnterPortrait,
                exit = if (isCompactLandscape) sheetExitSide else sheetExitPortrait,
                modifier = Modifier.align(if (isCompactLandscape) Alignment.CenterEnd else Alignment.BottomCenter),
            ) {
                lastNoteEditor?.let { editor ->
                    MarginNoteEditorSheet(
                        editor = editor,
                        bookName = uiState.bookNameFor(editor.bookId),
                        fontChoice = uiState.settings.fontChoice,
                        isFlexBottomDeck = false,
                        isSideSheet = isCompactLandscape,
                        sideSheetWidthDp = noteEditorSideWidth,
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

@Composable
private fun ReaderStatusSlotHost(
    uiState: ReaderUiState,
    isNarrowScreen: Boolean,
    onOpenPicker: () -> Unit,
    viewModel: ReaderViewModel,
    modifier: Modifier = Modifier,
    onBeforeOpenReferences: () -> Unit = {},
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
            onBeforeOpenReferences()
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
        modifier = modifier,
    )
}

@Composable
private fun ReaderBottomDockHost(
    uiState: ReaderUiState,
    onOpenPicker: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    viewModel: ReaderViewModel,
) {
    ReaderBottomDock(
        bookName = uiState.currentBook?.shortName ?: "BSB",
        currentBookId = uiState.currentBook?.id ?: uiState.settings.lastRead.bookId,
        chapterNumber = uiState.currentChapter,
        allBooks = uiState.allBooks,
        fontChoice = uiState.settings.fontChoice,
        onOpenPicker = onOpenPicker,
        onOpenLibrary = onOpenLibrary,
        onOpenSearch = onOpenSearch,
        onOpenDisplay = { viewModel.openDisplaySheet() },
        onStepChapter = { delta -> viewModel.navigateAdjacentChapter(delta) },
        onScrubToPassage = { bookId, ch ->
            viewModel.jumpToPassage(bookId, ch, 1, pushBackStack = false)
        },
    )
}

@Composable
private fun ReaderSelectionBarHost(
    uiState: ReaderUiState,
    selection: ActiveWordSelection,
    isFlexBottomDeck: Boolean,
    availableWidthDp: Dp,
    context: Context,
    viewModel: ReaderViewModel,
    modifier: Modifier = Modifier,
    safeTopInsetDp: Dp = 0.dp,
    safeBottomInsetDp: Dp = 0.dp,
    anchorLocalBounds: SelectionAnchorBounds? = null,
) {
    CompactSelectionBar(
        bookName = uiState.bookNameFor(selection.bookId),
        selection = selection,
        lastHighlightStyle = uiState.settings.lastHighlightStyle,
        copyFormat = uiState.settings.copyFormat,
        fontChoice = uiState.settings.fontChoice,
        isFlexBottomDeck = isFlexBottomDeck,
        availableWidthDp = availableWidthDp,
        safeTopInsetDp = safeTopInsetDp,
        safeBottomInsetDp = safeBottomInsetDp,
        anchorLocalBounds = anchorLocalBounds,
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
        onBookmark = { viewModel.toggleBookmarkForSelection() },
        onChangeCopyFormat = { viewModel.updateCopyFormat(it) },
        modifier = modifier,
    )
}

private fun copyTextToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("BSB Scripture", text))
}
