package com.bsbapp.ui.reader

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.CrossRefEntity
import com.bsbapp.data.bible.FootnoteEntity
import com.bsbapp.data.bible.VerseSegmentEntity
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class LineAlignedMarginCue(
    val lineIndex: Int,
    val centerYPx: Float,
    val verseNumber: Int,
    val hasFootnote: Boolean,
    val hasCrossRef: Boolean,
    val hasNote: Boolean,
)

/**
 * Computes line-aligned right-gutter sigla with per-verse deduplication (at most one symbol per
 * verse even when a verse has footnotes, cross-references, and/or notes on different lines) and
 * >= [minCueGapPx] vertical collision de-duplication across adjacent verses.
 */
internal fun computeLineAlignedMarginCues(
    geometry: BlockTextGeometry?,
    builtText: BuiltBlockText,
    segments: List<VerseSegmentEntity>,
    blockFootnotes: List<FootnoteEntity>,
    blockCrossRefs: List<CrossRefEntity>,
    blockNotes: List<NoteEntity>,
    charSliceStart: Int,
    minCueGapPx: Float,
): List<LineAlignedMarginCue> {
    val geom = geometry ?: return emptyList()
    if (builtText.annotated.isEmpty()) return emptyList()
    val byVerse = LinkedHashMap<Int, LineAlignedMarginCue>()

    fun addCue(rawChar: Int, verseNum: Int, fn: Boolean, xr: Boolean, nt: Boolean) {
        val renderedOff = builtText.renderedOffsetForRaw(rawChar) ?: return
        val clampedOff = renderedOff.coerceIn(0, (builtText.annotated.length - 1).coerceAtLeast(0))
        val line = geom.globalLineIndex(clampedOff)
        val centerY = (geom.lineTop(clampedOff) + geom.lineBottom(clampedOff)) * 0.5f
        val prevCue = byVerse[verseNum]
        byVerse[verseNum] = if (prevCue == null) {
            LineAlignedMarginCue(line, centerY, verseNum, fn, xr, nt)
        } else {
            val useEarlierLine = centerY < prevCue.centerYPx
            prevCue.copy(
                lineIndex = if (useEarlierLine) line else prevCue.lineIndex,
                centerYPx = if (useEarlierLine) centerY else prevCue.centerYPx,
                hasFootnote = prevCue.hasFootnote || fn,
                hasCrossRef = prevCue.hasCrossRef || xr,
                hasNote = prevCue.hasNote || nt,
            )
        }
    }

    for (fn in blockFootnotes) {
        val segStart = segments.firstOrNull { it.verseNumber == fn.verseNumber }?.startChar
        val anchorChar = if (segStart != null && builtText.renderedOffsetForRaw(segStart) != null) {
            segStart
        } else {
            fn.anchorChar
        }
        addCue(anchorChar, fn.verseNumber, fn = true, xr = false, nt = false)
    }
    for (xr in blockCrossRefs) {
        val segStart = segments.firstOrNull { it.verseNumber == xr.sourceVerse }?.startChar ?: charSliceStart
        addCue(segStart, xr.sourceVerse, fn = false, xr = true, nt = false)
    }
    for (nt in blockNotes) {
        val segStart = segments.firstOrNull { it.verseNumber == nt.startVerse }?.startChar ?: charSliceStart
        addCue(segStart, nt.startVerse, fn = false, xr = false, nt = true)
    }

    val sorted = byVerse.values.sortedBy { it.centerYPx }
    val deduped = ArrayList<LineAlignedMarginCue>(sorted.size)
    for (cue in sorted) {
        val last = deduped.lastOrNull()
        if (last != null && abs(cue.centerYPx - last.centerYPx) < minCueGapPx) {
            deduped[deduped.lastIndex] = last.copy(
                hasFootnote = last.hasFootnote || cue.hasFootnote,
                hasCrossRef = last.hasCrossRef || cue.hasCrossRef,
                hasNote = last.hasNote || cue.hasNote,
            )
        } else {
            deduped.add(cue)
        }
    }
    return deduped
}

/**
 * Left margin gutter: quiet top-of-line Chapter Numeral + rounded-cap multi-lane highlight margin bars.
 */
