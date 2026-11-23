package com.bsbapp.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.repository.CrossRefPreview
import com.bsbapp.data.user.RibbonEntity
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette

/**
 * Minimal flat top chrome bar + transient back-stack return pill (Rules 12, 14, 16).
 */
@Composable
fun ReaderTopChromeBar(
    headerReference: String,
    returnPoint: JumpReturnPoint?,
    fontChoice: FontChoice,
    onReturnClick: () -> Unit,
    onOpenPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = headerReference,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.ink,
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clickable(onClick = onOpenPicker)
                    .padding(vertical = 10.dp, horizontal = 4.dp),
            )

            if (returnPoint != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                        .background(palette.paper)
                        .clickable(onClick = onReturnClick)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = EditorialIcons.ReturnArrow,
                        contentDescription = "Return to prior passage",
                        tint = palette.accent,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    BasicText(
                        text = "Return to ${returnPoint.label}",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 12.5.sp,
                            color = palette.ink,
                        ),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
    }
}

/**
 * Thumb-reach bottom dock with flat surface + hairline border (Rules 12 & 14).
 */
@Composable
fun ReaderBottomDock(
    bookName: String,
    chapterNumber: Int,
    fontChoice: FontChoice,
    onOpenPicker: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface)
            .navigationBarsPadding()
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            DockActionButton(
                icon = EditorialIcons.BookOpen,
                label = "$bookName $chapterNumber",
                fontFamily = fontFamily,
                onClick = onOpenPicker,
                modifier = Modifier.weight(1.35f),
            )
            DockActionButton(
                icon = EditorialIcons.Ribbon,
                label = "Ribbons",
                fontFamily = fontFamily,
                onClick = onOpenLibrary,
                modifier = Modifier.weight(1f),
            )
            DockActionButton(
                icon = EditorialIcons.Search,
                label = "Search",
                fontFamily = fontFamily,
                onClick = onOpenSearch,
                modifier = Modifier.weight(1f),
            )
            DockActionButton(
                icon = EditorialIcons.Sliders,
                label = "Display",
                fontFamily = fontFamily,
                onClick = onOpenSettings,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DockActionButton(
    icon: ImageVector,
    label: String,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 50.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = palette.ink,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 11.sp,
                color = palette.inkSecondary,
            ),
        )
    }
}

/**
 * Contemplative floating verse-coordinate pill summoned on single tap WITHOUT flashing
 * big toolbars. Includes one-tap Ribbon drop, footnote/cross-ref open, +Note, and Menu button.
 */
@Composable
fun VersePeekPill(
    peek: VersePeekCue,
    ribbons: List<RibbonEntity>,
    fontChoice: FontChoice,
    onOpenReferences: () -> Unit,
    onAddNote: () -> Unit,
    onDropRibbon: (RibbonEntity) -> Unit,
    onSummonChrome: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val hasRefs = peek.footnoteCount > 0 || peek.crossRefCount > 0
    var showRibbonStrip by remember(peek.blockId, peek.verseNumber) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(palette.surface)
            .border(1.dp, palette.hairline, RoundedCornerShape(4.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Optional inline 1-tap ribbon drop strip without leaving Scripture
        if (showRibbonStrip && ribbons.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ribbons.forEach { ribbon ->
                    val rColor = palette.ribbonColor(ribbon.colorKey)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette.paper)
                            .border(1.dp, palette.hairline, RoundedCornerShape(3.dp))
                            .clickable {
                                showRibbonStrip = false
                                onDropRibbon(ribbon)
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(rColor))
                        BasicText(
                            text = ribbon.name,
                            style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, color = palette.ink),
                        )
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
        }

        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicText(
                text = peek.coordinateLabel,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                ),
                modifier = Modifier.clickable(onClick = onDismiss),
            )
            if (hasRefs) {
                Box(Modifier.width(1.dp).height(14.dp).background(palette.hairline))
                val refLabel = buildString {
                    if (peek.footnoteCount > 0) append("${peek.footnoteCount} note${if (peek.footnoteCount > 1) "s" else ""}")
                    if (peek.footnoteCount > 0 && peek.crossRefCount > 0) append(" · ")
                    if (peek.crossRefCount > 0) append("${peek.crossRefCount} ref${if (peek.crossRefCount > 1) "s" else ""}")
                }
                BasicText(
                    text = refLabel,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 12.5.sp,
                        color = palette.accent,
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = Modifier.clickable(onClick = onOpenReferences),
                )
            }
            if (ribbons.isNotEmpty()) {
                Box(Modifier.width(1.dp).height(14.dp).background(palette.hairline))
                Row(
                    modifier = Modifier.clickable {
                        if (ribbons.size == 1) onDropRibbon(ribbons.first()) else showRibbonStrip = !showRibbonStrip
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = EditorialIcons.Ribbon,
                        contentDescription = "Drop ribbon here",
                        tint = if (showRibbonStrip) palette.accent else palette.inkSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    BasicText(
                        text = "Ribbon",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 12.sp,
                            color = if (showRibbonStrip) palette.accent else palette.inkSecondary,
                        ),
                    )
                }
            }
            Box(Modifier.width(1.dp).height(14.dp).background(palette.hairline))
            BasicText(
                text = "+ Note",
                style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.inkSecondary),
                modifier = Modifier.clickable(onClick = onAddNote),
            )
            Box(Modifier.width(1.dp).height(14.dp).background(palette.hairline))
            Icon(
                imageVector = EditorialIcons.Sliders,
                contentDescription = "Open navigation controls",
                tint = palette.inkSecondary,
                modifier = Modifier
                    .size(16.dp)
                    .clickable(onClick = onSummonChrome),
            )
        }
    }
}

