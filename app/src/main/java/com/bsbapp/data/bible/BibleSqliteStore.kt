package com.bsbapp.data.bible

import android.content.Context
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream

data class BookRawBundle(
    val book: BookEntity,
    val chapters: List<ChapterEntity>,
    val blocks: List<BlockEntity>,
    val segments: List<VerseSegmentEntity>,
    val spans: List<InlineSpanEntity>,
    val footnotes: List<FootnoteEntity>,
    val crossRefs: List<CrossRefEntity>,
)

interface BibleStore {
    fun getMeta(): Map<String, String>
    fun getBooksProtestant(): List<BookEntity>
    fun getHeadingsForBook(bookId: Int): List<BlockEntity>
    fun loadBookBundle(bookId: Int): BookRawBundle
    fun getOmittedVerse(bookId: Int, chapterNumber: Int, verseNumber: Int): OmittedVerseEntity?
    fun getVersesInRange(
        bookId: Int,
        startChapter: Int,
        startVerse: Int,
        endChapter: Int,
        endVerse: Int,
        limit: Int = 50,
    ): List<VerseEntity>
    fun getVersesForCrossRefsBatch(
        crossRefs: List<CrossRefEntity>,
        maxVersesPerRef: Int = 20,
    ): Map<Int, List<VerseEntity>>
    fun searchFtsVerses(
        ftsExpr: String,
        testament: String?,
        genre: String?,
        bookId: Int?,
        caseSensitiveGlobPatterns: List<String>,
        limit: Int,
    ): List<SearchHitRow>
    fun searchFtsWindows(
        ftsExpr: String,
        testament: String?,
        genre: String?,
        bookId: Int?,
        caseSensitiveGlobPatterns: List<String>,
        limit: Int,
    ): List<SearchHitRow>
}

/**
 * Direct read-only SQLite store over bundled assets/bsb.db.gzip using BundledSQLiteDriver.
 *
 * - Instantiation performs ZERO disk I/O (safe to construct on Main Thread via Koin).
 * - First-launch gunzip runs lazily inside withConnection() on Dispatchers.IO via atomic rename;
 *   every subsequent cold start verifies the unpacked DB file in < 1ms.
 * - Single-lock loadBookBundle() & batch cross-ref preview loading eliminate lock thrashing.
 * - Case-sensitive FTS5 queries push SQLite GLOB filters before LIMIT to prevent BM25 starvation.
 */
class BibleSqliteStore(context: Context) : BibleStore {

    private val appContext: Context = context.applicationContext
    private val driver = BundledSQLiteDriver()
    private val lock = Any()
    private var connection: SQLiteConnection? = null

    private fun <T> withConnection(block: (SQLiteConnection) -> T): T = synchronized(lock) {
        val conn = connection ?: run {
            val dbFile = ensureInstalled(appContext)
            driver.open(dbFile.absolutePath, SQLITE_OPEN_READONLY).also { connection = it }
        }
        block(conn)
    }

    private inline fun <T> SQLiteConnection.queryList(
        sql: String,
        bind: (SQLiteStatement) -> Unit = {},
        mapRow: (SQLiteStatement) -> T,
    ): List<T> {
        val stmt = prepare(sql)
        return try {
            bind(stmt)
            val result = ArrayList<T>()
            while (stmt.step()) {
                result.add(mapRow(stmt))
            }
            result
        } finally {
            stmt.close()
        }
    }

    private inline fun <T> SQLiteConnection.querySingleOrNull(
        sql: String,
        bind: (SQLiteStatement) -> Unit = {},
        mapRow: (SQLiteStatement) -> T,
    ): T? {
        val stmt = prepare(sql)
        return try {
            bind(stmt)
            if (stmt.step()) mapRow(stmt) else null
        } finally {
            stmt.close()
        }
    }

    override fun getMeta(): Map<String, String> = withConnection { conn ->
        conn.queryList("SELECT meta_key, meta_value FROM db_meta") { s ->
            s.getText(0) to s.getText(1)
        }.toMap()
    }

    override fun getBooksProtestant(): List<BookEntity> = withConnection { conn ->
        conn.queryList(
            """
            SELECT id, code, name, short_name, toc1, toc2, toc3, mt1, mt2,
                   testament, genre, protestant_order, tanakh_order, tanakh_section,
                   chapter_count, verse_count
            FROM books ORDER BY protestant_order ASC
            """.trimIndent()
        ) { readBook(it) }
    }

