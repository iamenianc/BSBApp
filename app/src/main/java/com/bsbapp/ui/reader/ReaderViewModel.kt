package com.bsbapp.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.FootnoteEntity
import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.LastReadPosition
import com.bsbapp.data.prefs.ReaderPreferencesRepository
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.data.repository.AnnotationAnchorResolver
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.repository.CrossRefPreview
import com.bsbapp.data.repository.FootnoteSpanItem
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.data.user.RibbonEntity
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
) {
    val label: String get() = "$bookShortName $chapterNumber:$verseNumber"
}

data class VersePeekCue(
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
    val existingNotesCountOnVerse: Int = 0,
)

data class ReaderUiState(
    val isReady: Boolean = false,
    val settings: ReaderSettings = ReaderSettings(),
    val allBooks: List<BookEntity> = emptyList(),
    val bookContent: BookContent? = null,
    val currentChapter: Int = 1,
    val currentVerse: Int = 1,
    val currentBlockId: Int = 0,
    val currentBlockScrollFraction: Float = 0f,
    val scrollRequestNonce: Long = 0L,
    val targetBlockIndex: Int = 0,
    val targetScrollFraction: Float = 0f,
    val chromeVisible: Boolean = false,
    val versePeek: VersePeekCue? = null,
    val arrivalHighlightVerse: Pair<Int, Int>? = null,
    val backStack: List<JumpReturnPoint> = emptyList(),
    val ribbons: List<RibbonEntity> = emptyList(),
    val bookHighlights: List<HighlightEntity> = emptyList(),
    val bookNotes: List<NoteEntity> = emptyList(),
    val expandedNoteIds: Set<Long> = emptySet(),
    val activeSelection: ActiveWordSelection? = null,
    val referenceSheet: ReferenceSheetState? = null,
    val noteEditor: NoteEditorState? = null,
    val displaySheetVisible: Boolean = false,
    val transientMessage: String? = null,
) {
    val currentBook: BookEntity? get() = bookContent?.book
    val returnPoint: JumpReturnPoint? get() = backStack.lastOrNull()
    val headerReference: String
        get() {
            val b = currentBook ?: return "${settings.lastRead.bookName} ${settings.lastRead.chapterNumber}"
            return "${b.name} $currentChapter"
        }
}

