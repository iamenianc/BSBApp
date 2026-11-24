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
    val sliceStart: Int,
    val sliceEnd: Int,
    /** Maps rendered character indices back to raw block.text character indices. */
    val renderedToRawOffset: IntArray,
    /** Maps raw block.text indices (0..block.text.length) to rendered character indices within this slice. */
    val rawToRenderedOffset: IntArray,
    /** Exact line-aligned margin bar highlight spans (multiple bars per block supported). */
    val marginBarSpans: List<MarginBarSpan>,
    /** Active selection range in rendered coordinates for drawing subtle on-canvas start/end terminal markers. */
    val selectionRenderedRange: IntRange?,
) {
    fun rawOffsetFor(renderedOffset: Int): Int {
        if (renderedToRawOffset.isEmpty()) return sliceStart
        return renderedToRawOffset[renderedOffset.coerceIn(0, renderedToRawOffset.lastIndex)]
    }

    fun renderedOffsetForRaw(rawOffset: Int): Int? {
        if (rawOffset < sliceStart || rawOffset > sliceEnd) return null
        if (rawToRenderedOffset.isEmpty()) return 0
        return rawToRenderedOffset[rawOffset.coerceIn(0, rawToRenderedOffset.lastIndex)]
    }
}

object ScriptureAnnotatedBuilder {

