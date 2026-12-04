package com.bsbapp.web.data

import kotlinx.serialization.Serializable

object VerseId {
    fun of(bookId: Int, chapter: Int, verse: Int): Int =
        bookId * 1_000_000 + chapter * 1_000 + verse

    fun bookId(verseId: Int): Int = verseId / 1_000_000
    fun chapter(verseId: Int): Int = (verseId / 1_000) % 1_000
    fun verse(verseId: Int): Int = verseId % 1_000
}

@Serializable
data class BookEntity(
    val id: Int,
    val code: String,
    val name: String,
    val shortName: String,
    val toc1: String,
    val toc2: String,
    val toc3: String,
    val mt1: String,
    val mt2: String,
    val testament: String,
    val genre: String,
    val protestantOrder: Int,
    val tanakhOrder: Int,
    val tanakhSection: String,
    val chapterCount: Int,
    val verseCount: Int,
)

@Serializable
data class ChapterEntity(
    val id: Int,
    val bookId: Int,
    val chapterNumber: Int,
    val verseCount: Int,
    val continuesFromPrev: Int,
    val firstBlockId: Int,
)

@Serializable
data class BlockEntity(
    val id: Int,
    val bookId: Int,
    val chapterNumber: Int,
    val blockIndex: Int,
    val style: String,
    val text: String,
    val startVerse: Int? = null,
    val endVerse: Int? = null,
    val continuesFromPrevChapter: Int = 0,
    val isHeading: Int = 0,
    val isParallelRef: Int = 0,
    val hasFootnotes: Int = 0,
    val hasCrossRefs: Int = 0,
)

@Serializable
data class VerseSegmentEntity(
    val id: Int,
    val bookId: Int,
    val chapterNumber: Int,
    val verseNumber: Int,
    val blockId: Int,
    val segmentIndex: Int,
    val startChar: Int,
    val endChar: Int,
)

@Serializable
data class InlineSpanEntity(
    val id: Int,
    val blockId: Int,
    val verseNumber: Int? = null,
    val startChar: Int,
    val endChar: Int,
    val style: String,
)

@Serializable
data class FootnoteEntity(
    val id: Int,
    val bookId: Int,
    val chapterNumber: Int,
    val verseNumber: Int,
    val blockId: Int,
    val anchorChar: Int,
    val caller: String,
    val refLabel: String,
    val bodyPlain: String,
    val bodySpansJson: String,
    val omittedVerseNumber: Int? = null,
)

@Serializable
data class CrossRefEntity(
    val id: Int,
    val sourceBookId: Int,
    val sourceChapter: Int,
    val sourceVerse: Int,
    val sourceBlockId: Int,
    val sourceType: String,
    val footnoteId: Int? = null,
    val displayText: String,
    val rawLoc: String,
    val targetBookId: Int? = null,
    val targetStartChapter: Int? = null,
    val targetStartVerse: Int? = null,
    val targetEndChapter: Int? = null,
    val targetEndVerse: Int? = null,
)

@Serializable
data class OmittedVerseEntity(
    val id: Int,
    val bookId: Int,
    val chapterNumber: Int,
    val verseNumber: Int,
    val anchorVerse: Int,
    val footnoteId: Int,
)

@Serializable
data class BookBundle(
    val book: BookEntity,
    val chapters: List<ChapterEntity>,
    val blocks: List<BlockEntity>,
    val segments: List<VerseSegmentEntity>,
    val spans: List<InlineSpanEntity>,
    val footnotes: List<FootnoteEntity>,
    val crossRefs: List<CrossRefEntity>,
    val omittedVerses: List<OmittedVerseEntity>,
)

@Serializable
data class SearchVerseRow(
    val b: Int,
    val c: Int,
    val v: Int,
    val k: Int,
    val t: String,
)

@Serializable
data class FootnoteSpanItem(
    val t: String,
    val s: String,
    val refId: Int? = null,
)

