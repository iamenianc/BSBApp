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

enum class ReadingTheme(val label: String, val shortLabel: String, val isDark: Boolean) {
    WARM_CREAM("Archival Cream", "Cream", false),
    MUTED_STONE("Muted Stone", "Stone", false),
    SAGE_GREEN("Sage Green", "Sage", false),
    SOFT_CHARCOAL("Soft Charcoal", "Charcoal", true),
    DARK_BLUE("Dark Blue", "Navy", true),
    AMOLED_DARK("AMOLED Night", "AMOLED", true),
    HIGH_CONTRAST_LIGHT("High-Contrast Paper", "HC Paper", false),
    HIGH_CONTRAST_DARK("High-Contrast Night", "HC Night", true),
}

enum class FontChoice(val label: String, val subtitle: String, val shortLabel: String) {
    LITERATA("Literata", "Book serif with optical sizing", "Literata"),
    EB_GARAMOND("EB Garamond", "Classical Renaissance serif", "Garamond"),
    SOURCE_SERIF_4("Source Serif 4", "Transitional serif with optical sizing", "Source Serif"),
    SPECTRAL("Spectral", "Refined French editorial serif", "Spectral"),
    ALEGREYA("Alegreya", "Calligraphic literary serif", "Alegreya"),
    ATKINSON_HYPERLEGIBLE("Atkinson Hyperlegible", "High-legibility humanist sans", "Atkinson"),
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

enum class ChapterNumeralStyle(val label: String) {
    MARGIN("Margin Numeral"),
    DROP("Drop Numeral"),
}

enum class PageTapMode(val label: String, val subtitle: String) {
    SWIPE_ONLY("Swipe Only", "Prevent accidental edge-tap page turns"),
    STANDARD("Left / Right", "Left edge previous, right edge next"),
    ONE_HANDED("One-Handed", "Either edge advances; swipe right to go back"),
}

object ReaderBounds {
    const val MIN_FONT_SIZE_SP = 11f
    const val MAX_FONT_SIZE_SP = 38f
    const val FONT_SIZE_STEP_SP = 0.5f

    const val MIN_LINE_HEIGHT = 1.15f
    const val MAX_LINE_HEIGHT = 2.25f
    const val LINE_HEIGHT_STEP = 0.05f

    const val MIN_MARGIN_SCALE = 0.0f
    const val MAX_MARGIN_SCALE = 2.25f
    const val MARGIN_SCALE_STEP = 0.05f

