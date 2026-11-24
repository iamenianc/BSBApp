package com.bsbapp

import com.bsbapp.data.bible.CrossRefEntity
import com.bsbapp.data.bible.FootnoteEntity
import com.bsbapp.data.bible.SearchHitRow
import com.bsbapp.data.bible.VerseEntity
import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.bible.VerseSegmentEntity
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.repository.FootnoteSpanItem
import com.bsbapp.data.repository.SearchResultItem
import com.bsbapp.data.repository.SearchScopeFilter
import com.bsbapp.data.user.BookProgressEntity
import com.bsbapp.data.user.BookmarkEntity
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.data.user.ReadingHistoryEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BookContentAndBibleRepositoryTest {

    // --- VerseId & UserEntity BBCCCVVV Computed Properties ---

    @Test
    fun verseIdRangeHelpersAndEntityPropertiesDecodeAccurately() {
        assertEquals(1_000_000, VerseId.bookStart(1))
        assertEquals(1_999_999, VerseId.bookEnd(1))
        assertEquals(19_023_000, VerseId.chapterStart(19, 23))
        assertEquals(19_023_999, VerseId.chapterEnd(19, 23))
        assertTrue(VerseId.of(19, 23, 1) in VerseId.chapterStart(19, 23)..VerseId.chapterEnd(19, 23))
        assertFalse(VerseId.of(19, 24, 1) in VerseId.chapterStart(19, 23)..VerseId.chapterEnd(19, 23))

        val hl = HighlightEntity(
            verseId = VerseId.of(45, 8, 1),
            endVerseId = VerseId.of(45, 8, 4),
            startWordIdx = 0, endWordIdx = 10, prefixQuote = "", exactQuote = "Therefore", suffixQuote = "",
            colorKey = "OCHRE", styleKey = "WASH", createdAt = 1L,
        )
        assertEquals(45, hl.bookId)
        assertEquals(8, hl.chapterNumber)
        assertEquals(1, hl.startVerse)
        assertEquals(4, hl.endVerse)

        val note = NoteEntity(
            verseId = VerseId.of(19, 119, 105),
            endVerseId = VerseId.of(19, 119, 106),
            startWordIdx = 0, endWordIdx = 3, prefixQuote = "", exactQuote = "lamp", suffixQuote = "",
            body = "Light", createdAt = 1L, updatedAt = 2L,
        )
        assertEquals(19, note.bookId)
        assertEquals(119, note.chapterNumber)
        assertEquals(105, note.startVerse)
        assertEquals(106, note.endVerse)

        val bm = BookmarkEntity(verseId = VerseId.of(43, 3, 16), label = "John 3:16", createdAt = 1L)
        assertEquals(43, bm.bookId)
        assertEquals(3, bm.chapterNumber)
        assertEquals(16, bm.verseNumber)

        val hist = ReadingHistoryEntity(verseId = VerseId.of(66, 22, 21), visitedAt = 1L)
        assertEquals(66, hist.bookId)
        assertEquals(22, hist.chapterNumber)
        assertEquals(21, hist.verseNumber)

        val prog = BookProgressEntity(bookId = 23, verseId = VerseId.of(23, 53, 5), updatedAt = 1L)
        assertEquals(53, prog.chapterNumber)
        assertEquals(5, prog.verseNumber)
    }

    // --- BookContent Helpers ---

    @Test
    fun firstBlockIndexForWalksBackOverStructuralHeadersRespectingIncludeHeadingsAndParallelRefs() {
        val psa = TestFixtures.book(19, "PSA", "Psalms", "Ps", "OT", "Poetry & Wisdom", 19, 27, "Ketuvim", chapterCount = 2)
        val bPrev = TestFixtures.block(1, 19, 1, 0, "q1", "Prev chapter line", startVerse = 1, endVerse = 1)
        val bR = TestFixtures.block(2, 19, 2, 1, "r", "(Parallel Ref)", startVerse = null, endVerse = null)
        val bMs = TestFixtures.block(3, 19, 2, 2, "ms", "BOOK II", startVerse = null, endVerse = null)
        val bS1 = TestFixtures.block(4, 19, 2, 3, "s1", "A Song of Praise", startVerse = 1, endVerse = 1)
        val bD = TestFixtures.block(5, 19, 2, 4, "d", "A Psalm of David.", startVerse = 1, endVerse = 1)
        val bQa = TestFixtures.block(6, 19, 2, 5, "qa", "א", startVerse = null, endVerse = null)
        val bQ1 = TestFixtures.block(7, 19, 2, 6, "q1", "Sing to the LORD.", startVerse = 1, endVerse = 1)
        val bQ2 = TestFixtures.block(8, 19, 2, 7, "q1", "Bless His name.", startVerse = 2, endVerse = 2)

        val content = BookContent(
            book = psa,
            chapters = emptyList(),
            blocks = listOf(bPrev, bR, bMs, bS1, bD, bQa, bQ1, bQ2),
            segmentsByBlock = mapOf(
                1 to listOf(VerseSegmentEntity(1, 19, 1, 1, 1, 0, 0, bPrev.text.length)),
                7 to listOf(VerseSegmentEntity(2, 19, 2, 1, 7, 0, 0, bQ1.text.length)),
                8 to listOf(VerseSegmentEntity(3, 19, 2, 2, 8, 0, 0, bQ2.text.length)),
            ),
            segmentCountByVerse = mapOf((2 to 1) to 1, (2 to 2) to 1),
            spansByBlock = emptyMap(),
            footnotesByBlock = emptyMap(),
            footnotesByVerse = emptyMap(),
            crossRefsByBlock = emptyMap(),
            crossRefsByVerse = emptyMap(),
            headings = listOf(bS1),
        )

        // When includeHeadings=false, walk-back stops before s1 (lands on d at index 4)
        assertEquals(4, content.firstBlockIndexFor(chapter = 2, verse = 1, includeHeadings = false))
        // When includeHeadings=true, walk-back walks over d, s1, ms and stops at r (lands on ms at index 2)
        assertEquals(2, content.firstBlockIndexFor(chapter = 2, verse = 1, includeHeadings = true))
        // Verse > 1 lands directly on its block (index 7), no walk-back
        assertEquals(7, content.firstBlockIndexFor(chapter = 2, verse = 2, includeHeadings = true))
        // Missing verse falls back to first non-heading non-parallel-ref block in chapter (ms at index 2)
        assertEquals(2, content.firstBlockIndexFor(chapter = 2, verse = 99))
    }

    @Test
    fun bookContentJoinsPoeticWithNewlineProseWithSpaceAndTracksLastContentBlock() = runTest {
        val store = TestFixtures.createRichFakeStore()
        val repo = BibleRepository(store, UnconfinedTestDispatcher(testScheduler))

        val psa = repo.getBookContent(19)
        // Psalm 1:1 spans q1 (202) and q2 (203) -> joined with '\n'
        assertEquals("The LORD is my shepherd;\nI shall not want.", psa.verseText(1, 1))
        // Margin notes anchor on the LAST content block (203, q2), never on s1 heading (201) or first poetic line (202)
        assertEquals(203, psa.lastContentBlockIdByVerse[1 to 1])
        assertEquals(204, psa.lastContentBlockIdByVerse[1 to 2])
        assertEquals(2, psa.maxVerseForChapter(1))
        assertEquals(listOf(202, 203), psa.segmentsForVerse(1, 1).map { it.first.id })

        // Prose multi-block continuation joins with space
        val b1 = TestFixtures.block(1, 1, 1, 0, "p", "First part", startVerse = 1, endVerse = 1)
        val b2 = TestFixtures.block(2, 1, 1, 1, "p", "second part.", startVerse = 1, endVerse = 1)
        val proseContent = BookContent(
            book = store.books.first(),
            chapters = emptyList(),
            blocks = listOf(b1, b2),
            segmentsByBlock = mapOf(
                1 to listOf(VerseSegmentEntity(1, 1, 1, 1, 1, 0, 0, b1.text.length)),
                2 to listOf(VerseSegmentEntity(2, 1, 1, 1, 2, 1, 0, b2.text.length)),
            ),
            segmentCountByVerse = mapOf((1 to 1) to 2),
            spansByBlock = emptyMap(), footnotesByBlock = emptyMap(), footnotesByVerse = emptyMap(),
            crossRefsByBlock = emptyMap(), crossRefsByVerse = emptyMap(), headings = emptyList(),
        )
        assertEquals("First part second part.", proseContent.verseText(1, 1))
        // Missing chapter falls back to 1
        assertEquals(1, proseContent.maxVerseForChapter(99))
    }

    // --- FTS Query, Punctuation & SQLite GLOB Escaping ---

    @Test
    fun ftsQueryAndGlobEscapingHandleEdgeCases() {
        assertNull(BibleRepository.buildFtsQuery(""))
        assertNull(BibleRepository.buildFtsQuery("   "))
        assertNull(BibleRepository.buildFtsQuery("\"\""))
        assertEquals("\"word\"", BibleRepository.buildFtsQuery("  word  "))
        assertEquals("\"love\" \"your\" \"neighbor\"", BibleRepository.buildFtsQuery("love your neighbor"))
        assertEquals("\"in the beginning\" \"God\"*", BibleRepository.buildFtsQuery("“in the beginning” God*"))
        // Single lone asterisk has no prefix core -> safely returns null instead of invalid FTS5 syntax
        assertNull(BibleRepository.buildFtsQuery("*"))

        assertEquals("Paul's \"word\" - dash - em", BibleRepository.normalizePunctuation("Paul’s “word” – dash — em"))

        // SQLite GLOB escapes *, ?, [ and expands apostrophes/quotes/dashes to typographic equivalents
        assertEquals("*LORD*", BibleRepository.toSqliteGlobContains("LORD"))
        assertEquals("*Paul['\u2018\u2019]s*", BibleRepository.toSqliteGlobContains("Paul's"))
        assertEquals("*[*][?][[]test*", BibleRepository.toSqliteGlobContains("*?[test"))
        assertEquals("*a[-\u2013\u2014]b*", BibleRepository.toSqliteGlobContains("a-b"))
        assertEquals("*[\"\u201C\u201D]hi[\"\u201C\u201D]*", BibleRepository.toSqliteGlobContains("\"hi\""))
    }

    @Test
    fun parseFootnoteSpansAndSearchResultReferenceLabel() = runTest {
        val store = TestFixtures.createRichFakeStore()
        val repo = BibleRepository(store, UnconfinedTestDispatcher(testScheduler))

        val validFn = FootnoteEntity(
            1, 1, 1, 1, 101, 0, "+", "1:1", "Plain text",
            """[{"t":"ft","s":"See "},{"t":"ref","s":"John 1:1","refId":7}]""", null,
        )
        val parsed = repo.parseFootnoteSpans(validFn)
        assertEquals(
            listOf(FootnoteSpanItem("ft", "See ", null), FootnoteSpanItem("ref", "John 1:1", 7)),
            parsed,
        )

        val brokenFn = validFn.copy(bodySpansJson = "{not-valid-json")
        assertEquals(listOf(FootnoteSpanItem("ft", "Plain text", null)), repo.parseFootnoteSpans(brokenFn))

        val single = SearchResultItem(1, "Genesis", "Gen", 1, 1, 1, 101, "Text", false)
        assertEquals("Gen 1:1", single.referenceLabel)
        val cross = SearchResultItem(1, "Genesis", "Gen", 1, 1, 2, 101, "Text", true)
        assertEquals("Gen 1:1–2", cross.referenceLabel)
    }

    // --- BibleRepository Caching, Canon Ordering, Jump Resolution, Cross-Refs & Search ---

    @Test
    fun getBooksCachesProtestantAndSortsTanakhOrder() = runTest {
        val store = TestFixtures.createRichFakeStore()
        val repo = BibleRepository(store, UnconfinedTestDispatcher(testScheduler))

        val protestant = repo.getBooks(CanonOrder.PROTESTANT)
        val tanakh = repo.getBooks(CanonOrder.TANAKH)
        assertEquals(1, store.getBooksCallCount) // cached on second call

        // In Protestant order, 2 Chronicles (14) precedes Psalms (19) and Isaiah (23)
        assertTrue(protestant.indexOfFirst { it.code == "2CH" } < protestant.indexOfFirst { it.code == "PSA" })
        // In Tanakh order, Isaiah (12) < Psalms (27) < 2 Chronicles (39)
        assertTrue(tanakh.indexOfFirst { it.code == "ISA" } < tanakh.indexOfFirst { it.code == "PSA" })
        assertTrue(tanakh.indexOfFirst { it.code == "PSA" } < tanakh.indexOfFirst { it.code == "2CH" })

        assertEquals("Psalms", repo.getBookById(19)?.name)
        assertNull(repo.getBookById(999))
    }

    @Test
    fun getBookContentEnforcesSixEntryLruCache() = runTest {
        val store = TestFixtures.createRichFakeStore()
        val repo = BibleRepository(store, UnconfinedTestDispatcher(testScheduler))

        val ids = listOf(1, 14, 19, 23, 40, 43) // 6 books fill cache
        ids.forEach { repo.getBookContent(it) }
        assertEquals(6, store.loadedBundleBookIds.size)

        // Touch book 1 so it becomes MRU; book 14 becomes LRU
        repo.getBookContent(1)
        assertEquals(6, store.loadedBundleBookIds.size)

        // Loading a 7th book evicts LRU (14)
        repo.getBookContent(45)
        assertEquals(7, store.loadedBundleBookIds.size)

        // Book 1 is still cached; book 14 must reload
        repo.getBookContent(1)
        assertEquals(7, store.loadedBundleBookIds.size)
        repo.getBookContent(14)
        assertEquals(8, store.loadedBundleBookIds.size)
    }

    @Test
    fun resolveJumpTargetClampsCoordinatesAndResolvesOmittedVerses() = runTest {
        val store = TestFixtures.createRichFakeStore()
        val repo = BibleRepository(store, UnconfinedTestDispatcher(testScheduler))

        // Omitted verse Matthew 17:21 -> anchor 17:20 + footnote 401
        val omitted = repo.resolveJumpTarget(40, 17, 21)
        assertEquals(40, omitted.bookId)
        assertEquals(17, omitted.chapterNumber)
        assertEquals(20, omitted.verseNumber)
        assertEquals(401, omitted.autoOpenFootnoteId)
        assertEquals(21, omitted.omittedRequestedVerse)

        // Out-of-bounds chapter & verse clamp cleanly (Genesis has 2 chapters in fixture)
        val clamped = repo.resolveJumpTarget(1, 99, -5)
        assertEquals(1, clamped.bookId)
        assertEquals(2, clamped.chapterNumber)
        assertEquals(1, clamped.verseNumber)
        assertNull(clamped.autoOpenFootnoteId)

        // Unknown bookId falls back to first canonical book (Genesis)
        val fallback = repo.resolveJumpTarget(999, 1, 1)
        assertEquals(1, fallback.bookId)
    }

    @Test
    fun getCrossRefPreviewsHandlesEmptyTruncationAndNonCanonicalRefs() = runTest {
        val store = TestFixtures.createRichFakeStore()
        val repo = BibleRepository(store, UnconfinedTestDispatcher(testScheduler))

        assertTrue(repo.getCrossRefPreviews(emptyList()).isEmpty())

        val refCanonical = CrossRefEntity(501, 1, 1, 1, 101, "footnote", 10, "Genesis 1:1–3", "GEN 1:1-3", 1, 1, 1, 1, 3)
        val refNonCanonical = CrossRefEntity(502, 65, 1, 14, 6500, "footnote", null, "1 Enoch 1:9", "", null, null, null, null, null)
        store.versesByCrossRefId[501] = listOf(
            VerseEntity(1_001_001, 1, 1, 1, 101, "v1"),
            VerseEntity(1_001_002, 1, 1, 2, 101, "v2"),
            VerseEntity(1_001_003, 1, 1, 3, 101, "v3"),
        )

        val previews = repo.getCrossRefPreviews(listOf(refCanonical, refNonCanonical), maxVerses = 2)
        assertEquals(2, previews.size)
        assertEquals("Genesis", previews[0].targetBookName)
        assertEquals(2, previews[0].verses.size)
        assertTrue(previews[0].isTruncated)

        assertNull(previews[1].targetBookName)
        assertTrue(previews[1].verses.isEmpty())
        assertFalse(previews[1].isTruncated)
    }

    @Test
    fun searchDeduplicatesVerseAndCrossVerseHitsAppliesCaseSensitivityAndForwardsFilters() = runTest {
        val store = TestFixtures.createRichFakeStore()
        val repo = BibleRepository(store, UnconfinedTestDispatcher(testScheduler))

        // Blank query returns empty without hitting store
        assertTrue(repo.search("   ").isEmpty())
        assertTrue(store.verseSearchCalls.isEmpty())

        store.verseSearchHandler = {
            listOf(
                SearchHitRow(1, 1, 1, 1, 101, "In the beginning\nGod created the LORD’s heavens.", -2.0),
                // Duplicate coordinate should be deduplicated
                SearchHitRow(1, 1, 1, 1, 101, "Duplicate row", -1.9),
                // Wrong case ("lord" instead of "LORD") should be rejected when caseSensitive=true
                SearchHitRow(19, 1, 1, 1, 202, "The lord of the house.", -1.5),
            )
        }
        store.windowSearchHandler = {
            listOf(
                // Already covered by single-verse hit 1:1:1 -> skipped
                SearchHitRow(1, 1, 1, 2, 101, "In the beginning LORD’s heavens.", -1.8),
                // Distinct cross-verse hit -> included
                SearchHitRow(40, 17, 20, 21, 400, "The LORD’s grace\nabounds.", -1.2),
            )
        }

        val hits = repo.search(
            rawQuery = "\"LORD's\"",
            scope = SearchScopeFilter.OT,
            genreFilter = "Pentateuch",
            bookIdFilter = 1,
            caseSensitive = true,
            limit = 50,
        )

        // Verify exact SQL filter forwarding
        val vCall = store.verseSearchCalls.single()
        assertEquals("\"LORD's\"", vCall.ftsExpr)
        assertEquals("OT", vCall.testament)
        assertEquals("Pentateuch", vCall.genre)
        assertEquals(1, vCall.bookId)
        assertEquals(listOf("*LORD['\u2018\u2019]s*"), vCall.globs)

        // Verify newlines cleaned, duplicate skipped, wrong-case filtered out, and cross-verse window appended
        assertEquals(2, hits.size)
        assertEquals("Gen 1:1", hits[0].referenceLabel)
        assertFalse(hits[0].text.contains('\n'))
        assertFalse(hits[0].isCrossVerse)

        assertEquals("Matt 17:20–21", hits[1].referenceLabel)
        assertTrue(hits[1].isCrossVerse)
    }
}
