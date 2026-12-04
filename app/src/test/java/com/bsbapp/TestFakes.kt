package com.bsbapp

import com.bsbapp.data.bible.BibleStore
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.BookRawBundle
import com.bsbapp.data.bible.ChapterEntity
import com.bsbapp.data.bible.CrossRefEntity
import com.bsbapp.data.bible.FootnoteEntity
import com.bsbapp.data.bible.InlineSpanEntity
import com.bsbapp.data.bible.OmittedVerseEntity
import com.bsbapp.data.bible.SearchHitRow
import com.bsbapp.data.bible.VerseEntity
import com.bsbapp.data.bible.VerseSegmentEntity
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.LastReadPosition
import com.bsbapp.data.prefs.PageTapMode
import com.bsbapp.data.prefs.ReaderBounds
import com.bsbapp.data.prefs.ReaderPreferencesStore
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.prefs.ReaderSettingsSnapshot
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.data.user.BookProgressEntity
import com.bsbapp.data.user.BookmarkEntity
import com.bsbapp.data.user.HighlightEntity
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.data.user.ReadingHistoryEntity
import com.bsbapp.data.user.UserDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

data class RecordedSearchQuery(
    val ftsExpr: String,
    val testament: String?,
    val genre: String?,
    val bookId: Int?,
    val globs: List<String>,
    val limit: Int,
)

class FakeBibleStore(
    var metaMap: Map<String, String> = mapOf("db_version" to "2", "book_count" to "66"),
    var books: List<BookEntity> = emptyList(),
    val bundlesByBookId: MutableMap<Int, BookRawBundle> = LinkedHashMap(),
    val omittedByCoord: MutableMap<Triple<Int, Int, Int>, OmittedVerseEntity> = LinkedHashMap(),
    val versesByCrossRefId: MutableMap<Int, List<VerseEntity>> = LinkedHashMap(),
    var verseSearchHandler: (RecordedSearchQuery) -> List<SearchHitRow> = { emptyList() },
    var windowSearchHandler: (RecordedSearchQuery) -> List<SearchHitRow> = { emptyList() },
) : BibleStore {

    var getBooksCallCount = 0
    val loadedBundleBookIds = mutableListOf<Int>()
    val verseSearchCalls = mutableListOf<RecordedSearchQuery>()
    val windowSearchCalls = mutableListOf<RecordedSearchQuery>()

    override fun getMeta(): Map<String, String> = metaMap

    override fun getBooksProtestant(): List<BookEntity> {
        getBooksCallCount++
        return books.sortedBy { it.protestantOrder }
    }

    override fun getHeadingsForBook(bookId: Int): List<BlockEntity> =
        bundlesByBookId[bookId]?.blocks?.filter { it.isHeading == 1 }.orEmpty()

    override fun loadBookBundle(bookId: Int): BookRawBundle {
        loadedBundleBookIds.add(bookId)
        return bundlesByBookId[bookId]
            ?: bundlesByBookId[1]
            ?: bundlesByBookId.values.firstOrNull()
            ?: error("No bundle registered in FakeBibleStore for bookId=$bookId")
    }

    override fun getOmittedVerse(bookId: Int, chapterNumber: Int, verseNumber: Int): OmittedVerseEntity? =
        omittedByCoord[Triple(bookId, chapterNumber, verseNumber)]

    override fun getVersesInRange(
        bookId: Int,
        startChapter: Int,
        startVerse: Int,
        endChapter: Int,
        endVerse: Int,
        limit: Int,
    ): List<VerseEntity> = emptyList()

    override fun getVersesForCrossRefsBatch(
        crossRefs: List<CrossRefEntity>,
        maxVersesPerRef: Int,
    ): Map<Int, List<VerseEntity>> = crossRefs.associate { xref ->
        xref.id to versesByCrossRefId[xref.id].orEmpty().take(maxVersesPerRef)
    }

    override fun searchFtsVerses(
        ftsExpr: String,
        testament: String?,
        genre: String?,
        bookId: Int?,
        caseSensitiveGlobPatterns: List<String>,
        limit: Int,
    ): List<SearchHitRow> {
        val q = RecordedSearchQuery(ftsExpr, testament, genre, bookId, caseSensitiveGlobPatterns, limit)
        verseSearchCalls.add(q)
        return verseSearchHandler(q)
    }

    override fun searchFtsWindows(
        ftsExpr: String,
        testament: String?,
        genre: String?,
        bookId: Int?,
        caseSensitiveGlobPatterns: List<String>,
        limit: Int,
    ): List<SearchHitRow> {
        val q = RecordedSearchQuery(ftsExpr, testament, genre, bookId, caseSensitiveGlobPatterns, limit)
        windowSearchCalls.add(q)
        return windowSearchHandler(q)
    }
}