    override fun getHeadingsForBook(bookId: Int): List<BlockEntity> = withConnection { conn ->
        conn.queryList(
            """
            SELECT id, book_id, chapter_number, block_index, style, text,
                   start_verse, end_verse, continues_from_prev_chapter,
                   is_heading, is_parallel_ref, has_footnotes, has_cross_refs
            FROM blocks WHERE book_id = ? AND is_heading = 1 ORDER BY block_index ASC
            """.trimIndent(),
            bind = { it.bindLong(1, bookId.toLong()) },
        ) { readBlock(it) }
    }

    /**
     * Loads all 7 tables for a book under a single synchronized connection acquisition.
     */
    override fun loadBookBundle(bookId: Int): BookRawBundle = withConnection { conn ->
        val book = conn.querySingleOrNull(
            """
            SELECT id, code, name, short_name, toc1, toc2, toc3, mt1, mt2,
                   testament, genre, protestant_order, tanakh_order, tanakh_section,
                   chapter_count, verse_count
            FROM books WHERE id = ? LIMIT 1
            """.trimIndent(),
            bind = { it.bindLong(1, bookId.toLong()) },
        ) { readBook(it) }
            ?: conn.querySingleOrNull(
                """
                SELECT id, code, name, short_name, toc1, toc2, toc3, mt1, mt2,
                       testament, genre, protestant_order, tanakh_order, tanakh_section,
                       chapter_count, verse_count
                FROM books WHERE id = 1 LIMIT 1
                """.trimIndent()
            ) { readBook(it) }
            ?: error("Scripture database contains no books")

        val bidLong = book.id.toLong()

        val chapters = conn.queryList(
            """
            SELECT id, book_id, chapter_number, verse_count, continues_from_prev, first_block_id
            FROM chapters WHERE book_id = ? ORDER BY chapter_number ASC
            """.trimIndent(),
            bind = { it.bindLong(1, bidLong) },
        ) { s ->
            ChapterEntity(
                id = s.getLong(0).toInt(),
                bookId = s.getLong(1).toInt(),
                chapterNumber = s.getLong(2).toInt(),
                verseCount = s.getLong(3).toInt(),
                continuesFromPrev = s.getLong(4).toInt(),
                firstBlockId = s.getLong(5).toInt(),
            )
        }

        val blocks = conn.queryList(
            """
            SELECT id, book_id, chapter_number, block_index, style, text,
                   start_verse, end_verse, continues_from_prev_chapter,
                   is_heading, is_parallel_ref, has_footnotes, has_cross_refs
            FROM blocks WHERE book_id = ? ORDER BY block_index ASC
            """.trimIndent(),
            bind = { it.bindLong(1, bidLong) },
        ) { readBlock(it) }

        val segments = conn.queryList(
            """
            SELECT id, book_id, chapter_number, verse_number, block_id,
                   segment_index, start_char, end_char
            FROM verse_segments WHERE book_id = ? ORDER BY block_id ASC, segment_index ASC
            """.trimIndent(),
            bind = { it.bindLong(1, bidLong) },
        ) { s ->
            VerseSegmentEntity(
                id = s.getLong(0).toInt(),
                bookId = s.getLong(1).toInt(),
                chapterNumber = s.getLong(2).toInt(),
                verseNumber = s.getLong(3).toInt(),
                blockId = s.getLong(4).toInt(),
                segmentIndex = s.getLong(5).toInt(),
                startChar = s.getLong(6).toInt(),
                endChar = s.getLong(7).toInt(),
            )
        }

        val spans = conn.queryList(
            """
            SELECT s.id, s.block_id, s.verse_number, s.start_char, s.end_char, s.style
            FROM inline_spans s
            INNER JOIN blocks b ON b.id = s.block_id
            WHERE b.book_id = ?
            ORDER BY s.block_id ASC, s.start_char ASC
            """.trimIndent(),
            bind = { it.bindLong(1, bidLong) },
        ) { s ->
            InlineSpanEntity(
                id = s.getLong(0).toInt(),
                blockId = s.getLong(1).toInt(),
                verseNumber = if (s.isNull(2)) null else s.getLong(2).toInt(),
                startChar = s.getLong(3).toInt(),
                endChar = s.getLong(4).toInt(),
                style = s.getText(5),
            )
        }

        val footnotes = conn.queryList(
            """
            SELECT id, book_id, chapter_number, verse_number, block_id,
                   anchor_char, caller, ref_label, body_plain, body_spans_json,
                   omitted_verse_number
            FROM footnotes
            WHERE book_id = ?
            ORDER BY chapter_number ASC, verse_number ASC, id ASC
            """.trimIndent(),
            bind = { it.bindLong(1, bidLong) },
        ) { s ->
            FootnoteEntity(
                id = s.getLong(0).toInt(),
                bookId = s.getLong(1).toInt(),
                chapterNumber = s.getLong(2).toInt(),
                verseNumber = s.getLong(3).toInt(),
                blockId = s.getLong(4).toInt(),
                anchorChar = s.getLong(5).toInt(),
                caller = s.getText(6),
                refLabel = s.getText(7),
                bodyPlain = s.getText(8),
                bodySpansJson = s.getText(9),
                omittedVerseNumber = if (s.isNull(10)) null else s.getLong(10).toInt(),
            )
        }

        val crossRefs = conn.queryList(
            """
            SELECT id, source_book_id, source_chapter, source_verse, source_block_id,
                   source_type, footnote_id, display_text, raw_loc,
                   target_book_id, target_start_chapter, target_start_verse,
                   target_end_chapter, target_end_verse
            FROM cross_refs
            WHERE source_book_id = ?
            ORDER BY source_chapter ASC, source_verse ASC, id ASC
            """.trimIndent(),
            bind = { it.bindLong(1, bidLong) },
        ) { s ->
            CrossRefEntity(
                id = s.getLong(0).toInt(),
                sourceBookId = s.getLong(1).toInt(),
                sourceChapter = s.getLong(2).toInt(),
                sourceVerse = s.getLong(3).toInt(),
                sourceBlockId = s.getLong(4).toInt(),
                sourceType = s.getText(5),
                footnoteId = if (s.isNull(6)) null else s.getLong(6).toInt(),
                displayText = s.getText(7),
                rawLoc = s.getText(8),
                targetBookId = if (s.isNull(9)) null else s.getLong(9).toInt(),
                targetStartChapter = if (s.isNull(10)) null else s.getLong(10).toInt(),
                targetStartVerse = if (s.isNull(11)) null else s.getLong(11).toInt(),
                targetEndChapter = if (s.isNull(12)) null else s.getLong(12).toInt(),
                targetEndVerse = if (s.isNull(13)) null else s.getLong(13).toInt(),
            )
        }

        BookRawBundle(book, chapters, blocks, segments, spans, footnotes, crossRefs)
    }

