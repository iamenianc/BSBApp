package com.bsbapp.ui.reader

import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.repository.BookContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns ephemeral reader UI state and dismissal timers:
 * bottom chrome visibility, display sheet toggle, verse peek lifecycle,
 * tap-dismissal priority choreography, transient toast messages, and undo snackbar timers.
 */
internal class ReaderTransientUiController(
    private val uiState: MutableStateFlow<ReaderUiState>,
    private val scope: CoroutineScope,
    private val references: ReaderReferenceController,
) {
    private var peekDismissJob: Job? = null
    private var messageDismissJob: Job? = null
    private var undoDismissJob: Job? = null

    fun toggleChrome() {
        uiState.update { it.copy(chromeVisible = !it.chromeVisible, activeSelection = null, displaySheetVisible = false) }
    }

    fun showChrome() {
        uiState.update { it.copy(chromeVisible = true, activeSelection = null, displaySheetVisible = false) }
    }

    fun dismissChrome() {
        uiState.update { it.copy(chromeVisible = false) }
    }

    fun openDisplaySheet() {
        peekDismissJob?.cancel()
        uiState.update {
            it.copy(
                displaySheetVisible = true,
                chromeVisible = false,
                versePeek = null,
                tappedVerseIndicator = null,
                activeSelection = null,
                referenceSheet = null,
                noteEditor = null,
            )
        }
    }

    fun dismissDisplaySheet() {
        uiState.update { it.copy(displaySheetVisible = false) }
    }

    fun cancelPeekDismiss() {
        peekDismissJob?.cancel()
    }

    fun schedulePeekDismiss(timeoutMs: Long) {
        peekDismissJob?.cancel()
        peekDismissJob = scope.launch {
            delay(timeoutMs)
            uiState.update { it.copy(versePeek = null, tappedVerseIndicator = null) }
        }
    }

    fun dismissVersePeek() {
        peekDismissJob?.cancel()
        uiState.update { it.copy(versePeek = null, tappedVerseIndicator = null) }
    }

    fun buildPeekCue(content: BookContent, chapterNumber: Int, verseNumber: Int, blockId: Int): VersePeekCue {
        val fns = content.footnotesByVerse[chapterNumber to verseNumber].orEmpty()
        val xrefs = content.crossRefsByVerse[chapterNumber to verseNumber].orEmpty()
        val notes = uiState.value.notesByBook[content.book.id].orEmpty().filter {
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

    /**
     * Dismisses the highest-priority open overlay/selection/chrome if one is active.
     * Returns true if the tap was consumed by dismissal (including guarding an unsaved note).
     */
    private fun tryDismissTopOverlay(): Boolean {
        val state = uiState.value
        if (state.noteEditor != null) {
            if (!state.noteEditor.hasUnsavedChanges) {
                uiState.update { it.copy(noteEditor = null, tappedVerseIndicator = null) }
            }
            return true
        }
        if (state.referenceSheet != null) {
            uiState.update { it.copy(referenceSheet = null, tappedVerseIndicator = null) }
            return true
        }
        if (state.displaySheetVisible) {
            uiState.update { it.copy(displaySheetVisible = false, tappedVerseIndicator = null) }
            return true
        }
        if (state.activeSelection != null) {
            uiState.update { it.copy(activeSelection = null, tappedVerseIndicator = null) }
            return true
        }
        if (state.chromeVisible || state.versePeek != null || state.tappedVerseIndicator != null) {
            peekDismissJob?.cancel()
            uiState.update { it.copy(chromeVisible = false, versePeek = null, tappedVerseIndicator = null) }
            return true
        }
        return false
    }

    /**
     * Unified Center-Zone Tap Contract (Item #13):
     * Tapping empty margin whitespace dismisses any open overlay/chrome/peek/selection/underline
     * cleanly in one tap, or summons BOTH the navigation chrome AND a contextual VersePeekCue
     * for the active reading verse.
     */
    fun onMarginOrWhitespaceTapped() {
        if (tryDismissTopOverlay()) return
        val state = uiState.value
        val content = state.bookContent ?: return
        val peek = buildPeekCue(content, state.currentChapter, state.currentVerse, state.currentBlockId)
        peekDismissJob?.cancel()
        uiState.update {
            it.copy(
                chromeVisible = true,
                versePeek = peek,
                tappedVerseIndicator = null,
            )
        }
    }

    fun onVerseTapped(block: BlockEntity, rawCharOffset: Int) {
        val state = uiState.value
        val content = state.contentForBook(block.bookId) ?: return
        if (tryDismissTopOverlay()) return

        val verseNum = ReaderSelectionEngine.resolveTappedVerse(content, block, rawCharOffset, state.currentVerse)
        val indicator = TappedVerseIndicator(
            bookId = content.book.id,
            chapterNumber = block.chapterNumber,
            verseNumber = verseNum,
        )

        val fns = content.footnotesByVerse[block.chapterNumber to verseNum].orEmpty()
        val xrefs = content.crossRefsByVerse[block.chapterNumber to verseNum].orEmpty()
        val notesOnVerse = state.notesByBook[content.book.id].orEmpty().filter {
            it.chapterNumber == block.chapterNumber && verseNum in it.startVerse..it.endVerse
        }
        val hasReferences = fns.isNotEmpty() || xrefs.isNotEmpty()
        val hasNotes = notesOnVerse.isNotEmpty()

        peekDismissJob?.cancel()

        if (hasReferences || hasNotes) {
            val noteIdsToExpand = notesOnVerse.map { it.id }
            uiState.update {
                it.copy(
                    versePeek = null,
                    chromeVisible = false,
                    tappedVerseIndicator = indicator,
                    expandedNoteIds = it.expandedNoteIds + noteIdsToExpand,
                    bookContent = content,
                    currentChapter = block.chapterNumber,
                    currentVerse = verseNum,
                    currentBlockId = block.id,
                )
            }
            if (hasReferences) {
                references.openReferencesForVerse(
                    chapterNumber = block.chapterNumber,
                    verseNumber = verseNum,
                    focusedFootnoteId = fns.firstOrNull()?.id,
                    bookId = content.book.id,
                )
            }
            return
        }

        val peek = buildPeekCue(content, block.chapterNumber, verseNum, block.id)
        uiState.update {
            it.copy(
                versePeek = peek,
                chromeVisible = false,
                tappedVerseIndicator = indicator,
                bookContent = content,
                currentChapter = block.chapterNumber,
                currentVerse = verseNum,
                currentBlockId = block.id,
            )
        }
    }

    fun showUndoAction(action: ReaderUndoAction) {
        messageDismissJob?.cancel()
        undoDismissJob?.cancel()
        uiState.update { it.copy(transientMessage = null, pendingUndo = action) }
        undoDismissJob = scope.launch {
            delay(5000)
            uiState.update { it.copy(pendingUndo = null) }
        }
    }

    fun consumePendingUndo(): ReaderUndoAction? {
        val action = uiState.value.pendingUndo ?: return null
        undoDismissJob?.cancel()
        uiState.update { it.copy(pendingUndo = null) }
        return action
    }

    fun dismissUndo() {
        undoDismissJob?.cancel()
        uiState.update { it.copy(pendingUndo = null) }
    }

    fun showMessage(msg: String) {
        uiState.update { it.copy(transientMessage = msg) }
        messageDismissJob?.cancel()
        messageDismissJob = scope.launch {
            delay(2600)
            uiState.update { it.copy(transientMessage = null) }
        }
    }
}
