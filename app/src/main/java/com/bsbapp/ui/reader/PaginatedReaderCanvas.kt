package com.bsbapp.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.bsbapp.data.prefs.PageTapMode
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.repository.BookContent
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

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
internal fun PaginatedReaderCanvas(
    uiState: ReaderUiState,
    bookContent: BookContent,
    metrics: ReaderTypographyMetrics,
    availableWidthDp: Dp,
    availableHeightDp: Dp,
    stableTopInsetDp: Dp,
    stableBottomInsetDp: Dp,
    hingeWidthDp: Dp,
    isCompactLandscape: Boolean = false,
    isPinchingFontSize: Boolean,
    volumeKeyEvents: Flow<Int>,
    keyboardNavEvents: Flow<ReaderKeyCommand>,
    onOpenPicker: () -> Unit,
    onTouchActivity: () -> Unit,
    onSelectionAnchorBoundsChanged: (SelectionAnchorBounds?) -> Unit = {},
    onReferenceAnchorCaptured: (Offset) -> Unit = {},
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
    val spreadOuterMargin = horizontalMargin.coerceAtLeast(4.dp)
    val spreadInnerMargin = (horizontalMargin * 0.45f).coerceIn(6.dp, 20.dp)

    var measuredHeaderHeightDp by remember { mutableStateOf(49.dp) }
    val folioHeightDp = 24.dp
    val footMarginDp = metrics.footMarginDp

    val horizontalEdgeInsets = if (isCompactLandscape) {
        WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal).asPaddingValues()
    } else {
        WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal).asPaddingValues()
    }
    val cutoutHorizontalDp = horizontalEdgeInsets.calculateLeftPadding(layoutDirection) +
        horizontalEdgeInsets.calculateRightPadding(layoutDirection)
    val idleRailReserveDp = if (isCompactLandscape) COMPACT_LANDSCAPE_TOTAL_IDLE_RAIL_WIDTH else 0.dp
    val usableViewportWidthDp = (availableWidthDp - cutoutHorizontalDp - idleRailReserveDp).coerceAtLeast(200.dp)
    val leftGutterScale = density.fontScale.coerceIn(1f, 1.45f)

    val columnWidthDp = if (isTwoPageSpread) {
        ((usableViewportWidthDp.value - spineW.value - (spreadOuterMargin.value + spreadInnerMargin.value) * 2f) / 2f)
            .coerceAtMost(metrics.maxMeasureDp.value)
            .coerceAtLeast(140f)
    } else {
        minOf(usableViewportWidthDp.value - horizontalMargin.value * 2f, metrics.maxMeasureDp.value)
            .coerceAtLeast(160f)
    }

    val verticalChromeAllowance = if (isCompactLandscape) {
        stableTopInsetDp.value + stableBottomInsetDp.value + 4f
    } else {
        stableTopInsetDp.value +
            stableBottomInsetDp.value +
            measuredHeaderHeightDp.value +
            folioHeightDp.value +
            footMarginDp.value
    }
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

    fun buildImmediateAnchoredPage(): PaginatedBookResult = BookPaginator.buildAnchoredPageImmediate(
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

    suspend fun runFullBookPagination(measurer: PageBlockMeasurer): PaginatedBookResult = BookPaginator.paginateFullBook(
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
        measurer = measurer,
        leftGutterScale = leftGutterScale,
    )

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
    var paginated by remember { mutableStateOf(buildImmediateAnchoredPage()) }
    var currentPageIdx by remember { mutableIntStateOf(paginated.anchoredPageIndex) }

    if (lastPaginationKey != null && lastPaginationKey != paginationKey) {
        val immediate = buildImmediateAnchoredPage()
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
                val fastFull = runFullBookPagination(FallbackPageMeasurer(calibrated))
                paginated = fastFull
                val fastIdx = BookPaginator.findAnchoredPageIndex(fastFull.pages, latestAnchorBlockId, latestAnchorCharOffset)
                currentPageIdx = (fastIdx / 2) * 2
            }
            return@LaunchedEffect
        }
        if (uiState.displaySheetVisible) {
            delay(120)
        }
        val fastFull = runFullBookPagination(FallbackPageMeasurer(calibrated))
        paginated = fastFull
        val fastIdx = BookPaginator.findAnchoredPageIndex(fastFull.pages, latestAnchorBlockId, latestAnchorCharOffset)
        currentPageIdx = if (isTwoPageSpread) (fastIdx / 2) * 2 else fastIdx

        val exactFull = try {
            runFullBookPagination(pageMeasurer)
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
        firstContentBlockIdsByChapter(bookContent.blocks)
    }
    val psalmHeadingBlockIdsByChapter = remember(bookContent.book.id, uiState.settings.showSectionHeadings) {
        val visible = filterVisibleBlocks(bookContent.blocks, uiState.settings.showSectionHeadings)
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
        uiState.chromeVisible || uiState.versePeek != null || uiState.tappedVerseIndicator != null ||
            uiState.activeSelection != null || uiState.displaySheetVisible ||
            uiState.referenceSheet != null || uiState.noteEditor != null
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
                val bezelDeadZonePx = BEZEL_DEAD_ZONE_DP.dp.toPx()
                val touchSlop = viewConfiguration.touchSlop

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val hadSelectionAtDown = latestHasActiveSelection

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
                            if (!hadSelectionAtDown && abs(totalDelta.x) > touchSlop && abs(totalDelta.x) > abs(totalDelta.y) * 1.1f) {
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
                        onReferenceAnchorCaptured = onReferenceAnchorCaptured,
                        viewModel = viewModel,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalMargin),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }

                if (!isCompactLandscape) {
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
                            onReferenceAnchorCaptured = onReferenceAnchorCaptured,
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
                        readingMode = uiState.settings.readingMode,
                        onToggleReadingMode = { viewModel.updateReadingMode(ReadingMode.SCROLL) },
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
                            onReferenceAnchorCaptured = onReferenceAnchorCaptured,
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

        if (isCompactLandscape) {
            CompactLandscapeEdgeLayout(
                bookName = bookContent.book.name,
                backStack = uiState.backStack,
                fontChoice = uiState.settings.fontChoice,
                readingMode = uiState.settings.readingMode,
                verseLocatorText = leftPage?.formatVerseRange(),
                pageFolioText = if (paginated.isFullBookComplete && totalPages > 0) {
                    "${currentPageIdx + 1}/$totalPages"
                } else {
                    null
                },
                suppressBookTitle = leftPage?.showBookHeader == true,
                onToggleReadingMode = { viewModel.updateReadingMode(ReadingMode.SCROLL) },
                onSelectBackStackIndex = { viewModel.returnToBackStackIndex(it) },
                onEdgeTapped = {
                    onTouchActivity()
                    viewModel.onMarginOrWhitespaceTapped()
                },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = stableTopInsetDp, bottom = stableBottomInsetDp),
                    contentAlignment = BiasAlignment(horizontalBias = -0.5f, verticalBias = -1f),
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = metrics.maxMeasureDp)
                            .fillMaxWidth()
                            .fillMaxHeight()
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
                }
            }
        } else {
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
                        readingMode = uiState.settings.readingMode,
                        onToggleReadingMode = { viewModel.updateReadingMode(ReadingMode.SCROLL) },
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

        // Full-canvas selection handles overlay above paginated slides (never clipped by paragraph bounds!)
        CanvasSelectionHandlesOverlay(
            activeSelection = uiState.activeSelection,
            layoutRegistry = layoutRegistry,
            onHandleDragStart = { isStart ->
                onTouchActivity()
                viewModel.beginSelectionHandleDrag(isStart)
            },
            onHandleDragTarget = { targetBlk, targetRaw ->
                onTouchActivity()
                viewModel.updateSelectionHandleDrag(targetBlk, targetRaw)
            },
            onHandleDragEnd = {
                viewModel.endSelectionHandleDrag()
            },
            onSelectionAnchorBoundsChanged = onSelectionAnchorBoundsChanged,
        )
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
    onReferenceAnchorCaptured: (Offset) -> Unit,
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
                tappedVerseIndicator = uiState.tappedVerseIndicator,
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
                onReferenceAnchorCaptured = onReferenceAnchorCaptured,
                hasHighlightAt = { blk, rawOff -> viewModel.hasHighlightAt(blk, rawOff) },
                modifier = Modifier.zIndex(
                    if (uiState.activeSelection?.let { it.startBlockId == slice.block.id || it.endBlockId == slice.block.id } == true) 1f else 0f
                ),
            )
        }
    }
}