    override fun getOmittedVerse(bookId: Int, chapterNumber: Int, verseNumber: Int): OmittedVerseEntity? =
        withConnection { conn ->
            conn.querySingleOrNull(
                """
                SELECT id, book_id, chapter_number, verse_number, anchor_verse, footnote_id
                FROM omitted_verses
                WHERE book_id = ? AND chapter_number = ? AND verse_number = ?
                LIMIT 1
                """.trimIndent(),
                bind = {
                    it.bindLong(1, bookId.toLong())
                    it.bindLong(2, chapterNumber.toLong())
                    it.bindLong(3, verseNumber.toLong())
                },
            ) { s ->
                OmittedVerseEntity(
                    id = s.getLong(0).toInt(),
                    bookId = s.getLong(1).toInt(),
                    chapterNumber = s.getLong(2).toInt(),
                    verseNumber = s.getLong(3).toInt(),
                    anchorVerse = s.getLong(4).toInt(),
                    footnoteId = s.getLong(5).toInt(),
                )
            }
        }

    override fun getVersesInRange(
        bookId: Int,
        startChapter: Int,
        startVerse: Int,
        endChapter: Int,
        endVerse: Int,
        limit: Int,
    ): List<VerseEntity> = withConnection { conn ->
        queryVersesInRangeInternal(conn, bookId, startChapter, startVerse, endChapter, endVerse, limit)
    }

    /**
     * Batch-loads verse previews for a list of cross-references under a single lock acquisition.
     */
    override fun getVersesForCrossRefsBatch(
        crossRefs: List<CrossRefEntity>,
        maxVersesPerRef: Int,
    ): Map<Int, List<VerseEntity>> = withConnection { conn ->
        val map = LinkedHashMap<Int, List<VerseEntity>>(crossRefs.size)
        for (xref in crossRefs) {
            val tb = xref.targetBookId
            val sc = xref.targetStartChapter
            val sv = xref.targetStartVerse
            if (tb != null && sc != null && sv != null) {
                map[xref.id] = queryVersesInRangeInternal(
                    conn = conn,
                    bookId = tb,
                    startChapter = sc,
                    startVerse = sv,
                    endChapter = xref.targetEndChapter ?: sc,
                    endVerse = xref.targetEndVerse ?: sv,
                    limit = maxVersesPerRef,
                )
            } else {
                map[xref.id] = emptyList()
            }
        }
        map
    }

