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

    fun saveLastRead(bookId: Int, bookName: String, chapterNumber: Int, verseNumber: Int = 1) {
        updateSettings {
            it.copy(
                lastRead = LastReadPosition(
                    bookId = bookId,
                    bookName = bookName,
                    chapterNumber = chapterNumber,
                    verseNumber = verseNumber,
                )
            )
        }
    }

    fun toggleHighlight(
        bookId: Int,
        bookName: String,
        chapterNumber: Int,
        verseNumber: Int,
        colorKey: String,
        snippet: String,
    ) {
        val vid = VerseId.of(bookId, chapterNumber, verseNumber)
        val cur = _archive.value
        val existing = cur.highlights.firstOrNull { it.verseId == vid }
        val updated = if (existing != null && existing.colorKey == colorKey) {
            cur.highlights.filterNot { it.verseId == vid }
        } else {
            cur.highlights.filterNot { it.verseId == vid } + HighlightItem(
                verseId = vid,
                bookId = bookId,
                bookName = bookName,
                chapterNumber = chapterNumber,
                verseNumber = verseNumber,
                colorKey = colorKey,
                snippet = snippet.take(180),
                createdAt = currentTimeMillis(),
            )
        }
        persist(cur.copy(highlights = updated))
    }

    fun removeHighlight(verseId: Int) {
        val cur = _archive.value
        persist(cur.copy(highlights = cur.highlights.filterNot { it.verseId == verseId }))
    }

    fun saveNote(
        bookId: Int,
        bookName: String,
        chapterNumber: Int,
        verseNumber: Int,
        body: String,
    ) {
        val vid = VerseId.of(bookId, chapterNumber, verseNumber)
        val cur = _archive.value
        val trimmed = body.trim()
        val updated = if (trimmed.isEmpty()) {
            cur.notes.filterNot { it.verseId == vid }
        } else {
            cur.notes.filterNot { it.verseId == vid } + MarginNoteItem(
                verseId = vid,
                bookId = bookId,
                bookName = bookName,
                chapterNumber = chapterNumber,
                verseNumber = verseNumber,
                body = trimmed,
                updatedAt = currentTimeMillis(),
            )
        }
        persist(cur.copy(notes = updated))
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

    companion object {
        private const val STORAGE_KEY = "bsbapp_web_archive_v1"
    }
}

private fun currentTimeMillis(): Long = jsDateNow().toLong()

private fun jsDateNow(): Double = js("Date.now()")
