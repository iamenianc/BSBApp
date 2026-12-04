package com.bsbapp.ui.reader

import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.FootnoteEntity
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.repository.CrossRefPreview
import com.bsbapp.data.repository.FootnoteSpanItem
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity

data class JumpReturnPoint(
    val bookId: Int,
    val bookShortName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val blockId: Int = 0,
    val blockScrollFraction: Float = 0f,
) {
    val label: String get() = "$bookShortName $chapterNumber:$verseNumber"
}

data class TappedVerseIndicator(
    val bookId: Int,
    val chapterNumber: Int,
    val verseNumber: Int,
)

data class VersePeekCue(
    val bookId: Int = 0,
    val bookName: String,
    val bookShortName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val blockId: Int,
    val footnoteCount: Int,
    val crossRefCount: Int,
    val noteCount: Int,
) {
    val coordinateLabel: String get() = "$bookName $chapterNumber:$verseNumber"
    val shortCoordinateLabel: String get() = "$bookShortName $chapterNumber:$verseNumber"
}

data class ActiveWordSelection(
    val bookId: Int = 0,
    val anchorBlockId: Int,
    val chapterNumber: Int,
    val startVerse: Int,
    val endVerse: Int,
    val startWordIdx: Int,
    val endWordIdx: Int,
    val isMultiVerseOrWholeVerse: Boolean,
    val singleBlockRawRange: IntRange?,
    val exactQuote: String,
    val prefixQuote: String,
    val suffixQuote: String,
    val existingHighlightId: Long? = null,
    val existingHighlightColorKey: String? = null,
    val existingHighlightStyleKey: String? = null,
    val startBlockId: Int = anchorBlockId,
    val endBlockId: Int = anchorBlockId,
) {
    fun formatVerseRange(bookName: String): String = if (endVerse > startVerse) {
        "$bookName $chapterNumber:$startVerse–$endVerse"
    } else {
        "$bookName $chapterNumber:$startVerse"
    }
}

data class ReferenceSheetState(
    val title: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val footnotes: List<Pair<FootnoteEntity, List<FootnoteSpanItem>>>,
    val crossRefPreviews: List<CrossRefPreview>,
    val focusedFootnoteId: Int? = null,
    val omittedVerseNotice: String? = null,
)

sealed interface ReaderUndoAction {
    val message: String

    data class DeletedHighlight(
        val highlight: HighlightEntity,
        override val message: String = "Removed highlight",
    ) : ReaderUndoAction

    data class DeletedNote(
        val note: NoteEntity,
        override val message: String = "Removed margin note",
    ) : ReaderUndoAction
}

data class NoteEditorState(
    val existingNoteId: Long = 0L,
    val bookId: Int,
    val chapterNumber: Int,
    val startVerse: Int,
    val endVerse: Int,
    val startWordIdx: Int,
    val endWordIdx: Int,
    val prefixQuote: String,
    val exactQuote: String,
    val suffixQuote: String,
    val body: String,
    val initialBody: String = body,
    val existingNotesCountOnVerse: Int = 0,
) {
    val hasUnsavedChanges: Boolean get() = body.trim() != initialBody.trim()
}

data class ReaderUiState(
    val isReady: Boolean = false,
    val settings: ReaderSettings = ReaderSettings(),
    val allBooks: List<BookEntity> = emptyList(),
    val bookContent: BookContent? = null,
    val loadedScrollBooks: List<BookContent> = emptyList(),
    val currentChapter: Int = 1,
    val currentVerse: Int = 1,
    val currentBlockId: Int = 0,
    val currentBlockScrollFraction: Float = 0f,
    val currentCharOffset: Int = 0,
    val scrollRequestNonce: Long = 0L,
    val targetBlockIndex: Int = 0,
    val targetScrollFraction: Float = 0f,
    val targetCharOffset: Int = 0,
    val chromeVisible: Boolean = false,
    val versePeek: VersePeekCue? = null,
    val tappedVerseIndicator: TappedVerseIndicator? = null,
    val arrivalHighlightVerse: Pair<Int, Int>? = null,
    val backStack: List<JumpReturnPoint> = emptyList(),
    val highlightsByBook: Map<Int, List<HighlightEntity>> = emptyMap(),
    val notesByBook: Map<Int, List<NoteEntity>> = emptyMap(),
    val expandedNoteIds: Set<Long> = emptySet(),
    val activeSelection: ActiveWordSelection? = null,
    val referenceSheet: ReferenceSheetState? = null,
    val noteEditor: NoteEditorState? = null,
    val displaySheetVisible: Boolean = false,
    val transientMessage: String? = null,
    val pendingUndo: ReaderUndoAction? = null,
) {
    val currentBook: BookEntity? get() = bookContent?.book
    val bookHighlights: List<HighlightEntity> get() = highlightsByBook[bookContent?.book?.id].orEmpty()
    val bookNotes: List<NoteEntity> get() = notesByBook[bookContent?.book?.id].orEmpty()
    val returnPoint: JumpReturnPoint? get() = backStack.lastOrNull()
    val headerReference: String
        get() {
            val b = currentBook ?: return "${settings.lastRead.bookName} ${settings.lastRead.chapterNumber}"
            return "${b.name} $currentChapter"
        }

    fun bookNameFor(bookId: Int): String =
        loadedScrollBooks.firstOrNull { it.book.id == bookId }?.book?.name
            ?: allBooks.firstOrNull { it.id == bookId }?.name
            ?: currentBook?.name
            ?: ""

    internal fun contentForBook(bookId: Int?): BookContent? {
        if (bookId == null || bookId <= 0) return bookContent
        return loadedScrollBooks.firstOrNull { it.book.id == bookId }
            ?: bookContent?.takeIf { it.book.id == bookId }
            ?: bookContent
    }
}
