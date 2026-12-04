package com.bsbapp.ui.reader

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.repository.BookContent
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.roundToInt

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
    private val listState: LazyListState,
    private val isBoundaryItem: (lazyItemIndex: Int) -> Boolean,
    private val boundarySlopPx: Float,
    private val bottomStopMarginPx: Float,
) : FlingBehavior {

    private val decaySpec = exponentialDecay<Float>(
        frictionMultiplier = 0.72f,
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
internal fun ScrollReaderCanvas(
    uiState: ReaderUiState,
    bookContent: BookContent,
    metrics: ReaderTypographyMetrics,
    viewportWidthDp: Dp,
    stableTopInsetDp: Dp,
    stableBottomInsetDp: Dp,
    isFlexTabletop: Boolean,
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
    val fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice)
    val instantCut = LocalInstantCutMotion.current
    val listState = rememberLazyListState()
    val layoutRegistry = remember { ReaderBlockLayoutRegistry() }

    val loadedBooks = uiState.loadedScrollBooks.ifEmpty { listOf(bookContent) }

    val streamItems = remember(loadedBooks, uiState.settings.showSectionHeadings) {
        val result = ArrayList<ScrollStreamItem>()
        for (bc in loadedBooks) {
            result.add(ScrollStreamItem.BookHeader(bc))
            val visible = filterVisibleBlocks(bc.blocks, uiState.settings.showSectionHeadings)
            val firstContentByChapter = firstContentBlockIdsByChapter(visible)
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
        uiState.settings.landscapeWidthFraction,
        uiState.settings.showSectionHeadings,
        uiState.settings.showVerseNumbers,
        isLandscapeViewport,
        isCompactLandscape,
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

    var visibleVerseSpanLabel by remember {
        mutableStateOf("${uiState.currentChapter}:${uiState.currentVerse}")
    }
    var isAtBookHeaderTop by remember {
        mutableStateOf(uiState.currentChapter == 1 && uiState.currentVerse <= 1)
    }

    val latestChromeOrPeekVisible by rememberUpdatedState(
        uiState.chromeVisible || uiState.versePeek != null || uiState.tappedVerseIndicator != null
    )
    val latestIsPinchingFontSize by rememberUpdatedState(isPinchingFontSize || pinchAnchorStreamKey != null)

    LaunchedEffect(listState, streamItems, hasInitializedScroll) {
        if (streamItems.isEmpty() || !hasInitializedScroll) return@LaunchedEffect
        // Wait one frame after streamItems changes (e.g. prepending previous book) so LazyColumn
        // finishes re-anchoring firstVisibleItemIndex before we map it into streamItems.
        withFrameNanos { }
        var lastReportedBookId = -1
        var lastReportedChapter = -1
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOff = listState.firstVisibleItemScrollOffset
            val visItems = listState.layoutInfo.visibleItemsInfo
            val firstVisInfo = visItems.firstOrNull { it.index == firstIdx }
            val itemH = firstVisInfo?.size ?: 0
            val mappedStreamIdx = (firstIdx - SCROLL_TOP_SENTINEL_COUNT).coerceIn(0, streamItems.lastIndex)
            val firstItem = streamItems[mappedStreamIdx]
            if (firstVisInfo != null && firstVisInfo.key != "scroll_top_sentinel" && firstVisInfo.key != firstItem.key) {
                return@snapshotFlow null
            }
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
            val spanStr = if (sCh == null || sV == null) {
                "1:1"
            } else {
                formatVerseSpanLabel(sCh, sV, eCh ?: sCh, eV ?: sV)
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
                if (tuple == null) return@collect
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
                    if (nearStart && scrolling) viewModel.ensurePreviousBookLoadedForScroll()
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
    var activeDragRootY by remember { mutableStateOf<Float?>(null) }
    var viewportRootBounds by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    val latestActiveDragRootY by rememberUpdatedState(activeDragRootY)
    val latestViewportRootBounds by rememberUpdatedState(viewportRootBounds)
    val edgeAutoScrollZonePx = with(density) { 68.dp.toPx() }
    val maxAutoScrollPxPerFrame = with(density) { 11.dp.toPx() }

    LaunchedEffect(activeDragRootY != null) {
        if (activeDragRootY == null) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val pointerY = latestActiveDragRootY ?: break
            val bounds = latestViewportRootBounds ?: continue
            val (topY, botY) = bounds
            val delta = when {
                pointerY < topY + edgeAutoScrollZonePx -> {
                    val ratio = ((topY + edgeAutoScrollZonePx - pointerY) / edgeAutoScrollZonePx).coerceIn(0f, 1f)
                    -maxAutoScrollPxPerFrame * ratio
                }
                pointerY > botY - edgeAutoScrollZonePx -> {
                    val ratio = ((pointerY - (botY - edgeAutoScrollZonePx)) / edgeAutoScrollZonePx).coerceIn(0f, 1f)
                    maxAutoScrollPxPerFrame * ratio
                }
                else -> 0f
            }
            if (abs(delta) > 0.5f) {
                listState.scrollBy(delta)
            }
        }
    }

    @Composable
    fun ScrollListViewport(
        bottomListPadding: Dp,
        fadeHeight: Dp,
        modifier: Modifier = Modifier,
    ) {
        Box(
            modifier = modifier.onGloballyPositioned { coords ->
                val top = coords.positionInRoot().y
                viewportRootBounds = top to (top + coords.size.height.toFloat())
            },
            contentAlignment = if (isCompactLandscape) {
                BiasAlignment(horizontalBias = -0.5f, verticalBias = -1f)
            } else {
                Alignment.TopCenter
            },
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
                    bottom = bottomListPadding,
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
                                tappedVerseIndicator = uiState.tappedVerseIndicator,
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
                                onDragPointerRootYChanged = { activeDragRootY = it },
                                onReferenceAnchorCaptured = onReferenceAnchorCaptured,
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

            // Soft paper-edge fade at bottom of scroll viewport (crisp edge in E-Ink mode — Item #9)
            if (!instantCut) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(fadeHeight)
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                1.0f to palette.paper,
                            )
                        )
                )
            }

            // Full-canvas selection handles overlay (never clipped by paragraph bounds!)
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
                    activeDragRootY = null
                    viewModel.endSelectionHandleDrag()
                },
                onDragPointerRootYChanged = { activeDragRootY = it },
                onSelectionAnchorBoundsChanged = onSelectionAnchorBoundsChanged,
            )
        }
    }

    if (isCompactLandscape) {
        CompactLandscapeEdgeLayout(
            bookName = bookContent.book.name,
            backStack = uiState.backStack,
            fontChoice = uiState.settings.fontChoice,
            readingMode = uiState.settings.readingMode,
            verseLocatorText = visibleVerseSpanLabel,
            pageFolioText = null,
            suppressBookTitle = isAtBookHeaderTop,
            onToggleReadingMode = { viewModel.updateReadingMode(ReadingMode.PAGINATED) },
            onSelectBackStackIndex = { viewModel.returnToBackStackIndex(it) },
            onEdgeTapped = {
                onTouchActivity()
                viewModel.onMarginOrWhitespaceTapped()
            },
        ) {
            ScrollListViewport(
                bottomListPadding = 22.dp,
                fadeHeight = 10.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = stableTopInsetDp, bottom = stableBottomInsetDp)
                    .pointerInput(Unit) {
                        detectTapGestures {
                            onTouchActivity()
                            viewModel.onMarginOrWhitespaceTapped()
                        }
                    },
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(top = stableTopInsetDp, bottom = stableBottomInsetDp)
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
                rightLocatorText = null,
                suppressBookTitleInIdle = isAtBookHeaderTop,
                readingMode = uiState.settings.readingMode,
                onToggleReadingMode = { viewModel.updateReadingMode(ReadingMode.PAGINATED) },
                modifier = Modifier.widthIn(max = metrics.maxMeasureDp),
            )

            ScrollListViewport(
                bottomListPadding = 44.dp,
                fadeHeight = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )

            // Dedicated foot margin + bottom-left verse span matching PaginatedReaderCanvas
            Spacer(Modifier.height(metrics.footMarginDp * 0.55f))
            Row(
                modifier = Modifier
                    .widthIn(max = metrics.maxMeasureDp)
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 24.dp)
                    .padding(horizontal = horizontalMargin + (if (narrowPortrait) 20.dp else 26.dp)),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = visibleVerseSpanLabel,
                    style = TextStyle(
                        fontFamily = BsbFonts.forChoice(uiState.settings.fontChoice, opticalSizeSp = 10f),
                        fontSize = 10.5.sp,
                        color = palette.inkMuted,
                        fontFeatureSettings = "onum",
                    ),
                )
            }
            Spacer(Modifier.height(metrics.footMarginDp * 0.45f))
        }
    }
}
