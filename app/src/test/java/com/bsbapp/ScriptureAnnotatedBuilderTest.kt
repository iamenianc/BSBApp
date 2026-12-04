package com.bsbapp

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import com.bsbapp.data.bible.InlineSpanEntity
import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.bible.VerseSegmentEntity
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.ui.reader.ActiveWordSelection
import com.bsbapp.ui.reader.ScriptureAnnotatedBuilder
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.BsbPalettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptureAnnotatedBuilderTest {

    @Test
    fun showVerseNumbersInjectsSuperscriptOnlyOnSegmentZeroAndMapsOffsetsBidirectionally() {
        val text = "In the beginning God created. Now the earth was void."
        val blk = TestFixtures.block(1, 1, 1, 0, "p", text, startVerse = 1, endVerse = 2)
        val segs = listOf(
            VerseSegmentEntity(1, 1, 1, 1, 1, segmentIndex = 0, startChar = 0, endChar = 30),
            VerseSegmentEntity(2, 1, 1, 2, 1, segmentIndex = 0, startChar = 30, endChar = text.length),
        )

        val built = ScriptureAnnotatedBuilder.buildBlockText(
            block = blk,
            segments = segs,
            segmentCountByVerse = mapOf((1 to 1) to 1, (1 to 2) to 1),
            inlineSpans = emptyList(),
            highlights = emptyList(),
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = true,
            showVerseNumbers = true,
            activeSelection = null,
            arrivalHighlightVerse = null,
        )

        // Verse 1 of any chapter NEVER displays a superscript verse number; verse 2+ does
        assertTrue(built.annotated.text.startsWith("In the beginning"))
        assertFalse(built.annotated.text.startsWith("1\u00A0"))
        assertTrue(built.annotated.text.contains("2\u00A0Now the earth"))
        assertTrue(built.annotated.spanStyles.any { it.item.baselineShift == BaselineShift(0.30f) })

        // Raw offset 30 ("N" of "Now") maps after 30 chars of v1 + "2\u00A0" (2) = 32
        val renderedOfV2 = built.renderedOffsetForRaw(30)!!
        assertEquals('N', built.annotated.text[renderedOfV2])
        assertEquals(30, built.rawOffsetFor(renderedOfV2))

        // Poetic continuation segment (segmentIndex = 1) must NOT inject a duplicate verse number
        val poeticLine2 = TestFixtures.block(2, 19, 23, 1, "q2", "He leads me beside quiet waters.", startVerse = 2, endVerse = 2)
        val builtPoetic = ScriptureAnnotatedBuilder.buildBlockText(
            block = poeticLine2,
            segments = listOf(VerseSegmentEntity(3, 19, 23, 2, 2, segmentIndex = 1, startChar = 0, endChar = poeticLine2.text.length)),
            segmentCountByVerse = mapOf((23 to 2) to 2),
            inlineSpans = emptyList(),
            highlights = emptyList(),
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = true,
            showVerseNumbers = true,
            activeSelection = null,
            arrivalHighlightVerse = null,
        )
        assertEquals("He leads me beside quiet waters.", builtPoetic.annotated.text)
    }

    @Test
    fun midParagraphSlicingClipsSpansAppliesMidNdSmallCapsAndRespectsRedLetterToggle() {
        val raw = "Jesus said, “The LORD is faithful.”"
        val blk = TestFixtures.block(1, 40, 5, 0, "p", raw, startVerse = 1, endVerse = 1)
        val spans = listOf(
            InlineSpanEntity(1, 1, 1, startChar = 12, endChar = raw.length, style = "wj"),
            InlineSpanEntity(2, 1, 1, startChar = 17, endChar = 21, style = "nd"), // "LORD"
            InlineSpanEntity(3, 1, 1, startChar = 25, endChar = 33, style = "add"), // "faithful"
        )

        // Slice starts mid-way inside "LORD" (raw index 18 -> "ORD is faithful.”")
        val built = ScriptureAnnotatedBuilder.buildBlockText(
            block = blk,
            segments = emptyList(),
            segmentCountByVerse = emptyMap(),
            inlineSpans = spans,
            highlights = emptyList(),
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = true,
            showVerseNumbers = false,
            activeSelection = null,
            arrivalHighlightVerse = null,
            sliceStart = 18,
            sliceEnd = raw.length,
        )

        assertEquals("ORD is faithful.”", built.annotated.text)
        assertNull(built.renderedOffsetForRaw(5)) // before sliceStart -> null
        assertEquals(0, built.renderedOffsetForRaw(18))

        // Mid-span nd slice applies c2sc from index 0 ("ORD") without skipping 'O'
        val ndSpan = built.annotated.spanStyles.first { it.item.fontFeatureSettings?.contains("c2sc") == true }
        assertEquals("ORD", built.annotated.text.substring(ndSpan.start, ndSpan.end))

        // add span renders italic
        val addSpan = built.annotated.spanStyles.first { it.item.fontStyle == FontStyle.Italic }
        assertEquals("faithful", built.annotated.text.substring(addSpan.start, addSpan.end))

        // wj is suppressed when redLetterEnabled = false
        val noRed = ScriptureAnnotatedBuilder.buildBlockText(
            block = blk,
            segments = emptyList(),
            segmentCountByVerse = emptyMap(),
            inlineSpans = spans,
            highlights = emptyList(),
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = false,
            showVerseNumbers = false,
            activeSelection = null,
            arrivalHighlightVerse = null,
        )
        assertFalse(noRed.annotated.spanStyles.any { it.item.color == BsbPalettes.WarmCream.accent })
    }

    @Test
    fun activeSelectionWithSavedHighlightShowsLiveColorPreviewInsteadOfSelectionBg() {
        val raw = "The LORD is my shepherd."
        val blk = TestFixtures.block(10, 19, 23, 0, "p", raw, startVerse = 1, endVerse = 1)
        val segs = listOf(VerseSegmentEntity(1, 19, 23, 1, 10, 0, 0, raw.length))
        val selection = ActiveWordSelection(
            bookId = 19,
            anchorBlockId = 10,
            chapterNumber = 23,
            startVerse = 1,
            endVerse = 1,
            startWordIdx = 1,
            endWordIdx = 1,
            isMultiVerseOrWholeVerse = false,
            singleBlockRawRange = 4..7,
            exactQuote = "LORD",
            prefixQuote = "The ",
            suffixQuote = " is",
            existingHighlightId = 42L,
            existingHighlightColorKey = "SAGE",
            existingHighlightStyleKey = "WASH",
        )

        val built = ScriptureAnnotatedBuilder.buildBlockText(
            block = blk,
            segments = segs,
            segmentCountByVerse = mapOf((23 to 1) to 1),
            inlineSpans = emptyList(),
            highlights = emptyList(),
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = true,
            showVerseNumbers = false,
            activeSelection = selection,
            arrivalHighlightVerse = null,
        )

        val sageWash = BsbPalettes.WarmCream.highlightFor("SAGE").wash
        assertTrue(built.annotated.spanStyles.any { it.item.background == sageWash })
        assertFalse(built.annotated.spanStyles.any { it.item.background == BsbPalettes.WarmCream.selectionBg })
        assertNotNull(built.selectionRenderedRange)
    }

    @Test
    fun hebrewCharactersReceiveAutomaticFrankRuhlLibreFallback() {
        val blk = TestFixtures.block(1, 19, 119, 0, "qa", "Letter א and ת", startVerse = null, endVerse = null)
        val built = ScriptureAnnotatedBuilder.buildBlockText(
            block = blk,
            segments = emptyList(),
            segmentCountByVerse = emptyMap(),
            inlineSpans = emptyList(),
            highlights = emptyList(),
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = true,
            showVerseNumbers = false,
            activeSelection = null,
            arrivalHighlightVerse = null,
        )
        val hebrewSpans = built.annotated.spanStyles.filter { it.item.fontFamily == BsbFonts.frankRuhlHebrew }
        assertEquals(2, hebrewSpans.size)
        assertEquals("א", built.annotated.text.substring(hebrewSpans[0].start, hebrewSpans[0].end))
        assertEquals("ת", built.annotated.text.substring(hebrewSpans[1].start, hebrewSpans[1].end))
    }

    @Test
    fun highlightsRenderWashUnderlineMarginBarAndActiveSelectionProducesRenderedBounds() {
        val raw = "The LORD is my shepherd; I shall not want."
        val blk = TestFixtures.block(10, 19, 23, 0, "p", raw, startVerse = 1, endVerse = 1)
        val segs = listOf(VerseSegmentEntity(1, 19, 23, 1, 10, 0, 0, raw.length))
        val hls = listOf(
            HighlightEntity(
                id = 1, verseId = VerseId.of(19, 23, 1), endVerseId = VerseId.of(19, 23, 1),
                startWordIdx = 0, endWordIdx = 1, prefixQuote = "", exactQuote = "The LORD", suffixQuote = " is",
                colorKey = "OCHRE", styleKey = "UNDERLINE", createdAt = 1L,
            ),
            HighlightEntity(
                id = 2, verseId = VerseId.of(19, 23, 1), endVerseId = VerseId.of(19, 23, 1),
                startWordIdx = 3, endWordIdx = 4, prefixQuote = "is ", exactQuote = "my shepherd;", suffixQuote = "",
                colorKey = "SAGE", styleKey = "MARGIN_BAR", createdAt = 2L,
            ),
            HighlightEntity(
                id = 3, verseId = VerseId.of(19, 23, 1), endVerseId = VerseId.of(19, 23, 1),
                startWordIdx = 5, endWordIdx = 8, prefixQuote = "", exactQuote = "I shall not want.", suffixQuote = "",
                colorKey = "SLATE", styleKey = "WASH", createdAt = 3L,
            ),
            // Different chapter must be ignored
            HighlightEntity(
                id = 4, verseId = VerseId.of(19, 24, 1), endVerseId = VerseId.of(19, 24, 1),
                startWordIdx = 0, endWordIdx = 1, prefixQuote = "", exactQuote = "The LORD", suffixQuote = "",
                colorKey = "ROSE", styleKey = "MARGIN_BAR", createdAt = 4L,
            ),
        )
        val selection = ActiveWordSelection(
            bookId = 19, anchorBlockId = 10, chapterNumber = 23, startVerse = 1, endVerse = 1,
            startWordIdx = 1, endWordIdx = 1, isMultiVerseOrWholeVerse = false,
            singleBlockRawRange = 4..7, exactQuote = "LORD", prefixQuote = "The ", suffixQuote = " is",
        )

        val built = ScriptureAnnotatedBuilder.buildBlockText(
            block = blk,
            segments = segs,
            segmentCountByVerse = mapOf((23 to 1) to 1),
            inlineSpans = emptyList(),
            highlights = hls,
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = true,
            showVerseNumbers = false,
            activeSelection = selection,
            arrivalHighlightVerse = 23 to 1,
        )

        // Margin bar list contains ONLY chapter 23's MARGIN_BAR highlight
        assertEquals(1, built.marginBarSpans.size)
        assertEquals("SAGE", built.marginBarSpans.single().colorKey)
        assertEquals("my shepherd;", raw.substring(built.marginBarSpans.single().renderedStart, built.marginBarSpans.single().renderedEnd))

        // Underline highlight present
        assertTrue(built.annotated.spanStyles.any {
            it.item.textDecoration == TextDecoration.Underline && it.item.color == BsbPalettes.WarmCream.highlightFor("OCHRE").pen
        })
        // Wash highlight present
        assertTrue(built.annotated.spanStyles.any { it.item.background == BsbPalettes.WarmCream.highlightFor("SLATE").wash })
        // Arrival highlight present
        assertTrue(built.annotated.spanStyles.any { it.item.background == BsbPalettes.WarmCream.accentSubtle })
        // Selection bounds exact ("LORD" = 4 until 8)
        assertEquals(4 until 8, built.selectionRenderedRange)
    }

    @Test
    fun multiVersePartialHighlightRendersWordPreciseBoundsAndStaysBackwardCompatibleWithLegacyWholeVerseRows() {
        val raw = "In the beginning God created. Now the earth was formless."
        val blk = TestFixtures.block(11, 1, 1, 0, "p", raw, startVerse = 1, endVerse = 2)
        val segs = listOf(
            VerseSegmentEntity(1, 1, 1, 1, 11, 0, 0, 30),
            VerseSegmentEntity(2, 1, 1, 2, 11, 0, 30, raw.length),
        )
        // Partial multi-verse highlight: v1 word 3 ("God created.") through v2 word 2 ("Now the earth")
        val partialHl = HighlightEntity(
            id = 10, verseId = VerseId.of(1, 1, 1), endVerseId = VerseId.of(1, 1, 2),
            startWordIdx = 3, endWordIdx = 2, prefixQuote = "", exactQuote = "", suffixQuote = "",
            colorKey = "OCHRE", styleKey = "WASH", createdAt = 1L,
        )
        val builtPartial = ScriptureAnnotatedBuilder.buildBlockText(
            block = blk,
            segments = segs,
            segmentCountByVerse = mapOf((1 to 1) to 1, (1 to 2) to 1),
            inlineSpans = emptyList(),
            highlights = listOf(partialHl),
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = false,
            showVerseNumbers = false,
            activeSelection = null,
            arrivalHighlightVerse = null,
        )
        val washSpans = builtPartial.annotated.spanStyles.filter { it.item.background == BsbPalettes.WarmCream.highlightFor("OCHRE").wash }
        assertEquals(2, washSpans.size)
        assertEquals("God created. ", raw.substring(washSpans[0].start, washSpans[0].end))
        assertEquals("Now the earth", raw.substring(washSpans[1].start, washSpans[1].end))

        // Legacy multi-verse highlight (startWordIdx=0, endWordIdx=999) still highlights 100% of both verses
        val legacyHl = partialHl.copy(id = 11, startWordIdx = 0, endWordIdx = 999)
        val builtLegacy = ScriptureAnnotatedBuilder.buildBlockText(
            block = blk,
            segments = segs,
            segmentCountByVerse = mapOf((1 to 1) to 1, (1 to 2) to 1),
            inlineSpans = emptyList(),
            highlights = listOf(legacyHl),
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = false,
            showVerseNumbers = false,
            activeSelection = null,
            arrivalHighlightVerse = null,
        )
        val legacySpans = builtLegacy.annotated.spanStyles.filter { it.item.background == BsbPalettes.WarmCream.highlightFor("OCHRE").wash }
        assertEquals(2, legacySpans.size)
        assertEquals("In the beginning God created. ", raw.substring(legacySpans[0].start, legacySpans[0].end))
        assertEquals("Now the earth was formless.", raw.substring(legacySpans[1].start, legacySpans[1].end))
    }

    @Test
    fun tappedVerseProducesTrimmedRenderedRangesExcludingSuperscriptNumeral() {
        val text = "In the beginning God created. Now the earth was void."
        val blk = TestFixtures.block(1, 1, 1, 0, "p", text, startVerse = 1, endVerse = 2)
        val segs = listOf(
            VerseSegmentEntity(1, 1, 1, 1, 1, segmentIndex = 0, startChar = 0, endChar = 30),
            VerseSegmentEntity(2, 1, 1, 2, 1, segmentIndex = 0, startChar = 30, endChar = text.length),
        )

        val built = ScriptureAnnotatedBuilder.buildBlockText(
            block = blk,
            segments = segs,
            segmentCountByVerse = mapOf((1 to 1) to 1, (1 to 2) to 1),
            inlineSpans = emptyList(),
            highlights = emptyList(),
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = true,
            showVerseNumbers = true,
            activeSelection = null,
            arrivalHighlightVerse = null,
            tappedVerseNumber = 2,
        )

        assertEquals(1, built.tappedVerseRenderedRanges.size)
        val range = built.tappedVerseRenderedRanges.single()
        assertEquals("Now the earth was void.", built.annotated.text.substring(range.first, range.last + 1))
    }

    @Test
    fun formatPassageForShareHandlesEmptyNumberedVersesFallback() {
        val fallback = ScriptureAnnotatedBuilder.formatPassageForShare(
            bookName = "John",
            chapterNumber = 11,
            startVerse = 35,
            endVerse = 35,
            selectedText = "  Jesus wept.  ",
            numberedVerses = emptyList(),
            format = CopyFormat.WITH_VERSE_NUMBERS,
        )
        assertEquals("[35] Jesus wept.\n— John 11:35 (BSB)", fallback)
    }
}
