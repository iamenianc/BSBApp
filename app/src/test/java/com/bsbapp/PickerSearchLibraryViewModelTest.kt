package com.bsbapp

import com.bsbapp.data.bible.SearchHitRow
import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.SearchScopeFilter
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.ui.library.DeletedArchiveItem
import com.bsbapp.ui.library.LibraryViewModel
import com.bsbapp.ui.picker.PickerViewModel
import com.bsbapp.ui.search.SearchViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PickerSearchLibraryViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    // --- PickerViewModel ---

    @Test
    fun pickerFiltersBySectionCanonOrderAndLiveQuickRefWithTrailingDigits() = runTest(mainRule.dispatcher) {
        val store = TestFixtures.createRichFakeStore()
        val bibleRepo = BibleRepository(store, mainRule.dispatcher)
        val dao = FakeUserDao()
        val userRepo = UserDataRepository(dao, mainRule.dispatcher)
        val prefs = FakeReaderPreferencesStore(ReaderSettings())

        userRepo.recordBookProgress(19, 1, 2)
        val vm = PickerViewModel(bibleRepo, userRepo, prefs)
        runCurrent()

        assertEquals(10, vm.uiState.value.books.size)
        assertEquals(VerseId.of(19, 1, 2), vm.uiState.value.bookProgressById[19]?.verseId)

        // Filter OT vs NT in Protestant canon
        vm.setSectionFilter("NT")
        assertTrue(vm.uiState.value.filteredBooks.all { it.testament == "NT" })

        // Switching canon to TANAKH resets section filter to ALL and re-sorts books
        vm.toggleCanonOrder(CanonOrder.TANAKH)
        runCurrent()
        assertEquals(CanonOrder.TANAKH, vm.uiState.value.canonOrder)
        assertEquals("ALL", vm.uiState.value.activeSectionFilter)

        // Filter by Tanakh section Ketuvim
        vm.setSectionFilter("Ketuvim")
        assertTrue(vm.uiState.value.filteredBooks.all { it.tanakhSection == "Ketuvim" })

        // Reset to ALL and test live quick-ref with trailing digits ("1co 13 4")
        vm.setSectionFilter("ALL")
        vm.onQuickRefChanged("1co 13 4")
        assertEquals("1CO", vm.uiState.value.parsedQuickRef?.book?.code)
        assertEquals(13, vm.uiState.value.parsedQuickRef?.startChapter)
        assertEquals(4, vm.uiState.value.parsedQuickRef?.startVerse)
        assertEquals(listOf("1CO"), vm.uiState.value.filteredBooks.map { it.code })
    }

    @Test
    fun pickerBookChapterVerseSelectionAndPreferenceToggles() = runTest(mainRule.dispatcher) {
        val store = TestFixtures.createRichFakeStore()
        val bibleRepo = BibleRepository(store, mainRule.dispatcher)
        val dao = FakeUserDao()
        val userRepo = UserDataRepository(dao, mainRule.dispatcher)
        val prefs = FakeReaderPreferencesStore(ReaderSettings())
        val vm = PickerViewModel(bibleRepo, userRepo, prefs)
        runCurrent()

        val gen = vm.uiState.value.books.first { it.code == "GEN" }
        vm.selectBook(gen)
        runCurrent()
        assertEquals(2, vm.uiState.value.selectedBookChapters.size)
        assertEquals(1, vm.uiState.value.pericopes.size) // "The Creation"

        vm.selectChapterForVerseGrid(1)
        runCurrent()
        assertEquals(1, vm.uiState.value.selectedChapterForVerses?.chapterNumber)
        assertEquals(3, vm.uiState.value.selectedChapterMaxVerse)

        vm.setPericopesTab(true)
        assertTrue(vm.uiState.value.showPericopesTab)
        assertNull(vm.uiState.value.selectedChapterForVerses)

        vm.clearSelectedBook()
        assertNull(vm.uiState.value.selectedBook)
        assertTrue(vm.uiState.value.selectedBookChapters.isEmpty())

        vm.toggleCompactGridMode()
        vm.togglePickVerseMode()
        runCurrent()
        assertTrue(prefs.currentSettings().pickerCompactGrid)
        assertTrue(prefs.currentSettings().pickerPickVerseMode)
    }

    // --- SearchViewModel ---

    @Test
    fun searchViewModelDebouncesQueriesParsesRefsAndEnforcesFilterExclusivity() = runTest(mainRule.dispatcher) {
        val store = TestFixtures.createRichFakeStore()
        store.verseSearchHandler = { q ->
            listOf(SearchHitRow(1, 1, 1, 1, 101, "In the beginning God created the light.", -1.0))
        }
        val bibleRepo = BibleRepository(store, mainRule.dispatcher)
        val vm = SearchViewModel(bibleRepo)
        runCurrent()

        // 1-char query does not execute search
        vm.onQueryChanged("a")
        advanceTimeBy(150L)
        runCurrent()
        assertFalse(vm.uiState.value.hasSearched)
        assertTrue(store.verseSearchCalls.isEmpty())

        // Rapid typing cancels previous debounced search
        vm.onQueryChanged("li")
        advanceTimeBy(40L)
        vm.onQueryChanged("light")
        advanceTimeBy(100L)
        runCurrent()
        assertEquals(1, store.verseSearchCalls.size)
        assertTrue(vm.uiState.value.hasSearched)
        assertEquals(1, vm.uiState.value.results.size)

        // Toggle current book filter clears scope & genre; setScope clears selectedBookId
        vm.setGenre("Pentateuch")
        runCurrent()
        assertEquals("Pentateuch", vm.uiState.value.selectedGenre)

        vm.toggleCurrentBookFilter(43)
        runCurrent()
        assertEquals(43, vm.uiState.value.selectedBookId)
        assertEquals(SearchScopeFilter.ALL, vm.uiState.value.scope)
        assertNull(vm.uiState.value.selectedGenre)

        // syncCurrentBook clears selectedBookId when reader switches to another book
        vm.syncCurrentBook(19)
        runCurrent()
        assertNull(vm.uiState.value.selectedBookId)

        // Toggling case sensitivity triggers immediate search
        val beforeCalls = store.verseSearchCalls.size
        vm.toggleCaseSensitive()
        runCurrent()
        assertTrue(vm.uiState.value.caseSensitive)
        assertEquals(beforeCalls + 1, store.verseSearchCalls.size)

        // Shorthand reference parses immediately alongside search
        vm.onQueryChanged("jn 3:16")
        assertEquals("JHN", vm.uiState.value.parsedReference?.book?.code)
        assertEquals(3, vm.uiState.value.parsedReference?.startChapter)
        assertEquals(16, vm.uiState.value.parsedReference?.startVerse)
    }

    // --- LibraryViewModel ---

    @Test
    fun libraryViewModelDeletesRestoresViaUndoAndAutoDismissesAfterFiveSeconds() = runTest(mainRule.dispatcher) {
        val store = TestFixtures.createRichFakeStore()
        val bibleRepo = BibleRepository(store, mainRule.dispatcher)
        val dao = FakeUserDao()
        val userRepo = UserDataRepository(dao, mainRule.dispatcher)

        userRepo.saveHighlight(
            HighlightEntity(
                verseId = VerseId.of(1, 1, 1), endVerseId = VerseId.of(1, 1, 1),
                startWordIdx = 0, endWordIdx = 2, prefixQuote = "", exactQuote = "In the beginning", suffixQuote = "",
                colorKey = "OCHRE", styleKey = "WASH", createdAt = 1L,
            )
        )
        userRepo.saveNote(
            NoteEntity(
                verseId = VerseId.of(19, 1, 1), endVerseId = VerseId.of(19, 1, 1),
                startWordIdx = 0, endWordIdx = 2, prefixQuote = "", exactQuote = "The LORD", suffixQuote = "",
                body = "Shepherd note", createdAt = 1L, updatedAt = 1L,
            )
        )
        userRepo.toggleBookmark(43, 3, 16, "John 3:16")

        val vm = LibraryViewModel(bibleRepo, userRepo)
        runCurrent()
        assertEquals(10, vm.uiState.value.booksById.size)
        assertEquals(1, vm.uiState.value.highlights.size)
        assertEquals(1, vm.uiState.value.notes.size)
        assertEquals(1, vm.uiState.value.bookmarks.size)

        // Delete note -> undo restores it
        val note = vm.uiState.value.notes.single()
        vm.deleteNote(note)
        runCurrent()
        assertTrue(vm.uiState.value.notes.isEmpty())
        assertTrue(vm.uiState.value.pendingUndo is DeletedArchiveItem.Note)

        vm.undoLastDelete()
        runCurrent()
        assertEquals(1, vm.uiState.value.notes.size)
        assertNull(vm.uiState.value.pendingUndo)

        // Delete highlight -> undo restores it
        val hl = vm.uiState.value.highlights.single()
        vm.deleteHighlight(hl)
        runCurrent()
        assertTrue(vm.uiState.value.highlights.isEmpty())
        assertTrue(vm.uiState.value.pendingUndo is DeletedArchiveItem.Highlight)
        vm.undoLastDelete()
        runCurrent()
        assertEquals(1, vm.uiState.value.highlights.size)

        // Delete bookmark -> auto-dismisses pendingUndo after 5000ms
        val bm = vm.uiState.value.bookmarks.single()
        vm.deleteBookmark(bm)
        runCurrent()
        assertTrue(vm.uiState.value.bookmarks.isEmpty())
        assertTrue(vm.uiState.value.pendingUndo is DeletedArchiveItem.Bookmark)

        advanceTimeBy(5100L)
        runCurrent()
        assertNull(vm.uiState.value.pendingUndo)
    }
}