class ReaderViewModel(
    private val bibleRepo: BibleRepository,
    private val userRepo: UserDataRepository,
    private val prefsRepo: ReaderPreferencesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var bookAnnotationsJob: Job? = null
    private var peekDismissJob: Job? = null
    private var arrivalPulseJob: Job? = null
    private var messageDismissJob: Job? = null
    private var persistPositionJob: Job? = null

    init {
        viewModelScope.launch {
            userRepo.ensureDefaultRibbons()
        }
        viewModelScope.launch {
            userRepo.ribbonsFlow.collectLatest { ribbons ->
                _uiState.update { it.copy(ribbons = ribbons) }
            }
        }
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
            )

            prefsRepo.settingsFlow.collectLatest { updated ->
                val canonChanged = updated.canonOrder != _uiState.value.settings.canonOrder
                val updatedBooks = if (canonChanged) bibleRepo.getBooks(updated.canonOrder) else _uiState.value.allBooks
                _uiState.update { it.copy(settings = updated, allBooks = updatedBooks) }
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
        val target = stack.lastOrNull() ?: return
        _uiState.update { it.copy(backStack = stack.dropLast(1)) }
        viewModelScope.launch {
            openPassageInternal(
                bookId = target.bookId,
                chapterNumber = target.chapterNumber,
                verseNumber = target.verseNumber,
                pushReturnPoint = false,
                recordInHistory = false,
                highlightArrival = true,
            )
        }
    }

    fun navigateAdjacentBook(delta: Int) {
        val state = _uiState.value
        val books = state.allBooks
        val currentBook = state.currentBook ?: return
        val idx = books.indexOfFirst { it.id == currentBook.id }
        if (idx < 0) return
        val nextIdx = idx + delta
        if (nextIdx !in books.indices) return
        val nextBook = books[nextIdx]
        val targetChapter = if (delta < 0) nextBook.chapterCount else 1
        jumpToPassage(nextBook.id, targetChapter, 1, pushBackStack = false)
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
                )).takeLast(12)
            } else {
                current.backStack
            }
        } else {
            current.backStack
        }

        val content = bibleRepo.getBookContent(bookId)
        val clampedChapter = chapterNumber.coerceIn(1, content.book.chapterCount)
        val clampedVerse = verseNumber.coerceAtLeast(1)

        val restoredIdx = if (restoreBlockId > 0) {
            content.blocks.indexOfFirst { it.id == restoreBlockId }.takeIf { it >= 0 }
        } else null
        val targetIdx = restoredIdx ?: content.firstBlockIndexFor(clampedChapter, clampedVerse)
        val targetBlock = content.blocks.getOrNull(targetIdx)
        val targetBlockId = targetBlock?.id ?: 0

        // When jumping to a verse mid-way inside a long multi-verse prose block, compute its proportional offset!
        val computedFraction = if (restoredIdx != null) {
            restoreScrollFraction.coerceIn(0f, 0.95f)
        } else if (targetBlock != null && clampedVerse > 1 && targetBlock.text.length > 180) {
            val seg = content.segmentsByBlock[targetBlock.id]?.firstOrNull { it.verseNumber == clampedVerse }
            if (seg != null && seg.startChar > 40) {
                ((seg.startChar.toFloat() / targetBlock.text.length.toFloat()) - 0.08f).coerceIn(0f, 0.85f)
            } else 0f
        } else 0f

        if (current.bookContent?.book?.id != content.book.id) {
            observeAnnotationsForBook(content.book.id)
        }

        val arrivalPeek = if (highlightArrival) {
            buildPeekCue(content, clampedChapter, clampedVerse, targetBlockId)
        } else {
            null
        }

        _uiState.update {
            it.copy(
                isReady = true,
                bookContent = content,
                currentChapter = clampedChapter,
                currentVerse = clampedVerse,
                currentBlockId = targetBlockId,
                currentBlockScrollFraction = computedFraction,
                targetBlockIndex = targetIdx,
                targetScrollFraction = computedFraction,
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
            )
        )
        userRepo.recordBookProgress(content.book.id, clampedChapter, clampedVerse)
        if (recordInHistory) {
            userRepo.recordHistory(content.book.id, clampedChapter, clampedVerse)
        }
    }

    private fun observeAnnotationsForBook(bookId: Int) {
        bookAnnotationsJob?.cancel()
        bookAnnotationsJob = viewModelScope.launch {
            launch {
                userRepo.observeHighlightsForBook(bookId).collectLatest { list ->
                    _uiState.update { it.copy(bookHighlights = list) }
                }
            }
            launch {
                userRepo.observeNotesForBook(bookId).collectLatest { list ->
                    _uiState.update { it.copy(bookNotes = list) }
                }
            }
        }
    }

    fun onReadingPositionChanged(
        chapterNumber: Int,
        verseNumber: Int,
        blockId: Int,
        scrollFraction: Float = 0f,
        dissolveChrome: Boolean = true,
    ) {
        val book = _uiState.value.currentBook ?: return
        val clampedFrac = scrollFraction.coerceIn(0f, 0.98f)
        _uiState.update { state ->
            state.copy(
                currentChapter = chapterNumber,
                currentVerse = verseNumber.coerceAtLeast(1),
                currentBlockId = blockId,
                currentBlockScrollFraction = clampedFrac,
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

    fun onVerseTapped(block: BlockEntity, rawCharOffset: Int) {
        val content = _uiState.value.bookContent ?: return
        val state = _uiState.value

        if (state.activeSelection != null) {
            extendSelectionToTarget(block, rawCharOffset)
            return
        }
        if (state.displaySheetVisible) {
            _uiState.update { it.copy(displaySheetVisible = false) }
            return
        }
        if (state.chromeVisible) {
            _uiState.update { it.copy(chromeVisible = false, versePeek = null) }
            return
        }

        val segs = content.segmentsByBlock[block.id].orEmpty()
        val verseNum = segs.firstOrNull { rawCharOffset in it.startChar..it.endChar }?.verseNumber
            ?: segs.minByOrNull { seg ->
                when {
                    rawCharOffset < seg.startChar -> seg.startChar - rawCharOffset
                    rawCharOffset > seg.endChar -> rawCharOffset - seg.endChar
                    else -> 0
                }
            }?.verseNumber
            ?: block.startVerse
            ?: state.currentVerse

        val alreadyPeeking = state.versePeek != null
        val peek = buildPeekCue(content, block.chapterNumber, verseNum, block.id)

        _uiState.update {
            it.copy(
                versePeek = peek,
                chromeVisible = alreadyPeeking,
                currentChapter = block.chapterNumber,
                currentVerse = verseNum,
                currentBlockId = block.id,
            )
        }
        schedulePeekDismiss(4000L)
    }

    private fun buildPeekCue(content: BookContent, chapterNumber: Int, verseNumber: Int, blockId: Int): VersePeekCue {
        val fns = content.footnotesByVerse[chapterNumber to verseNumber].orEmpty()
        val xrefs = content.crossRefsByVerse[chapterNumber to verseNumber].orEmpty()
        val notes = _uiState.value.bookNotes.filter {
            it.chapterNumber == chapterNumber && verseNumber in it.startVerse..it.endVerse
        }
        return VersePeekCue(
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
        val content = _uiState.value.bookContent ?: return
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
    ) {
        val content = _uiState.value.bookContent ?: return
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
                    versePeek = null,
                )
            }
        }
    }

    fun dismissReferenceSheet() {
        _uiState.update { it.copy(referenceSheet = null) }
    }

    /**
     * Fix 3: Start word selection on long-press.
     */
    fun startWordSelection(block: BlockEntity, rawCharOffset: Int) {
        val content = _uiState.value.bookContent ?: return
        val segs = content.segmentsByBlock[block.id].orEmpty()
        val seg = segs.firstOrNull { rawCharOffset in it.startChar..it.endChar }
            ?: segs.firstOrNull()
            ?: return

        val segText = block.text.substring(
            seg.startChar.coerceIn(0, block.text.length),
            seg.endChar.coerceIn(0, block.text.length),
        )
        val localChar = (rawCharOffset - seg.startChar).coerceIn(0, segText.length)
        val tokens = AnnotationAnchorResolver.tokenize(segText)
        if (tokens.isEmpty()) return

        val tappedWord = AnnotationAnchorResolver.findWordAtChar(segText, localChar) ?: tokens.first()
        val anchor = AnnotationAnchorResolver.buildAnchor(segText, tappedWord.wordIndex, tappedWord.wordIndex)
        val rawStart = seg.startChar + tappedWord.startChar
        val rawEnd = seg.startChar + tappedWord.endChar - 1

        val existingHl = _uiState.value.bookHighlights.firstOrNull {
            it.chapterNumber == block.chapterNumber &&
                seg.verseNumber in it.startVerse..it.endVerse &&
                tappedWord.wordIndex in it.startWordIdx..it.endWordIdx
        }

        _uiState.update {
            it.copy(
                activeSelection = ActiveWordSelection(
                    anchorBlockId = block.id,
                    chapterNumber = block.chapterNumber,
                    startVerse = seg.verseNumber,
                    endVerse = seg.verseNumber,
                    startWordIdx = anchor.startWordIdx,
                    endWordIdx = anchor.endWordIdx,
                    isMultiVerseOrWholeVerse = false,
                    singleBlockRawRange = rawStart..rawEnd,
                    exactQuote = anchor.exactQuote,
                    prefixQuote = anchor.prefixQuote,
                    suffixQuote = anchor.suffixQuote,
                    existingHighlightId = existingHl?.id,
                ),
                chromeVisible = false,
                displaySheetVisible = false,
                versePeek = null,
            )
        }
    }

    /**
     * Fix 3: Real-time Long-Press + Drag phrase selection sweeping across words or verses under the thumb!
     */
    fun updateDragSelection(block: BlockEntity, anchorRawChar: Int, currentRawChar: Int) {
        val content = _uiState.value.bookContent ?: return
        val segs = content.segmentsByBlock[block.id].orEmpty()
        if (segs.isEmpty()) return

        val lowRaw = minOf(anchorRawChar, currentRawChar).coerceIn(0, block.text.length)
        val highRaw = maxOf(anchorRawChar, currentRawChar).coerceIn(lowRaw, block.text.length)

        val startSeg = segs.firstOrNull { lowRaw in it.startChar..it.endChar }
            ?: segs.minByOrNull { kotlin.math.abs(it.startChar - lowRaw) }
            ?: return
        val endSeg = segs.firstOrNull { highRaw in it.startChar..it.endChar }
            ?: segs.minByOrNull { kotlin.math.abs(it.endChar - highRaw) }
            ?: startSeg

        if (startSeg.verseNumber == endSeg.verseNumber) {
            val segText = block.text.substring(
                startSeg.startChar.coerceIn(0, block.text.length),
                startSeg.endChar.coerceIn(0, block.text.length),
            )
            val w1 = AnnotationAnchorResolver.findWordAtChar(segText, (lowRaw - startSeg.startChar).coerceIn(0, segText.length)) ?: return
            val w2 = AnnotationAnchorResolver.findWordAtChar(segText, (highRaw - startSeg.startChar).coerceIn(0, segText.length)) ?: w1
            updateSingleBlockWordBounds(startSeg, block.text, minOf(w1.wordIndex, w2.wordIndex), maxOf(w1.wordIndex, w2.wordIndex))
        } else {
            // Dragged across a verse boundary inside the same prose paragraph -> seamless multi-verse selection!
            selectVerseRange(
                content = content,
                chapterNumber = block.chapterNumber,
                startVerse = minOf(startSeg.verseNumber, endSeg.verseNumber),
                endVerse = maxOf(startSeg.verseNumber, endSeg.verseNumber),
            )
        }
    }

    fun extendSelectionToTarget(block: BlockEntity, rawCharOffset: Int) {
        val sel = _uiState.value.activeSelection ?: return
        val content = _uiState.value.bookContent ?: return
        if (block.chapterNumber != sel.chapterNumber) {
            clearSelection()
            return
        }

        val segs = content.segmentsByBlock[block.id].orEmpty()
        val tappedSeg = segs.firstOrNull { rawCharOffset in it.startChar..it.endChar }
            ?: segs.firstOrNull()
            ?: return

        if (!sel.isMultiVerseOrWholeVerse && block.id == sel.anchorBlockId && tappedSeg.verseNumber == sel.startVerse) {
            val segText = block.text.substring(
                tappedSeg.startChar.coerceIn(0, block.text.length),
                tappedSeg.endChar.coerceIn(0, block.text.length),
            )
            val localChar = (rawCharOffset - tappedSeg.startChar).coerceIn(0, segText.length)
            val word = AnnotationAnchorResolver.findWordAtChar(segText, localChar) ?: return
            val tokens = AnnotationAnchorResolver.tokenize(segText)
            val newStart = minOf(sel.startWordIdx, word.wordIndex).coerceIn(0, tokens.lastIndex)
            val newEnd = maxOf(sel.endWordIdx, word.wordIndex).coerceIn(newStart, tokens.lastIndex)
            updateSingleBlockWordBounds(tappedSeg, block.text, newStart, newEnd)
            return
        }

        val newStartV = minOf(sel.startVerse, tappedSeg.verseNumber)
        val newEndV = maxOf(sel.endVerse, tappedSeg.verseNumber)
        selectVerseRange(content, sel.chapterNumber, newStartV, newEndV)
    }

    fun expandSelectionWholeVerse() {
        val sel = _uiState.value.activeSelection ?: return
        val content = _uiState.value.bookContent ?: return
        selectVerseRange(content, sel.chapterNumber, sel.startVerse, sel.endVerse)
    }

    fun nudgeSelectionVerseRange(deltaEnd: Int) {
        val sel = _uiState.value.activeSelection ?: return
        val content = _uiState.value.bookContent ?: return
        val maxV = content.chapters.firstOrNull { it.chapterNumber == sel.chapterNumber }?.verseCount ?: sel.endVerse
        val newEnd = (sel.endVerse + deltaEnd).coerceIn(sel.startVerse, maxV.coerceAtLeast(sel.startVerse))
        selectVerseRange(content, sel.chapterNumber, sel.startVerse, newEnd)
    }

    fun nudgeSelectionStart(delta: Int) {
        val sel = _uiState.value.activeSelection ?: return
        val content = _uiState.value.bookContent ?: return
        if (sel.isMultiVerseOrWholeVerse) {
            val newStart = (sel.startVerse + delta).coerceIn(1, sel.endVerse)
            selectVerseRange(content, sel.chapterNumber, newStart, sel.endVerse)
            return
        }
        val block = content.blocks.firstOrNull { it.id == sel.anchorBlockId } ?: return
        val seg = content.segmentsByBlock[block.id]?.firstOrNull { it.verseNumber == sel.startVerse } ?: return
        val segText = block.text.substring(seg.startChar.coerceIn(0, block.text.length), seg.endChar.coerceIn(0, block.text.length))
        val tokens = AnnotationAnchorResolver.tokenize(segText)
        if (tokens.isEmpty()) return
        val newStart = (sel.startWordIdx + delta).coerceIn(0, sel.endWordIdx)
        updateSingleBlockWordBounds(seg, block.text, newStart, sel.endWordIdx)
    }

    fun nudgeSelectionEnd(delta: Int) {
        val sel = _uiState.value.activeSelection ?: return
        val content = _uiState.value.bookContent ?: return
        if (sel.isMultiVerseOrWholeVerse) {
            nudgeSelectionVerseRange(delta)
            return
        }
        val block = content.blocks.firstOrNull { it.id == sel.anchorBlockId } ?: return
        val seg = content.segmentsByBlock[block.id]?.firstOrNull { it.verseNumber == sel.startVerse } ?: return
        val segText = block.text.substring(seg.startChar.coerceIn(0, block.text.length), seg.endChar.coerceIn(0, block.text.length))
        val tokens = AnnotationAnchorResolver.tokenize(segText)
        if (tokens.isEmpty()) return
        val newEnd = (sel.endWordIdx + delta).coerceIn(sel.startWordIdx, tokens.lastIndex)
        updateSingleBlockWordBounds(seg, block.text, sel.startWordIdx, newEnd)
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
                )
            )
        }
    }

    private fun updateSingleBlockWordBounds(
        seg: com.bsbapp.data.bible.VerseSegmentEntity,
        blockText: String,
        newStartWord: Int,
        newEndWord: Int,
    ) {
        val segText = blockText.substring(
            seg.startChar.coerceIn(0, blockText.length),
            seg.endChar.coerceIn(0, blockText.length),
        )
        val tokens = AnnotationAnchorResolver.tokenize(segText)
        if (tokens.isEmpty()) return
        val sIdx = newStartWord.coerceIn(0, tokens.lastIndex)
        val eIdx = newEndWord.coerceIn(sIdx, tokens.lastIndex)
        val anchor = AnnotationAnchorResolver.buildAnchor(segText, sIdx, eIdx)
        val rawStart = seg.startChar + tokens[sIdx].startChar
        val rawEnd = seg.startChar + tokens[eIdx].endChar - 1
        _uiState.update { state ->
            state.copy(
                activeSelection = state.activeSelection?.copy(
                    startVerse = seg.verseNumber,
                    endVerse = seg.verseNumber,
                    startWordIdx = anchor.startWordIdx,
                    endWordIdx = anchor.endWordIdx,
                    isMultiVerseOrWholeVerse = false,
                    singleBlockRawRange = rawStart..rawEnd,
                    exactQuote = anchor.exactQuote,
                    prefixQuote = anchor.prefixQuote,
                    suffixQuote = anchor.suffixQuote,
                )
            )
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(activeSelection = null) }
    }

    fun applyHighlight(colorKey: String, styleKey: String) {
        val book = _uiState.value.currentBook ?: return
        val sel = _uiState.value.activeSelection ?: return
        viewModelScope.launch {
            val startVid = VerseId.of(book.id, sel.chapterNumber, sel.startVerse)
            val endVid = VerseId.of(book.id, sel.chapterNumber, sel.endVerse)
            userRepo.saveHighlight(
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
            _uiState.update { it.copy(activeSelection = null) }
            showMessage("Highlighted ${sel.formatVerseRange(book.shortName)}")
        }
    }

    fun removeSelectedHighlight() {
        val hlId = _uiState.value.activeSelection?.existingHighlightId ?: return
        viewModelScope.launch {
            userRepo.deleteHighlight(hlId)
            _uiState.update { it.copy(activeSelection = null) }
            showMessage("Highlight removed")
        }
    }

    /**
     * Fix 4: Matches ONLY an existing note with identical word bounds so selecting a different
     * clause in the same verse creates a second distinct margin note instead of overwriting!
     */
    fun openNoteEditorFromSelection() {
        val book = _uiState.value.currentBook ?: return
        val sel = _uiState.value.activeSelection ?: return
        val notesOnVerse = _uiState.value.bookNotes.filter {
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
        val countOnVerse = _uiState.value.bookNotes.count {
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
        val content = _uiState.value.bookContent ?: return
        val ch = _uiState.value.versePeek?.chapterNumber ?: _uiState.value.currentChapter
        val v = _uiState.value.versePeek?.verseNumber ?: _uiState.value.currentVerse
        val notesOnVerse = _uiState.value.bookNotes.filter {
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
        viewModelScope.launch {
            if (trimmed.isEmpty() && editor.existingNoteId != 0L) {
                userRepo.deleteNote(editor.existingNoteId)
                showMessage("Margin note deleted")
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
        viewModelScope.launch {
            userRepo.deleteNote(noteId)
            _uiState.update { it.copy(noteEditor = null, expandedNoteIds = it.expandedNoteIds - noteId) }
            showMessage("Margin note deleted")
        }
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
        val book = _uiState.value.currentBook ?: return
        val sel = _uiState.value.activeSelection ?: return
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
        val content = _uiState.value.bookContent ?: return null
        val sel = _uiState.value.activeSelection ?: return null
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

    fun dropRibbonAtVerse(ribbon: RibbonEntity, chapter: Int, verse: Int, blockId: Int) {
        val book = _uiState.value.currentBook ?: return
        viewModelScope.launch {
            userRepo.moveRibbonTo(ribbon, book.id, chapter, verse, blockId)
            _uiState.update { it.copy(versePeek = null) }
            showMessage("Moved “${ribbon.name}” ribbon to ${book.shortName} $chapter:$verse")
        }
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
    fun updateCanonOrder(order: CanonOrder) = viewModelScope.launch { prefsRepo.updateCanonOrder(order) }
    fun updateCopyFormat(format: CopyFormat) = viewModelScope.launch { prefsRepo.updateCopyFormat(format) }
    fun updateKeepScreenAwake(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateKeepScreenAwake(enabled) }
    fun updateBrightnessOverride(value: Float) = viewModelScope.launch { prefsRepo.updateBrightnessOverride(value) }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(transientMessage = msg) }
        messageDismissJob?.cancel()
        messageDismissJob = viewModelScope.launch {
            delay(2600)
            _uiState.update { it.copy(transientMessage = null) }
        }
    }
}
