package com.bsbapp.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReaderBounds
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin pinch-to-resize typography math:
 * - Pads the finger-span ratio with [DEFAULT_SPAN_PADDING_DP] so closely-spaced fingers stay
 *   smooth and controllable instead of jumping wildly.
 * - Quantizes to [ReaderBounds.FONT_SIZE_STEP_SP] (0.5 sp) within
 *   [ReaderBounds.MIN_FONT_SIZE_SP]..[ReaderBounds.MAX_FONT_SIZE_SP].
 */
internal object PinchFontResizeMath {
    const val DEFAULT_SPAN_PADDING_DP = 40f
    const val PINCH_SLOP_DP = 12f

    fun computeRawFontSizeSp(
        anchorFontSizeSp: Float,
        anchorSpanPx: Float,
        currentSpanPx: Float,
        spanPaddingPx: Float,
    ): Float {
        val safePad = spanPaddingPx.coerceAtLeast(1f)
        val safeAnchor = anchorSpanPx.coerceAtLeast(0f)
        val safeCurrent = currentSpanPx.coerceAtLeast(0f)
        val ratio = (safeCurrent + safePad) / (safeAnchor + safePad)
        return anchorFontSizeSp * ratio
    }

    fun quantizeFontSizeSp(
        rawSp: Float,
        minSp: Float = ReaderBounds.MIN_FONT_SIZE_SP,
        maxSp: Float = ReaderBounds.MAX_FONT_SIZE_SP,
        stepSp: Float = ReaderBounds.FONT_SIZE_STEP_SP,
    ): Float {
        val clamped = rawSp.coerceIn(minSp, maxSp)
        if (stepSp <= 0f) return clamped
        return ((clamped / stepSp).roundToInt() * stepSp).coerceIn(minSp, maxSp)
    }

    fun computeQuantizedFontSizeSp(
        anchorFontSizeSp: Float,
        anchorSpanPx: Float,
        currentSpanPx: Float,
        spanPaddingPx: Float,
        minSp: Float = ReaderBounds.MIN_FONT_SIZE_SP,
        maxSp: Float = ReaderBounds.MAX_FONT_SIZE_SP,
        stepSp: Float = ReaderBounds.FONT_SIZE_STEP_SP,
    ): Float = quantizeFontSizeSp(
        rawSp = computeRawFontSizeSp(anchorFontSizeSp, anchorSpanPx, currentSpanPx, spanPaddingPx),
        minSp = minSp,
        maxSp = maxSp,
        stepSp = stepSp,
    )

    fun formatFontSizeSp(sizeSp: Float): String {
        return if (abs(sizeSp - sizeSp.roundToInt()) < 0.05f) {
            "${sizeSp.roundToInt()} sp"
        } else {
            String.format(Locale.US, "%.1f sp", sizeSp)
        }
    }

    /**
     * Computes effective span (diameter) across 2+ active touch points.
     * For 2 points, this equals the exact Euclidean distance between them.
     */
    fun computeSpanPx(positions: List<Offset>): Float {
        if (positions.size < 2) return 0f
        if (positions.size == 2) {
            return (positions[0] - positions[1]).getDistance()
        }
        var sumX = 0f
        var sumY = 0f
        for (p in positions) {
            sumX += p.x
            sumY += p.y
        }
        val centroid = Offset(sumX / positions.size, sumY / positions.size)
        var distSum = 0f
        for (p in positions) {
            distSum += (p - centroid).getDistance()
        }
        return (distSum / positions.size) * 2f
    }
}

private fun computePointerSpanPx(pressed: List<PointerInputChange>): Float {
    if (pressed.size < 2) return 0f
    if (pressed.size == 2) {
        return (pressed[0].position - pressed[1].position).getDistance()
    }
    return PinchFontResizeMath.computeSpanPx(pressed.map { it.position })
}

/**
 * Intercepts two-finger pinch gestures on [PointerEventPass.Initial] without interfering with
 * single-finger taps, text selection long-presses, vertical scroll, or horizontal page swipes.
 *
 * Key properties:
 * - Never consumes events while only 1 finger is pressed.
 * - Once 2+ fingers touch down, consumes all events until ALL fingers lift so lifting fingers
 *   staggered never triggers an unintended scroll, fling, page turn, or tap.
 * - Re-anchors seamlessly when finger count changes (e.g., lifting and re-touching a second finger
 *   or hitting min/max bounds so reversing pinch direction responds immediately with zero dead air).
 * - Uses `pointerInput(Unit)` + `rememberUpdatedState` so live font-size reflows (including crossing
 *   the 24sp Large-Print / two-page-spread threshold) never cancel the in-flight gesture.
 */
