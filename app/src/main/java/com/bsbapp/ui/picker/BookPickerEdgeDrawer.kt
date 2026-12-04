package com.bsbapp.ui.picker

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val BOOK_PICKER_DRAWER_ROOT_TAG = "book_picker_drawer_root"
internal const val BOOK_PICKER_DRAWER_PANEL_TAG = "book_picker_drawer_panel"
internal const val BOOK_PICKER_DRAWER_SCRIM_TAG = "book_picker_drawer_scrim"

internal enum class EdgeDragDecision {
    PENDING,
    CAPTURE,
    ABORT,
}

/**
 * Pure-Kotlin geometry and gesture thresholds for the left-edge book selection drawer.
 */
internal object BookPickerEdgeSwipeMath {
    const val EDGE_TRIGGER_ZONE_DP = 40f
    const val SYSTEM_GESTURE_EXCLUSION_MAX_HEIGHT_DP = 200f
    const val OPEN_PROGRESS_THRESHOLD = 0.28f
    const val CLOSE_KEEP_OPEN_THRESHOLD = 0.72f
    const val FLING_VELOCITY_THRESHOLD_DP_PER_SEC = 320f
    const val WIDE_SCREEN_BREAKPOINT_DP = 600f
    const val MAX_WIDE_DRAWER_WIDTH_DP = 460f
    const val WIDE_DRAWER_WIDTH_FRACTION = 0.80f
    const val MIN_WIDE_DRAWER_WIDTH_DP = 360f
    const val DRAG_SLOP_FACTOR = 0.85f
    const val HORIZONTAL_BIAS_OPEN = 1.15f
    const val HORIZONTAL_BIAS_CLOSE = 1.20f

    fun computeDrawerWidthDp(availableWidthDp: Float): Float {
        if (availableWidthDp <= 0f) return 0f
        return if (availableWidthDp < WIDE_SCREEN_BREAKPOINT_DP) {
            availableWidthDp
        } else {
            (availableWidthDp * WIDE_DRAWER_WIDTH_FRACTION)
                .coerceAtMost(MAX_WIDE_DRAWER_WIDTH_DP)
                .coerceAtLeast(minOf(MIN_WIDE_DRAWER_WIDTH_DP, availableWidthDp))
        }
    }

    fun isInLeftEdgeZone(
        startXPx: Float,
        leftInsetPx: Float,
        edgeZonePx: Float,
    ): Boolean {
        if (edgeZonePx <= 0f) return false
        return startXPx >= 0f && startXPx <= (leftInsetPx.coerceAtLeast(0f) + edgeZonePx)
    }

    fun evaluateOpenDragLock(
        deltaXPx: Float,
        deltaYPx: Float,
        touchSlopPx: Float,
    ): EdgeDragDecision {
        val effectiveSlop = (touchSlopPx * DRAG_SLOP_FACTOR).coerceAtLeast(4f)
        return when {
            deltaXPx >= effectiveSlop && deltaXPx > abs(deltaYPx) * HORIZONTAL_BIAS_OPEN ->
                EdgeDragDecision.CAPTURE
            deltaXPx <= -effectiveSlop || abs(deltaYPx) > touchSlopPx * HORIZONTAL_BIAS_OPEN ->
                EdgeDragDecision.ABORT
            else -> EdgeDragDecision.PENDING
        }
    }

    fun evaluateCloseDragLock(
        deltaXPx: Float,
        deltaYPx: Float,
        touchSlopPx: Float,
    ): EdgeDragDecision {
        val effectiveSlop = touchSlopPx.coerceAtLeast(4f)
        return when {
            deltaXPx <= -effectiveSlop && -deltaXPx > abs(deltaYPx) * HORIZONTAL_BIAS_CLOSE ->
                EdgeDragDecision.CAPTURE
            deltaXPx >= effectiveSlop || abs(deltaYPx) > effectiveSlop * HORIZONTAL_BIAS_OPEN ->
                EdgeDragDecision.ABORT
            else -> EdgeDragDecision.PENDING
        }
    }

