package com.bsbapp.ui.reader

import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.prefs.ReaderPreferencesStore
import com.bsbapp.data.repository.AnnotationAnchorResolver
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns highlights CRUD, margin note editor state & CRUD, inline note expansion,
 * bookmark toggling, and delete-undo restoration.
 */
internal class ReaderAnnotationController(
    private val uiState: MutableStateFlow<ReaderUiState>,
    private val scope: CoroutineScope,
    private val userRepo: UserDataRepository,
    private val prefsRepo: ReaderPreferencesStore,
    private val transientUi: ReaderTransientUiController,
) {
    fun updateExistingHighlightStyle(styleKey: String) {
        val state = uiState.value
        val sel = state.activeSelection ?: return
        val book = state.contentForBook(sel.bookId)?.book ?: return
        val hlId = sel.existingHighlightId ?: return
        val colorKey = sel.existingHighlightColorKey ?: "OCHRE"
        scope.launch {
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
            uiState.update { current ->
                current.copy(activeSelection = current.activeSelection?.copy(existingHighlightStyleKey = styleKey))
            }
        }
    }

    private var highlightWriteJob: kotlinx.coroutines.Job? = null

    fun applyHighlight(colorKey: String, styleKey: String) {
        val state = uiState.value
        val sel = state.activeSelection ?: return
        val book = state.contentForBook(sel.bookId)?.book ?: return
        // Optimistically update color & style for instant live preview while saving
        uiState.update { current ->
            current.copy(
                activeSelection = current.activeSelection?.copy(
                    existingHighlightColorKey = colorKey,
                    existingHighlightStyleKey = styleKey,
                )
            )
        }
        val prevJob = highlightWriteJob
        highlightWriteJob = scope.launch {
            prevJob?.join()
            val latestSel = uiState.value.activeSelection ?: sel
            val startVid = VerseId.of(book.id, latestSel.chapterNumber, latestSel.startVerse)
            val endVid = VerseId.of(book.id, latestSel.chapterNumber, latestSel.endVerse)
            prefsRepo.updateLastHighlightStyle(styleKey)
            val savedId = userRepo.saveHighlight(
                HighlightEntity(
                    id = latestSel.existingHighlightId ?: 0L,
                    verseId = startVid,
                    endVerseId = endVid,
                    startWordIdx = latestSel.startWordIdx,
                    endWordIdx = latestSel.endWordIdx,
                    prefixQuote = latestSel.prefixQuote,
                    exactQuote = latestSel.exactQuote,
                    suffixQuote = latestSel.suffixQuote,
                    colorKey = colorKey,
                    styleKey = styleKey,
                    createdAt = System.currentTimeMillis(),
                )
            )
            // Keep CompactSelectionBar open for live color/style adjustments or adding a note
            uiState.update { current ->
                current.copy(
                    activeSelection = current.activeSelection?.copy(
                        existingHighlightId = if (savedId > 0L) savedId else latestSel.existingHighlightId,
                        existingHighlightColorKey = colorKey,
                        existingHighlightStyleKey = styleKey,
                    )
                )
            }
            transientUi.showMessage("Highlighted ${latestSel.formatVerseRange(book.shortName)}")
        }
    }

    fun removeSelectedHighlight() {
        val state = uiState.value
        val sel = state.activeSelection ?: return
        val hlId = sel.existingHighlightId ?: return
        val deletedEntity = state.highlightsByBook[sel.bookId].orEmpty().firstOrNull { it.id == hlId }
            ?: state.bookHighlights.firstOrNull { it.id == hlId }
        scope.launch {
            userRepo.deleteHighlight(hlId)
            uiState.update { it.copy(activeSelection = null) }
            if (deletedEntity != null) {
                transientUi.showUndoAction(ReaderUndoAction.DeletedHighlight(deletedEntity))
            } else {
                transientUi.showMessage("Highlight removed")
            }
        }
    }

    /**
     * Fix 4: Matches ONLY an existing note with identical word bounds so selecting a different
     * clause in the same verse creates a second distinct margin note instead of overwriting!
     */
    fun openNoteEditorFromSelection() {
        val state = uiState.value
        val sel = state.activeSelection ?: return
        val book = state.contentForBook(sel.bookId)?.book ?: return
        val notesOnVerse = state.notesByBook[book.id].orEmpty().filter {
            it.chapterNumber == sel.chapterNumber && it.startVerse == sel.startVerse
        }
        val exactMatch = notesOnVerse.firstOrNull {
            it.endVerse == sel.endVerse &&
                it.startWordIdx == sel.startWordIdx &&
                it.endWordIdx == sel.endWordIdx
        }
        uiState.update {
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
                tappedVerseIndicator = null,
            )
        }
    }

    fun openNoteEditorForExisting(note: NoteEntity) {
        val countOnVerse = uiState.value.notesByBook[note.bookId].orEmpty().count {
            it.chapterNumber == note.chapterNumber && it.startVerse == note.startVerse
        }
        uiState.update {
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
        val state = uiState.value
        val peek = state.versePeek
        val content = state.contentForBook(peek?.bookId) ?: return
        val ch = peek?.chapterNumber ?: state.currentChapter
        val v = peek?.verseNumber ?: state.currentVerse
        val notesOnVerse = state.notesByBook[content.book.id].orEmpty().filter {
            it.chapterNumber == ch && v in it.startVerse..it.endVerse
        }
        val existing = if (!forceNew) notesOnVerse.firstOrNull() else null
        if (existing != null) {
            uiState.update { it.copy(versePeek = null, tappedVerseIndicator = null) }
            openNoteEditorForExisting(existing)
            return
        }
        val vText = content.verseText(ch, v)
        val tokens = AnnotationAnchorResolver.tokenize(vText)
        val anchor = AnnotationAnchorResolver.buildAnchor(vText, 0, tokens.lastIndex.coerceAtLeast(0))
        uiState.update {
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
                tappedVerseIndicator = null,
            )
        }
    }

    fun startFreshNoteInActiveEditor() {
        val cur = uiState.value.noteEditor ?: return
        uiState.update {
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
        uiState.update { state -> state.copy(noteEditor = state.noteEditor?.copy(body = newBody)) }
    }

    fun saveActiveNote() {
        val state = uiState.value
        val editor = state.noteEditor ?: return
        val trimmed = editor.body.trim()
        val deletedEntity = if (trimmed.isEmpty() && editor.existingNoteId != 0L) {
            state.notesByBook[editor.bookId].orEmpty().firstOrNull { it.id == editor.existingNoteId }
                ?: state.bookNotes.firstOrNull { it.id == editor.existingNoteId }
        } else null
        scope.launch {
            if (trimmed.isEmpty() && editor.existingNoteId != 0L) {
                userRepo.deleteNote(editor.existingNoteId)
                if (deletedEntity != null) {
                    transientUi.showUndoAction(ReaderUndoAction.DeletedNote(deletedEntity))
                } else {
                    transientUi.showMessage("Margin note deleted")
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
                uiState.update { it.copy(expandedNoteIds = it.expandedNoteIds + savedId) }
                transientUi.showMessage("Margin note saved")
            }
            uiState.update { it.copy(noteEditor = null) }
        }
    }

    fun deleteNote(noteId: Long) {
        val deletedEntity = uiState.value.notesByBook.values.flatten().firstOrNull { it.id == noteId }
        scope.launch {
            userRepo.deleteNote(noteId)
            uiState.update { it.copy(noteEditor = null, expandedNoteIds = it.expandedNoteIds - noteId) }
            if (deletedEntity != null) {
                transientUi.showUndoAction(ReaderUndoAction.DeletedNote(deletedEntity))
            } else {
                transientUi.showMessage("Margin note deleted")
            }
        }
    }

    fun undoLastDelete() {
        val action = transientUi.consumePendingUndo() ?: return
        scope.launch {
            when (action) {
                is ReaderUndoAction.DeletedHighlight -> {
                    userRepo.restoreHighlight(action.highlight)
                    transientUi.showMessage("Highlight restored")
                }
                is ReaderUndoAction.DeletedNote -> {
                    userRepo.restoreNote(action.note)
                    transientUi.showMessage("Margin note restored")
                }
            }
        }
    }

    fun dismissNoteEditor() {
        uiState.update { it.copy(noteEditor = null) }
    }

    fun toggleMarginNoteExpanded(noteId: Long) {
        uiState.update { state ->
            val next = if (noteId in state.expandedNoteIds) state.expandedNoteIds - noteId else state.expandedNoteIds + noteId
            state.copy(expandedNoteIds = next)
        }
    }

    fun toggleBookmarkForSelection() {
        val state = uiState.value
        val sel = state.activeSelection ?: return
        val book = state.contentForBook(sel.bookId)?.book ?: return
        scope.launch {
            val added = userRepo.toggleBookmark(
                bookId = book.id,
                chapter = sel.chapterNumber,
                verse = sel.startVerse,
                label = sel.exactQuote.take(64),
            )
            uiState.update { it.copy(activeSelection = null) }
            transientUi.showMessage(if (added) "Bookmarked ${sel.formatVerseRange(book.shortName)}" else "Bookmark removed")
        }
    }
}
