package com.bsbapp

import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.LastReadPosition
import com.bsbapp.data.prefs.PageTapMode
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.data.user.BookProgressEntity
import com.bsbapp.data.user.BookmarkEntity
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.data.user.ReadingHistoryEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UserDataRepositoryTest {

    @Test
    fun highlightNoteAndBookmarkCrudAndRestoreResetIds() = runTest {
        val dao = FakeUserDao()
        val repo = UserDataRepository(dao, UnconfinedTestDispatcher(testScheduler))

        // Highlight insert, book range observe, delete, restore
        val hlId = repo.saveHighlight(
            HighlightEntity(
                verseId = VerseId.of(43, 3, 16),
                endVerseId = VerseId.of(43, 3, 16),
                startWordIdx = 0, endWordIdx = 3,
                prefixQuote = "", exactQuote = "For God so", suffixQuote = " loved",
                colorKey = "OCHRE", styleKey = "WASH", createdAt = 100L,
            )
        )
        assertTrue(hlId > 0L)
        assertEquals(1, repo.observeHighlightsForBook(43).first().size)
        assertEquals(0, repo.observeHighlightsForBook(1).first().size)

        val savedHl = dao.getAllHighlights().single()
        repo.deleteHighlight(hlId)
        assertTrue(dao.getAllHighlights().isEmpty())
        repo.restoreHighlight(savedHl)
        val restoredHl = dao.getAllHighlights().single()
        assertTrue(restoredHl.id != hlId)
        assertEquals("For God so", restoredHl.exactQuote)

        // Note insert vs update (id != 0 updates existing row instead of duplicating)
        val noteId = repo.saveNote(
            NoteEntity(
                verseId = VerseId.of(19, 23, 1),
                endVerseId = VerseId.of(19, 23, 1),
                startWordIdx = 0, endWordIdx = 4,
                prefixQuote = "", exactQuote = "The LORD is my shepherd", suffixQuote = "",
                body = "Draft note", createdAt = 10L, updatedAt = 10L,
            )
        )
        val updatedId = repo.saveNote(dao.getAllNotes().single().copy(body = "Revised note"))
        assertEquals(noteId, updatedId)
        assertEquals(1, dao.getAllNotes().size)
        assertEquals("Revised note", dao.getAllNotes().single().body)
        assertTrue(dao.getAllNotes().single().updatedAt >= 10L)

        val deletedNote = dao.getAllNotes().single()
        repo.deleteNote(noteId)
        assertTrue(dao.getAllNotes().isEmpty())
        repo.restoreNote(deletedNote)
        assertEquals(1, dao.getAllNotes().size)

        // Bookmark toggle add -> remove -> restore
        assertTrue(repo.toggleBookmark(45, 8, 1, "Romans 8:1"))
        assertEquals(1, dao.getAllBookmarks().size)
        assertFalse(repo.toggleBookmark(45, 8, 1, "Romans 8:1"))
        assertTrue(dao.getAllBookmarks().isEmpty())
        repo.restoreBookmark(BookmarkEntity(id = 77L, verseId = VerseId.of(45, 8, 1), label = "Restored", createdAt = 5L))
        assertEquals(1, dao.getAllBookmarks().size)
        assertEquals("Restored", dao.getAllBookmarks().single().label)
    }

    @Test
    fun recordBookProgressClampsVerseAndRecordHistoryDeduplicatesConsecutiveEntries() = runTest {
        val dao = FakeUserDao()
        val repo = UserDataRepository(dao, UnconfinedTestDispatcher(testScheduler))

        repo.recordBookProgress(bookId = 1, chapter = 3, verse = 0)
        assertEquals(VerseId.of(1, 3, 1), dao.getAllBookProgress().single().verseId)

        // Recording same verse twice consecutively does not duplicate history
        repo.recordHistory(bookId = 43, chapter = 3, verse = 16)
        repo.recordHistory(bookId = 43, chapter = 3, verse = 16)
        assertEquals(1, dao.getAllHistory().size)
        assertEquals(VerseId.of(43, 3, 16), dao.getAllBookProgress().first { it.bookId == 43 }.verseId)

        // Recording a different verse appends and updates book progress
        repo.recordHistory(bookId = 43, chapter = 3, verse = 17)
        assertEquals(2, dao.getAllHistory().size)
        assertEquals(VerseId.of(43, 3, 17), dao.getAllBookProgress().first { it.bookId == 43 }.verseId)
    }

    @Test
    fun losslessJsonRoundTripsAllUserTablesAndEveryReaderSettingField() = runTest {
        val dao = FakeUserDao()
        val repo = UserDataRepository(dao, UnconfinedTestDispatcher(testScheduler))
        val customSettings = ReaderSettings(
            theme = ReadingTheme.SOFT_CHARCOAL,
            followSystemTheme = true,
            preferredLightTheme = ReadingTheme.MUTED_STONE,
            preferredDarkTheme = ReadingTheme.AMOLED_DARK,
            fontChoice = FontChoice.EB_GARAMOND,
            fontSizeSp = 21.5f,
            lineHeightMultiplier = 1.75f,
            marginScale = 1.35f,
            readingMode = ReadingMode.PAGINATED,
            redLetterEnabled = false,
            justifyText = false,
            showVerseNumbers = true,
            showSectionHeadings = true,
            eInkMode = true,
            volumeKeyPageTurn = true,
            pinchToResizeFont = false,
            lastHighlightStyle = "MARGIN_BAR",
            canonOrder = CanonOrder.TANAKH,
            copyFormat = CopyFormat.WITH_VERSE_NUMBERS,
            keepScreenAwake = false,
            brightnessOverride = 0.45f,
            chapterNumeralStyle = ChapterNumeralStyle.DROP,
            pageTapMode = PageTapMode.ONE_HANDED,
            pickerCompactGrid = true,
            pickerPickVerseMode = true,
            lastRead = LastReadPosition(
                bookId = 19,
                bookName = "Psalms",
                chapterNumber = 23,
                verseNumber = 4,
                blockId = 204,
                blockScrollFraction = 0.42f,
                charOffset = 18,
            ),
        )
        val prefs = FakeReaderPreferencesStore(customSettings)

        repo.saveHighlight(
            HighlightEntity(
                verseId = VerseId.of(1, 1, 1), endVerseId = VerseId.of(1, 1, 1),
                startWordIdx = 0, endWordIdx = 2, prefixQuote = "", exactQuote = "In the beginning", suffixQuote = "",
                colorKey = "SAGE", styleKey = "UNDERLINE", createdAt = 1L,
            )
        )
        repo.saveNote(
            NoteEntity(
                verseId = VerseId.of(1, 1, 1), endVerseId = VerseId.of(1, 1, 1),
                startWordIdx = 0, endWordIdx = 2, prefixQuote = "", exactQuote = "In the beginning", suffixQuote = "",
                body = "Creation opening", createdAt = 1L, updatedAt = 2L,
            )
        )
        repo.toggleBookmark(1, 1, 1, "Creation")
        repo.recordHistory(1, 1, 1)

        val exported = repo.exportLosslessJson(prefs)

        // Restore into a completely fresh DAO + default preferences store
        val freshDao = FakeUserDao()
        val freshRepo = UserDataRepository(freshDao, UnconfinedTestDispatcher(testScheduler))
        val freshPrefs = FakeReaderPreferencesStore(ReaderSettings())

        val result = freshRepo.importLosslessJson(exported, freshPrefs)
        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().contains("1 highlights, 1 notes, 1 bookmarks + reader preferences"))
        assertEquals(customSettings, freshPrefs.currentSettings())
        assertEquals(1, freshDao.getAllHighlights().size)
        assertEquals(1, freshDao.getAllNotes().size)
        assertEquals(1, freshDao.getAllBookmarks().size)
        assertEquals(1, freshDao.getAllHistory().size)
        assertEquals(1, freshDao.getAllBookProgress().size)
    }

    @Test
    fun importLosslessJsonSupportsLegacyV1BackupsDeduplicatesAndRejectsCorruptArchives() = runTest {
        val dao = FakeUserDao()
        val repo = UserDataRepository(dao, UnconfinedTestDispatcher(testScheduler))
        val prefs = FakeReaderPreferencesStore(ReaderSettings(fontSizeSp = 22f))

        // Seed existing data that MUST remain intact on failed import
        repo.toggleBookmark(1, 1, 1, "Existing")

        // Corrupt JSON fails cleanly without touching existing data
        assertTrue(repo.importLosslessJson("{broken", prefs).isFailure)
        assertEquals(1, dao.getAllBookmarks().size)

        // formatVersion = 0 fails cleanly without touching existing data
        val badVersion = """{"formatVersion":0,"exportedAtMillis":1,"highlights":[],"notes":[],"bookmarks":[],"history":[]}"""
        assertTrue(repo.importLosslessJson(badVersion, prefs).isFailure)
        assertEquals(1, dao.getAllBookmarks().size)

        // Legacy formatVersion = 1 with unknown `ribbons` key, no `bookProgress`/`settings`, and duplicate bookmarks
        val legacyV1 = """
            {
              "formatVersion": 1,
              "exportedAtMillis": 1000,
              "ribbons": [{"id": 1, "label": "Legacy"}],
              "highlights": [],
              "notes": [],
              "bookmarks": [
                {"id": 5, "verseId": 43003016, "label": "First", "createdAt": 10},
                {"id": 6, "verseId": 43003016, "label": "Duplicate", "createdAt": 20}
              ],
              "history": []
            }
        """.trimIndent()

        val res = repo.importLosslessJson(legacyV1, prefs)
        assertTrue(res.isSuccess)
        assertFalse(res.getOrThrow().contains("reader preferences"))
        assertEquals(1, dao.getAllBookmarks().size)
        assertEquals("First", dao.getAllBookmarks().single().label)
        // Preferences untouched when archive.settings is null
        assertEquals(22f, prefs.currentSettings().fontSizeSp, 0.01f)
    }

    @Test
    fun exportMarkdownFormatsSectionsRangesAndOmitsEmptySections() = runTest {
        val dao = FakeUserDao()
        val store = TestFixtures.createRichFakeStore()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val bibleRepo = BibleRepository(store, dispatcher)
        val userRepo = UserDataRepository(dao, dispatcher)

        // Empty archive has header only, no empty section headings
        val emptyMd = userRepo.exportMarkdown(bibleRepo)
        assertTrue(emptyMd.contains("# BSBApp Study Archive"))
        assertFalse(emptyMd.contains("## Margin Notes"))
        assertFalse(emptyMd.contains("## Highlights"))
        assertFalse(emptyMd.contains("## Bookmarks"))

        // Populate multi-verse note, single-verse highlight, bookmark with/without label, and unknown book ID
        userRepo.saveNote(
            NoteEntity(
                verseId = VerseId.of(1, 1, 1), endVerseId = VerseId.of(1, 1, 3),
                startWordIdx = 0, endWordIdx = 5, prefixQuote = "", exactQuote = "In the beginning", suffixQuote = "",
                body = "Creation triad.", createdAt = 1L, updatedAt = 1L,
            )
        )
        userRepo.saveHighlight(
            HighlightEntity(
                verseId = VerseId.of(99, 2, 4), endVerseId = VerseId.of(99, 2, 4),
                startWordIdx = 0, endWordIdx = 2, prefixQuote = "", exactQuote = "Fallback book", suffixQuote = "",
                colorKey = "ROSE", styleKey = "MARGIN_BAR", createdAt = 1L,
            )
        )
        userRepo.toggleBookmark(43, 3, 16, "Gospel summary")
        userRepo.toggleBookmark(19, 1, 1, "")

        val md = userRepo.exportMarkdown(bibleRepo)
        assertTrue(md.contains("## Margin Notes"))
        assertTrue(md.contains("### Genesis 1:1–3"))
        assertTrue(md.contains("> In the beginning"))
        assertTrue(md.contains("Creation triad."))

        assertTrue(md.contains("## Highlights"))
        assertTrue(md.contains("- **Book 99 2:4** (rose margin_bar): “Fallback book”"))

        assertTrue(md.contains("## Bookmarks"))
        assertTrue(md.contains("- **John 3:16** — Gospel summary"))
        assertTrue(md.contains("- **Psalms 1:1**\n") || md.contains("- **Psalms 1:1**\r\n"))
    }
}