    fun computeOpenProgress(
        startProgress: Float,
        dragDeltaXPx: Float,
        drawerWidthPx: Float,
    ): Float {
        if (drawerWidthPx <= 0f) return startProgress.coerceIn(0f, 1f)
        return (startProgress + dragDeltaXPx / drawerWidthPx).coerceIn(0f, 1f)
    }

    fun computePanelTranslationX(
        openProgress: Float,
        drawerWidthPx: Float,
    ): Float {
        val clamped = openProgress.coerceIn(0f, 1f)
        return -(1f - clamped) * drawerWidthPx.coerceAtLeast(0f)
    }

    fun shouldSettleOpen(
        currentProgress: Float,
        velocityXPxPerSec: Float,
        flingThresholdPxPerSec: Float,
        wasOpenAtStart: Boolean,
    ): Boolean {
        if (velocityXPxPerSec >= flingThresholdPxPerSec) return true
        if (velocityXPxPerSec <= -flingThresholdPxPerSec) return false
        val threshold = if (wasOpenAtStart) CLOSE_KEEP_OPEN_THRESHOLD else OPEN_PROGRESS_THRESHOLD
        return currentProgress >= threshold
    }

    fun computeSettleDurationMs(
        currentProgress: Float,
        targetProgress: Float,
    ): Int {
        val remaining = abs(targetProgress - currentProgress).coerceIn(0f, 1f)
        return (240f * remaining).roundToInt().coerceIn(110, 240)
    }

    fun computeExclusionRect(
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        leftInsetPx: Float,
        edgeZonePx: Float,
        maxBandHeightPx: Float,
    ): Rect {
        val bandH = minOf(viewportHeightPx.coerceAtLeast(0f), maxBandHeightPx.coerceAtLeast(0f))
        val centerY = viewportHeightPx * 0.5f
        val top = (centerY - bandH * 0.5f).coerceAtLeast(0f)
        val bottom = (top + bandH).coerceAtMost(viewportHeightPx.coerceAtLeast(0f))
        val right = minOf(
            viewportWidthPx.coerceAtLeast(0f),
            leftInsetPx.coerceAtLeast(0f) + edgeZonePx.coerceAtLeast(0f),
        )
        return Rect(left = 0f, top = top, right = right, bottom = bottom)
    }
}

