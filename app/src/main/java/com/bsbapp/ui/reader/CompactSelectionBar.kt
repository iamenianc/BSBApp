package com.bsbapp.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlin.math.roundToInt

private enum class SelectionExpandedPanel {
    NONE,
    COLOR,
    STYLE,
    COPY_FORMAT,
}

internal data class FloatingSelectionBarPlacement(
    val xPx: Float,
    val yPx: Float,
    val placedAbove: Boolean,
)

/**
 * Intelligently places the floating CompactSelectionBar above or below the selected verse:
 * - Prefers above the selection (keeping fingers and angled teardrop handles below clear).
 * - Automatically flips below when there is insufficient room above.
 * - If neither side fits completely (e.g. a full-screen selection), picks the side with more room
 *   and clamps cleanly within `[safeTopPx, safeBottomPx - barHeightPx]`.
 * - Horizontally centers around the selection midpoint and clamps inside `[safeLeftPx, safeRightPx - barWidthPx]`
 *   so the bar always floats off the screen edges.
 */
internal fun computeFloatingSelectionBarPlacement(
    barWidthPx: Float,
    barHeightPx: Float,
    safeLeftPx: Float,
    safeTopPx: Float,
    safeRightPx: Float,
    safeBottomPx: Float,
    anchorTopYPx: Float?,
    anchorBottomYPx: Float?,
    anchorCenterXPx: Float?,
    aboveClearancePx: Float,
    belowClearancePx: Float,
): FloatingSelectionBarPlacement {
    val minX = safeLeftPx
    val maxX = (safeRightPx - barWidthPx).coerceAtLeast(minX)
    val minY = safeTopPx
    val maxY = (safeBottomPx - barHeightPx).coerceAtLeast(minY)

    val xPx = if (maxX - minX <= 1f) {
        minX
    } else if (anchorCenterXPx != null) {
        (anchorCenterXPx - barWidthPx * 0.5f).coerceIn(minX, maxX)
    } else {
        (minX + maxX) * 0.5f
    }

    if (anchorTopYPx == null || anchorBottomYPx == null) {
        return FloatingSelectionBarPlacement(
            xPx = xPx,
            yPx = maxY,
            placedAbove = false,
        )
    }

    val aboveBottomY = anchorTopYPx - aboveClearancePx
    val belowTopY = anchorBottomYPx + belowClearancePx
    val spaceAbove = aboveBottomY - safeTopPx
    val spaceBelow = safeBottomPx - belowTopY

    return when {
        spaceAbove >= barHeightPx -> FloatingSelectionBarPlacement(
            xPx = xPx,
            yPx = (aboveBottomY - barHeightPx).coerceIn(minY, maxY),
            placedAbove = true,
        )
        spaceBelow >= barHeightPx -> FloatingSelectionBarPlacement(
            xPx = xPx,
            yPx = belowTopY.coerceIn(minY, maxY),
            placedAbove = false,
        )
        spaceAbove >= spaceBelow -> FloatingSelectionBarPlacement(
            xPx = xPx,
            yPx = minY,
            placedAbove = true,
        )
        else -> FloatingSelectionBarPlacement(
            xPx = xPx,
            yPx = maxY,
            placedAbove = false,
        )
    }
}

private fun annotationStyleIcon(styleKey: String): ImageVector = when (styleKey) {
    "UNDERLINE" -> EditorialIcons.Underline
    "MARGIN_BAR" -> EditorialIcons.MarginBar
    else -> EditorialIcons.HighlightMarker
}

private fun annotationStyleLabel(styleKey: String): String = when (styleKey) {
    "UNDERLINE" -> "Underline"
    "MARGIN_BAR" -> "Bar"
    else -> "Marker"
}

