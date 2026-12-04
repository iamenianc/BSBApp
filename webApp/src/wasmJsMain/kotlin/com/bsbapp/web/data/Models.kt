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

enum class CanonOrder(val label: String) {
    PROTESTANT("Protestant 66-Book"),
    TANAKH("Hebrew Tanakh + NT"),
}

enum class SearchScopeFilter(val label: String) {
    ALL("All"),
    OT("Old Testament"),
    NT("New Testament"),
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
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.6f,
    val redLetterEnabled: Boolean = true,
    val showVerseNumbers: Boolean = false,
    val showSectionHeadings: Boolean = false,
    val canonOrder: CanonOrder = CanonOrder.PROTESTANT,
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
data class WebUserArchive(
    val version: Int = 1,
    val settings: ReaderSettings = ReaderSettings(),
    val highlights: List<HighlightItem> = emptyList(),
    val notes: List<MarginNoteItem> = emptyList(),
    val bookmarks: List<BookmarkItem> = emptyList(),
)
