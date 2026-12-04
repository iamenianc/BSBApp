package com.bsbapp.data.repository

import com.bsbapp.data.bible.BibleStore
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.ChapterEntity
import com.bsbapp.data.bible.CrossRefEntity
import com.bsbapp.data.bible.FootnoteEntity
import com.bsbapp.data.bible.InlineSpanEntity
import com.bsbapp.data.bible.VerseEntity
import com.bsbapp.data.bible.VerseSegmentEntity
import com.bsbapp.data.prefs.CanonOrder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class FootnoteSpanItem(
    val t: String, // "ft", "fqa", "fv", "ref"
    val s: String,
    val refId: Int? = null,
)

data class BookContent(
    val book: BookEntity,
    val chapters: List<ChapterEntity>,
    val blocks: List<BlockEntity>,
    val segmentsByBlock: Map<Int, List<VerseSegmentEntity>>,
    val segmentCountByVerse: Map<Pair<Int, Int>, Int>,
    val spansByBlock: Map<Int, List<InlineSpanEntity>>,
    val footnotesByBlock: Map<Int, List<FootnoteEntity>>,
    val footnotesByVerse: Map<Pair<Int, Int>, List<FootnoteEntity>>,
    val crossRefsByBlock: Map<Int, List<CrossRefEntity>>,
    val crossRefsByVerse: Map<Pair<Int, Int>, List<CrossRefEntity>>,
    val headings: List<BlockEntity>,
) {
    fun firstBlockIndexFor(chapter: Int, verse: Int, includeHeadings: Boolean = false): Int {
        for (i in blocks.indices) {
            val b = blocks[i]
            if (b.chapterNumber != chapter) continue
            val segs = segmentsByBlock[b.id]
            if (segs != null && segs.any { it.verseNumber == verse }) {
                if (verse == 1) {
                    var startIdx = i
                    while (startIdx > 0) {
                        val prev = blocks[startIdx - 1]
                        val isAllowedLeadingStyle = prev.isParallelRef == 0 && (
                            prev.style in setOf("qa", "ms", "mr", "d", "b") ||
                                (includeHeadings && prev.style in setOf("s1", "s2"))
                            )
                        if (prev.chapterNumber == chapter && isAllowedLeadingStyle) {
                            startIdx--
                        } else {
                            break
                        }
                    }
                    return startIdx
                }
                return i
            }
        }
        return blocks.indexOfFirst { it.chapterNumber == chapter && it.isHeading == 0 && it.isParallelRef == 0 }
            .takeIf { it >= 0 }
            ?: blocks.indexOfFirst { it.chapterNumber == chapter }.coerceAtLeast(0)
    }

    /**
     * Maps (chapterNumber, verseNumber, segmentIndex) -> cumulative whole-verse word offset
     * of that segment, so poetic lines (q1/q2/etc.) share a single deterministic word index space.
     */
    val segmentWordOffset: Map<Triple<Int, Int, Int>, Int> by lazy {
        val byVerse = LinkedHashMap<Pair<Int, Int>, MutableList<Pair<BlockEntity, VerseSegmentEntity>>>()
        for (b in blocks) {
            val segs = segmentsByBlock[b.id] ?: continue
            for (seg in segs) {
                byVerse.getOrPut(seg.chapterNumber to seg.verseNumber) { ArrayList() }.add(b to seg)
            }
        }
        val offsets = HashMap<Triple<Int, Int, Int>, Int>(byVerse.size * 2)
        for ((_, list) in byVerse) {
            list.sortBy { it.second.segmentIndex }
            var cumWords = 0
            for ((b, seg) in list) {
                offsets[Triple(seg.chapterNumber, seg.verseNumber, seg.segmentIndex)] = cumWords
                val segText = b.text.substring(
                    seg.startChar.coerceIn(0, b.text.length),
                    seg.endChar.coerceIn(0, b.text.length),
                )
                cumWords += AnnotationAnchorResolver.tokenize(segText).size
            }
        }
        offsets
    }

    fun wordOffsetForSegment(seg: VerseSegmentEntity): Int =
        segmentWordOffset[Triple(seg.chapterNumber, seg.verseNumber, seg.segmentIndex)] ?: 0

    fun segmentsForVerse(chapter: Int, verse: Int): List<Pair<BlockEntity, VerseSegmentEntity>> {
        val result = ArrayList<Pair<BlockEntity, VerseSegmentEntity>>()
        for (b in blocks) {
            if (b.chapterNumber != chapter) continue
            val segs = segmentsByBlock[b.id] ?: continue
            for (seg in segs) {
                if (seg.verseNumber == verse) {
                    result.add(b to seg)
                }
            }
        }
        result.sortBy { it.second.segmentIndex }
        return result
    }

    fun maxVerseForChapter(chapter: Int): Int {
        var maxV = 0
        for (b in blocks) {
            if (b.chapterNumber != chapter) continue
            val ev = b.endVerse ?: b.startVerse ?: continue
            if (ev > maxV) maxV = ev
        }
        return maxV.takeIf { it > 0 }
            ?: chapters.firstOrNull { it.chapterNumber == chapter }?.verseCount?.coerceAtLeast(1)
            ?: 1
    }

    /**
     * Maps (chapterNumber, verseNumber) -> first content block ID containing that verse,
     * so each verse renders at most one unified right-margin indicator even across multi-line poetry.
     */
    val firstContentBlockIdByVerse: Map<Pair<Int, Int>, Int> by lazy {
        val map = HashMap<Pair<Int, Int>, Int>(blocks.size)
        for (b in blocks) {
            if (b.isHeading == 1 || b.isParallelRef == 1 || b.style == "b") continue
            val sv = b.startVerse ?: continue
            val ev = b.endVerse ?: sv
            for (v in sv..ev) {
                map.putIfAbsent(b.chapterNumber to v, b.id)
            }
        }
        map
    }

    /**
     * Maps (chapterNumber, verseNumber) -> last content block ID containing that verse,
     * so inline margin notes attach once below the final poetic line instead of duplicating.
     */
    val lastContentBlockIdByVerse: Map<Pair<Int, Int>, Int> by lazy {
        val map = HashMap<Pair<Int, Int>, Int>(blocks.size)
        for (b in blocks) {
            if (b.isHeading == 1 || b.isParallelRef == 1 || b.style == "b") continue
            val sv = b.startVerse ?: continue
            val ev = b.endVerse ?: sv
            for (v in sv..ev) {
                map[b.chapterNumber to v] = b.id
            }
        }
        map
    }

    fun verseText(chapter: Int, verse: Int): String {
        val sb = StringBuilder()
        var first = true
        for (b in blocks) {
            if (b.chapterNumber != chapter) continue
            val segs = segmentsByBlock[b.id] ?: continue
            for (seg in segs) {
                if (seg.verseNumber == verse) {
                    val piece = b.text.substring(
                        seg.startChar.coerceIn(0, b.text.length),
                        seg.endChar.coerceIn(0, b.text.length),
                    )
                    if (!first) {
                        sb.append(if (b.style in POETRY_STYLES) "\n" else " ")
                    }
                    sb.append(piece)
                    first = false
                }
            }
        }
        return sb.toString()
    }

    companion object {
        private val POETRY_STYLES = setOf("q1", "q2", "qr", "li1", "li2", "d")
    }
}

