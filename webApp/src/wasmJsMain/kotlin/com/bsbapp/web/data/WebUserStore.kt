package com.bsbapp.web.data

import kotlinx.browser.localStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WebUserStore {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val _archive = MutableStateFlow(loadArchive())
    val archive: StateFlow<WebUserArchive> = _archive.asStateFlow()

    private fun loadArchive(): WebUserArchive {
        val raw = runCatching { localStorage.getItem(STORAGE_KEY) }.getOrNull()
        if (raw.isNullOrBlank()) return WebUserArchive()
        return runCatching { json.decodeFromString<WebUserArchive>(raw) }
            .getOrDefault(WebUserArchive())
    }

    private fun persist(next: WebUserArchive) {
        _archive.value = next
        runCatching {
            localStorage.setItem(STORAGE_KEY, json.encodeToString(next))
        }
    }

    fun updateSettings(transform: (ReaderSettings) -> ReaderSettings) {
        val cur = _archive.value
        persist(cur.copy(settings = transform(cur.settings)))
    }

    fun recordVisit(bookId: Int, bookName: String, chapterNumber: Int, verseNumber: Int = 1) {
        val cur = _archive.value
        val existingChapters = cur.visitedChaptersByBook[bookId].orEmpty()
        val updatedChapters = if (chapterNumber in existingChapters) existingChapters else existingChapters + chapterNumber
        val nextHistory = (listOf(
            ReadingHistoryItem(
                bookId = bookId,
                bookName = bookName,
                chapterNumber = chapterNumber,
                verseNumber = verseNumber,
                visitedAt = currentTimeMillis(),
            )
        ) + cur.history.filterNot { it.bookId == bookId && it.chapterNumber == chapterNumber }).take(40)

        persist(
            cur.copy(
                settings = cur.settings.copy(
                    lastRead = LastReadPosition(
                        bookId = bookId,
                        bookName = bookName,
                        chapterNumber = chapterNumber,
                        verseNumber = verseNumber,
                    )
                ),
                history = nextHistory,
                visitedChaptersByBook = cur.visitedChaptersByBook + (bookId to updatedChapters),
            )
        )
    }

    fun toggleHighlight(
        bookId: Int,
        bookName: String,
        chapterNumber: Int,
        verseNumber: Int,
        colorKey: String,
        styleKey: String,
        snippet: String,
    ): HighlightItem? {
        val vid = VerseId.of(bookId, chapterNumber, verseNumber)
        val cur = _archive.value
        val existing = cur.highlights.firstOrNull { it.verseId == vid }
        return if (existing != null && existing.colorKey == colorKey && existing.styleKey == styleKey) {
            persist(cur.copy(highlights = cur.highlights.filterNot { it.verseId == vid }))
            existing
        } else {
            val next = HighlightItem(
                verseId = vid,
                bookId = bookId,
                bookName = bookName,
                chapterNumber = chapterNumber,
                verseNumber = verseNumber,
                colorKey = colorKey,
                styleKey = styleKey,
                snippet = snippet.take(220),
                createdAt = currentTimeMillis(),
            )
            persist(cur.copy(highlights = cur.highlights.filterNot { it.verseId == vid } + next))
            null
        }
    }

    fun removeHighlight(verseId: Int): HighlightItem? {
        val cur = _archive.value
        val removed = cur.highlights.firstOrNull { it.verseId == verseId } ?: return null
        persist(cur.copy(highlights = cur.highlights.filterNot { it.verseId == verseId }))
        return removed
    }

    fun restoreHighlight(item: HighlightItem) {
        val cur = _archive.value
        persist(cur.copy(highlights = cur.highlights.filterNot { it.verseId == item.verseId } + item))
    }

    fun saveNote(
        bookId: Int,
        bookName: String,
        chapterNumber: Int,
        verseNumber: Int,
        body: String,
    ): MarginNoteItem? {
        val vid = VerseId.of(bookId, chapterNumber, verseNumber)
        val cur = _archive.value
        val existing = cur.notes.firstOrNull { it.verseId == vid }
        val trimmed = body.trim()
        return if (trimmed.isEmpty()) {
            persist(cur.copy(notes = cur.notes.filterNot { it.verseId == vid }))
            existing
        } else {
            val next = MarginNoteItem(
                verseId = vid,
                bookId = bookId,
                bookName = bookName,
                chapterNumber = chapterNumber,
                verseNumber = verseNumber,
                body = trimmed,
                updatedAt = currentTimeMillis(),
            )
            persist(cur.copy(notes = cur.notes.filterNot { it.verseId == vid } + next))
            null
        }
    }

    fun removeNote(verseId: Int): MarginNoteItem? {
        val cur = _archive.value
        val removed = cur.notes.firstOrNull { it.verseId == verseId } ?: return null
        persist(cur.copy(notes = cur.notes.filterNot { it.verseId == verseId }))
        return removed
    }

    fun restoreNote(item: MarginNoteItem) {
        val cur = _archive.value
        persist(cur.copy(notes = cur.notes.filterNot { it.verseId == item.verseId } + item))
    }

    fun toggleBookmark(
        bookId: Int,
        bookName: String,
        chapterNumber: Int,
        verseNumber: Int,
    ) {
        val vid = VerseId.of(bookId, chapterNumber, verseNumber)
        val cur = _archive.value
        val exists = cur.bookmarks.any { it.verseId == vid }
        val updated = if (exists) {
            cur.bookmarks.filterNot { it.verseId == vid }
        } else {
            cur.bookmarks + BookmarkItem(
                verseId = vid,
                bookId = bookId,
                bookName = bookName,
                chapterNumber = chapterNumber,
                verseNumber = verseNumber,
                label = "$bookName $chapterNumber:$verseNumber",
                createdAt = currentTimeMillis(),
            )
        }
        persist(cur.copy(bookmarks = updated))
    }

    fun exportJson(): String = json.encodeToString(_archive.value)

    fun restoreFromJson(rawJson: String): Result<Unit> = runCatching {
        val parsed = json.decodeFromString<WebUserArchive>(rawJson)
        persist(parsed)
    }

    fun exportMarkdown(): String {
        val cur = _archive.value
        return buildString {
            appendLine("# BSBApp Study Archive")
            appendLine()
            if (cur.notes.isNotEmpty()) {
                appendLine("## Margin Notes")
                cur.notes.forEach { n ->
                    appendLine("- **${n.bookName} ${n.chapterNumber}:${n.verseNumber}** — ${n.body}")
                }
                appendLine()
            }
            if (cur.highlights.isNotEmpty()) {
                appendLine("## Highlights")
                cur.highlights.forEach { h ->
                    appendLine("- **${h.bookName} ${h.chapterNumber}:${h.verseNumber}** [${h.colorKey}] — ${h.snippet}")
                }
                appendLine()
            }
            if (cur.bookmarks.isNotEmpty()) {
                appendLine("## Bookmarks")
                cur.bookmarks.forEach { b ->
                    appendLine("- ${b.label}")
                }
            }
        }
    }

    companion object {
        private const val STORAGE_KEY = "bsbapp_web_archive_v1"
    }
}