internal fun Modifier.pinchToResizeFont(
    enabled: Boolean,
    currentFontSizeSp: Float,
    onPinchStart: () -> Unit,
    onPinchFontSizeChange: (Float) -> Unit,
    onPinchEnd: (Float) -> Unit,
): Modifier = composed {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestFontSizeSp by rememberUpdatedState(currentFontSizeSp)
    val latestOnPinchStart by rememberUpdatedState(onPinchStart)
    val latestOnPinchFontSizeChange by rememberUpdatedState(onPinchFontSizeChange)
    val latestOnPinchEnd by rememberUpdatedState(onPinchEnd)

    pointerInput(Unit) {
        val pinchSlopPx = PinchFontResizeMath.PINCH_SLOP_DP.dp.toPx()
        val spanPaddingPx = PinchFontResizeMath.DEFAULT_SPAN_PADDING_DP.dp.toPx()

        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!latestEnabled) return@awaitEachGesture

            var event = currentEvent
            var multiTouchEntered = false
            var pinchActivated = false
            var initialTouchSpanPx = 0f
            var anchorSpanPx = 0f
            var anchorFontSizeSp = latestFontSizeSp
            var lastPreviewSp = latestFontSizeSp
            var activePointerIds: Set<PointerId> = emptySet()

            try {
                while (true) {
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) {
                        if (multiTouchEntered) {
                            event.changes.forEach { it.consume() }
                        }
                        break
                    }

                    if (!multiTouchEntered) {
                        if (pressed.size >= 2) {
                            if (!latestEnabled) break
                            multiTouchEntered = true
                            event.changes.forEach { it.consume() }
                            val span = computePointerSpanPx(pressed)
                            initialTouchSpanPx = span
                            anchorSpanPx = span
                            anchorFontSizeSp = latestFontSizeSp
                            lastPreviewSp = latestFontSizeSp
                            activePointerIds = pressed.mapTo(HashSet()) { it.id }
                        }
                    } else {
                        event.changes.forEach { it.consume() }
                        if (pressed.size >= 2) {
                            val currentIds = pressed.mapTo(HashSet()) { it.id }
                            val currentSpan = computePointerSpanPx(pressed)
                            if (!pinchActivated) {
                                if (currentIds != activePointerIds) {
                                    activePointerIds = currentIds
                                    initialTouchSpanPx = currentSpan
                                } else if (abs(currentSpan - initialTouchSpanPx) >= pinchSlopPx) {
                                    pinchActivated = true
                                    anchorSpanPx = currentSpan
                                    anchorFontSizeSp = latestFontSizeSp
                                    lastPreviewSp = latestFontSizeSp
                                    latestOnPinchStart()
                                }
                            } else {
                                if (currentIds != activePointerIds) {
                                    activePointerIds = currentIds
                                    anchorSpanPx = currentSpan
                                    anchorFontSizeSp = lastPreviewSp
                                } else {
                                    val rawSp = PinchFontResizeMath.computeRawFontSizeSp(
                                        anchorFontSizeSp = anchorFontSizeSp,
                                        anchorSpanPx = anchorSpanPx,
                                        currentSpanPx = currentSpan,
                                        spanPaddingPx = spanPaddingPx,
                                    )
                                    val quantized = PinchFontResizeMath.quantizeFontSizeSp(rawSp)
                                    if (rawSp <= ReaderBounds.MIN_FONT_SIZE_SP || rawSp >= ReaderBounds.MAX_FONT_SIZE_SP) {
                                        anchorFontSizeSp = quantized
                                        anchorSpanPx = currentSpan
                                    }
                                    if (abs(quantized - lastPreviewSp) >= 0.01f) {
                                        lastPreviewSp = quantized
                                        latestOnPinchFontSizeChange(quantized)
                                    }
                                }
                            }
                        } else {
                            // Keep consuming single remaining finger until all pointers lift;
                            // reset IDs so touching a second finger again re-anchors cleanly.
                            activePointerIds = emptySet()
                        }
                    }

                    event = awaitPointerEvent(PointerEventPass.Initial)
                }
            } finally {
                if (pinchActivated) {
                    latestOnPinchEnd(lastPreviewSp)
                }
            }
        }
    }
}

/**
 * Quiet flat editorial HUD pill displaying the live type size during a pinch-to-resize gesture.
 * Honors [LocalInstantCutMotion] (zero fade in E-Ink / Reduced Motion modes) and uses lining
 * numerals so digits stay optically stable while resizing.
 */
@Composable
internal fun PinchFontSizeHud(
    visible: Boolean,
    fontSizeSp: Float,
    effectiveSp: Float,
    fontChoice: FontChoice,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val instantCut = LocalInstantCutMotion.current
    val fontFamily = BsbFonts.forChoice(fontChoice)

    AnimatedVisibility(
        visible = visible,
        enter = if (instantCut) EnterTransition.None else fadeIn(tween(120)),
        exit = if (instantCut) ExitTransition.None else fadeOut(tween(180)),
        modifier = modifier,
    ) {
        val limitTag = when {
            fontSizeSp <= ReaderBounds.MIN_FONT_SIZE_SP + 0.01f -> "Min"
            fontSizeSp >= ReaderBounds.MAX_FONT_SIZE_SP - 0.01f -> "Max"
            else -> null
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(palette.surface)
                .border(1.dp, palette.inkMuted.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText(
                text = "Aa",
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accent,
                ),
            )
            BasicText(
                text = PinchFontResizeMath.formatFontSizeSp(fontSizeSp),
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.ink,
                    fontFeatureSettings = BsbFonts.liningNumeralFeatureSettings(fontChoice),
                ),
            )
            if (effectiveSp >= 24f) {
                BasicText(
                    text = "· Large-Print",
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 11.5.sp,
                        fontStyle = FontStyle.Italic,
                        color = palette.accent,
                    ),
                )
            }
            if (limitTag != null) {
                BasicText(
                    text = "· $limitTag",
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 11.5.sp,
                        color = palette.inkMuted,
                    ),
                )
            }
        }
    }
}
