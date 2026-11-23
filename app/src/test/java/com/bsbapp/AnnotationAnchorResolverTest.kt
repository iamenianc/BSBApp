package com.bsbapp

import com.bsbapp.data.repository.AnnotationAnchorResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
        org.junit.Assert.assertNull(resolvedLine2)
    }
}