    private fun queryVersesInRangeInternal(
        conn: SQLiteConnection,
        bookId: Int,
        startChapter: Int,
        startVerse: Int,
        endChapter: Int,
        endVerse: Int,
        limit: Int,
    ): List<VerseEntity> {
        val startId = VerseId.of(bookId, startChapter, startVerse)
        val endId = VerseId.of(bookId, endChapter, endVerse)
        return conn.queryList(
            """
            SELECT id, book_id, chapter_number, verse_number, first_block_id, text
            FROM verses
            WHERE id BETWEEN ? AND ?
            ORDER BY id ASC
            LIMIT ?
            """.trimIndent(),
            bind = {
                it.bindLong(1, startId.toLong())
                it.bindLong(2, endId.toLong())
                it.bindLong(3, limit.toLong())
            },
        ) { s ->
            VerseEntity(
                id = s.getLong(0).toInt(),
                bookId = s.getLong(1).toInt(),
                chapterNumber = s.getLong(2).toInt(),
                verseNumber = s.getLong(3).toInt(),
                firstBlockId = s.getLong(4).toInt(),
                text = s.getText(5),
            )
        }
    }

    override fun searchFtsVerses(
        ftsExpr: String,
        testament: String?,
        genre: String?,
        bookId: Int?,
        caseSensitiveGlobPatterns: List<String>,
        limit: Int,
    ): List<SearchHitRow> = withConnection { conn ->
        val filters = ArrayList<String>()
        val args = ArrayList<Any>()
        if (testament != null) {
            filters.add("b.testament = ?")
            args.add(testament)
        }
        if (!genre.isNullOrBlank()) {
            filters.add("b.genre = ?")
            args.add(genre)
        }
        if (bookId != null) {
            filters.add("v.book_id = ?")
            args.add(bookId)
        }
        // Push case-sensitive GLOB filter into SQLite BEFORE LIMIT so "Lord" is never starved by "LORD"
        for (glob in caseSensitiveGlobPatterns) {
            filters.add("v.text GLOB ?")
            args.add(glob)
        }
        val whereExtra = if (filters.isEmpty()) "" else " AND " + filters.joinToString(" AND ")
        val sql = """
            SELECT v.book_id, v.chapter_number, v.verse_number, v.verse_number,
                   v.first_block_id, v.text, bm25(verses_fts)
            FROM verses_fts
            INNER JOIN verses v ON v.id = verses_fts.rowid
            INNER JOIN books b ON b.id = v.book_id
            WHERE verses_fts MATCH ?$whereExtra
            ORDER BY bm25(verses_fts) ASC, v.id ASC
            LIMIT ?
        """.trimIndent()
        conn.queryList(
            sql = sql,
            bind = { stmt ->
                var idx = 1
                stmt.bindText(idx++, ftsExpr)
                for (arg in args) {
                    when (arg) {
                        is String -> stmt.bindText(idx++, arg)
                        is Int -> stmt.bindLong(idx++, arg.toLong())
                    }
                }
                stmt.bindLong(idx, limit.toLong())
            },
        ) { s ->
            SearchHitRow(
                bookId = s.getLong(0).toInt(),
                chapterNumber = s.getLong(1).toInt(),
                startVerse = s.getLong(2).toInt(),
                endVerse = s.getLong(3).toInt(),
                firstBlockId = s.getLong(4).toInt(),
                text = s.getText(5),
                rank = s.getDouble(6),
            )
        }
    }

