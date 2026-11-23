package com.bsbapp.ui.picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.ChapterEntity
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.ReaderPreferencesRepository
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.ParsedReference
import com.bsbapp.data.repository.ReferenceParser
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.data.user.BookProgressEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PickerUiState(
    val books: List<BookEntity> = emptyList(),
    val bookProgressById: Map<Int, BookProgressEntity> = emptyMap(),
    val canonOrder: CanonOrder = CanonOrder.PROTESTANT,
    val selectedBook: BookEntity? = null,
    val selectedBookChapters: List<ChapterEntity> = emptyList(),
    val selectedChapterForVerses: ChapterEntity? = null,
    val pericopes: List<BlockEntity> = emptyList(),
    val quickRefInput: String = "",
    val parsedQuickRef: ParsedReference? = null,
    val showPericopesTab: Boolean = false,
)

class PickerViewModel(
    private val bibleRepo: BibleRepository,
    private val userRepo: UserDataRepository,
    private val prefsRepo: ReaderPreferencesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PickerUiState())
    val uiState: StateFlow<PickerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            userRepo.bookProgressFlow.collectLatest { list ->
                _uiState.update { it.copy(bookProgressById = list.associateBy { p -> p.bookId }) }
            }
        }
        viewModelScope.launch {
            prefsRepo.settingsFlow.collectLatest { settings ->
                val books = bibleRepo.getBooks(settings.canonOrder)
                _uiState.update { state ->
                    val parsed = ReferenceParser.parse(state.quickRefInput, books)
                    state.copy(
                        books = books,
                        canonOrder = settings.canonOrder,
                        parsedQuickRef = parsed,
                    )
                }
            }
        }
    }

    fun selectBook(book: BookEntity) {
        _uiState.update {
            it.copy(
                selectedBook = book,
                selectedBookChapters = emptyList(),
                selectedChapterForVerses = null,
                showPericopesTab = false,
            )
        }
        viewModelScope.launch {
            val content = bibleRepo.getBookContent(book.id)
            _uiState.update {
                it.copy(
                    selectedBookChapters = content.chapters,
                    pericopes = content.headings,
                )
            }
        }
    }

    fun selectChapterForVerseGrid(chapterNumber: Int) {
        val state = _uiState.value
        val existing = state.selectedBookChapters.firstOrNull { it.chapterNumber == chapterNumber }
        if (existing != null) {
            _uiState.update { it.copy(selectedChapterForVerses = existing) }
            return
        }
        val book = state.selectedBook ?: return
        viewModelScope.launch {
            val content = bibleRepo.getBookContent(book.id)
            val ch = content.chapters.firstOrNull { it.chapterNumber == chapterNumber }
            _uiState.update {
                it.copy(
                    selectedBookChapters = content.chapters,
                    pericopes = content.headings,
                    selectedChapterForVerses = ch,
                )
            }
        }
    }

    fun clearSelectedChapter() {
        _uiState.update { it.copy(selectedChapterForVerses = null) }
    }

    fun clearSelectedBook() {
        _uiState.update {
            it.copy(
                selectedBook = null,
                selectedBookChapters = emptyList(),
                selectedChapterForVerses = null,
                pericopes = emptyList(),
            )
        }
    }

    fun setPericopesTab(showPericopes: Boolean) {
        _uiState.update { it.copy(showPericopesTab = showPericopes, selectedChapterForVerses = null) }
    }

    fun toggleCanonOrder(order: CanonOrder) {
        viewModelScope.launch {
            prefsRepo.updateCanonOrder(order)
        }
    }

    fun onQuickRefChanged(input: String) {
        val books = _uiState.value.books
        val parsed = ReferenceParser.parse(input, books)
        _uiState.update { it.copy(quickRefInput = input, parsedQuickRef = parsed) }
    }
}