/**
 * Interactive left-edge reveal container for the book selection menu:
 * - Swiping right from the left edge gradually slides [drawerContent] into view 1:1 with the
 *   finger, dimming [content] beneath a progressive scrim.
 * - Excludes a 200dp vertically centered left-edge strip from Android's system back gesture while
 *   closed so edge swipes in the natural thumb zone work reliably under Gesture Navigation.
 * - Captures only rightward horizontal drags started inside the left-edge zone on
 *   [PointerEventPass.Initial], leaving vertical scrolling, edge taps, pinch-to-resize, and
 *   mid-screen paginated page-turn swipes untouched.
 * - Supports swiping left (on unconsumed horizontal drags) to gradually dismiss once open, as well
 *   as scrim tap on wide/landscape screens and System Back handling.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookPickerEdgeDrawer(
    isOpen: Boolean,
    edgeSwipeEnabled: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onProgressChanged: ((Float) -> Unit)? = null,
    drawerContent: @Composable (closeDrawer: () -> Unit) -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = LocalBsbPalette.current
    val instantCut = LocalInstantCutMotion.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    val openProgress = remember { Animatable(if (isOpen) 1f else 0f) }
    var isDragging by remember { mutableStateOf(false) }
    var settleNonce by remember { mutableIntStateOf(0) }

    val latestIsOpen by rememberUpdatedState(isOpen)
    val latestEdgeSwipeEnabled by rememberUpdatedState(edgeSwipeEnabled)
    val latestOnOpenChange by rememberUpdatedState(onOpenChange)
    val latestOnProgressChanged by rememberUpdatedState(onProgressChanged)
    val latestInstantCut by rememberUpdatedState(instantCut)

    LaunchedEffect(isOpen, isDragging, settleNonce) {
        if (!isOpen) {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
        if (isDragging) return@LaunchedEffect
        val target = if (isOpen) 1f else 0f
        if (abs(openProgress.value - target) > 0.001f) {
            if (latestInstantCut) {
                openProgress.snapTo(target)
            } else {
                val durationMs = BookPickerEdgeSwipeMath.computeSettleDurationMs(
                    currentProgress = openProgress.value,
                    targetProgress = target,
                )
                openProgress.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
                )
            }
        }
        latestOnProgressChanged?.invoke(openProgress.value)
    }

    val hasVisibleProgress by remember {
        derivedStateOf { isDragging || openProgress.value > 0.001f }
    }
    val isPanelVisible = isOpen || hasVisibleProgress

    BackHandler(enabled = isOpen) {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
        latestOnOpenChange(false)
    }

    val leftEdgeInsets = WindowInsets.displayCutout
        .union(WindowInsets.navigationBarsIgnoringVisibility)
        .only(WindowInsetsSides.Left)
        .asPaddingValues()
    val leftInsetPx = with(density) { leftEdgeInsets.calculateLeftPadding(layoutDirection).toPx() }
    val edgeZonePx = with(density) { BookPickerEdgeSwipeMath.EDGE_TRIGGER_ZONE_DP.dp.toPx() }
    val maxExclusionBandPx = with(density) { BookPickerEdgeSwipeMath.SYSTEM_GESTURE_EXCLUSION_MAX_HEIGHT_DP.dp.toPx() }

    val exclusionModifier = if (edgeSwipeEnabled && !isOpen) {
        Modifier.systemGestureExclusion { coords ->
            BookPickerEdgeSwipeMath.computeExclusionRect(
                viewportWidthPx = coords.size.width.toFloat(),
                viewportHeightPx = coords.size.height.toFloat(),
                leftInsetPx = leftInsetPx,
                edgeZonePx = edgeZonePx,
                maxBandHeightPx = maxExclusionBandPx,
            )
        }
    } else {
        Modifier
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag(BOOK_PICKER_DRAWER_ROOT_TAG)
            .then(exclusionModifier),
    ) {
        val availableWidthDp = maxWidth
        val drawerWidthDp = BookPickerEdgeSwipeMath.computeDrawerWidthDp(availableWidthDp.value).dp
        val drawerWidthPx = with(density) { drawerWidthDp.toPx() }.coerceAtLeast(1f)
        val isFullWidth = drawerWidthDp >= availableWidthDp - 1.dp

        val latestDrawerWidthPx by rememberUpdatedState(drawerWidthPx)
        val latestLeftInsetPx by rememberUpdatedState(leftInsetPx)

        // Outer full-bounds overlay container ensures left-edge drag works even mid-close animation
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val touchSlopPx = viewConfiguration.touchSlop
                    val flingThresholdPx = BookPickerEdgeSwipeMath.FLING_VELOCITY_THRESHOLD_DP_PER_SEC.dp.toPx()

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (!latestEdgeSwipeEnabled || latestIsOpen) return@awaitEachGesture
                        val triggerEdgePx = BookPickerEdgeSwipeMath.EDGE_TRIGGER_ZONE_DP.dp.toPx()
                        if (!BookPickerEdgeSwipeMath.isInLeftEdgeZone(
                                startXPx = down.position.x,
                                leftInsetPx = latestLeftInsetPx,
                                edgeZonePx = triggerEdgePx,
                            )
                        ) {
                            return@awaitEachGesture
                        }

                        val startPos = down.position
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)
                        var captured = false
                        var cancelledByMultiTouch = false
                        var dragStartProgress = openProgress.value
                        var currentDragProgress = dragStartProgress

                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.size > 1) {
                                    cancelledByMultiTouch = true
                                    if (captured) {
                                        event.changes.forEach { it.consume() }
                                    }
                                    break
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (captured) change.consume()
                                    break
                                }

                                val totalDelta = change.position - startPos
                                if (!captured) {
                                    when (
                                        BookPickerEdgeSwipeMath.evaluateOpenDragLock(
                                            deltaXPx = totalDelta.x,
                                            deltaYPx = totalDelta.y,
                                            touchSlopPx = touchSlopPx,
                                        )
                                    ) {
                                        EdgeDragDecision.CAPTURE -> {
                                            captured = true
                                            isDragging = true
                                            dragStartProgress = openProgress.value
                                            change.consume()
                                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                                            currentDragProgress = BookPickerEdgeSwipeMath.computeOpenProgress(
                                                startProgress = dragStartProgress,
                                                dragDeltaXPx = totalDelta.x,
                                                drawerWidthPx = latestDrawerWidthPx,
                                            )
                                            val snapped = currentDragProgress
                                            latestOnProgressChanged?.invoke(snapped)
                                            scope.launch { openProgress.snapTo(snapped) }
                                        }
                                        EdgeDragDecision.ABORT -> break
                                        EdgeDragDecision.PENDING -> Unit
                                    }
                                } else {
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    currentDragProgress = BookPickerEdgeSwipeMath.computeOpenProgress(
                                        startProgress = dragStartProgress,
                                        dragDeltaXPx = totalDelta.x,
                                        drawerWidthPx = latestDrawerWidthPx,
                                    )
                                    val snapped = currentDragProgress
                                    latestOnProgressChanged?.invoke(snapped)
                                    scope.launch { openProgress.snapTo(snapped) }
                                }
                            }
                        } finally {
                            if (captured) {
                                val vx = if (cancelledByMultiTouch) 0f else velocityTracker.calculateVelocity().x
                                val shouldOpen = !cancelledByMultiTouch && BookPickerEdgeSwipeMath.shouldSettleOpen(
                                    currentProgress = currentDragProgress,
                                    velocityXPxPerSec = vx,
                                    flingThresholdPxPerSec = flingThresholdPx,
                                    wasOpenAtStart = false,
                                )
                                isDragging = false
                                latestOnOpenChange(shouldOpen)
                                settleNonce++
                            }
                        }
                    }
                },
        ) {
            content()

            // Progressive scrim + sliding book selection menu overlay
            if (isPanelVisible) {
            val maxScrimAlpha = if (palette.isDark) 0.52f else 0.36f

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        val touchSlopPx = viewConfiguration.touchSlop
                        val flingThresholdPx = BookPickerEdgeSwipeMath.FLING_VELOCITY_THRESHOLD_DP_PER_SEC.dp.toPx()

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                            if (!latestIsOpen) return@awaitEachGesture

                            val startPos = down.position
                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)
                            var captured = false
                            var cancelledByMultiTouch = false
                            var dragStartProgress = openProgress.value
                            var currentDragProgress = dragStartProgress

                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    if (event.changes.size > 1) {
                                        cancelledByMultiTouch = true
                                        if (captured) event.changes.forEach { it.consume() }
                                        break
                                    }
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (captured) change.consume()
                                        break
                                    }
                                    if (!captured && change.isConsumed) {
                                        // Child (e.g. HorizontalPager or horizontalScroll) owns this gesture
                                        break
                                    }

                                    val totalDelta = change.position - startPos
                                    if (!captured) {
                                        when (
                                            BookPickerEdgeSwipeMath.evaluateCloseDragLock(
                                                deltaXPx = totalDelta.x,
                                                deltaYPx = totalDelta.y,
                                                touchSlopPx = touchSlopPx,
                                            )
                                        ) {
                                            EdgeDragDecision.CAPTURE -> {
                                                captured = true
                                                isDragging = true
                                                dragStartProgress = openProgress.value
                                                keyboardController?.hide()
                                                focusManager.clearFocus(force = true)
                                                change.consume()
                                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                currentDragProgress = BookPickerEdgeSwipeMath.computeOpenProgress(
                                                    startProgress = dragStartProgress,
                                                    dragDeltaXPx = totalDelta.x,
                                                    drawerWidthPx = latestDrawerWidthPx,
                                                )
                                                val snapped = currentDragProgress
                                                latestOnProgressChanged?.invoke(snapped)
                                                scope.launch { openProgress.snapTo(snapped) }
                                            }
                                            EdgeDragDecision.ABORT -> break
                                            EdgeDragDecision.PENDING -> Unit
                                        }
                                    } else {
                                        change.consume()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        currentDragProgress = BookPickerEdgeSwipeMath.computeOpenProgress(
                                            startProgress = dragStartProgress,
                                            dragDeltaXPx = totalDelta.x,
                                            drawerWidthPx = latestDrawerWidthPx,
                                        )
                                        val snapped = currentDragProgress
                                        latestOnProgressChanged?.invoke(snapped)
                                        scope.launch { openProgress.snapTo(snapped) }
                                    }
                                }
                            } finally {
                                if (captured) {
                                    val vx = if (cancelledByMultiTouch) 0f else velocityTracker.calculateVelocity().x
                                    val shouldStayOpen = cancelledByMultiTouch || BookPickerEdgeSwipeMath.shouldSettleOpen(
                                        currentProgress = currentDragProgress,
                                        velocityXPxPerSec = vx,
                                        flingThresholdPxPerSec = flingThresholdPx,
                                        wasOpenAtStart = true,
                                    )
                                    isDragging = false
                                    latestOnOpenChange(shouldStayOpen)
                                    settleNonce++
                                }
                            }
                        }
                    },
            ) {
                // Scrim dimming the reader proportionally to openProgress
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val alpha = maxScrimAlpha * openProgress.value.coerceIn(0f, 1f)
                            if (alpha > 0.001f) {
                                drawRect(Color.Black.copy(alpha = alpha))
                            }
                        }
                        .then(
                            if (isOpen) {
                                Modifier
                                    .testTag(BOOK_PICKER_DRAWER_SCRIM_TAG)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { latestOnOpenChange(false) },
                                    )
                            } else {
                                Modifier
                            }
                        ),
                )

                // Soft right-edge drop shadow tracking the drawer's leading edge (omitted in E-Ink mode)
                if (!instantCut) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(12.dp)
                            .fillMaxHeight()
                            .graphicsLayer {
                                val p = openProgress.value.coerceIn(0f, 1f)
                                translationX = drawerWidthPx * p
                                alpha = if (p <= 0.001f || (isFullWidth && p >= 0.999f)) 0f else p
                            }
                            .background(
                                Brush.horizontalGradient(
                                    0f to Color.Black.copy(alpha = if (palette.isDark) 0.34f else 0.14f),
                                    1f to Color.Transparent,
                                )
                            ),
                    )
                }

                // Sliding book selection panel
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(drawerWidthDp)
                        .fillMaxHeight()
                        .testTag(BOOK_PICKER_DRAWER_PANEL_TAG)
                        .graphicsLayer {
                            translationX = BookPickerEdgeSwipeMath.computePanelTranslationX(
                                openProgress = openProgress.value,
                                drawerWidthPx = drawerWidthPx,
                            )
                        }
                        .background(palette.paper),
                ) {
                    drawerContent {
                        keyboardController?.hide()
                        focusManager.clearFocus(force = true)
                        latestOnOpenChange(false)
                    }

                    // Crisp 1dp editorial hairline along the panel's right edge while peeking or in side-drawer mode
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(1.dp)
                            .fillMaxHeight()
                            .graphicsLayer {
                                val p = openProgress.value.coerceIn(0f, 1f)
                                alpha = if (!isFullWidth || p in 0.001f..0.999f) 1f else 0f
                            }
                            .background(palette.hairline),
                    )
                }
            }
        }
        }
    }
}