/**
 * Compact selection action bar supporting single words, whole poetic verses (across q1/q2),
 * and multi-verse ranges (e.g. John 3:16-17), adapting cleanly to Landscape height!
 */
@Composable
fun CompactSelectionBar(
    bookName: String,
    selection: ActiveWordSelection,
    copyFormat: CopyFormat,
    fontChoice: FontChoice,
    isCompactLandscape: Boolean,
    onNudgeStart: (Int) -> Unit,
    onNudgeEnd: (Int) -> Unit,
    onExpandWholeVerse: () -> Unit,
    onNudgeVerseRange: (Int) -> Unit,
    onApplyHighlight: (colorKey: String, styleKey: String) -> Unit,
    onRemoveHighlight: () -> Unit,
    onAddNote: () -> Unit,
    onCopy: (CopyFormat) -> Unit,
    onShare: (CopyFormat) -> Unit,
    onBookmark: () -> Unit,
    onChangeCopyFormat: (CopyFormat) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    var selectedStyle by remember { mutableStateOf("WASH") }
    var showCopyMenu by remember { mutableStateOf(false) }

    val rowVPad = if (isCompactLandscape) 3.dp else 7.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface)
            .navigationBarsPadding()
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        // Row 1: Coordinate badge + word/verse range extension controls + close
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = rowVPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(
                    text = selection.formatVerseRange(bookName),
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accent,
                    ),
                )
                SmallChip("‹", fontFamily) { onNudgeStart(-1) }
                SmallChip("›", fontFamily) { onNudgeEnd(1) }
                SmallChip("Verse", fontFamily, onClick = onExpandWholeVerse)
                SmallChip("+1v", fontFamily) { onNudgeVerseRange(1) }
                if (selection.endVerse > selection.startVerse) {
                    SmallChip("-1v", fontFamily) { onNudgeVerseRange(-1) }
                }
            }
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 34.dp, minHeight = 34.dp)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(EditorialIcons.Close, contentDescription = "Clear selection", tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
            }
        }

        // Row 2: In compact landscape, combine pigments + actions cleanly; in portrait, 2 airy rows
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = if (isCompactLandscape) 3.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("OCHRE", "SAGE", "SLATE", "ROSE").forEach { key ->
                    val pig = palette.highlightFor(key)
                    Box(
                        modifier = Modifier
                            .size(if (isCompactLandscape) 24.dp else 28.dp)
                            .clip(CircleShape)
                            .background(pig.swatch)
                            .border(1.dp, palette.hairline, CircleShape)
                            .clickable { onApplyHighlight(key, selectedStyle) }
                    )
                }
                if (selection.existingHighlightId != null) {
                    SmallChip("Clear", fontFamily, onClick = onRemoveHighlight)
                }
            }

            if (isCompactLandscape) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    SelectionActionBtn(EditorialIcons.Note, "Note", fontFamily, onAddNote)
                    SelectionActionBtn(EditorialIcons.Copy, "Copy", fontFamily) { onCopy(copyFormat) }
                    SelectionActionBtn(EditorialIcons.Share, "Share", fontFamily) { onShare(copyFormat) }
                    SelectionActionBtn(EditorialIcons.Ribbon, "Save", fontFamily, onBookmark)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("WASH" to "Wash", "UNDERLINE" to "Pen", "MARGIN_BAR" to "Bar").forEach { (key, label) ->
                        val active = selectedStyle == key
                        BasicText(
                            text = label,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 11.5.sp,
                                color = if (active) palette.accent else palette.inkSecondary,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(3.dp))
                                .clickable { selectedStyle = key }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }

        if (showCopyMenu) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CopyFormat.entries.forEach { fmt ->
                    val active = copyFormat == fmt
                    BasicText(
                        text = fmt.label,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 11.5.sp,
                            color = if (active) palette.accent else palette.inkSecondary,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(3.dp))
                            .clickable {
                                onChangeCopyFormat(fmt)
                                onCopy(fmt)
                                showCopyMenu = false
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
        }

        if (!isCompactLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SelectionActionBtn(EditorialIcons.Note, "Note", fontFamily, onAddNote)
                SelectionActionBtn(EditorialIcons.Copy, "Copy", fontFamily) { onCopy(copyFormat) }
                SelectionActionBtn(EditorialIcons.Sliders, "Format", fontFamily) { showCopyMenu = !showCopyMenu }
                SelectionActionBtn(EditorialIcons.Share, "Share", fontFamily) { onShare(copyFormat) }
                SelectionActionBtn(EditorialIcons.Ribbon, "Bookmark", fontFamily, onBookmark)
            }
        }
    }
}

