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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.prefs.PageTapMode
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
 * Poetry & Wisdom books + Lamentations preserve continuous multi-chapter scrolling;
 * all other 60 books stop calmly at chapter boundaries in Scroll Mode (Item #8).
 */
internal fun isContinuousScrollBook(book: BookEntity): Boolean =
    book.genre == "Poetry & Wisdom" || book.code == "LAM"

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

    // Stable, visibility-invariant system bar insets -> ZERO vertical canvas jump when toggling chrome!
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
                        subtitle = if (last.chapterNumber > 1) "Chapter ${last.chapterNumber}" else null,
                        settings = uiState.settings,
                        metrics = metrics,
                    )
                }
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
                                bookName = uiState.currentBook?.name ?: "",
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

            // Coordinated non-colliding bottom status slot (Undo + Toast + non-scrolling VersePeekPill)
            if (uiState.activeSelection == null && !anyBottomSheetOpen) {
                val chapterCount = uiState.currentBook?.chapterCount ?: 1
                val dockClearance = if (uiState.chromeVisible) {
                    if (chapterCount > 1) 126.dp else 76.dp
                } else {
                    18.dp
                }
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
                    pendingUndo = uiState.pendingUndo,
                    onUndoDelete = { viewModel.undoLastDelete() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = stableBottomInsetDp + dockClearance),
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
                        bookName = uiState.currentBook?.name ?: "",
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

/**
 * Chapter-Bounded Vertical Scroll Reader (with Continuous Scroll exception for Poetry & Wisdom + Lamentations):
 * - Dedicated footMarginDp bottom screen margin with soft 14dp paper fade (crisp edge in E-Ink mode).
 * - Excludes blank-text blocks from firstContentBlockIdsByChapter (fixes Zephaniah 1 drop cap).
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
    val layoutRegistry = remember(bookContent.book.id) { ReaderBlockLayoutRegistry() }

    val continuousScroll = remember(bookContent.book.id) { isContinuousScrollBook(bookContent.book) }
    val activeChapter = uiState.currentChapter.coerceIn(1, bookContent.book.chapterCount)

    // Filter to visible blocks; scope to activeChapter for the 60 chapter-bounded books!
    val visibleBlocks = remember(
        bookContent.book.id,
        continuousScroll,
        activeChapter,
        uiState.settings.showSectionHeadings,
    ) {
        bookContent.blocks.filter { b ->
            val inScope = continuousScroll || b.chapterNumber == activeChapter
            inScope && b.isParallelRef == 0 && (b.isHeading == 0 || uiState.settings.showSectionHeadings)
        }
    }

    val showBookHeader = continuousScroll || activeChapter == 1

    val firstContentBlockIdsByChapter = remember(bookContent.book.id, bookContent.blocks.size) {
        val map = HashMap<Int, Int>()
        for (b in bookContent.blocks) {
            if (b.isHeading == 0 && b.isParallelRef == 0 && b.style !in NON_OPENING_STYLES && b.text.isNotBlank()) {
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
        activeChapter,
        continuousScroll,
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
        val headerOffset = if (showBookHeader) 1 else 0
        val activeIdx = if (uiState.currentBlockId > 0) {
            visibleBlocks.indexOfFirst { it.id == uiState.currentBlockId }.takeIf { it >= 0 } ?: 0
        } else {
            0
        }
        val fraction = uiState.currentBlockScrollFraction.coerceIn(0f, 0.95f)
        val isChapterTop = uiState.currentVerse <= 1 && activeIdx <= 2 && fraction < 0.01f
        val targetItemIndex = if (isChapterTop) 0 else (activeIdx + headerOffset).coerceIn(0, (visibleBlocks.size - 1 + headerOffset).coerceAtLeast(0))

        val currentVisible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItemIndex }
        if (currentVisible != null && currentVisible.size > 0 && targetItemIndex >= headerOffset) {
            val initialPx = (currentVisible.size * fraction).roundToInt()
                .coerceIn(0, (currentVisible.size - 1).coerceAtLeast(0))
            listState.scrollToItem(targetItemIndex, initialPx)
        } else {
            listState.scrollToItem(targetItemIndex, 0)
        }

        if (fraction > 0.005f && targetItemIndex >= headerOffset) {
            withFrameNanos { }
            val measuredItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItemIndex }
            if (measuredItem != null && measuredItem.size > 0) {
                val offsetPx = (measuredItem.size * fraction).roundToInt()
                    .coerceIn(0, (measuredItem.size - 1).coerceAtLeast(0))
                listState.scrollToItem(targetItemIndex, offsetPx)
            }
        }
    }

    var visibleVerseSpanLabel by remember(bookContent.book.id, activeChapter) {
        mutableStateOf("$activeChapter:1")
    }
    var isAtBookHeaderTop by remember(bookContent.book.id, activeChapter) {
        mutableStateOf(showBookHeader)
    }

    LaunchedEffect(listState, bookContent.book.id, visibleBlocks, showBookHeader) {
        val headerOffset = if (showBookHeader) 1 else 0
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOff = listState.firstVisibleItemScrollOffset
            val visItems = listState.layoutInfo.visibleItemsInfo
            val itemH = visItems.firstOrNull { it.index == firstIdx }?.size ?: 0
            val atHeader = showBookHeader && firstIdx == 0 && firstOff < 120
            val mappedBlockIdx = when {
                firstIdx < headerOffset -> 0
                firstIdx - headerOffset < visibleBlocks.size -> firstIdx - headerOffset
                else -> (visibleBlocks.lastIndex).coerceAtLeast(0)
            }
            val frac = if (firstIdx >= headerOffset && itemH > 0) {
                (firstOff.toFloat() / itemH.toFloat()).coerceIn(0f, 0.98f)
            } else 0f

            // Compute live visible verse span from all visible content items
            var sCh: Int? = null
            var sV: Int? = null
            var eCh: Int? = null
            var eV: Int? = null
            for (info in visItems) {
                val bIdx = info.index - headerOffset
                val b = visibleBlocks.getOrNull(bIdx) ?: continue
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
                sCh == null || sV == null -> "$activeChapter:1"
                eCh != null && eCh != sCh -> "$sCh:$sV–$eCh:${eV ?: sV}"
                eV != null && eV > sV -> "$sCh:$sV–$eV"
                else -> "$sCh:$sV"
            }

            listOf(mappedBlockIdx, (frac * 100f).roundToInt(), if (listState.isScrollInProgress) 1 else 0, if (atHeader) 1 else 0, spanStr)
        }
            .distinctUntilChanged()
            .collect { tuple ->
                val blockIdx = tuple[0] as Int
                val quantizedFrac = (tuple[1] as Int) / 100f
                val scrolling = (tuple[2] as Int) == 1
                isAtBookHeaderTop = (tuple[3] as Int) == 1
                visibleVerseSpanLabel = tuple[4] as String

                if (scrolling) onTouchActivity()
                val blk = visibleBlocks.getOrNull(blockIdx)
                if (blk != null) {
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
            chapterNumber = uiState.currentChapter,
            chromeVisible = uiState.chromeVisible && uiState.activeSelection == null && !uiState.displaySheetVisible,
            returnPoint = uiState.returnPoint,
            fontChoice = uiState.settings.fontChoice,
            horizontalPadding = horizontalMargin + (if (narrowPortrait) 16.dp else 22.dp),
            onOpenPicker = onOpenPicker,
            onReturnClick = { viewModel.returnToPreviousLocation() },
            onToggleChrome = { viewModel.onMarginOrWhitespaceTapped() },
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
                if (showBookHeader) {
                    item(key = "book_header_${bookContent.book.id}") {
                        BookTitleHeader(
                            book = bookContent.book,
                            settings = uiState.settings,
                            metrics = metrics,
                        )
                    }
                }

                itemsIndexed(
                    items = visibleBlocks,
                    key = { _, blk -> blk.id },
                ) { index, block ->
                    val prev = if (index > 0) visibleBlocks[index - 1] else null
                    val next = visibleBlocks.getOrNull(index + 1)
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

                // Chapter-end / Book-end ornament & >= 48dp Previous / Next navigation controls (Item #8)
                item(key = "footer_${bookContent.book.id}_$activeChapter") {
                    val isLastChapterOfBook = activeChapter >= bookContent.book.chapterCount
                    val isFirstChapterOfBook = activeChapter <= 1
                    val prevLabel = if (continuousScroll || isFirstChapterOfBook) "← Previous Book" else "← Chapter ${activeChapter - 1}"
                    val nextLabel = if (continuousScroll || isLastChapterOfBook) "Next Book →" else "Chapter ${activeChapter + 1} →"

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 28.dp, bottom = 20.dp, start = 16.dp, end = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Row(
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        if (continuousScroll) {
                                            viewModel.navigateAdjacentBook(-1, openAtBookEnd = true)
                                        } else {
                                            viewModel.navigateAdjacentChapter(-1)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                BasicText(
                                    text = prevLabel,
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, color = palette.inkSecondary),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.accentSubtle)
                                    .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                                    .clickable {
                                        if (continuousScroll) {
                                            viewModel.navigateAdjacentBook(1)
                                        } else {
                                            viewModel.navigateAdjacentChapter(1)
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                BasicText(
                                    text = nextLabel,
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, color = palette.accent, fontWeight = FontWeight.Medium),
                                )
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

    val columnWidthDp = if (isTwoPageSpread) {
        ((availableWidthDp.value - spineW.value - (spreadOuterMargin.value + spreadInnerMargin.value) * 2f) / 2f)
            .coerceAtMost(metrics.maxMeasureDp.value)
            .coerceAtLeast(140f)
    } else {
        minOf(availableWidthDp.value - horizontalMargin.value * 2f, metrics.maxMeasureDp.value)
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
    val anchorCharOffset = uiState.currentCharOffset

    var paginated by remember(
        bookContent.book.id,
        uiState.scrollRequestNonce,
        calibrated,
        uiState.settings.showSectionHeadings,
        uiState.settings.showVerseNumbers,
        uiState.settings.chapterNumeralStyle,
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
                anchorCharOffset = anchorCharOffset,
                measurer = pageMeasurer,
            )
        )
    }
    var currentPageIdx by remember(
        bookContent.book.id,
        uiState.scrollRequestNonce,
        calibrated,
        uiState.settings.showSectionHeadings,
        uiState.settings.showVerseNumbers,
        uiState.settings.chapterNumeralStyle,
        uiState.bookNotes.size,
        uiState.expandedNoteIds,
        columnWidthDp.roundToInt(),
        pageHeightDp.roundToInt(),
    ) {
        mutableIntStateOf(paginated.anchoredPageIndex)
    }

    // Debounce background full-book repagination by 120ms during live slider drags while Step 1 stays instant!
    LaunchedEffect(
        bookContent.book.id,
        uiState.scrollRequestNonce,
        calibrated,
        uiState.settings.showSectionHeadings,
        uiState.settings.showVerseNumbers,
        uiState.settings.chapterNumeralStyle,
        uiState.bookNotes.size,
        uiState.expandedNoteIds,
        columnWidthDp.roundToInt(),
        pageHeightDp.roundToInt(),
    ) {
        if (uiState.displaySheetVisible) {
            delay(120)
        }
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
            anchorCharOffset = anchorCharOffset,
            measurer = pageMeasurer,
        )
        paginated = full
        currentPageIdx = if (isTwoPageSpread) (full.anchoredPageIndex / 2) * 2 else full.anchoredPageIndex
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
    val bookOpeningBlockId = firstContentBlockIdsByChapter[1]
    val pageStep = if (isTwoPageSpread) 2 else 1

    fun turnPage(delta: Int) {
        onTouchActivity()
        val pages = paginated.pages
        if (pages.isEmpty()) return
        val next = currentPageIdx + delta * pageStep
        when {
            next < 0 -> if (paginated.isFullBookComplete) viewModel.navigateAdjacentBook(-1, openAtBookEnd = true)
            next >= pages.size -> if (paginated.isFullBookComplete) viewModel.navigateAdjacentBook(1)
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
                    charOffset = firstSlice?.charStart ?: 0,
                )
            }
        }
    }

    val latestTurnPage by rememberUpdatedState(::turnPage)
    val latestPageTapMode by rememberUpdatedState(uiState.settings.pageTapMode)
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

    LaunchedEffect(volumeKeyEvents, paginated.pages.size, isTwoPageSpread) {
        volumeKeyEvents.collect { delta -> latestTurnPage(delta) }
    }

    LaunchedEffect(keyboardNavEvents, paginated.pages.size, isTwoPageSpread) {
        keyboardNavEvents.collect { cmd ->
            when (cmd) {
                ReaderKeyCommand.NEXT_PAGE, ReaderKeyCommand.SCROLL_DOWN -> latestTurnPage(1)
                ReaderKeyCommand.PREV_PAGE, ReaderKeyCommand.SCROLL_UP -> latestTurnPage(-1)
            }
        }
    }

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
            .pointerInput(bookContent.book.id, paginated.pages.size, isTwoPageSpread, instantCut, uiState.activeSelection == null) {
                if (uiState.activeSelection != null) return@pointerInput
                val swipeThresholdPx = 48.dp.toPx()
                val flingVelocityPx = 300.dp.toPx()
                val maxFollowPx = size.width.toFloat().coerceAtLeast(200f) * 0.42f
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
                            latestTurnPage(delta)
                        }
                        scope.launch {
                            if (instantCut) dragOffsetX.snapTo(0f)
                            else dragOffsetX.animateTo(0f, tween(150))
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
            .pointerInput(tapViewport) {
                val bezelDeadZonePx = 16.dp.toPx()
                detectTapGestures { tapOffset ->
                    onTouchActivity()
                    // Rule 15 priority: dismiss open chrome/peek/selection BEFORE any edge-tap turn
                    if (latestHasOpenOverlay) {
                        viewModel.onMarginOrWhitespaceTapped()
                        return@detectTapGestures
                    }
                    if (latestPageTapMode != PageTapMode.SWIPE_ONLY) {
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
                            -1, 1 -> {
                                handleEdgeZoneTap(zone)
                                return@detectTapGestures
                            }
                        }
                    }
                    viewModel.onMarginOrWhitespaceTapped()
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
                .padding(top = stableTopInsetDp, bottom = stableBottomInsetDp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!isTwoPageSpread) {
                // Stationary UnifiedReaderHeader (does NOT slide during horizontal page swipes!)
                UnifiedReaderHeader(
                    bookName = bookContent.book.name,
                    chapterNumber = leftPage?.startChapter ?: uiState.currentChapter,
                    chromeVisible = chromeActive,
                    returnPoint = uiState.returnPoint,
                    fontChoice = uiState.settings.fontChoice,
                    horizontalPadding = horizontalMargin + (if (narrowPortrait) 16.dp else 22.dp),
                    onOpenPicker = onOpenPicker,
                    onReturnClick = { viewModel.returnToPreviousLocation() },
                    onToggleChrome = { viewModel.onMarginOrWhitespaceTapped() },
                    rightLocatorText = null,
                    suppressBookTitleInIdle = leftPage?.showBookHeader == true,
                    onMeasuredHeightDp = { h -> if (h > 36.dp) measuredHeaderHeightDp = h },
                    modifier = Modifier.widthIn(max = metrics.maxMeasureDp),
                )

                // Sliding page body + folio seated inside dedicated footMarginDp
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = metrics.maxMeasureDp)
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationX = if (instantCut) 0f else dragOffsetX.value
                        },
                ) {
                    if (leftPage != null) {
                        PageColumnContent(
                            page = leftPage,
                            bookContent = bookContent,
                            uiState = uiState,
                            metrics = metrics,
                            narrowPortrait = narrowPortrait,
                            allowLeftEdgeTap = allowEdgeTaps,
                            allowRightEdgeTap = allowEdgeTaps,
                            paginatedViewport = tapViewport,
                            layoutRegistry = layoutRegistry,
                            firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                            bookOpeningBlockId = bookOpeningBlockId,
                            onTouchActivity = onTouchActivity,
                            onTurnPage = ::handleEdgeZoneTap,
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
                            text = leftPage?.formatVerseRange().orEmpty(),
                            style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                        )
                        BasicText(
                            text = if (paginated.isFullBookComplete && totalPages > 0) "${currentPageIdx + 1} / $totalPages" else "",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                        )
                    }
                    Spacer(Modifier.height(footMarginDp * 0.45f))
                }
            } else {
                // Independent Two-Page Spread (Verso left + Spine + Recto right, no wireframe border, Van de Graaf margins)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationX = if (instantCut) 0f else dragOffsetX.value
                        },
                ) {
                    // VERSO (Left Book Page): wider outer-left margin, tighter inner spine margin
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = spreadOuterMargin, end = spreadInnerMargin),
                    ) {
                        UnifiedReaderHeader(
                            bookName = bookContent.book.name,
                            chapterNumber = leftPage?.startChapter ?: uiState.currentChapter,
                            chromeVisible = chromeActive,
                            returnPoint = null,
                            fontChoice = uiState.settings.fontChoice,
                            horizontalPadding = 26.dp,
                            onOpenPicker = onOpenPicker,
                            onReturnClick = {},
                            onToggleChrome = { viewModel.onMarginOrWhitespaceTapped() },
                            rightLocatorText = null,
                            suppressBookTitleInIdle = leftPage?.showBookHeader == true,
                            onMeasuredHeightDp = { h -> if (h > 36.dp) measuredHeaderHeightDp = h },
                        )
                        if (leftPage != null) {
                            PageColumnContent(
                                page = leftPage,
                                bookContent = bookContent,
                                uiState = uiState,
                                metrics = metrics,
                                narrowPortrait = false,
                                allowLeftEdgeTap = allowEdgeTaps,
                                allowRightEdgeTap = false,
                                paginatedViewport = tapViewport,
                                layoutRegistry = layoutRegistry,
                                firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                                bookOpeningBlockId = bookOpeningBlockId,
                                onTouchActivity = onTouchActivity,
                                onTurnPage = ::handleEdgeZoneTap,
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
                                text = if (paginated.isFullBookComplete && totalPages > 0) "${currentPageIdx + 1}" else "",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, color = palette.inkMuted, fontFeatureSettings = "onum"),
                            )
                            BasicText(
                                text = leftPage?.formatVerseRange().orEmpty(),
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
                            chapterNumber = rightPage?.startChapter ?: leftPage?.endChapter ?: uiState.currentChapter,
                            chromeVisible = chromeActive,
                            returnPoint = uiState.returnPoint,
                            fontChoice = uiState.settings.fontChoice,
                            horizontalPadding = 26.dp,
                            onOpenPicker = onOpenPicker,
                            onReturnClick = { viewModel.returnToPreviousLocation() },
                            onToggleChrome = { viewModel.onMarginOrWhitespaceTapped() },
                            rightLocatorText = rightPage?.formatVerseRange(),
                            suppressBookTitleInIdle = true, // Verso shows book title; Recto shows verse span!
                        )
                        if (rightPage != null) {
                            PageColumnContent(
                                page = rightPage,
                                bookContent = bookContent,
                                uiState = uiState,
                                metrics = metrics,
                                narrowPortrait = false,
                                allowLeftEdgeTap = false,
                                allowRightEdgeTap = allowEdgeTaps,
                                paginatedViewport = tapViewport,
                                layoutRegistry = layoutRegistry,
                                firstContentBlockIdsByChapter = firstContentBlockIdsByChapter,
                                bookOpeningBlockId = bookOpeningBlockId,
                                onTouchActivity = onTouchActivity,
                                onTurnPage = ::handleEdgeZoneTap,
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
                                text = if (paginated.isFullBookComplete && rightPage != null && totalPages > 0) {
                                    "${currentPageIdx + 2} / $totalPages"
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
