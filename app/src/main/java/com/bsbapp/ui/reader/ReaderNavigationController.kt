package com.bsbapp.ui.reader

import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.prefs.LastReadPosition
import com.bsbapp.data.prefs.ReaderPreferencesStore
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.UserDataRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns passage navigation, jump back-stack, continuous scroll book windowing,
 * per-book Room annotation observer lifecycle, and debounced reading-position persistence.
 */
internal class ReaderNavigationController(
    private val uiState: MutableStateFlow<ReaderUiState>,
    private val scope: CoroutineScope,
    private val bibleRepo: BibleRepository,
    private val userRepo: UserDataRepository,
    private val prefsRepo: ReaderPreferencesStore,
    private val transientUi: ReaderTransientUiController,
    private val references: ReaderReferenceController,
) {
    private val annotationJobsByBook = LinkedHashMap<Int, Job>()
    private var jumpJob: Job? = null
    private var appendScrollBookJob: Job? = null
    private var prependScrollBookJob: Job? = null
    private var arrivalPulseJob: Job? = null
    private var persistPositionJob: Job? = null

    fun jumpToPassage(
        bookId: Int,
        chapterNumber: Int,
        verseNumber: Int = 1,
        pushBackStack: Boolean = true,
    ) {
        jumpJob?.cancel()
        jumpJob = scope.launch {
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
                references.openReferencesForVerse(
                    chapterNumber = resolved.chapterNumber,
                    verseNumber = resolved.verseNumber,
                    focusedFootnoteId = resolved.autoOpenFootnoteId,
                    omittedRequestedVerse = resolved.omittedRequestedVerse,
                )
            }
        }
    }

    fun returnToPreviousLocation() {
        val stack = uiState.value.backStack
        if (stack.isNotEmpty()) {
            returnToBackStackIndex(stack.lastIndex)
        }
    }

    fun returnToBackStackIndex(index: Int) {
        val stack = uiState.value.backStack
        val target = stack.getOrNull(index) ?: return
        uiState.update { it.copy(backStack = stack.take(index)) }
        scope.launch {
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
        val state = uiState.value
        val books = state.allBooks
        val currentBook = state.currentBook ?: return
        val idx = books.indexOfFirst { it.id == currentBook.id }
        if (idx < 0) return
        val nextIdx = idx + delta
        if (nextIdx !in books.indices) return
        val nextBook = books[nextIdx]
        val targetChapter = if (delta < 0) nextBook.chapterCount else 1
        if (delta < 0 && openAtBookEnd) {
            scope.launch {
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
        val state = uiState.value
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

    suspend fun openPassageInternal(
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
        val current = uiState.value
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
            transientUi.buildPeekCue(content, clampedChapter, clampedVerse, targetBlockId)
        } else {
            null
        }

        uiState.update {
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
                tappedVerseIndicator = null,
                arrivalHighlightVerse = if (highlightArrival && clampedVerse > 1) (clampedChapter to clampedVerse) else null,
            )
        }

        if (highlightArrival) {
            transientUi.schedulePeekDismiss(3800L)
            if (clampedVerse > 1) {
                arrivalPulseJob?.cancel()
                arrivalPulseJob = scope.launch {
                    delay(2400L)
                    uiState.update { it.copy(arrivalHighlightVerse = null) }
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

    fun syncAnnotationObservers(activeBookIds: Set<Int>) {
        val toRemove = annotationJobsByBook.keys.filter { it !in activeBookIds }
        for (id in toRemove) {
            annotationJobsByBook.remove(id)?.cancel()
        }
        if (toRemove.isNotEmpty()) {
            uiState.update { state ->
                state.copy(
                    highlightsByBook = state.highlightsByBook - toRemove.toSet(),
                    notesByBook = state.notesByBook - toRemove.toSet(),
                )
            }
        }
        for (bookId in activeBookIds) {
            if (bookId in annotationJobsByBook) continue
            annotationJobsByBook[bookId] = scope.launch {
                launch {
                    userRepo.observeHighlightsForBook(bookId).collectLatest { list ->
                        uiState.update { it.copy(highlightsByBook = it.highlightsByBook + (bookId to list)) }
                    }
                }
                launch {
                    userRepo.observeNotesForBook(bookId).collectLatest { list ->
                        uiState.update { it.copy(notesByBook = it.notesByBook + (bookId to list)) }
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
        val state = uiState.value
        val books = state.allBooks
        val loaded = state.loadedScrollBooks
        val lastLoaded = loaded.lastOrNull() ?: return
        val idx = books.indexOfFirst { it.id == lastLoaded.book.id }
        if (idx < 0 || idx + 1 >= books.size) return
        val nextBookId = books[idx + 1].id
        if (loaded.any { it.book.id == nextBookId }) return
        val expectedNonce = state.scrollRequestNonce

        appendScrollBookJob = scope.launch {
            val nextContent = bibleRepo.getBookContent(nextBookId)
            var activeIds: Set<Int>? = null
            uiState.update { cur ->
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
        val state = uiState.value
        val books = state.allBooks
        val loaded = state.loadedScrollBooks
        val firstLoaded = loaded.firstOrNull() ?: return
        val idx = books.indexOfFirst { it.id == firstLoaded.book.id }
        if (idx <= 0) return
        val prevBookId = books[idx - 1].id
        if (loaded.any { it.book.id == prevBookId }) return
        val expectedNonce = state.scrollRequestNonce

        prependScrollBookJob = scope.launch {
            val prevContent = bibleRepo.getBookContent(prevBookId)
            var activeIds: Set<Int>? = null
            uiState.update { cur ->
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
        val stateBefore = uiState.value
        val activeContent = if (bookId != null && bookId != stateBefore.bookContent?.book?.id) {
            stateBefore.loadedScrollBooks.firstOrNull { it.book.id == bookId } ?: stateBefore.bookContent
        } else {
            stateBefore.bookContent
        } ?: return
        val book = activeContent.book
        val clampedFrac = scrollFraction.coerceIn(0f, 0.98f)
        val clampedChar = charOffset.coerceAtLeast(0)
        uiState.update { state ->
            state.copy(
                bookContent = activeContent,
                currentChapter = chapterNumber,
                currentVerse = verseNumber.coerceAtLeast(1),
                currentBlockId = blockId,
                currentBlockScrollFraction = clampedFrac,
                currentCharOffset = clampedChar,
                chromeVisible = if (dissolveChrome) false else state.chromeVisible,
                versePeek = if (dissolveChrome) null else state.versePeek,
                tappedVerseIndicator = if (dissolveChrome) null else state.tappedVerseIndicator,
            )
        }
        persistPositionJob?.cancel()
        persistPositionJob = scope.launch {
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

    fun reloadFromRestoredBackup() {
        scope.launch {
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
}
