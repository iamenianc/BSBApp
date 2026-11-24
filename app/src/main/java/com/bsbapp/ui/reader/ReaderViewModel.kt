package com.bsbapp.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.FootnoteEntity
import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.LastReadPosition
import com.bsbapp.data.prefs.PageTapMode
import com.bsbapp.data.prefs.ReaderBounds
import com.bsbapp.data.prefs.ReaderPreferencesStore
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.prefs.ReadingTheme
import kotlin.math.roundToInt
import com.bsbapp.data.repository.AnnotationAnchorResolver
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.repository.CrossRefPreview
import com.bsbapp.data.repository.FootnoteSpanItem
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
}

class ReaderViewModel(
    private val bibleRepo: BibleRepository,
    private val userRepo: UserDataRepository,
    private val prefsRepo: ReaderPreferencesStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val annotationJobsByBook = LinkedHashMap<Int, Job>()
    private var appendScrollBookJob: Job? = null
    private var prependScrollBookJob: Job? = null
    private var peekDismissJob: Job? = null
    private var arrivalPulseJob: Job? = null
    private var messageDismissJob: Job? = null
    private var undoDismissJob: Job? = null
    private var persistPositionJob: Job? = null
    private var activePinchFontSizeSp: Float? = null

    init {
        viewModelScope.launch {
            val initialSettings = prefsRepo.currentSettings()
            _uiState.update { it.copy(settings = initialSettings) }

            val books = bibleRepo.getBooks(initialSettings.canonOrder)
            _uiState.update { it.copy(allBooks = books) }

            // Direct launch straight to exact last-read block + proportional offset (Fixes 2 & 7)
            openPassageInternal(
                bookId = initialSettings.lastRead.bookId,
                chapterNumber = initialSettings.lastRead.chapterNumber,
                verseNumber = initialSettings.lastRead.verseNumber,
                pushReturnPoint = false,
                recordInHistory = false,
                highlightArrival = false,
                restoreBlockId = initialSettings.lastRead.blockId,
                restoreScrollFraction = initialSettings.lastRead.blockScrollFraction,
                restoreCharOffset = initialSettings.lastRead.charOffset,
            )

            prefsRepo.settingsFlow.collectLatest { updated ->
                val canonChanged = updated.canonOrder != _uiState.value.settings.canonOrder
                val updatedBooks = if (canonChanged) bibleRepo.getBooks(updated.canonOrder) else _uiState.value.allBooks
                val effectiveSettings = activePinchFontSizeSp?.let { pinnedSp ->
                    updated.copy(fontSizeSp = pinnedSp)
                } ?: updated
                _uiState.update { state ->
                    val resetLoaded = if (canonChanged && state.bookContent != null) {
                        listOf(state.bookContent)
                    } else {
                        state.loadedScrollBooks
                    }
                    state.copy(
                        settings = effectiveSettings,
                        allBooks = updatedBooks,
                        loadedScrollBooks = resetLoaded,
                    )
                }
                if (canonChanged) {
                    _uiState.value.bookContent?.let { syncAnnotationObservers(setOf(it.book.id)) }
                }
            }
        }
    }

    fun jumpToPassage(
        bookId: Int,
        chapterNumber: Int,
        verseNumber: Int = 1,
        pushBackStack: Boolean = true,
    ) {
        viewModelScope.launch {
            val resolved = bibleRepo.resolveJumpTarget(bookId, chapterNumber, verseNumber)
            openPassageInternal(
                bookId = resolved.bookId,
                chapterNumber = resolved.chapterNumber,
                verseNumber = resolved.verseNumber,
                pushReturnPoint = pushBackStack,
                recordInHistory = true,
                highlightArrival = true,
            )
            if (resolved.autoOpenFootnoteId != null) {
                openReferencesForVerse(
                    chapterNumber = resolved.chapterNumber,
                    verseNumber = resolved.verseNumber,
                    focusedFootnoteId = resolved.autoOpenFootnoteId,
                    omittedRequestedVerse = resolved.omittedRequestedVerse,
                )
            }
        }
    }

    fun returnToPreviousLocation() {
        val stack = _uiState.value.backStack
        if (stack.isNotEmpty()) {
            returnToBackStackIndex(stack.lastIndex)
        }
    }

    fun returnToBackStackIndex(index: Int) {
        val stack = _uiState.value.backStack
        val target = stack.getOrNull(index) ?: return
        _uiState.update { it.copy(backStack = stack.take(index)) }
        viewModelScope.launch {
            openPassageInternal(
                bookId = target.bookId,
                chapterNumber = target.chapterNumber,
                verseNumber = target.verseNumber,
                pushReturnPoint = false,
                recordInHistory = false,
                highlightArrival = true,
                restoreBlockId = target.blockId,
                restoreScrollFraction = target.blockScrollFraction,
            )
        }
    }

    fun navigateAdjacentBook(delta: Int, openAtBookEnd: Boolean = false) {
        val state = _uiState.value
        val books = state.allBooks
        val currentBook = state.currentBook ?: return
        val idx = books.indexOfFirst { it.id == currentBook.id }
        if (idx < 0) return
        val nextIdx = idx + delta
        if (nextIdx !in books.indices) return
        val nextBook = books[nextIdx]
        val targetChapter = if (delta < 0) nextBook.chapterCount else 1
        if (delta < 0 && openAtBookEnd) {
            viewModelScope.launch {
                openPassageInternal(
                    bookId = nextBook.id,
                    chapterNumber = targetChapter,
                    verseNumber = 1,
                    pushReturnPoint = false,
                    recordInHistory = true,
                    highlightArrival = false,
                    openAtBookEnd = true,
                )
            }
        } else {
            jumpToPassage(nextBook.id, targetChapter, 1, pushBackStack = false)
        }
    }

    fun navigateAdjacentChapter(delta: Int) {
        val state = _uiState.value
        val book = state.currentBook ?: return
        val nextCh = state.currentChapter + delta
        when {
            nextCh in 1..book.chapterCount -> {
                jumpToPassage(book.id, nextCh, 1, pushBackStack = false)
            }
            nextCh < 1 -> navigateAdjacentBook(-1, openAtBookEnd = false)
            else -> navigateAdjacentBook(1, openAtBookEnd = false)
        }
    }

    private suspend fun openPassageInternal(
        bookId: Int,
        chapterNumber: Int,
        verseNumber: Int,
        pushReturnPoint: Boolean,
        recordInHistory: Boolean,
        highlightArrival: Boolean,
        restoreBlockId: Int = 0,
        restoreScrollFraction: Float = 0f,
        restoreCharOffset: Int = 0,
        openAtBookEnd: Boolean = false,
    ) {
        val current = _uiState.value
        val newStack = if (pushReturnPoint && current.currentBook != null) {
            val curBook = current.currentBook!!
            if (curBook.id != bookId || current.currentChapter != chapterNumber || current.currentVerse != verseNumber) {
                (current.backStack + JumpReturnPoint(
                    bookId = curBook.id,
                    bookShortName = curBook.shortName,
                    chapterNumber = current.currentChapter,
                    verseNumber = current.currentVerse,
                    blockId = current.currentBlockId,
                    blockScrollFraction = current.currentBlockScrollFraction,
                )).takeLast(12)
            } else {
                current.backStack
            }
        } else {
            current.backStack
        }

        val content = bibleRepo.getBookContent(bookId)
        val clampedChapter: Int
        val clampedVerse: Int
        val targetIdx: Int
        val targetBlock: BlockEntity?
        val computedFraction: Float

        if (openAtBookEnd && content.blocks.isNotEmpty()) {
            targetIdx = content.blocks.indexOfLast {
                it.isHeading == 0 && it.isParallelRef == 0 && it.style != "b"
            }.takeIf { it >= 0 } ?: content.blocks.lastIndex
            targetBlock = content.blocks.getOrNull(targetIdx)
            clampedChapter = (targetBlock?.chapterNumber ?: content.book.chapterCount).coerceIn(1, content.book.chapterCount)
            clampedVerse = (targetBlock?.endVerse ?: targetBlock?.startVerse ?: 1).coerceAtLeast(1)
            computedFraction = 0f
        } else {
            clampedChapter = chapterNumber.coerceIn(1, content.book.chapterCount)
            clampedVerse = verseNumber.coerceAtLeast(1)
            val restoredIdx = if (restoreBlockId > 0) {
                content.blocks.indexOfFirst { it.id == restoreBlockId }.takeIf { it >= 0 }
            } else null
            targetIdx = restoredIdx ?: content.firstBlockIndexFor(
                chapter = clampedChapter,
                verse = clampedVerse,
                includeHeadings = current.settings.showSectionHeadings,
            )
            targetBlock = content.blocks.getOrNull(targetIdx)

            // When jumping to a verse mid-way inside a long multi-verse prose block, compute its proportional offset!
            computedFraction = if (restoredIdx != null) {
                restoreScrollFraction.coerceIn(0f, 0.95f)
            } else if (targetBlock != null && clampedVerse > 1 && targetBlock.text.length > 180) {
                val seg = content.segmentsByBlock[targetBlock.id]?.firstOrNull { it.verseNumber == clampedVerse }
                if (seg != null && seg.startChar > 40) {
                    ((seg.startChar.toFloat() / targetBlock.text.length.toFloat()) - 0.08f).coerceIn(0f, 0.85f)
                } else 0f
            } else 0f
        }
        val targetBlockId = targetBlock?.id ?: 0
        val computedCharOffset = when {
            openAtBookEnd && targetBlock != null -> targetBlock.text.length
            restoreBlockId > 0 && restoreCharOffset > 0 && targetBlock != null ->
                restoreCharOffset.coerceIn(0, targetBlock.text.length)
            targetBlock != null && clampedVerse > 1 ->
                content.segmentsByBlock[targetBlock.id]?.firstOrNull { it.verseNumber == clampedVerse }?.startChar ?: 0
            else -> 0
        }

        appendScrollBookJob?.cancel()
        prependScrollBookJob?.cancel()
        syncAnnotationObservers(setOf(content.book.id))

        val arrivalPeek = if (highlightArrival) {
            buildPeekCue(content, clampedChapter, clampedVerse, targetBlockId)
        } else {
            null
        }

        _uiState.update {
            it.copy(
                isReady = true,
                bookContent = content,
                loadedScrollBooks = listOf(content),
                currentChapter = clampedChapter,
                currentVerse = clampedVerse,
                currentBlockId = targetBlockId,
                currentBlockScrollFraction = computedFraction,
                currentCharOffset = computedCharOffset,
                targetBlockIndex = targetIdx,
                targetScrollFraction = computedFraction,
                targetCharOffset = computedCharOffset,
                scrollRequestNonce = it.scrollRequestNonce + 1L,
                backStack = newStack,
                chromeVisible = false,
                displaySheetVisible = false,
                activeSelection = null,
                referenceSheet = null,
                versePeek = arrivalPeek,
                arrivalHighlightVerse = if (highlightArrival && clampedVerse > 1) (clampedChapter to clampedVerse) else null,
            )
        }

        if (highlightArrival) {
            schedulePeekDismiss(3800L)
            if (clampedVerse > 1) {
                arrivalPulseJob?.cancel()
                arrivalPulseJob = viewModelScope.launch {
                    delay(2400L)
                    _uiState.update { it.copy(arrivalHighlightVerse = null) }
                }
            }
        }

        prefsRepo.saveLastRead(
            LastReadPosition(
                bookId = content.book.id,
                bookName = content.book.name,
                chapterNumber = clampedChapter,
                verseNumber = clampedVerse,
                blockId = targetBlockId,
                blockScrollFraction = computedFraction,
                charOffset = computedCharOffset,
            )
        )
        userRepo.recordBookProgress(content.book.id, clampedChapter, clampedVerse)
        if (recordInHistory) {
            userRepo.recordHistory(content.book.id, clampedChapter, clampedVerse)
        }
    }

    private fun contentForBook(bookId: Int?): BookContent? {
        val state = _uiState.value
        if (bookId == null || bookId <= 0) return state.bookContent
        return state.loadedScrollBooks.firstOrNull { it.book.id == bookId }
            ?: state.bookContent?.takeIf { it.book.id == bookId }
            ?: state.bookContent
    }

    private fun syncAnnotationObservers(activeBookIds: Set<Int>) {
        val toRemove = annotationJobsByBook.keys.filter { it !in activeBookIds }
        for (id in toRemove) {
            annotationJobsByBook.remove(id)?.cancel()
        }
        if (toRemove.isNotEmpty()) {
            _uiState.update { state ->
                state.copy(
                    highlightsByBook = state.highlightsByBook - toRemove.toSet(),
                    notesByBook = state.notesByBook - toRemove.toSet(),
                )
            }
        }
        for (bookId in activeBookIds) {
            if (bookId in annotationJobsByBook) continue
            annotationJobsByBook[bookId] = viewModelScope.launch {
                launch {
                    userRepo.observeHighlightsForBook(bookId).collectLatest { list ->
                        _uiState.update { it.copy(highlightsByBook = it.highlightsByBook + (bookId to list)) }
                    }
                }
                launch {
                    userRepo.observeNotesForBook(bookId).collectLatest { list ->
                        _uiState.update { it.copy(notesByBook = it.notesByBook + (bookId to list)) }
                    }
                }
            }
        }
    }

    /**
     * Seamlessly appends the next canonical book to the continuous vertical scroll stream
     * when the reader approaches the end of the currently loaded books.
     */
    fun ensureNextBookLoadedForScroll() {
        if (appendScrollBookJob?.isActive == true) return
        val state = _uiState.value
        val books = state.allBooks
        val loaded = state.loadedScrollBooks
        val lastLoaded = loaded.lastOrNull() ?: return
        val idx = books.indexOfFirst { it.id == lastLoaded.book.id }
        if (idx < 0 || idx + 1 >= books.size) return
        val nextBookId = books[idx + 1].id
        if (loaded.any { it.book.id == nextBookId }) return
        val expectedNonce = state.scrollRequestNonce

        appendScrollBookJob = viewModelScope.launch {
            val nextContent = bibleRepo.getBookContent(nextBookId)
            var activeIds: Set<Int>? = null
            _uiState.update { cur ->
                if (cur.scrollRequestNonce != expectedNonce) return@update cur
                if (cur.loadedScrollBooks.any { it.book.id == nextContent.book.id }) return@update cur
                var updated = cur.loadedScrollBooks + nextContent
                val curIdx = updated.indexOfFirst { it.book.id == cur.bookContent?.book?.id }
                if (updated.size > 5 && curIdx >= 3) {
                    updated = updated.drop(1)
                }
                activeIds = updated.map { it.book.id }.toSet()
                cur.copy(loadedScrollBooks = updated)
            }
            activeIds?.let { syncAnnotationObservers(it) }
        }
    }

    /**
     * Seamlessly prepends the previous canonical book to the continuous vertical scroll stream
     * when the reader scrolls near the top of the first loaded book.
     */
    fun ensurePreviousBookLoadedForScroll() {
        if (prependScrollBookJob?.isActive == true) return
        val state = _uiState.value
        val books = state.allBooks
        val loaded = state.loadedScrollBooks
        val firstLoaded = loaded.firstOrNull() ?: return
        val idx = books.indexOfFirst { it.id == firstLoaded.book.id }
        if (idx <= 0) return
        val prevBookId = books[idx - 1].id
        if (loaded.any { it.book.id == prevBookId }) return
        val expectedNonce = state.scrollRequestNonce

        prependScrollBookJob = viewModelScope.launch {
            val prevContent = bibleRepo.getBookContent(prevBookId)
            var activeIds: Set<Int>? = null
            _uiState.update { cur ->
                if (cur.scrollRequestNonce != expectedNonce) return@update cur
                if (cur.loadedScrollBooks.any { it.book.id == prevContent.book.id }) return@update cur
                var updated = listOf(prevContent) + cur.loadedScrollBooks
                val curIdx = updated.indexOfFirst { it.book.id == cur.bookContent?.book?.id }
                if (updated.size > 5 && curIdx >= 0 && curIdx <= updated.lastIndex - 3) {
                    updated = updated.dropLast(1)
                }
                activeIds = updated.map { it.book.id }.toSet()
                cur.copy(loadedScrollBooks = updated)
            }
            activeIds?.let { syncAnnotationObservers(it) }
        }
    }

    fun onReadingPositionChanged(
        chapterNumber: Int,
        verseNumber: Int,
        blockId: Int,
        scrollFraction: Float = 0f,
        dissolveChrome: Boolean = true,
        charOffset: Int = 0,
        bookId: Int? = null,
    ) {
        val stateBefore = _uiState.value
        val activeContent = if (bookId != null && bookId != stateBefore.bookContent?.book?.id) {
            stateBefore.loadedScrollBooks.firstOrNull { it.book.id == bookId } ?: stateBefore.bookContent
        } else {
            stateBefore.bookContent
        } ?: return
        val book = activeContent.book
        val clampedFrac = scrollFraction.coerceIn(0f, 0.98f)
        val clampedChar = charOffset.coerceAtLeast(0)
        _uiState.update { state ->
            state.copy(
                bookContent = activeContent,
                currentChapter = chapterNumber,
                currentVerse = verseNumber.coerceAtLeast(1),
                currentBlockId = blockId,
                currentBlockScrollFraction = clampedFrac,
                currentCharOffset = clampedChar,
                chromeVisible = if (dissolveChrome) false else state.chromeVisible,
                versePeek = if (dissolveChrome) null else state.versePeek,
            )
        }
        persistPositionJob?.cancel()
        persistPositionJob = viewModelScope.launch {
            delay(250)
            prefsRepo.saveLastRead(
                LastReadPosition(
                    bookId = book.id,
                    bookName = book.name,
                    chapterNumber = chapterNumber,
                    verseNumber = verseNumber.coerceAtLeast(1),
                    blockId = blockId,
                    blockScrollFraction = clampedFrac,
                    charOffset = clampedChar,
                )
            )
            userRepo.recordBookProgress(book.id, chapterNumber, verseNumber.coerceAtLeast(1))
        }
    }

    fun toggleChrome() {
        _uiState.update { it.copy(chromeVisible = !it.chromeVisible, activeSelection = null, displaySheetVisible = false) }
    }

    fun showChrome() {
        _uiState.update { it.copy(chromeVisible = true, activeSelection = null, displaySheetVisible = false) }
    }

    fun dismissChrome() {
        _uiState.update { it.copy(chromeVisible = false) }
    }

    fun openDisplaySheet() {
        peekDismissJob?.cancel()
        _uiState.update {
            it.copy(
                displaySheetVisible = true,
                chromeVisible = false,
                versePeek = null,
                activeSelection = null,
                referenceSheet = null,
                noteEditor = null,
            )
        }
    }

    fun dismissDisplaySheet() {
        _uiState.update { it.copy(displaySheetVisible = false) }
    }

    /**
     * Unified Center-Zone Tap Contract (Item #13):
     * Tapping empty margin whitespace behaves identically to tapping Scripture text —
     * dismissing any open overlay/chrome/peek/selection cleanly in one tap, or summoning
     * BOTH the navigation chrome AND a contextual VersePeekCue for the active reading verse.
     */
    fun onMarginOrWhitespaceTapped() {
        val state = _uiState.value
        if (state.noteEditor != null) {
            if (!state.noteEditor.hasUnsavedChanges) {
                _uiState.update { it.copy(noteEditor = null) }
            }
            return
        }
        if (state.referenceSheet != null) {
            _uiState.update { it.copy(referenceSheet = null) }
            return
        }
        if (state.displaySheetVisible) {
            _uiState.update { it.copy(displaySheetVisible = false) }
            return
        }
        if (state.activeSelection != null) {
            clearSelection()
            return
        }
        if (state.chromeVisible || state.versePeek != null) {
            peekDismissJob?.cancel()
            _uiState.update { it.copy(chromeVisible = false, versePeek = null) }
            return
        }
        val content = state.bookContent ?: return
        val peek = buildPeekCue(content, state.currentChapter, state.currentVerse, state.currentBlockId)
        peekDismissJob?.cancel()
        _uiState.update {
            it.copy(
                chromeVisible = true,
                versePeek = peek,
            )
        }
    }

    /**
     * Returns true when [rawCharOffset] inside [block] lands on an existing highlight,
     * allowing Rule 15 hit-target priority to edit the highlight instead of turning a page
     * when opt-in edge-tap pagination is active.
     */
    fun hasHighlightAt(block: BlockEntity, rawCharOffset: Int): Boolean {
        val state = _uiState.value
        val content = contentForBook(block.bookId) ?: return false
        val highlights = state.highlightsByBook[content.book.id].orEmpty()
        if (highlights.isEmpty()) return false
        val segs = content.segmentsByBlock[block.id].orEmpty()
        val tappedSeg = segs.firstOrNull { rawCharOffset in it.startChar..it.endChar } ?: return false
        val segText = block.text.substring(
            tappedSeg.startChar.coerceIn(0, block.text.length),
            tappedSeg.endChar.coerceIn(0, block.text.length),
        )
        val localChar = (rawCharOffset - tappedSeg.startChar).coerceIn(0, segText.length)
        val tappedWord = AnnotationAnchorResolver.findWordAtChar(segText, localChar)
        val wholeWordIdx = if (tappedWord != null) {
            content.wordOffsetForSegment(tappedSeg) + tappedWord.wordIndex
        } else {
            -1
        }
        val verseNum = tappedSeg.verseNumber
        return highlights.any { hl ->
            hl.chapterNumber == block.chapterNumber && when {
                hl.startVerse == hl.endVerse ->
                    verseNum == hl.startVerse && wholeWordIdx >= 0 && wholeWordIdx in hl.startWordIdx..hl.endWordIdx
                else -> verseNum in hl.startVerse..hl.endVerse
            }
        }
    }

    fun onVerseTapped(block: BlockEntity, rawCharOffset: Int) {
        val content = contentForBook(block.bookId) ?: return
        val state = _uiState.value

        // Item 8: Dismiss any open sheet first before touching the scripture canvas (protect unsaved note edits!)
        if (state.noteEditor != null) {
            if (!state.noteEditor.hasUnsavedChanges) {
                _uiState.update { it.copy(noteEditor = null) }
            }
            return
        }
        if (state.referenceSheet != null) {
            _uiState.update { it.copy(referenceSheet = null) }
            return
        }
        if (state.displaySheetVisible) {
            _uiState.update { it.copy(displaySheetVisible = false) }
            return
        }
        // Item 10: Single tap outside active selection dismisses selection
        if (state.activeSelection != null) {
            clearSelection()
            return
        }
        // Item 7: Second tap dismisses both chrome and verse peek cleanly
        if (state.chromeVisible || state.versePeek != null) {
            peekDismissJob?.cancel()
            _uiState.update { it.copy(chromeVisible = false, versePeek = null) }
            return
        }

        val segs = content.segmentsByBlock[block.id].orEmpty()
        val tappedSeg = segs.firstOrNull { rawCharOffset in it.startChar..it.endChar }
            ?: segs.minByOrNull { seg ->
                when {
                    rawCharOffset < seg.startChar -> seg.startChar - rawCharOffset
                    rawCharOffset > seg.endChar -> rawCharOffset - seg.endChar
                    else -> 0
                }
            }
        val verseNum = tappedSeg?.verseNumber
            ?: block.startVerse
            ?: state.currentVerse

        val bookHls = state.highlightsByBook[content.book.id].orEmpty()
        // Item 12: 1-tap highlight editing — tapping directly on an existing highlight opens CompactSelectionBar
        if (tappedSeg != null && bookHls.isNotEmpty()) {
            val segText = block.text.substring(
                tappedSeg.startChar.coerceIn(0, block.text.length),
                tappedSeg.endChar.coerceIn(0, block.text.length),
            )
            val localChar = (rawCharOffset - tappedSeg.startChar).coerceIn(0, segText.length)
            val tappedWord = AnnotationAnchorResolver.findWordAtChar(segText, localChar)
            val wholeWordIdx = if (tappedWord != null) {
                content.wordOffsetForSegment(tappedSeg) + tappedWord.wordIndex
            } else {
                -1
            }
            val tappedHl = bookHls.firstOrNull { hl ->
                hl.chapterNumber == block.chapterNumber && when {
                    hl.startVerse == hl.endVerse ->
                        verseNum == hl.startVerse && wholeWordIdx >= 0 && wholeWordIdx in hl.startWordIdx..hl.endWordIdx
                    else -> verseNum in hl.startVerse..hl.endVerse
                }
            }
            if (tappedHl != null) {
                openExistingHighlightForEditing(content, block, tappedHl)
                return
            }
        }

        val peek = buildPeekCue(content, block.chapterNumber, verseNum, block.id)

        // Item 7: Single center-zone tap summons both VersePeekPill and bottom navigation dock together
        peekDismissJob?.cancel()
        _uiState.update {
            it.copy(
                versePeek = peek,
                chromeVisible = true,
                bookContent = content,
                currentChapter = block.chapterNumber,
                currentVerse = verseNum,
                currentBlockId = block.id,
            )
        }
    }

    private fun openExistingHighlightForEditing(
        content: BookContent,
        tappedBlock: BlockEntity,
        hl: HighlightEntity,
    ) {
        val isMulti = hl.endVerse > hl.startVerse
        val (startBlkId, endBlkId) = resolveSelectionBlockBounds(
            content = content,
            chapterNumber = hl.chapterNumber,
            startVerse = hl.startVerse,
            endVerse = hl.endVerse,
            startWordIdx = hl.startWordIdx,
            endWordIdx = hl.endWordIdx,
            isMultiVerse = isMulti,
            fallbackBlockId = tappedBlock.id,
        )
        val singleRange = if (!isMulti && startBlkId == endBlkId) {
            resolveSingleBlockRawRange(content, startBlkId, hl.startVerse, hl.startWordIdx, hl.endWordIdx)
        } else {
            null
        }
        val quote = hl.exactQuote.ifBlank {
            if (isMulti) {
                (hl.startVerse..hl.endVerse).mapNotNull { v ->
                    content.verseText(hl.chapterNumber, v).takeIf { it.isNotEmpty() }
                }.joinToString("\n")
            } else {
                content.verseText(hl.chapterNumber, hl.startVerse)
            }
        }
        peekDismissJob?.cancel()
        _uiState.update {
            it.copy(
                activeSelection = ActiveWordSelection(
                    bookId = content.book.id,
                    anchorBlockId = startBlkId,
                    chapterNumber = hl.chapterNumber,
                    startVerse = hl.startVerse,
                    endVerse = hl.endVerse,
                    startWordIdx = hl.startWordIdx,
                    endWordIdx = hl.endWordIdx,
                    isMultiVerseOrWholeVerse = isMulti,
                    singleBlockRawRange = singleRange,
                    exactQuote = quote,
                    prefixQuote = hl.prefixQuote,
                    suffixQuote = hl.suffixQuote,
                    existingHighlightId = hl.id,
                    existingHighlightColorKey = hl.colorKey,
                    existingHighlightStyleKey = hl.styleKey,
                    startBlockId = startBlkId,
                    endBlockId = endBlkId,
                ),
                chromeVisible = false,
                displaySheetVisible = false,
                versePeek = null,
            )
        }
    }

    private fun buildPeekCue(content: BookContent, chapterNumber: Int, verseNumber: Int, blockId: Int): VersePeekCue {
        val fns = content.footnotesByVerse[chapterNumber to verseNumber].orEmpty()
        val xrefs = content.crossRefsByVerse[chapterNumber to verseNumber].orEmpty()
        val notes = _uiState.value.notesByBook[content.book.id].orEmpty().filter {
            it.chapterNumber == chapterNumber && verseNumber in it.startVerse..it.endVerse
        }
        return VersePeekCue(
            bookId = content.book.id,
            bookName = content.book.name,
            bookShortName = content.book.shortName,
            chapterNumber = chapterNumber,
            verseNumber = verseNumber,
            blockId = blockId,
            footnoteCount = fns.size,
            crossRefCount = xrefs.size,
            noteCount = notes.size,
        )
    }

    private fun schedulePeekDismiss(timeoutMs: Long) {
        peekDismissJob?.cancel()
        peekDismissJob = viewModelScope.launch {
            delay(timeoutMs)
            _uiState.update { it.copy(versePeek = null) }
        }
    }

    fun dismissVersePeek() {
        peekDismissJob?.cancel()
        _uiState.update { it.copy(versePeek = null) }
    }

    /**
     * Fix 6: Tapping a line-aligned margin cue loads ALL footnotes & cross-references across
     * the entire paragraph block (never hiding verse 7 behind verse 2!), while focusing the
     * specific tapped verse's note when provided.
     */
    fun openReferencesForBlock(block: BlockEntity, tappedVerse: Int? = null) {
        val content = contentForBook(block.bookId) ?: return
        viewModelScope.launch {
            val blockFns = content.footnotesByBlock[block.id].orEmpty()
            val blockXrefs = content.crossRefsByBlock[block.id].orEmpty()

            // If tappedVerse is inside a verse that also has footnotes on sibling poetic blocks, merge them cleanly
            val mergedFns = buildList {
                addAll(blockFns)
                if (tappedVerse != null) {
                    content.footnotesByVerse[block.chapterNumber to tappedVerse].orEmpty().forEach { fn ->
                        if (none { it.id == fn.id }) add(fn)
                    }
                }
            }.sortedWith(compareBy({ it.verseNumber }, { it.id }))

            val mergedXrefs = buildList {
                addAll(blockXrefs)
                if (tappedVerse != null) {
                    content.crossRefsByVerse[block.chapterNumber to tappedVerse].orEmpty().forEach { xr ->
                        if (none { it.id == xr.id }) add(xr)
                    }
                }
            }.sortedWith(compareBy({ it.sourceVerse }, { it.id }))

            val focusId = tappedVerse?.let { tv -> mergedFns.firstOrNull { it.verseNumber == tv }?.id }
            val sv = block.startVerse ?: tappedVerse ?: 1
            val ev = block.endVerse ?: sv
            val titleRange = if (tappedVerse != null && mergedFns.all { it.verseNumber == tappedVerse }) {
                "${content.book.name} ${block.chapterNumber}:$tappedVerse"
            } else if (ev > sv) {
                "${content.book.name} ${block.chapterNumber}:$sv–$ev"
            } else {
                "${content.book.name} ${block.chapterNumber}:$sv"
            }

            val parsedFns = mergedFns.map { it to bibleRepo.parseFootnoteSpans(it) }
            val previews = bibleRepo.getCrossRefPreviews(mergedXrefs, maxVerses = 20)

            _uiState.update {
                it.copy(
                    referenceSheet = ReferenceSheetState(
                        title = titleRange,
                        chapterNumber = block.chapterNumber,
                        verseNumber = tappedVerse ?: sv,
                        footnotes = parsedFns,
                        crossRefPreviews = previews,
                        focusedFootnoteId = focusId,
                        omittedVerseNotice = null,
                    ),
                    displaySheetVisible = false,
                    activeSelection = null,
                    versePeek = null,
                )
            }
        }
    }

    fun openReferencesForVerse(
        chapterNumber: Int,
        verseNumber: Int,
        focusedFootnoteId: Int? = null,
        omittedRequestedVerse: Int? = null,
        bookId: Int? = null,
    ) {
        val content = contentForBook(bookId) ?: return
        viewModelScope.launch {
            val fns = content.footnotesByVerse[chapterNumber to verseNumber].orEmpty()
            val xrefs = content.crossRefsByVerse[chapterNumber to verseNumber].orEmpty()
            val parsedFns = fns.map { it to bibleRepo.parseFootnoteSpans(it) }
            val previews = bibleRepo.getCrossRefPreviews(xrefs, maxVerses = 20)

            val notice = if (omittedRequestedVerse != null) {
                "${content.book.name} $chapterNumber:$omittedRequestedVerse is preserved in this manuscript footnote on verse $verseNumber."
            } else {
                null
            }

            _uiState.update {
                it.copy(
                    referenceSheet = ReferenceSheetState(
                        title = "${content.book.name} $chapterNumber:$verseNumber",
                        chapterNumber = chapterNumber,
                        verseNumber = verseNumber,
                        footnotes = parsedFns,
                        crossRefPreviews = previews,
                        focusedFootnoteId = focusedFootnoteId,
                        omittedVerseNotice = notice,
                    ),
                    displaySheetVisible = false,
                    activeSelection = null,
                    versePeek = null,
                )
            }
        }
    }

    fun dismissReferenceSheet() {
        _uiState.update { it.copy(referenceSheet = null) }
    }

    /**
     * Resolve (verseNumber, wholeVerseWordIdx) for a raw character offset in [block].
     */
    private fun resolveWholeVerseWordAt(
        content: BookContent,
        block: BlockEntity,
        rawCharOffset: Int,
    ): Pair<Int, Int>? {
        val segs = content.segmentsByBlock[block.id].orEmpty()
        if (segs.isEmpty()) return null
        val clamped = rawCharOffset.coerceIn(0, block.text.length)
        val seg = segs.firstOrNull { clamped in it.startChar..it.endChar }
            ?: segs.minByOrNull { s ->
                when {
                    clamped < s.startChar -> s.startChar - clamped
                    clamped > s.endChar -> clamped - s.endChar
                    else -> 0
                }
            }
            ?: return null
        val segText = block.text.substring(
            seg.startChar.coerceIn(0, block.text.length),
            seg.endChar.coerceIn(0, block.text.length),
        )
        val localChar = (clamped - seg.startChar).coerceIn(0, segText.length)
        val word = AnnotationAnchorResolver.findWordAtChar(segText, localChar) ?: return null
        val wholeIdx = content.wordOffsetForSegment(seg) + word.wordIndex
        return seg.verseNumber to wholeIdx
    }

    private fun resolveSelectionBlockBounds(
        content: BookContent,
        chapterNumber: Int,
        startVerse: Int,
        endVerse: Int,
        startWordIdx: Int,
        endWordIdx: Int,
        isMultiVerse: Boolean,
        fallbackBlockId: Int,
    ): Pair<Int, Int> {
        if (isMultiVerse || endVerse > startVerse) {
            val startSegs = content.segmentsForVerse(chapterNumber, startVerse)
            val endSegs = content.segmentsForVerse(chapterNumber, endVerse)
            val sId = startSegs.firstOrNull()?.first?.id ?: fallbackBlockId
            val eId = endSegs.lastOrNull()?.first?.id ?: fallbackBlockId
            return sId to eId
        }
        val verseSegs = content.segmentsForVerse(chapterNumber, startVerse)
        if (verseSegs.isEmpty()) return fallbackBlockId to fallbackBlockId
        var sId = verseSegs.first().first.id
        var eId = verseSegs.last().first.id
        for ((blk, seg) in verseSegs) {
            val segText = blk.text.substring(
                seg.startChar.coerceIn(0, blk.text.length),
                seg.endChar.coerceIn(0, blk.text.length),
            )
            val count = AnnotationAnchorResolver.tokenize(segText).size
            if (count == 0) continue
            val segStart = content.wordOffsetForSegment(seg)
            val segEnd = segStart + count - 1
            if (startWordIdx in segStart..segEnd) sId = blk.id
            if (endWordIdx in segStart..segEnd) eId = blk.id
        }
        return sId to eId
    }

    private fun resolveSingleBlockRawRange(
        content: BookContent,
        blockId: Int,
        verseNumber: Int,
        startWordIdx: Int,
        endWordIdx: Int,
    ): IntRange? {
        val blk = content.blocks.firstOrNull { it.id == blockId } ?: return null
        val seg = content.segmentsByBlock[blockId]?.firstOrNull { it.verseNumber == verseNumber } ?: return null
        val segText = blk.text.substring(
            seg.startChar.coerceIn(0, blk.text.length),
            seg.endChar.coerceIn(0, blk.text.length),
        )
        val tokens = AnnotationAnchorResolver.tokenize(segText)
        if (tokens.isEmpty()) return null
        val offset = content.wordOffsetForSegment(seg)
        val localS = (startWordIdx - offset).coerceIn(0, tokens.lastIndex)
        val localE = (endWordIdx - offset).coerceIn(localS, tokens.lastIndex)
        val rawS = seg.startChar + tokens[localS].startChar
        val rawE = seg.startChar + tokens[localE].endChar - 1
        return rawS..rawE
    }

    private fun updateWholeVerseWordBounds(
        content: BookContent,
        chapterNumber: Int,
        verseNumber: Int,
        newStartWord: Int,
        newEndWord: Int,
        fallbackBlockId: Int,
    ) {
        val fullVerseText = content.verseText(chapterNumber, verseNumber)
        val tokens = AnnotationAnchorResolver.tokenize(fullVerseText)
        if (tokens.isEmpty()) return
        val sIdx = newStartWord.coerceIn(0, tokens.lastIndex)
        val eIdx = newEndWord.coerceIn(sIdx, tokens.lastIndex)
        val anchor = AnnotationAnchorResolver.buildAnchor(fullVerseText, sIdx, eIdx)
        val (startBlkId, endBlkId) = resolveSelectionBlockBounds(
            content = content,
            chapterNumber = chapterNumber,
            startVerse = verseNumber,
            endVerse = verseNumber,
            startWordIdx = sIdx,
            endWordIdx = eIdx,
            isMultiVerse = false,
            fallbackBlockId = fallbackBlockId,
        )
        val singleRange = if (startBlkId == endBlkId) {
            resolveSingleBlockRawRange(content, startBlkId, verseNumber, sIdx, eIdx)
        } else {
            null
        }
        val existingHl = _uiState.value.highlightsByBook[content.book.id].orEmpty().firstOrNull {
            it.chapterNumber == chapterNumber &&
                it.startVerse == verseNumber &&
                it.endVerse == verseNumber &&
                sIdx <= it.endWordIdx && eIdx >= it.startWordIdx
        }
        _uiState.update { state ->
            state.copy(
                activeSelection = ActiveWordSelection(
                    bookId = content.book.id,
                    anchorBlockId = startBlkId,
                    chapterNumber = chapterNumber,
                    startVerse = verseNumber,
                    endVerse = verseNumber,
                    startWordIdx = anchor.startWordIdx,
                    endWordIdx = anchor.endWordIdx,
                    isMultiVerseOrWholeVerse = false,
                    singleBlockRawRange = singleRange,
                    exactQuote = anchor.exactQuote,
                    prefixQuote = anchor.prefixQuote,
                    suffixQuote = anchor.suffixQuote,
                    existingHighlightId = existingHl?.id ?: state.activeSelection?.existingHighlightId,
                    existingHighlightColorKey = existingHl?.colorKey ?: state.activeSelection?.existingHighlightColorKey,
                    existingHighlightStyleKey = existingHl?.styleKey ?: state.activeSelection?.existingHighlightStyleKey,
                    startBlockId = startBlkId,
                    endBlockId = endBlkId,
                ),
                chromeVisible = false,
                displaySheetVisible = false,
                versePeek = null,
            )
        }
    }

    /**
     * Fix 3 + Item 10 + Item 12: Start word selection on long-press using whole-verse poetic word indices.
     * If a selection already exists in the same chapter, long-pressing a second target word extends the range.
     */
    fun startWordSelection(block: BlockEntity, rawCharOffset: Int) {
        val content = contentForBook(block.bookId) ?: return
        val existingSel = _uiState.value.activeSelection
        if (existingSel != null && existingSel.bookId == block.bookId && existingSel.chapterNumber == block.chapterNumber) {
            extendSelectionToTarget(block, rawCharOffset)
            return
        }
        val (verseNum, wholeWordIdx) = resolveWholeVerseWordAt(content, block, rawCharOffset) ?: return
        val fullVerseText = content.verseText(block.chapterNumber, verseNum)
        val anchor = AnnotationAnchorResolver.buildAnchor(fullVerseText, wholeWordIdx, wholeWordIdx)
        val (startBlkId, endBlkId) = resolveSelectionBlockBounds(
            content = content,
            chapterNumber = block.chapterNumber,
            startVerse = verseNum,
            endVerse = verseNum,
            startWordIdx = anchor.startWordIdx,
            endWordIdx = anchor.endWordIdx,
            isMultiVerse = false,
            fallbackBlockId = block.id,
        )
        val singleRange = if (startBlkId == endBlkId) {
            resolveSingleBlockRawRange(content, startBlkId, verseNum, anchor.startWordIdx, anchor.endWordIdx)
        } else {
            null
        }
        val existingHl = _uiState.value.highlightsByBook[content.book.id].orEmpty().firstOrNull {
            it.chapterNumber == block.chapterNumber &&
                verseNum in it.startVerse..it.endVerse &&
                (it.endVerse > it.startVerse || wholeWordIdx in it.startWordIdx..it.endWordIdx)
        }

        _uiState.update {
            it.copy(
                activeSelection = ActiveWordSelection(
                    bookId = content.book.id,
                    anchorBlockId = block.id,
                    chapterNumber = block.chapterNumber,
                    startVerse = verseNum,
                    endVerse = verseNum,
                    startWordIdx = anchor.startWordIdx,
                    endWordIdx = anchor.endWordIdx,
                    isMultiVerseOrWholeVerse = false,
                    singleBlockRawRange = singleRange,
                    exactQuote = anchor.exactQuote,
                    prefixQuote = anchor.prefixQuote,
                    suffixQuote = anchor.suffixQuote,
                    existingHighlightId = existingHl?.id,
                    existingHighlightColorKey = existingHl?.colorKey,
                    existingHighlightStyleKey = existingHl?.styleKey,
                    startBlockId = startBlkId,
                    endBlockId = endBlkId,
                ),
                chromeVisible = false,
                displaySheetVisible = false,
                versePeek = null,
            )
        }
    }

    /**
     * Fix 3 + Item 9: Real-time Long-Press + Drag phrase selection sweeping across words,
     * poetic couplets (q1 -> q2), or multiple blocks & verses under the thumb!
     */
    fun updateCrossBlockDragSelection(
        anchorBlock: BlockEntity,
        anchorRawChar: Int,
        targetBlock: BlockEntity,
        targetRawChar: Int,
    ) {
        if (anchorBlock.bookId != targetBlock.bookId || anchorBlock.chapterNumber != targetBlock.chapterNumber) return
        val content = contentForBook(anchorBlock.bookId) ?: return
        val (anchorVerse, anchorWord) = resolveWholeVerseWordAt(content, anchorBlock, anchorRawChar) ?: return
        val (targetVerse, targetWord) = resolveWholeVerseWordAt(content, targetBlock, targetRawChar) ?: return

        if (anchorVerse == targetVerse) {
            updateWholeVerseWordBounds(
                content = content,
                chapterNumber = anchorBlock.chapterNumber,
                verseNumber = anchorVerse,
                newStartWord = minOf(anchorWord, targetWord),
                newEndWord = maxOf(anchorWord, targetWord),
                fallbackBlockId = anchorBlock.id,
            )
        } else {
            selectVerseRange(
                content = content,
                chapterNumber = anchorBlock.chapterNumber,
                startVerse = minOf(anchorVerse, targetVerse),
                endVerse = maxOf(anchorVerse, targetVerse),
            )
        }
    }

    fun updateDragSelection(block: BlockEntity, anchorRawChar: Int, currentRawChar: Int) {
        updateCrossBlockDragSelection(block, anchorRawChar, block, currentRawChar)
    }

    /**
     * Item 11: Drag the on-canvas start selection handle to adjust selection start across words/blocks/verses.
     */
    fun updateSelectionStartHandle(targetBlock: BlockEntity, targetRawChar: Int) {
        val sel = _uiState.value.activeSelection ?: return
        val content = contentForBook(sel.bookId) ?: return
        if (targetBlock.bookId != content.book.id || targetBlock.chapterNumber != sel.chapterNumber) return
        val (targetVerse, targetWord) = resolveWholeVerseWordAt(content, targetBlock, targetRawChar) ?: return

        if (targetVerse == sel.endVerse) {
            val endLimit = if (sel.isMultiVerseOrWholeVerse) {
                AnnotationAnchorResolver.tokenize(content.verseText(sel.chapterNumber, targetVerse)).lastIndex.coerceAtLeast(0)
            } else {
                sel.endWordIdx
            }
            val newStart = targetWord.coerceAtMost(endLimit)
            updateWholeVerseWordBounds(
                content = content,
                chapterNumber = sel.chapterNumber,
                verseNumber = targetVerse,
                newStartWord = newStart,
                newEndWord = endLimit,
                fallbackBlockId = targetBlock.id,
            )
        } else {
            val newStartV = targetVerse.coerceAtMost(sel.endVerse)
            selectVerseRange(content, sel.chapterNumber, newStartV, sel.endVerse)
        }
    }

    /**
     * Item 11: Drag the on-canvas end selection handle to adjust selection end across words/blocks/verses.
     */
    fun updateSelectionEndHandle(targetBlock: BlockEntity, targetRawChar: Int) {
        val sel = _uiState.value.activeSelection ?: return
        val content = contentForBook(sel.bookId) ?: return
        if (targetBlock.bookId != content.book.id || targetBlock.chapterNumber != sel.chapterNumber) return
        val (targetVerse, targetWord) = resolveWholeVerseWordAt(content, targetBlock, targetRawChar) ?: return

        if (targetVerse == sel.startVerse) {
            val startLimit = if (sel.isMultiVerseOrWholeVerse) 0 else sel.startWordIdx
            val newEnd = targetWord.coerceAtLeast(startLimit)
            updateWholeVerseWordBounds(
                content = content,
                chapterNumber = sel.chapterNumber,
                verseNumber = targetVerse,
                newStartWord = startLimit,
                newEndWord = newEnd,
                fallbackBlockId = targetBlock.id,
            )
        } else {
            val newEndV = targetVerse.coerceAtLeast(sel.startVerse)
            selectVerseRange(content, sel.chapterNumber, sel.startVerse, newEndV)
        }
    }

    fun extendSelectionToTarget(block: BlockEntity, rawCharOffset: Int) {
        val sel = _uiState.value.activeSelection ?: return
        val content = contentForBook(sel.bookId) ?: return
        if (block.bookId != content.book.id || block.chapterNumber != sel.chapterNumber) {
            clearSelection()
            return
        }

        val (tappedVerse, tappedWord) = resolveWholeVerseWordAt(content, block, rawCharOffset) ?: return

        if (!sel.isMultiVerseOrWholeVerse && tappedVerse == sel.startVerse) {
            val newStart = minOf(sel.startWordIdx, tappedWord)
            val newEnd = maxOf(sel.endWordIdx, tappedWord)
            updateWholeVerseWordBounds(
                content = content,
                chapterNumber = sel.chapterNumber,
                verseNumber = tappedVerse,
                newStartWord = newStart,
                newEndWord = newEnd,
                fallbackBlockId = block.id,
            )
            return
        }

        val newStartV = minOf(sel.startVerse, tappedVerse)
        val newEndV = maxOf(sel.endVerse, tappedVerse)
        selectVerseRange(content, sel.chapterNumber, newStartV, newEndV)
    }

    fun expandSelectionWholeVerse() {
        val sel = _uiState.value.activeSelection ?: return
        val content = contentForBook(sel.bookId) ?: return
        selectVerseRange(content, sel.chapterNumber, sel.startVerse, sel.endVerse)
    }

    fun nudgeSelectionVerseRange(deltaEnd: Int) {
        val sel = _uiState.value.activeSelection ?: return
        val content = contentForBook(sel.bookId) ?: return
        val maxV = content.maxVerseForChapter(sel.chapterNumber)
        val newEnd = (sel.endVerse + deltaEnd).coerceIn(sel.startVerse, maxV.coerceAtLeast(sel.startVerse))
        selectVerseRange(content, sel.chapterNumber, sel.startVerse, newEnd)
    }

    fun nudgeSelectionStart(delta: Int) {
        val sel = _uiState.value.activeSelection ?: return
        val content = contentForBook(sel.bookId) ?: return
        if (sel.isMultiVerseOrWholeVerse) {
            val newStart = (sel.startVerse + delta).coerceIn(1, sel.endVerse)
            selectVerseRange(content, sel.chapterNumber, newStart, sel.endVerse)
            return
        }
        val fullVerseText = content.verseText(sel.chapterNumber, sel.startVerse)
        val tokens = AnnotationAnchorResolver.tokenize(fullVerseText)
        if (tokens.isEmpty()) return
        val newStart = (sel.startWordIdx + delta).coerceIn(0, sel.endWordIdx)
        updateWholeVerseWordBounds(
            content = content,
            chapterNumber = sel.chapterNumber,
            verseNumber = sel.startVerse,
            newStartWord = newStart,
            newEndWord = sel.endWordIdx,
            fallbackBlockId = sel.anchorBlockId,
        )
    }

    fun nudgeSelectionEnd(delta: Int) {
        val sel = _uiState.value.activeSelection ?: return
        val content = contentForBook(sel.bookId) ?: return
        if (sel.isMultiVerseOrWholeVerse) {
            nudgeSelectionVerseRange(delta)
            return
        }
        val fullVerseText = content.verseText(sel.chapterNumber, sel.startVerse)
        val tokens = AnnotationAnchorResolver.tokenize(fullVerseText)
        if (tokens.isEmpty()) return
        val newEnd = (sel.endWordIdx + delta).coerceIn(sel.startWordIdx, tokens.lastIndex)
        updateWholeVerseWordBounds(
            content = content,
            chapterNumber = sel.chapterNumber,
            verseNumber = sel.startVerse,
            newStartWord = sel.startWordIdx,
            newEndWord = newEnd,
            fallbackBlockId = sel.anchorBlockId,
        )
    }

    private fun selectVerseRange(content: BookContent, chapterNumber: Int, startVerse: Int, endVerse: Int) {
        val combined = buildString {
            for (v in startVerse..endVerse) {
                val vt = content.verseText(chapterNumber, v)
                if (vt.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(vt)
                }
            }
        }
        val tokens = AnnotationAnchorResolver.tokenize(combined)
        val (startBlkId, endBlkId) = resolveSelectionBlockBounds(
            content = content,
            chapterNumber = chapterNumber,
            startVerse = startVerse,
            endVerse = endVerse,
            startWordIdx = 0,
            endWordIdx = tokens.lastIndex.coerceAtLeast(0),
            isMultiVerse = true,
            fallbackBlockId = _uiState.value.activeSelection?.anchorBlockId ?: 0,
        )
        _uiState.update { state ->
            state.copy(
                activeSelection = state.activeSelection?.copy(
                    startVerse = startVerse,
                    endVerse = endVerse,
                    startWordIdx = 0,
                    endWordIdx = tokens.lastIndex.coerceAtLeast(0),
                    isMultiVerseOrWholeVerse = true,
                    singleBlockRawRange = null,
                    exactQuote = combined,
                    prefixQuote = "",
                    suffixQuote = "",
                    startBlockId = startBlkId,
                    endBlockId = endBlkId,
                )
            )
        }
    }

    fun updateExistingHighlightStyle(styleKey: String) {
        val sel = _uiState.value.activeSelection ?: return
        val book = contentForBook(sel.bookId)?.book ?: return
        val hlId = sel.existingHighlightId ?: return
        val colorKey = sel.existingHighlightColorKey ?: "OCHRE"
        viewModelScope.launch {
            val startVid = VerseId.of(book.id, sel.chapterNumber, sel.startVerse)
            val endVid = VerseId.of(book.id, sel.chapterNumber, sel.endVerse)
            prefsRepo.updateLastHighlightStyle(styleKey)
            userRepo.saveHighlight(
                HighlightEntity(
                    id = hlId,
                    verseId = startVid,
                    endVerseId = endVid,
                    startWordIdx = sel.startWordIdx,
                    endWordIdx = sel.endWordIdx,
                    prefixQuote = sel.prefixQuote,
                    exactQuote = sel.exactQuote,
                    suffixQuote = sel.suffixQuote,
                    colorKey = colorKey,
                    styleKey = styleKey,
                    createdAt = System.currentTimeMillis(),
                )
            )
            _uiState.update { state ->
                state.copy(activeSelection = state.activeSelection?.copy(existingHighlightStyleKey = styleKey))
            }
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(activeSelection = null) }
    }

    fun applyHighlight(colorKey: String, styleKey: String) {
        val sel = _uiState.value.activeSelection ?: return
        val book = contentForBook(sel.bookId)?.book ?: return
        viewModelScope.launch {
            val startVid = VerseId.of(book.id, sel.chapterNumber, sel.startVerse)
            val endVid = VerseId.of(book.id, sel.chapterNumber, sel.endVerse)
            prefsRepo.updateLastHighlightStyle(styleKey)
            val savedId = userRepo.saveHighlight(
                HighlightEntity(
                    id = sel.existingHighlightId ?: 0L,
                    verseId = startVid,
                    endVerseId = endVid,
                    startWordIdx = sel.startWordIdx,
                    endWordIdx = sel.endWordIdx,
                    prefixQuote = sel.prefixQuote,
                    exactQuote = sel.exactQuote,
                    suffixQuote = sel.suffixQuote,
                    colorKey = colorKey,
                    styleKey = styleKey,
                    createdAt = System.currentTimeMillis(),
                )
            )
            // Keep CompactSelectionBar open for live color/style adjustments or adding a note (Item #12)
            _uiState.update { state ->
                state.copy(
                    activeSelection = state.activeSelection?.copy(
                        existingHighlightId = if (savedId > 0L) savedId else sel.existingHighlightId,
                        existingHighlightColorKey = colorKey,
                        existingHighlightStyleKey = styleKey,
                    )
                )
            }
            showMessage("Highlighted ${sel.formatVerseRange(book.shortName)}")
        }
    }

    fun removeSelectedHighlight() {
        val sel = _uiState.value.activeSelection ?: return
        val hlId = sel.existingHighlightId ?: return
        val deletedEntity = _uiState.value.highlightsByBook[sel.bookId].orEmpty().firstOrNull { it.id == hlId }
            ?: _uiState.value.bookHighlights.firstOrNull { it.id == hlId }
        viewModelScope.launch {
            userRepo.deleteHighlight(hlId)
            _uiState.update { it.copy(activeSelection = null) }
            if (deletedEntity != null) {
                showUndoAction(ReaderUndoAction.DeletedHighlight(deletedEntity))
            } else {
                showMessage("Highlight removed")
            }
        }
    }

    /**
     * Fix 4: Matches ONLY an existing note with identical word bounds so selecting a different
     * clause in the same verse creates a second distinct margin note instead of overwriting!
     */
    fun openNoteEditorFromSelection() {
        val sel = _uiState.value.activeSelection ?: return
        val book = contentForBook(sel.bookId)?.book ?: return
        val notesOnVerse = _uiState.value.notesByBook[book.id].orEmpty().filter {
            it.chapterNumber == sel.chapterNumber && it.startVerse == sel.startVerse
        }
        val exactMatch = notesOnVerse.firstOrNull {
            it.endVerse == sel.endVerse &&
                it.startWordIdx == sel.startWordIdx &&
                it.endWordIdx == sel.endWordIdx
        }
        _uiState.update {
            it.copy(
                noteEditor = NoteEditorState(
                    existingNoteId = exactMatch?.id ?: 0L,
                    bookId = book.id,
                    chapterNumber = sel.chapterNumber,
                    startVerse = sel.startVerse,
                    endVerse = sel.endVerse,
                    startWordIdx = sel.startWordIdx,
                    endWordIdx = sel.endWordIdx,
                    prefixQuote = sel.prefixQuote,
                    exactQuote = sel.exactQuote.take(240),
                    suffixQuote = sel.suffixQuote,
                    body = exactMatch?.body.orEmpty(),
                    existingNotesCountOnVerse = notesOnVerse.size,
                ),
                activeSelection = null,
            )
        }
    }

    fun openNoteEditorForExisting(note: NoteEntity) {
        val countOnVerse = _uiState.value.notesByBook[note.bookId].orEmpty().count {
            it.chapterNumber == note.chapterNumber && it.startVerse == note.startVerse
        }
        _uiState.update {
            it.copy(
                noteEditor = NoteEditorState(
                    existingNoteId = note.id,
                    bookId = note.bookId,
                    chapterNumber = note.chapterNumber,
                    startVerse = note.startVerse,
                    endVerse = note.endVerse,
                    startWordIdx = note.startWordIdx,
                    endWordIdx = note.endWordIdx,
                    prefixQuote = note.prefixQuote,
                    exactQuote = note.exactQuote,
                    suffixQuote = note.suffixQuote,
                    body = note.body,
                    existingNotesCountOnVerse = countOnVerse,
                )
            )
        }
    }

    /**
     * Fix 4: From VersePeekPill, edits the existing verse note if one exists (preventing
     * accidental silent duplicates), OR creates a fresh additional note when [forceNew] is true.
     */
    fun openNoteEditorForCurrentVerse(forceNew: Boolean = false) {
        val peek = _uiState.value.versePeek
        val content = contentForBook(peek?.bookId) ?: return
        val ch = peek?.chapterNumber ?: _uiState.value.currentChapter
        val v = peek?.verseNumber ?: _uiState.value.currentVerse
        val notesOnVerse = _uiState.value.notesByBook[content.book.id].orEmpty().filter {
            it.chapterNumber == ch && v in it.startVerse..it.endVerse
        }
        val existing = if (!forceNew) notesOnVerse.firstOrNull() else null
        if (existing != null) {
            _uiState.update { it.copy(versePeek = null) }
            openNoteEditorForExisting(existing)
            return
        }
        val vText = content.verseText(ch, v)
        val tokens = AnnotationAnchorResolver.tokenize(vText)
        val anchor = AnnotationAnchorResolver.buildAnchor(vText, 0, (tokens.lastIndex).coerceAtLeast(0))
        _uiState.update {
            it.copy(
                noteEditor = NoteEditorState(
                    existingNoteId = 0L,
                    bookId = content.book.id,
                    chapterNumber = ch,
                    startVerse = v,
                    endVerse = v,
                    startWordIdx = anchor.startWordIdx,
                    endWordIdx = anchor.endWordIdx,
                    prefixQuote = anchor.prefixQuote,
                    exactQuote = anchor.exactQuote.take(120),
                    suffixQuote = anchor.suffixQuote,
                    body = "",
                    existingNotesCountOnVerse = notesOnVerse.size,
                ),
                versePeek = null,
            )
        }
    }

    fun startFreshNoteInActiveEditor() {
        val cur = _uiState.value.noteEditor ?: return
        _uiState.update {
            it.copy(
                noteEditor = cur.copy(
                    existingNoteId = 0L,
                    body = "",
                    initialBody = "",
                )
            )
        }
    }

    fun updateNoteEditorBody(newBody: String) {
        _uiState.update { state -> state.copy(noteEditor = state.noteEditor?.copy(body = newBody)) }
    }

    fun saveActiveNote() {
        val editor = _uiState.value.noteEditor ?: return
        val trimmed = editor.body.trim()
        val deletedEntity = if (trimmed.isEmpty() && editor.existingNoteId != 0L) {
            _uiState.value.notesByBook[editor.bookId].orEmpty().firstOrNull { it.id == editor.existingNoteId }
                ?: _uiState.value.bookNotes.firstOrNull { it.id == editor.existingNoteId }
        } else null
        viewModelScope.launch {
            if (trimmed.isEmpty() && editor.existingNoteId != 0L) {
                userRepo.deleteNote(editor.existingNoteId)
                if (deletedEntity != null) {
                    showUndoAction(ReaderUndoAction.DeletedNote(deletedEntity))
                } else {
                    showMessage("Margin note deleted")
                }
            } else if (trimmed.isNotEmpty()) {
                val now = System.currentTimeMillis()
                val savedId = userRepo.saveNote(
                    NoteEntity(
                        id = editor.existingNoteId,
                        verseId = VerseId.of(editor.bookId, editor.chapterNumber, editor.startVerse),
                        endVerseId = VerseId.of(editor.bookId, editor.chapterNumber, editor.endVerse),
                        startWordIdx = editor.startWordIdx,
                        endWordIdx = editor.endWordIdx,
                        prefixQuote = editor.prefixQuote,
                        exactQuote = editor.exactQuote,
                        suffixQuote = editor.suffixQuote,
                        body = trimmed,
                        createdAt = now,
                        updatedAt = now,
                    )
                )
                _uiState.update { it.copy(expandedNoteIds = it.expandedNoteIds + savedId) }
                showMessage("Margin note saved")
            }
            _uiState.update { it.copy(noteEditor = null) }
        }
    }

    fun deleteNote(noteId: Long) {
        val deletedEntity = _uiState.value.notesByBook.values.flatten().firstOrNull { it.id == noteId }
        viewModelScope.launch {
            userRepo.deleteNote(noteId)
            _uiState.update { it.copy(noteEditor = null, expandedNoteIds = it.expandedNoteIds - noteId) }
            if (deletedEntity != null) {
                showUndoAction(ReaderUndoAction.DeletedNote(deletedEntity))
            } else {
                showMessage("Margin note deleted")
            }
        }
    }

    private fun showUndoAction(action: ReaderUndoAction) {
        messageDismissJob?.cancel()
        undoDismissJob?.cancel()
        _uiState.update { it.copy(transientMessage = null, pendingUndo = action) }
        undoDismissJob = viewModelScope.launch {
            delay(5000)
            _uiState.update { it.copy(pendingUndo = null) }
        }
    }

    fun undoLastDelete() {
        val action = _uiState.value.pendingUndo ?: return
        undoDismissJob?.cancel()
        _uiState.update { it.copy(pendingUndo = null) }
        viewModelScope.launch {
            when (action) {
                is ReaderUndoAction.DeletedHighlight -> {
                    userRepo.restoreHighlight(action.highlight)
                    showMessage("Highlight restored")
                }
                is ReaderUndoAction.DeletedNote -> {
                    userRepo.restoreNote(action.note)
                    showMessage("Margin note restored")
                }
            }
        }
    }

    fun dismissUndo() {
        undoDismissJob?.cancel()
        _uiState.update { it.copy(pendingUndo = null) }
    }

    fun dismissNoteEditor() {
        _uiState.update { it.copy(noteEditor = null) }
    }

    fun toggleMarginNoteExpanded(noteId: Long) {
        _uiState.update { state ->
            val next = if (noteId in state.expandedNoteIds) state.expandedNoteIds - noteId else state.expandedNoteIds + noteId
            state.copy(expandedNoteIds = next)
        }
    }

    fun toggleBookmarkForSelection() {
        val sel = _uiState.value.activeSelection ?: return
        val book = contentForBook(sel.bookId)?.book ?: return
        viewModelScope.launch {
            val added = userRepo.toggleBookmark(
                bookId = book.id,
                chapter = sel.chapterNumber,
                verse = sel.startVerse,
                label = sel.exactQuote.take(64),
            )
            _uiState.update { it.copy(activeSelection = null) }
            showMessage(if (added) "Bookmarked ${sel.formatVerseRange(book.shortName)}" else "Bookmark removed")
        }
    }

    fun formatSelectionForCopy(format: CopyFormat): String? {
        val sel = _uiState.value.activeSelection ?: return null
        val content = contentForBook(sel.bookId) ?: return null
        val numbered = (sel.startVerse..sel.endVerse).mapNotNull { v ->
            val txt = content.verseText(sel.chapterNumber, v)
            if (txt.isNotEmpty()) v to txt else null
        }
        val textToCopy = if (sel.isMultiVerseOrWholeVerse || sel.endVerse > sel.startVerse) {
            numbered.joinToString("\n") { it.second }.ifEmpty { sel.exactQuote }
        } else {
            sel.exactQuote
        }
        return ScriptureAnnotatedBuilder.formatPassageForShare(
            bookName = content.book.name,
            chapterNumber = sel.chapterNumber,
            startVerse = sel.startVerse,
            endVerse = sel.endVerse,
            selectedText = textToCopy,
            numberedVerses = if (sel.isMultiVerseOrWholeVerse || sel.endVerse > sel.startVerse) numbered else listOf(sel.startVerse to sel.exactQuote),
            format = format,
        )
    }

    // Zero-I/O live in-memory previews during slider drags & pinch gestures (committed to DataStore on end)
    fun previewFontSize(sizeSp: Float) {
        val stepped = PinchFontResizeMath.quantizeFontSizeSp(sizeSp)
        _uiState.update { it.copy(settings = it.settings.copy(fontSizeSp = stepped)) }
    }

    fun onPinchFontSizeStart() {
        val currentSp = _uiState.value.settings.fontSizeSp
        activePinchFontSizeSp = currentSp
        peekDismissJob?.cancel()
        _uiState.update {
            it.copy(
                chromeVisible = false,
                versePeek = null,
            )
        }
    }

    fun onPinchFontSizePreview(sizeSp: Float) {
        val stepped = PinchFontResizeMath.quantizeFontSizeSp(sizeSp)
        activePinchFontSizeSp = stepped
        _uiState.update { it.copy(settings = it.settings.copy(fontSizeSp = stepped)) }
    }

    fun commitPinchFontSize(sizeSp: Float) {
        val stepped = PinchFontResizeMath.quantizeFontSizeSp(sizeSp)
        activePinchFontSizeSp = stepped
        _uiState.update { it.copy(settings = it.settings.copy(fontSizeSp = stepped)) }
        viewModelScope.launch {
            try {
                prefsRepo.updateFontSize(stepped)
            } finally {
                if (activePinchFontSizeSp == stepped) {
                    activePinchFontSizeSp = null
                }
            }
        }
    }
    fun previewLineHeight(multiplier: Float) {
        val stepped = ((multiplier / ReaderBounds.LINE_HEIGHT_STEP).roundToInt() * ReaderBounds.LINE_HEIGHT_STEP)
            .coerceIn(ReaderBounds.MIN_LINE_HEIGHT, ReaderBounds.MAX_LINE_HEIGHT)
        _uiState.update { it.copy(settings = it.settings.copy(lineHeightMultiplier = stepped)) }
    }
    fun previewMarginScale(scale: Float) {
        val stepped = ((scale / ReaderBounds.MARGIN_SCALE_STEP).roundToInt() * ReaderBounds.MARGIN_SCALE_STEP)
            .coerceIn(ReaderBounds.MIN_MARGIN_SCALE, ReaderBounds.MAX_MARGIN_SCALE)
        _uiState.update { it.copy(settings = it.settings.copy(marginScale = stepped)) }
    }
    fun previewBrightnessOverride(value: Float) {
        _uiState.update { it.copy(settings = it.settings.copy(brightnessOverride = value)) }
    }

    // Settings mutations
    fun updateTheme(theme: ReadingTheme) = viewModelScope.launch { prefsRepo.updateTheme(theme) }
    fun updateFollowSystemTheme(enabled: Boolean) = viewModelScope.launch { prefsRepo.setFollowSystemTheme(enabled) }
    fun updatePreferredLightDarkThemes(light: ReadingTheme, dark: ReadingTheme) =
        viewModelScope.launch { prefsRepo.setPreferredLightDarkThemes(light, dark) }
    fun updateFontChoice(choice: FontChoice) = viewModelScope.launch { prefsRepo.updateFontChoice(choice) }
    fun updateFontSize(sizeSp: Float) = viewModelScope.launch { prefsRepo.updateFontSize(sizeSp) }
    fun updateLineHeight(multiplier: Float) = viewModelScope.launch { prefsRepo.updateLineHeight(multiplier) }
    fun updateMarginScale(scale: Float) = viewModelScope.launch { prefsRepo.updateMarginScale(scale) }
    fun updateReadingMode(mode: ReadingMode) = viewModelScope.launch { prefsRepo.updateReadingMode(mode) }
    fun updateRedLetter(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateRedLetter(enabled) }
    fun updateJustifyText(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateJustifyText(enabled) }
    fun updateShowVerseNumbers(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateShowVerseNumbers(enabled) }
    fun updateShowSectionHeadings(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateShowSectionHeadings(enabled) }
    fun updateEInkMode(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateEInkMode(enabled) }
    fun updateVolumeKeyPageTurn(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateVolumeKeyPageTurn(enabled) }
    fun updatePinchToResizeFont(enabled: Boolean) = viewModelScope.launch { prefsRepo.updatePinchToResizeFont(enabled) }
    fun updateLastHighlightStyle(styleKey: String) = viewModelScope.launch { prefsRepo.updateLastHighlightStyle(styleKey) }
    fun updateCanonOrder(order: CanonOrder) = viewModelScope.launch { prefsRepo.updateCanonOrder(order) }
    fun updateCopyFormat(format: CopyFormat) = viewModelScope.launch { prefsRepo.updateCopyFormat(format) }
    fun updateKeepScreenAwake(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateKeepScreenAwake(enabled) }
    fun updateBrightnessOverride(value: Float) = viewModelScope.launch { prefsRepo.updateBrightnessOverride(value) }
    fun updateChapterNumeralStyle(style: ChapterNumeralStyle) = viewModelScope.launch { prefsRepo.updateChapterNumeralStyle(style) }
    fun updatePageTapMode(mode: PageTapMode) = viewModelScope.launch { prefsRepo.updatePageTapMode(mode) }

    fun reloadFromRestoredBackup() {
        viewModelScope.launch {
            val restored = prefsRepo.currentSettings()
            openPassageInternal(
                bookId = restored.lastRead.bookId,
                chapterNumber = restored.lastRead.chapterNumber,
                verseNumber = restored.lastRead.verseNumber,
                pushReturnPoint = false,
                recordInHistory = false,
                highlightArrival = false,
                restoreBlockId = restored.lastRead.blockId,
                restoreScrollFraction = restored.lastRead.blockScrollFraction,
                restoreCharOffset = restored.lastRead.charOffset,
            )
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(transientMessage = msg) }
        messageDismissJob?.cancel()
        messageDismissJob = viewModelScope.launch {
            delay(2600)
            _uiState.update { it.copy(transientMessage = null) }
        }
    }
}
