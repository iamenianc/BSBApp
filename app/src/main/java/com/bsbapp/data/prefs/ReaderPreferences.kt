package com.bsbapp.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.readerDataStore: DataStore<Preferences> by preferencesDataStore(name = "reader_prefs")

enum class ReadingTheme(val label: String, val isDark: Boolean) {
    WARM_CREAM("Archival Cream", false),
    MUTED_STONE("Muted Stone", false),
    SOFT_CHARCOAL("Soft Charcoal", true),
    AMOLED_DARK("AMOLED Night", true),
    HIGH_CONTRAST_LIGHT("High-Contrast Paper", false),
    HIGH_CONTRAST_DARK("High-Contrast Night", true),
}

enum class FontChoice(val label: String, val subtitle: String) {
    LITERATA("Literata", "Book serif with optical sizing"),
    EB_GARAMOND("EB Garamond", "Classical Renaissance serif"),
    ATKINSON_HYPERLEGIBLE("Atkinson Hyperlegible", "High-legibility humanist sans"),
}

enum class ReadingMode(val label: String) {
    PAGINATED("Paginated Pages"),
    SCROLL("Continuous Scroll"),
}

enum class CanonOrder(val label: String) {
    PROTESTANT("Protestant 66-Book"),
    TANAKH("Hebrew Tanakh + NT"),
}

enum class CopyFormat(val label: String) {
    WITH_CITATION("With Citation"),
    PLAIN_PROSE("Plain Prose"),
    WITH_VERSE_NUMBERS("Numbered"),
}

data class LastReadPosition(
    val bookId: Int = 1,        // Genesis
    val chapterNumber: Int = 1,
    val verseNumber: Int = 1,
    val blockId: Int = 0,
    val charOffset: Int = 0,
)

data class ReaderSettings(
    val theme: ReadingTheme = ReadingTheme.WARM_CREAM,
    val followSystemTheme: Boolean = false,
    val preferredLightTheme: ReadingTheme = ReadingTheme.WARM_CREAM,
    val preferredDarkTheme: ReadingTheme = ReadingTheme.SOFT_CHARCOAL,
    val fontChoice: FontChoice = FontChoice.LITERATA,
    val fontSizeSp: Float = 17.5f,
    val lineHeightMultiplier: Float = 1.58f,
    val marginScale: Float = 1.0f,
    val readingMode: ReadingMode = ReadingMode.SCROLL,
    val redLetterEnabled: Boolean = true,
    val justifyText: Boolean = true,
    val showVerseNumbers: Boolean = false,      // Rule 6: stripped from default canvas
    val showSectionHeadings: Boolean = false,   // Rule 6: stripped from default canvas
    val eInkMode: Boolean = false,              // Rule 12: instant-cut redraws
    val canonOrder: CanonOrder = CanonOrder.PROTESTANT, // Rule 9
    val copyFormat: CopyFormat = CopyFormat.WITH_CITATION,
    val keepScreenAwake: Boolean = true,        // Rule 18: gentle active reading wake
    val brightnessOverride: Float = -1f,        // Rule 15: inside sheet, -1 = system
    val lastRead: LastReadPosition = LastReadPosition(),
)

class ReaderPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val FOLLOW_SYSTEM_THEME = booleanPreferencesKey("follow_system_theme")
        val LIGHT_THEME = stringPreferencesKey("preferred_light_theme")
        val DARK_THEME = stringPreferencesKey("preferred_dark_theme")
        val FONT_CHOICE = stringPreferencesKey("font_choice")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT = floatPreferencesKey("line_height_multiplier")
        val MARGIN_SCALE = floatPreferencesKey("margin_scale")
        val READING_MODE = stringPreferencesKey("reading_mode")
        val RED_LETTER = booleanPreferencesKey("red_letter_enabled")
        val JUSTIFY_TEXT = booleanPreferencesKey("justify_text")
        val SHOW_VERSE_NUMBERS = booleanPreferencesKey("show_verse_numbers")
        val SHOW_SECTION_HEADINGS = booleanPreferencesKey("show_section_headings")
        val EINK_MODE = booleanPreferencesKey("eink_mode")
        val CANON_ORDER = stringPreferencesKey("canon_order")
        val COPY_FORMAT = stringPreferencesKey("copy_format")
        val KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake")
        val BRIGHTNESS_OVERRIDE = floatPreferencesKey("brightness_override")

        val LAST_BOOK_ID = intPreferencesKey("last_book_id")
        val LAST_CHAPTER = intPreferencesKey("last_chapter")
        val LAST_VERSE = intPreferencesKey("last_verse")
        val LAST_BLOCK_ID = intPreferencesKey("last_block_id")
        val LAST_CHAR_OFFSET = intPreferencesKey("last_char_offset")
    }

    val settingsFlow: Flow<ReaderSettings> = context.readerDataStore.data.map { prefs ->
        ReaderSettings(
            theme = enumOrDefault(prefs[Keys.THEME], ReadingTheme.WARM_CREAM),
            followSystemTheme = prefs[Keys.FOLLOW_SYSTEM_THEME] ?: false,
            preferredLightTheme = enumOrDefault(prefs[Keys.LIGHT_THEME], ReadingTheme.WARM_CREAM),
            preferredDarkTheme = enumOrDefault(prefs[Keys.DARK_THEME], ReadingTheme.SOFT_CHARCOAL),
            fontChoice = enumOrDefault(prefs[Keys.FONT_CHOICE], FontChoice.LITERATA),
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 17.5f).coerceIn(14f, 30f),
            lineHeightMultiplier = (prefs[Keys.LINE_HEIGHT] ?: 1.58f).coerceIn(1.4f, 1.8f),
            marginScale = (prefs[Keys.MARGIN_SCALE] ?: 1.0f).coerceIn(0.75f, 1.35f),
            readingMode = enumOrDefault(prefs[Keys.READING_MODE], ReadingMode.SCROLL),
            redLetterEnabled = prefs[Keys.RED_LETTER] ?: true,
            justifyText = prefs[Keys.JUSTIFY_TEXT] ?: true,
            showVerseNumbers = prefs[Keys.SHOW_VERSE_NUMBERS] ?: false,
            showSectionHeadings = prefs[Keys.SHOW_SECTION_HEADINGS] ?: false,
            eInkMode = prefs[Keys.EINK_MODE] ?: false,
            canonOrder = enumOrDefault(prefs[Keys.CANON_ORDER], CanonOrder.PROTESTANT),
            copyFormat = enumOrDefault(prefs[Keys.COPY_FORMAT], CopyFormat.WITH_CITATION),
            keepScreenAwake = prefs[Keys.KEEP_SCREEN_AWAKE] ?: true,
            brightnessOverride = prefs[Keys.BRIGHTNESS_OVERRIDE] ?: -1f,
            lastRead = LastReadPosition(
                bookId = prefs[Keys.LAST_BOOK_ID] ?: 1,
                chapterNumber = prefs[Keys.LAST_CHAPTER] ?: 1,
                verseNumber = prefs[Keys.LAST_VERSE] ?: 1,
                blockId = prefs[Keys.LAST_BLOCK_ID] ?: 0,
                charOffset = prefs[Keys.LAST_CHAR_OFFSET] ?: 0,
            ),
        )
    }

    suspend fun currentSettings(): ReaderSettings = settingsFlow.first()

    suspend fun updateTheme(theme: ReadingTheme) {
        context.readerDataStore.edit {
            it[Keys.THEME] = theme.name
            it[Keys.FOLLOW_SYSTEM_THEME] = false
        }
    }

    suspend fun setFollowSystemTheme(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.FOLLOW_SYSTEM_THEME] = enabled }
    }

    suspend fun setPreferredLightDarkThemes(light: ReadingTheme, dark: ReadingTheme) {
        context.readerDataStore.edit {
            it[Keys.LIGHT_THEME] = light.name
            it[Keys.DARK_THEME] = dark.name
        }
    }

    suspend fun updateFontChoice(choice: FontChoice) {
        context.readerDataStore.edit { it[Keys.FONT_CHOICE] = choice.name }
    }

    suspend fun updateFontSize(sizeSp: Float) {
        context.readerDataStore.edit { it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(14f, 30f) }
    }

    suspend fun updateLineHeight(multiplier: Float) {
        context.readerDataStore.edit { it[Keys.LINE_HEIGHT] = multiplier.coerceIn(1.4f, 1.8f) }
    }

    suspend fun updateMarginScale(scale: Float) {
        context.readerDataStore.edit { it[Keys.MARGIN_SCALE] = scale.coerceIn(0.75f, 1.35f) }
    }

    suspend fun updateReadingMode(mode: ReadingMode) {
        context.readerDataStore.edit { it[Keys.READING_MODE] = mode.name }
    }

    suspend fun updateRedLetter(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.RED_LETTER] = enabled }
    }

    suspend fun updateJustifyText(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.JUSTIFY_TEXT] = enabled }
    }

    suspend fun updateShowVerseNumbers(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_VERSE_NUMBERS] = enabled }
    }

    suspend fun updateShowSectionHeadings(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_SECTION_HEADINGS] = enabled }
    }

    suspend fun updateEInkMode(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.EINK_MODE] = enabled }
    }

    suspend fun updateCanonOrder(order: CanonOrder) {
        context.readerDataStore.edit { it[Keys.CANON_ORDER] = order.name }
    }

    suspend fun updateCopyFormat(format: CopyFormat) {
        context.readerDataStore.edit { it[Keys.COPY_FORMAT] = format.name }
    }

    suspend fun updateKeepScreenAwake(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.KEEP_SCREEN_AWAKE] = enabled }
    }

    suspend fun updateBrightnessOverride(value: Float) {
        context.readerDataStore.edit { it[Keys.BRIGHTNESS_OVERRIDE] = value }
    }

    suspend fun saveLastRead(position: LastReadPosition) {
        context.readerDataStore.edit {
            it[Keys.LAST_BOOK_ID] = position.bookId
            it[Keys.LAST_CHAPTER] = position.chapterNumber
            it[Keys.LAST_VERSE] = position.verseNumber
            it[Keys.LAST_BLOCK_ID] = position.blockId
            it[Keys.LAST_CHAR_OFFSET] = position.charOffset
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw == null) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}
