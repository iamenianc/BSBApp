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

data class BuiltBlockText(
    val annotated: AnnotatedString,
    /** Maps rendered character indices back to raw block.text character indices. */
    val renderedToRawOffset: IntArray,
    /** Maps raw block.text indices to rendered indices (length = raw.length + 1). */
    val rawToRenderedOffset: IntArray,
    val hasMarginBarHighlight: HighlightEntity?,
) {
    fun rawOffsetFor(renderedOffset: Int): Int {
        if (renderedToRawOffset.isEmpty()) return 0
        return renderedToRawOffset[renderedOffset.coerceIn(0, renderedToRawOffset.lastIndex)]
    }
}

object ScriptureAnnotatedBuilder {

    /**
     * Builds a book-grade AnnotatedString for a single USX block, applying:
     * - Optional inline verse numbers (OFF by default per Design Rule 6)
     * - True OpenType small caps (c2sc) for LORD/GOD Divine Name spans (Rule 1)
     * - Matching Hebrew serif fallback (Frank Ruhl Libre) for א-ת (Rule 1)
     * - Muted rubric accent for Words of Jesus (wj) when enabled (Rule 11)
     * - Update-safe word-anchored highlights (Underline / Wash / Margin Bar) (Rule 17)
     * - Active selection highlight range
     * - Optional first-character omission when rendering a measured Drop Cap (Rule 8)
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
        val skipStart = if (omitLeadingCharForDropCap && raw.isNotEmpty()) 1 else 0

        // Verse start offsets within raw block text (when inline verse numbers are toggled on)
        val verseStarts = if (showVerseNumbers && segments.isNotEmpty()) {
            segments.associateBy { it.startChar }
        } else {
            emptyMap()
        }

        val rawToRendered = IntArray(raw.length + 1)
        val renderedToRawList = ArrayList<Int>(raw.length + 16)
        var marginBarHighlight: HighlightEntity? = null

        val annotated = buildAnnotatedString {
            var rIdx = 0
            for (i in 0 until skipStart) {
                rawToRendered[i] = 0
            }
            for (i in skipStart until raw.length) {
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
            fun mapStart(rawIdx: Int): Int = rawToRendered[rawIdx.coerceIn(0, raw.length)].coerceIn(0, totalRendered)
            fun mapEnd(rawIdx: Int): Int = rawToRendered[rawIdx.coerceIn(0, raw.length)].coerceIn(0, totalRendered)

            // 1. USX inline spans: wj, nd (LORD/GOD true small caps), add/tl/qs
            val supportsSmcp = BsbFonts.supportsSmallCapsFeature(fontChoice)
            for (span in inlineSpans) {
                val s = mapStart(span.startChar)
                val e = mapEnd(span.endChar)
                if (e <= s) continue
                when (span.style) {
                    "wj" -> if (redLetterEnabled) {
                        addStyle(SpanStyle(color = palette.accent), s, e)
                    }
                    "nd" -> {
                        // Preserve underlying uppercase "LORD"/"GOD" while rendering true small caps on tail letters ("ORD"/"OD")
                        if (e - s >= 2) {
                            if (supportsSmcp) {
                                addStyle(
                                    SpanStyle(
                                        fontFeatureSettings = "c2sc",
                                        letterSpacing = 0.03.em,
                                    ),
                                    s + 1,
                                    e,
                                )
                            } else {
                                // Clean typographic small-cap emulation for fonts lacking c2sc (e.g. Atkinson)
                                addStyle(
                                    SpanStyle(
                                        fontSize = 0.80.em,
                                        letterSpacing = 0.04.em,
                                    ),
                                    s + 1,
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
            for (i in skipStart until raw.length) {
                val ch = raw[i]
                val isHebrew = ch in '\u0590'..'\u05FF'
                if (isHebrew && hebStart < 0) {
                    hebStart = i
                } else if (!isHebrew && hebStart >= 0) {
                    val s = mapStart(hebStart)
                    val e = mapEnd(i)
                    if (e > s) {
                        addStyle(SpanStyle(fontFamily = BsbFonts.frankRuhlHebrew), s, e)
                    }
                    hebStart = -1
                }
            }
            if (hebStart >= 0) {
                val s = mapStart(hebStart)
                val e = mapEnd(raw.length)
                if (e > s) {
                    addStyle(SpanStyle(fontFamily = BsbFonts.frankRuhlHebrew), s, e)
                }
            }

            // 3. Update-safe highlights anchored to verse segments (Rule 17)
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
                            // Multi-verse range highlight spans all constituent segments
                            0 until segText.length
                        } ?: continue

                        val absStart = (seg.startChar + localRange.first).coerceIn(0, raw.length)
                        val absEnd = (seg.startChar + localRange.last + 1).coerceIn(absStart, raw.length)
                        val rs = mapStart(absStart)
                        val re = mapEnd(absEnd)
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
                                marginBarHighlight = hl
                                addStyle(
                                    SpanStyle(background = pigment.wash.copy(alpha = 0.14f)),
                                    rs,
                                    re,
                                )
                            }
                            else -> {
                                // "WASH" subtle archival tint wash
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
                        val s = mapStart(seg.startChar)
                        val e = mapEnd(seg.endChar)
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

            // 5. Active word or multi-verse / multi-block poetic selection range
            if (activeSelection != null && activeSelection.chapterNumber == block.chapterNumber) {
                if (!activeSelection.isMultiVerseOrWholeVerse &&
                    activeSelection.anchorBlockId == block.id &&
                    activeSelection.singleBlockRawRange != null &&
                    !activeSelection.singleBlockRawRange.isEmpty()
                ) {
                    val s = mapStart(activeSelection.singleBlockRawRange.first)
                    val e = mapEnd(activeSelection.singleBlockRawRange.last + 1)
                    if (e > s) {
                        addStyle(SpanStyle(background = palette.selectionBg), s, e)
                    }
                } else if (activeSelection.isMultiVerseOrWholeVerse && segments.isNotEmpty()) {
                    for (seg in segments) {
                        if (seg.verseNumber in activeSelection.startVerse..activeSelection.endVerse) {
                            val s = mapStart(seg.startChar)
                            val e = mapEnd(seg.endChar)
                            if (e > s) {
                                addStyle(SpanStyle(background = palette.selectionBg), s, e)
                            }
                        }
                    }
                }
            }
        }

        return BuiltBlockText(
            annotated = annotated,
            renderedToRawOffset = renderedToRawList.toIntArray(),
            rawToRenderedOffset = rawToRendered,
            hasMarginBarHighlight = marginBarHighlight,
        )
    }

    /**
     * Formats selected scripture text for Copy / Share per Design Rule 17:
     * - WITH_CITATION (default): preserves poetry line breaks and appends "— Romans 8:1–2 (BSB)"
     * - PLAIN_PROSE: clean unnumbered text only
     * - WITH_VERSE_NUMBERS: prefixes each verse cleanly with its verse number
     */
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
