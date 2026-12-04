package com.bsbapp.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.ParsedReference
import com.bsbapp.data.repository.ReferenceParser
import com.bsbapp.data.repository.SearchResultItem
import com.bsbapp.data.repository.SearchScopeFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val scope: SearchScopeFilter = SearchScopeFilter.ALL,
    val selectedGenre: String? = null,
    val selectedBookId: Int? = null,
    val caseSensitive: Boolean = false, // Rule 19: LORD vs Lord exact toggle
    val parsedReference: ParsedReference? = null,
    val results: List<SearchResultItem> = emptyList(),
    val elapsedMs: Long = 0L,
    val hasSearched: Boolean = false,
    val books: List<BookEntity> = emptyList(),
)

class SearchViewModel(
    private val bibleRepo: BibleRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val books = bibleRepo.getBooks()
            _uiState.update { state ->
                state.copy(
                    books = books,
                    parsedReference = if (state.query.isNotBlank()) ReferenceParser.parse(state.query, books) else state.parsedReference,
                )
            }
        }
    }

    fun onQueryChanged(query: String) {
        val books = _uiState.value.books
        val parsed = ReferenceParser.parse(query, books)
        _uiState.update { it.copy(query = query, parsedReference = parsed) }
        scheduleSearch()
    }

    fun setScope(scope: SearchScopeFilter) {
        _uiState.update { it.copy(scope = scope, selectedBookId = null) }
        scheduleSearch(immediate = true)
    }

    fun syncCurrentBook(bookId: Int) {
        val currentSel = _uiState.value.selectedBookId
        if (currentSel != null && currentSel != bookId) {
            _uiState.update { it.copy(selectedBookId = null) }
            scheduleSearch(immediate = true)
        }
    }

    fun toggleCurrentBookFilter(bookId: Int) {
        if (bookId <= 0) return
        _uiState.update { state ->
            val next = if (state.selectedBookId == bookId) null else bookId
            state.copy(
                selectedBookId = next,
                scope = if (next != null) SearchScopeFilter.ALL else state.scope,
                selectedGenre = if (next != null) null else state.selectedGenre,
            )
        }
        scheduleSearch(immediate = true)
    }

    fun setGenre(genre: String?) {
        _uiState.update { it.copy(selectedGenre = if (it.selectedGenre == genre) null else genre, selectedBookId = null) }
        scheduleSearch(immediate = true)
    }

    fun toggleCaseSensitive() {
        _uiState.update { it.copy(caseSensitive = !it.caseSensitive) }
        scheduleSearch(immediate = true)
    }

    private fun scheduleSearch(immediate: Boolean = false) {
        searchJob?.cancel()
        val current = _uiState.value
        val q = current.query.trim()
        if (q.length < 2) {
            _uiState.update { it.copy(results = emptyList(), hasSearched = false, elapsedMs = 0L) }
            return
        }
        searchJob = viewModelScope.launch {
            if (!immediate) delay(90)
            val t0 = System.nanoTime()
            val hits = bibleRepo.search(
                rawQuery = q,
                scope = current.scope,
                genreFilter = current.selectedGenre,
                bookIdFilter = current.selectedBookId,
                caseSensitive = current.caseSensitive,
                limit = 150,
            )
            val ms = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
            _uiState.update {
                it.copy(
                    results = hits,
                    elapsedMs = ms,
                    hasSearched = true,
                )
            }
        }
    }

    companion object {
        val GENRES = listOf(
            "Pentateuch",
            "History",
            "Poetry & Wisdom",
            "Major Prophets",
            "Minor Prophets",
            "Gospels",
            "Acts",
            "Epistles",
            "Revelation",
        )
    }
}
