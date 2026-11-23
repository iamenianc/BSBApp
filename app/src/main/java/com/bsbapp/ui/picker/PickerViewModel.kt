package com.bsbapp.ui.picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.ReaderPreferencesRepository
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.ParsedReference
import com.bsbapp.data.repository.ReferenceParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PickerUiState(
    val books: List<BookEntity> = emptyList(),
    val canonOrder: CanonOrder = CanonOrder.PROTESTANT,
    val selectedBook: BookEntity? = null,
    val pericopes: List<BlockEntity> = emptyList(),
    val quickRefInput: String = "",
    val parsedQuickRef: ParsedReference? = null,
    val showPericopesTab: Boolean = false,
)

class PickerViewModel(
    private val bibleRepo: BibleRepository,
    private val prefsRepo: ReaderPreferencesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PickerUiState())
    val uiState: StateFlow<PickerUiState> = _uiState.asStateFlow()

    init {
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
        _uiState.update { it.copy(selectedBook = book, showPericopesTab = false) }
        viewModelScope.launch {
            val headings = bibleRepo.getHeadingsForBook(book.id)
            _uiState.update { it.copy(pericopes = headings) }
        }
    }

    fun clearSelectedBook() {
        _uiState.update { it.copy(selectedBook = null, pericopes = emptyList()) }
    }

    fun setPericopesTab(showPericopes: Boolean) {
        _uiState.update { it.copy(showPericopesTab = showPericopes) }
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
