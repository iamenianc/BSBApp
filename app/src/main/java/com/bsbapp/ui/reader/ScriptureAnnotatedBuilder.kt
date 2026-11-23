package com.bsbapp.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.InlineSpanEntity
import com.bsbapp.data.bible.VerseSegmentEntity
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.repository.AnnotationAnchorResolver
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.BsbPalette

data class MarginBarSpan(
    val renderedStart: Int,
    val renderedEnd: Int,
    val colorKey: String,
)

data class BuiltBlockText(
    val annotated: AnnotatedString,
    /** Maps rendered character indices back to raw block.text character indices. */
    val renderedToRawOffset: IntArray,
    /** Maps raw block.text indices (0..block.text.length) to rendered character indices. */
    val rawToRenderedOffset: IntArray,
    /** Exact line-aligned margin bar highlight spans (multiple bars per block supported — Fix 5). */
    val marginBarSpans: List<MarginBarSpan>,
) {
    fun rawOffsetFor(renderedOffset: Int): Int {
        if (renderedToRawOffset.isEmpty()) return 0
        return renderedToRawOffset[renderedOffset.coerceIn(0, renderedToRawOffset.lastIndex)]
    }

    fun renderedOffsetForRaw(rawOffset: Int): Int {
        if (rawToRenderedOffset.isEmpty()) return 0
        return rawToRenderedOffset[rawOffset.coerceIn(0, rawToRenderedOffset.lastIndex)]
    }
}

object ScriptureAnnotatedBuilder {

