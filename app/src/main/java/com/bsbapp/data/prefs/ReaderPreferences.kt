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
import kotlinx.serialization.Serializable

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

@Serializable
data class LastReadPosition(
    val bookId: Int = 1,
    val bookName: String = "Genesis",
    val chapterNumber: Int = 1,
    val verseNumber: Int = 1,
    val blockId: Int = 0,
    /** Proportional offset (0f..1f) inside [blockId] so mid-paragraph restoration survives rotation & font changes. */
    val blockScrollFraction: Float = 0f,
)

@Serializable
data class ReaderSettingsSnapshot(
    val theme: String = ReadingTheme.WARM_CREAM.name,
    val followSystemTheme: Boolean = false,
    val preferredLightTheme: String = ReadingTheme.WARM_CREAM.name,
    val preferredDarkTheme: String = ReadingTheme.SOFT_CHARCOAL.name,
    val fontChoice: String = FontChoice.LITERATA.name,
    val fontSizeSp: Float = 17.5f,
    val lineHeightMultiplier: Float = 1.58f,
    val marginScale: Float = 1.0f,
    val readingMode: String = ReadingMode.SCROLL.name,
    val redLetterEnabled: Boolean = true,
    val justifyText: Boolean = true,
    val showVerseNumbers: Boolean = false,
    val showSectionHeadings: Boolean = false,
    val eInkMode: Boolean = false,
    val volumeKeyPageTurn: Boolean = false,
    val lastHighlightStyle: String = "WASH",
    val canonOrder: String = CanonOrder.PROTESTANT.name,
    val copyFormat: String = CopyFormat.WITH_CITATION.name,
    val keepScreenAwake: Boolean = true,
    val brightnessOverride: Float = -1f,
    val lastRead: LastReadPosition = LastReadPosition(),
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
    val showVerseNumbers: Boolean = false,
    val showSectionHeadings: Boolean = false,
    val eInkMode: Boolean = false,
    val volumeKeyPageTurn: Boolean = false,
    val lastHighlightStyle: String = "WASH",
    val canonOrder: CanonOrder = CanonOrder.PROTESTANT,
    val copyFormat: CopyFormat = CopyFormat.WITH_CITATION,
    val keepScreenAwake: Boolean = true,
    val brightnessOverride: Float = -1f,
    val lastRead: LastReadPosition = LastReadPosition(),
) {
    fun toSnapshot(): ReaderSettingsSnapshot = ReaderSettingsSnapshot(
        theme = theme.name,
        followSystemTheme = followSystemTheme,
        preferredLightTheme = preferredLightTheme.name,
        preferredDarkTheme = preferredDarkTheme.name,
        fontChoice = fontChoice.name,
        fontSizeSp = fontSizeSp,
        lineHeightMultiplier = lineHeightMultiplier,
        marginScale = marginScale,
        readingMode = readingMode.name,
        redLetterEnabled = redLetterEnabled,
        justifyText = justifyText,
        showVerseNumbers = showVerseNumbers,
        showSectionHeadings = showSectionHeadings,
        eInkMode = eInkMode,
        volumeKeyPageTurn = volumeKeyPageTurn,
        lastHighlightStyle = lastHighlightStyle,
        canonOrder = canonOrder.name,
        copyFormat = copyFormat.name,
        keepScreenAwake = keepScreenAwake,
        brightnessOverride = brightnessOverride,
        lastRead = lastRead,
    )
}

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
        val VOLUME_KEY_PAGE_TURN = booleanPreferencesKey("volume_key_page_turn")
        val LAST_HIGHLIGHT_STYLE = stringPreferencesKey("last_highlight_style")
        val CANON_ORDER = stringPreferencesKey("canon_order")
        val COPY_FORMAT = stringPreferencesKey("copy_format")
        val KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake")
        val BRIGHTNESS_OVERRIDE = floatPreferencesKey("brightness_override")

        val LAST_BOOK_ID = intPreferencesKey("last_book_id")
        val LAST_BOOK_NAME = stringPreferencesKey("last_book_name")
        val LAST_CHAPTER = intPreferencesKey("last_chapter")
        val LAST_VERSE = intPreferencesKey("last_verse")
        val LAST_BLOCK_ID = intPreferencesKey("last_block_id")
        val LAST_SCROLL_FRACTION = floatPreferencesKey("last_scroll_fraction")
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
            volumeKeyPageTurn = prefs[Keys.VOLUME_KEY_PAGE_TURN] ?: false,
            lastHighlightStyle = prefs[Keys.LAST_HIGHLIGHT_STYLE] ?: "WASH",
            canonOrder = enumOrDefault(prefs[Keys.CANON_ORDER], CanonOrder.PROTESTANT),
            copyFormat = enumOrDefault(prefs[Keys.COPY_FORMAT], CopyFormat.WITH_CITATION),
            keepScreenAwake = prefs[Keys.KEEP_SCREEN_AWAKE] ?: true,
            brightnessOverride = prefs[Keys.BRIGHTNESS_OVERRIDE] ?: -1f,
            lastRead = LastReadPosition(
                bookId = prefs[Keys.LAST_BOOK_ID] ?: 1,
                bookName = prefs[Keys.LAST_BOOK_NAME] ?: "Genesis",
                chapterNumber = prefs[Keys.LAST_CHAPTER] ?: 1,
                verseNumber = prefs[Keys.LAST_VERSE] ?: 1,
                blockId = prefs[Keys.LAST_BLOCK_ID] ?: 0,
                blockScrollFraction = (prefs[Keys.LAST_SCROLL_FRACTION] ?: 0f).coerceIn(0f, 0.98f),
            ),
        )
    }

    suspend fun currentSettings(): ReaderSettings = settingsFlow.first()

    suspend fun restoreFromSnapshot(snapshot: ReaderSettingsSnapshot) {
        context.readerDataStore.edit {
            it[Keys.THEME] = enumOrDefault(snapshot.theme, ReadingTheme.WARM_CREAM).name
            it[Keys.FOLLOW_SYSTEM_THEME] = snapshot.followSystemTheme
            it[Keys.LIGHT_THEME] = enumOrDefault(snapshot.preferredLightTheme, ReadingTheme.WARM_CREAM).name
            it[Keys.DARK_THEME] = enumOrDefault(snapshot.preferredDarkTheme, ReadingTheme.SOFT_CHARCOAL).name
            it[Keys.FONT_CHOICE] = enumOrDefault(snapshot.fontChoice, FontChoice.LITERATA).name
            it[Keys.FONT_SIZE_SP] = snapshot.fontSizeSp.coerceIn(14f, 30f)
            it[Keys.LINE_HEIGHT] = snapshot.lineHeightMultiplier.coerceIn(1.4f, 1.8f)
            it[Keys.MARGIN_SCALE] = snapshot.marginScale.coerceIn(0.75f, 1.35f)
            it[Keys.READING_MODE] = enumOrDefault(snapshot.readingMode, ReadingMode.SCROLL).name
            it[Keys.RED_LETTER] = snapshot.redLetterEnabled
            it[Keys.JUSTIFY_TEXT] = snapshot.justifyText
            it[Keys.SHOW_VERSE_NUMBERS] = snapshot.showVerseNumbers
            it[Keys.SHOW_SECTION_HEADINGS] = snapshot.showSectionHeadings
            it[Keys.EINK_MODE] = snapshot.eInkMode
            it[Keys.VOLUME_KEY_PAGE_TURN] = snapshot.volumeKeyPageTurn
            it[Keys.LAST_HIGHLIGHT_STYLE] = snapshot.lastHighlightStyle.ifBlank { "WASH" }
            it[Keys.CANON_ORDER] = enumOrDefault(snapshot.canonOrder, CanonOrder.PROTESTANT).name
            it[Keys.COPY_FORMAT] = enumOrDefault(snapshot.copyFormat, CopyFormat.WITH_CITATION).name
            it[Keys.KEEP_SCREEN_AWAKE] = snapshot.keepScreenAwake
            it[Keys.BRIGHTNESS_OVERRIDE] = snapshot.brightnessOverride
            it[Keys.LAST_BOOK_ID] = snapshot.lastRead.bookId
            it[Keys.LAST_BOOK_NAME] = snapshot.lastRead.bookName
            it[Keys.LAST_CHAPTER] = snapshot.lastRead.chapterNumber
            it[Keys.LAST_VERSE] = snapshot.lastRead.verseNumber
            it[Keys.LAST_BLOCK_ID] = snapshot.lastRead.blockId
            it[Keys.LAST_SCROLL_FRACTION] = snapshot.lastRead.blockScrollFraction.coerceIn(0f, 0.98f)
        }
    }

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

    suspend fun updateVolumeKeyPageTurn(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.VOLUME_KEY_PAGE_TURN] = enabled }
    }

    suspend fun updateLastHighlightStyle(styleKey: String) {
        context.readerDataStore.edit { it[Keys.LAST_HIGHLIGHT_STYLE] = styleKey }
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
            it[Keys.LAST_BOOK_NAME] = position.bookName
            it[Keys.LAST_CHAPTER] = position.chapterNumber
            it[Keys.LAST_VERSE] = position.verseNumber
            it[Keys.LAST_BLOCK_ID] = position.blockId
            it[Keys.LAST_SCROLL_FRACTION] = position.blockScrollFraction.coerceIn(0f, 0.98f)
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw == null) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}
