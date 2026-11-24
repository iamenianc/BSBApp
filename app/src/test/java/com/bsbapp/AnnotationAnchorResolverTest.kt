package com.bsbapp

import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.VerseSegmentEntity
import com.bsbapp.data.repository.AnnotationAnchorResolver
import com.bsbapp.data.repository.BookContent
import com.bsbapp.ui.reader.evaluatePaginationTapZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AnnotationAnchorResolverTest {

    @Test
    fun exactWordCoordinatesResolveDeterministically() {
        val verse = "In the beginning God created the heavens and the earth."
        val anchor = AnnotationAnchorResolver.buildAnchor(verse, startWordIdx = 3, endWordIdx = 6)
        assertEquals("God created the heavens", anchor.exactQuote)

        val resolved = AnnotationAnchorResolver.resolveCharRange(
            verseText = verse,
            startWordIdx = anchor.startWordIdx,
            endWordIdx = anchor.endWordIdx,
            prefixQuote = anchor.prefixQuote,
            exactQuote = anchor.exactQuote,
            suffixQuote = anchor.suffixQuote,
        )
        assertNotNull(resolved)
        assertEquals("God created the heavens", verse.substring(resolved!!))
    }

    @Test
    fun fuzzyReAnchoringSurvivesErrataWordShift() {
        val original = "For God so loved the world that He gave His one and only Son."
        val anchor = AnnotationAnchorResolver.buildAnchor(original, startWordIdx = 3, endWordIdx = 5)
        assertEquals("loved the world", anchor.exactQuote)

        // Simulate an errata update inserting two extra words before the highlighted span
        val updated = "Indeed, truly, for God so loved the world that He gave His one and only Son."
        val resolved = AnnotationAnchorResolver.resolveCharRange(
            verseText = updated,
            startWordIdx = anchor.startWordIdx,
            endWordIdx = anchor.endWordIdx,
            prefixQuote = anchor.prefixQuote,
            exactQuote = anchor.exactQuote,
            suffixQuote = anchor.suffixQuote,
        )
        assertNotNull(resolved)
        assertEquals("loved the world", updated.substring(resolved!!))
    }

    @Test
    fun disambiguatesRepeatedPhrasesUsingPrefixAndSuffix() {
        val verse = "Holy, holy, holy is the LORD God Almighty, who was, and is, and is to come."
        // Anchor second "and is" using prefix/suffix
        val tokens = AnnotationAnchorResolver.tokenize(verse)
        val secondAndIdx = tokens.indexOfLast { it.text == "and" }
        val anchor = AnnotationAnchorResolver.buildAnchor(verse, secondAndIdx, secondAndIdx + 1)
        assertEquals("and is", anchor.exactQuote)

        val shifted = "Truly, $verse"
        val resolved = AnnotationAnchorResolver.resolveCharRange(
            verseText = shifted,
            startWordIdx = anchor.startWordIdx,
            endWordIdx = anchor.endWordIdx,
            prefixQuote = anchor.prefixQuote,
            exactQuote = anchor.exactQuote,
            suffixQuote = anchor.suffixQuote,
        )
        assertNotNull(resolved)
        assertEquals("and is", shifted.substring(resolved!!))
        assertEquals(shifted.lastIndexOf("and is"), resolved.first)
    }

    @Test
    fun strictQuoteMatchPreventsMultiLinePoeticHighlightBleed() {
        val line1 = "The LORD is my shepherd;"
        val line2 = "I shall not want."
        val anchor = AnnotationAnchorResolver.buildAnchor(line1, startWordIdx = 1, endWordIdx = 4)
        assertEquals("LORD is my shepherd;", anchor.exactQuote)

        val resolvedLine1 = AnnotationAnchorResolver.resolveCharRange(
            verseText = line1,
            startWordIdx = anchor.startWordIdx,
            endWordIdx = anchor.endWordIdx,
            prefixQuote = anchor.prefixQuote,
            exactQuote = anchor.exactQuote,
            suffixQuote = anchor.suffixQuote,
            strictQuoteMatch = true,
        )
        assertNotNull(resolvedLine1)
        assertEquals("LORD is my shepherd;", line1.substring(resolvedLine1!!))

        // Sibling poetic line of the same verse MUST return null instead of bleeding words 1..4
        val resolvedLine2 = AnnotationAnchorResolver.resolveCharRange(
            verseText = line2,
            startWordIdx = anchor.startWordIdx,
            endWordIdx = anchor.endWordIdx,
            prefixQuote = anchor.prefixQuote,
            exactQuote = anchor.exactQuote,
            suffixQuote = anchor.suffixQuote,
            strictQuoteMatch = true,
        )
        assertNull(resolvedLine2)
    }

    @Test
    fun unifiedPaginationTapZoneHonorsBezelDeadZoneAndViewportFractions() {
        val vpLeft = 100f
        val vpWidth = 1000f
        val bezel = 48f

        // Outer 48px bezel dead zones on both edges -> null (ignored)
        assertNull(evaluatePaginationTapZone(120f, vpLeft, vpWidth, bezel))
        assertNull(evaluatePaginationTapZone(1080f, vpLeft, vpWidth, bezel))

        // Left zone (bezel .. 22% = 148..319)
        assertEquals(-1, evaluatePaginationTapZone(250f, vpLeft, vpWidth, bezel))
        // Center zone (22% .. 78% = 320..880)
        assertEquals(0, evaluatePaginationTapZone(500f, vpLeft, vpWidth, bezel))
        // Right zone (78% .. 100%-bezel = 881..1052)
        assertEquals(1, evaluatePaginationTapZone(950f, vpLeft, vpWidth, bezel))

        // Disabled right edge (e.g. left page of two-page spread) treats right edge as center
        assertEquals(0, evaluatePaginationTapZone(950f, vpLeft, vpWidth, bezel, allowLeftEdge = true, allowRightEdge = false))
    }

    @Test
    fun poeticLine2WordOffsetsAccumulateAcrossSegments() {
        val q1 = BlockEntity(
            id = 10, bookId = 19, chapterNumber = 23, blockIndex = 0, style = "q1",
            text = "The LORD is my shepherd;", startVerse = 1, endVerse = 1,
            continuesFromPrevChapter = 0, isHeading = 0, isParallelRef = 0, hasFootnotes = 0, hasCrossRefs = 0,
        )
        val q2 = BlockEntity(
            id = 11, bookId = 19, chapterNumber = 23, blockIndex = 1, style = "q2",
            text = "I shall not want.", startVerse = 1, endVerse = 1,
            continuesFromPrevChapter = 0, isHeading = 0, isParallelRef = 0, hasFootnotes = 0, hasCrossRefs = 0,
        )
        val seg1 = VerseSegmentEntity(id = 1, blockId = 10, bookId = 19, chapterNumber = 23, verseNumber = 1, segmentIndex = 0, startChar = 0, endChar = q1.text.length)
        val seg2 = VerseSegmentEntity(id = 2, blockId = 11, bookId = 19, chapterNumber = 23, verseNumber = 1, segmentIndex = 1, startChar = 0, endChar = q2.text.length)
        val book = BookEntity(19, "PSA", "Psalms", "Ps", "Psalms", "Psalms", "Ps", "", "Psalms", "OT", "Poetry", 19, 25, "Ketuvim", 150, 2461)
        val content = BookContent(
            book = book,
            chapters = emptyList(),
            blocks = listOf(q1, q2),
            segmentsByBlock = mapOf(10 to listOf(seg1), 11 to listOf(seg2)),
            segmentCountByVerse = mapOf((23 to 1) to 2),
            spansByBlock = emptyMap(),
            footnotesByBlock = emptyMap(),
            footnotesByVerse = emptyMap(),
            crossRefsByBlock = emptyMap(),
            crossRefsByVerse = emptyMap(),
            headings = emptyList(),
        )

        assertEquals(0, content.wordOffsetForSegment(seg1))
        // q1 has 5 words ("The", "LORD", "is", "my", "shepherd;"), so q2 starts at word index 5
        assertEquals(5, content.wordOffsetForSegment(seg2))
    }
}
