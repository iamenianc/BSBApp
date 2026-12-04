package com.bsbapp.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlinx.coroutines.launch

internal data class EditorialSheetDetents(
    val peekHeightDp: Float,
    val fullHeightDp: Float,
    val dismissThresholdDp: Float,
)

internal fun computeEditorialSheetDetents(
    availableHeightDp: Float,
    defaultPeekFraction: Float = 0.50f,
    expandedFraction: Float = 0.86f,
): EditorialSheetDetents {
    val maxAllowedDp = (availableHeightDp - 32f).coerceAtLeast(180f)
    val peekHeightDp = (availableHeightDp * defaultPeekFraction).coerceIn(160f, maxAllowedDp)
    val fullHeightDp = (availableHeightDp * expandedFraction).coerceIn(peekHeightDp, maxAllowedDp)
    val dismissThresholdDp = peekHeightDp * 0.62f
    return EditorialSheetDetents(
        peekHeightDp = peekHeightDp,
        fullHeightDp = fullHeightDp,
        dismissThresholdDp = dismissThresholdDp,
    )
}

/**
 * Interactive multi-detent resizable editorial sheet (Item #11):
 * - Smooth finger-tracking vertical drag on a 48dp handle/header zone across
 *   Default Half-Screen (50%) <-> Expanded (~86%) <-> Dismiss (0%), with fling velocity snapping.
 * - Includes a 1-tap 48dp Expand/Collapse chevron button and 48dp Close button.
 * - Respects LocalInstantCutMotion for E-Ink displays.
 */
@Composable
fun ResizableEditorialSheet(
    availableHeightDp: Dp,
    defaultPeekFraction: Float = 0.50f,
    expandedFraction: Float = 0.86f,
    onDismiss: () -> Unit,
    headerTitle: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    bodyContent: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalBsbPalette.current
    val instantCut = LocalInstantCutMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val detents = computeEditorialSheetDetents(
        availableHeightDp = availableHeightDp.value,
        defaultPeekFraction = defaultPeekFraction,
        expandedFraction = expandedFraction,
    )
    val peekHeightDp = detents.peekHeightDp
    val fullHeightDp = detents.fullHeightDp
    val dismissThresholdDp = detents.dismissThresholdDp

    val sheetHeightDp = remember(availableHeightDp, defaultPeekFraction) { Animatable(peekHeightDp) }
    val isExpanded = sheetHeightDp.value >= (peekHeightDp + fullHeightDp) * 0.5f

    fun snapToHeight(targetDp: Float) {
        scope.launch {
            if (instantCut) sheetHeightDp.snapTo(targetDp)
            else sheetHeightDp.animateTo(targetDp, tween(200))
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(sheetHeightDp.value.dp)
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .background(palette.surface)
            .navigationBarsPadding(),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        // Interactive 48dp+ drag handle + header zone
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(peekHeightDp, fullHeightDp, instantCut, onDismiss) {
                    val velocityTracker = VelocityTracker()
                    val flingPxPerSec = 550.dp.toPx()
                    var cumulativeDragY = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            velocityTracker.resetTracking()
                            cumulativeDragY = 0f
                        },
                        onVerticalDrag = { change, dragAmountPx ->
                            change.consume()
                            cumulativeDragY += dragAmountPx
                            velocityTracker.addPosition(change.uptimeMillis, Offset(0f, cumulativeDragY))
                            val deltaDp = -dragAmountPx / density.density
                            val next = (sheetHeightDp.value + deltaDp).coerceIn(110f, fullHeightDp)
                            scope.launch { sheetHeightDp.snapTo(next) }
                        },
                        onDragEnd = {
                            val vy = velocityTracker.calculateVelocity().y
                            val cur = sheetHeightDp.value
                            when {
                                vy > flingPxPerSec -> {
                                    if (cur > peekHeightDp + 36f) snapToHeight(peekHeightDp) else onDismiss()
                                }
                                vy < -flingPxPerSec -> snapToHeight(fullHeightDp)
                                cur < dismissThresholdDp -> onDismiss()
                                cur >= (peekHeightDp + fullHeightDp) * 0.5f -> snapToHeight(fullHeightDp)
                                else -> snapToHeight(peekHeightDp)
                            }
                        },
                        onDragCancel = {
                            val target = if (sheetHeightDp.value >= (peekHeightDp + fullHeightDp) * 0.5f) fullHeightDp else peekHeightDp
                            snapToHeight(target)
                        },
                    )
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.inkMuted.copy(alpha = 0.55f))
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = headerTitle,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable {
                                snapToHeight(if (isExpanded) peekHeightDp else fullHeightDp)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isExpanded) EditorialIcons.ChevronDown else EditorialIcons.ChevronUp,
                            contentDescription = if (isExpanded) "Collapse sheet" else "Expand sheet",
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = EditorialIcons.Close,
                            contentDescription = "Close sheet",
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            content = bodyContent,
        )
    }
}

/**
 * Shared adaptive container for reader editorial sheets (Display & References):
 * renders [ResizableEditorialSheet] in portrait, full-height 340dp drawer in side-sheet mode,
 * or full-deck container in foldable Flex Mode.
 */
@Composable
internal fun AdaptiveEditorialSheet(
    isSideSheet: Boolean,
    isFlexBottomDeck: Boolean,
    maxPortraitHeightDp: Dp,
    closeContentDescription: String,
    onDismiss: () -> Unit,
    headerTitle: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    sideSheetWidthDp: Dp = 340.dp,
    defaultPeekFraction: Float = 0.50f,
    expandedFraction: Float = 0.86f,
    bodyContent: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalBsbPalette.current
    if (!isSideSheet && !isFlexBottomDeck) {
        ResizableEditorialSheet(
            availableHeightDp = maxPortraitHeightDp,
            defaultPeekFraction = defaultPeekFraction,
            expandedFraction = expandedFraction,
            onDismiss = onDismiss,
            headerTitle = headerTitle,
            modifier = modifier,
            bodyContent = bodyContent,
        )
    } else {
        val containerMod = if (isFlexBottomDeck) {
            modifier.fillMaxSize().background(palette.surface).navigationBarsPadding()
        } else {
            modifier
                .width(sideSheetWidthDp)
                .fillMaxHeight()
                .background(palette.surface)
                .displayCutoutPadding()
                .statusBarsPadding()
                .navigationBarsPadding()
        }
        Row(modifier = containerMod) {
            if (isSideSheet && !isFlexBottomDeck) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(palette.hairline))
            }
            Column(modifier = Modifier.weight(1f)) {
                if (isFlexBottomDeck) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        content = headerTitle,
                    )
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = EditorialIcons.Close,
                            contentDescription = closeContentDescription,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    content = bodyContent,
                )
            }
        }
    }
}

@Composable
internal fun LiveSectionHeader(title: String, fontFamily: FontFamily) {
    val palette = LocalBsbPalette.current
    BasicText(
        text = title,
        style = TextStyle(
            fontFamily = fontFamily,
            fontSize = 10.5.sp,
            letterSpacing = 0.14.em,
            fontWeight = FontWeight.Medium,
            color = palette.inkMuted,
        ),
    )
}
