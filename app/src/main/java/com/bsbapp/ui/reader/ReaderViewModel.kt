package com.bsbapp.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.PageTapMode
import com.bsbapp.data.prefs.ReaderBounds
import com.bsbapp.data.prefs.ReaderPreferencesStore
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.data.repository.AnnotationAnchorResolver
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.data.user.NoteEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class ReaderViewModel(
    private val bibleRepo: BibleRepository,
    private val userRepo: UserDataRepository,
    private val prefsRepo: ReaderPreferencesStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var activePinchFontSizeSp: Float? = null
    private var handleDragFixedAnchor: Pair<Int, Int>? = null

    private val references = ReaderReferenceController(_uiState, viewModelScope, bibleRepo)
    private val transientUi = ReaderTransientUiController(_uiState, viewModelScope, references)
    private val navigation = ReaderNavigationController(
        uiState = _uiState,
        scope = viewModelScope,
        bibleRepo = bibleRepo,
        userRepo = userRepo,
        prefsRepo = prefsRepo,
        transientUi = transientUi,
        references = references,
    )
    private val annotations = ReaderAnnotationController(
        uiState = _uiState,
        scope = viewModelScope,
        userRepo = userRepo,
        prefsRepo = prefsRepo,
        transientUi = transientUi,
    )

    init {
        viewModelScope.launch {
            val initialSettings = prefsRepo.currentSettings()
            _uiState.update { it.copy(settings = initialSettings) }

            val books = bibleRepo.getBooks(initialSettings.canonOrder)
            _uiState.update { it.copy(allBooks = books) }

            // Direct launch straight to exact last-read block + proportional offset (Fixes 2 & 7)
            navigation.openPassageInternal(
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
                    _uiState.value.bookContent?.let { navigation.syncAnnotationObservers(setOf(it.book.id)) }
                }
            }
        }
    }

    // Navigation & scroll windowing
    fun jumpToPassage(
        bookId: Int,
        chapterNumber: Int,
        verseNumber: Int = 1,
        pushBackStack: Boolean = true,
    ) = navigation.jumpToPassage(bookId, chapterNumber, verseNumber, pushBackStack)

    fun returnToPreviousLocation() = navigation.returnToPreviousLocation()

    fun returnToBackStackIndex(index: Int) = navigation.returnToBackStackIndex(index)

    fun navigateAdjacentBook(delta: Int, openAtBookEnd: Boolean = false) =
        navigation.navigateAdjacentBook(delta, openAtBookEnd)

    fun navigateAdjacentChapter(delta: Int) = navigation.navigateAdjacentChapter(delta)

    fun ensureNextBookLoadedForScroll() = navigation.ensureNextBookLoadedForScroll()

    fun ensurePreviousBookLoadedForScroll() = navigation.ensurePreviousBookLoadedForScroll()

    fun onReadingPositionChanged(
        chapterNumber: Int,
        verseNumber: Int,
        blockId: Int,
        scrollFraction: Float = 0f,
        dissolveChrome: Boolean = true,
        charOffset: Int = 0,
        bookId: Int? = null,
    ) = navigation.onReadingPositionChanged(
        chapterNumber = chapterNumber,
        verseNumber = verseNumber,
        blockId = blockId,
        scrollFraction = scrollFraction,
        dissolveChrome = dissolveChrome,
        charOffset = charOffset,
        bookId = bookId,
    )

    fun reloadFromRestoredBackup() = navigation.reloadFromRestoredBackup()

    // Chrome, overlays, peek & transient messages
    fun toggleChrome() = transientUi.toggleChrome()
    fun showChrome() = transientUi.showChrome()
    fun dismissChrome() = transientUi.dismissChrome()
    fun openDisplaySheet() = transientUi.openDisplaySheet()
    fun dismissDisplaySheet() = transientUi.dismissDisplaySheet()
    fun onMarginOrWhitespaceTapped() = transientUi.onMarginOrWhitespaceTapped()
    fun onVerseTapped(block: BlockEntity, rawCharOffset: Int) = transientUi.onVerseTapped(block, rawCharOffset)
    fun dismissVersePeek() = transientUi.dismissVersePeek()
    fun dismissUndo() = transientUi.dismissUndo()
    fun showMessage(msg: String) = transientUi.showMessage(msg)

    // Footnotes & cross-references
    fun openReferencesForBlock(block: BlockEntity, tappedVerse: Int? = null) =
        references.openReferencesForBlock(block, tappedVerse)

    fun openReferencesForVerse(
        chapterNumber: Int,
        verseNumber: Int,
        focusedFootnoteId: Int? = null,
        omittedRequestedVerse: Int? = null,
        bookId: Int? = null,
    ) = references.openReferencesForVerse(chapterNumber, verseNumber, focusedFootnoteId, omittedRequestedVerse, bookId)

    fun dismissReferenceSheet() = references.dismissReferenceSheet()

    // Word/verse selection & copy formatting
    fun hasHighlightAt(block: BlockEntity, rawCharOffset: Int): Boolean {
        val state = _uiState.value
        val content = state.contentForBook(block.bookId) ?: return false
        val highlights = state.highlightsByBook[content.book.id].orEmpty()
        return ReaderSelectionEngine.findHighlightAt(
            content = content,
            highlights = highlights,
            block = block,
            rawCharOffset = rawCharOffset,
            fallbackToNearestSegment = false,
        ) != null
    }

    fun startWordSelection(block: BlockEntity, rawCharOffset: Int) {
        val state = _uiState.value
        val content = state.contentForBook(block.bookId) ?: return
        val existingSel = state.activeSelection
        if (existingSel != null && existingSel.bookId == block.bookId && existingSel.chapterNumber == block.chapterNumber) {
            extendSelectionToTarget(block, rawCharOffset)
            return
        }
        val selection = ReaderSelectionEngine.buildStartWordSelection(
            content = content,
            highlights = state.highlightsByBook[content.book.id].orEmpty(),
            block = block,
            rawCharOffset = rawCharOffset,
        ) ?: return
        applyWordSelection(selection)
    }

    fun updateCrossBlockDragSelection(
        anchorBlock: BlockEntity,
        anchorRawChar: Int,
        targetBlock: BlockEntity,
        targetRawChar: Int,
    ) {
        if (anchorBlock.bookId != targetBlock.bookId || anchorBlock.chapterNumber != targetBlock.chapterNumber) return
        val content = _uiState.value.contentForBook(anchorBlock.bookId) ?: return
        val (anchorVerse, anchorWord) = ReaderSelectionEngine.resolveWholeVerseWordAt(content, anchorBlock, anchorRawChar) ?: return
        val (targetVerse, targetWord) = ReaderSelectionEngine.resolveWholeVerseWordAt(content, targetBlock, targetRawChar) ?: return

        val (startV, startW, endV, endW) = orderVerseWordEndpoints(anchorVerse, anchorWord, targetVerse, targetWord)
        updateWordRangeBounds(
            content = content,
            chapterNumber = anchorBlock.chapterNumber,
            startVerse = startV,
            startWordIdx = startW,
            endVerse = endV,
            endWordIdx = endW,
            fallbackBlockId = anchorBlock.id,
        )
    }

    fun updateDragSelection(block: BlockEntity, anchorRawChar: Int, currentRawChar: Int) {
        updateCrossBlockDragSelection(block, anchorRawChar, block, currentRawChar)
    }

    fun beginSelectionHandleDrag(isStartHandle: Boolean) {
        val state = _uiState.value
        val sel = state.activeSelection ?: return
        val content = state.contentForBook(sel.bookId) ?: return
        handleDragFixedAnchor = if (isStartHandle) {
            val endTokens = AnnotationAnchorResolver.tokenize(content.verseText(sel.chapterNumber, sel.endVerse))
            val endW = if (sel.isMultiVerseOrWholeVerse && sel.startVerse == sel.endVerse) {
                endTokens.lastIndex.coerceAtLeast(0)
            } else {
                sel.endWordIdx.coerceIn(0, endTokens.lastIndex.coerceAtLeast(0))
            }
            sel.endVerse to endW
        } else {
            val startW = if (sel.isMultiVerseOrWholeVerse && sel.startVerse == sel.endVerse) {
                0
            } else {
                sel.startWordIdx.coerceAtLeast(0)
            }
            sel.startVerse to startW
        }
    }

    fun updateSelectionHandleDrag(targetBlock: BlockEntity, targetRawChar: Int) {
        val state = _uiState.value
        val sel = state.activeSelection ?: return
        val content = state.contentForBook(sel.bookId) ?: return
        if (targetBlock.bookId != content.book.id || targetBlock.chapterNumber != sel.chapterNumber) return
        val (targetVerse, targetWord) = ReaderSelectionEngine.resolveWholeVerseWordAt(content, targetBlock, targetRawChar) ?: return
        val (fixedVerse, fixedWord) = handleDragFixedAnchor ?: (sel.startVerse to sel.startWordIdx)

        val (startV, startW, endV, endW) = orderVerseWordEndpoints(fixedVerse, fixedWord, targetVerse, targetWord)
        updateWordRangeBounds(
            content = content,
            chapterNumber = sel.chapterNumber,
            startVerse = startV,
            startWordIdx = startW,
            endVerse = endV,
            endWordIdx = endW,
            fallbackBlockId = targetBlock.id,
        )
    }

    fun endSelectionHandleDrag() {
        handleDragFixedAnchor = null
    }

    fun updateSelectionStartHandle(targetBlock: BlockEntity, targetRawChar: Int) {
        val state = _uiState.value
        val sel = state.activeSelection ?: return
        val content = state.contentForBook(sel.bookId) ?: return
        if (targetBlock.bookId != content.book.id || targetBlock.chapterNumber != sel.chapterNumber) return
        val (targetVerse, targetWord) = ReaderSelectionEngine.resolveWholeVerseWordAt(content, targetBlock, targetRawChar) ?: return

        val endTokens = AnnotationAnchorResolver.tokenize(content.verseText(sel.chapterNumber, sel.endVerse))
        val endW = if (sel.isMultiVerseOrWholeVerse && sel.startVerse == sel.endVerse) {
            endTokens.lastIndex.coerceAtLeast(0)
        } else {
            sel.endWordIdx.coerceIn(0, endTokens.lastIndex.coerceAtLeast(0))
        }
        val (startV, startW, endV, finalEndW) = orderVerseWordEndpoints(targetVerse, targetWord, sel.endVerse, endW)
        updateWordRangeBounds(
            content = content,
            chapterNumber = sel.chapterNumber,
            startVerse = startV,
            startWordIdx = startW,
            endVerse = endV,
            endWordIdx = finalEndW,
            fallbackBlockId = targetBlock.id,
        )
    }

    fun updateSelectionEndHandle(targetBlock: BlockEntity, targetRawChar: Int) {
        val state = _uiState.value
        val sel = state.activeSelection ?: return
        val content = state.contentForBook(sel.bookId) ?: return
        if (targetBlock.bookId != content.book.id || targetBlock.chapterNumber != sel.chapterNumber) return
        val (targetVerse, targetWord) = ReaderSelectionEngine.resolveWholeVerseWordAt(content, targetBlock, targetRawChar) ?: return

        val startW = if (sel.isMultiVerseOrWholeVerse && sel.startVerse == sel.endVerse) 0 else sel.startWordIdx
        val (startV, finalStartW, endV, endW) = orderVerseWordEndpoints(sel.startVerse, startW, targetVerse, targetWord)
        updateWordRangeBounds(
            content = content,
            chapterNumber = sel.chapterNumber,
            startVerse = startV,
            startWordIdx = finalStartW,
            endVerse = endV,
            endWordIdx = endW,
            fallbackBlockId = targetBlock.id,
        )
    }

    private data class OrderedWordSpan(
        val startVerse: Int,
        val startWordIdx: Int,
        val endVerse: Int,
        val endWordIdx: Int,
    )

    private fun orderVerseWordEndpoints(
        v1: Int,
        w1: Int,
        v2: Int,
        w2: Int,
    ): OrderedWordSpan = when {
        v1 < v2 -> OrderedWordSpan(v1, w1, v2, w2)
        v1 > v2 -> OrderedWordSpan(v2, w2, v1, w1)
        w1 <= w2 -> OrderedWordSpan(v1, w1, v2, w2)
        else -> OrderedWordSpan(v2, w2, v1, w1)
    }

    private fun updateWordRangeBounds(
        content: BookContent,
        chapterNumber: Int,
        startVerse: Int,
        startWordIdx: Int,
        endVerse: Int,
        endWordIdx: Int,
        fallbackBlockId: Int,
    ) {
        val state = _uiState.value
        val selection = ReaderSelectionEngine.buildMultiVerseWordSelection(
            content = content,
            highlights = state.highlightsByBook[content.book.id].orEmpty(),
            existingSelection = state.activeSelection,
            chapterNumber = chapterNumber,
            startVerse = startVerse,
            startWordIdx = startWordIdx,
            endVerse = endVerse,
            endWordIdx = endWordIdx,
            fallbackBlockId = fallbackBlockId,
        ) ?: return
        applyWordSelection(selection)
    }

    fun extendSelectionToTarget(block: BlockEntity, rawCharOffset: Int) {
        val state = _uiState.value
        val sel = state.activeSelection ?: return
        val content = state.contentForBook(sel.bookId) ?: return
        if (block.bookId != content.book.id || block.chapterNumber != sel.chapterNumber) {
            clearSelection()
            return
        }
        val (tappedVerse, tappedWord) = ReaderSelectionEngine.resolveWholeVerseWordAt(content, block, rawCharOffset) ?: return
        if (!sel.isMultiVerseOrWholeVerse && tappedVerse == sel.startVerse) {
            updateWholeVerseWordBounds(
                content = content,
                chapterNumber = sel.chapterNumber,
                verseNumber = tappedVerse,
                newStartWord = minOf(sel.startWordIdx, tappedWord),
                newEndWord = maxOf(sel.endWordIdx, tappedWord),
                fallbackBlockId = block.id,
            )
            return
        }
        selectVerseRange(content, sel.chapterNumber, minOf(sel.startVerse, tappedVerse), maxOf(sel.endVerse, tappedVerse))
    }

    fun expandSelectionWholeVerse() {
        val state = _uiState.value
        val sel = state.activeSelection ?: return
        val content = state.contentForBook(sel.bookId) ?: return
        selectVerseRange(content, sel.chapterNumber, sel.startVerse, sel.endVerse)
    }

    fun nudgeSelectionVerseRange(deltaEnd: Int) {
        val state = _uiState.value
        val sel = state.activeSelection ?: return
        val content = state.contentForBook(sel.bookId) ?: return
        val maxV = content.maxVerseForChapter(sel.chapterNumber)
        val newEnd = (sel.endVerse + deltaEnd).coerceIn(sel.startVerse, maxV.coerceAtLeast(sel.startVerse))
        selectVerseRange(content, sel.chapterNumber, sel.startVerse, newEnd)
    }

    fun nudgeSelectionStart(delta: Int) {
        val state = _uiState.value
        val sel = state.activeSelection ?: return
        val content = state.contentForBook(sel.bookId) ?: return
        if (sel.isMultiVerseOrWholeVerse) {
            val newStart = (sel.startVerse + delta).coerceIn(1, sel.endVerse)
            selectVerseRange(content, sel.chapterNumber, newStart, sel.endVerse)
            return
        }
        val tokens = AnnotationAnchorResolver.tokenize(content.verseText(sel.chapterNumber, sel.startVerse))
        if (tokens.isEmpty()) return
        updateWholeVerseWordBounds(
            content = content,
            chapterNumber = sel.chapterNumber,
            verseNumber = sel.startVerse,
            newStartWord = (sel.startWordIdx + delta).coerceIn(0, sel.endWordIdx),
            newEndWord = sel.endWordIdx,
            fallbackBlockId = sel.anchorBlockId,
        )
    }

    fun nudgeSelectionEnd(delta: Int) {
        val state = _uiState.value
        val sel = state.activeSelection ?: return
        val content = state.contentForBook(sel.bookId) ?: return
        if (sel.isMultiVerseOrWholeVerse) {
            nudgeSelectionVerseRange(delta)
            return
        }
        val tokens = AnnotationAnchorResolver.tokenize(content.verseText(sel.chapterNumber, sel.startVerse))
        if (tokens.isEmpty()) return
        updateWholeVerseWordBounds(
            content = content,
            chapterNumber = sel.chapterNumber,
            verseNumber = sel.startVerse,
            newStartWord = sel.startWordIdx,
            newEndWord = (sel.endWordIdx + delta).coerceIn(sel.startWordIdx, tokens.lastIndex),
            fallbackBlockId = sel.anchorBlockId,
        )
    }

    fun clearSelection() {
        _uiState.update { it.copy(activeSelection = null) }
    }

    fun formatSelectionForCopy(format: CopyFormat): String? {
        val state = _uiState.value
        val sel = state.activeSelection ?: return null
        val content = state.contentForBook(sel.bookId) ?: return null
        return ReaderSelectionEngine.formatSelectionForCopy(content, sel, format)
    }

    private fun updateWholeVerseWordBounds(
        content: BookContent,
        chapterNumber: Int,
        verseNumber: Int,
        newStartWord: Int,
        newEndWord: Int,
        fallbackBlockId: Int,
    ) {
        val state = _uiState.value
        val selection = ReaderSelectionEngine.buildWholeVerseWordSelection(
            content = content,
            highlights = state.highlightsByBook[content.book.id].orEmpty(),
            previousSelection = state.activeSelection,
            chapterNumber = chapterNumber,
            verseNumber = verseNumber,
            newStartWord = newStartWord,
            newEndWord = newEndWord,
            fallbackBlockId = fallbackBlockId,
        ) ?: return
        applyWordSelection(selection)
    }

    private fun applyWordSelection(selection: ActiveWordSelection) {
        _uiState.update { state ->
            state.copy(
                activeSelection = selection,
                chromeVisible = false,
                displaySheetVisible = false,
                versePeek = null,
                tappedVerseIndicator = null,
            )
        }
    }

    private fun selectVerseRange(content: BookContent, chapterNumber: Int, startVerse: Int, endVerse: Int) {
        _uiState.update { state ->
            val updated = ReaderSelectionEngine.buildVerseRangeSelection(
                content = content,
                existingSelection = state.activeSelection,
                chapterNumber = chapterNumber,
                startVerse = startVerse,
                endVerse = endVerse,
            )
            state.copy(activeSelection = updated)
        }
    }

    // Highlights, margin notes, bookmarks & undo
    fun updateExistingHighlightStyle(styleKey: String) = annotations.updateExistingHighlightStyle(styleKey)
    fun applyHighlight(colorKey: String, styleKey: String) = annotations.applyHighlight(colorKey, styleKey)
    fun removeSelectedHighlight() = annotations.removeSelectedHighlight()
    fun openNoteEditorFromSelection() = annotations.openNoteEditorFromSelection()
    fun openNoteEditorForExisting(note: NoteEntity) = annotations.openNoteEditorForExisting(note)
    fun openNoteEditorForCurrentVerse(forceNew: Boolean = false) = annotations.openNoteEditorForCurrentVerse(forceNew)
    fun startFreshNoteInActiveEditor() = annotations.startFreshNoteInActiveEditor()
    fun updateNoteEditorBody(newBody: String) = annotations.updateNoteEditorBody(newBody)
    fun saveActiveNote() = annotations.saveActiveNote()
    fun deleteNote(noteId: Long) = annotations.deleteNote(noteId)
    fun undoLastDelete() = annotations.undoLastDelete()
    fun dismissNoteEditor() = annotations.dismissNoteEditor()
    fun toggleMarginNoteExpanded(noteId: Long) = annotations.toggleMarginNoteExpanded(noteId)
    fun toggleBookmarkForSelection() = annotations.toggleBookmarkForSelection()

    // Zero-I/O live in-memory previews during slider drags & pinch gestures (committed to DataStore on end)
    fun previewFontSize(sizeSp: Float) {
        val stepped = PinchFontResizeMath.quantizeFontSizeSp(sizeSp)
        _uiState.update { it.copy(settings = it.settings.copy(fontSizeSp = stepped)) }
    }

    fun onPinchFontSizeStart() {
        val currentSp = _uiState.value.settings.fontSizeSp
        activePinchFontSizeSp = currentSp
        transientUi.cancelPeekDismiss()
        _uiState.update {
            it.copy(
                chromeVisible = false,
                versePeek = null,
                tappedVerseIndicator = null,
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

    fun previewLandscapeWidthFraction(fraction: Float) {
        val stepped = ((fraction / ReaderBounds.LANDSCAPE_WIDTH_STEP).roundToInt() * ReaderBounds.LANDSCAPE_WIDTH_STEP)
            .coerceIn(ReaderBounds.MIN_LANDSCAPE_WIDTH_FRACTION, ReaderBounds.MAX_LANDSCAPE_WIDTH_FRACTION)
        _uiState.update { it.copy(settings = it.settings.copy(landscapeWidthFraction = stepped)) }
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
    fun updateLandscapeWidthFraction(fraction: Float) = viewModelScope.launch { prefsRepo.updateLandscapeWidthFraction(fraction) }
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
}
