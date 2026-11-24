package com.bsbapp.data.repository

import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.prefs.ReaderPreferencesRepository
import com.bsbapp.data.prefs.ReaderSettingsSnapshot
import com.bsbapp.data.user.BookProgressEntity
import com.bsbapp.data.user.BookmarkEntity
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.data.user.ReadingHistoryEntity
import com.bsbapp.data.user.RibbonEntity
import com.bsbapp.data.user.UserDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class BsbBackupArchive(
    val formatVersion: Int = 2,
    val appVersion: String = "1.0.0",
    val exportedAtMillis: Long,
    val ribbons: List<RibbonEntity>,
    val highlights: List<HighlightEntity>,
    val notes: List<NoteEntity>,
    val bookmarks: List<BookmarkEntity>,
    val history: List<ReadingHistoryEntity>,
    val bookProgress: List<BookProgressEntity> = emptyList(),
    val settings: ReaderSettingsSnapshot? = null,
)

class UserDataRepository(private val dao: UserDao) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val ribbonsFlow: Flow<List<RibbonEntity>> = dao.observeRibbons()
    val allHighlightsFlow: Flow<List<HighlightEntity>> = dao.observeAllHighlights()
    val allNotesFlow: Flow<List<NoteEntity>> = dao.observeAllNotes()
    val allBookmarksFlow: Flow<List<BookmarkEntity>> = dao.observeAllBookmarks()
    val historyFlow: Flow<List<ReadingHistoryEntity>> = dao.observeHistory()
    val bookProgressFlow: Flow<List<BookProgressEntity>> = dao.observeBookProgress()

    fun observeHighlightsForBook(bookId: Int): Flow<List<HighlightEntity>> =
        dao.observeHighlightsInRange(VerseId.bookStart(bookId), VerseId.bookEnd(bookId))

    fun observeNotesForBook(bookId: Int): Flow<List<NoteEntity>> =
        dao.observeNotesInRange(VerseId.bookStart(bookId), VerseId.bookEnd(bookId))

    suspend fun ensureDefaultRibbons() = withContext(Dispatchers.IO) {
        if (dao.getAllRibbons().isEmpty()) {
            val now = System.currentTimeMillis()
            dao.insertRibbon(
                RibbonEntity(
                    name = "Old Testament",
                    colorKey = "CRIMSON",
                    verseId = VerseId.of(1, 1, 1),
                    updatedAt = now,
                )
            )
            dao.insertRibbon(
                RibbonEntity(
                    name = "Psalms",
                    colorKey = "OLIVE",
                    verseId = VerseId.of(19, 1, 1),
                    updatedAt = now,
                )
            )
            dao.insertRibbon(
                RibbonEntity(
                    name = "New Testament",
                    colorKey = "INDIGO",
                    verseId = VerseId.of(43, 1, 1),
                    updatedAt = now,
                )
            )
        }
    }

    suspend fun moveRibbonTo(ribbon: RibbonEntity, bookId: Int, chapter: Int, verse: Int, blockId: Int = 0) =
        withContext(Dispatchers.IO) {
            dao.updateRibbon(
                ribbon.copy(
                    verseId = VerseId.of(bookId, chapter, verse),
                    blockId = blockId,
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }

    suspend fun renameRibbon(ribbon: RibbonEntity, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim().ifEmpty { ribbon.name }
        dao.updateRibbon(ribbon.copy(name = clean, updatedAt = System.currentTimeMillis()))
    }

    suspend fun addRibbon(name: String, colorKey: String, bookId: Int, chapter: Int, verse: Int): Boolean =
        withContext(Dispatchers.IO) {
            val existing = dao.getAllRibbons()
            if (existing.size >= 4) return@withContext false
            dao.insertRibbon(
                RibbonEntity(
                    name = name.trim().ifEmpty { "Ribbon ${existing.size + 1}" },
                    colorKey = colorKey,
                    verseId = VerseId.of(bookId, chapter, verse),
                    updatedAt = System.currentTimeMillis(),
                )
            )
            true
        }

    suspend fun removeRibbon(ribbonId: Long): Boolean = withContext(Dispatchers.IO) {
        val existing = dao.getAllRibbons()
        if (existing.size <= 2) return@withContext false
        dao.deleteRibbon(ribbonId)
        true
    }

    suspend fun restoreRibbon(ribbon: RibbonEntity) = withContext(Dispatchers.IO) {
        dao.insertRibbon(ribbon.copy(id = 0))
    }

    suspend fun saveHighlight(highlight: HighlightEntity): Long = withContext(Dispatchers.IO) {
        dao.insertHighlight(highlight)
    }

    suspend fun restoreHighlight(highlight: HighlightEntity) = withContext(Dispatchers.IO) {
        dao.insertHighlight(highlight.copy(id = 0))
    }

    suspend fun deleteHighlight(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteHighlight(id)
    }

    suspend fun saveNote(note: NoteEntity): Long = withContext(Dispatchers.IO) {
        if (note.id == 0L) {
            dao.insertNote(note)
        } else {
            dao.updateNote(note.copy(updatedAt = System.currentTimeMillis()))
            note.id
        }
    }

    suspend fun restoreNote(note: NoteEntity) = withContext(Dispatchers.IO) {
        dao.insertNote(note.copy(id = 0))
    }

    suspend fun deleteNote(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteNote(id)
    }

    suspend fun restoreBookmark(bookmark: BookmarkEntity) = withContext(Dispatchers.IO) {
        dao.insertBookmark(bookmark.copy(id = 0))
    }

    suspend fun toggleBookmark(bookId: Int, chapter: Int, verse: Int, label: String): Boolean =
        withContext(Dispatchers.IO) {
            val vid = VerseId.of(bookId, chapter, verse)
            val existing = dao.findBookmark(vid)
            if (existing != null) {
                dao.deleteBookmark(existing.id)
                false
            } else {
                dao.insertBookmark(
                    BookmarkEntity(
                        verseId = vid,
                        label = label,
                        createdAt = System.currentTimeMillis(),
                    )
                )
                true
            }
        }

    suspend fun deleteBookmark(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteBookmark(id)
    }

    suspend fun recordBookProgress(bookId: Int, chapter: Int, verse: Int) = withContext(Dispatchers.IO) {
        dao.upsertBookProgress(
            BookProgressEntity(
                bookId = bookId,
                verseId = VerseId.of(bookId, chapter, verse.coerceAtLeast(1)),
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun recordHistory(bookId: Int, chapter: Int, verse: Int) = withContext(Dispatchers.IO) {
        val vid = VerseId.of(bookId, chapter, verse)
        dao.upsertBookProgress(BookProgressEntity(bookId = bookId, verseId = vid, updatedAt = System.currentTimeMillis()))
        val recent = dao.getAllHistory().firstOrNull()
        if (recent != null && recent.verseId == vid) {
            return@withContext
        }
        dao.insertHistory(
            ReadingHistoryEntity(
                verseId = vid,
                visitedAt = System.currentTimeMillis(),
            )
        )
        dao.trimHistory()
    }

    /**
     * Lossless JSON archive export preserving user.db (ribbons, highlights, notes, bookmarks,
     * reading history, per-book progress) AND complete ReaderSettings (typography, theme, canon, last-read).
     */
    suspend fun exportLosslessJson(prefsRepo: ReaderPreferencesRepository? = null): String =
        withContext(Dispatchers.IO) {
            val archive = BsbBackupArchive(
                exportedAtMillis = System.currentTimeMillis(),
                ribbons = dao.getAllRibbons(),
                highlights = dao.getAllHighlights(),
                notes = dao.getAllNotes(),
                bookmarks = dao.getAllBookmarks(),
                history = dao.getAllHistory(),
                bookProgress = dao.getAllBookProgress(),
                settings = prefsRepo?.currentSettings()?.toSnapshot(),
            )
            json.encodeToString(archive)
        }

    /**
     * Atomic transactional restore of user.db + ReaderSettings (backward-compatible with formatVersion 1).
     */
    suspend fun importLosslessJson(
        rawJson: String,
        prefsRepo: ReaderPreferencesRepository? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val archive = json.decodeFromString<BsbBackupArchive>(rawJson)
            require(archive.formatVersion >= 1) { "Unsupported backup format version" }

            val cleanBookmarks = archive.bookmarks
                .distinctBy { it.verseId }
                .map { it.copy(id = 0) }
            val cleanProgress = archive.bookProgress.distinctBy { it.bookId }

            dao.replaceAllUserData(
                ribbons = archive.ribbons.map { it.copy(id = 0) },
                highlights = archive.highlights.map { it.copy(id = 0) },
                notes = archive.notes.map { it.copy(id = 0) },
                bookmarks = cleanBookmarks,
                history = archive.history.map { it.copy(id = 0) },
                bookProgress = cleanProgress,
            )

            if (archive.settings != null && prefsRepo != null) {
                prefsRepo.restoreFromSnapshot(archive.settings)
            }

            ensureDefaultRibbons()
            val prefNote = if (archive.settings != null) " + reader preferences" else ""
            "Restored ${archive.ribbons.size} ribbons, ${archive.highlights.size} highlights, " +
                "${archive.notes.size} notes, ${cleanBookmarks.size} bookmarks$prefNote."
        }
    }

    suspend fun exportMarkdown(bibleRepo: BibleRepository): String = withContext(Dispatchers.IO) {
        val books = bibleRepo.getBooks().associateBy { it.id }
        val ribbons = dao.getAllRibbons()
        val highlights = dao.getAllHighlights()
        val notes = dao.getAllNotes()
        val bookmarks = dao.getAllBookmarks()
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

        buildString {
            appendLine("# BSBApp Study Archive")
            appendLine()
            appendLine("_Exported ${df.format(Date())} · Berean Standard Bible (BSB)_")
            appendLine()

            appendLine("## Reading Ribbons")
            ribbons.forEach { r ->
                val b = books[r.bookId]?.name ?: "Book ${r.bookId}"
                appendLine("- **${r.name}**: $b ${r.chapterNumber}:${r.verseNumber}")
            }
            appendLine()

            if (notes.isNotEmpty()) {
                appendLine("## Margin Notes")
                notes.forEach { n ->
                    val b = books[n.bookId]?.name ?: "Book ${n.bookId}"
                    val vRange = if (n.endVerse > n.startVerse) "${n.startVerse}–${n.endVerse}" else "${n.startVerse}"
                    appendLine("### $b ${n.chapterNumber}:$vRange")
                    if (n.exactQuote.isNotBlank()) {
                        appendLine("> ${n.exactQuote}")
                        appendLine()
                    }
                    appendLine(n.body)
                    appendLine()
                }
            }

            if (highlights.isNotEmpty()) {
                appendLine("## Highlights")
                highlights.forEach { h ->
                    val b = books[h.bookId]?.name ?: "Book ${h.bookId}"
                    val vRange = if (h.endVerse > h.startVerse) "${h.startVerse}–${h.endVerse}" else "${h.startVerse}"
                    appendLine("- **$b ${h.chapterNumber}:$vRange** (${h.colorKey.lowercase()} ${h.styleKey.lowercase()}): “${h.exactQuote}”")
                }
                appendLine()
            }

            if (bookmarks.isNotEmpty()) {
                appendLine("## Bookmarks")
                bookmarks.forEach { bm ->
                    val b = books[bm.bookId]?.name ?: "Book ${bm.bookId}"
                    val labelPart = if (bm.label.isNotBlank()) " — ${bm.label}" else ""
                    appendLine("- **$b ${bm.chapterNumber}:${bm.verseNumber}**$labelPart")
                }
                appendLine()
            }
        }
    }
}