data class ResolvedJumpTarget(
    val bookId: Int,
    val chapterNumber: Int,
    val verseNumber: Int,
    val autoOpenFootnoteId: Int? = null,
    val omittedRequestedVerse: Int? = null,
)

enum class SearchScopeFilter(val label: String) {
    ALL("All"),
    OT("Old Testament"),
    NT("New Testament"),
}

data class SearchResultItem(
    val bookId: Int,
    val bookName: String,
    val shortName: String,
    val chapterNumber: Int,
    val startVerse: Int,
    val endVerse: Int,
    val firstBlockId: Int,
    val text: String,
    val isCrossVerse: Boolean,
) {
    val referenceLabel: String
        get() = if (endVerse > startVerse) {
            "$shortName $chapterNumber:$startVerse–$endVerse"
        } else {
            "$shortName $chapterNumber:$startVerse"
        }
}

data class CrossRefPreview(
    val crossRef: CrossRefEntity,
    val targetBookName: String?,
    val verses: List<VerseEntity>,
    val totalCount: Int,
    val isTruncated: Boolean = false,
)

class BibleRepository(
    private val store: BibleStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    private val json = Json { ignoreUnknownKeys = true }
    private val cacheMutex = Mutex()
    private val bookCache = object : LinkedHashMap<Int, BookContent>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, BookContent>?): Boolean = size > 6
    }

    @Volatile
    private var cachedBooksProtestant: List<BookEntity>? = null

    @Volatile
    private var cachedBooksById: Map<Int, BookEntity>? = null

    suspend fun getMeta(): Map<String, String> = withContext(ioDispatcher) {
        store.getMeta()
    }

    suspend fun getBooks(order: CanonOrder = CanonOrder.PROTESTANT): List<BookEntity> =
        withContext(ioDispatcher) {
            val protestant = cachedBooksProtestant ?: store.getBooksProtestant().also {
                cachedBooksProtestant = it
                cachedBooksById = it.associateBy { b -> b.id }
            }
            when (order) {
                CanonOrder.PROTESTANT -> protestant
                CanonOrder.TANAKH -> protestant.sortedBy { it.tanakhOrder }
            }
        }

    suspend fun getBookById(bookId: Int): BookEntity? {
        cachedBooksById?.get(bookId)?.let { return it }
        getBooks(CanonOrder.PROTESTANT)
        return cachedBooksById?.get(bookId)
    }

    suspend fun getHeadingsForBook(bookId: Int): List<BlockEntity> = withContext(ioDispatcher) {
        store.getHeadingsForBook(bookId)
    }

    suspend fun getBookContent(bookId: Int): BookContent {
        cacheMutex.withLock {
            bookCache[bookId]?.let { return it }
        }
        // Single IO hop + single synchronized SQLite connection lock for all 7 tables
        val loaded = withContext(ioDispatcher) {
            val bundle = store.loadBookBundle(bookId)
            val segCounts = HashMap<Pair<Int, Int>, Int>()
            for (seg in bundle.segments) {
                val key = seg.chapterNumber to seg.verseNumber
                segCounts[key] = (segCounts[key] ?: 0) + 1
            }

            BookContent(
                book = bundle.book,
                chapters = bundle.chapters,
                blocks = bundle.blocks,
                segmentsByBlock = bundle.segments.groupBy { it.blockId },
                segmentCountByVerse = segCounts,
                spansByBlock = bundle.spans.groupBy { it.blockId },
                footnotesByBlock = bundle.footnotes.groupBy { it.blockId },
                footnotesByVerse = bundle.footnotes.groupBy { it.chapterNumber to it.verseNumber },
                crossRefsByBlock = bundle.crossRefs.groupBy { it.sourceBlockId },
                crossRefsByVerse = bundle.crossRefs.groupBy { it.sourceChapter to it.sourceVerse },
                headings = bundle.blocks.filter { it.isHeading == 1 },
            )
        }
        cacheMutex.withLock {
            bookCache[loaded.book.id] = loaded
        }
        return loaded
    }

    suspend fun resolveJumpTarget(bookId: Int, chapterNumber: Int, verseNumber: Int): ResolvedJumpTarget =
        withContext(ioDispatcher) {
            val book = getBookById(bookId) ?: getBooks().first()
            val clampedCh = chapterNumber.coerceIn(1, book.chapterCount)
            val clampedV = verseNumber.coerceAtLeast(1)
            val omitted = store.getOmittedVerse(book.id, clampedCh, clampedV)
            if (omitted != null) {
                ResolvedJumpTarget(
                    bookId = book.id,
                    chapterNumber = clampedCh,
                    verseNumber = omitted.anchorVerse,
                    autoOpenFootnoteId = omitted.footnoteId,
                    omittedRequestedVerse = clampedV,
                )
            } else {
                ResolvedJumpTarget(
                    bookId = book.id,
                    chapterNumber = clampedCh,
                    verseNumber = clampedV,
                )
            }
        }

    fun parseFootnoteSpans(footnote: FootnoteEntity): List<FootnoteSpanItem> {
        return runCatching {
            json.decodeFromString<List<FootnoteSpanItem>>(footnote.bodySpansJson)
        }.getOrElse {
            listOf(FootnoteSpanItem(t = "ft", s = footnote.bodyPlain))
        }
    }

    /**
     * Batch-fetches inline cross-reference passage previews in a single IO hop + single SQLite lock.
     */
    suspend fun getCrossRefPreviews(crossRefs: List<CrossRefEntity>, maxVerses: Int = 20): List<CrossRefPreview> =
        withContext(ioDispatcher) {
            if (crossRefs.isEmpty()) return@withContext emptyList()
            val booksMap = getBooks(CanonOrder.PROTESTANT).associateBy { it.id }
            val versesByRefId = store.getVersesForCrossRefsBatch(crossRefs, maxVerses + 1)
            crossRefs.map { xref ->
                val fetched = versesByRefId[xref.id].orEmpty()
                val truncated = fetched.size > maxVerses
                val verses = if (truncated) fetched.take(maxVerses) else fetched
                CrossRefPreview(
                    crossRef = xref,
                    targetBookName = xref.targetBookId?.let { booksMap[it]?.name },
                    verses = verses,
                    totalCount = verses.size,
                    isTruncated = truncated,
                )
            }
        }

    suspend fun search(
        rawQuery: String,
        scope: SearchScopeFilter = SearchScopeFilter.ALL,
        genreFilter: String? = null,
        bookIdFilter: Int? = null,
        caseSensitive: Boolean = false,
        limit: Int = 120,
    ): List<SearchResultItem> = withContext(ioDispatcher) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        val ftsExpr = buildFtsQuery(trimmed) ?: return@withContext emptyList()
        val booksMap = getBooks(CanonOrder.PROTESTANT).associateBy { it.id }
        val testamentArg = when (scope) {
            SearchScopeFilter.OT -> "OT"
            SearchScopeFilter.NT -> "NT"
            SearchScopeFilter.ALL -> null
        }

        val rawTerms = if (caseSensitive) extractCaseSensitiveTerms(trimmed) else emptyList()
        // Push exact case-sensitive SQLite GLOB filters BEFORE LIMIT so mixed-case "Lord" is never starved by "LORD"
        val globPatterns = rawTerms.map { toSqliteGlobContains(it) }

        val verseHits = store.searchFtsVerses(
            ftsExpr = ftsExpr,
            testament = testamentArg,
            genre = genreFilter,
            bookId = bookIdFilter,
            caseSensitiveGlobPatterns = globPatterns,
            limit = limit,
        )

        val filteredVerseHits = if (caseSensitive && rawTerms.isNotEmpty()) {
            verseHits.filter { hit -> matchesCaseSensitive(hit.text, rawTerms) }
        } else {
            verseHits
        }

        val results = ArrayList<SearchResultItem>(limit)
        val seenKeys = HashSet<String>()

        for (hit in filteredVerseHits) {
            if (results.size >= limit) break
            val book = booksMap[hit.bookId] ?: continue
            val key = "${hit.bookId}:${hit.chapterNumber}:${hit.startVerse}"
            if (seenKeys.add(key)) {
                results.add(
                    SearchResultItem(
                        bookId = hit.bookId,
                        bookName = book.name,
                        shortName = book.shortName,
                        chapterNumber = hit.chapterNumber,
                        startVerse = hit.startVerse,
                        endVerse = hit.endVerse,
                        firstBlockId = hit.firstBlockId,
                        text = hit.text.replace('\n', ' '),
                        isCrossVerse = false,
                    )
                )
            }
        }

        val isMultiTerm = trimmed.contains(' ') || trimmed.contains('"')
        if (isMultiTerm && results.size < limit) {
            val windowHits = store.searchFtsWindows(
                ftsExpr = ftsExpr,
                testament = testamentArg,
                genre = genreFilter,
                bookId = bookIdFilter,
                caseSensitiveGlobPatterns = globPatterns,
                limit = limit,
            )
            for (hit in windowHits) {
                if (results.size >= limit) break
                val startKey = "${hit.bookId}:${hit.chapterNumber}:${hit.startVerse}"
                val endKey = "${hit.bookId}:${hit.chapterNumber}:${hit.endVerse}"
                if (startKey in seenKeys || endKey in seenKeys) continue
                val cleanText = hit.text.replace('\n', ' ')
                if (caseSensitive && rawTerms.isNotEmpty() && !matchesCaseSensitive(cleanText, rawTerms)) {
                    continue
                }
                val book = booksMap[hit.bookId] ?: continue
                if (seenKeys.add("$startKey-${hit.endVerse}")) {
                    results.add(
                        SearchResultItem(
                            bookId = hit.bookId,
                            bookName = book.name,
                            shortName = book.shortName,
                            chapterNumber = hit.chapterNumber,
                            startVerse = hit.startVerse,
                            endVerse = hit.endVerse,
                            firstBlockId = hit.firstBlockId,
                            text = cleanText,
                            isCrossVerse = hit.endVerse > hit.startVerse,
                        )
                    )
                }
            }
        }

        results
    }

    companion object {
        private val QUOTE_TOKEN_RE = Regex(""""([^"]+)"|(\S+)""")

        fun normalizePunctuation(input: String): String = input
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u2013', '-')
            .replace('\u2014', '-')

        fun buildFtsQuery(rawInput: String): String? {
            val normalized = normalizePunctuation(rawInput).trim()
            if (normalized.isEmpty()) return null

            val clauses = ArrayList<String>()
            for (m in QUOTE_TOKEN_RE.findAll(normalized)) {
                val phrase = m.groupValues[1]
                val word = m.groupValues[2]
                if (phrase.isNotEmpty()) {
                    val safePhrase = phrase.replace("\"", "").trim()
                    if (safePhrase.isNotEmpty()) {
                        clauses.add("\"$safePhrase\"")
                    }
                } else if (word.isNotEmpty()) {
                    val isPrefix = word.endsWith("*") && word.length > 1
                    val core = word.removeSuffix("*").replace("\"", "").trim()
                    if (core.isNotEmpty()) {
                        clauses.add(if (isPrefix) "\"$core\"*" else "\"$core\"")
                    }
                }
            }
            return if (clauses.isEmpty()) null else clauses.joinToString(" ")
        }

        /**
         * Build a SQLite GLOB pattern matching [term] case-sensitively,
         * allowing ASCII apostrophes/quotes/dashes to match BSB typographic punctuation.
         */
        fun toSqliteGlobContains(term: String): String {
            val sb = StringBuilder("*")
            for (ch in term) {
                when (ch) {
                    '*' -> sb.append("[*]")
                    '?' -> sb.append("[?]")
                    '[' -> sb.append("[[]")
                    '\'' -> sb.append("['\u2018\u2019]")
                    '"' -> sb.append("[\"\u201C\u201D]")
                    '-' -> sb.append("[-\u2013\u2014]")
                    else -> sb.append(ch)
                }
            }
            sb.append("*")
            return sb.toString()
        }

        private fun extractCaseSensitiveTerms(rawInput: String): List<String> {
            val normalized = normalizePunctuation(rawInput).trim()
            val terms = ArrayList<String>()
            for (m in QUOTE_TOKEN_RE.findAll(normalized)) {
                val phrase = m.groupValues[1]
                val word = m.groupValues[2]
                if (phrase.isNotEmpty()) {
                    terms.add(phrase.trim())
                } else if (word.isNotEmpty()) {
                    terms.add(word.removeSuffix("*").trim())
                }
            }
            return terms.filter { it.isNotEmpty() }
        }

        private fun matchesCaseSensitive(text: String, terms: List<String>): Boolean {
            val normText = normalizePunctuation(text)
            return terms.all { term ->
                val escaped = Regex.escape(term)
                Regex("""(?<![\p{L}\p{N}])$escaped(?![\p{L}\p{N}])""").containsMatchIn(normText) ||
                    normText.contains(term)
            }
        }
    }
}
