package com.bsbapp.ui.reader

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.ui.theme.LocalBsbPalette
import kotlin.math.roundToInt

/**
 * Draws a light dotted underline beneath every wrapped line of the single-tapped verse.
 */
internal fun DrawScope.drawTappedVerseDottedUnderline(
    geometry: BlockTextGeometry?,
    ranges: List<IntRange>,
    color: Color,
) {
    if (geometry == null || ranges.isEmpty()) return
    val strokeW = 1.25.dp.toPx()
    val dotEffect = PathEffect.dashPathEffect(
        intervals = floatArrayOf(0.5.dp.toPx(), 3.5.dp.toPx()),
        phase = 0f,
    )
    val baselineOffsetPx = 3.dp.toPx()
    val bottomPaddingPx = 1.dp.toPx()
    for (range in ranges) {
        for (seg in geometry.underlineLineSegments(range)) {
            val y = (seg.baselineY + baselineOffsetPx).coerceAtMost(seg.lineBottomY - bottomPaddingPx)
            drawLine(
                color = color,
                start = Offset(seg.startX, y),
                end = Offset(seg.endX, y),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
                pathEffect = dotEffect,
            )
        }
    }
}

/**
 * Draws crisp on-canvas vertical editorial hairpin terminals at the exact start & end edges
 * of the active selection (connecting cleanly to the angled canvas teardrop handles below).
 */