/**
 * Floating 2-row Selection Bar anchored intelligently above or below the selected verse:
 * - Row 1: Verse reference first, followed by the highlight color trigger, annotation type
 *   (Highlight Marker / Underline / Bar), and remove-highlight button when highlighted.
 * - Row 2: Note, Copy, Share, Bookmark, and Copy Format icons.
 * - Tapping the color button immediately applies/saves the highlight (with live color preview)
 *   and opens the color menu; tapping a color option updates the saved highlight live.
 * - Selection bounds are adjusted purely via on-canvas cursor handles.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompactSelectionBar(
    bookName: String,
    selection: ActiveWordSelection,
    lastHighlightStyle: String,
    copyFormat: CopyFormat,
    fontChoice: FontChoice,
    isFlexBottomDeck: Boolean = false,
    availableWidthDp: Dp = 380.dp,
    safeTopInsetDp: Dp = 0.dp,
    safeBottomInsetDp: Dp = 0.dp,
    anchorLocalBounds: SelectionAnchorBounds? = null,
    onSelectHighlightStyle: (String) -> Unit,
    onApplyHighlight: (colorKey: String, styleKey: String) -> Unit,
    onUpdateHighlightStyle: (styleKey: String) -> Unit = {},
    onRemoveHighlight: () -> Unit,
    onAddNote: () -> Unit,
    onCopy: (CopyFormat) -> Unit,
    onBookmark: () -> Unit,
    onChangeCopyFormat: (CopyFormat) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val instantCut = LocalInstantCutMotion.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    var selectedStyle by remember(selection.existingHighlightStyleKey, lastHighlightStyle) {
        mutableStateOf(selection.existingHighlightStyleKey ?: lastHighlightStyle.ifBlank { "WASH" })
    }
    var expandedPanel by remember { mutableStateOf(SelectionExpandedPanel.NONE) }

    val horizontalEdgeInsets = WindowInsets.displayCutout
        .union(WindowInsets.navigationBars)
        .only(WindowInsetsSides.Horizontal)
        .asPaddingValues()
    val leftInsetDp = horizontalEdgeInsets.calculateLeftPadding(layoutDirection)
    val rightInsetDp = horizontalEdgeInsets.calculateRightPadding(layoutDirection)

    val horizontalMarginDp = 16.dp
    val verticalMarginDp = 10.dp
    val maxBarWidthDp = (availableWidthDp - leftInsetDp - rightInsetDp - horizontalMarginDp * 2)
        .coerceIn(220.dp, 316.dp)

    val aboveClearancePx = with(density) { 24.dp.toPx() }
    val belowClearancePx = with(density) { 48.dp.toPx() }
    val safeTopPx = with(density) { (safeTopInsetDp + verticalMarginDp).toPx() }
    val safeBottomMarginPx = with(density) { (safeBottomInsetDp + verticalMarginDp).toPx() }
    val safeLeftPx = with(density) { (leftInsetDp + horizontalMarginDp).toPx() }
    val safeRightMarginPx = with(density) { (rightInsetDp + horizontalMarginDp).toPx() }
    val twoRowBarHeightPx = with(density) { 112.dp.toPx() }

    val preferExpandUpward = remember(anchorLocalBounds, safeTopPx, aboveClearancePx, twoRowBarHeightPx, isFlexBottomDeck) {
        if (isFlexBottomDeck || anchorLocalBounds == null) {
            true
        } else {
            (anchorLocalBounds.topRootY - aboveClearancePx) - safeTopPx >= twoRowBarHeightPx
        }
    }

    val barShape = RoundedCornerShape(8.dp)

    @Composable
    fun ExpandedTray() {
        when (expandedPanel) {
            SelectionExpandedPanel.NONE -> Unit
            SelectionExpandedPanel.COLOR -> {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf(
                        "OCHRE" to "Ochre",
                        "SAGE" to "Sage",
                        "SLATE" to "Slate",
                        "ROSE" to "Rose",
                    ).forEach { (key, label) ->
                        val pig = palette.highlightFor(key)
                        val isCurrentColor = selection.existingHighlightColorKey == key
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    onSelectHighlightStyle(selectedStyle)
                                    onApplyHighlight(key, selectedStyle)
                                }
                                .semantics { contentDescription = "Highlight $label" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .border(
                                        width = if (isCurrentColor) 2.dp else 1.dp,
                                        color = if (isCurrentColor) palette.ink else palette.hairline,
                                        shape = RoundedCornerShape(5.dp),
                                    )
                                    .padding(if (isCurrentColor) 2.dp else 0.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(pig.swatch),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isCurrentColor) {
                                    Icon(
                                        imageVector = EditorialIcons.Check,
                                        contentDescription = "Active highlight",
                                        tint = palette.paper,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            SelectionExpandedPanel.STYLE -> {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("WASH", "UNDERLINE", "MARGIN_BAR").forEach { key ->
                        val active = selectedStyle == key
                        val label = annotationStyleLabel(key)
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) palette.accentSubtle else palette.paper)
                                .border(
                                    width = 1.dp,
                                    color = if (active) palette.accent else palette.hairline,
                                    shape = RoundedCornerShape(6.dp),
                                )
                                .clickable {
                                    selectedStyle = key
                                    onSelectHighlightStyle(key)
                                    if (selection.existingHighlightId != null) {
                                        onUpdateHighlightStyle(key)
                                    }
                                    expandedPanel = SelectionExpandedPanel.NONE
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = annotationStyleIcon(key),
                                contentDescription = null,
                                tint = if (active) palette.accent else palette.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                            BasicText(
                                text = label,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 12.sp,
                                    color = if (active) palette.accent else palette.inkSecondary,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                            )
                        }
                    }
                }
            }
            SelectionExpandedPanel.COPY_FORMAT -> {
                FlowRow(
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CopyFormat.entries.forEach { fmt ->
                        val active = copyFormat == fmt
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) palette.accentSubtle else palette.paper)
                                .border(
                                    width = 1.dp,
                                    color = if (active) palette.accent else palette.hairline,
                                    shape = RoundedCornerShape(6.dp),
                                )
                                .clickable {
                                    onChangeCopyFormat(fmt)
                                    onCopy(fmt)
                                    expandedPanel = SelectionExpandedPanel.NONE
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = fmt.label,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 12.sp,
                                    color = if (active) palette.accent else palette.inkSecondary,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun FloatingBarCard() {
        val activeColorKey = selection.existingHighlightColorKey ?: "OCHRE"
        val activeSwatchColor = palette.highlightFor(activeColorKey).swatch
        val hasExistingHighlight = selection.existingHighlightId != null
        val surfaceColor = palette.surface

        Column(
            modifier = Modifier
                .widthIn(max = maxBarWidthDp)
                .width(IntrinsicSize.Max)
                .shadow(
                    elevation = if (instantCut) 0.dp else 8.dp,
                    shape = barShape,
                    clip = false,
                )
                .clip(barShape)
                .background(surfaceColor)
                .border(
                    width = 1.dp,
                    color = palette.inkMuted.copy(alpha = if (palette.isDark) 0.36f else 0.28f),
                    shape = barShape,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { /* Consume taps inside the floating bar */ },
        ) {
            if (expandedPanel != SelectionExpandedPanel.NONE && preferExpandUpward) {
                ExpandedTray()
                Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))
            }

            // Row 1: Reference first + Color highlight trigger + Annotation type + Remove highlight
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BasicText(
                    text = selection.formatVerseRange(bookName),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accent,
                    ),
                    modifier = Modifier.padding(end = 6.dp),
                )

                BarVerticalDivider()

                // Color button: immediately triggers highlight on first tap & expands color options
                val colorOpen = expandedPanel == SelectionExpandedPanel.COLOR
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (colorOpen) palette.accentSubtle else Color.Transparent)
                        .clickable {
                            if (!hasExistingHighlight) {
                                onSelectHighlightStyle(selectedStyle)
                                onApplyHighlight(activeColorKey, selectedStyle)
                                expandedPanel = SelectionExpandedPanel.COLOR
                            } else {
                                expandedPanel = if (colorOpen) {
                                    SelectionExpandedPanel.NONE
                                } else {
                                    SelectionExpandedPanel.COLOR
                                }
                            }
                        }
                        .semantics {
                            contentDescription = if (hasExistingHighlight) {
                                "Highlight color (${activeColorKey.lowercase()}), tap to change"
                            } else {
                                "Highlight verse"
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .border(
                                width = if (hasExistingHighlight || colorOpen) 1.75.dp else 1.dp,
                                color = if (hasExistingHighlight || colorOpen) palette.ink else palette.inkMuted,
                                shape = RoundedCornerShape(4.dp),
                            )
                            .padding(2.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(activeSwatchColor),
                    )
                }

                // Annotation type button: displays Marker / Underline / Bar and expands selector
                val styleOpen = expandedPanel == SelectionExpandedPanel.STYLE
                SelectionIconButton(
                    icon = annotationStyleIcon(selectedStyle),
                    contentDescription = "Annotation type: ${annotationStyleLabel(selectedStyle)}",
                    tint = if (styleOpen || hasExistingHighlight) palette.accent else palette.ink,
                    highlighted = styleOpen,
                    onClick = {
                        expandedPanel = if (styleOpen) {
                            SelectionExpandedPanel.NONE
                        } else {
                            SelectionExpandedPanel.STYLE
                        }
                    },
                )

                if (hasExistingHighlight) {
                    SelectionIconButton(
                        icon = EditorialIcons.Trash,
                        contentDescription = "Remove highlight",
                        tint = palette.inkSecondary,
                        onClick = {
                            expandedPanel = SelectionExpandedPanel.NONE
                            onRemoveHighlight()
                        },
                    )
                }
            }

            Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))

            // Row 2: Action icons (Note, Copy, Bookmark, Copy Format)
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SelectionIconButton(
                    icon = EditorialIcons.Note,
                    contentDescription = "Add note",
                    tint = palette.ink,
                    onClick = onAddNote,
                )
                SelectionIconButton(
                    icon = EditorialIcons.Copy,
                    contentDescription = "Copy",
                    tint = palette.ink,
                    onClick = { onCopy(copyFormat) },
                )
                SelectionIconButton(
                    icon = EditorialIcons.Bookmark,
                    contentDescription = "Bookmark",
                    tint = palette.ink,
                    onClick = onBookmark,
                )
                val fmtOpen = expandedPanel == SelectionExpandedPanel.COPY_FORMAT
                SelectionIconButton(
                    icon = EditorialIcons.QuoteFormat,
                    contentDescription = "Copy format options",
                    tint = if (fmtOpen) palette.accent else palette.inkSecondary,
                    highlighted = fmtOpen,
                    onClick = {
                        expandedPanel = if (fmtOpen) {
                            SelectionExpandedPanel.NONE
                        } else {
                            SelectionExpandedPanel.COPY_FORMAT
                        }
                    },
                )
            }

            if (expandedPanel != SelectionExpandedPanel.NONE && !preferExpandUpward) {
                Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))
                ExpandedTray()
            }
        }
    }

    if (isFlexBottomDeck) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            FloatingBarCard()
        }
        return
    }

    Layout(
        modifier = modifier,
        content = { FloatingBarCard() },
    ) { measurables, constraints ->
        val placeable = measurables.first().measure(
            constraints.copy(minWidth = 0, minHeight = 0)
        )
        val layoutW = constraints.maxWidth
        val layoutH = constraints.maxHeight
        val placement = computeFloatingSelectionBarPlacement(
            barWidthPx = placeable.width.toFloat(),
            barHeightPx = placeable.height.toFloat(),
            safeLeftPx = safeLeftPx,
            safeTopPx = safeTopPx,
            safeRightPx = (layoutW - safeRightMarginPx).coerceAtLeast(safeLeftPx),
            safeBottomPx = (layoutH - safeBottomMarginPx).coerceAtLeast(safeTopPx),
            anchorTopYPx = anchorLocalBounds?.topRootY,
            anchorBottomYPx = anchorLocalBounds?.bottomRootY,
            anchorCenterXPx = anchorLocalBounds?.centerRootX,
            aboveClearancePx = aboveClearancePx,
            belowClearancePx = belowClearancePx,
        )
        layout(layoutW, layoutH) {
            placeable.placeRelative(
                x = placement.xPx.roundToInt(),
                y = placement.yPx.roundToInt(),
            )
        }
    }
}

@Composable
private fun BarVerticalDivider() {
    val palette = LocalBsbPalette.current
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .width(0.75.dp)
            .height(22.dp)
            .background(palette.hairline)
    )
}

@Composable
private fun SelectionIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (highlighted) palette.accentSubtle else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
    }
}
