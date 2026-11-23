package com.bsbapp.data.user

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bsbapp.data.bible.VerseId
import kotlinx.serialization.Serializable

/**
 * Physical-book style reading ribbon keyed by canonical BBCCCVVV verseId (Rule 13).
 */
@Serializable
@Entity(tableName = "ribbons")
data class RibbonEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "color_key")
    val colorKey: String,
    @ColumnInfo(name = "verse_id")
    val verseId: Int, // BBCCCVVV
    @ColumnInfo(name = "block_id")
    val blockId: Int = 0,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
) {
    val bookId: Int get() = VerseId.bookId(verseId)
    val chapterNumber: Int get() = VerseId.chapter(verseId)
    val verseNumber: Int get() = VerseId.verse(verseId)
}

/**
 * Update-safe archival highlight keyed by BBCCCVVV verseId/endVerseId and
 * verse-relative word coordinates + quote context for fuzzy re-anchoring (Rule 17).
 */
@Serializable
@Entity(
    tableName = "highlights",
    indices = [Index(name = "idx_highlights_verse_id", value = ["verse_id"])]
)
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "verse_id")
    val verseId: Int, // BBCCCVVV start
    @ColumnInfo(name = "end_verse_id")
    val endVerseId: Int, // BBCCCVVV end
    @ColumnInfo(name = "start_word_idx")
    val startWordIdx: Int,
    @ColumnInfo(name = "end_word_idx")
    val endWordIdx: Int,
    @ColumnInfo(name = "prefix_quote")
    val prefixQuote: String,
    @ColumnInfo(name = "exact_quote")
    val exactQuote: String,
    @ColumnInfo(name = "suffix_quote")
    val suffixQuote: String,
    @ColumnInfo(name = "color_key")
    val colorKey: String, // "OCHRE", "SAGE", "SLATE", "ROSE"
    @ColumnInfo(name = "style_key")
    val styleKey: String, // "UNDERLINE", "WASH", "MARGIN_BAR"
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
) {
    val bookId: Int get() = VerseId.bookId(verseId)
    val chapterNumber: Int get() = VerseId.chapter(verseId)
    val startVerse: Int get() = VerseId.verse(verseId)
    val endVerse: Int get() = VerseId.verse(endVerseId)
}

/**
 * Collapsible margin note keyed by BBCCCVVV verseId/endVerseId + word coordinates (Rule 17).
 */
@Serializable
@Entity(
    tableName = "notes",
    indices = [Index(name = "idx_notes_verse_id", value = ["verse_id"])]
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "verse_id")
    val verseId: Int, // BBCCCVVV start
    @ColumnInfo(name = "end_verse_id")
    val endVerseId: Int, // BBCCCVVV end
    @ColumnInfo(name = "start_word_idx")
    val startWordIdx: Int,
    @ColumnInfo(name = "end_word_idx")
    val endWordIdx: Int,
    @ColumnInfo(name = "prefix_quote")
    val prefixQuote: String,
    @ColumnInfo(name = "exact_quote")
    val exactQuote: String,
    @ColumnInfo(name = "suffix_quote")
    val suffixQuote: String,
    val body: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
) {
    val bookId: Int get() = VerseId.bookId(verseId)
    val chapterNumber: Int get() = VerseId.chapter(verseId)
    val startVerse: Int get() = VerseId.verse(verseId)
    val endVerse: Int get() = VerseId.verse(endVerseId)
}

@Serializable
@Entity(
    tableName = "bookmarks",
    indices = [Index(name = "idx_bookmarks_verse_id", value = ["verse_id"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "verse_id")
    val verseId: Int, // BBCCCVVV
    val label: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
) {
    val bookId: Int get() = VerseId.bookId(verseId)
    val chapterNumber: Int get() = VerseId.chapter(verseId)
    val verseNumber: Int get() = VerseId.verse(verseId)
}

@Serializable
@Entity(
    tableName = "reading_history",
    indices = [Index(name = "idx_history_time", value = ["visited_at"])]
)
data class ReadingHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "verse_id")
    val verseId: Int, // BBCCCVVV
    @ColumnInfo(name = "visited_at")
    val visitedAt: Long,
) {
    val bookId: Int get() = VerseId.bookId(verseId)
    val chapterNumber: Int get() = VerseId.chapter(verseId)
    val verseNumber: Int get() = VerseId.verse(verseId)
}

/**
 * Per-book last-read memory so Picker can offer "Continue Ch. X:Y" in every book (Fix 8).
 */
@Serializable
@Entity(tableName = "book_progress")
data class BookProgressEntity(
    @PrimaryKey
    @ColumnInfo(name = "book_id")
    val bookId: Int,
    @ColumnInfo(name = "verse_id")
    val verseId: Int, // BBCCCVVV
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
) {
    val chapterNumber: Int get() = VerseId.chapter(verseId)
    val verseNumber: Int get() = VerseId.verse(verseId)
}
