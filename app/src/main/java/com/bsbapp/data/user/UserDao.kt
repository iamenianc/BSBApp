package com.bsbapp.data.user

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {

    // Ribbons
    @Query("SELECT * FROM ribbons ORDER BY id ASC")
    fun observeRibbons(): Flow<List<RibbonEntity>>

    @Query("SELECT * FROM ribbons ORDER BY id ASC")
    suspend fun getAllRibbons(): List<RibbonEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRibbon(ribbon: RibbonEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRibbons(items: List<RibbonEntity>)

    @Update
    suspend fun updateRibbon(ribbon: RibbonEntity)

    @Query("DELETE FROM ribbons WHERE id = :id")
    suspend fun deleteRibbon(id: Long)

    @Query("DELETE FROM ribbons")
    suspend fun clearRibbons()

    // Highlights (BBCCCVVV range query per book)
    @Query("SELECT * FROM highlights WHERE verse_id BETWEEN :startVerseId AND :endVerseId ORDER BY verse_id ASC, start_word_idx ASC")
    fun observeHighlightsInRange(startVerseId: Int, endVerseId: Int): Flow<List<HighlightEntity>>

    @Query("SELECT * FROM highlights ORDER BY created_at DESC")
    fun observeAllHighlights(): Flow<List<HighlightEntity>>

    @Query("SELECT * FROM highlights ORDER BY created_at DESC")
    suspend fun getAllHighlights(): List<HighlightEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlight(highlight: HighlightEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlights(items: List<HighlightEntity>)

    @Update
    suspend fun updateHighlight(highlight: HighlightEntity)

    @Query("DELETE FROM highlights WHERE id = :id")
    suspend fun deleteHighlight(id: Long)

    @Query("DELETE FROM highlights")
    suspend fun clearHighlights()

    // Notes (BBCCCVVV range query per book)
    @Query("SELECT * FROM notes WHERE verse_id BETWEEN :startVerseId AND :endVerseId ORDER BY verse_id ASC, start_word_idx ASC")
    fun observeNotesInRange(startVerseId: Int, endVerseId: Int): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY updated_at DESC")
    fun observeAllNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY updated_at DESC")
    suspend fun getAllNotes(): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: NoteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotes(items: List<NoteEntity>)

    @Update
    suspend fun updateNote(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNote(id: Long)

    @Query("DELETE FROM notes")
    suspend fun clearNotes()

    // Bookmarks (keyed by BBCCCVVV verse_id)
    @Query("SELECT * FROM bookmarks ORDER BY created_at DESC")
    fun observeAllBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY created_at DESC")
    suspend fun getAllBookmarks(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE verse_id = :verseId LIMIT 1")
    suspend fun findBookmark(verseId: Int): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmarks(items: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    @Query("DELETE FROM bookmarks")
    suspend fun clearBookmarks()

    // History (keyed by BBCCCVVV verse_id)
    @Query("SELECT * FROM reading_history ORDER BY visited_at DESC LIMIT 80")
    fun observeHistory(): Flow<List<ReadingHistoryEntity>>

    @Query("SELECT * FROM reading_history ORDER BY visited_at DESC LIMIT 200")
    suspend fun getAllHistory(): List<ReadingHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: ReadingHistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistoryEntries(items: List<ReadingHistoryEntity>)

    @Query("DELETE FROM reading_history WHERE id NOT IN (SELECT id FROM reading_history ORDER BY visited_at DESC LIMIT 120)")
    suspend fun trimHistory()

    @Query("DELETE FROM reading_history")
    suspend fun clearHistory()

    // Per-book last-read progress (Fix 8)
    @Query("SELECT * FROM book_progress")
    fun observeBookProgress(): Flow<List<BookProgressEntity>>

    @Query("SELECT * FROM book_progress")
    suspend fun getAllBookProgress(): List<BookProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookProgress(progress: BookProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookProgressList(items: List<BookProgressEntity>)

    @Query("DELETE FROM book_progress")
    suspend fun clearBookProgress()

    /**
     * Atomic transactional replacement for lossless JSON archive restore:
     * either the entire restore commits cleanly in one transaction, or existing data stays untouched.
     */
    @Transaction
    suspend fun replaceAllUserData(
        ribbons: List<RibbonEntity>,
        highlights: List<HighlightEntity>,
        notes: List<NoteEntity>,
        bookmarks: List<BookmarkEntity>,
        history: List<ReadingHistoryEntity>,
        bookProgress: List<BookProgressEntity>,
    ) {
        clearRibbons()
        clearHighlights()
        clearNotes()
        clearBookmarks()
        clearHistory()
        clearBookProgress()
        if (ribbons.isNotEmpty()) insertRibbons(ribbons)
        if (highlights.isNotEmpty()) insertHighlights(highlights)
        if (notes.isNotEmpty()) insertNotes(notes)
        if (bookmarks.isNotEmpty()) insertBookmarks(bookmarks)
        if (history.isNotEmpty()) insertHistoryEntries(history)
        if (bookProgress.isNotEmpty()) upsertBookProgressList(bookProgress)
    }
}