class FakeUserDao : UserDao {
    private var nextHighlightId = 1L
    private var nextNoteId = 1L
    private var nextBookmarkId = 1L
    private var nextHistoryId = 1L

    private val highlightsFlow = MutableStateFlow<List<HighlightEntity>>(emptyList())
    private val notesFlow = MutableStateFlow<List<NoteEntity>>(emptyList())
    private val bookmarksFlow = MutableStateFlow<List<BookmarkEntity>>(emptyList())
    private val historyFlow = MutableStateFlow<List<ReadingHistoryEntity>>(emptyList())
    private val progressFlow = MutableStateFlow<List<BookProgressEntity>>(emptyList())

    override fun observeHighlightsInRange(startVerseId: Int, endVerseId: Int): Flow<List<HighlightEntity>> =
        highlightsFlow.map { list ->
            list.filter { it.verseId in startVerseId..endVerseId }
                .sortedWith(compareBy({ it.verseId }, { it.startWordIdx }))
        }

    override fun observeAllHighlights(): Flow<List<HighlightEntity>> =
        highlightsFlow.map { it.sortedByDescending { h -> h.createdAt } }

    override suspend fun getAllHighlights(): List<HighlightEntity> =
        highlightsFlow.value.sortedByDescending { it.createdAt }

    override suspend fun insertHighlight(highlight: HighlightEntity): Long {
        val assignedId = if (highlight.id == 0L) nextHighlightId++ else {
            if (highlight.id >= nextHighlightId) nextHighlightId = highlight.id + 1
            highlight.id
        }
        val entity = highlight.copy(id = assignedId)
        highlightsFlow.update { list -> list.filterNot { it.id == assignedId } + entity }
        return assignedId
    }

    override suspend fun insertHighlights(items: List<HighlightEntity>) {
        items.forEach { insertHighlight(it) }
    }

    override suspend fun updateHighlight(highlight: HighlightEntity) {
        highlightsFlow.update { list -> list.map { if (it.id == highlight.id) highlight else it } }
    }

