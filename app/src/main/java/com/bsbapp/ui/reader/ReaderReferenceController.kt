package com.bsbapp.ui.reader

import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.repository.BibleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Loads anchored footnotes and cross-reference previews into [ReferenceSheetState].
 */
internal class ReaderReferenceController(
    private val uiState: MutableStateFlow<ReaderUiState>,
    private val scope: CoroutineScope,
    private val bibleRepo: BibleRepository,
) {
    /**
     * Fix 6: Tapping a line-aligned margin cue loads ALL footnotes & cross-references across
     * the entire paragraph block (never hiding verse 7 behind verse 2!), while focusing the
     * specific tapped verse's note when provided.
     */
    fun openReferencesForBlock(block: BlockEntity, tappedVerse: Int? = null) {
        val content = uiState.value.contentForBook(block.bookId) ?: return
        scope.launch {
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

            uiState.update {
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
                    tappedVerseIndicator = tappedVerse?.let { tv ->
                        TappedVerseIndicator(
                            bookId = block.bookId,
                            chapterNumber = block.chapterNumber,
                            verseNumber = tv,
                        )
                    } ?: it.tappedVerseIndicator,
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
        val content = uiState.value.contentForBook(bookId) ?: return
        scope.launch {
            val fns = content.footnotesByVerse[chapterNumber to verseNumber].orEmpty()
            val xrefs = content.crossRefsByVerse[chapterNumber to verseNumber].orEmpty()
            val parsedFns = fns.map { it to bibleRepo.parseFootnoteSpans(it) }
            val previews = bibleRepo.getCrossRefPreviews(xrefs, maxVerses = 20)

            val notice = if (omittedRequestedVerse != null) {
                "${content.book.name} $chapterNumber:$omittedRequestedVerse is preserved in this manuscript footnote on verse $verseNumber."
            } else {
                null
            }

            uiState.update {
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
        uiState.update { it.copy(referenceSheet = null, tappedVerseIndicator = null) }
    }
}
