package com.bsbapp

import androidx.compose.ui.graphics.Color
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.InlineSpanEntity
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.ui.reader.ScriptureAnnotatedBuilder
import com.bsbapp.ui.search.highlightMatches
import com.bsbapp.ui.theme.BsbPalettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorialTypographyAndSearchTest {

    @Test
    fun highlightMatchesRespectsWordBoundariesAndCurlyPunctuation() {
        val text = "In that season Paul’s son left the prison with reason."
        val res = highlightMatches(
            text = text,
            query = "son",
            caseSensitive = false,
            accentColor = Color.Red,
            bgColor = Color.Yellow,
        )
        assertEquals("Only whole word 'son' should be highlighted, not season/prison/reason", 1, res.spanStyles.size)
        val span = res.spanStyles.first()
        assertEquals("son", text.substring(span.start, span.end))

        // Curly apostrophe normalization keeps exact indices in original text
        val apos = highlightMatches(
            text = text,
            query = "Paul's",
            caseSensitive = false,
            accentColor = Color.Red,
            bgColor = Color.Yellow,
        )
        assertEquals(1, apos.spanStyles.size)
        assertEquals("Paul’s", text.substring(apos.spanStyles[0].start, apos.spanStyles[0].end))
    }

    @Test
    fun dropCapWithLeadingQuotePreservesExactNdSmallCapsAndWjOffsets() {
        val raw = "“LORD, hear my prayer.”"
        val block = BlockEntity(
            id = 1,
            bookId = 19,
            chapterNumber = 1,
            blockIndex = 1,
            style = "p",
            text = raw,
            startVerse = 1,
            endVerse = 1,
            continuesFromPrevChapter = 0,
            isHeading = 0,
            isParallelRef = 0,
            hasFootnotes = 0,
            hasCrossRefs = 0,
        )
        // "LORD" is at raw indices 1..5, full quote is wj 0..raw.length
        val spans = listOf(
            InlineSpanEntity(id = 1, blockId = 1, verseNumber = 1, startChar = 0, endChar = raw.length, style = "wj"),
            InlineSpanEntity(id = 2, blockId = 1, verseNumber = 1, startChar = 1, endChar = 5, style = "nd"),
        )
        // Drop cap consumes "“L" (2 chars), leaving "ORD, hear my prayer.”"
        val built = ScriptureAnnotatedBuilder.buildBlockText(
            block = block,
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
            omitLeadingChars = 2,
        )
        assertEquals("ORD, hear my prayer.”", built.annotated.text)
        val ndSpan = built.annotated.spanStyles.firstOrNull { it.item.fontFeatureSettings == "c2sc" }
        assertTrue("Expected c2sc small-caps span on remaining 'ORD'", ndSpan != null)
        assertEquals("ORD", built.annotated.text.substring(ndSpan!!.start, ndSpan.end))

        val wjSpan = built.annotated.spanStyles.firstOrNull { it.item.color == BsbPalettes.WarmCream.accent }
        assertTrue("Expected wj red-letter span across remaining quote", wjSpan != null)
        assertEquals(0, wjSpan!!.start)
        assertEquals(built.annotated.text.length, wjSpan.end)
    }
}