    const val MIN_LANDSCAPE_WIDTH_FRACTION = 0.55f
    const val MAX_LANDSCAPE_WIDTH_FRACTION = 1.00f
    const val LANDSCAPE_WIDTH_STEP = 0.05f
    const val DEFAULT_LANDSCAPE_WIDTH_FRACTION = 0.85f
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
    /** Exact raw character offset inside [blockId] for deterministic pagination reflow anchoring. */
    val charOffset: Int = 0,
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
    val landscapeWidthFraction: Float = ReaderBounds.DEFAULT_LANDSCAPE_WIDTH_FRACTION,
    val readingMode: String = ReadingMode.SCROLL.name,
    val redLetterEnabled: Boolean = true,
    val justifyText: Boolean = true,
    val showVerseNumbers: Boolean = false,
    val showSectionHeadings: Boolean = false,
    val eInkMode: Boolean = false,
    val volumeKeyPageTurn: Boolean = false,
    val pinchToResizeFont: Boolean = true,
    val lastHighlightStyle: String = "WASH",
    val canonOrder: String = CanonOrder.PROTESTANT.name,
    val copyFormat: String = CopyFormat.WITH_CITATION.name,
    val keepScreenAwake: Boolean = true,
    val brightnessOverride: Float = -1f,
    val chapterNumeralStyle: String = ChapterNumeralStyle.MARGIN.name,
    val pageTapMode: String = PageTapMode.STANDARD.name,
    val pickerCompactGrid: Boolean = false,
    val pickerPickVerseMode: Boolean = false,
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
    val landscapeWidthFraction: Float = ReaderBounds.DEFAULT_LANDSCAPE_WIDTH_FRACTION,
    val readingMode: ReadingMode = ReadingMode.SCROLL,
    val redLetterEnabled: Boolean = true,
    val justifyText: Boolean = true,
    val showVerseNumbers: Boolean = false,
    val showSectionHeadings: Boolean = false,
    val eInkMode: Boolean = false,
    val volumeKeyPageTurn: Boolean = false,
    val pinchToResizeFont: Boolean = true,
    val lastHighlightStyle: String = "WASH",
    val canonOrder: CanonOrder = CanonOrder.PROTESTANT,
    val copyFormat: CopyFormat = CopyFormat.WITH_CITATION,
    val keepScreenAwake: Boolean = true,
    val brightnessOverride: Float = -1f,
    val chapterNumeralStyle: ChapterNumeralStyle = ChapterNumeralStyle.MARGIN,
    val pageTapMode: PageTapMode = PageTapMode.STANDARD,
    val pickerCompactGrid: Boolean = false,
    val pickerPickVerseMode: Boolean = false,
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
        landscapeWidthFraction = landscapeWidthFraction,
        readingMode = readingMode.name,
        redLetterEnabled = redLetterEnabled,
        justifyText = justifyText,
        showVerseNumbers = showVerseNumbers,
        showSectionHeadings = showSectionHeadings,
        eInkMode = eInkMode,
        volumeKeyPageTurn = volumeKeyPageTurn,
        pinchToResizeFont = pinchToResizeFont,
        lastHighlightStyle = lastHighlightStyle,
        canonOrder = canonOrder.name,
        copyFormat = copyFormat.name,
        keepScreenAwake = keepScreenAwake,
        brightnessOverride = brightnessOverride,
        chapterNumeralStyle = chapterNumeralStyle.name,
        pageTapMode = pageTapMode.name,
        pickerCompactGrid = pickerCompactGrid,
        pickerPickVerseMode = pickerPickVerseMode,
        lastRead = lastRead,
    )
}

interface ReaderPreferencesStore {
    val settingsFlow: Flow<ReaderSettings>
    suspend fun currentSettings(): ReaderSettings
    suspend fun restoreFromSnapshot(snapshot: ReaderSettingsSnapshot)
    suspend fun updateTheme(theme: ReadingTheme)
    suspend fun setFollowSystemTheme(enabled: Boolean)
    suspend fun setPreferredLightDarkThemes(light: ReadingTheme, dark: ReadingTheme)
    suspend fun updateFontChoice(choice: FontChoice)
    suspend fun updateFontSize(sizeSp: Float)
    suspend fun updateLineHeight(multiplier: Float)
    suspend fun updateMarginScale(scale: Float)
    suspend fun updateLandscapeWidthFraction(fraction: Float)
    suspend fun updateReadingMode(mode: ReadingMode)
    suspend fun updateRedLetter(enabled: Boolean)
    suspend fun updateJustifyText(enabled: Boolean)
    suspend fun updateShowVerseNumbers(enabled: Boolean)
    suspend fun updateShowSectionHeadings(enabled: Boolean)
    suspend fun updateEInkMode(enabled: Boolean)
    suspend fun updateVolumeKeyPageTurn(enabled: Boolean)
    suspend fun updatePinchToResizeFont(enabled: Boolean)
    suspend fun updateLastHighlightStyle(styleKey: String)
    suspend fun updateCanonOrder(order: CanonOrder)
    suspend fun updateCopyFormat(format: CopyFormat)
    suspend fun updateKeepScreenAwake(enabled: Boolean)
    suspend fun updateBrightnessOverride(value: Float)
    suspend fun updateChapterNumeralStyle(style: ChapterNumeralStyle)
    suspend fun updatePageTapMode(mode: PageTapMode)
    suspend fun updatePickerCompactGrid(compact: Boolean)
    suspend fun updatePickerPickVerseMode(enabled: Boolean)
    suspend fun saveLastRead(position: LastReadPosition)
}

