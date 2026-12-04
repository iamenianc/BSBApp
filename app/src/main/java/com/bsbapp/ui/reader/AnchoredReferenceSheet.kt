package com.bsbapp.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.repository.CrossRefPreview
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlin.math.roundToInt

internal data class FloatingBoxPlacement(
    val xPx: Float,
    val yPx: Float,
)

internal fun clampFloatingBoxOffset(
    xPx: Float,
    yPx: Float,
    minX: Float,
    maxX: Float,
    minY: Float,
    maxY: Float,
): FloatingBoxPlacement = FloatingBoxPlacement(
    xPx = xPx.coerceIn(minX, maxX.coerceAtLeast(minX)),
    yPx = yPx.coerceIn(minY, maxY.coerceAtLeast(minY)),
)

/**
 * Intelligently places the floating Notes & References pop-out box within safe viewport bounds:
 * - Vertically: prefers directly below the tapped verse/indicator with [clearancePx] breathing room;
 *   if it doesn't fit below, places above the anchor; if neither side fits completely, chooses the
 *   side with more available space and clamps cleanly inside `[safeTopPx, safeBottomPx]`.
 * - Horizontally: centers around the anchor (or viewport center when no anchor is known) and clamps
 *   within `[safeLeftPx, safeRightPx - boxWidthPx]`.
 */
internal fun computeFloatingReferencePlacement(
    boxWidthPx: Float,
    boxHeightPx: Float,
    safeLeftPx: Float,
    safeTopPx: Float,
    safeRightPx: Float,
    safeBottomPx: Float,
    anchorXPx: Float?,
    anchorYPx: Float?,
    clearancePx: Float,
): FloatingBoxPlacement {
    val minX = safeLeftPx
    val maxX = (safeRightPx - boxWidthPx).coerceAtLeast(minX)
    val minY = safeTopPx
    val maxY = (safeBottomPx - boxHeightPx).coerceAtLeast(minY)

    val xPx = if (maxX - minX <= 1f) {
        minX
    } else if (anchorXPx != null) {
        (anchorXPx - boxWidthPx * 0.5f).coerceIn(minX, maxX)
    } else {
        (minX + maxX) * 0.5f
    }

    val yPx = if (anchorYPx == null) {
        (minY + (maxY - minY) * 0.65f).coerceIn(minY, maxY)
    } else {
        val belowY = anchorYPx + clearancePx
        val aboveBottomY = anchorYPx - clearancePx
        val spaceBelow = safeBottomPx - belowY
        val spaceAbove = aboveBottomY - safeTopPx
        when {
            spaceBelow >= boxHeightPx -> belowY.coerceIn(minY, maxY)
            spaceAbove >= boxHeightPx -> (aboveBottomY - boxHeightPx).coerceIn(minY, maxY)
            spaceBelow >= spaceAbove -> maxY
            else -> minY
        }
    }

    return FloatingBoxPlacement(xPx = xPx, yPx = yPx)
}

private class FloatingBoxDragBounds {
    var minX: Float = 0f
    var maxX: Float = 0f
    var minY: Float = 0f
    var maxY: Float = 0f
    var lastPlacedX: Float = 0f
    var lastPlacedY: Float = 0f
}

/**
 * Adaptive Notes & References pop-out box:
 * - In standard portrait, landscape, and tablet layouts, renders as a moveable floating box that
 *   wraps short notes/references tightly (shrinking height to match content) and places itself
 *   intelligently near the tapped verse without covering it.
 * - In foldable Tabletop Flex Mode (`isFlexBottomDeck = true`), docks cleanly in the bottom deck.
 */
