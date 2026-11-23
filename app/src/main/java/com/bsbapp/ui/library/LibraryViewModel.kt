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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val booksById: Map<Int, BookEntity> = emptyMap(),
    val ribbons: List<RibbonEntity> = emptyList(),
    val highlights: List<HighlightEntity> = emptyList(),
    val notes: List<NoteEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val history: List<ReadingHistoryEntity> = emptyList(),
)

class LibraryViewModel(
    private val bibleRepo: BibleRepository,
    private val userRepo: UserDataRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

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

    fun moveRibbonTo(ribbon: RibbonEntity, bookId: Int, chapter: Int, verse: Int) {
        viewModelScope.launch { userRepo.moveRibbonTo(ribbon, bookId, chapter, verse) }
    }

    fun renameRibbon(ribbon: RibbonEntity, newName: String) {
        viewModelScope.launch { userRepo.renameRibbon(ribbon, newName) }
    }

    fun addRibbon(name: String, colorKey: String, bookId: Int, chapter: Int, verse: Int) {
        viewModelScope.launch { userRepo.addRibbon(name, colorKey, bookId, chapter, verse) }
    }

    fun removeRibbon(id: Long) {
        viewModelScope.launch { userRepo.removeRibbon(id) }
    }

    fun deleteHighlight(id: Long) {
        viewModelScope.launch { userRepo.deleteHighlight(id) }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch { userRepo.deleteNote(id) }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { userRepo.deleteBookmark(id) }
    }
}
