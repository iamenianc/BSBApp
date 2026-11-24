package com.bsbapp.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.data.user.BookmarkEntity
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.data.user.ReadingHistoryEntity
import com.bsbapp.data.user.RibbonEntity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DeletedArchiveItem {
    val label: String
    data class Ribbon(val entity: RibbonEntity) : DeletedArchiveItem {
        override val label: String get() = "ribbon “${entity.name}”"
    }
    data class Note(val entity: NoteEntity) : DeletedArchiveItem {
        override val label: String get() = "margin note"
    }
    data class Highlight(val entity: HighlightEntity) : DeletedArchiveItem {
        override val label: String get() = "highlight"
    }
    data class Bookmark(val entity: BookmarkEntity) : DeletedArchiveItem {
        override val label: String get() = "bookmark"
    }
}

data class LibraryUiState(
    val booksById: Map<Int, BookEntity> = emptyMap(),
    val ribbons: List<RibbonEntity> = emptyList(),
    val highlights: List<HighlightEntity> = emptyList(),
    val notes: List<NoteEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val history: List<ReadingHistoryEntity> = emptyList(),
    val pendingUndo: DeletedArchiveItem? = null,
)

class LibraryViewModel(
    private val bibleRepo: BibleRepository,
    private val userRepo: UserDataRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private var undoTimerJob: Job? = null

    init {
        viewModelScope.launch {
            val books = bibleRepo.getBooks().associateBy { it.id }
            _uiState.update { it.copy(booksById = books) }
        }
        viewModelScope.launch {
            userRepo.ribbonsFlow.collectLatest { list -> _uiState.update { it.copy(ribbons = list) } }
        }
        viewModelScope.launch {
            userRepo.allHighlightsFlow.collectLatest { list -> _uiState.update { it.copy(highlights = list) } }
        }
        viewModelScope.launch {
            userRepo.allNotesFlow.collectLatest { list -> _uiState.update { it.copy(notes = list) } }
        }
        viewModelScope.launch {
            userRepo.allBookmarksFlow.collectLatest { list -> _uiState.update { it.copy(bookmarks = list) } }
        }
        viewModelScope.launch {
            userRepo.historyFlow.collectLatest { list -> _uiState.update { it.copy(history = list) } }
        }
    }

    private fun showUndoFor(item: DeletedArchiveItem) {
        _uiState.update { it.copy(pendingUndo = item) }
        undoTimerJob?.cancel()
        undoTimerJob = viewModelScope.launch {
            delay(5000L)
            _uiState.update { it.copy(pendingUndo = null) }
        }
    }

    fun dismissUndo() {
        undoTimerJob?.cancel()
        _uiState.update { it.copy(pendingUndo = null) }
    }

    fun undoLastDelete() {
        val item = _uiState.value.pendingUndo ?: return
        dismissUndo()
        viewModelScope.launch {
            when (item) {
                is DeletedArchiveItem.Ribbon -> userRepo.restoreRibbon(item.entity)
                is DeletedArchiveItem.Note -> userRepo.restoreNote(item.entity)
                is DeletedArchiveItem.Highlight -> userRepo.restoreHighlight(item.entity)
                is DeletedArchiveItem.Bookmark -> userRepo.restoreBookmark(item.entity)
            }
        }
    }

    fun moveRibbonTo(ribbon: RibbonEntity, bookId: Int, chapter: Int, verse: Int) {
        viewModelScope.launch { userRepo.moveRibbonTo(ribbon, bookId, chapter, verse) }
    }

    fun renameRibbon(ribbon: RibbonEntity, newName: String) {
        viewModelScope.launch { userRepo.renameRibbon(ribbon, newName) }
    }

    fun addRibbon(name: String, colorKey: String, bookId: Int, chapter: Int, verse: Int) {
        viewModelScope.launch { userRepo.addRibbon(name, colorKey, bookId, chapter, verse) }
    }

    fun removeRibbon(ribbon: RibbonEntity) {
        viewModelScope.launch {
            if (userRepo.removeRibbon(ribbon.id)) {
                showUndoFor(DeletedArchiveItem.Ribbon(ribbon))
            }
        }
    }

    fun deleteHighlight(highlight: HighlightEntity) {
        viewModelScope.launch {
            userRepo.deleteHighlight(highlight.id)
            showUndoFor(DeletedArchiveItem.Highlight(highlight))
        }
    }

    fun deleteNote(note: NoteEntity) {
        viewModelScope.launch {
            userRepo.deleteNote(note.id)
            showUndoFor(DeletedArchiveItem.Note(note))
        }
    }

    fun deleteBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch {
            userRepo.deleteBookmark(bookmark.id)
            showUndoFor(DeletedArchiveItem.Bookmark(bookmark))
        }
    }
}