@Composable
fun AnchoredReferenceSheet(
    sheet: ReferenceSheetState,
    fontChoice: FontChoice,
    isSideSheet: Boolean,
    isFlexBottomDeck: Boolean,
    maxPortraitHeightDp: Dp,
    availableWidthDp: Dp = 380.dp,
    safeTopInsetDp: Dp = 0.dp,
    safeBottomInsetDp: Dp = 0.dp,
    anchorLocalPos: Offset? = null,
    sideSheetWidthDp: Dp = 340.dp,
    onJumpToTarget: (bookId: Int, chapter: Int, verse: Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val instantCut = LocalInstantCutMotion.current
    val density = LocalDensity.current
    var expandedXrefIds by remember(sheet.title) { mutableStateOf(emptySet<Int>()) }

    if (isFlexBottomDeck) {
        AdaptiveEditorialSheet(
            isSideSheet = false,
            isFlexBottomDeck = true,
            maxPortraitHeightDp = maxPortraitHeightDp,
            sideSheetWidthDp = sideSheetWidthDp,
            closeContentDescription = "Close references",
            onDismiss = onDismiss,
            headerTitle = {
                BasicText(
                    text = "Notes & References · ${sheet.title}",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.ink),
                )
            },
            modifier = modifier,
        ) {
            ReferenceSheetBody(
                sheet = sheet,
                fontFamily = fontFamily,
                expandedXrefIds = expandedXrefIds,
                onToggleExpandXref = { id ->
                    expandedXrefIds = if (id in expandedXrefIds) expandedXrefIds - id else expandedXrefIds + id
                },
                onJumpToTarget = onJumpToTarget,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
        return
    }

    val sheetInstanceKey = remember(sheet.title, sheet.chapterNumber, sheet.verseNumber, sheet.focusedFootnoteId) {
        "${sheet.title}_${sheet.chapterNumber}_${sheet.verseNumber}_${sheet.focusedFootnoteId}"
    }
    var hasUserDragged by remember(sheetInstanceKey) { mutableStateOf(false) }
    var dragOffsetX by remember(sheetInstanceKey) { mutableFloatStateOf(0f) }
    var dragOffsetY by remember(sheetInstanceKey) { mutableFloatStateOf(0f) }
    val bounds = remember { FloatingBoxDragBounds() }

    val horizontalMarginDp = 12.dp
    val verticalMarginDp = 10.dp
    val boxWidthDp = (availableWidthDp - horizontalMarginDp * 2).coerceIn(260.dp, 400.dp)
    val safeHeightDp = (maxPortraitHeightDp - safeTopInsetDp - safeBottomInsetDp - verticalMarginDp * 2)
        .coerceAtLeast(180.dp)
    val maxBoxHeightDp = (safeHeightDp * 0.62f).coerceIn(180.dp, 520.dp)

    val safeLeftPx = with(density) { horizontalMarginDp.toPx() }
    val safeTopPx = with(density) { (safeTopInsetDp + verticalMarginDp).toPx() }
    val safeBottomMarginPx = with(density) { (safeBottomInsetDp + verticalMarginDp).toPx() }
    val clearancePx = with(density) { 22.dp.toPx() }
    val boxShape = RoundedCornerShape(10.dp)

    Layout(
        modifier = modifier,
        content = {
            Column(
                modifier = Modifier
                    .width(boxWidthDp)
                    .heightIn(max = maxBoxHeightDp)
                    .shadow(
                        elevation = if (instantCut) 0.dp else 10.dp,
                        shape = boxShape,
                        clip = false,
                    )
                    .clip(boxShape)
                    .background(palette.surface)
                    .border(
                        width = 1.dp,
                        color = palette.inkMuted.copy(alpha = if (palette.isDark) 0.36f else 0.26f),
                        shape = boxShape,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { /* Consume taps inside the box so the scrim behind does not dismiss it */ },
            ) {
                // Draggable header bar (moves the pop-out box freely within safe screen bounds)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(sheetInstanceKey) {
                            detectDragGestures(
                                onDragStart = {
                                    if (!hasUserDragged) {
                                        dragOffsetX = bounds.lastPlacedX
                                        dragOffsetY = bounds.lastPlacedY
                                        hasUserDragged = true
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetX = (dragOffsetX + dragAmount.x)
                                        .coerceIn(bounds.minX, bounds.maxX.coerceAtLeast(bounds.minX))
                                    dragOffsetY = (dragOffsetY + dragAmount.y)
                                        .coerceIn(bounds.minY, bounds.maxY.coerceAtLeast(bounds.minY))
                                },
                            )
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 7.dp, bottom = 1.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(32.dp)
                                .height(2.5.dp)
                                .background(palette.inkMuted.copy(alpha = 0.48f)),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .padding(start = 14.dp, end = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        BasicText(
                            text = "Notes & References · ${sheet.title}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.ink,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = EditorialIcons.Close,
                                contentDescription = "Close references",
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

                ReferenceSheetBody(
                    sheet = sheet,
                    fontFamily = fontFamily,
                    expandedXrefIds = expandedXrefIds,
                    onToggleExpandXref = { id ->
                        expandedXrefIds = if (id in expandedXrefIds) expandedXrefIds - id else expandedXrefIds + id
                    },
                    onJumpToTarget = onJumpToTarget,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) { measurables, constraints ->
        val cardPlaceable = measurables.first().measure(
            constraints.copy(minWidth = 0, minHeight = 0)
        )
        val viewportW = constraints.maxWidth.toFloat()
        val viewportH = constraints.maxHeight.toFloat()
        val safeRightPx = (viewportW - safeLeftPx).coerceAtLeast(safeLeftPx)
        val safeBottomPx = (viewportH - safeBottomMarginPx).coerceAtLeast(safeTopPx)
        val minX = safeLeftPx
        val maxX = (safeRightPx - cardPlaceable.width.toFloat()).coerceAtLeast(minX)
        val minY = safeTopPx
        val maxY = (safeBottomPx - cardPlaceable.height.toFloat()).coerceAtLeast(minY)

        bounds.minX = minX
        bounds.maxX = maxX
        bounds.minY = minY
        bounds.maxY = maxY

        val placed = if (hasUserDragged) {
            clampFloatingBoxOffset(
                xPx = dragOffsetX,
                yPx = dragOffsetY,
                minX = minX,
                maxX = maxX,
                minY = minY,
                maxY = maxY,
            )
        } else {
            computeFloatingReferencePlacement(
                boxWidthPx = cardPlaceable.width.toFloat(),
                boxHeightPx = cardPlaceable.height.toFloat(),
                safeLeftPx = safeLeftPx,
                safeTopPx = safeTopPx,
                safeRightPx = safeRightPx,
                safeBottomPx = safeBottomPx,
                anchorXPx = anchorLocalPos?.x,
                anchorYPx = anchorLocalPos?.y,
                clearancePx = clearancePx,
            )
        }

        bounds.lastPlacedX = placed.xPx
        bounds.lastPlacedY = placed.yPx

        layout(constraints.maxWidth, constraints.maxHeight) {
            cardPlaceable.placeRelative(placed.xPx.roundToInt(), placed.yPx.roundToInt())
        }
    }
}

@Composable
private fun ReferenceSheetBody(
    sheet: ReferenceSheetState,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    expandedXrefIds: Set<Int>,
    onToggleExpandXref: (Int) -> Unit,
    onJumpToTarget: (bookId: Int, chapter: Int, verse: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val scrollState = rememberScrollState()
    var focusedItemTopPx by remember(sheet.title, sheet.focusedFootnoteId) { mutableStateOf<Int?>(null) }

    LaunchedEffect(sheet.focusedFootnoteId, focusedItemTopPx) {
        val targetY = focusedItemTopPx ?: return@LaunchedEffect
        if (targetY > 0) {
            scrollState.scrollTo(targetY)
        }
    }

    val xrefById = remember(sheet.crossRefPreviews) {
        sheet.crossRefPreviews.associateBy { it.crossRef.id }
    }

    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (sheet.omittedVerseNotice != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.accentSubtle)
                    .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                    .padding(12.dp),
            ) {
                BasicText(
                    text = sheet.omittedVerseNotice,
                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, lineHeight = 19.sp, color = palette.ink),
                )
            }
        }

        if (sheet.footnotes.isNotEmpty()) {
            LiveSectionHeader("FOOTNOTES", fontFamily)
            for ((fn, spans) in sheet.footnotes) {
                val isFocused = sheet.focusedFootnoteId == fn.id
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isFocused) {
                                Modifier.onGloballyPositioned { coords ->
                                    focusedItemTopPx = coords.positionInParent().y.roundToInt()
                                }
                            } else {
                                Modifier
                            }
                        )
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isFocused) palette.paper else palette.paper.copy(alpha = 0.55f))
                        .border(
                            1.dp,
                            if (isFocused) palette.accent.copy(alpha = 0.55f) else palette.hairline.copy(alpha = 0.7f),
                            RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.accentSubtle)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            BasicText(
                                text = if (':' in fn.refLabel) fn.refLabel else "v. ${fn.refLabel}",
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accent,
                                    fontFeatureSettings = "lnum",
                                ),
                            )
                        }
                        if (isFocused) {
                            BasicText(
                                text = "Selected",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, fontStyle = FontStyle.Italic, color = palette.inkMuted),
                            )
                        }
                    }

                    val richFn = buildAnnotatedString {
                        for (sp in spans) {
                            when (sp.t) {
                                "fqa" -> {
                                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic, color = palette.ink))
                                    append(sp.s)
                                    pop()
                                }
                                "fv" -> {
                                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = palette.accent))
                                    append(sp.s)
                                    pop()
                                }
                                "ref" -> {
                                    val xref = sp.refId?.let { xrefById[it]?.crossRef }
                                    val tb = xref?.targetBookId
                                    val sc = xref?.targetStartChapter
                                    if (tb != null && sc != null) {
                                        val sv = xref.targetStartVerse ?: 1
                                        withLink(
                                            LinkAnnotation.Clickable(
                                                tag = "xref_${sp.refId}",
                                                styles = TextLinkStyles(
                                                    style = SpanStyle(color = palette.accent, textDecoration = TextDecoration.Underline)
                                                ),
                                                linkInteractionListener = { onJumpToTarget(tb, sc, sv) },
                                            )
                                        ) {
                                            append(sp.s)
                                        }
                                    } else {
                                        pushStyle(SpanStyle(fontStyle = FontStyle.Italic, color = palette.inkSecondary))
                                        append(sp.s)
                                        pop()
                                    }
                                }
                                else -> {
                                    pushStyle(SpanStyle(color = palette.ink))
                                    append(sp.s)
                                    pop()
                                }
                            }
                        }
                    }
                    BasicText(
                        text = richFn,
                        style = TextStyle(fontFamily = fontFamily, fontSize = 15.sp, lineHeight = 22.5.sp),
                    )
                }
            }
        }

        if (sheet.crossRefPreviews.isNotEmpty()) {
            if (sheet.footnotes.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(palette.hairline))
            }
            LiveSectionHeader("CROSS-REFERENCES", fontFamily)
            for (preview: CrossRefPreview in sheet.crossRefPreviews) {
                val xref = preview.crossRef
                val isExpanded = xref.id in expandedXrefIds
                val visibleVerses = if (isExpanded) preview.verses else preview.verses.take(1)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.paper)
                        .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        BasicText(
                            text = xref.displayText,
                            style = TextStyle(fontFamily = fontFamily, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = palette.ink),
                            modifier = Modifier.weight(1f),
                        )
                        val targetBookId = xref.targetBookId
                        val targetStartChapter = xref.targetStartChapter
                        if (targetBookId != null && targetStartChapter != null) {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                                    .clickable {
                                        onJumpToTarget(
                                            targetBookId,
                                            targetStartChapter,
                                            xref.targetStartVerse ?: 1,
                                        )
                                    }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                BasicText(
                                    text = "Jump →",
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.accent),
                                )
                            }
                        } else {
                            BasicText(
                                text = "Historical ref",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, fontStyle = FontStyle.Italic, color = palette.inkMuted),
                            )
                        }
                    }

                    if (visibleVerses.isNotEmpty()) {
                        val previewAnnotated = buildAnnotatedString {
                            visibleVerses.forEachIndexed { vIdx, v ->
                                if (vIdx > 0) append("  ")
                                pushStyle(
                                    SpanStyle(
                                        fontSize = 0.68.em,
                                        baselineShift = BaselineShift(0.30f),
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.accent.copy(alpha = 0.85f),
                                        fontFeatureSettings = "lnum",
                                    )
                                )
                                append("${v.verseNumber}\u00A0")
                                pop()
                                append(v.text.replace('\n', ' '))
                            }
                        }
                        BasicText(
                            text = previewAnnotated,
                            style = TextStyle(fontFamily = fontFamily, fontSize = 16.sp, lineHeight = 24.sp, color = palette.inkSecondary),
                        )
                        if (preview.verses.size > 1) {
                            val moreCount = preview.verses.size - 1
                            val verseWord = if (moreCount == 1 && !preview.isTruncated) "verse" else "verses"
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clickable { onToggleExpandXref(xref.id) },
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                BasicText(
                                    text = if (isExpanded) {
                                        "Show less"
                                    } else {
                                        "Show more ($moreCount${if (preview.isTruncated) "+" else ""} more $verseWord)"
                                    },
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, color = palette.accent, fontWeight = FontWeight.Medium),
                                )
                            }
                        }
                        if (isExpanded && preview.isTruncated) {
                            BasicText(
                                text = "Showing first ${preview.verses.size} verses · tap Jump → for full passage",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, fontStyle = FontStyle.Italic, color = palette.inkMuted),
                            )
                        }
                    }
                }
            }
        }
    }
}
