package com.bsbapp

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bsbapp.data.bible.BibleSqliteStore
import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.data.user.UserDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BsbAppInstrumentedTest {

    @Test
    fun bundledSqliteDriverReadsGzippedBsbAndExecutesFts5Under100Ms() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = BibleSqliteStore.create(context)
        val repo = BibleRepository(store)

        val books = repo.getBooks()
        assertEquals(66, books.size)

        // Omitted traditional verse resolution (Rule 7): Matthew 17:21 -> anchor verse 17:20 + footnote
        val jump = repo.resolveJumpTarget(bookId = 40, chapterNumber = 17, verseNumber = 21)
        assertEquals(40, jump.bookId)
        assertEquals(17, jump.chapterNumber)
        assertEquals(20, jump.verseNumber)
        assertNotNull(jump.autoOpenFootnoteId)

        // FTS5 search with curly punctuation normalization & cross-verse phrase search < 100ms
        val t0 = System.nanoTime()
        val apostropheHits = repo.search("Paul's")
        val dt1 = (System.nanoTime() - t0) / 1_000_000L
        assertTrue("Expected hits for Paul's", apostropheHits.isNotEmpty())
        assertTrue("FTS5 query exceeded 100ms: ${dt1}ms", dt1 < 100L)

        val crossHits = repo.search("\"heavens and the earth. Now the earth\"")
        assertTrue("Expected cross-verse Genesis 1:1-2 hit", crossHits.any { it.bookId == 1 && it.chapterNumber == 1 })

        // Case-sensitive LORD vs mixed-case Lord check (SQL GLOB pushdown prevents BM25 starvation)
        val lordExact = repo.search("LORD", caseSensitive = true, limit = 50)
        assertTrue(lordExact.isNotEmpty())
        assertTrue(lordExact.all { it.text.contains("LORD") })

        val mixedCaseLord = repo.search("Lord", caseSensitive = true, limit = 50)
        assertTrue("Expected mixed-case 'Lord' hits without BM25 starvation", mixedCaseLord.size >= 30)
        assertTrue(mixedCaseLord.all { it.text.contains("Lord") })

        // Pericope heading start_verse accuracy (Luke 15:11 Prodigal Son must not land on verse 1)
        val lukeHeadings = repo.getHeadingsForBook(42)
        val prodigal = lukeHeadings.firstOrNull { it.chapterNumber == 15 && it.text.contains("Prodigal") }
        assertNotNull("Expected Luke 15 Prodigal Son pericope heading", prodigal)
        assertEquals(11, prodigal!!.startVerse)
    }

    @Test
    fun userDatabaseBbcccvvvAndLosslessJsonBackupRoundTrip() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val userDb = UserDatabase.create(context)
        val userRepo = UserDataRepository(userDb.userDao())

        userRepo.ensureDefaultRibbons()
        val jhn3_16 = VerseId.of(43, 3, 16)
        userRepo.saveHighlight(
            HighlightEntity(
                verseId = jhn3_16,
                endVerseId = jhn3_16,
                startWordIdx = 0,
                endWordIdx = 5,
                prefixQuote = "",
                exactQuote = "For God so loved the world",
                suffixQuote = " that He gave",
                colorKey = "OCHRE",
                styleKey = "WASH",
                createdAt = System.currentTimeMillis(),
            )
        )
        userRepo.saveNote(
            NoteEntity(
                verseId = jhn3_16,
                endVerseId = jhn3_16,
                startWordIdx = 0,
                endWordIdx = 5,
                prefixQuote = "",
                exactQuote = "For God so loved the world",
                suffixQuote = "",
                body = "Key gospel summary verse.",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
            )
        )
        userRepo.toggleBookmark(43, 3, 16, "John 3:16")

        val jsonBackup = userRepo.exportLosslessJson()
        assertTrue(jsonBackup.contains("43003016"))
        assertTrue(jsonBackup.contains("Key gospel summary verse."))

        val restoreResult = userRepo.importLosslessJson(jsonBackup)
        assertTrue(restoreResult.isSuccess)
    }
}
