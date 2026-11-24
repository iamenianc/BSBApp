package com.bsbapp

import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.LastReadPosition
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.ui.reader.ReaderUndoAction
import com.bsbapp.ui.reader.ReaderViewModel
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
class ReaderViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private fun createEnv(initialSettings: ReaderSettings = ReaderSettings()): Triple<ReaderViewModel, FakeUserDao, FakeReaderPreferencesStore> {
        val store = TestFixtures.createRichFakeStore()
        val bibleRepo = BibleRepository(store, mainRule.dispatcher)
        val dao = FakeUserDao()
        val userRepo = UserDataRepository(dao, mainRule.dispatcher)
        val prefs = FakeReaderPreferencesStore(initialSettings)
        val vm = ReaderViewModel(bibleRepo, userRepo, prefs)
        return Triple(vm, dao, prefs)
    }

    @Test
    fun launchesDirectlyToLastReadPositionWithoutBackStackOrHistory() = runTest(mainRule.dispatcher) {
        val initial = ReaderSettings(
            lastRead = LastReadPosition(
                bookId = 19,
                bookName = "Psalms",
                chapterNumber = 1,
                verseNumber = 2,
                blockId = 204,
                blockScrollFraction = 0.25f,
                charOffset = 7,
            )
        )
        val (vm, dao, _) = createEnv(initial)
        runCurrent()

        val state = vm.uiState.value
        assertTrue(state.isReady)
        assertEquals(19, state.currentBook?.id)
        assertEquals(1, state.currentChapter)
        assertEquals(2, state.currentVerse)
        assertEquals(204, state.currentBlockId)
        assertEquals(0.25f, state.currentBlockScrollFraction, 0.001f)
        assertEquals(7, state.currentCharOffset)
        assertTrue(state.backStack.isEmpty())
        assertTrue(dao.getAllHistory().isEmpty())
        assertEquals("Psalms 1", state.headerReference)
    }

    @Test
    fun jumpToPassagePushesBackStackAutoOpensOmittedVerseFootnoteAndDismissesArrivalCues() = runTest(mainRule.dispatcher) {
        val (vm, dao, _) = createEnv()
        runCurrent()
        assertEquals(1, vm.uiState.value.currentBook?.id)

        // Jump to omitted verse Matthew 17:21 -> anchors on 17:20 + auto-opens footnote 401 with notice
        vm.jumpToPassage(bookId = 40, chapterNumber = 17, verseNumber = 21, pushBackStack = true)
        runCurrent()

        val afterOmitted = vm.uiState.value
        assertEquals(40, afterOmitted.currentBook?.id)
        assertEquals(17, afterOmitted.currentChapter)
        assertEquals(20, afterOmitted.currentVerse)
        assertEquals(1, afterOmitted.backStack.size)
        assertEquals("Gen 1:1", afterOmitted.returnPoint?.label)
        assertNotNull(afterOmitted.referenceSheet)
        assertEquals(401, afterOmitted.referenceSheet?.focusedFootnoteId)
        assertTrue(afterOmitted.referenceSheet?.omittedVerseNotice?.contains("Matthew 17:21") == true)
        assertEquals(17 to 20, afterOmitted.arrivalHighlightVerse)
        assertEquals(1, dao.getAllHistory().size)

        // Arrival highlight pulse auto-clears after 2400ms
        advanceTimeBy(2500L)
        runCurrent()
        assertNull(vm.uiState.value.arrivalHighlightVerse)

        // Return pops back stack to Genesis 1:1
        vm.returnToPreviousLocation()
        runCurrent()
        assertEquals(1, vm.uiState.value.currentBook?.id)
        assertEquals(1, vm.uiState.value.currentChapter)
        assertEquals(1, vm.uiState.value.currentVerse)
        assertTrue(vm.uiState.value.backStack.isEmpty())
    }

    @Test
    fun backStackCapsAtTwelveEntriesAndSupportsIndexJump() = runTest(mainRule.dispatcher) {
        val (vm, _, _) = createEnv()
        runCurrent()

        // Jump 15 distinct times -> stack caps at 12
        val bookIds = listOf(14, 19, 23, 40, 43, 45, 46, 65, 66, 1, 14, 19, 23, 40, 43)
        for (bid in bookIds) {
            vm.jumpToPassage(bid, 1, 1, pushBackStack = true)
            runCurrent()
        }
        assertEquals(12, vm.uiState.value.backStack.size)

        // Jump to index 3 trims stack to first 3 entries
        val target = vm.uiState.value.backStack[3]
        vm.returnToBackStackIndex(3)
        runCurrent()
        assertEquals(target.bookId, vm.uiState.value.currentBook?.id)
        assertEquals(3, vm.uiState.value.backStack.size)
    }

    @Test
    fun adjacentChapterAndBookNavigationCrossesBoundariesAndSupportsOpenAtBookEnd() = runTest(mainRule.dispatcher) {
        val (vm, _, _) = createEnv()
        runCurrent()

        // Genesis has 2 chapters: ch1 -> ch2 -> next book (2 Chronicles ch1)
        vm.navigateAdjacentChapter(1)
        runCurrent()
        assertEquals(1, vm.uiState.value.currentBook?.id)
        assertEquals(2, vm.uiState.value.currentChapter)

        vm.navigateAdjacentChapter(1)
        runCurrent()
        assertEquals(14, vm.uiState.value.currentBook?.id)
        assertEquals(1, vm.uiState.value.currentChapter)

        // Navigating backward with openAtBookEnd lands at the last block & text.length of Genesis
        vm.navigateAdjacentBook(delta = -1, openAtBookEnd = true)
        runCurrent()
        assertEquals(1, vm.uiState.value.currentBook?.id)
        assertEquals(2, vm.uiState.value.currentChapter)
        assertEquals(102, vm.uiState.value.currentBlockId)
        assertTrue(vm.uiState.value.currentCharOffset > 0)

        // Navigating backward past first book (Genesis) is a safe no-op
        vm.navigateAdjacentBook(delta = -1)
        runCurrent()
        assertEquals(1, vm.uiState.value.currentBook?.id)
    }

    @Test
    fun continuousScrollLoadsAdjacentBooksEvictsWindowAndUpdatesActiveBookOnScroll() = runTest(mainRule.dispatcher) {
        val (vm, _, prefs) = createEnv()
        runCurrent()
        assertEquals(listOf(1), vm.uiState.value.loadedScrollBooks.map { it.book.id })

        // Append next book (14) and verify deduplication on repeat call
        vm.ensureNextBookLoadedForScroll()
        runCurrent()
        vm.ensureNextBookLoadedForScroll()
        runCurrent()
        assertEquals(listOf(1, 14, 19), vm.uiState.value.loadedScrollBooks.map { it.book.id })

        // Scrolling into book 14 switches active bookContent & persists after 250ms debounce
        vm.onReadingPositionChanged(
            chapterNumber = 1,
            verseNumber = 1,
            blockId = 1400,
            scrollFraction = 0.3f,
            dissolveChrome = true,
            bookId = 14,
        )
        runCurrent()
        assertEquals(14, vm.uiState.value.currentBook?.id)
        assertFalse(vm.uiState.value.chromeVisible)

        advanceTimeBy(260L)
        runCurrent()
        assertEquals(14, prefs.currentSettings().lastRead.bookId)

        // Switching canon order resets loadedScrollBooks to current book only
        vm.updateCanonOrder(CanonOrder.TANAKH)
        runCurrent()
        assertEquals(listOf(14), vm.uiState.value.loadedScrollBooks.map { it.book.id })
        // Prepending previous book in Tanakh order loads the book preceding 2CH (which is 1CH? In fixture: PSA=27 < 2CH=39 -> PSA)
        vm.ensurePreviousBookLoadedForScroll()
        runCurrent()
        assertEquals(listOf(19, 14), vm.uiState.value.loadedScrollBooks.map { it.book.id })
    }

    @Test
    fun tapDismissalPriorityProtectsUnsavedNoteEditsAndTogglesChromeWithVersePeek() = runTest(mainRule.dispatcher) {
        val (vm, _, _) = createEnv()
        runCurrent()
        val genBlock = vm.uiState.value.bookContent!!.blocks[1]

        // 1. Clean canvas tap summons BOTH chrome and VersePeekCue
        vm.onVerseTapped(genBlock, rawCharOffset = 5)
        runCurrent()
        assertTrue(vm.uiState.value.chromeVisible)
        assertEquals("Genesis 1:1", vm.uiState.value.versePeek?.coordinateLabel)
        assertEquals(1, vm.uiState.value.versePeek?.footnoteCount)

        // 2. Second tap dismisses BOTH chrome and versePeek
        vm.onMarginOrWhitespaceTapped()
        runCurrent()
        assertFalse(vm.uiState.value.chromeVisible)
        assertNull(vm.uiState.value.versePeek)

        // 3. Margin whitespace tap on clean canvas also summons chrome + peek
        vm.onMarginOrWhitespaceTapped()
        runCurrent()
        assertTrue(vm.uiState.value.chromeVisible)
        assertNotNull(vm.uiState.value.versePeek)

        // 4. Display sheet dismissed before touching canvas
        vm.openDisplaySheet()
        runCurrent()
        assertTrue(vm.uiState.value.displaySheetVisible)
        assertFalse(vm.uiState.value.chromeVisible)
        vm.onVerseTapped(genBlock, 5)
        runCurrent()
        assertFalse(vm.uiState.value.displaySheetVisible)
        assertFalse(vm.uiState.value.chromeVisible)

        // 5. Note editor with unsaved changes MUST NOT be silently dismissed by canvas tap
        vm.openNoteEditorForCurrentVerse()
        runCurrent()
        assertNotNull(vm.uiState.value.noteEditor)
        vm.updateNoteEditorBody("Important meditation")
        assertTrue(vm.uiState.value.noteEditor!!.hasUnsavedChanges)

        vm.onVerseTapped(genBlock, 5)
        vm.onMarginOrWhitespaceTapped()
        runCurrent()
        assertNotNull("Unsaved note editor must stay open", vm.uiState.value.noteEditor)

        // Clearing body back to initial allows tap-to-dismiss
        vm.updateNoteEditorBody("")
        vm.onMarginOrWhitespaceTapped()
        runCurrent()
        assertNull(vm.uiState.value.noteEditor)
    }

    @Test
    fun wordSelectionDragHandlesHighlightEditingAndUndoLifecycle() = runTest(mainRule.dispatcher) {
        val (vm, dao, prefs) = createEnv()
        runCurrent()

        // Open Psalms so we exercise poetic multi-block verse (q1 id=202 + q2 id=203 for Psalm 1:1)
        vm.jumpToPassage(19, 1, 1, pushBackStack = false)
        runCurrent()
        val psa = vm.uiState.value.bookContent!!
        val q1 = psa.blocks.first { it.id == 202 } // "The LORD is my shepherd;"
        val q2 = psa.blocks.first { it.id == 203 } // "I shall not want."
        val v2 = psa.blocks.first { it.id == 204 } // verse 2

        // Long-press word 1 ("LORD") in q1
        vm.startWordSelection(q1, rawCharOffset = 5)
        runCurrent()
        val sel1 = vm.uiState.value.activeSelection!!
        assertEquals(1, sel1.startWordIdx)
        assertEquals(1, sel1.endWordIdx)
        assertEquals("LORD", sel1.exactQuote)

        // Cross-block drag from q1 word 1 to q2 word 1 ("shall", whole-verse word idx 6) stays single-verse across both blocks!
        vm.updateCrossBlockDragSelection(q1, 5, q2, 3)
        runCurrent()
        val sel2 = vm.uiState.value.activeSelection!!
        assertEquals(1, sel2.startVerse)
        assertEquals(1, sel2.endVerse)
        assertEquals(1, sel2.startWordIdx)
        assertEquals(6, sel2.endWordIdx)
        assertEquals(202, sel2.startBlockId)
        assertEquals(203, sel2.endBlockId)

        // Apply highlight -> keeps selection bar open, saves lastHighlightStyle, updates highlightsByBook
        vm.applyHighlight("SAGE", "MARGIN_BAR")
        runCurrent()
        assertEquals("MARGIN_BAR", prefs.currentSettings().lastHighlightStyle)
        assertNotNull(vm.uiState.value.activeSelection?.existingHighlightId)
        assertEquals(1, dao.getAllHighlights().size)

        // Update style on active highlight
        vm.updateExistingHighlightStyle("UNDERLINE")
        runCurrent()
        assertEquals("UNDERLINE", dao.getAllHighlights().single().styleKey)
        assertEquals("UNDERLINE", vm.uiState.value.activeSelection?.existingHighlightStyleKey)

        // Clear selection, then verify hasHighlightAt & 1-tap highlight re-open
        vm.clearSelection()
        runCurrent()
        assertTrue(vm.hasHighlightAt(q1, 5))
        assertFalse(vm.hasHighlightAt(v2, 0))

        vm.onVerseTapped(q1, 5)
        runCurrent()
        assertNotNull("1-tap on highlight should reopen selection bar", vm.uiState.value.activeSelection)
        assertNotNull(vm.uiState.value.activeSelection?.existingHighlightId)

        // Remove highlight -> triggers undo action, undo restores it!
        vm.removeSelectedHighlight()
        runCurrent()
        assertNull(vm.uiState.value.activeSelection)
        assertTrue(dao.getAllHighlights().isEmpty())
        assertTrue(vm.uiState.value.pendingUndo is ReaderUndoAction.DeletedHighlight)

        vm.undoLastDelete()
        runCurrent()
        assertNull(vm.uiState.value.pendingUndo)
        assertEquals(1, dao.getAllHighlights().size)

        // Multi-verse drag across v1 -> v2 + handle nudging + copy formatting
        vm.startWordSelection(q1, 0)
        vm.updateCrossBlockDragSelection(q1, 0, v2, 3)
        runCurrent()
        val multiSel = vm.uiState.value.activeSelection!!
        assertTrue(multiSel.isMultiVerseOrWholeVerse)
        assertEquals(1, multiSel.startVerse)
        assertEquals(2, multiSel.endVerse)
        val formatted = vm.formatSelectionForCopy(CopyFormat.WITH_VERSE_NUMBERS)
        assertNotNull(formatted)
        assertTrue(formatted!!.contains("[1]"))
        assertTrue(formatted.contains("[2]"))
        assertTrue(formatted.contains("Psalms 1:1–2 (BSB)"))

        // Nudge start verse forward to 2
        vm.nudgeSelectionStart(1)
        runCurrent()
        assertEquals(2, vm.uiState.value.activeSelection?.startVerse)
        assertEquals(2, vm.uiState.value.activeSelection?.endVerse)

        // Toggle bookmark for selection
        vm.toggleBookmarkForSelection()
        runCurrent()
        assertNull(vm.uiState.value.activeSelection)
        assertEquals(1, dao.getAllBookmarks().size)
    }

    @Test
    fun noteEditorSupportsDistinctClauseNotesEmptyBodyDeleteWithUndoAndForceNew() = runTest(mainRule.dispatcher) {
        val (vm, dao, _) = createEnv()
        runCurrent()
        val genBlock = vm.uiState.value.bookContent!!.blocks[1]

        // Create note #1 on word 0 ("In")
        vm.startWordSelection(genBlock, 0)
        vm.openNoteEditorFromSelection()
        vm.updateNoteEditorBody("First clause note")
        vm.saveActiveNote()
        runCurrent()
        assertEquals(1, dao.getAllNotes().size)
        val note1Id = dao.getAllNotes().single().id
        assertTrue(note1Id in vm.uiState.value.expandedNoteIds)

        // Selecting a DIFFERENT word on the same verse opens a NEW note (existingNoteId == 0)
        vm.startWordSelection(genBlock, 17) // "God"
        vm.openNoteEditorFromSelection()
        runCurrent()
        assertEquals(0L, vm.uiState.value.noteEditor?.existingNoteId)
        assertEquals(1, vm.uiState.value.noteEditor?.existingNotesCountOnVerse)
        vm.updateNoteEditorBody("Second clause note")
        vm.saveActiveNote()
        runCurrent()
        assertEquals(2, dao.getAllNotes().size)

        // Toggle expand/collapse
        vm.toggleMarginNoteExpanded(note1Id)
        assertFalse(note1Id in vm.uiState.value.expandedNoteIds)
        vm.toggleMarginNoteExpanded(note1Id)
        assertTrue(note1Id in vm.uiState.value.expandedNoteIds)

        // Saving empty body on an existing note deletes it and offers Undo
        vm.openNoteEditorForExisting(dao.getAllNotes().first { it.id == note1Id })
        vm.updateNoteEditorBody("   ")
        vm.saveActiveNote()
        runCurrent()
        assertEquals(1, dao.getAllNotes().size)
        assertTrue(vm.uiState.value.pendingUndo is ReaderUndoAction.DeletedNote)

        vm.undoLastDelete()
        runCurrent()
        assertEquals(2, dao.getAllNotes().size)

        // openNoteEditorForCurrentVerse(forceNew = false) edits existing; startFreshNoteInActiveEditor resets to new
        vm.openNoteEditorForCurrentVerse(forceNew = false)
        runCurrent()
        assertTrue((vm.uiState.value.noteEditor?.existingNoteId ?: 0L) > 0L)
        vm.startFreshNoteInActiveEditor()
        assertEquals(0L, vm.uiState.value.noteEditor?.existingNoteId)
        assertEquals("", vm.uiState.value.noteEditor?.body)
    }

    @Test
    fun openReferencesForBlockMergesSiblingPoeticVerseFootnotesWithoutDuplicates() = runTest(mainRule.dispatcher) {
        val (vm, _, _) = createEnv()
        runCurrent()

        vm.jumpToPassage(19, 1, 1, pushBackStack = false)
        runCurrent()
        val psa = vm.uiState.value.bookContent!!
        val q1 = psa.blocks.first { it.id == 202 }

        // q1 has fn 20, sibling q2 of same verse 1 has fn 21 -> both should merge cleanly!
        vm.openReferencesForBlock(q1, tappedVerse = 1)
        runCurrent()

        val sheet = vm.uiState.value.referenceSheet
        assertNotNull(sheet)
        assertEquals("Psalms 1:1", sheet!!.title)
        assertEquals(listOf(20, 21), sheet.footnotes.map { it.first.id })
        assertEquals(20, sheet.focusedFootnoteId)
    }

    @Test
    fun pinchFontSizePreviewPinsAgainstStaleSettingsEmissionsAndCommitsCleanly() = runTest(mainRule.dispatcher) {
        val (vm, _, prefs) = createEnv(ReaderSettings(fontSizeSp = 17.5f))
        runCurrent()

        vm.onPinchFontSizeStart()
        vm.onPinchFontSizePreview(22.3f) // quantizes to 22.5
        assertEquals(22.5f, vm.uiState.value.settings.fontSizeSp, 0.001f)

        // Simulate an unrelated DataStore preference change while pinch is in flight
        prefs.updateRedLetter(false)
        runCurrent()
        // Pinned pinch font size MUST NOT revert to 17.5f
        assertEquals(22.5f, vm.uiState.value.settings.fontSizeSp, 0.001f)
        assertFalse(vm.uiState.value.settings.redLetterEnabled)

        vm.commitPinchFontSize(23.1f) // quantizes to 23.0
        runCurrent()
        assertEquals(23.0f, prefs.currentSettings().fontSizeSp, 0.001f)
        assertEquals(23.0f, vm.uiState.value.settings.fontSizeSp, 0.001f)

        // Slider previews clamp & step cleanly without writing DataStore
        vm.previewLineHeight(5.0f)
        assertEquals(2.25f, vm.uiState.value.settings.lineHeightMultiplier, 0.001f)
        vm.previewMarginScale(0.05f)
        assertEquals(0.25f, vm.uiState.value.settings.marginScale, 0.001f)
        vm.previewBrightnessOverride(0.6f)
        assertEquals(0.6f, vm.uiState.value.settings.brightnessOverride, 0.001f)
    }
}