    override fun searchFtsWindows(
        ftsExpr: String,
        testament: String?,
        genre: String?,
        bookId: Int?,
        caseSensitiveGlobPatterns: List<String>,
        limit: Int,
    ): List<SearchHitRow> = withConnection { conn ->
        val filters = ArrayList<String>()
        val args = ArrayList<Any>()
        if (testament != null) {
            filters.add("b.testament = ?")
            args.add(testament)
        }
        if (!genre.isNullOrBlank()) {
            filters.add("b.genre = ?")
            args.add(genre)
        }
        if (bookId != null) {
            filters.add("sw.book_id = ?")
            args.add(bookId)
        }
        for (glob in caseSensitiveGlobPatterns) {
            filters.add("(v1.text || ' ' || COALESCE(v2.text, '')) GLOB ?")
            args.add(glob)
        }
        val whereExtra = if (filters.isEmpty()) "" else " AND " + filters.joinToString(" AND ")
        val sql = """
            SELECT sw.book_id, sw.chapter_number, sw.start_verse, sw.end_verse,
                   sw.first_block_id,
                   (v1.text || ' ' || COALESCE(v2.text, '')),
                   bm25(search_windows_fts)
            FROM search_windows_fts
            INNER JOIN search_windows sw ON sw.id = search_windows_fts.rowid
            INNER JOIN books b ON b.id = sw.book_id
            INNER JOIN verses v1 ON v1.id = (sw.book_id * 1000000 + sw.chapter_number * 1000 + sw.start_verse)
            LEFT JOIN verses v2 ON v2.id = (sw.book_id * 1000000 + sw.chapter_number * 1000 + sw.end_verse)
                                AND sw.end_verse != sw.start_verse
            WHERE search_windows_fts MATCH ?$whereExtra
            ORDER BY bm25(search_windows_fts) ASC, sw.id ASC
            LIMIT ?
        """.trimIndent()
        conn.queryList(
            sql = sql,
            bind = { stmt ->
                var idx = 1
                stmt.bindText(idx++, ftsExpr)
                for (arg in args) {
                    when (arg) {
                        is String -> stmt.bindText(idx++, arg)
                        is Int -> stmt.bindLong(idx++, arg.toLong())
                    }
                }
                stmt.bindLong(idx, limit.toLong())
            },
        ) { s ->
            SearchHitRow(
                bookId = s.getLong(0).toInt(),
                chapterNumber = s.getLong(1).toInt(),
                startVerse = s.getLong(2).toInt(),
                endVerse = s.getLong(3).toInt(),
                firstBlockId = s.getLong(4).toInt(),
                text = s.getText(5),
                rank = s.getDouble(6),
            )
        }
    }

    private fun readBook(s: SQLiteStatement): BookEntity = BookEntity(
        id = s.getLong(0).toInt(),
        code = s.getText(1),
        name = s.getText(2),
        shortName = s.getText(3),
        toc1 = s.getText(4),
        toc2 = s.getText(5),
        toc3 = s.getText(6),
        mt1 = s.getText(7),
        mt2 = s.getText(8),
        testament = s.getText(9),
        genre = s.getText(10),
        protestantOrder = s.getLong(11).toInt(),
        tanakhOrder = s.getLong(12).toInt(),
        tanakhSection = s.getText(13),
        chapterCount = s.getLong(14).toInt(),
        verseCount = s.getLong(15).toInt(),
    )

    private fun readBlock(s: SQLiteStatement): BlockEntity = BlockEntity(
        id = s.getLong(0).toInt(),
        bookId = s.getLong(1).toInt(),
        chapterNumber = s.getLong(2).toInt(),
        blockIndex = s.getLong(3).toInt(),
        style = s.getText(4),
        text = s.getText(5),
        startVerse = if (s.isNull(6)) null else s.getLong(6).toInt(),
        endVerse = if (s.isNull(7)) null else s.getLong(7).toInt(),
        continuesFromPrevChapter = s.getLong(8).toInt(),
        isHeading = s.getLong(9).toInt(),
        isParallelRef = s.getLong(10).toInt(),
        hasFootnotes = s.getLong(11).toInt(),
        hasCrossRefs = s.getLong(12).toInt(),
    )

    companion object {
        const val BUNDLED_DB_VERSION = 2
        private const val GZ_ASSET_NAME = "bsb.db.gzip"
        private const val TARGET_DB_NAME = "bsb_v${BUNDLED_DB_VERSION}.db"

        fun create(context: Context): BibleSqliteStore = BibleSqliteStore(context)

        /**
         * Streams and decompresses assets/bsb.db.gzip once per DB version to internal app storage
         * using atomic rename. Called lazily off the main thread on Dispatchers.IO.
         */
        fun ensureInstalled(context: Context): File {
            val dbFile = context.getDatabasePath(TARGET_DB_NAME)
            if (dbFile.exists() && dbFile.length() > 1_000_000L) {
                return dbFile
            }
            dbFile.parentFile?.mkdirs()
            dbFile.parentFile?.listFiles()?.forEach { existing ->
                if (existing.name.startsWith("bsb_v") && existing.name != TARGET_DB_NAME) {
                    existing.delete()
                }
            }
            val tmpFile = File(dbFile.parentFile, "$TARGET_DB_NAME.tmp")
            if (tmpFile.exists()) tmpFile.delete()
            GZIPInputStream(BufferedInputStream(context.assets.open(GZ_ASSET_NAME), 64 * 1024), 64 * 1024).use { gzIn ->
                FileOutputStream(tmpFile).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = gzIn.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    out.fd.sync()
                }
            }
            if (dbFile.exists()) dbFile.delete()
            check(tmpFile.renameTo(dbFile)) {
                "Failed to unpack bundled scripture database to ${dbFile.absolutePath}"
            }
            return dbFile
        }
    }
}