@Composable
internal fun LeftGutterColumn(
    leftGutterW: Dp,
    chapterNumber: Int,
    showMarginChapterNumeral: Boolean,
    textGeometry: BlockTextGeometry?,
    builtText: BuiltBlockText,
    fontChoice: FontChoice,
    fontFamily: FontFamily,
    fontSizeSp: Float,
) {
    val palette = LocalBsbPalette.current
    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .width(leftGutterW)
            .fillMaxHeight()
            .drawBehind {
                val geom = textGeometry
                val bars = builtText.marginBarSpans
                if (geom != null && bars.isNotEmpty() && builtText.annotated.isNotEmpty()) {
                    val maxIdx = (builtText.annotated.length - 1).coerceAtLeast(0)
                    val usedLanes = ArrayList<Triple<Float, Float, Int>>()
                    for (bar in bars) {
                        val topY = (geom.lineTop(bar.renderedStart.coerceIn(0, maxIdx)) + 3.dp.toPx())
                            .coerceIn(2.dp.toPx(), size.height)
                        val botY = (geom.lineBottom((bar.renderedEnd - 1).coerceIn(0, maxIdx)) - 3.dp.toPx())
                            .coerceIn(topY + 4f, (size.height - 2.dp.toPx()).coerceAtLeast(topY + 4f))
                        var lane = 0
                        while (usedLanes.any { it.third == lane && it.first < botY && it.second > topY }) {
                            lane++
                        }
                        usedLanes.add(Triple(topY, botY, lane))
                        val xPos = (size.width - 7.dp.toPx() - lane * 4.5.dp.toPx()).coerceAtLeast(4.dp.toPx())
                        val alpha = if (lane == 0) 0.86f else 0.66f
                        drawLine(
                            color = palette.highlightFor(bar.colorKey).pen.copy(alpha = alpha),
                            start = Offset(xPos, topY),
                            end = Offset(xPos, botY),
                            strokeWidth = 2.6.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            },
    ) {
        if (showMarginChapterNumeral) {
            // Match at least body cap-height using lining numerals, scaling proportionally with body text,
            // and pin as close to the top of line 0 as possible.
            // If wider than the gutter, anchor at left edge of gutter so it never clips off-screen;
            // the opening paragraph's first line is indented by the overflow amount.
            val numFontSizeSp = fontSizeSp * MARGIN_NUMERAL_SIZE_FACTOR
            val overflowsGutter = computeMarginNumeralOverflowDp(
                chapterNumber = chapterNumber,
                effectiveSp = fontSizeSp * density.fontScale,
                leftGutterDp = leftGutterW.value,
            ) > 0f
            BasicText(
                text = chapterNumber.toString(),
                maxLines = 1,
                softWrap = false,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = numFontSizeSp.sp,
                    lineHeight = numFontSizeSp.sp,
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Top,
                        trim = LineHeightStyle.Trim.Both,
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accent,
                    fontFeatureSettings = BsbFonts.liningNumeralFeatureSettings(fontChoice),
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                modifier = Modifier
                    .align(if (overflowsGutter) Alignment.TopStart else Alignment.TopEnd)
                    .then(
                        if (overflowsGutter) {
                            Modifier.wrapContentWidth(Alignment.Start, unbounded = true)
                        } else {
                            Modifier.padding(end = MARGIN_NUMERAL_END_GAP_DP.dp)
                        }
                    )
                    .semantics {
                        heading()
                        contentDescription = "Chapter $chapterNumber"
                    },
            )
        }
    }
}

@Composable
internal fun RightGutterSiglaColumn(
    rightGutterW: Dp,
    lineCues: List<LineAlignedMarginCue>,
    block: BlockEntity,
    blockNotes: List<NoteEntity>,
    onOpenReferences: (BlockEntity, Int?) -> Unit,
    onToggleNoteExpanded: (Long) -> Unit,
    onReferenceAnchorCaptured: ((Offset) -> Unit)? = null,
) {
    val palette = LocalBsbPalette.current
    val density = LocalDensity.current
    var gutterCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val zeroIntrinsicHeightPolicy = remember {
        object : MeasurePolicy {
            override fun MeasureScope.measure(
                measurables: List<Measurable>,
                constraints: Constraints,
            ): MeasureResult {
                val childConstraints = constraints.copy(
                    minWidth = 0,
                    minHeight = 0,
                    maxWidth = Constraints.Infinity,
                    maxHeight = Constraints.Infinity,
                )
                val placeables = measurables.map { it.measure(childConstraints) }
                val w = constraints.minWidth
                val h = constraints.minHeight
                return layout(w, h) {
                    placeables.forEach { it.place(0, 0) }
                }
            }

            override fun IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int = 0

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int = 0
        }
    }
    Layout(
        modifier = Modifier
            .width(rightGutterW)
            .fillMaxHeight()
            .onGloballyPositioned { gutterCoords = it }
            .systemGestureExclusion(),
        measurePolicy = zeroIntrinsicHeightPolicy,
        content = {
            val hitHalfPx = with(density) { 24.dp.toPx() }
            val inwardExtendPx = with(density) { (48.dp - rightGutterW).coerceAtLeast(0.dp).toPx() }
            for (cue in lineCues) {
                val topOffsetPx = (cue.centerYPx - hitHalfPx).roundToInt()
                val hasRefs = cue.hasFootnote || cue.hasCrossRef
                val clickLabel = when {
                    hasRefs && cue.hasNote -> "Open notes and references for verse ${cue.verseNumber}"
                    hasRefs -> "Open references for verse ${cue.verseNumber}"
                    else -> "Toggle margin note for verse ${cue.verseNumber}"
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset { IntOffset(-inwardExtendPx.roundToInt(), topOffsetPx) }
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = clickLabel,
                        ) {
                            val coords = gutterCoords
                            if (coords != null && coords.isAttached) {
                                val anchor = coords.localToRoot(Offset(coords.size.width * 0.5f, cue.centerYPx))
                                onReferenceAnchorCaptured?.invoke(anchor)
                            }
                            if (hasRefs) {
                                onOpenReferences(block, cue.verseNumber)
                            }
                            if (cue.hasNote) {
                                blockNotes.firstOrNull { it.startVerse == cue.verseNumber }
                                    ?.let { onToggleNoteExpanded(it.id) }
                            }
                        }
                        .padding(start = (48.dp - rightGutterW).coerceAtLeast(0.dp)),
                ) {
                    if (hasRefs || cue.hasNote) {
                        Icon(
                            imageVector = EditorialIcons.DaggerFootnote,
                            contentDescription = null,
                            tint = palette.accent.copy(alpha = 0.80f),
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        },
    )
}

@Composable
internal fun InlineMarginNotesSection(
    blockNotes: List<NoteEntity>,
    expandedNoteIds: Set<Long>,
    leftGutterW: Dp,
    rightGutterW: Dp,
    fontFamily: FontFamily,
    fontSizeSp: Float,
    instantCut: Boolean,
    onToggleNoteExpanded: (Long) -> Unit,
    onEditNote: (NoteEntity) -> Unit,
) {
    val palette = LocalBsbPalette.current
    for (note in blockNotes) {
        val isExpanded = note.id in expandedNoteIds
        val vLabel = if (note.endVerse > note.startVerse) {
            "${note.chapterNumber}:${note.startVerse}–${note.endVerse}"
        } else {
            "${note.chapterNumber}:${note.startVerse}"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = leftGutterW + 2.dp, end = rightGutterW + 2.dp, top = 7.dp, bottom = 5.dp)
                .animateContentSize(animationSpec = if (instantCut) snap() else tween(180))
                .clip(RoundedCornerShape(4.dp))
                .background(palette.surfaceSubtle.copy(alpha = 0.75f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    onToggleNoteExpanded(note.id)
                }
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .height(IntrinsicSize.Min),
        ) {
            // Full-height rounded editorial accent rule automatically spanning all note lines
            Box(
                modifier = Modifier
                    .width(2.2.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.accent.copy(alpha = if (isExpanded) 0.78f else 0.48f))
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "NOTE · $vLabel",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.14.em,
                            fontWeight = FontWeight.Medium,
                            color = palette.accent,
                        ),
                    )
                    if (isExpanded) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable { onEditNote(note) }
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            BasicText(
                                text = "Edit",
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.accent,
                                ),
                            )
                        }
                    } else {
                        BasicText(
                            text = note.body.replace('\n', ' ').take(44) + if (note.body.length > 44) "…" else "",
                            maxLines = 1,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 11.5.sp,
                                fontStyle = FontStyle.Italic,
                                color = palette.inkMuted,
                            ),
                            modifier = Modifier.padding(start = 8.dp).weight(1f, fill = false),
                        )
                    }
                }
                if (isExpanded) {
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        text = note.body,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = (fontSizeSp * 0.85f).sp,
                            lineHeight = (fontSizeSp * 1.30f).sp,
                            color = palette.ink,
                        ),
                    )
                }
            }
        }
    }
}