@Composable
private fun SmallChip(
    label: String,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    BasicText(
        text = label,
        style = TextStyle(
            fontFamily = fontFamily,
            fontSize = 11.5.sp,
            color = palette.ink,
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .border(1.dp, palette.hairline, RoundedCornerShape(3.dp))
            .background(palette.paper)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 4.dp),
    )
}

@Composable
private fun SelectionActionBtn(
    icon: ImageVector,
    label: String,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Row(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 38.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = label, tint = palette.ink, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        BasicText(
            text = label,
            style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.ink),
        )
    }
}

/**
 * Anchored Footnote & Multi-Passage Cross-Reference Sheet (Design Rule 7).
 * - In Landscape (availableWidthDp >= 600.dp): renders as a right-hand margin side drawer (340dp wide)
 *   so Scripture stays readable side-by-side!
 * - In Portrait: caps dynamically at 55% viewport height so the anchored verse remains visible above.
 * - Canonical footnote <ref> spans carry real LinkAnnotation.Clickable handlers.
 */
@Composable
fun AnchoredReferenceSheet(
    sheet: ReferenceSheetState,
    fontChoice: FontChoice,
    isSideSheet: Boolean,
    maxPortraitHeightDp: Dp,
    onJumpToTarget: (bookId: Int, chapter: Int, verse: Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    var expandedXrefIds by remember(sheet.title) { mutableStateOf(emptySet<Int>()) }

    val containerMod = if (isSideSheet) {
        modifier
            .width(340.dp)
            .fillMaxHeight()
            .background(palette.surface)
            .displayCutoutPadding()
            .statusBarsPadding()
            .navigationBarsPadding()
    } else {
        modifier
            .fillMaxWidth()
            .heightIn(max = maxPortraitHeightDp)
            .background(palette.surface)
            .navigationBarsPadding()
    }

    Row(modifier = containerMod) {
        if (isSideSheet) {
            Box(Modifier.width(1.dp).fillMaxHeight().background(palette.hairline))
        }
        Column(modifier = Modifier.weight(1f)) {
            if (!isSideSheet) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
            }

            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = "Notes & References · ${sheet.title}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.ink,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 38.dp, minHeight = 38.dp)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(EditorialIcons.Close, contentDescription = "Close references", tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (sheet.omittedVerseNotice != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.accentSubtle)
                            .border(1.dp, palette.accent.copy(alpha = 0.35f))
                            .padding(10.dp)
                    ) {
                        BasicText(
                            text = sheet.omittedVerseNotice,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = palette.ink,
                            ),
                        )
                    }
                }

                // Footnotes (with live LinkAnnotation.Clickable on canonical <ref> spans)
                if (sheet.footnotes.isNotEmpty()) {
                    val xrefById = remember(sheet.crossRefPreviews) {
                        sheet.crossRefPreviews.associateBy { it.crossRef.id }
                    }
                    BasicText(
                        text = "FOOTNOTES",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.14.em,
                            color = palette.inkMuted,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    sheet.footnotes.forEach { (fn, spans) ->
                        val isFocused = sheet.focusedFootnoteId == fn.id
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isFocused) {
                                        Modifier
                                            .background(palette.paper)
                                            .border(1.dp, palette.accent.copy(alpha = 0.5f))
                                            .padding(10.dp)
                                    } else {
                                        Modifier.padding(vertical = 2.dp)
                                    }
                                )
                        ) {
                            val richFn = buildAnnotatedString {
                                pushStyle(SpanStyle(color = palette.accent, fontWeight = FontWeight.SemiBold))
                                append("${fn.refLabel}  ")
                                pop()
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
                                                            style = SpanStyle(
                                                                color = palette.accent,
                                                                textDecoration = TextDecoration.Underline,
                                                            )
                                                        ),
                                                        linkInteractionListener = {
                                                            onJumpToTarget(tb, sc, sv)
                                                        },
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
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                ),
                            )
                        }
                    }
                }

                // Multi-Passage Cross-References with truncated inline previews & one-tap Jump
                if (sheet.crossRefPreviews.isNotEmpty()) {
                    if (sheet.footnotes.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                    }
                    BasicText(
                        text = "CROSS-REFERENCES",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.14.em,
                            color = palette.inkMuted,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    sheet.crossRefPreviews.forEach { preview: CrossRefPreview ->
                        val xref = preview.crossRef
                        val isExpanded = xref.id in expandedXrefIds
                        val visibleVerses = if (isExpanded) preview.verses else preview.verses.take(3)
                        val canJump = xref.targetBookId != null && xref.targetStartChapter != null

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.paper)
                                .border(1.dp, palette.hairline)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                BasicText(
                                    text = xref.displayText,
                                    style = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.ink,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                if (canJump) {
                                    BasicText(
                                        text = "Jump →",
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.accent,
                                        ),
                                        modifier = Modifier
                                            .clickable {
                                                onJumpToTarget(
                                                    xref.targetBookId!!,
                                                    xref.targetStartChapter!!,
                                                    xref.targetStartVerse ?: 1,
                                                )
                                            }
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                    )
                                } else {
                                    BasicText(
                                        text = "Historical ref",
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 11.sp,
                                            fontStyle = FontStyle.Italic,
                                            color = palette.inkMuted,
                                        ),
                                    )
                                }
                            }

                            if (visibleVerses.isNotEmpty()) {
                                val previewText = visibleVerses.joinToString(" ") { v ->
                                    "${v.verseNumber} ${v.text.replace('\n', ' ')}"
                                }
                                BasicText(
                                    text = previewText,
                                    style = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = 13.5.sp,
                                        lineHeight = 20.sp,
                                        color = palette.inkSecondary,
                                    ),
                                )
                                if (preview.verses.size > 3) {
                                    BasicText(
                                        text = if (isExpanded) "Show less" else "Show more (${preview.verses.size - 3} more verses)",
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 12.sp,
                                            color = palette.accent,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        modifier = Modifier
                                            .clickable {
                                                expandedXrefIds = if (isExpanded) {
                                                    expandedXrefIds - xref.id
                                                } else {
                                                    expandedXrefIds + xref.id
                                                }
                                            }
                                            .padding(top = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean flat margin-note editor sheet anchored to the selected passage quote (Rule 17).
 */
@Composable
fun MarginNoteEditorSheet(
    editor: NoteEditorState,
    bookName: String,
    fontChoice: FontChoice,
    onBodyChange: (String) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val verseRange = if (editor.endVerse > editor.startVerse) "${editor.startVerse}–${editor.endVerse}" else "${editor.startVerse}"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface)
            .imePadding()
            .navigationBarsPadding()
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = "Margin Note · $bookName ${editor.chapterNumber}:$verseRange",
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                ),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (editor.existingNoteId != 0L) {
                    Icon(
                        imageVector = EditorialIcons.Trash,
                        contentDescription = "Delete note",
                        tint = palette.inkSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable(onClick = onDelete),
                    )
                }
                BasicText(
                    text = "Cancel",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, color = palette.inkSecondary),
                    modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp),
                )
                BasicText(
                    text = "Save",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accent),
                    modifier = Modifier.clickable(onClick = onSave).padding(4.dp),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        Column(modifier = Modifier.padding(16.dp)) {
            if (editor.exactQuote.isNotBlank()) {
                BasicText(
                    text = "“${editor.exactQuote}”",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 12.5.sp,
                        fontStyle = FontStyle.Italic,
                        color = palette.inkSecondary,
                    ),
                )
                Spacer(Modifier.height(10.dp))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp, max = 200.dp)
                    .background(palette.paper)
                    .border(1.dp, palette.hairline)
                    .padding(12.dp)
            ) {
                if (editor.body.isEmpty()) {
                    BasicText(
                        text = "Write a quiet margin reflection…",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 14.5.sp,
                            color = palette.inkMuted,
                        ),
                    )
                }
                BasicTextField(
                    value = editor.body,
                    onValueChange = onBodyChange,
                    textStyle = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        color = palette.ink,
                    ),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp),
                )
            }
        }
    }
}
