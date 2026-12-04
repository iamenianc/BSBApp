package com.bsbapp.web.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsbapp.web.data.BookEntity
import com.bsbapp.web.data.CanonOrder
import com.bsbapp.web.data.CopyFormat
import com.bsbapp.web.data.ReaderSettings
import com.bsbapp.web.data.SearchResultItem
import com.bsbapp.web.data.SearchScopeFilter
import com.bsbapp.web.data.WebBibleRepository
import com.bsbapp.web.data.WebUserArchive
import com.bsbapp.web.data.WebUserStore
import com.bsbapp.web.data.downloadTextFile
import com.bsbapp.web.theme.BsbPalette
import kotlinx.coroutines.launch

@Composable
fun PickerView(
    palette: BsbPalette,
    fontFamily: FontFamily,
    books: List<BookEntity>,
    currentBookId: Int,
    currentChapter: Int,
    settings: ReaderSettings,
    visitedChaptersByBook: Map<Int, List<Int>>,
    repo: WebBibleRepository,
    onUpdateSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onQuickJump: (String) -> Unit,
    onSelectPassage: (Int, Int, Int?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var quickInput by remember { mutableStateOf("") }
    var selectedBook by remember(books, currentBookId) {
        mutableStateOf(books.firstOrNull { it.id == currentBookId })
    }
    var selectedChapterForVerse by remember { mutableStateOf<Int?>(null) }
    var verseCountForSelectedChapter by remember { mutableStateOf(0) }

    LaunchedEffect(selectedBook, selectedChapterForVerse) {
        val b = selectedBook ?: return@LaunchedEffect
        val ch = selectedChapterForVerse ?: return@LaunchedEffect
        verseCountForSelectedChapter = runCatching {
            repo.getBookContent(b.id).maxVerseForChapter(ch)
        }.getOrDefault(1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 900.dp)
            .padding(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = quickInput,
                onValueChange = { quickInput = it },
                placeholder = { Text("Jump to reference (e.g. John 3:16, Ps 23)", color = palette.inkMuted, fontFamily = fontFamily) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.ink,
                    unfocusedTextColor = palette.ink,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairline,
                ),
            )
            EditorialButton(palette, "Go", fontFamily) { onQuickJump(quickInput) }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorialButton(palette, if (settings.pickerCompactGrid) "Grid View" else "List View", fontFamily, selected = settings.pickerCompactGrid) {
                onUpdateSettings { it.copy(pickerCompactGrid = !it.pickerCompactGrid) }
            }
            EditorialButton(palette, if (settings.pickerPickVerseMode) "Pick Verse: On" else "Pick Verse: Off", fontFamily, selected = settings.pickerPickVerseMode) {
                selectedChapterForVerse = null
                onUpdateSettings { it.copy(pickerPickVerseMode = !it.pickerPickVerseMode) }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, palette.hairline, SquareShape),
            ) {
                if (settings.pickerCompactGrid) {
                    items(books.chunked(3)) { rowBooks ->
                        Row(modifier = Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            rowBooks.forEach { book ->
                                val isSel = selectedBook?.id == book.id
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(1.dp, if (isSel) palette.accent else palette.hairline, SquareShape)
                                        .background(if (isSel) palette.accentSubtle else palette.surfaceSubtle, SquareShape)
                                        .clickable {
                                            selectedBook = book
                                            selectedChapterForVerse = null
                                        }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(book.shortName, color = if (isSel) palette.accent else palette.ink, fontFamily = fontFamily, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            repeat(3 - rowBooks.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    items(books, key = { it.id }) { book ->
                        val isSel = selectedBook?.id == book.id
                        val visitedCount = visitedChaptersByBook[book.id]?.size ?: 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSel) palette.accentSubtle else Color.Transparent)
                                .clickable {
                                    selectedBook = book
                                    selectedChapterForVerse = null
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = book.name,
                                    color = if (isSel) palette.accent else palette.ink,
                                    fontFamily = fontFamily,
                                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 15.sp,
                                )
                                Text(
                                    text = "${book.testament} · ${book.genre}",
                                    color = palette.inkMuted,
                                    fontFamily = fontFamily,
                                    fontSize = 11.sp,
                                )
                            }
                            Text(
                                text = if (visitedCount > 0) "$visitedCount/${book.chapterCount}" else "${book.chapterCount} ch",
                                color = if (visitedCount > 0) palette.accent else palette.inkMuted,
                                fontFamily = fontFamily,
                                fontSize = 12.sp,
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, palette.hairline, SquareShape)
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                val b = selectedBook
                if (b != null) {
                    val chForVerse = selectedChapterForVerse
                    if (settings.pickerPickVerseMode && chForVerse != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${b.name} $chForVerse — Verse", color = palette.ink, fontFamily = fontFamily, fontSize = 18.sp)
                            EditorialButton(palette, "Chapters", fontFamily) { selectedChapterForVerse = null }
                        }
                        Spacer(Modifier.height(12.dp))
                        val verses = (1..verseCountForSelectedChapter.coerceAtLeast(1)).toList()
                        verses.chunked(6).forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { v ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(1.dp, palette.hairline, SquareShape)
                                            .background(palette.surfaceSubtle, SquareShape)
                                            .clickable { onSelectPassage(b.id, chForVerse, v) }
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(v.toString(), color = palette.ink, fontFamily = fontFamily, fontSize = 14.sp)
                                    }
                                }
                                repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else {
                        Text(b.name, color = palette.ink, fontFamily = fontFamily, fontSize = 20.sp)
                        Spacer(Modifier.height(12.dp))
                        val visited = visitedChaptersByBook[b.id].orEmpty().toSet()
                        (1..b.chapterCount).toList().chunked(6).forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { ch ->
                                    val isCur = b.id == currentBookId && ch == currentChapter
                                    val isVisited = ch in visited
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(1.dp, if (isCur) palette.accent else palette.hairline, SquareShape)
                                            .background(if (isCur) palette.accentSubtle else palette.surfaceSubtle, SquareShape)
                                            .clickable {
                                                if (settings.pickerPickVerseMode) {
                                                    selectedChapterForVerse = ch
                                                } else {
                                                    onSelectPassage(b.id, ch, null)
                                                }
                                            }
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = ch.toString(),
                                            color = if (isCur) palette.accent else if (isVisited) palette.ink else palette.inkSecondary,
                                            fontFamily = fontFamily,
                                            fontWeight = if (isCur || isVisited) FontWeight.SemiBold else FontWeight.Normal,
                                            fontSize = 14.sp,
                                        )
                                    }
                                }
                                repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val GENRES = listOf(
    "Pentateuch", "History", "Poetry & Wisdom", "Major Prophets", "Minor Prophets",
    "Gospels", "Acts", "Epistles", "Revelation",
)

@Composable
fun SearchView(
    palette: BsbPalette,
    fontFamily: FontFamily,
    repo: WebBibleRepository,
    onOpenResult: (SearchResultItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SearchScopeFilter.ALL) }
    var selectedGenre by remember { mutableStateOf<String?>(null) }
    var caseSensitive by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<SearchResultItem>>(emptyList()) }

    fun runSearch() {
        scope.launch {
            searching = true
            results = runCatching {
                repo.search(rawQuery = query, scope = filter, genreFilter = selectedGenre, caseSensitive = caseSensitive)
            }.getOrDefault(emptyList())
            searching = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 780.dp)
            .padding(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search scripture (use \"quotes\" for phrases)…", color = palette.inkMuted, fontFamily = fontFamily) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.ink,
                    unfocusedTextColor = palette.ink,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairline,
                ),
            )
            EditorialButton(palette, "Search", fontFamily) { runSearch() }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchScopeFilter.entries.forEach { sf ->
                EditorialButton(palette, sf.label, fontFamily, selected = filter == sf) {
                    filter = sf
                    if (query.isNotBlank()) runSearch()
                }
            }
            Spacer(Modifier.width(4.dp))
            EditorialButton(palette, "Match Case", fontFamily, selected = caseSensitive) {
                caseSensitive = !caseSensitive
                if (query.isNotBlank()) runSearch()
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            EditorialButton(palette, "All Genres", fontFamily, selected = selectedGenre == null) {
                selectedGenre = null
                if (query.isNotBlank()) runSearch()
            }
            GENRES.forEach { genre ->
                EditorialButton(palette, genre, fontFamily, selected = selectedGenre == genre) {
                    selectedGenre = if (selectedGenre == genre) null else genre
                    if (query.isNotBlank()) runSearch()
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        if (searching) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
            }
        } else {
            Text(
                text = if (query.isBlank()) "Enter a word or phrase to search all 31,086 verses." else "${results.size} results",
                color = palette.inkMuted,
                fontFamily = fontFamily,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(results, key = { "${it.bookId}:${it.chapterNumber}:${it.verseNumber}" }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenResult(item) }
                            .padding(vertical = 10.dp),
                    ) {
                        Text(
                            text = item.referenceLabel,
                            color = palette.accent,
                            fontFamily = fontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.text,
                            color = palette.ink,
                            fontFamily = fontFamily,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                }
            }
        }
    }
}

private enum class LibraryTab(val label: String) {
    NOTES("Notes"),
    HIGHLIGHTS("Highlights"),
    SAVED("Saved"),
}

@Composable
fun LibraryView(
    palette: BsbPalette,
    fontFamily: FontFamily,
    archive: WebUserArchive,
    onJumpTo: (Int, Int, Int?) -> Unit,
    onRemoveHighlight: (Int) -> Unit,
    onRemoveNote: (Int) -> Unit,
) {
    var activeTab by remember { mutableStateOf(LibraryTab.NOTES) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 780.dp)
            .padding(20.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LibraryTab.entries.forEach { tab ->
                val count = when (tab) {
                    LibraryTab.NOTES -> archive.notes.size
                    LibraryTab.HIGHLIGHTS -> archive.highlights.size
                    LibraryTab.SAVED -> archive.bookmarks.size + archive.history.size
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, if (activeTab == tab) palette.accent else palette.hairline, SquareShape)
                        .background(if (activeTab == tab) palette.accentSubtle else palette.surfaceSubtle, SquareShape)
                        .clickable { activeTab = tab }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${tab.label} ($count)",
                        color = if (activeTab == tab) palette.accent else palette.inkSecondary,
                        fontFamily = fontFamily,
                        fontSize = 13.5.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (activeTab) {
                LibraryTab.NOTES -> {
                    if (archive.notes.isEmpty()) {
                        Text("No margin notes yet. Click any verse in the reader to write a note.", color = palette.inkMuted, fontFamily = fontFamily, fontSize = 14.sp)
                    } else {
                        archive.notes.sortedByDescending { it.updatedAt }.forEach { note ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJumpTo(note.bookId, note.chapterNumber, note.verseNumber) }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text("${note.bookName} ${note.chapterNumber}:${note.verseNumber}", color = palette.accent, fontFamily = fontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Spacer(Modifier.height(3.dp))
                                    Text(note.body, color = palette.ink, fontFamily = fontFamily, fontSize = 14.sp)
                                }
                                EditorialButton(palette, "Delete", fontFamily) { onRemoveNote(note.verseId) }
                            }
                            HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                        }
                    }
                }

                LibraryTab.HIGHLIGHTS -> {
                    if (archive.highlights.isEmpty()) {
                        Text("No highlights yet.", color = palette.inkMuted, fontFamily = fontFamily, fontSize = 14.sp)
                    } else {
                        archive.highlights.sortedByDescending { it.createdAt }.forEach { hl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJumpTo(hl.bookId, hl.chapterNumber, hl.verseNumber) }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text("${hl.bookName} ${hl.chapterNumber}:${hl.verseNumber}", color = palette.highlightFor(hl.colorKey).pen, fontFamily = fontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(hl.snippet, color = palette.inkSecondary, fontFamily = fontFamily, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                EditorialButton(palette, "Remove", fontFamily) { onRemoveHighlight(hl.verseId) }
                            }
                            HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                        }
                    }
                }

                LibraryTab.SAVED -> {
                    Text("Bookmarks (${archive.bookmarks.size})", color = palette.ink, fontFamily = fontFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    if (archive.bookmarks.isEmpty()) {
                        Text("No bookmarks yet.", color = palette.inkMuted, fontFamily = fontFamily, fontSize = 13.sp)
                    } else {
                        archive.bookmarks.sortedByDescending { it.createdAt }.forEach { bm ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJumpTo(bm.bookId, bm.chapterNumber, bm.verseNumber) }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(bm.label, color = palette.accent, fontFamily = fontFamily, fontSize = 15.sp)
                                Text("Open →", color = palette.inkMuted, fontFamily = fontFamily, fontSize = 13.sp)
                            }
                            HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                        }
                    }

                    Spacer(Modifier.height(22.dp))
                    Text("Recent Passages (${archive.history.size})", color = palette.ink, fontFamily = fontFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    archive.history.forEach { h ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpTo(h.bookId, h.chapterNumber, h.verseNumber) }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("${h.bookName} ${h.chapterNumber}", color = palette.ink, fontFamily = fontFamily, fontSize = 14.sp)
                            Text("Resume →", color = palette.inkMuted, fontFamily = fontFamily, fontSize = 12.sp)
                        }
                        HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsView(
    palette: BsbPalette,
    fontFamily: FontFamily,
    settings: ReaderSettings,
    userStore: WebUserStore,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onToast: (String) -> Unit,
) {
    var restoreInput by remember { mutableStateOf("") }
    var showRestoreBox by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 740.dp)
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Canonical Order", color = palette.ink, fontFamily = fontFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CanonOrder.entries.forEach { order ->
                EditorialButton(palette, order.label, fontFamily, selected = settings.canonOrder == order) {
                    onUpdate { it.copy(canonOrder = order) }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = palette.hairline)
        Text("Copy Format", color = palette.ink, fontFamily = fontFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CopyFormat.entries.forEach { fmt ->
                EditorialButton(palette, fmt.label, fontFamily, selected = settings.copyFormat == fmt) {
                    onUpdate { it.copy(copyFormat = fmt) }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = palette.hairline)
        Text("Backup & Export", color = palette.ink, fontFamily = fontFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorialButton(palette, "Download JSON Backup", fontFamily) {
                downloadTextFile("bsbapp-backup.json", "application/json", userStore.exportJson())
                onToast("Downloaded bsbapp-backup.json")
            }
            EditorialButton(palette, "Export Markdown", fontFamily) {
                downloadTextFile("bsbapp-study-archive.md", "text/markdown", userStore.exportMarkdown())
                onToast("Downloaded bsbapp-study-archive.md")
            }
            EditorialButton(palette, if (showRestoreBox) "Hide Restore" else "Restore JSON", fontFamily) {
                showRestoreBox = !showRestoreBox
            }
        }

        if (showRestoreBox) {
            OutlinedTextField(
                value = restoreInput,
                onValueChange = { restoreInput = it },
                placeholder = { Text("Paste JSON backup contents here…", color = palette.inkMuted, fontFamily = fontFamily) },
                modifier = Modifier.fillMaxWidth().height(120.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.ink,
                    unfocusedTextColor = palette.ink,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairline,
                ),
            )
            EditorialButton(palette, "Apply JSON Backup", fontFamily) {
                userStore.restoreFromJson(restoreInput)
                    .onSuccess {
                        showRestoreBox = false
                        restoreInput = ""
                        onToast("Backup restored successfully")
                    }
                    .onFailure { onToast("Invalid backup JSON") }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = palette.hairline)
        Text("Colophon", color = palette.ink, fontFamily = fontFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(
            text = "Berean Standard Bible (BSB) — CC0 Public Domain. Compiled from official USX 3.1 scripture sources. Bundled editorial typefaces: Literata, EB Garamond, Source Serif 4, Spectral, Alegreya, and Atkinson Hyperlegible Next (SIL OFL 1.1). Powered by Kotlin/Compose Multiplatform (Wasm) at bible.mybuggy.dev.",
            color = palette.inkSecondary,
            fontFamily = fontFamily,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            fontStyle = FontStyle.Italic,
        )
    }
}