class ReaderPreferencesRepository(private val context: Context) : ReaderPreferencesStore {

    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val FOLLOW_SYSTEM_THEME = booleanPreferencesKey("follow_system_theme")
        val LIGHT_THEME = stringPreferencesKey("preferred_light_theme")
        val DARK_THEME = stringPreferencesKey("preferred_dark_theme")
        val FONT_CHOICE = stringPreferencesKey("font_choice")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT = floatPreferencesKey("line_height_multiplier")
        val MARGIN_SCALE = floatPreferencesKey("margin_scale")
        val LANDSCAPE_WIDTH_FRACTION = floatPreferencesKey("landscape_width_fraction")
        val READING_MODE = stringPreferencesKey("reading_mode")
        val RED_LETTER = booleanPreferencesKey("red_letter_enabled")
        val JUSTIFY_TEXT = booleanPreferencesKey("justify_text")
        val SHOW_VERSE_NUMBERS = booleanPreferencesKey("show_verse_numbers")
        val SHOW_SECTION_HEADINGS = booleanPreferencesKey("show_section_headings")
        val EINK_MODE = booleanPreferencesKey("eink_mode")
        val VOLUME_KEY_PAGE_TURN = booleanPreferencesKey("volume_key_page_turn")
        val PINCH_TO_RESIZE_FONT = booleanPreferencesKey("pinch_to_resize_font")
        val LAST_HIGHLIGHT_STYLE = stringPreferencesKey("last_highlight_style")
        val CANON_ORDER = stringPreferencesKey("canon_order")
        val COPY_FORMAT = stringPreferencesKey("copy_format")
        val KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake")
        val BRIGHTNESS_OVERRIDE = floatPreferencesKey("brightness_override")
        val CHAPTER_NUMERAL_STYLE = stringPreferencesKey("chapter_numeral_style")
        val PAGE_TAP_MODE = stringPreferencesKey("page_tap_mode")
        val PICKER_COMPACT_GRID = booleanPreferencesKey("picker_compact_grid")
        val PICKER_PICK_VERSE_MODE = booleanPreferencesKey("picker_pick_verse_mode")

