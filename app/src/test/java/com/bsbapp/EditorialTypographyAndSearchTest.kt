package com.bsbapp

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.InlineSpanEntity
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.ui.reader.ScriptureAnnotatedBuilder
import com.bsbapp.ui.reader.computeDropCapWrapLines
import com.bsbapp.ui.reader.isContinuousScrollBook
import com.bsbapp.ui.reader.resolveBookTitleHeader
import com.bsbapp.ui.search.highlightMatches
import com.bsbapp.ui.theme.BsbPalettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorialTypographyAndSearchTest {

    private fun book(
        code: String,
        name: String,
        mt1: String = "",
        mt2: String = "",
        genre: String = "Narrative",
    ) = BookEntity(
        id = 1,
        code = code,
        name = name,
        shortName = name.take(4),
        toc1 = name,
        toc2 = name,
        toc3 = code,
        mt1 = mt1,
        mt2 = mt2,
        testament = "NT",
        genre = genre,
        protestantOrder = 1,
        tanakhOrder = 1,
        tanakhSection = "New Testament",
        chapterCount = 3,
        verseCount = 61,
    )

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
            leadInSmallCaps = true,
        )
        assertEquals("ORD, hear my prayer.”", built.annotated.text)
        val ndSpan = built.annotated.spanStyles.firstOrNull {
            it.item.fontFeatureSettings?.contains("c2sc") == true
        }
        assertTrue("Expected c2sc small-caps span on remaining 'ORD'", ndSpan != null)
        assertEquals("ORD", built.annotated.text.substring(ndSpan!!.start, ndSpan.end))

        val wjSpan = built.annotated.spanStyles.firstOrNull { it.item.color == BsbPalettes.WarmCream.accent }
        assertTrue("Expected wj red-letter span across remaining quote", wjSpan != null)
        assertEquals(0, wjSpan!!.start)
        assertEquals(built.annotated.text.length, wjSpan.end)
    }

    @Test
    fun resolveBookTitleHeaderHandlesAllCanonicalPatterns() {
        val twoPeter = resolveBookTitleHeader(book("2PE", "2 Peter", mt1 = "Peter", mt2 = "The Second Letter of"))
        assertEquals("The Second Letter of", twoPeter.eyebrow)
        assertEquals("Peter", twoPeter.mainTitle)

        val matthew = resolveBookTitleHeader(book("MAT", "Matthew", mt1 = "Matthew", mt2 = "The Gospel According to"))
        assertEquals("The Gospel According to", matthew.eyebrow)
        assertEquals("Matthew", matthew.mainTitle)

        val oneSam = resolveBookTitleHeader(book("1SA", "1 Samuel", mt1 = "Samuel", mt2 = "1"))
        assertNull(oneSam.eyebrow)
        assertEquals("1 Samuel", oneSam.mainTitle)

        val twoChr = resolveBookTitleHeader(book("2CH", "2 Chronicles", mt1 = "Chronicles", mt2 = "2"))
        assertNull(twoChr.eyebrow)
        assertEquals("2 Chronicles", twoChr.mainTitle)

        val acts = resolveBookTitleHeader(book("ACT", "Acts", mt1 = "Acts", mt2 = "The Acts of the Apostles"))
        assertNull(acts.eyebrow)
        assertEquals("The Acts of the Apostles", acts.mainTitle)

        val rev = resolveBookTitleHeader(book("REV", "Revelation", mt1 = "Revelation", mt2 = "The Revelation to John"))
        assertNull(rev.eyebrow)
        assertEquals("The Revelation to John", rev.mainTitle)

        val sng = resolveBookTitleHeader(book("SNG", "Song of Solomon", mt1 = "Song of Songs", mt2 = "The Song of Solomon, or"))
        assertEquals("The Song of Solomon, or", sng.eyebrow)
        assertEquals("Song of Songs", sng.mainTitle)

        val ecc = resolveBookTitleHeader(book("ECC", "Ecclesiastes", mt1 = "Ecclesiastes", mt2 = "The Preacher, or"))
        assertEquals("The Preacher, or", ecc.eyebrow)
        assertEquals("Ecclesiastes", ecc.mainTitle)

        val gen = resolveBookTitleHeader(book("GEN", "Genesis", mt1 = "", mt2 = "Genesis"))
        assertNull(gen.eyebrow)
        assertEquals("Genesis", gen.mainTitle)

        val psa = resolveBookTitleHeader(book("PSA", "Psalms", mt1 = "", mt2 = "Psalm"))
        assertNull(psa.eyebrow)
        assertEquals("Psalms", psa.mainTitle)
    }

    @Test
    fun atkinsonSmallCapsAppliesOpticalWeightCompensationWhileSerifsUseC2sc() {
        val raw = "The LORD is my shepherd."
        val block = BlockEntity(
            id = 2, bookId = 19, chapterNumber = 23, blockIndex = 1, style = "p",
            text = raw, startVerse = 1, endVerse = 1, continuesFromPrevChapter = 0,
            isHeading = 0, isParallelRef = 0, hasFootnotes = 0, hasCrossRefs = 0,
        )
        val spans = listOf(InlineSpanEntity(id = 1, blockId = 2, verseNumber = 1, startChar = 4, endChar = 8, style = "nd"))

        val atkinson = ScriptureAnnotatedBuilder.buildBlockText(
            block = block, segments = emptyList(), segmentCountByVerse = emptyMap(),
            inlineSpans = spans, highlights = emptyList(), palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.ATKINSON_HYPERLEGIBLE, redLetterEnabled = true,
            showVerseNumbers = false, activeSelection = null, arrivalHighlightVerse = null,
        )
        val atkTail = atkinson.annotated.spanStyles.firstOrNull {
            it.item.fontWeight == FontWeight.Medium && it.item.fontSize == 0.84.em
        }
        assertTrue("Expected Atkinson optical weight compensation (Medium + 0.84em) on 'ORD'", atkTail != null)
        assertEquals("ORD", atkinson.annotated.text.substring(atkTail!!.start, atkTail.end))

        val garamond = ScriptureAnnotatedBuilder.buildBlockText(
            block = block, segments = emptyList(), segmentCountByVerse = emptyMap(),
            inlineSpans = spans, highlights = emptyList(), palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.EB_GARAMOND, redLetterEnabled = true,
            showVerseNumbers = false, activeSelection = null, arrivalHighlightVerse = null,
        )
        val garTail = garamond.annotated.spanStyles.firstOrNull {
            it.item.fontFeatureSettings == "c2sc, kern, liga"
        }
        assertTrue("Expected EB Garamond 'c2sc, kern, liga' on 'ORD'", garTail != null)
        assertEquals("ORD", garamond.annotated.text.substring(garTail!!.start, garTail.end))
    }

    @Test
    fun dropCapSmallCapsLeadInAppliesToSerifsAndSkipsAtkinson() {
        val raw = "Simon Peter, a servant and apostle of Jesus Christ,"
        val block = BlockEntity(
            id = 3, bookId = 61, chapterNumber = 1, blockIndex = 1, style = "p",
            text = raw, startVerse = 1, endVerse = 1, continuesFromPrevChapter = 0,
            isHeading = 0, isParallelRef = 0, hasFootnotes = 0, hasCrossRefs = 0,
        )
        val serif = ScriptureAnnotatedBuilder.buildBlockText(
            block = block, segments = emptyList(), segmentCountByVerse = emptyMap(),
            inlineSpans = emptyList(), highlights = emptyList(), palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA, redLetterEnabled = true, showVerseNumbers = false,
            activeSelection = null, arrivalHighlightVerse = null,
            omitLeadingChars = 1, leadInSmallCaps = true,
        )
        val smcp = serif.annotated.spanStyles.firstOrNull { it.item.fontFeatureSettings == "smcp, kern, liga" }
        assertTrue("Expected small-caps lead-in on Literata", smcp != null)
        assertEquals("imon Peter", serif.annotated.text.substring(smcp!!.start, smcp.end))

        val atk = ScriptureAnnotatedBuilder.buildBlockText(
            block = block, segments = emptyList(), segmentCountByVerse = emptyMap(),
            inlineSpans = emptyList(), highlights = emptyList(), palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.ATKINSON_HYPERLEGIBLE, redLetterEnabled = true, showVerseNumbers = false,
            activeSelection = null, arrivalHighlightVerse = null,
            omitLeadingChars = 1, leadInSmallCaps = true,
        )
        assertTrue("Atkinson should not emit smcp lead-in span", atk.annotated.spanStyles.none { it.item.fontFeatureSettings?.contains("smcp") == true })
    }

    @Test
    fun dynamicDropCapWrapLinesHandlesTightLeadingAndDescenders() {
        assertEquals(2, computeDropCapWrapLines(useDropCap = true, lineHeightMultiplier = 1.58f, initialChar = "S"))
        assertEquals(3, computeDropCapWrapLines(useDropCap = true, lineHeightMultiplier = 1.25f, initialChar = "S"))
        assertEquals(3, computeDropCapWrapLines(useDropCap = true, lineHeightMultiplier = 1.58f, initialChar = "J"))
        assertEquals(3, computeDropCapWrapLines(useDropCap = true, lineHeightMultiplier = 1.58f, initialChar = "Q"))
        assertEquals(2, computeDropCapWrapLines(useDropCap = false, lineHeightMultiplier = 1.20f, initialChar = null))
    }

    @Test
    fun continuousScrollExceptionMatchesPoetryWisdomAndLamentations() {
        assertTrue(isContinuousScrollBook(book("JOB", "Job", genre = "Poetry & Wisdom")))
        assertTrue(isContinuousScrollBook(book("PSA", "Psalms", genre = "Poetry & Wisdom")))
        assertTrue(isContinuousScrollBook(book("PRO", "Proverbs", genre = "Poetry & Wisdom")))
        assertTrue(isContinuousScrollBook(book("ECC", "Ecclesiastes", genre = "Poetry & Wisdom")))
        assertTrue(isContinuousScrollBook(book("SNG", "Song of Solomon", genre = "Poetry & Wisdom")))
        assertTrue(isContinuousScrollBook(book("LAM", "Lamentations", genre = "Major Prophets")))

        assertFalse(isContinuousScrollBook(book("GEN", "Genesis", genre = "Law")))
        assertFalse(isContinuousScrollBook(book("2PE", "2 Peter", genre = "General Epistles")))
        assertFalse(isContinuousScrollBook(book("MAT", "Matthew", genre = "Gospels")))
        assertFalse(isContinuousScrollBook(book("ROM", "Romans", genre = "Pauline Epistles")))
        assertFalse(isContinuousScrollBook(book("ISA", "Isaiah", genre = "Major Prophets")))
    }

    @Test
    fun onInkAccentMeetsWcagAaaContrastAcrossAllSixPalettes() {
        fun contrastRatio(a: Color, b: Color): Float {
            val l1 = maxOf(a.luminance(), b.luminance())
            val l2 = minOf(a.luminance(), b.luminance())
            return (l1 + 0.05f) / (l2 + 0.05f)
        }
        for (theme in ReadingTheme.entries) {
            val p = BsbPalettes.forTheme(theme)
            val ratio = contrastRatio(p.onInkAccent, p.ink)
            assertTrue("Expected >= 7.0:1 WCAG AAA contrast for ${theme.name} onInkAccent on ink, got $ratio", ratio >= 7.0f)
        }
    }
}