data class BookContent(
    val book: BookEntity,
    val chapters: List<ChapterEntity>,
    val blocks: List<BlockEntity>,
    val segmentsByBlock: Map<Int, List<VerseSegmentEntity>>,
    val spansByBlock: Map<Int, List<InlineSpanEntity>>,
    val footnotesByBlock: Map<Int, List<FootnoteEntity>>,
    val footnotesByVerse: Map<Pair<Int, Int>, List<FootnoteEntity>>,
    val crossRefsByBlock: Map<Int, List<CrossRefEntity>>,
    val crossRefsByVerse: Map<Pair<Int, Int>, List<CrossRefEntity>>,
    val omittedByVerse: Map<Pair<Int, Int>, OmittedVerseEntity>,
) {
    fun blocksForChapter(chapter: Int): List<BlockEntity> =
        blocks.filter { it.chapterNumber == chapter }

    fun maxVerseForChapter(chapter: Int): Int {
        var maxV = 0
        for (b in blocks) {
            if (b.chapterNumber != chapter) continue
            val ev = b.endVerse ?: b.startVerse ?: continue
            if (ev > maxV) maxV = ev
        }
        return maxV.takeIf { it > 0 }
            ?: chapters.firstOrNull { it.chapterNumber == chapter }?.verseCount?.coerceAtLeast(1)
            ?: 1
    }

    fun verseText(chapter: Int, verse: Int): String {
        val sb = StringBuilder()
        var first = true
        for (b in blocks) {
            if (b.chapterNumber != chapter) continue
            val segs = segmentsByBlock[b.id] ?: continue
            for (seg in segs) {
                if (seg.verseNumber == verse) {
                    val piece = b.text.substring(
                        seg.startChar.coerceIn(0, b.text.length),
                        seg.endChar.coerceIn(0, b.text.length),
                    )
                    if (!first) sb.append(if (b.style in POETRY_STYLES) "\n" else " ")
                    sb.append(piece)
                    first = false
                }
            }
        }
        return sb.toString()
    }

    companion object {
        private val POETRY_STYLES = setOf("q1", "q2", "qr", "li1", "li2", "d")
    }
}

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
    SCROLL("Continuous Scroll"),
    PAGINATED("Paginated Pages"),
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

enum class SearchScopeFilter(val label: String) {
    ALL("All"),
    OT("Old Testament"),
    NT("New Testament"),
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
}

data class JumpReturnPoint(
    val bookId: Int,
    val bookShortName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
) {
    val label: String get() = "$bookShortName $chapterNumber:$verseNumber"
}

data class SearchResultItem(
    val bookId: Int,
    val bookName: String,
    val shortName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val firstBlockId: Int,
    val text: String,
) {
    val referenceLabel: String get() = "$shortName $chapterNumber:$verseNumber"
}

data class CrossRefPreview(
    val crossRef: CrossRefEntity,
    val targetBookName: String,
    val previewText: String,
)

@Serializable
data class LastReadPosition(
    val bookId: Int = 1,
    val bookName: String = "Genesis",
    val chapterNumber: Int = 1,
    val verseNumber: Int = 1,
)

@Serializable
data class ReaderSettings(
    val theme: ReadingTheme = ReadingTheme.WARM_CREAM,
    val followSystemTheme: Boolean = false,
    val preferredLightTheme: ReadingTheme = ReadingTheme.WARM_CREAM,
    val preferredDarkTheme: ReadingTheme = ReadingTheme.SOFT_CHARCOAL,
    val fontChoice: FontChoice = FontChoice.LITERATA,
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.58f,
    val marginScale: Float = 1.0f,
    val readingMode: ReadingMode = ReadingMode.SCROLL,
    val redLetterEnabled: Boolean = true,
    val justifyText: Boolean = true,
    val showVerseNumbers: Boolean = false,
    val showSectionHeadings: Boolean = false,
    val eInkMode: Boolean = false,
    val lastHighlightStyle: String = "WASH",
    val canonOrder: CanonOrder = CanonOrder.PROTESTANT,
    val copyFormat: CopyFormat = CopyFormat.WITH_CITATION,
    val chapterNumeralStyle: ChapterNumeralStyle = ChapterNumeralStyle.MARGIN,
    val pickerCompactGrid: Boolean = false,
    val pickerPickVerseMode: Boolean = false,
    val lastRead: LastReadPosition = LastReadPosition(),
)

@Serializable
data class HighlightItem(
    val verseId: Int,
    val bookId: Int,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val colorKey: String,
    val styleKey: String = "WASH",
    val snippet: String,
    val createdAt: Long,
)

@Serializable
data class MarginNoteItem(
    val verseId: Int,
    val bookId: Int,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val body: String,
    val updatedAt: Long,
)

@Serializable
data class BookmarkItem(
    val verseId: Int,
    val bookId: Int,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val label: String,
    val createdAt: Long,
)

@Serializable
data class ReadingHistoryItem(
    val bookId: Int,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val visitedAt: Long,
)

@Serializable
data class WebUserArchive(
    val version: Int = 2,
    val settings: ReaderSettings = ReaderSettings(),
    val highlights: List<HighlightItem> = emptyList(),
    val notes: List<MarginNoteItem> = emptyList(),
    val bookmarks: List<BookmarkItem> = emptyList(),
    val history: List<ReadingHistoryItem> = emptyList(),
    val visitedChaptersByBook: Map<Int, List<Int>> = emptyMap(),
)
