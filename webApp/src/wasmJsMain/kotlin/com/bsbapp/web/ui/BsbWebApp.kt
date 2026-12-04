package com.bsbapp.web.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.web.data.BlockEntity
import com.bsbapp.web.data.BookContent
import com.bsbapp.web.data.BookEntity
import com.bsbapp.web.data.ChapterNumeralStyle
import com.bsbapp.web.data.CopyFormat
import com.bsbapp.web.data.CrossRefPreview
import com.bsbapp.web.data.HighlightItem
import com.bsbapp.web.data.JumpReturnPoint
import com.bsbapp.web.data.MarginNoteItem
import com.bsbapp.web.data.ReaderSettings
import com.bsbapp.web.data.ReadingMode
import com.bsbapp.web.data.WebBibleRepository
import com.bsbapp.web.data.WebUserArchive
import com.bsbapp.web.data.WebUserStore
import com.bsbapp.web.data.copyTextToClipboard
import com.bsbapp.web.theme.BsbPalette
import com.bsbapp.web.theme.BsbWebTheme
import com.bsbapp.web.theme.EditorialIcons
import com.bsbapp.web.theme.LocalBsbPalette
import com.bsbapp.web.theme.rememberBsbFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class WebScreen {
    READER,
    PICKER,
    SEARCH,
    LIBRARY,
    SETTINGS,
}

private sealed interface UndoAction {
    val label: String
    data class Highlight(val item: HighlightItem) : UndoAction {
        override val label = "Removed highlight"
    }
    data class Note(val item: MarginNoteItem) : UndoAction {
        override val label = "Removed margin note"
    }
}