    /**
     * Builds a book-grade AnnotatedString for a full block or mid-paragraph page slice [sliceStart..sliceEnd).
     *
     * - Supports multi-character drop-cap omission [omitLeadingChars] (e.g. "I" = 1, "“B" = 2)
     *   without shifting `nd` (LORD/GOD small caps) or `wj` (red-letter) offsets by a character.
     * - Automatic Frank Ruhl Libre Hebrew fallback for א-ת.
     * - Update-safe highlights with multi-bar margin span tracking.
     * - Exposes exact rendered selection bounds for on-canvas start/end selection terminal markers.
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
        omitLeadingChars: Int = 0,
        sliceStart: Int = 0,
        sliceEnd: Int = block.text.length,
        segmentWordOffset: (VerseSegmentEntity) -> Int = { 0 },
        leadInSmallCaps: Boolean = false,
    ): BuiltBlockText {
        val raw = block.text
        val clampedStart = sliceStart.coerceIn(0, raw.length)
        val clampedEnd = sliceEnd.coerceIn(clampedStart, raw.length)
        val effectiveStart = if (clampedStart == 0 && omitLeadingChars > 0) {
            (clampedStart + omitLeadingChars).coerceIn(clampedStart, clampedEnd)
        } else {
            clampedStart
        }

        val verseStarts = if (showVerseNumbers && segments.isNotEmpty()) {
            segments.associateBy { it.startChar }
        } else {
            emptyMap()
        }

        val rawToRendered = IntArray(raw.length + 1)
        val renderedToRawList = ArrayList<Int>((clampedEnd - effectiveStart).coerceAtLeast(0) + 16)
        val marginBars = ArrayList<MarginBarSpan>()
        var selMinRendered = Int.MAX_VALUE
        var selMaxRendered = -1

        val annotated = buildAnnotatedString {
            var rIdx = 0
            for (i in 0 until effectiveStart) {
                rawToRendered[i] = 0
            }
            for (i in effectiveStart until clampedEnd) {
                val seg = verseStarts[i]
                if (seg != null && seg.segmentIndex == 0) {
                    val label = "${seg.verseNumber}\u00A0"
                    val startPos = length
                    append(label)
                    addStyle(
                        SpanStyle(
                            fontSize = 0.64.em,
                            baselineShift = BaselineShift(0.30f),
                            color = palette.inkMuted,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = BsbFonts.liningNumeralFeatureSettings(fontChoice),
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
            for (i in clampedEnd..raw.length) {
                rawToRendered[i] = rIdx
            }
            renderedToRawList.add(clampedEnd)

            val totalRendered = length
            fun mapPos(rawIdx: Int): Int =
                rawToRendered[rawIdx.coerceIn(effectiveStart, clampedEnd)].coerceIn(0, totalRendered)

            // 1. USX inline spans: wj, nd (LORD/GOD true small caps), add/tl/qs
            // Exact mapping using raw indices so omitLeadingChars (1 or 2) NEVER shifts spans by a character!
            val supportsSmcp = BsbFonts.supportsSmallCapsFeature(fontChoice)
            for (span in inlineSpans) {
                if (span.endChar <= effectiveStart || span.startChar >= clampedEnd) continue
                val clampedSpanStart = maxOf(span.startChar, effectiveStart)
                val clampedSpanEnd = minOf(span.endChar, clampedEnd)
                val s = mapPos(clampedSpanStart)
                val e = mapPos(clampedSpanEnd)
                if (e <= s) continue
                when (span.style) {
                    "wj" -> if (redLetterEnabled) {
                        addStyle(SpanStyle(color = palette.accent), s, e)
                    }
                    "nd" -> {
                        // First letter of LORD/GOD stays full cap ONLY if it was NOT consumed by the drop cap
                        val tailRawStart = if (span.startChar >= effectiveStart) {
                            (span.startChar + 1).coerceAtMost(clampedSpanEnd)
                        } else {
                            effectiveStart
                        }
                        val tailStart = mapPos(tailRawStart)
                        if (e > tailStart) {
                            if (supportsSmcp) {
                                addStyle(
                                    SpanStyle(
                                        fontFeatureSettings = BsbFonts.smallCapsFromCapsFeatureSettings(fontChoice),
                                        letterSpacing = 0.03.em,
                                    ),
                                    tailStart,
                                    e,
                                )
                            } else {
                                // Optical weight compensation on variable-weight Atkinson Hyperlegible Next:
                                // 0.84x size paired with FontWeight.Medium (500) matches surrounding Regular (400) stem weight.
                                addStyle(
                                    SpanStyle(
                                        fontSize = 0.84.em,
                                        fontWeight = FontWeight.Medium,
                                        letterSpacing = 0.05.em,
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

            // 1b. Classical small-caps 2-3 word lead-in immediately following a serif Drop Cap
            if (leadInSmallCaps && supportsSmcp && clampedStart == 0 && effectiveStart < clampedEnd) {
                val maxLeadRaw = (effectiveStart + 24).coerceAtMost(clampedEnd)
                var wordsSeen = 0
                var inWord = false
                var leadRawEnd = effectiveStart
                for (i in effectiveStart until maxLeadRaw) {
                    val ch = raw[i]
                    if (ch in ".,;:!?—–”)\n") {
                        break
                    }
                    if (ch.isWhitespace()) {
                        if (inWord) {
                            wordsSeen++
                            inWord = false
                            if (wordsSeen >= 3) break
                        }
                    } else {
                        inWord = true
                    }
                    leadRawEnd = i + 1
                }
                while (leadRawEnd > effectiveStart && raw[leadRawEnd - 1].isWhitespace()) {
                    leadRawEnd--
                }
                if (leadRawEnd > effectiveStart) {
                    // Split around any `nd` spans so LORD/GOD retains its own c2sc styling cleanly
                    val ndRanges = inlineSpans
                        .filter { it.style == "nd" && it.endChar > effectiveStart && it.startChar < leadRawEnd }
                        .sortedBy { it.startChar }
                    var cursor = effectiveStart
                    val leadStyle = SpanStyle(
                        fontFeatureSettings = BsbFonts.smallCapsFeatureSettings(fontChoice),
                        letterSpacing = 0.04.em,
                    )
                    for (nd in ndRanges) {
                        val segEnd = nd.startChar.coerceIn(cursor, leadRawEnd)
                        if (segEnd > cursor) {
                            val rs = mapPos(cursor)
                            val re = mapPos(segEnd)
                            if (re > rs) addStyle(leadStyle, rs, re)
                        }
                        cursor = nd.endChar.coerceAtLeast(cursor)
                    }
                    if (cursor < leadRawEnd) {
                        val rs = mapPos(cursor)
                        val re = mapPos(leadRawEnd)
                        if (re > rs) addStyle(leadStyle, rs, re)
                    }
                }
            }

            // 2. Automatic matching Hebrew serif fallback (Frank Ruhl Libre) for א-ת (Rule 1)
            var hebStart = -1
            for (i in effectiveStart until clampedEnd) {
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
                val e = mapPos(clampedEnd)
                if (e > s) addStyle(SpanStyle(fontFamily = BsbFonts.frankRuhlHebrew), s, e)
            }

            // 3. Update-safe highlights anchored to verse segments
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
                            val segTokens = AnnotationAnchorResolver.tokenize(segText)
                            if (segTokens.isEmpty()) {
                                null
                            } else {
                                val segWordStart = segmentWordOffset(seg)
                                val segWordEnd = segWordStart + segTokens.lastIndex
                                val overlapsSegment = hl.startWordIdx <= segWordEnd && hl.endWordIdx >= segWordStart
                                when {
                                    overlapsSegment && hl.startWordIdx >= segWordStart && hl.endWordIdx <= segWordEnd -> {
                                        val localS = hl.startWordIdx - segWordStart
                                        val localE = hl.endWordIdx - segWordStart
                                        AnnotationAnchorResolver.resolveCharRange(
                                            verseText = segText,
                                            startWordIdx = localS,
                                            endWordIdx = localE,
                                            prefixQuote = hl.prefixQuote,
                                            exactQuote = hl.exactQuote,
                                            suffixQuote = hl.suffixQuote,
                                            strictQuoteMatch = isMultiSegmentVerse && hl.exactQuote.isNotBlank(),
                                        )
                                    }
                                    overlapsSegment -> {
                                        val localS = (hl.startWordIdx - segWordStart).coerceIn(0, segTokens.lastIndex)
                                        val localE = (hl.endWordIdx - segWordStart).coerceIn(localS, segTokens.lastIndex)
                                        segTokens[localS].startChar until segTokens[localE].endChar
                                    }
                                    else -> null
                                }
                            }
                        } else {
                            0 until segText.length
                        } ?: continue

                        val absStart = (seg.startChar + localRange.first).coerceIn(0, raw.length)
                        val absEnd = (seg.startChar + localRange.last + 1).coerceIn(absStart, raw.length)
                        if (absEnd <= effectiveStart || absStart >= clampedEnd) continue
                        val rs = mapPos(maxOf(absStart, effectiveStart))
                        val re = mapPos(minOf(absEnd, clampedEnd))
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
                                    SpanStyle(background = pigment.wash.copy(alpha = 0.10f)),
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
                        if (seg.endChar <= effectiveStart || seg.startChar >= clampedEnd) continue
                        val s = mapPos(maxOf(seg.startChar, effectiveStart))
                        val e = mapPos(minOf(seg.endChar, clampedEnd))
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
                    if (rawE > effectiveStart && rawS < clampedEnd) {
                        val s = mapPos(maxOf(rawS, effectiveStart))
                        val e = mapPos(minOf(rawE, clampedEnd))
                        if (e > s) {
                            addStyle(SpanStyle(background = palette.selectionBg), s, e)
                            selMinRendered = minOf(selMinRendered, s)
                            selMaxRendered = maxOf(selMaxRendered, e)
                        }
                    }
                } else if (!activeSelection.isMultiVerseOrWholeVerse &&
                    activeSelection.startVerse == activeSelection.endVerse &&
                    segments.isNotEmpty()
                ) {
                    // Single-verse word range that may span multiple poetic blocks (q1 -> q2)
                    for (seg in segments) {
                        if (seg.verseNumber != activeSelection.startVerse) continue
                        val segText = raw.substring(
                            seg.startChar.coerceIn(0, raw.length),
                            seg.endChar.coerceIn(0, raw.length),
                        )
                        val segTokens = AnnotationAnchorResolver.tokenize(segText)
                        if (segTokens.isEmpty()) continue
                        val segWordStart = segmentWordOffset(seg)
                        val segWordEnd = segWordStart + segTokens.lastIndex
                        if (activeSelection.startWordIdx <= segWordEnd && activeSelection.endWordIdx >= segWordStart) {
                            val localS = (activeSelection.startWordIdx - segWordStart).coerceIn(0, segTokens.lastIndex)
                            val localE = (activeSelection.endWordIdx - segWordStart).coerceIn(localS, segTokens.lastIndex)
                            val rawS = seg.startChar + segTokens[localS].startChar
                            val rawE = seg.startChar + segTokens[localE].endChar
                            if (rawE > effectiveStart && rawS < clampedEnd) {
                                val s = mapPos(maxOf(rawS, effectiveStart))
                                val e = mapPos(minOf(rawE, clampedEnd))
                                if (e > s) {
                                    addStyle(SpanStyle(background = palette.selectionBg), s, e)
                                    selMinRendered = minOf(selMinRendered, s)
                                    selMaxRendered = maxOf(selMaxRendered, e)
                                }
                            }
                        }
                    }
                } else if (activeSelection.isMultiVerseOrWholeVerse && segments.isNotEmpty()) {
                    for (seg in segments) {
                        if (seg.verseNumber in activeSelection.startVerse..activeSelection.endVerse) {
                            if (seg.endChar <= effectiveStart || seg.startChar >= clampedEnd) continue
                            val s = mapPos(maxOf(seg.startChar, effectiveStart))
                            val e = mapPos(minOf(seg.endChar, clampedEnd))
                            if (e > s) {
                                addStyle(SpanStyle(background = palette.selectionBg), s, e)
                                selMinRendered = minOf(selMinRendered, s)
                                selMaxRendered = maxOf(selMaxRendered, e)
                            }
                        }
                    }
                }
            }
        }

        val selRange = if (selMaxRendered > selMinRendered) selMinRendered until selMaxRendered else null

        return BuiltBlockText(
            annotated = annotated,
            sliceStart = clampedStart,
            sliceEnd = clampedEnd,
            renderedToRawOffset = renderedToRawList.toIntArray(),
            rawToRenderedOffset = rawToRendered,
            marginBarSpans = marginBars,
            selectionRenderedRange = selRange,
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
