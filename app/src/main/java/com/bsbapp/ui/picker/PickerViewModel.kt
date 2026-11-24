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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PickerUiState(
    val books: List<BookEntity> = emptyList(),
    val filteredBooks: List<BookEntity> = emptyList(),
    val bookProgressById: Map<Int, BookProgressEntity> = emptyMap(),
    val canonOrder: CanonOrder = CanonOrder.PROTESTANT,
    val activeSectionFilter: String = "ALL", // "ALL", "OT", "NT", or Tanakh section
    val compactGridMode: Boolean = false,
    val selectedBook: BookEntity? = null,
    val selectedBookChapters: List<ChapterEntity> = emptyList(),
    val selectedChapterForVerses: ChapterEntity? = null,
    val selectedChapterMaxVerse: Int = 1,
    val pickVerseMode: Boolean = false,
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

    private var selectBookJob: Job? = null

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
                    val sectionReset = if (state.canonOrder != settings.canonOrder) "ALL" else state.activeSectionFilter
                    state.copy(
                        books = books,
                        canonOrder = settings.canonOrder,
                        activeSectionFilter = sectionReset,
                        compactGridMode = settings.pickerCompactGrid,
                        pickVerseMode = settings.pickerPickVerseMode,
                        filteredBooks = filterBooks(books, state.quickRefInput, sectionReset, settings.canonOrder),
                        parsedQuickRef = parsed,
                    )
                }
            }
        }
    }

    private fun filterBooks(
        books: List<BookEntity>,
        rawQuery: String,
        sectionFilter: String,
        canonOrder: CanonOrder,
    ): List<BookEntity> {
        val bySection = when {
            sectionFilter == "ALL" -> books
            canonOrder == CanonOrder.PROTESTANT -> books.filter { it.testament == sectionFilter }
            else -> books.filter { it.tanakhSection.equals(sectionFilter, ignoreCase = true) }
        }
        // Extract alphabetic/leading book prefix (e.g. "1co 13" -> "1co") so live filtering works even with chapter numbers!
        val qTrim = rawQuery.trim()
        if (qTrim.isEmpty()) return bySection
        val bookPortion = qTrim.replace(Regex("""\s+\d.*$"""), "").trim()
        val compactQ = bookPortion.lowercase().replace(" ", "").replace(".", "")
        if (compactQ.isEmpty()) return bySection

        val parsedBookId = ReferenceParser.parse(qTrim, bySection)?.book?.id
        return bySection.filter { b ->
            b.id == parsedBookId ||
                b.name.lowercase().replace(" ", "").contains(compactQ) ||
                b.shortName.lowercase().replace(" ", "").contains(compactQ) ||
                b.code.lowercase().startsWith(compactQ) ||
                b.toc2.lowercase().replace(" ", "").contains(compactQ) ||
                b.toc3.lowercase().replace(" ", "").contains(compactQ)
        }
    }

    fun setSectionFilter(section: String) {
        _uiState.update { state ->
            state.copy(
                activeSectionFilter = section,
                filteredBooks = filterBooks(state.books, state.quickRefInput, section, state.canonOrder),
            )
        }
    }

    fun toggleCompactGridMode() {
        val next = !_uiState.value.compactGridMode
        _uiState.update { it.copy(compactGridMode = next) }
        viewModelScope.launch { prefsRepo.updatePickerCompactGrid(next) }
    }

    fun togglePickVerseMode() {
        val next = !_uiState.value.pickVerseMode
        _uiState.update { it.copy(pickVerseMode = next) }
        viewModelScope.launch { prefsRepo.updatePickerPickVerseMode(next) }
    }

    fun selectBook(book: BookEntity) {
        selectBookJob?.cancel()
        _uiState.update {
            it.copy(
                selectedBook = book,
                selectedBookChapters = emptyList(),
                selectedChapterForVerses = null,
                selectedChapterMaxVerse = 1,
                showPericopesTab = false,
            )
        }
        selectBookJob = viewModelScope.launch {
            val content = bibleRepo.getBookContent(book.id)
            _uiState.update { state ->
                if (state.selectedBook?.id != book.id) return@update state
                state.copy(
                    selectedBookChapters = content.chapters,
                    pericopes = content.headings,
                )
            }
        }
    }

    fun selectChapterForVerseGrid(chapterNumber: Int) {
        val state = _uiState.value
        val book = state.selectedBook ?: return
        selectBookJob?.cancel()
        selectBookJob = viewModelScope.launch {
            val content = bibleRepo.getBookContent(book.id)
            val ch = content.chapters.firstOrNull { it.chapterNumber == chapterNumber }
            val maxV = content.maxVerseForChapter(chapterNumber)
            _uiState.update { cur ->
                if (cur.selectedBook?.id != book.id) return@update cur
                cur.copy(
                    selectedBookChapters = content.chapters,
                    pericopes = content.headings,
                    selectedChapterForVerses = ch,
                    selectedChapterMaxVerse = maxV,
                )
            }
        }
    }

    fun clearSelectedChapter() {
        _uiState.update { it.copy(selectedChapterForVerses = null) }
    }

    fun clearSelectedBook() {
        selectBookJob?.cancel()
        _uiState.update {
            it.copy(
                selectedBook = null,
                selectedBookChapters = emptyList(),
                selectedChapterForVerses = null,
                selectedChapterMaxVerse = 1,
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
        _uiState.update { state ->
            val parsed = ReferenceParser.parse(input, state.books)
            state.copy(
                quickRefInput = input,
                parsedQuickRef = parsed,
                filteredBooks = filterBooks(state.books, input, state.activeSectionFilter, state.canonOrder),
            )
        }
    }
}