    override suspend fun deleteHighlight(id: Long) {
        highlightsFlow.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun clearHighlights() {
        highlightsFlow.value = emptyList()
    }

    override fun observeNotesInRange(startVerseId: Int, endVerseId: Int): Flow<List<NoteEntity>> =
        notesFlow.map { list ->
            list.filter { it.verseId in startVerseId..endVerseId }
                .sortedWith(compareBy({ it.verseId }, { it.startWordIdx }))
        }

    override fun observeAllNotes(): Flow<List<NoteEntity>> =
        notesFlow.map { it.sortedByDescending { n -> n.updatedAt } }

    override suspend fun getAllNotes(): List<NoteEntity> =
        notesFlow.value.sortedByDescending { it.updatedAt }

    override suspend fun insertNote(note: NoteEntity): Long {
        val assignedId = if (note.id == 0L) nextNoteId++ else {
            if (note.id >= nextNoteId) nextNoteId = note.id + 1
            note.id
        }
        val entity = note.copy(id = assignedId)
        notesFlow.update { list -> list.filterNot { it.id == assignedId } + entity }
        return assignedId
    }

    override suspend fun insertNotes(items: List<NoteEntity>) {
        items.forEach { insertNote(it) }
    }

    override suspend fun updateNote(note: NoteEntity) {
        notesFlow.update { list -> list.map { if (it.id == note.id) note else it } }
    }

    override suspend fun deleteNote(id: Long) {
        notesFlow.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun clearNotes() {
        notesFlow.value = emptyList()
    }

    override fun observeAllBookmarks(): Flow<List<BookmarkEntity>> =
        bookmarksFlow.map { it.sortedByDescending { b -> b.createdAt } }

    override suspend fun getAllBookmarks(): List<BookmarkEntity> =
        bookmarksFlow.value.sortedByDescending { it.createdAt }

    override suspend fun findBookmark(verseId: Int): BookmarkEntity? =
        bookmarksFlow.value.firstOrNull { it.verseId == verseId }

    override suspend fun insertBookmark(bookmark: BookmarkEntity): Long {
        val assignedId = if (bookmark.id == 0L) nextBookmarkId++ else {
            if (bookmark.id >= nextBookmarkId) nextBookmarkId = bookmark.id + 1
            bookmark.id
        }
        val entity = bookmark.copy(id = assignedId)
        bookmarksFlow.update { list ->
            list.filterNot { it.id == assignedId || it.verseId == entity.verseId } + entity
        }
        return assignedId
    }

    override suspend fun insertBookmarks(items: List<BookmarkEntity>) {
        items.forEach { insertBookmark(it) }
    }

    override suspend fun deleteBookmark(id: Long) {
        bookmarksFlow.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun clearBookmarks() {
        bookmarksFlow.value = emptyList()
    }

    override fun observeHistory(): Flow<List<ReadingHistoryEntity>> =
        historyFlow.map { it.sortedByDescending { h -> h.visitedAt }.take(80) }

    override suspend fun getAllHistory(): List<ReadingHistoryEntity> =
        historyFlow.value.sortedByDescending { it.visitedAt }.take(200)

    override suspend fun insertHistory(entry: ReadingHistoryEntity): Long {
        val assignedId = if (entry.id == 0L) nextHistoryId++ else {
            if (entry.id >= nextHistoryId) nextHistoryId = entry.id + 1
            entry.id
        }
        val entity = entry.copy(id = assignedId)
        historyFlow.update { list -> list.filterNot { it.id == assignedId } + entity }
        return assignedId
    }

    override suspend fun insertHistoryEntries(items: List<ReadingHistoryEntity>) {
        items.forEach { insertHistory(it) }
    }

    override suspend fun trimHistory() {
        historyFlow.update { list -> list.sortedByDescending { it.visitedAt }.take(120) }
    }

    override suspend fun clearHistory() {
        historyFlow.value = emptyList()
    }

    override fun observeBookProgress(): Flow<List<BookProgressEntity>> = progressFlow.asStateFlow()

    override suspend fun getAllBookProgress(): List<BookProgressEntity> = progressFlow.value

    override suspend fun upsertBookProgress(progress: BookProgressEntity) {
        progressFlow.update { list -> list.filterNot { it.bookId == progress.bookId } + progress }
    }

    override suspend fun upsertBookProgressList(items: List<BookProgressEntity>) {
        items.forEach { upsertBookProgress(it) }
    }

    override suspend fun clearBookProgress() {
        progressFlow.value = emptyList()
    }
}

class FakeReaderPreferencesStore(
    initial: ReaderSettings = ReaderSettings(),
) : ReaderPreferencesStore {
    private val state = MutableStateFlow(initial)
    override val settingsFlow: Flow<ReaderSettings> = state.asStateFlow()

    override suspend fun currentSettings(): ReaderSettings = state.value

    override suspend fun restoreFromSnapshot(snapshot: ReaderSettingsSnapshot) {
        state.value = ReaderSettings(
            theme = enumOrDefault(snapshot.theme, ReadingTheme.WARM_CREAM),
            followSystemTheme = snapshot.followSystemTheme,
            preferredLightTheme = enumOrDefault(snapshot.preferredLightTheme, ReadingTheme.WARM_CREAM),
            preferredDarkTheme = enumOrDefault(snapshot.preferredDarkTheme, ReadingTheme.SOFT_CHARCOAL),
            fontChoice = enumOrDefault(snapshot.fontChoice, FontChoice.LITERATA),
            fontSizeSp = snapshot.fontSizeSp.coerceIn(ReaderBounds.MIN_FONT_SIZE_SP, ReaderBounds.MAX_FONT_SIZE_SP),
            lineHeightMultiplier = snapshot.lineHeightMultiplier.coerceIn(ReaderBounds.MIN_LINE_HEIGHT, ReaderBounds.MAX_LINE_HEIGHT),
            marginScale = snapshot.marginScale.coerceIn(ReaderBounds.MIN_MARGIN_SCALE, ReaderBounds.MAX_MARGIN_SCALE),
            landscapeWidthFraction = snapshot.landscapeWidthFraction.coerceIn(
                ReaderBounds.MIN_LANDSCAPE_WIDTH_FRACTION,
                ReaderBounds.MAX_LANDSCAPE_WIDTH_FRACTION,
            ),
            readingMode = enumOrDefault(snapshot.readingMode, ReadingMode.SCROLL),
            redLetterEnabled = snapshot.redLetterEnabled,
            justifyText = snapshot.justifyText,
            showVerseNumbers = snapshot.showVerseNumbers,
            showSectionHeadings = snapshot.showSectionHeadings,
            eInkMode = snapshot.eInkMode,
            volumeKeyPageTurn = snapshot.volumeKeyPageTurn,
            pinchToResizeFont = snapshot.pinchToResizeFont,
            lastHighlightStyle = snapshot.lastHighlightStyle.ifBlank { "WASH" },
            canonOrder = enumOrDefault(snapshot.canonOrder, CanonOrder.PROTESTANT),
            copyFormat = enumOrDefault(snapshot.copyFormat, CopyFormat.WITH_CITATION),
            keepScreenAwake = snapshot.keepScreenAwake,
            brightnessOverride = snapshot.brightnessOverride,
            chapterNumeralStyle = enumOrDefault(snapshot.chapterNumeralStyle, ChapterNumeralStyle.MARGIN),
            pageTapMode = enumOrDefault(snapshot.pageTapMode, PageTapMode.STANDARD),
            pickerCompactGrid = snapshot.pickerCompactGrid,
            pickerPickVerseMode = snapshot.pickerPickVerseMode,
            lastRead = snapshot.lastRead.copy(
                blockScrollFraction = snapshot.lastRead.blockScrollFraction.coerceIn(0f, 0.98f),
                charOffset = snapshot.lastRead.charOffset.coerceAtLeast(0),
            ),
        )
    }

    override suspend fun updateTheme(theme: ReadingTheme) {
        state.update { it.copy(theme = theme, followSystemTheme = false) }
    }

    override suspend fun setFollowSystemTheme(enabled: Boolean) {
        state.update { it.copy(followSystemTheme = enabled) }
    }

    override suspend fun setPreferredLightDarkThemes(light: ReadingTheme, dark: ReadingTheme) {
        state.update { it.copy(preferredLightTheme = light, preferredDarkTheme = dark) }
    }

    override suspend fun updateFontChoice(choice: FontChoice) {
        state.update { it.copy(fontChoice = choice) }
    }

    override suspend fun updateFontSize(sizeSp: Float) {
        state.update { it.copy(fontSizeSp = sizeSp.coerceIn(ReaderBounds.MIN_FONT_SIZE_SP, ReaderBounds.MAX_FONT_SIZE_SP)) }
    }

    override suspend fun updateLineHeight(multiplier: Float) {
        state.update { it.copy(lineHeightMultiplier = multiplier.coerceIn(ReaderBounds.MIN_LINE_HEIGHT, ReaderBounds.MAX_LINE_HEIGHT)) }
    }

    override suspend fun updateMarginScale(scale: Float) {
        state.update { it.copy(marginScale = scale.coerceIn(ReaderBounds.MIN_MARGIN_SCALE, ReaderBounds.MAX_MARGIN_SCALE)) }
    }

    override suspend fun updateLandscapeWidthFraction(fraction: Float) {
        state.update {
            it.copy(
                landscapeWidthFraction = fraction.coerceIn(
                    ReaderBounds.MIN_LANDSCAPE_WIDTH_FRACTION,
                    ReaderBounds.MAX_LANDSCAPE_WIDTH_FRACTION,
                )
            )
        }
    }

    override suspend fun updateReadingMode(mode: ReadingMode) {
        state.update { it.copy(readingMode = mode) }
    }

    override suspend fun updateRedLetter(enabled: Boolean) {
        state.update { it.copy(redLetterEnabled = enabled) }
    }

    override suspend fun updateJustifyText(enabled: Boolean) {
        state.update { it.copy(justifyText = enabled) }
    }

    override suspend fun updateShowVerseNumbers(enabled: Boolean) {
        state.update { it.copy(showVerseNumbers = enabled) }
    }

    override suspend fun updateShowSectionHeadings(enabled: Boolean) {
        state.update { it.copy(showSectionHeadings = enabled) }
    }

    override suspend fun updateEInkMode(enabled: Boolean) {
        state.update { it.copy(eInkMode = enabled) }
    }

    override suspend fun updateVolumeKeyPageTurn(enabled: Boolean) {
        state.update { it.copy(volumeKeyPageTurn = enabled) }
    }

    override suspend fun updatePinchToResizeFont(enabled: Boolean) {
        state.update { it.copy(pinchToResizeFont = enabled) }
    }

    override suspend fun updateLastHighlightStyle(styleKey: String) {
        state.update { it.copy(lastHighlightStyle = styleKey) }
    }

    override suspend fun updateCanonOrder(order: CanonOrder) {
        state.update { it.copy(canonOrder = order) }
    }

    override suspend fun updateCopyFormat(format: CopyFormat) {
        state.update { it.copy(copyFormat = format) }
    }

    override suspend fun updateKeepScreenAwake(enabled: Boolean) {
        state.update { it.copy(keepScreenAwake = enabled) }
    }

    override suspend fun updateBrightnessOverride(value: Float) {
        state.update { it.copy(brightnessOverride = value) }
    }

    override suspend fun updateChapterNumeralStyle(style: ChapterNumeralStyle) {
        state.update { it.copy(chapterNumeralStyle = style) }
    }

    override suspend fun updatePageTapMode(mode: PageTapMode) {
        state.update { it.copy(pageTapMode = mode) }
    }

    override suspend fun updatePickerCompactGrid(compact: Boolean) {
        state.update { it.copy(pickerCompactGrid = compact) }
    }

    override suspend fun updatePickerPickVerseMode(enabled: Boolean) {
        state.update { it.copy(pickerPickVerseMode = enabled) }
    }

    override suspend fun saveLastRead(position: LastReadPosition) {
        state.update {
            it.copy(
                lastRead = position.copy(
                    blockScrollFraction = position.blockScrollFraction.coerceIn(0f, 0.98f),
                    charOffset = position.charOffset.coerceAtLeast(0),
                )
            )
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T =
        if (raw == null) default else runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
}

object TestFixtures {

    fun book(
        id: Int,
        code: String,
        name: String,
        shortName: String,
        testament: String = if (id < 40) "OT" else "NT",
        genre: String = if (id < 40) "Pentateuch" else "Gospels",
        protestantOrder: Int = id,
        tanakhOrder: Int = id,
        tanakhSection: String = if (id < 40) "Torah" else "New Testament",
        chapterCount: Int = 3,
        verseCount: Int = chapterCount * 10,
        mt1: String = "",
        mt2: String = name,
    ) = BookEntity(
        id = id,
        code = code,
        name = name,
        shortName = shortName,
        toc1 = name,
        toc2 = name,
        toc3 = shortName,
        mt1 = mt1,
        mt2 = mt2,
        testament = testament,
        genre = genre,
        protestantOrder = protestantOrder,
        tanakhOrder = tanakhOrder,
        tanakhSection = tanakhSection,
        chapterCount = chapterCount,
        verseCount = verseCount,
    )

    fun block(
        id: Int,
        bookId: Int,
        chapter: Int,
        blockIndex: Int = id,
        style: String = "p",
        text: String,
        startVerse: Int? = 1,
        endVerse: Int? = startVerse,
        continuesFromPrevChapter: Int = 0,
        isHeading: Int = if (style in setOf("s1", "s2", "s3")) 1 else 0,
        isParallelRef: Int = if (style == "r") 1 else 0,
        hasFootnotes: Int = 0,
        hasCrossRefs: Int = 0,
    ) = BlockEntity(
        id = id,
        bookId = bookId,
        chapterNumber = chapter,
        blockIndex = blockIndex,
        style = style,
        text = text,
        startVerse = startVerse,
        endVerse = endVerse,
        continuesFromPrevChapter = continuesFromPrevChapter,
        isHeading = isHeading,
        isParallelRef = isParallelRef,
        hasFootnotes = hasFootnotes,
        hasCrossRefs = hasCrossRefs,
    )

    /**
     * Creates a rich multi-book FakeBibleStore covering:
     * - Genesis (id=1, multi-verse prose block + heading + 2 chapters)
     * - 2 Chronicles (id=14, Tanakh last OT book = 39)
     * - Psalms (id=19, poetic multi-block verse q1/q2, Book I division, footnotes & cross-refs)
     * - Isaiah (id=23, Nevi'im)
     * - Matthew (id=40, omitted verse 17:21 mapped to 17:20 + footnote)
     * - John (id=43, Gospel)
     * - Romans (id=45, Epistle)
     * - 1 Corinthians (id=46, Epistle)
     * - Jude (id=65, single chapter)
     * - Revelation (id=66, last book)
     */
    fun createRichFakeStore(): FakeBibleStore {
        val gen = book(1, "GEN", "Genesis", "Gen", "OT", "Pentateuch", 1, 1, "Torah", chapterCount = 2)
        val chr2 = book(14, "2CH", "2 Chronicles", "2 Chr", "OT", "History", 14, 39, "Ketuvim", chapterCount = 2)
        val psa = book(19, "PSA", "Psalms", "Ps", "OT", "Poetry & Wisdom", 19, 27, "Ketuvim", chapterCount = 2)
        val isa = book(23, "ISA", "Isaiah", "Isa", "OT", "Major Prophets", 23, 12, "Nevi'im", chapterCount = 2)
        val mat = book(40, "MAT", "Matthew", "Matt", "NT", "Gospels", 40, 40, "New Testament", chapterCount = 17)
        val jhn = book(43, "JHN", "John", "John", "NT", "Gospels", 43, 43, "New Testament", chapterCount = 3)
        val rom = book(45, "ROM", "Romans", "Rom", "NT", "Epistles", 45, 45, "New Testament", chapterCount = 8)
        val cor1 = book(46, "1CO", "1 Corinthians", "1 Cor", "NT", "Epistles", 46, 46, "New Testament", chapterCount = 13)
        val jud = book(65, "JUD", "Jude", "Jude", "NT", "Epistles", 65, 65, "New Testament", chapterCount = 1)
        val rev = book(66, "REV", "Revelation", "Rev", "NT", "Revelation", 66, 66, "New Testament", chapterCount = 2)

        val allBooks = listOf(gen, chr2, psa, isa, mat, jhn, rom, cor1, jud, rev)

        // Genesis bundle: Ch 1 has s1 heading + long multi-verse prose block (v1..v3); Ch 2 has v1..v2
        val genV1 = "In the beginning God created the heavens and the earth. "
        val genV2 = "Now the earth was formless and void, and darkness was over the surface of the deep, and the Spirit of God was hovering over the surface of the waters. "
        val genV3 = "And God said, “Let there be light,” and there was light."
        val genCh1Text = genV1 + genV2 + genV3
        val genCh1Heading = block(100, 1, 1, 0, "s1", "The Creation", startVerse = 1, endVerse = 1)
        val genCh1Para = block(101, 1, 1, 1, "p", genCh1Text, startVerse = 1, endVerse = 3, hasFootnotes = 1, hasCrossRefs = 1)
        val genCh2Para = block(102, 1, 2, 2, "p", "Thus the heavens and the earth were completed in all their vast array.", startVerse = 1, endVerse = 1)
        val genSegs = listOf(
            VerseSegmentEntity(1, 1, 1, 1, 101, 0, 0, genV1.length),
            VerseSegmentEntity(2, 1, 1, 2, 101, 0, genV1.length, genV1.length + genV2.length),
            VerseSegmentEntity(3, 1, 1, 3, 101, 0, genV1.length + genV2.length, genCh1Text.length),
            VerseSegmentEntity(4, 1, 2, 1, 102, 0, 0, genCh2Para.text.length),
        )
        val genFn1 = FootnoteEntity(10, 1, 1, 1, 101, 20, "+", "1:1", "Or In the beginning when God created", """[{"t":"ft","s":"Or In the beginning when God created"}]""", null)
        val genFn3 = FootnoteEntity(11, 1, 1, 3, 101, genV1.length + genV2.length + 10, "+", "1:3", "Cited in 2 Corinthians 4:6", """[{"t":"ft","s":"Cited in "},{"t":"ref","s":"2 Corinthians 4:6","refId":500}]""", null)
        val genXref = CrossRefEntity(500, 1, 1, 3, 101, "footnote", 11, "John 1:1", "JHN 1:1", 43, 1, 1, 1, 1)
        val genBundle = BookRawBundle(
            book = gen,
            chapters = listOf(
                ChapterEntity(1, 1, 1, 3, 0, 100),
                ChapterEntity(2, 1, 2, 1, 0, 102),
            ),
            blocks = listOf(genCh1Heading, genCh1Para, genCh2Para),
            segments = genSegs,
            spans = emptyList(),
            footnotes = listOf(genFn1, genFn3),
            crossRefs = listOf(genXref),
        )

        // Psalms bundle: Ch 1 has ms Book I, d superscription, poetic q1/q2 split across two blocks for verse 1, and verse 2
        val psaMs = block(200, 19, 1, 0, "ms", "BOOK I", startVerse = null, endVerse = null)
        val psaS1 = block(201, 19, 1, 1, "s1", "The Two Ways", startVerse = 1, endVerse = 1)
        val psaQ1 = block(202, 19, 1, 2, "q1", "The LORD is my shepherd;", startVerse = 1, endVerse = 1, hasFootnotes = 1)
        val psaQ2 = block(203, 19, 1, 3, "q2", "I shall not want.", startVerse = 1, endVerse = 1, hasFootnotes = 1)
        val psaV2 = block(204, 19, 1, 4, "q1", "He makes me lie down in green pastures;", startVerse = 2, endVerse = 2)
        val psaCh2 = block(205, 19, 2, 5, "q1", "Why do the nations rage?", startVerse = 1, endVerse = 1)
        val psaSegs = listOf(
            VerseSegmentEntity(10, 19, 1, 1, 202, 0, 0, psaQ1.text.length),
            VerseSegmentEntity(11, 19, 1, 1, 203, 1, 0, psaQ2.text.length),
            VerseSegmentEntity(12, 19, 1, 2, 204, 0, 0, psaV2.text.length),
            VerseSegmentEntity(13, 19, 2, 1, 205, 0, 0, psaCh2.text.length),
        )
        val psaFn1 = FootnoteEntity(20, 19, 1, 1, 202, 4, "+", "1:1", "Hebrew YHWH", """[{"t":"ft","s":"Hebrew YHWH"}]""", null)
        val psaFn2 = FootnoteEntity(21, 19, 1, 1, 203, 10, "+", "1:1", "Or I lack nothing", """[{"t":"ft","s":"Or I lack nothing"}]""", null)
        val psaBundle = BookRawBundle(
            book = psa,
            chapters = listOf(
                ChapterEntity(10, 19, 1, 2, 0, 200),
                ChapterEntity(11, 19, 2, 1, 0, 205),
            ),
            blocks = listOf(psaMs, psaS1, psaQ1, psaQ2, psaV2, psaCh2),
            segments = psaSegs,
            spans = listOf(InlineSpanEntity(1, 202, 1, 4, 8, "nd")),
            footnotes = listOf(psaFn1, psaFn2),
            crossRefs = emptyList(),
        )

        // Matthew bundle with omitted verse 17:21 anchored on 17:20
        val matB = block(400, 40, 17, 0, "p", "He replied, “Because you have so little faith.”", startVerse = 20, endVerse = 20, hasFootnotes = 1)
        val matOmittedFn = FootnoteEntity(
            id = 401,
            bookId = 40,
            chapterNumber = 17,
            verseNumber = 20,
            blockId = 400,
            anchorChar = matB.text.length,
            caller = "+",
            refLabel = "17:20",
            bodyPlain = "21 But this kind does not go out except by prayer and fasting.",
            bodySpansJson = """[{"t":"fv","s":"21 "},{"t":"ft","s":"But this kind does not go out except by prayer and fasting."}]""",
            omittedVerseNumber = 21,
        )
        val matBundle = BookRawBundle(
            book = mat,
            chapters = listOf(ChapterEntity(40, 40, 17, 27, 0, 400)),
            blocks = listOf(matB),
            segments = listOf(VerseSegmentEntity(40, 40, 17, 20, 400, 0, 0, matB.text.length)),
            spans = listOf(InlineSpanEntity(2, 400, 20, 12, matB.text.length, "wj")),
            footnotes = listOf(matOmittedFn),
            crossRefs = emptyList(),
        )

        fun simpleBundle(b: BookEntity, baseBlockId: Int, text: String = "Opening verse of ${b.name}."): BookRawBundle {
            val blks = (1..b.chapterCount).map { ch ->
                block(baseBlockId + ch - 1, b.id, ch, ch - 1, "p", "$text Chapter $ch.", startVerse = 1, endVerse = 1)
            }
            val segs = blks.mapIndexed { i, blk ->
                VerseSegmentEntity(baseBlockId + 100 + i, b.id, blk.chapterNumber, 1, blk.id, 0, 0, blk.text.length)
            }
            val chs = blks.mapIndexed { i, blk ->
                ChapterEntity(baseBlockId + i, b.id, blk.chapterNumber, 1, 0, blk.id)
            }
            return BookRawBundle(b, chs, blks, segs, emptyList(), emptyList(), emptyList())
        }

        val store = FakeBibleStore(
            books = allBooks,
            bundlesByBookId = linkedMapOf(
                1 to genBundle,
                14 to simpleBundle(chr2, 1400),
                19 to psaBundle,
                23 to simpleBundle(isa, 2300),
                40 to matBundle,
                43 to simpleBundle(jhn, 4300, "In the beginning was the Word."),
                45 to simpleBundle(rom, 4500, "Therefore there is now no condemnation."),
                46 to simpleBundle(cor1, 4600, "Love is patient, love is kind."),
                65 to simpleBundle(jud, 6500, "Jude, a servant of Jesus Christ."),
                66 to simpleBundle(rev, 6600, "The revelation of Jesus Christ."),
            ),
            omittedByCoord = linkedMapOf(
                Triple(40, 17, 21) to OmittedVerseEntity(1, 40, 17, 21, anchorVerse = 20, footnoteId = 401),
            ),
            versesByCrossRefId = linkedMapOf(
                500 to listOf(VerseEntity(43_001_001, 43, 1, 1, 4300, "In the beginning was the Word.")),
            ),
        )
        return store
    }
}
