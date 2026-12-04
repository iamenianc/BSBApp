@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.bsbapp.web.data

import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.serialization.json.Json
import org.w3c.fetch.Response
import kotlin.js.Promise

class WebBibleRepository {
    private val json = Json { ignoreUnknownKeys = true }

    private var cachedBooks: List<BookEntity>? = null
    private var cachedBooksById: Map<Int, BookEntity> = emptyMap()
    private val bookCache = mutableMapOf<Int, BookContent>()
    private var cachedSearchVerses: List<SearchVerseRow>? = null

    private suspend fun fetchText(path: String): String {
        val response = window.fetch(path).await<Response>()
        if (!response.ok) {
            error("Failed to fetch $path (HTTP ${response.status})")
        }
        val textPromise: Promise<JsString> = response.text()
        return textPromise.await<JsString>().toString()
    }

    suspend fun getBooks(order: CanonOrder = CanonOrder.PROTESTANT): List<BookEntity> {
        val books = cachedBooks ?: run {
            val raw = fetchText("bible/books.json")
            val parsed = json.decodeFromString<List<BookEntity>>(raw)
            cachedBooks = parsed
            cachedBooksById = parsed.associateBy { it.id }
            parsed
        }
        return when (order) {
            CanonOrder.PROTESTANT -> books
            CanonOrder.TANAKH -> books.sortedBy { it.tanakhOrder }
        }
    }

    suspend fun getBookById(bookId: Int): BookEntity? {
        if (cachedBooksById.isEmpty()) getBooks()
        return cachedBooksById[bookId]
    }

    suspend fun getBookContent(bookId: Int): BookContent {
        bookCache[bookId]?.let { return it }
        val raw = fetchText("bible/books/$bookId.json")
        val bundle = json.decodeFromString<BookBundle>(raw)
        val content = BookContent(
            book = bundle.book,
            chapters = bundle.chapters,
            blocks = bundle.blocks,
            segmentsByBlock = bundle.segments.groupBy { it.blockId },
            spansByBlock = bundle.spans.groupBy { it.blockId },
            footnotesByBlock = bundle.footnotes.groupBy { it.blockId },
            footnotesByVerse = bundle.footnotes.groupBy { it.chapterNumber to it.verseNumber },
            crossRefsByBlock = bundle.crossRefs.groupBy { it.sourceBlockId },
            crossRefsByVerse = bundle.crossRefs.groupBy { it.sourceChapter to it.sourceVerse },
            omittedByVerse = bundle.omittedVerses.associateBy { it.chapterNumber to it.verseNumber },
        )
        bookCache[bookId] = content
        return content
    }

    suspend fun getCrossRefPreviews(crossRefs: List<CrossRefEntity>): List<CrossRefPreview> {
        if (crossRefs.isEmpty()) return emptyList()
        val booksMap = getBooks().associateBy { it.id }
        return crossRefs.mapNotNull { xref ->
            val targetBookId = xref.targetBookId ?: return@mapNotNull null
            val startCh = xref.targetStartChapter ?: return@mapNotNull null
            val startV = xref.targetStartVerse ?: 1
            val endV = (xref.targetEndVerse ?: startV).coerceAtMost(startV + 3)
            val book = booksMap[targetBookId] ?: return@mapNotNull null
            val preview = runCatching {
                val targetContent = getBookContent(targetBookId)
                (startV..endV)
                    .map { v -> targetContent.verseText(startCh, v) }
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
            }.getOrDefault("")
            CrossRefPreview(
                crossRef = xref,
                targetBookName = book.name,
                previewText = preview,
            )
        }
    }

    suspend fun search(
        rawQuery: String,
        scope: SearchScopeFilter = SearchScopeFilter.ALL,
        genreFilter: String? = null,
        bookIdFilter: Int? = null,
        caseSensitive: Boolean = false,
        limit: Int = 150,
    ): List<SearchResultItem> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return emptyList()

        val books = getBooks()
        val booksMap = books.associateBy { it.id }
        val verses = cachedSearchVerses ?: run {
            val raw = fetchText("bible/search_verses.json")
            val parsed = json.decodeFromString<List<SearchVerseRow>>(raw)
            cachedSearchVerses = parsed
            parsed
        }

        val normalizedQuery = normalizePunctuation(trimmed)
        val phrases = extractSearchTerms(normalizedQuery)
        if (phrases.isEmpty()) return emptyList()

        val results = ArrayList<SearchResultItem>(limit.coerceAtMost(150))
        for (row in verses) {
            if (results.size >= limit) break
            if (bookIdFilter != null && row.b != bookIdFilter) continue
            val book = booksMap[row.b] ?: continue
            if (scope == SearchScopeFilter.OT && book.testament != "OT") continue
            if (scope == SearchScopeFilter.NT && book.testament != "NT") continue
            if (genreFilter != null && book.genre != genreFilter) continue

            val normText = normalizePunctuation(row.t)
            val matched = phrases.all { term ->
                normText.contains(term, ignoreCase = !caseSensitive)
            }
            if (matched) {
                results.add(
                    SearchResultItem(
                        bookId = row.b,
                        bookName = book.name,
                        shortName = book.shortName,
                        chapterNumber = row.c,
                        verseNumber = row.v,
                        firstBlockId = row.k,
                        text = row.t.replace('\n', ' '),
                    )
                )
            }
        }
        return results
    }

    suspend fun parseReference(input: String): Triple<Int, Int, Int>? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val books = getBooks()
        val match = REF_REGEX.matchEntire(trimmed) ?: return null
        val bookPart = match.groupValues[1].trim().lowercase().replace(".", "")
        val chapter = match.groupValues[2].toIntOrNull() ?: 1
        val verse = match.groupValues[3].toIntOrNull() ?: 1

        val matchedBook = books.firstOrNull {
            it.name.lowercase() == bookPart ||
                it.shortName.lowercase() == bookPart ||
                it.code.lowercase() == bookPart ||
                it.name.lowercase().startsWith(bookPart)
        } ?: return null

        val clampedChapter = chapter.coerceIn(1, matchedBook.chapterCount)
        return Triple(matchedBook.id, clampedChapter, verse.coerceAtLeast(1))
    }

    companion object {
        private val REF_REGEX = Regex("""^([1-3]?\s*[A-Za-z. ]+?)\s+(\d+)(?:[:.](\d+))?$""")
        private val TERM_REGEX = Regex(""""([^"]+)"|(\S+)""")

        fun normalizePunctuation(input: String): String = input
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u2013', '-')
            .replace('\u2014', '-')

        private fun extractSearchTerms(normalized: String): List<String> {
            val out = mutableListOf<String>()
            for (m in TERM_REGEX.findAll(normalized)) {
                val phrase = m.groupValues[1].trim()
                val word = m.groupValues[2].trim()
                if (phrase.isNotEmpty()) out.add(phrase)
                else if (word.isNotEmpty()) out.add(word.removeSuffix("*"))
            }
            return out.filter { it.isNotEmpty() }
        }
    }
}