@Composable
fun BsbWebApp(
    repo: WebBibleRepository = remember { WebBibleRepository() },
    userStore: WebUserStore = remember { WebUserStore() },
) {
    val archive by userStore.archive.collectAsState()
    val settings = archive.settings
    val scope = rememberCoroutineScope()

    var activeScreen by remember { mutableStateOf(WebScreen.READER) }
    var displaySheetVisible by remember { mutableStateOf(false) }
    var books by remember { mutableStateOf<List<BookEntity>>(emptyList()) }
    var currentBookId by remember { mutableStateOf(settings.lastRead.bookId) }
    var currentChapter by remember { mutableStateOf(settings.lastRead.chapterNumber) }
    var focusedVerse by remember { mutableStateOf<Int?>(null) }
    var bookContent by remember { mutableStateOf<BookContent?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var backStack by remember { mutableStateOf<List<JumpReturnPoint>>(emptyList()) }
    var historyMenuExpanded by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var pendingUndo by remember { mutableStateOf<UndoAction?>(null) }

    LaunchedEffect(toastMessage, pendingUndo) {
        if (toastMessage != null || pendingUndo != null) {
            delay(4000)
            toastMessage = null
            pendingUndo = null
        }
    }

    LaunchedEffect(settings.canonOrder) {
        runCatching { repo.getBooks(settings.canonOrder) }
            .onSuccess { books = it }
            .onFailure { errorMessage = it.message }
    }

    LaunchedEffect(currentBookId) {
        isLoading = true
        errorMessage = null
        runCatching { repo.getBookContent(currentBookId) }
            .onSuccess { loaded ->
                bookContent = loaded
                val clamped = currentChapter.coerceIn(1, loaded.book.chapterCount)
                if (clamped != currentChapter) currentChapter = clamped
                userStore.recordVisit(loaded.book.id, loaded.book.name, clamped, focusedVerse ?: 1)
                isLoading = false
            }
            .onFailure {
                errorMessage = it.message ?: "Failed to load book"
                isLoading = false
            }
    }

    fun navigateTo(bookId: Int, chapter: Int, verse: Int? = null, pushReturn: Boolean = true) {
        if (pushReturn) {
            bookContent?.let { cur ->
                if (cur.book.id != bookId || currentChapter != chapter) {
                    val point = JumpReturnPoint(cur.book.id, cur.book.shortName, currentChapter, focusedVerse ?: 1)
                    backStack = (backStack + point).takeLast(12)
                }
            }
        }
        currentBookId = bookId
        currentChapter = chapter.coerceAtLeast(1)
        focusedVerse = verse
        activeScreen = WebScreen.READER
        displaySheetVisible = false
        books.firstOrNull { it.id == bookId }?.let { b ->
            userStore.recordVisit(b.id, b.name, currentChapter, verse ?: 1)
        }
    }

    fun stepChapter(delta: Int) {
        val content = bookContent ?: return
        val nextCh = currentChapter + delta
        if (nextCh in 1..content.book.chapterCount) {
            currentChapter = nextCh
            focusedVerse = null
            userStore.recordVisit(content.book.id, content.book.name, nextCh, 1)
        } else if (delta > 0 && books.isNotEmpty()) {
            val idx = books.indexOfFirst { it.id == content.book.id }
            if (idx >= 0 && idx + 1 < books.size) {
                navigateTo(books[idx + 1].id, 1, null, pushReturn = false)
            }
        } else if (delta < 0 && books.isNotEmpty()) {
            val idx = books.indexOfFirst { it.id == content.book.id }
            if (idx > 0) {
                val prev = books[idx - 1]
                navigateTo(prev.id, prev.chapterCount, null, pushReturn = false)
            }
        }
    }

    BsbWebTheme(settings = settings) {
        val palette = LocalBsbPalette.current
        val fontFamily = rememberBsbFontFamily(settings.fontChoice)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.paper),
        ) {
            if (activeScreen == WebScreen.READER) {
                // Quiet editorial running margin header (Android UnifiedReaderHeader parity)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (currentChapter == 1) "" else (bookContent?.book?.name ?: "").uppercase(),
                        color = palette.inkMuted,
                        fontFamily = fontFamily,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.14.em,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clickable {
                                    val next = if (settings.readingMode == ReadingMode.PAGINATED) ReadingMode.SCROLL else ReadingMode.PAGINATED
                                    userStore.updateSettings { it.copy(readingMode = next) }
                                    toastMessage = "Switched to ${next.label}"
                                }
                                .padding(6.dp),
                        ) {
                            Icon(
                                imageVector = if (settings.readingMode == ReadingMode.PAGINATED) EditorialIcons.BookOpen else EditorialIcons.ListView,
                                contentDescription = "Toggle reading mode",
                                tint = if (settings.readingMode == ReadingMode.PAGINATED) palette.accent else palette.inkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        if (backStack.isNotEmpty()) {
                            Box {
                                Row(
                                    modifier = Modifier
                                        .clickable { historyMenuExpanded = true }
                                        .padding(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(EditorialIcons.ReturnArrow, contentDescription = "Return history", tint = palette.accent, modifier = Modifier.size(18.dp))
                                    Icon(EditorialIcons.ChevronDown, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
                                }
                                DropdownMenu(
                                    expanded = historyMenuExpanded,
                                    onDismissRequest = { historyMenuExpanded = false },
                                    containerColor = palette.surface,
                                    border = BorderStroke(1.dp, palette.hairline),
                                ) {
                                    backStack.asReversed().forEachIndexed { revIdx, entry ->
                                        val origIdx = backStack.lastIndex - revIdx
                                        DropdownMenuItem(
                                            text = { Text(entry.label, color = palette.ink, fontFamily = fontFamily, fontSize = 13.sp) },
                                            onClick = {
                                                historyMenuExpanded = false
                                                backStack = backStack.take(origIdx)
                                                navigateTo(entry.bookId, entry.chapterNumber, entry.verseNumber, pushReturn = false)
                                            },
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = bookContent?.let { "${it.book.shortName} $currentChapter" } ?: "",
                                color = palette.inkMuted,
                                fontFamily = fontFamily,
                                fontSize = 10.5.sp,
                                letterSpacing = 0.08.em,
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clickable { activeScreen = WebScreen.READER }
                            .padding(6.dp),
                    ) {
                        Icon(EditorialIcons.ArrowBack, contentDescription = "Back to reader", tint = palette.ink, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = when (activeScreen) {
                            WebScreen.PICKER -> "Books & Chapters"
                            WebScreen.SEARCH -> "Search Scripture"
                            WebScreen.LIBRARY -> "Study Archive"
                            WebScreen.SETTINGS -> "Settings & Backup"
                            WebScreen.READER -> ""
                        },
                        color = palette.ink,
                        fontFamily = fontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                when (activeScreen) {
                    WebScreen.READER -> ReaderView(
                        palette = palette,
                        fontFamily = fontFamily,
                        content = bookContent,
                        chapter = currentChapter,
                        focusedVerse = focusedVerse,
                        settings = settings,
                        archive = archive,
                        repo = repo,
                        isLoading = isLoading,
                        errorMessage = errorMessage,
                        onPrevChapter = { stepChapter(-1) },
                        onNextChapter = { stepChapter(1) },
                        onSelectVerse = { v -> focusedVerse = if (focusedVerse == v) null else v },
                        onToggleHighlight = { v, colorKey, styleKey, snippet ->
                            val b = bookContent?.book ?: return@ReaderView
                            val removed = userStore.toggleHighlight(b.id, b.name, currentChapter, v, colorKey, styleKey, snippet)
                            if (removed != null) pendingUndo = UndoAction.Highlight(removed)
                        },
                        onUpdateHighlightStyle = { styleKey ->
                            userStore.updateSettings { it.copy(lastHighlightStyle = styleKey) }
                        },
                        onSaveNote = { v, body ->
                            val b = bookContent?.book ?: return@ReaderView
                            val removed = userStore.saveNote(b.id, b.name, currentChapter, v, body)
                            if (removed != null) pendingUndo = UndoAction.Note(removed)
                        },
                        onToggleBookmark = { v ->
                            val b = bookContent?.book ?: return@ReaderView
                            userStore.toggleBookmark(b.id, b.name, currentChapter, v)
                        },
                        onCopyVerse = { v, text ->
                            val b = bookContent?.book ?: return@ReaderView
                            val formatted = when (settings.copyFormat) {
                                CopyFormat.WITH_CITATION -> "\"$text\" — ${b.name} $currentChapter:$v (BSB)"
                                CopyFormat.PLAIN_PROSE -> text
                                CopyFormat.WITH_VERSE_NUMBERS -> "$v $text"
                            }
                            copyTextToClipboard(formatted)
                            toastMessage = "Copied ${b.shortName} $currentChapter:$v"
                        },
                        onJumpTo = { bId, ch, v -> navigateTo(bId, ch, v, pushReturn = true) },
                    )

                    WebScreen.PICKER -> PickerView(
                        palette = palette,
                        fontFamily = fontFamily,
                        books = books,
                        currentBookId = currentBookId,
                        currentChapter = currentChapter,
                        settings = settings,
                        visitedChaptersByBook = archive.visitedChaptersByBook,
                        repo = repo,
                        onUpdateSettings = { userStore.updateSettings(it) },
                        onQuickJump = { query ->
                            scope.launch {
                                repo.parseReference(query)?.let { (bId, ch, v) ->
                                    navigateTo(bId, ch, v, pushReturn = true)
                                } ?: run { toastMessage = "Could not parse reference" }
                            }
                        },
                        onSelectPassage = { bId, ch, v -> navigateTo(bId, ch, v, pushReturn = true) },
                    )

                    WebScreen.SEARCH -> SearchView(
                        palette = palette,
                        fontFamily = fontFamily,
                        repo = repo,
                        onOpenResult = { hit -> navigateTo(hit.bookId, hit.chapterNumber, hit.verseNumber, pushReturn = true) },
                    )

                    WebScreen.LIBRARY -> LibraryView(
                        palette = palette,
                        fontFamily = fontFamily,
                        archive = archive,
                        onJumpTo = { bId, ch, v -> navigateTo(bId, ch, v, pushReturn = true) },
                        onRemoveHighlight = { vid ->
                            userStore.removeHighlight(vid)?.let { pendingUndo = UndoAction.Highlight(it) }
                        },
                        onRemoveNote = { vid ->
                            userStore.removeNote(vid)?.let { pendingUndo = UndoAction.Note(it) }
                        },
                    )

                    WebScreen.SETTINGS -> SettingsView(
                        palette = palette,
                        fontFamily = fontFamily,
                        settings = settings,
                        userStore = userStore,
                        onUpdate = { userStore.updateSettings(it) },
                        onToast = { toastMessage = it },
                    )
                }

                // Live Quick Display (Aa) overlay sheet
                if (activeScreen == WebScreen.READER && displaySheetVisible) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        LiveDisplaySheet(
                            palette = palette,
                            fontFamily = fontFamily,
                            settings = settings,
                            onUpdate = { userStore.updateSettings(it) },
                            onOpenFullSettings = {
                                displaySheetVisible = false
                                activeScreen = WebScreen.SETTINGS
                            },
                            onDismiss = { displaySheetVisible = false },
                        )
                    }
                }

                // Transient toast / Undo bar
                val undo = pendingUndo
                val msg = undo?.label ?: toastMessage
                if (msg != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp)
                            .background(palette.ink, SquareShape)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(msg, color = palette.paper, fontFamily = fontFamily, fontSize = 13.sp)
                        if (undo != null) {
                            Text(
                                text = "UNDO",
                                color = palette.accent,
                                fontFamily = fontFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable {
                                    when (undo) {
                                        is UndoAction.Highlight -> userStore.restoreHighlight(undo.item)
                                        is UndoAction.Note -> userStore.restoreNote(undo.item)
                                    }
                                    pendingUndo = null
                                },
                            )
                        }
                    }
                }
            }

            // Bottom editorial dock with integrated Chapter Scrubber (Android ReaderBottomDock parity)
            if (activeScreen == WebScreen.READER) {
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                if (books.isNotEmpty()) {
                    ChapterScrubberBar(
                        palette = palette,
                        fontFamily = fontFamily,
                        allBooks = books,
                        currentBookId = currentBookId,
                        currentChapter = currentChapter,
                        onScrubToPassage = { bId, ch -> navigateTo(bId, ch, null, pushReturn = false) },
                    )
                    HorizontalDivider(thickness = 0.75.dp, color = palette.hairline)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    WebDockButton(
                        palette = palette,
                        icon = EditorialIcons.BookOpen,
                        label = bookContent?.let { "${it.book.name} $currentChapter" } ?: "Books",
                        fontFamily = fontFamily,
                        onClick = { displaySheetVisible = false; activeScreen = WebScreen.PICKER },
                        modifier = Modifier.weight(1.35f),
                    )
                    WebDockButton(
                        palette = palette,
                        icon = EditorialIcons.Bookmark,
                        label = "Archive",
                        fontFamily = fontFamily,
                        onClick = { displaySheetVisible = false; activeScreen = WebScreen.LIBRARY },
                        modifier = Modifier.weight(1f),
                    )
                    WebDockButton(
                        palette = palette,
                        icon = EditorialIcons.Search,
                        label = "Search",
                        fontFamily = fontFamily,
                        onClick = { displaySheetVisible = false; activeScreen = WebScreen.SEARCH },
                        modifier = Modifier.weight(1f),
                    )
                    WebDockButton(
                        palette = palette,
                        icon = EditorialIcons.TypographyAa,
                        label = "Display",
                        fontFamily = fontFamily,
                        onClick = { displaySheetVisible = !displaySheetVisible },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderView(
    palette: BsbPalette,
    fontFamily: FontFamily,
    content: BookContent?,
    chapter: Int,
    focusedVerse: Int?,
    settings: ReaderSettings,
    archive: WebUserArchive,
    repo: WebBibleRepository,
    isLoading: Boolean,
    errorMessage: String?,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSelectVerse: (Int) -> Unit,
    onToggleHighlight: (Int, String, String, String) -> Unit,
    onUpdateHighlightStyle: (String) -> Unit,
    onSaveNote: (Int, String) -> Unit,
    onToggleBookmark: (Int) -> Unit,
    onCopyVerse: (Int, String) -> Unit,
    onJumpTo: (Int, Int, Int?) -> Unit,
) {
    if (isLoading && content == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
        }
        return
    }
    if (errorMessage != null && content == null) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(text = errorMessage, color = palette.accent, fontFamily = fontFamily, fontSize = 15.sp)
        }
        return
    }
    val bookContent = content ?: return
    val blocks = remember(bookContent, chapter, settings.showSectionHeadings) {
        bookContent.blocksForChapter(chapter).filter { b ->
            if (b.isParallelRef == 1) false
            else if (b.isHeading == 1 && !settings.showSectionHeadings) false
            else true
        }
    }

    // Paginated chunking (when ReadingMode.PAGINATED is active)
    val pageChunks = remember(blocks, settings.fontSizeSp) {
        val blocksPerPage = when {
            settings.fontSizeSp >= 26f -> 5
            settings.fontSizeSp >= 21f -> 7
            else -> 10
        }
        blocks.chunked(blocksPerPage).ifEmpty { listOf(emptyList()) }
    }
    var pageIndex by remember(bookContent.book.id, chapter) { mutableStateOf(0) }
    val safePageIndex = pageIndex.coerceIn(0, pageChunks.lastIndex)
    val displayedBlocks = if (settings.readingMode == ReadingMode.PAGINATED) pageChunks[safePageIndex] else blocks

    val listState = rememberLazyListState()
    LaunchedEffect(bookContent.book.id, chapter, focusedVerse) {
        if (focusedVerse != null) {
            val idx = blocks.indexOfFirst { b ->
                bookContent.segmentsByBlock[b.id]?.any { it.verseNumber == focusedVerse } == true
            }
            if (idx >= 0) {
                if (settings.readingMode == ReadingMode.PAGINATED) {
                    val blocksPerPage = pageChunks.firstOrNull()?.size?.coerceAtLeast(1) ?: 10
                    pageIndex = (idx / blocksPerPage).coerceIn(0, pageChunks.lastIndex)
                } else {
                    listState.scrollToItem(idx)
                }
            }
        } else {
            pageIndex = 0
            listState.scrollToItem(0)
        }
    }

    val highlightsByVerse = remember(archive.highlights, bookContent.book.id, chapter) {
        archive.highlights
            .filter { it.bookId == bookContent.book.id && it.chapterNumber == chapter }
            .associateBy { it.verseNumber }
    }
    val notesByVerse = remember(archive.notes, bookContent.book.id, chapter) {
        archive.notes
            .filter { it.bookId == bookContent.book.id && it.chapterNumber == chapter }
            .associateBy { it.verseNumber }
    }
    val bookmarkedVerses = remember(archive.bookmarks, bookContent.book.id, chapter) {
        archive.bookmarks
            .filter { it.bookId == bookContent.book.id && it.chapterNumber == chapter }
            .map { it.verseNumber }
            .toSet()
    }

    val horizontalMarginDp = (16f + 22f * settings.marginScale).dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 780.dp),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = horizontalMarginDp),
        ) {
            if (settings.readingMode == ReadingMode.SCROLL || safePageIndex == 0) {
                item(key = "chapter_header") {
                    if (chapter == 1) {
                        BookTitleHeader(bookContent.book, palette, fontFamily, settings.fontSizeSp)
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 14.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(
                                text = chapter.toString(),
                                color = palette.accent,
                                fontFamily = fontFamily,
                                fontSize = if (settings.chapterNumeralStyle == ChapterNumeralStyle.DROP) 38.sp else 26.sp,
                                fontWeight = FontWeight.Normal,
                            )
                            Spacer(Modifier.padding(horizontal = 6.dp))
                            Text(
                                text = bookContent.book.name,
                                color = palette.inkSecondary,
                                fontFamily = fontFamily,
                                fontSize = 14.sp,
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }

            items(displayedBlocks, key = { it.id }) { block ->
                ScriptureBlockView(
                    palette = palette,
                    fontFamily = fontFamily,
                    block = block,
                    bookContent = bookContent,
                    settings = settings,
                    focusedVerse = focusedVerse,
                    highlightsByVerse = highlightsByVerse,
                    notesByVerse = notesByVerse,
                    onSelectVerse = onSelectVerse,
                )
            }

            item(key = "chapter_footer") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (settings.readingMode == ReadingMode.PAGINATED) {
                        EditorialButton(palette, "← Prev Page", fontFamily) {
                            if (safePageIndex > 0) pageIndex = safePageIndex - 1 else onPrevChapter()
                        }
                        Text(
                            text = "Page ${safePageIndex + 1} / ${pageChunks.size}",
                            color = palette.inkMuted,
                            fontFamily = fontFamily,
                            fontSize = 12.sp,
                        )
                        EditorialButton(palette, "Next Page →", fontFamily) {
                            if (safePageIndex < pageChunks.lastIndex) pageIndex = safePageIndex + 1 else onNextChapter()
                        }
                    } else {
                        EditorialButton(palette, "← Previous Chapter", fontFamily, onClick = onPrevChapter)
                        EditorialButton(palette, "Next Chapter →", fontFamily, onClick = onNextChapter)
                    }
                }
            }
        }

        if (focusedVerse != null) {
            val v = focusedVerse
            val snippet = remember(bookContent, chapter, v) { bookContent.verseText(chapter, v) }
            val existingNote = notesByVerse[v]?.body.orEmpty()
            val isBookmarked = v in bookmarkedVerses
            val verseFootnotes = bookContent.footnotesByVerse[chapter to v].orEmpty()
            val verseCrossRefs = bookContent.crossRefsByVerse[chapter to v].orEmpty()
            var crossRefPreviews by remember(bookContent.book.id, chapter, v) { mutableStateOf<List<CrossRefPreview>>(emptyList()) }

            LaunchedEffect(bookContent.book.id, chapter, v) {
                crossRefPreviews = runCatching { repo.getCrossRefPreviews(verseCrossRefs.take(5)) }.getOrDefault(emptyList())
            }

            VerseStudyBar(
                palette = palette,
                fontFamily = fontFamily,
                reference = "${bookContent.book.shortName} $chapter:$v",
                currentHighlightKey = highlightsByVerse[v]?.colorKey,
                highlightStyleKey = settings.lastHighlightStyle,
                isBookmarked = isBookmarked,
                existingNote = existingNote,
                footnotes = verseFootnotes.map { it.bodyPlain },
                crossRefPreviews = crossRefPreviews,
                onHighlight = { key -> onToggleHighlight(v, key, settings.lastHighlightStyle, snippet) },
                onToggleHighlightStyle = {
                    val next = if (settings.lastHighlightStyle == "WASH") "UNDERLINE" else "WASH"
                    onUpdateHighlightStyle(next)
                },
                onCopy = { onCopyVerse(v, snippet) },
                onToggleBookmark = { onToggleBookmark(v) },
                onSaveNote = { body -> onSaveNote(v, body) },
                onJumpToRef = { bId, ch, tv -> onJumpTo(bId, ch, tv) },
                onDismiss = { onSelectVerse(v) },
            )
        }
    }
}

@Composable
private fun ScriptureBlockView(
    palette: BsbPalette,
    fontFamily: FontFamily,
    block: BlockEntity,
    bookContent: BookContent,
    settings: ReaderSettings,
    focusedVerse: Int?,
    highlightsByVerse: Map<Int, HighlightItem>,
    notesByVerse: Map<Int, MarginNoteItem>,
    onSelectVerse: (Int) -> Unit,
) {
    if (block.style == "b") {
        Spacer(Modifier.height(12.dp))
        return
    }
    if (block.isHeading == 1) {
        Text(
            text = block.text,
            color = palette.inkSecondary,
            fontFamily = fontFamily,
            fontSize = (settings.fontSizeSp * 0.95f).sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
        )
        return
    }

    val startIndent = when (block.style) {
        "q1", "li1" -> 20.dp
        "q2", "li2" -> 38.dp
        "qr" -> 48.dp
        else -> 0.dp
    }
    val bottomPad = when (block.style) {
        "q1", "q2", "qr", "li1", "li2" -> 3.dp
        else -> 12.dp
    }
    val isItalicBlock = block.style == "d" || block.style == "qa"
    val isPoetry = block.style in setOf("q1", "q2", "qr", "li1", "li2")

    val segments = bookContent.segmentsByBlock[block.id].orEmpty()
    val spans = bookContent.spansByBlock[block.id].orEmpty()
    val primaryVerse = block.startVerse ?: segments.firstOrNull()?.verseNumber

    val annotated = remember(block, segments, spans, settings, focusedVerse, highlightsByVerse, palette) {
        buildAnnotatedString {
            val raw = block.text
            if (segments.isEmpty()) {
                append(raw)
                return@buildAnnotatedString
            }
            var cursor = 0
            for (seg in segments) {
                val sStart = seg.startChar.coerceIn(0, raw.length)
                val sEnd = seg.endChar.coerceIn(sStart, raw.length)
                if (sStart > cursor) append(raw.substring(cursor, sStart))
                if (settings.showVerseNumbers && seg.segmentIndex == 0) {
                    withStyle(
                        SpanStyle(
                            color = palette.inkMuted,
                            fontSize = (settings.fontSizeSp * 0.65f).sp,
                            baselineShift = BaselineShift.Superscript,
                        )
                    ) {
                        append("${seg.verseNumber}\u00A0")
                    }
                }
                val hl = highlightsByVerse[seg.verseNumber]
                val segBg = when {
                    focusedVerse == seg.verseNumber -> palette.selectionBg
                    hl != null && hl.styleKey == "WASH" -> palette.highlightFor(hl.colorKey).wash
                    else -> Color.Transparent
                }
                val segDeco = if (hl != null && hl.styleKey == "UNDERLINE") TextDecoration.Underline else TextDecoration.None
                val baseStart = length
                withStyle(SpanStyle(background = segBg, textDecoration = segDeco)) {
                    append(raw.substring(sStart, sEnd))
                }
                for (sp in spans) {
                    val ovStart = maxOf(sp.startChar, sStart)
                    val ovEnd = minOf(sp.endChar, sEnd)
                    if (ovEnd > ovStart) {
                        val relStart = baseStart + (ovStart - sStart)
                        val relEnd = baseStart + (ovEnd - sStart)
                        when (sp.style) {
                            "wj" -> if (settings.redLetterEnabled) {
                                addStyle(SpanStyle(color = palette.accent), relStart, relEnd)
                            }
                            "nd" -> addStyle(SpanStyle(fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp), relStart, relEnd)
                        }
                    }
                }
                cursor = sEnd
            }
            if (cursor < raw.length) append(raw.substring(cursor))
        }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(start = startIndent, bottom = bottomPad)) {
        Text(
            text = annotated,
            color = palette.ink,
            fontFamily = fontFamily,
            fontStyle = if (isItalicBlock) FontStyle.Italic else FontStyle.Normal,
            fontSize = settings.fontSizeSp.sp,
            lineHeight = (settings.fontSizeSp * settings.lineHeightMultiplier).sp,
            textAlign = if (settings.justifyText && !isPoetry) TextAlign.Justify else TextAlign.Start,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = primaryVerse != null) {
                    primaryVerse?.let { onSelectVerse(it) }
                },
        )

        // Inline collapsible margin note indicator below annotated verses
        val blockNotes = segments.mapNotNull { notesByVerse[it.verseNumber] }.distinctBy { it.verseId }
        blockNotes.forEach { note ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .border(1.dp, palette.hairline, SquareShape)
                    .background(palette.surfaceSubtle, SquareShape)
                    .clickable { onSelectVerse(note.verseNumber) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "Note (${note.chapterNumber}:${note.verseNumber}): ${note.body}",
                    color = palette.inkSecondary,
                    fontFamily = fontFamily,
                    fontSize = 12.5.sp,
                    fontStyle = FontStyle.Italic,
                )
            }
        }
    }
}

@Composable
private fun VerseStudyBar(
    palette: BsbPalette,
    fontFamily: FontFamily,
    reference: String,
    currentHighlightKey: String?,
    highlightStyleKey: String,
    isBookmarked: Boolean,
    existingNote: String,
    footnotes: List<String>,
    crossRefPreviews: List<CrossRefPreview>,
    onHighlight: (String) -> Unit,
    onToggleHighlightStyle: () -> Unit,
    onCopy: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSaveNote: (String) -> Unit,
    onJumpToRef: (Int, Int, Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var editingNote by remember(reference) { mutableStateOf(false) }
    var noteDraft by remember(reference, existingNote) { mutableStateOf(existingNote) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surface)
            .border(1.dp, palette.hairline, SquareShape)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(reference, color = palette.ink, fontFamily = fontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                palette.highlights.values.forEach { pigment ->
                    val selected = currentHighlightKey == pigment.key
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .background(pigment.swatch, SquareShape)
                            .border(if (selected) 2.dp else 1.dp, if (selected) palette.ink else palette.hairline, SquareShape)
                            .clickable { onHighlight(pigment.key) },
                    )
                }
                EditorialButton(palette, if (highlightStyleKey == "WASH") "Wash" else "Line", fontFamily, onClick = onToggleHighlightStyle)
                EditorialButton(palette, "Copy", fontFamily, onClick = onCopy)
                EditorialButton(palette, if (isBookmarked) "Saved" else "Save", fontFamily, selected = isBookmarked, onClick = onToggleBookmark)
                EditorialButton(palette, "Note", fontFamily, selected = editingNote) { editingNote = !editingNote }
                EditorialButton(palette, "Done", fontFamily, onClick = onDismiss)
            }
        }

        if (editingNote) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = noteDraft,
                onValueChange = { noteDraft = it },
                placeholder = { Text("Write a margin note…", color = palette.inkMuted, fontFamily = fontFamily) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.ink,
                    unfocusedTextColor = palette.ink,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairline,
                ),
            )
            Spacer(Modifier.height(8.dp))
            EditorialButton(palette, "Save Note", fontFamily) {
                onSaveNote(noteDraft)
                editingNote = false
            }
        }

        if (footnotes.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            footnotes.take(3).forEach { fn ->
                Text("• $fn", color = palette.inkSecondary, fontFamily = fontFamily, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }

        if (crossRefPreviews.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            crossRefPreviews.take(3).forEach { preview ->
                val xref = preview.crossRef
                val targetBookId = xref.targetBookId ?: return@forEach
                val targetCh = xref.targetStartChapter ?: return@forEach
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .border(1.dp, palette.hairline, SquareShape)
                        .background(palette.paper, SquareShape)
                        .clickable { onJumpToRef(targetBookId, targetCh, xref.targetStartVerse) }
                        .padding(8.dp),
                ) {
                    Text(xref.displayText, color = palette.accent, fontFamily = fontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (preview.previewText.isNotBlank()) {
                        Text(preview.previewText, color = palette.inkSecondary, fontFamily = fontFamily, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
