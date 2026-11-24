package com.bsbapp

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bsbapp.data.bible.VerseId
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.LastReadPosition
import com.bsbapp.data.prefs.ReaderBounds
import com.bsbapp.data.prefs.ReaderPreferencesRepository
import com.bsbapp.data.prefs.ReaderSettingsSnapshot
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.data.user.BookProgressEntity
import com.bsbapp.data.user.UserDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class UserDatabaseMigrationAndPrefsTest {

    @Test
    fun userDatabaseMigratesFromV1ThroughV2ToV3PreservingDataAndDroppingRibbons() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(context.cacheDir, "test_user_migration_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val driver = BundledSQLiteDriver()
        val v1Conn = driver.open(dbFile.absolutePath)
        try {
            v1Conn.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `highlights` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `verse_id` INTEGER NOT NULL,
                    `end_verse_id` INTEGER NOT NULL,
                    `start_word_idx` INTEGER NOT NULL,
                    `end_word_idx` INTEGER NOT NULL,
                    `prefix_quote` TEXT NOT NULL,
                    `exact_quote` TEXT NOT NULL,
                    `suffix_quote` TEXT NOT NULL,
                    `color_key` TEXT NOT NULL,
                    `style_key` TEXT NOT NULL,
                    `created_at` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v1Conn.execSQL("CREATE INDEX IF NOT EXISTS `idx_highlights_verse_id` ON `highlights` (`verse_id`)")
            v1Conn.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `notes` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `verse_id` INTEGER NOT NULL,
                    `end_verse_id` INTEGER NOT NULL,
                    `start_word_idx` INTEGER NOT NULL,
                    `end_word_idx` INTEGER NOT NULL,
                    `prefix_quote` TEXT NOT NULL,
                    `exact_quote` TEXT NOT NULL,
                    `suffix_quote` TEXT NOT NULL,
                    `body` TEXT NOT NULL,
                    `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v1Conn.execSQL("CREATE INDEX IF NOT EXISTS `idx_notes_verse_id` ON `notes` (`verse_id`)")
            v1Conn.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `bookmarks` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `verse_id` INTEGER NOT NULL,
                    `label` TEXT NOT NULL,
                    `created_at` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v1Conn.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `idx_bookmarks_verse_id` ON `bookmarks` (`verse_id`)")
            v1Conn.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `reading_history` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `verse_id` INTEGER NOT NULL,
                    `visited_at` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v1Conn.execSQL("CREATE INDEX IF NOT EXISTS `idx_history_time` ON `reading_history` (`visited_at`)")
            v1Conn.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ribbons` (
                    `slot` INTEGER PRIMARY KEY NOT NULL,
                    `verse_id` INTEGER NOT NULL,
                    `label` TEXT NOT NULL
                )
                """.trimIndent()
            )

            // Seed v1 rows
            v1Conn.execSQL(
                "INSERT INTO `highlights` (`verse_id`, `end_verse_id`, `start_word_idx`, `end_word_idx`, `prefix_quote`, `exact_quote`, `suffix_quote`, `color_key`, `style_key`, `created_at`) " +
                    "VALUES (1001001, 1001001, 0, 2, '', 'In the beginning', ' God', 'OCHRE', 'WASH', 100)"
            )
            v1Conn.execSQL("INSERT INTO `ribbons` (`slot`, `verse_id`, `label`) VALUES (0, 1001001, 'Legacy Ribbon')")
            v1Conn.execSQL("PRAGMA user_version = 1")
        } finally {
            v1Conn.close()
        }

        val migratedDb = Room.databaseBuilder<UserDatabase>(
            context = context,
            name = dbFile.absolutePath,
        )
            .setDriver(BundledSQLiteDriver())
            .addMigrations(UserDatabase.MIGRATION_1_2, UserDatabase.MIGRATION_2_3)
            .build()

        try {
            val dao = migratedDb.userDao()
            // v1 highlight survives migration intact
            val highlights = dao.getAllHighlights()
            assertEquals(1, highlights.size)
            assertEquals("In the beginning", highlights.single().exactQuote)

            // v2 book_progress table exists and works
            dao.upsertBookProgress(BookProgressEntity(bookId = 19, verseId = VerseId.of(19, 23, 1), updatedAt = 500L))
            assertEquals(1, dao.getAllBookProgress().size)
        } finally {
            migratedDb.close()
        }

        // Verify legacy ribbons table was dropped by MIGRATION_2_3
        val verifyConn = driver.open(dbFile.absolutePath)
        try {
            val stmt = verifyConn.prepare("SELECT name FROM sqlite_master WHERE type='table' AND name='ribbons'")
            try {
                assertFalse("Legacy ribbons table should be dropped in v3", stmt.step())
            } finally {
                stmt.close()
            }
        } finally {
            verifyConn.close()
            dbFile.delete()
        }
    }

    @Test
    fun readerPreferencesRepositoryClampsBoundsClearsFollowSystemAndSanitizesBadSnapshots() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ReaderPreferencesRepository(context)

        // Updating theme explicitly disables followSystemTheme
        prefs.setFollowSystemTheme(true)
        assertTrue(prefs.currentSettings().followSystemTheme)
        prefs.updateTheme(ReadingTheme.MUTED_STONE)
        val afterTheme = prefs.currentSettings()
        assertEquals(ReadingTheme.MUTED_STONE, afterTheme.theme)
        assertFalse(afterTheme.followSystemTheme)

        // Out-of-range typography metrics clamp cleanly
        prefs.updateFontSize(999f)
        prefs.updateLineHeight(0.1f)
        prefs.updateMarginScale(99f)
        val clamped = prefs.currentSettings()
        assertEquals(ReaderBounds.MAX_FONT_SIZE_SP, clamped.fontSizeSp, 0.001f)
        assertEquals(ReaderBounds.MIN_LINE_HEIGHT, clamped.lineHeightMultiplier, 0.001f)
        assertEquals(ReaderBounds.MAX_MARGIN_SCALE, clamped.marginScale, 0.001f)

        // Restoring a snapshot with unknown enums, blank highlight style, and out-of-range offsets degrades gracefully
        prefs.restoreFromSnapshot(
            ReaderSettingsSnapshot(
                theme = "UNKNOWN_THEME",
                fontChoice = "UNKNOWN_FONT",
                fontSizeSp = -10f,
                lineHeightMultiplier = 50f,
                marginScale = -5f,
                lastHighlightStyle = "   ",
                canonOrder = "TANAKH",
                lastRead = LastReadPosition(
                    bookId = 19,
                    bookName = "Psalms",
                    chapterNumber = 23,
                    verseNumber = 1,
                    blockId = 42,
                    blockScrollFraction = 2.5f,
                    charOffset = -15,
                ),
            )
        )
        val sanitized = prefs.currentSettings()
        assertEquals(ReadingTheme.WARM_CREAM, sanitized.theme)
        assertEquals(FontChoice.LITERATA, sanitized.fontChoice)
        assertEquals(CanonOrder.TANAKH, sanitized.canonOrder)
        assertEquals(ReaderBounds.MIN_FONT_SIZE_SP, sanitized.fontSizeSp, 0.001f)
        assertEquals(ReaderBounds.MAX_LINE_HEIGHT, sanitized.lineHeightMultiplier, 0.001f)
        assertEquals(ReaderBounds.MIN_MARGIN_SCALE, sanitized.marginScale, 0.001f)
        assertEquals("WASH", sanitized.lastHighlightStyle)
        assertEquals(0.98f, sanitized.lastRead.blockScrollFraction, 0.001f)
        assertEquals(0, sanitized.lastRead.charOffset)
    }
}
