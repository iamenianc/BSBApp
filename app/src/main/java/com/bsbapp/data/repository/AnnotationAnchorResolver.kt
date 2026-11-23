package com.bsbapp.data.repository

/**
 * Update-safe word-coordinate and text-quote anchor engine (Design Rule 17).
 *
 * Stores annotations relative to immutable verse-relative word indices
 * (bookId, chapter, verse, startWordIdx, endWordIdx) paired with a short
 * (prefix, exact, suffix) text quote so annotations deterministically re-anchor
 * even if a future bsb.db errata update shifts text slightly.
 */
data class WordToken(
    val wordIndex: Int,
    val startChar: Int,
    val endChar: Int,
    val text: String,
)

data class WordAnchorQuote(
    val startWordIdx: Int,
    val endWordIdx: Int,
    val prefixQuote: String,
    val exactQuote: String,
    val suffixQuote: String,
)

object AnnotationAnchorResolver {

    private val WORD_REGEX = Regex("""\S+""")

    fun tokenize(text: String): List<WordToken> {
        val result = ArrayList<WordToken>()
        var idx = 0
        for (match in WORD_REGEX.findAll(text)) {
            result.add(
                WordToken(
                    wordIndex = idx++,
                    startChar = match.range.first,
                    endChar = match.range.last + 1,
                    text = match.value,
                )
            )
        }
        return result
    }

    /**
     * Find the word token under or nearest to [charOffset] inside [text].
     */
    fun findWordAtChar(text: String, charOffset: Int): WordToken? {
        val tokens = tokenize(text)
        if (tokens.isEmpty()) return null
        val clamped = charOffset.coerceIn(0, text.length)
        tokens.firstOrNull { clamped in it.startChar..it.endChar }?.let { return it }
        return tokens.minByOrNull { token ->
            when {
                clamped < token.startChar -> token.startChar - clamped
                clamped > token.endChar -> clamped - token.endChar
                else -> 0
            }
        }
    }

    /**
     * Build a canonical, update-safe anchor from a word range inside [verseText].
     */
    fun buildAnchor(verseText: String, startWordIdx: Int, endWordIdx: Int): WordAnchorQuote {
        val tokens = tokenize(verseText)
        if (tokens.isEmpty()) {
            return WordAnchorQuote(0, 0, "", "", "")
        }
        val sIdx = startWordIdx.coerceIn(0, tokens.lastIndex)
        val eIdx = endWordIdx.coerceIn(sIdx, tokens.lastIndex)
        val startChar = tokens[sIdx].startChar
        val endChar = tokens[eIdx].endChar
        val exact = verseText.substring(startChar, endChar)
        val prefix = verseText.substring((startChar - 24).coerceAtLeast(0), startChar)
        val suffix = verseText.substring(endChar, (endChar + 24).coerceAtMost(verseText.length))
        return WordAnchorQuote(
            startWordIdx = sIdx,
            endWordIdx = eIdx,
            prefixQuote = prefix,
            exactQuote = exact,
            suffixQuote = suffix,
        )
    }

    /**
     * Resolve an annotation anchor against current [verseText], returning the exact
     * IntRange (startChar until endChar) inside [verseText].
     *
     * When [strictQuoteMatch] is true (used for multi-block poetic verses so a highlight
     * on poetic line 1 never bleeds onto sibling poetic line 2), returns null if [exactQuote]
     * does not match anywhere inside [verseText].
     */
    fun resolveCharRange(
        verseText: String,
        startWordIdx: Int,
        endWordIdx: Int,
        prefixQuote: String,
        exactQuote: String,
        suffixQuote: String,
        strictQuoteMatch: Boolean = false,
    ): IntRange? {
        if (verseText.isEmpty()) return null
        val tokens = tokenize(verseText)
        if (tokens.isEmpty()) return null

        val sClamped = startWordIdx.coerceIn(0, tokens.lastIndex)
        val eClamped = endWordIdx.coerceIn(sClamped, tokens.lastIndex)
        val directStart = tokens[sClamped].startChar
        val directEnd = tokens[eClamped].endChar
        val directText = verseText.substring(directStart, directEnd)

        if (exactQuote.isEmpty() || normalizeCompare(directText) == normalizeCompare(exactQuote)) {
            return directStart until directEnd
        }

        // Deterministic fuzzy re-anchoring via exact quote + surrounding context scoring
        val candidates = ArrayList<Int>()
        var searchFrom = 0
        while (searchFrom < verseText.length) {
            val found = verseText.indexOf(exactQuote, startIndex = searchFrom, ignoreCase = true)
            if (found < 0) break
            candidates.add(found)
            searchFrom = found + 1
        }
        if (candidates.isNotEmpty()) {
            val best = candidates.maxByOrNull { pos ->
                var score = 0
                if (prefixQuote.isNotEmpty()) {
                    val actualPre = verseText.substring((pos - prefixQuote.length).coerceAtLeast(0), pos)
                    score += commonSuffixLen(actualPre, prefixQuote)
                }
                if (suffixQuote.isNotEmpty()) {
                    val endPos = (pos + exactQuote.length).coerceAtMost(verseText.length)
                    val actualSuf = verseText.substring(endPos, (endPos + suffixQuote.length).coerceAtMost(verseText.length))
                    score += commonPrefixLen(actualSuf, suffixQuote)
                }
                score
            } ?: candidates.first()
            return best until (best + exactQuote.length).coerceAtMost(verseText.length)
        }

        // Token-level subsequence match fallback
        val qTokens = tokenize(exactQuote).map { normalizeCompare(it.text) }.filter { it.isNotEmpty() }
        if (qTokens.isNotEmpty() && qTokens.size <= tokens.size) {
            for (i in 0..(tokens.size - qTokens.size)) {
                var matched = true
                for (j in qTokens.indices) {
                    if (normalizeCompare(tokens[i + j].text) != qTokens[j]) {
                        matched = false
                        break
                    }
                }
                if (matched) {
                    return tokens[i].startChar until tokens[i + qTokens.size - 1].endChar
                }
            }
        }

        return if (strictQuoteMatch) null else (directStart until directEnd)
    }

    private fun normalizeCompare(s: String): String =
        s.lowercase()
            .replace('\u2019', '\'')
            .replace('\u2018', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace(Regex("""[^\p{L}\p{N}\s]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun commonPrefixLen(a: String, b: String): Int {
        val len = minOf(a.length, b.length)
        var i = 0
        while (i < len && a[i].equals(b[i], ignoreCase = true)) i++
        return i
    }

    private fun commonSuffixLen(a: String, b: String): Int {
        val len = minOf(a.length, b.length)
        var i = 0
        while (i < len && a[a.length - 1 - i].equals(b[b.length - 1 - i], ignoreCase = true)) i++
        return i
    }
}
