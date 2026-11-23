package com.bsbapp.data.bible

/**
 * Canonical BBCCCVVV verse identifier utilities (e.g., Genesis 1:1 = 1_001_001, Revelation 22:21 = 66_022_021).
 */
object VerseId {
    fun of(bookId: Int, chapter: Int, verse: Int): Int =
        bookId * 1_000_000 + chapter * 1_000 + verse

    fun bookStart(bookId: Int): Int = bookId * 1_000_000
    fun bookEnd(bookId: Int): Int = bookId * 1_000_000 + 999_999

    fun chapterStart(bookId: Int, chapter: Int): Int = bookId * 1_000_000 + chapter * 1_000
    fun chapterEnd(bookId: Int, chapter: Int): Int = bookId * 1_000_000 + chapter * 1_000 + 999

    fun bookId(verseId: Int): Int = verseId / 1_000_000
    fun chapter(verseId: Int): Int = (verseId / 1_000) % 1_000
    fun verse(verseId: Int): Int = verseId % 1_000
}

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

data class ChapterEntity(
    val id: Int,
    val bookId: Int,
    val chapterNumber: Int,
    val verseCount: Int,
    val continuesFromPrev: Int,
    val firstBlockId: Int,
)

data class BlockEntity(
    val id: Int,
    val bookId: Int,
    val chapterNumber: Int,
    val blockIndex: Int,
    val style: String,
    val text: String,
    val startVerse: Int?,
    val endVerse: Int?,
    val continuesFromPrevChapter: Int,
    val isHeading: Int,
    val isParallelRef: Int,
    val hasFootnotes: Int,
    val hasCrossRefs: Int,
)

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

data class VerseEntity(
    val id: Int, // BBCCCVVV
    val bookId: Int,
    val chapterNumber: Int,
    val verseNumber: Int,
    val firstBlockId: Int,
    val text: String,
)

data class OmittedVerseEntity(
    val id: Int,
    val bookId: Int,
    val chapterNumber: Int,
    val verseNumber: Int,
    val anchorVerse: Int,
    val footnoteId: Int,
)

data class InlineSpanEntity(
    val id: Int,
    val blockId: Int,
    val verseNumber: Int?,
    val startChar: Int,
    val endChar: Int,
    val style: String,
)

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
    val omittedVerseNumber: Int?,
)

data class CrossRefEntity(
    val id: Int,
    val sourceBookId: Int,
    val sourceChapter: Int,
    val sourceVerse: Int,
    val sourceBlockId: Int,
    val sourceType: String,
    val footnoteId: Int?,
    val displayText: String,
    val rawLoc: String,
    val targetBookId: Int?,
    val targetStartChapter: Int?,
    val targetStartVerse: Int?,
    val targetEndChapter: Int?,
    val targetEndVerse: Int?,
)

data class SearchHitRow(
    val bookId: Int,
    val chapterNumber: Int,
    val startVerse: Int,
    val endVerse: Int,
    val firstBlockId: Int,
    val text: String,
    val rank: Double,
)