internal fun DrawScope.drawSelectionHairpinTerminals(
    geometry: BlockTextGeometry?,
    selRange: IntRange?,
    showStartHandle: Boolean,
    showEndHandle: Boolean,
    accentColor: Color,
) {
    if (geometry == null || selRange == null || selRange.isEmpty()) return
    val strokeW = 2.dp.toPx()
    if (showStartHandle) {
        geometry.charStartHandle(selRange.first)?.let { (x, top, bot) ->
            drawLine(
                color = accentColor,
                start = Offset(x, top),
                end = Offset(x, bot),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
    }
    if (showEndHandle) {
        geometry.charEndHandle(selRange.last)?.let { (x, top, bot) ->
            drawLine(
                color = accentColor,
                start = Offset(x, top),
                end = Offset(x, bot),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * Full-canvas selection handle overlay rendered ABOVE the scroll/paginated content.
 *
 * Rendering handles in a dedicated canvas-level overlay eliminates:
 * - Parent paragraph Box clipping on the last line / poetic single-line blocks
 * - Premature drag cancellation when dragging across block boundaries or LazyColumn recycling
 * - Overlap between start & end handles on short words (start leans left, end leans right)
 * - Vertical line-jumping (tracks exact initial grab offset relative to line center)
 */
@Composable
internal fun CanvasSelectionHandlesOverlay(
    activeSelection: ActiveWordSelection?,
    layoutRegistry: ReaderBlockLayoutRegistry,
    onHandleDragStart: (isStartHandle: Boolean) -> Unit,
    onHandleDragTarget: (BlockEntity, Int) -> Unit,
    onHandleDragEnd: () -> Unit,
    onDragPointerRootYChanged: ((Float?) -> Unit)? = null,
    onSelectionAnchorBoundsChanged: ((SelectionAnchorBounds?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (activeSelection == null) {
        DisposableEffect(Unit) {
            onSelectionAnchorBoundsChanged?.invoke(null)
            onDispose { }
        }
        return
    }

    var overlayCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val snapshot = layoutRegistry.resolveSelectionHandles(activeSelection)

    SideEffect {
        onSelectionAnchorBoundsChanged?.invoke(snapshot.anchorBounds)
    }

    var lastHapticKey by remember { mutableIntStateOf(Int.MIN_VALUE) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayCoords = it }
    ) {
        val oc = overlayCoords
        if (oc != null && oc.isAttached) {
            val overlayOriginRoot = oc.positionInRoot()

            AngledCanvasSelectionHandle(
                isStart = true,
                anchor = snapshot.start,
                overlayOriginRoot = overlayOriginRoot,
                layoutRegistry = layoutRegistry,
                lastHapticKey = { lastHapticKey },
                onHapticKeyChanged = { lastHapticKey = it },
                onDragStart = { onHandleDragStart(true) },
                onDragTarget = onHandleDragTarget,
                onDragEnd = onHandleDragEnd,
                onDragPointerRootYChanged = onDragPointerRootYChanged,
            )

            AngledCanvasSelectionHandle(
                isStart = false,
                anchor = snapshot.end,
                overlayOriginRoot = overlayOriginRoot,
                layoutRegistry = layoutRegistry,
                lastHapticKey = { lastHapticKey },
                onHapticKeyChanged = { lastHapticKey = it },
                onDragStart = { onHandleDragStart(false) },
                onDragTarget = onHandleDragTarget,
                onDragEnd = onHandleDragEnd,
                onDragPointerRootYChanged = onDragPointerRootYChanged,
            )
        }
    }
}

@Composable
private fun AngledCanvasSelectionHandle(
    isStart: Boolean,
    anchor: SelectionHandleAnchor?,
    overlayOriginRoot: Offset,
    layoutRegistry: ReaderBlockLayoutRegistry,
    lastHapticKey: () -> Int,
    onHapticKeyChanged: (Int) -> Unit,
    onDragStart: () -> Unit,
    onDragTarget: (BlockEntity, Int) -> Unit,
    onDragEnd: () -> Unit,
    onDragPointerRootYChanged: ((Float?) -> Unit)?,
) {
    val palette = LocalBsbPalette.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current

    val hitSizeDp = 48.dp
    val hitSizePx = with(density) { hitSizeDp.toPx() }
    val tipRadiusPx = with(density) { 8.5.dp.toPx() }
    // Shift start hitbox left and end hitbox right so even 1-letter words have non-overlapping 48dp touch targets
    val horizShiftPx = with(density) { (if (isStart) -14.dp else 14.dp).toPx() }
    val vertOverlapPx = with(density) { 4.dp.toPx() }

    var isDragging by remember { mutableStateOf(false) }
    var lastKnownAnchor by remember { mutableStateOf<SelectionHandleAnchor?>(null) }
    if (anchor != null) {
        lastKnownAnchor = anchor
    }

    val effectiveAnchor = anchor ?: if (isDragging) lastKnownAnchor else null
    if (effectiveAnchor == null) return

    val latestAnchor by rememberUpdatedState(effectiveAnchor)
    val latestRegistry by rememberUpdatedState(layoutRegistry)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragTarget by rememberUpdatedState(onDragTarget)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnPointerRootY by rememberUpdatedState(onDragPointerRootYChanged)

    val localTipX = effectiveAnchor.rootEdgeX - overlayOriginRoot.x
    val localTipY = effectiveAnchor.rootLineBottomY - overlayOriginRoot.y

    val boxLeftPx = localTipX - hitSizePx * 0.5f + horizShiftPx
    val boxTopPx = localTipY - vertOverlapPx

    var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val visible = anchor != null

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = boxLeftPx.roundToInt(),
                    y = boxTopPx.roundToInt(),
                )
            }
            .size(hitSizeDp)
            .onGloballyPositioned { handleCoords = it }
            .drawBehind {
                if (!visible) return@drawBehind
                // Tip sits precisely at the character edge (hx, hBot) in local Box coordinates
                val tipX = size.width * 0.5f - horizShiftPx
                val tipY = vertOverlapPx
                val r = tipRadiusPx
                // Asymmetric angled teardrop: start leans left, end leans right
                val bulbCx = if (isStart) tipX - r * 0.85f else tipX + r * 0.85f
                val bulbCy = tipY + r * 1.15f

                val path = Path().apply {
                    moveTo(tipX, tipY)
                    if (isStart) {
                        lineTo(bulbCx + r * 0.92f, bulbCy - r * 0.15f)
                        lineTo(bulbCx - r * 0.25f, bulbCy - r * 0.92f)
                    } else {
                        lineTo(bulbCx + r * 0.25f, bulbCy - r * 0.92f)
                        lineTo(bulbCx - r * 0.92f, bulbCy - r * 0.15f)
                    }
                    close()
                }
                drawPath(path, color = palette.accent)
                drawCircle(color = palette.accent, radius = r, center = Offset(bulbCx, bulbCy))
            }
            .pointerInput(isStart) {
                var grabOffset = Offset.Zero
                detectDragGestures(
                    onDragStart = { downLocal ->
                        isDragging = true
                        val hc = handleCoords
                        val anc = latestAnchor
                        grabOffset = if (hc != null && hc.isAttached) {
                            val downRoot = hc.localToRoot(downLocal)
                            Offset(
                                x = downRoot.x - anc.rootEdgeX,
                                y = downRoot.y - anc.rootLineCenterY,
                            )
                        } else {
                            Offset.Zero
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnDragStart()
                    },
                    onDragEnd = {
                        isDragging = false
                        latestOnPointerRootY?.invoke(null)
                        latestOnDragEnd()
                    },
                    onDragCancel = {
                        isDragging = false
                        latestOnPointerRootY?.invoke(null)
                        latestOnDragEnd()
                    },
                ) { change, _ ->
                    change.consume()
                    val hc = handleCoords
                    if (hc != null && hc.isAttached) {
                        val fingerRoot = hc.localToRoot(change.position)
                        val hitPos = fingerRoot - grabOffset
                        latestOnPointerRootY?.invoke(hitPos.y)
                        latestRegistry.hitTest(hitPos)?.let { (hitBlk, hitRaw) ->
                            val key = hitBlk.id * 100_003 + hitRaw
                            if (key != lastHapticKey()) {
                                onHapticKeyChanged(key)
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            latestOnDragTarget(hitBlk, hitRaw)
                        }
                    }
                }
            }
    )
}