        val LAST_BOOK_ID = intPreferencesKey("last_book_id")
        val LAST_BOOK_NAME = stringPreferencesKey("last_book_name")
        val LAST_CHAPTER = intPreferencesKey("last_chapter")
        val LAST_VERSE = intPreferencesKey("last_verse")
        val LAST_BLOCK_ID = intPreferencesKey("last_block_id")
        val LAST_SCROLL_FRACTION = floatPreferencesKey("last_scroll_fraction")
        val LAST_CHAR_OFFSET = intPreferencesKey("last_char_offset")
    }

    override val settingsFlow: Flow<ReaderSettings> = context.readerDataStore.data.map { prefs ->
        ReaderSettings(
            theme = enumOrDefault(prefs[Keys.THEME], ReadingTheme.WARM_CREAM),
            followSystemTheme = prefs[Keys.FOLLOW_SYSTEM_THEME] ?: false,
            preferredLightTheme = enumOrDefault(prefs[Keys.LIGHT_THEME], ReadingTheme.WARM_CREAM),
            preferredDarkTheme = enumOrDefault(prefs[Keys.DARK_THEME], ReadingTheme.SOFT_CHARCOAL),
            fontChoice = enumOrDefault(prefs[Keys.FONT_CHOICE], FontChoice.LITERATA),
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 17.5f).coerceIn(
                ReaderBounds.MIN_FONT_SIZE_SP,
                ReaderBounds.MAX_FONT_SIZE_SP,
            ),
            lineHeightMultiplier = (prefs[Keys.LINE_HEIGHT] ?: 1.58f).coerceIn(
                ReaderBounds.MIN_LINE_HEIGHT,
                ReaderBounds.MAX_LINE_HEIGHT,
            ),
            marginScale = (prefs[Keys.MARGIN_SCALE] ?: 1.0f).coerceIn(
                ReaderBounds.MIN_MARGIN_SCALE,
                ReaderBounds.MAX_MARGIN_SCALE,
            ),
            landscapeWidthFraction = (prefs[Keys.LANDSCAPE_WIDTH_FRACTION] ?: ReaderBounds.DEFAULT_LANDSCAPE_WIDTH_FRACTION).coerceIn(
                ReaderBounds.MIN_LANDSCAPE_WIDTH_FRACTION,
                ReaderBounds.MAX_LANDSCAPE_WIDTH_FRACTION,
            ),
            readingMode = enumOrDefault(prefs[Keys.READING_MODE], ReadingMode.SCROLL),
            redLetterEnabled = prefs[Keys.RED_LETTER] ?: true,
            justifyText = prefs[Keys.JUSTIFY_TEXT] ?: true,
            showVerseNumbers = prefs[Keys.SHOW_VERSE_NUMBERS] ?: false,
            showSectionHeadings = prefs[Keys.SHOW_SECTION_HEADINGS] ?: false,
            eInkMode = prefs[Keys.EINK_MODE] ?: false,
            volumeKeyPageTurn = prefs[Keys.VOLUME_KEY_PAGE_TURN] ?: false,
            pinchToResizeFont = prefs[Keys.PINCH_TO_RESIZE_FONT] ?: true,
            lastHighlightStyle = prefs[Keys.LAST_HIGHLIGHT_STYLE] ?: "WASH",
            canonOrder = enumOrDefault(prefs[Keys.CANON_ORDER], CanonOrder.PROTESTANT),
            copyFormat = enumOrDefault(prefs[Keys.COPY_FORMAT], CopyFormat.WITH_CITATION),
            keepScreenAwake = prefs[Keys.KEEP_SCREEN_AWAKE] ?: true,
            brightnessOverride = prefs[Keys.BRIGHTNESS_OVERRIDE] ?: -1f,
            chapterNumeralStyle = enumOrDefault(prefs[Keys.CHAPTER_NUMERAL_STYLE], ChapterNumeralStyle.MARGIN),
            pageTapMode = enumOrDefault(prefs[Keys.PAGE_TAP_MODE], PageTapMode.STANDARD),
            pickerCompactGrid = prefs[Keys.PICKER_COMPACT_GRID] ?: false,
            pickerPickVerseMode = prefs[Keys.PICKER_PICK_VERSE_MODE] ?: false,
            lastRead = LastReadPosition(
                bookId = prefs[Keys.LAST_BOOK_ID] ?: 1,
                bookName = prefs[Keys.LAST_BOOK_NAME] ?: "Genesis",
                chapterNumber = prefs[Keys.LAST_CHAPTER] ?: 1,
                verseNumber = prefs[Keys.LAST_VERSE] ?: 1,
                blockId = prefs[Keys.LAST_BLOCK_ID] ?: 0,
                blockScrollFraction = (prefs[Keys.LAST_SCROLL_FRACTION] ?: 0f).coerceIn(0f, 0.98f),
                charOffset = (prefs[Keys.LAST_CHAR_OFFSET] ?: 0).coerceAtLeast(0),
            ),
        )
    }

    override suspend fun currentSettings(): ReaderSettings = settingsFlow.first()

    override suspend fun restoreFromSnapshot(snapshot: ReaderSettingsSnapshot) {
        context.readerDataStore.edit {
            it[Keys.THEME] = enumOrDefault(snapshot.theme, ReadingTheme.WARM_CREAM).name
            it[Keys.FOLLOW_SYSTEM_THEME] = snapshot.followSystemTheme
            it[Keys.LIGHT_THEME] = enumOrDefault(snapshot.preferredLightTheme, ReadingTheme.WARM_CREAM).name
            it[Keys.DARK_THEME] = enumOrDefault(snapshot.preferredDarkTheme, ReadingTheme.SOFT_CHARCOAL).name
            it[Keys.FONT_CHOICE] = enumOrDefault(snapshot.fontChoice, FontChoice.LITERATA).name
            it[Keys.FONT_SIZE_SP] = snapshot.fontSizeSp.coerceIn(
                ReaderBounds.MIN_FONT_SIZE_SP,
                ReaderBounds.MAX_FONT_SIZE_SP,
            )
            it[Keys.LINE_HEIGHT] = snapshot.lineHeightMultiplier.coerceIn(
                ReaderBounds.MIN_LINE_HEIGHT,
                ReaderBounds.MAX_LINE_HEIGHT,
            )
            it[Keys.MARGIN_SCALE] = snapshot.marginScale.coerceIn(
                ReaderBounds.MIN_MARGIN_SCALE,
                ReaderBounds.MAX_MARGIN_SCALE,
            )
            it[Keys.LANDSCAPE_WIDTH_FRACTION] = snapshot.landscapeWidthFraction.coerceIn(
                ReaderBounds.MIN_LANDSCAPE_WIDTH_FRACTION,
                ReaderBounds.MAX_LANDSCAPE_WIDTH_FRACTION,
            )
            it[Keys.READING_MODE] = enumOrDefault(snapshot.readingMode, ReadingMode.SCROLL).name
            it[Keys.RED_LETTER] = snapshot.redLetterEnabled
            it[Keys.JUSTIFY_TEXT] = snapshot.justifyText
            it[Keys.SHOW_VERSE_NUMBERS] = snapshot.showVerseNumbers
            it[Keys.SHOW_SECTION_HEADINGS] = snapshot.showSectionHeadings
            it[Keys.EINK_MODE] = snapshot.eInkMode
            it[Keys.VOLUME_KEY_PAGE_TURN] = snapshot.volumeKeyPageTurn
            it[Keys.PINCH_TO_RESIZE_FONT] = snapshot.pinchToResizeFont
            it[Keys.LAST_HIGHLIGHT_STYLE] = snapshot.lastHighlightStyle.ifBlank { "WASH" }
            it[Keys.CANON_ORDER] = enumOrDefault(snapshot.canonOrder, CanonOrder.PROTESTANT).name
            it[Keys.COPY_FORMAT] = enumOrDefault(snapshot.copyFormat, CopyFormat.WITH_CITATION).name
            it[Keys.KEEP_SCREEN_AWAKE] = snapshot.keepScreenAwake
            it[Keys.BRIGHTNESS_OVERRIDE] = snapshot.brightnessOverride
            it[Keys.CHAPTER_NUMERAL_STYLE] = enumOrDefault(snapshot.chapterNumeralStyle, ChapterNumeralStyle.MARGIN).name
            it[Keys.PAGE_TAP_MODE] = enumOrDefault(snapshot.pageTapMode, PageTapMode.STANDARD).name
            it[Keys.PICKER_COMPACT_GRID] = snapshot.pickerCompactGrid
            it[Keys.PICKER_PICK_VERSE_MODE] = snapshot.pickerPickVerseMode
            it[Keys.LAST_BOOK_ID] = snapshot.lastRead.bookId
            it[Keys.LAST_BOOK_NAME] = snapshot.lastRead.bookName
            it[Keys.LAST_CHAPTER] = snapshot.lastRead.chapterNumber
            it[Keys.LAST_VERSE] = snapshot.lastRead.verseNumber
            it[Keys.LAST_BLOCK_ID] = snapshot.lastRead.blockId
            it[Keys.LAST_SCROLL_FRACTION] = snapshot.lastRead.blockScrollFraction.coerceIn(0f, 0.98f)
            it[Keys.LAST_CHAR_OFFSET] = snapshot.lastRead.charOffset.coerceAtLeast(0)
        }
    }

    override suspend fun updateTheme(theme: ReadingTheme) {
        context.readerDataStore.edit {
            it[Keys.THEME] = theme.name
            it[Keys.FOLLOW_SYSTEM_THEME] = false
        }
    }

    override suspend fun setFollowSystemTheme(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.FOLLOW_SYSTEM_THEME] = enabled }
    }

    override suspend fun setPreferredLightDarkThemes(light: ReadingTheme, dark: ReadingTheme) {
        context.readerDataStore.edit {
            it[Keys.LIGHT_THEME] = light.name
            it[Keys.DARK_THEME] = dark.name
        }
    }

    override suspend fun updateFontChoice(choice: FontChoice) {
        context.readerDataStore.edit { it[Keys.FONT_CHOICE] = choice.name }
    }

    override suspend fun updateFontSize(sizeSp: Float) {
        context.readerDataStore.edit {
            it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(ReaderBounds.MIN_FONT_SIZE_SP, ReaderBounds.MAX_FONT_SIZE_SP)
        }
    }

    override suspend fun updateLineHeight(multiplier: Float) {
        context.readerDataStore.edit {
            it[Keys.LINE_HEIGHT] = multiplier.coerceIn(ReaderBounds.MIN_LINE_HEIGHT, ReaderBounds.MAX_LINE_HEIGHT)
        }
    }

    override suspend fun updateMarginScale(scale: Float) {
        context.readerDataStore.edit {
            it[Keys.MARGIN_SCALE] = scale.coerceIn(ReaderBounds.MIN_MARGIN_SCALE, ReaderBounds.MAX_MARGIN_SCALE)
        }
    }

    override suspend fun updateLandscapeWidthFraction(fraction: Float) {
        context.readerDataStore.edit {
            it[Keys.LANDSCAPE_WIDTH_FRACTION] = fraction.coerceIn(
                ReaderBounds.MIN_LANDSCAPE_WIDTH_FRACTION,
                ReaderBounds.MAX_LANDSCAPE_WIDTH_FRACTION,
            )
        }
    }

    override suspend fun updateReadingMode(mode: ReadingMode) {
        context.readerDataStore.edit { it[Keys.READING_MODE] = mode.name }
    }

    override suspend fun updateRedLetter(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.RED_LETTER] = enabled }
    }

    override suspend fun updateJustifyText(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.JUSTIFY_TEXT] = enabled }
    }

    override suspend fun updateShowVerseNumbers(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_VERSE_NUMBERS] = enabled }
    }

    override suspend fun updateShowSectionHeadings(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_SECTION_HEADINGS] = enabled }
    }

    override suspend fun updateEInkMode(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.EINK_MODE] = enabled }
    }

    override suspend fun updateVolumeKeyPageTurn(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.VOLUME_KEY_PAGE_TURN] = enabled }
    }

    override suspend fun updatePinchToResizeFont(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.PINCH_TO_RESIZE_FONT] = enabled }
    }

    override suspend fun updateLastHighlightStyle(styleKey: String) {
        context.readerDataStore.edit { it[Keys.LAST_HIGHLIGHT_STYLE] = styleKey }
    }

    override suspend fun updateCanonOrder(order: CanonOrder) {
        context.readerDataStore.edit { it[Keys.CANON_ORDER] = order.name }
    }

    override suspend fun updateCopyFormat(format: CopyFormat) {
        context.readerDataStore.edit { it[Keys.COPY_FORMAT] = format.name }
    }

    override suspend fun updateKeepScreenAwake(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.KEEP_SCREEN_AWAKE] = enabled }
    }

    override suspend fun updateBrightnessOverride(value: Float) {
        context.readerDataStore.edit { it[Keys.BRIGHTNESS_OVERRIDE] = value }
    }

    override suspend fun updateChapterNumeralStyle(style: ChapterNumeralStyle) {
        context.readerDataStore.edit { it[Keys.CHAPTER_NUMERAL_STYLE] = style.name }
    }

    override suspend fun updatePageTapMode(mode: PageTapMode) {
        context.readerDataStore.edit { it[Keys.PAGE_TAP_MODE] = mode.name }
    }

    override suspend fun updatePickerCompactGrid(compact: Boolean) {
        context.readerDataStore.edit { it[Keys.PICKER_COMPACT_GRID] = compact }
    }

    override suspend fun updatePickerPickVerseMode(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.PICKER_PICK_VERSE_MODE] = enabled }
    }

    override suspend fun saveLastRead(position: LastReadPosition) {
        context.readerDataStore.edit {
            it[Keys.LAST_BOOK_ID] = position.bookId
            it[Keys.LAST_BOOK_NAME] = position.bookName
            it[Keys.LAST_CHAPTER] = position.chapterNumber
            it[Keys.LAST_VERSE] = position.verseNumber
            it[Keys.LAST_BLOCK_ID] = position.blockId
            it[Keys.LAST_SCROLL_FRACTION] = position.blockScrollFraction.coerceIn(0f, 0.98f)
            it[Keys.LAST_CHAR_OFFSET] = position.charOffset.coerceAtLeast(0)
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw == null) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}