    /**
     * Builds a book-grade AnnotatedString for a USX paragraph block:
     * - OpenType c2sc true small caps for LORD / GOD
     * - Automatic Frank Ruhl Libre Hebrew fallback for א-ת
     * - Optional muted verse numerals
     * - Update-safe highlights with multi-bar margin span tracking
     * - Target-verse arrival highlight pulse & active drag/word/multi-verse selection
     */
    fun buildBlockText(
        block: BlockEntity,
        segments: List<VerseSegmentEntity>,
        segmentCountByVerse: Map<Pair<Int, Int>, Int>,
        inlineSpans: List<InlineSpanEntity>,
        highlights: List<HighlightEntity>,
        palette: BsbPalette,
        fontChoice: FontChoice,
        redLetterEnabled: Boolean,
        showVerseNumbers: Boolean,
        activeSelection: ActiveWordSelection?,
        arrivalHighlightVerse: Pair<Int, Int>?,
        omitLeadingCharForDropCap: Boolean = false,
    ): BuiltBlockText {
        val raw = block.text
        val effectiveStart = if (omitLeadingCharForDropCap && raw.isNotEmpty()) 1 else 0

        val verseStarts = if (showVerseNumbers && segments.isNotEmpty()) {
            segments.associateBy { it.startChar }
        } else {
            emptyMap()
        }

        val rawToRendered = IntArray(raw.length + 1)
        val renderedToRawList = ArrayList<Int>(raw.length + 16)
        val marginBars = ArrayList<MarginBarSpan>()

        val annotated = buildAnnotatedString {
            var rIdx = 0
            for (i in 0 until effectiveStart) {
                rawToRendered[i] = 0
            }
            for (i in effectiveStart until raw.length) {
                val seg = verseStarts[i]
                if (seg != null && seg.segmentIndex == 0) {
                    val label = "${seg.verseNumber}\u00A0"
                    val startPos = length
                    append(label)
                    addStyle(
                        SpanStyle(
                            fontSize = 0.68.em,
                            baselineShift = BaselineShift.Superscript,
                            color = palette.inkMuted,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "lnum",
                        ),
                        start = startPos,
                        end = length,
                    )
                    repeat(label.length) { renderedToRawList.add(i) }
                    rIdx += label.length
                }
                rawToRendered[i] = rIdx
                append(raw[i])
                renderedToRawList.add(i)
                rIdx++
            }
            rawToRendered[raw.length] = rIdx
            renderedToRawList.add(raw.length)

            val totalRendered = length
            fun mapPos(rawIdx: Int): Int =
                rawToRendered[rawIdx.coerceIn(effectiveStart, raw.length)].coerceIn(0, totalRendered)

            // 1. USX inline spans: wj, nd (LORD/GOD true small caps), add/tl/qs
            val supportsSmcp = BsbFonts.supportsSmallCapsFeature(fontChoice)
            for (span in inlineSpans) {
                if (span.endChar <= effectiveStart || span.startChar >= raw.length) continue
                val s = mapPos(span.startChar)
                val e = mapPos(span.endChar)
                if (e <= s) continue
                when (span.style) {
                    "wj" -> if (redLetterEnabled) {
                        addStyle(SpanStyle(color = palette.accent), s, e)
                    }
                    "nd" -> {
                        val tailStart = if (span.startChar >= effectiveStart) s + 1 else s
                        if (e > tailStart) {
                            if (supportsSmcp) {
                                addStyle(
                                    SpanStyle(
                                        fontFeatureSettings = "c2sc",
                                        letterSpacing = 0.03.em,
                                    ),
                                    tailStart,
                                    e,
                                )
                            } else {
                                addStyle(
                                    SpanStyle(
                                        fontSize = 0.80.em,
                                        letterSpacing = 0.04.em,
                                    ),
                                    tailStart,
                                    e,
                                )
                            }
                        }
                    }
                    "add", "tl", "qs" -> {
                        addStyle(SpanStyle(fontStyle = FontStyle.Italic), s, e)
                    }
                }
            }

            // 2. Automatic matching Hebrew serif fallback (Frank Ruhl Libre) for א-ת (Rule 1)
            var hebStart = -1
            for (i in effectiveStart until raw.length) {
                val ch = raw[i]
                val isHebrew = ch in '\u0590'..'\u05FF'
                if (isHebrew && hebStart < 0) {
                    hebStart = i
                } else if (!isHebrew && hebStart >= 0) {
                    val s = mapPos(hebStart)
                    val e = mapPos(i)
                    if (e > s) addStyle(SpanStyle(fontFamily = BsbFonts.frankRuhlHebrew), s, e)
                    hebStart = -1
                }
            }
            if (hebStart >= 0) {
                val s = mapPos(hebStart)
                val e = mapPos(raw.length)
                if (e > s) addStyle(SpanStyle(fontFamily = BsbFonts.frankRuhlHebrew), s, e)
            }

            // 3. Update-safe highlights anchored to verse segments (Rule 17 + Fix 5 multi-bar support)
            if (highlights.isNotEmpty() && segments.isNotEmpty()) {
                for (hl in highlights) {
                    if (hl.chapterNumber != block.chapterNumber) continue
                    for (seg in segments) {
                        if (seg.verseNumber !in hl.startVerse..hl.endVerse) continue
                        val segText = raw.substring(
                            seg.startChar.coerceIn(0, raw.length),
                            seg.endChar.coerceIn(0, raw.length),
                        )
                        val isMultiSegmentVerse = (segmentCountByVerse[block.chapterNumber to seg.verseNumber] ?: 1) > 1
                        val localRange = if (hl.startVerse == hl.endVerse) {
                            AnnotationAnchorResolver.resolveCharRange(
                                verseText = segText,
                                startWordIdx = hl.startWordIdx,
                                endWordIdx = hl.endWordIdx,
                                prefixQuote = hl.prefixQuote,
                                exactQuote = hl.exactQuote,
                                suffixQuote = hl.suffixQuote,
                                strictQuoteMatch = isMultiSegmentVerse && hl.exactQuote.isNotBlank(),
                            )
                        } else {
                            0 until segText.length
                        } ?: continue

                        val absStart = (seg.startChar + localRange.first).coerceIn(0, raw.length)
                        val absEnd = (seg.startChar + localRange.last + 1).coerceIn(absStart, raw.length)
                        if (absEnd <= effectiveStart || absStart >= raw.length) continue
                        val rs = mapPos(absStart)
                        val re = mapPos(absEnd)
                        if (re <= rs) continue

                        val pigment = palette.highlightFor(hl.colorKey)
                        when (hl.styleKey) {
                            "UNDERLINE" -> addStyle(
                                SpanStyle(
                                    textDecoration = TextDecoration.Underline,
                                    background = pigment.wash.copy(alpha = 0.08f),
                                ),
                                rs,
                                re,
                            )
                            "MARGIN_BAR" -> {
                                marginBars.add(MarginBarSpan(rs, re, hl.colorKey))
                                addStyle(
                                    SpanStyle(background = pigment.wash.copy(alpha = 0.12f)),
                                    rs,
                                    re,
                                )
                            }
                            else -> {
                                addStyle(
                                    SpanStyle(background = pigment.wash),
                                    rs,
                                    re,
                                )
                            }
                        }
                    }
                }
            }

            // 4. Gentle arrival pulse highlight when jumping to a specific verse in unnumbered prose
            if (arrivalHighlightVerse != null &&
                arrivalHighlightVerse.first == block.chapterNumber &&
                segments.isNotEmpty()
            ) {
                for (seg in segments) {
                    if (seg.verseNumber == arrivalHighlightVerse.second) {
                        if (seg.endChar <= effectiveStart || seg.startChar >= raw.length) continue
                        val s = mapPos(seg.startChar)
                        val e = mapPos(seg.endChar)
                        if (e > s) {
                            addStyle(
                                SpanStyle(
                                    background = palette.accentSubtle,
                                    textDecoration = TextDecoration.Underline,
                                ),
                                s,
                                e,
                            )
                        }
                    }
                }
            }

            // 5. Active word, thumb-dragged phrase, or multi-verse / multi-block selection range
            if (activeSelection != null && activeSelection.chapterNumber == block.chapterNumber) {
                if (!activeSelection.isMultiVerseOrWholeVerse &&
                    activeSelection.anchorBlockId == block.id &&
                    activeSelection.singleBlockRawRange != null &&
                    !activeSelection.singleBlockRawRange.isEmpty()
                ) {
                    val rawS = activeSelection.singleBlockRawRange.first
                    val rawE = activeSelection.singleBlockRawRange.last + 1
                    if (rawE > effectiveStart && rawS < raw.length) {
                        val s = mapPos(rawS)
                        val e = mapPos(rawE)
                        if (e > s) addStyle(SpanStyle(background = palette.selectionBg), s, e)
                    }
                } else if (activeSelection.isMultiVerseOrWholeVerse && segments.isNotEmpty()) {
                    for (seg in segments) {
                        if (seg.verseNumber in activeSelection.startVerse..activeSelection.endVerse) {
                            if (seg.endChar <= effectiveStart || seg.startChar >= raw.length) continue
                            val s = mapPos(seg.startChar)
                            val e = mapPos(seg.endChar)
                            if (e > s) addStyle(SpanStyle(background = palette.selectionBg), s, e)
                        }
                    }
                }
            }
        }

        return BuiltBlockText(
            annotated = annotated,
            renderedToRawOffset = renderedToRawList.toIntArray(),
            rawToRenderedOffset = rawToRendered,
            marginBarSpans = marginBars,
        )
    }

    fun formatPassageForShare(
        bookName: String,
        chapterNumber: Int,
        startVerse: Int,
        endVerse: Int,
        selectedText: String,
        numberedVerses: List<Pair<Int, String>>,
        format: CopyFormat,
    ): String {
        val citation = if (endVerse > startVerse) {
            "$bookName $chapterNumber:$startVerse–$endVerse (BSB)"
        } else {
            "$bookName $chapterNumber:$startVerse (BSB)"
        }
        return when (format) {
            CopyFormat.WITH_CITATION -> "“${selectedText.trim()}”\n— $citation"
            CopyFormat.PLAIN_PROSE -> selectedText.trim()
            CopyFormat.WITH_VERSE_NUMBERS -> {
                val body = if (numberedVerses.isNotEmpty()) {
                    numberedVerses.joinToString(" ") { (v, txt) -> "[$v] ${txt.trim()}" }
                } else {
                    "[$startVerse] ${selectedText.trim()}"
                }
                "$body\n— $citation"
            }
        }
    }
}
