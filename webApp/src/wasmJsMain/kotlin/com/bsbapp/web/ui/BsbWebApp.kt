package com.bsbapp.web.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsbapp.web.data.BlockEntity
import com.bsbapp.web.data.BookContent
import com.bsbapp.web.data.BookEntity
import com.bsbapp.web.data.CanonOrder
import com.bsbapp.web.data.ReaderSettings
import com.bsbapp.web.data.ReadingTheme
import com.bsbapp.web.data.SearchResultItem
import com.bsbapp.web.data.SearchScopeFilter
import com.bsbapp.web.data.VerseId
import com.bsbapp.web.data.WebBibleRepository
import com.bsbapp.web.data.WebUserArchive
import com.bsbapp.web.data.WebUserStore
import com.bsbapp.web.theme.BsbPalette
import com.bsbapp.web.theme.BsbWebTheme
import com.bsbapp.web.theme.EditorialIcons
import com.bsbapp.web.theme.LocalBsbPalette
import kotlinx.coroutines.launch

private enum class WebTab(val label: String) {
    READER("Read"),
    PICKER("Books"),
    SEARCH("Search"),
    LIBRARY("Archive"),
    SETTINGS("Settings"),
}

private val SquareShape = RoundedCornerShape(2.dp)

@Composable
fun BsbWebApp(
    repo: WebBibleRepository = remember { WebBibleRepository() },
    userStore: WebUserStore = remember { WebUserStore() },
) {
    val archive by userStore.archive.collectAsState()
    val settings = archive.settings
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(WebTab.READER) }
    var books by remember { mutableStateOf<List<BookEntity>>(emptyList()) }
    var currentBookId by remember { mutableStateOf(settings.lastRead.bookId) }
    var currentChapter by remember { mutableStateOf(settings.lastRead.chapterNumber) }
    var focusedVerse by remember { mutableStateOf<Int?>(null) }
    var bookContent by remember { mutableStateOf<BookContent?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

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
                userStore.saveLastRead(loaded.book.id, loaded.book.name, clamped, focusedVerse ?: 1)
                isLoading = false
            }
            .onFailure {
                errorMessage = it.message ?: "Failed to load book"
                isLoading = false
            }
    }

    fun navigateTo(bookId: Int, chapter: Int, verse: Int? = null) {
        currentBookId = bookId
        currentChapter = chapter.coerceAtLeast(1)
        focusedVerse = verse
        activeTab = WebTab.READER
        books.firstOrNull { it.id == bookId }?.let { b ->
            userStore.saveLastRead(b.id, b.name, currentChapter, verse ?: 1)
        }
    }

    fun stepChapter(delta: Int) {
        val content = bookContent ?: return
        val nextCh = currentChapter + delta
        if (nextCh in 1..content.book.chapterCount) {
            currentChapter = nextCh
            focusedVerse = null
            userStore.saveLastRead(content.book.id, content.book.name, nextCh, 1)
        } else if (delta > 0 && books.isNotEmpty()) {
            val idx = books.indexOfFirst { it.id == content.book.id }
            if (idx >= 0 && idx + 1 < books.size) {
                val nextBook = books[idx + 1]
                navigateTo(nextBook.id, 1, null)
            }
        } else if (delta < 0 && books.isNotEmpty()) {
            val idx = books.indexOfFirst { it.id == content.book.id }
            if (idx > 0) {
                val prevBook = books[idx - 1]
                navigateTo(prevBook.id, prevBook.chapterCount, null)
            }
        }
    }

    BsbWebTheme(theme = settings.theme) {
        val palette = LocalBsbPalette.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.paper),
        ) {
            if (activeTab == WebTab.READER) {
                // Quiet editorial running margin header (matches Android UnifiedReaderHeader)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (currentChapter == 1) "" else (bookContent?.book?.name ?: "").uppercase(),
                        color = palette.inkMuted,
                        fontFamily = FontFamily.Serif,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.14.em,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = bookContent?.let { "${it.book.shortName} $currentChapter" } ?: "",
                        color = palette.inkMuted,
                        fontFamily = FontFamily.Serif,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.08.em,
                    )
                }
            } else {
                // Clean editorial screen header with back-to-reader action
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
                            .clickable { activeTab = WebTab.READER }
                            .padding(6.dp),
                    ) {
                        Icon(
                            imageVector = EditorialIcons.ArrowBack,
                            contentDescription = "Back to reader",
                            tint = palette.ink,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = when (activeTab) {
                            WebTab.PICKER -> "Books & Chapters"
                            WebTab.SEARCH -> "Search Scripture"
                            WebTab.LIBRARY -> "Study Archive"
                            WebTab.SETTINGS -> "Display & Settings"
                            WebTab.READER -> ""
                        },
                        color = palette.ink,
                        fontFamily = FontFamily.Serif,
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
                when (activeTab) {
                    WebTab.READER -> ReaderView(
                        palette = palette,
                        content = bookContent,
                        chapter = currentChapter,
                        focusedVerse = focusedVerse,
                        settings = settings,
                        archive = archive,
                        isLoading = isLoading,
                        errorMessage = errorMessage,
                        onPrevChapter = { stepChapter(-1) },
                        onNextChapter = { stepChapter(1) },
                        onSelectVerse = { v -> focusedVerse = if (focusedVerse == v) null else v },
                        onToggleHighlight = { v, colorKey, snippet ->
                            val b = bookContent?.book ?: return@ReaderView
                            userStore.toggleHighlight(b.id, b.name, currentChapter, v, colorKey, snippet)
                        },
                        onSaveNote = { v, body ->
                            val b = bookContent?.book ?: return@ReaderView
                            userStore.saveNote(b.id, b.name, currentChapter, v, body)
                        },
                        onToggleBookmark = { v ->
                            val b = bookContent?.book ?: return@ReaderView
                            userStore.toggleBookmark(b.id, b.name, currentChapter, v)
                        },
                        onJumpTo = { bId, ch, v -> navigateTo(bId, ch, v) },
                    )

                    WebTab.PICKER -> PickerView(
                        palette = palette,
                        books = books,
                        currentBookId = currentBookId,
                        currentChapter = currentChapter,
                        onQuickJump = { query ->
                            scope.launch {
                                repo.parseReference(query)?.let { (bId, ch, v) ->
                                    navigateTo(bId, ch, v)
                                }
                            }
                        },
                        onSelectChapter = { bId, ch -> navigateTo(bId, ch, null) },
                    )

                    WebTab.SEARCH -> SearchView(
                        palette = palette,
                        repo = repo,
                        onOpenResult = { hit -> navigateTo(hit.bookId, hit.chapterNumber, hit.verseNumber) },
                    )

                    WebTab.LIBRARY -> LibraryView(
                        palette = palette,
                        archive = archive,
                        onJumpTo = { bId, ch, v -> navigateTo(bId, ch, v) },
                        onRemoveHighlight = { userStore.removeHighlight(it) },
                    )

                    WebTab.SETTINGS -> SettingsView(
                        palette = palette,
                        settings = settings,
                        onUpdate = { userStore.updateSettings(it) },
                    )
                }
            }

            // Bottom editorial dock (matches Android ReaderBottomDock)
            if (activeTab == WebTab.READER) {
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    WebDockButton(
                        palette = palette,
                        icon = EditorialIcons.BookOpen,
                        label = bookContent?.let { "${it.book.name} $currentChapter" } ?: "Books",
                        onClick = { activeTab = WebTab.PICKER },
                        modifier = Modifier.weight(1.35f),
                    )
                    WebDockButton(
                        palette = palette,
                        icon = EditorialIcons.Bookmark,
                        label = "Archive",
                        onClick = { activeTab = WebTab.LIBRARY },
                        modifier = Modifier.weight(1f),
                    )
                    WebDockButton(
                        palette = palette,
                        icon = EditorialIcons.Search,
                        label = "Search",
                        onClick = { activeTab = WebTab.SEARCH },
                        modifier = Modifier.weight(1f),
                    )
                    WebDockButton(
                        palette = palette,
                        icon = EditorialIcons.TypographyAa,
                        label = "Display",
                        onClick = { activeTab = WebTab.SETTINGS },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun WebDockButton(
    palette: BsbPalette,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = palette.ink,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = palette.inkSecondary,
            fontFamily = FontFamily.Serif,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ReaderView(
    palette: BsbPalette,
    content: BookContent?,
    chapter: Int,
    focusedVerse: Int?,
    settings: ReaderSettings,
    archive: WebUserArchive,
    isLoading: Boolean,
    errorMessage: String?,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSelectVerse: (Int) -> Unit,
    onToggleHighlight: (Int, String, String) -> Unit,
    onSaveNote: (Int, String) -> Unit,
    onToggleBookmark: (Int) -> Unit,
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
            Text(text = errorMessage, color = palette.accent, fontSize = 15.sp)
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
    val listState = rememberLazyListState()
    LaunchedEffect(bookContent.book.id, chapter, focusedVerse) {
        if (focusedVerse != null) {
            val idx = blocks.indexOfFirst { b ->
                bookContent.segmentsByBlock[b.id]?.any { it.verseNumber == focusedVerse } == true
            }
            if (idx >= 0) listState.scrollToItem(idx)
            else listState.scrollToItem(0)
        } else {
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            item(key = "chapter_header") {
                Column(modifier = Modifier.padding(top = 28.dp, bottom = 18.dp)) {
                    if (chapter == 1) {
                        Text(
                            text = bookContent.book.mt1.ifBlank { bookContent.book.name }.uppercase(),
                            color = palette.inkSecondary,
                            fontFamily = FontFamily.Serif,
                            fontSize = 13.sp,
                            letterSpacing = 2.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(
                        text = "${bookContent.book.name} $chapter",
                        color = palette.ink,
                        fontFamily = FontFamily.Serif,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Normal,
                    )
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                }
            }

            items(blocks, key = { it.id }) { block ->
                ScriptureBlockView(
                    palette = palette,
                    block = block,
                    bookContent = bookContent,
                    settings = settings,
                    focusedVerse = focusedVerse,
                    highlightsByVerse = highlightsByVerse.mapValues { it.value.colorKey },
                    onSelectVerse = onSelectVerse,
                )
            }

            item(key = "chapter_footer") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    EditorialButton(palette, "← Previous Chapter", onPrevChapter)
                    EditorialButton(palette, "Next Chapter →", onNextChapter)
                }
            }
        }

        // Bottom verse action panel when a verse is selected
        if (focusedVerse != null) {
            val v = focusedVerse
            val snippet = remember(bookContent, chapter, v) { bookContent.verseText(chapter, v) }
            val existingNote = notesByVerse[v]?.body.orEmpty()
            val isBookmarked = v in bookmarkedVerses
            val verseFootnotes = bookContent.footnotesByVerse[chapter to v].orEmpty()
            val verseCrossRefs = bookContent.crossRefsByVerse[chapter to v].orEmpty()

            VerseStudyBar(
                palette = palette,
                reference = "${bookContent.book.shortName} $chapter:$v",
                currentHighlightKey = highlightsByVerse[v]?.colorKey,
                isBookmarked = isBookmarked,
                existingNote = existingNote,
                footnotes = verseFootnotes.map { it.bodyPlain },
                crossRefs = verseCrossRefs.filter { it.targetBookId != null && it.targetStartChapter != null }
                    .map { Triple(it.displayText, it.targetBookId!!, Pair(it.targetStartChapter!!, it.targetStartVerse)) },
                onHighlight = { key -> onToggleHighlight(v, key, snippet) },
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
    block: BlockEntity,
    bookContent: BookContent,
    settings: ReaderSettings,
    focusedVerse: Int?,
    highlightsByVerse: Map<Int, String>,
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
            fontFamily = FontFamily.Serif,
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
                if (sStart > cursor) {
                    append(raw.substring(cursor, sStart))
                }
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
                val segBg = when {
                    focusedVerse == seg.verseNumber -> palette.selectionBg
                    highlightsByVerse[seg.verseNumber] != null -> palette.highlightFor(highlightsByVerse[seg.verseNumber]!!).wash
                    else -> Color.Transparent
                }
                val baseStart = length
                withStyle(SpanStyle(background = segBg)) {
                    append(raw.substring(sStart, sEnd))
                }
                // Apply inline spans (wj red-letter, nd divine name)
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
                            "nd" -> addStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.6.sp,
                                ),
                                relStart,
                                relEnd,
                            )
                        }
                    }
                }
                cursor = sEnd
            }
            if (cursor < raw.length) {
                append(raw.substring(cursor))
            }
        }
    }

    Text(
        text = annotated,
        color = palette.ink,
        fontFamily = FontFamily.Serif,
        fontStyle = if (isItalicBlock) FontStyle.Italic else FontStyle.Normal,
        fontSize = settings.fontSizeSp.sp,
        lineHeight = (settings.fontSizeSp * settings.lineHeightMultiplier).sp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = primaryVerse != null) {
                primaryVerse?.let { onSelectVerse(it) }
            }
            .padding(start = startIndent, bottom = bottomPad),
    )
}

@Composable
private fun VerseStudyBar(
    palette: BsbPalette,
    reference: String,
    currentHighlightKey: String?,
    isBookmarked: Boolean,
    existingNote: String,
    footnotes: List<String>,
    crossRefs: List<Triple<String, Int, Pair<Int, Int?>>>,
    onHighlight: (String) -> Unit,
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
            Text(
                text = reference,
                color = palette.ink,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                palette.highlights.values.forEach { pigment ->
                    val selected = currentHighlightKey == pigment.key
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .background(pigment.swatch, SquareShape)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) palette.ink else palette.hairline,
                                shape = SquareShape,
                            )
                            .clickable { onHighlight(pigment.key) },
                    )
                }
                EditorialButton(palette, if (isBookmarked) "Bookmarked" else "Bookmark", onToggleBookmark)
                EditorialButton(palette, if (editingNote) "Close Note" else "Note", { editingNote = !editingNote })
                EditorialButton(palette, "Done", onDismiss)
            }
        }

        if (editingNote) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = noteDraft,
                onValueChange = { noteDraft = it },
                placeholder = { Text("Write a margin note…", color = palette.inkMuted) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.ink,
                    unfocusedTextColor = palette.ink,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairline,
                ),
            )
            Spacer(Modifier.height(8.dp))
            EditorialButton(palette, "Save Note") {
                onSaveNote(noteDraft)
                editingNote = false
            }
        } else if (existingNote.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Note: $existingNote",
                color = palette.inkSecondary,
                fontSize = 13.sp,
                fontStyle = FontStyle.Italic,
            )
        }

        if (footnotes.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            footnotes.take(3).forEach { fn ->
                Text(
                    text = "• $fn",
                    color = palette.inkSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }

        if (crossRefs.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                crossRefs.take(5).forEach { (label, bId, chV) ->
                    EditorialButton(palette, label) {
                        onJumpToRef(bId, chV.first, chV.second)
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerView(
    palette: BsbPalette,
    books: List<BookEntity>,
    currentBookId: Int,
    currentChapter: Int,
    onQuickJump: (String) -> Unit,
    onSelectChapter: (Int, Int) -> Unit,
) {
    var quickInput by remember { mutableStateOf("") }
    var selectedBook by remember(books, currentBookId) {
        mutableStateOf(books.firstOrNull { it.id == currentBookId })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 860.dp)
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
                placeholder = { Text("Jump to reference (e.g. John 3:16, Ps 23)", color = palette.inkMuted) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.ink,
                    unfocusedTextColor = palette.ink,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairline,
                ),
            )
            EditorialButton(palette, "Go") { onQuickJump(quickInput) }
        }

        Spacer(Modifier.height(16.dp))

        Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, palette.hairline, SquareShape),
            ) {
                items(books, key = { it.id }) { book ->
                    val isSel = selectedBook?.id == book.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isSel) palette.accentSubtle else Color.Transparent)
                            .clickable { selectedBook = book }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = book.name,
                            color = if (isSel) palette.accent else palette.ink,
                            fontFamily = FontFamily.Serif,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 15.sp,
                        )
                        Text(
                            text = "${book.chapterCount} ch",
                            color = palette.inkMuted,
                            fontSize = 12.sp,
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = palette.hairline)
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
                    Text(
                        text = b.name,
                        color = palette.ink,
                        fontFamily = FontFamily.Serif,
                        fontSize = 20.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    val chapters = (1..b.chapterCount).toList()
                    chapters.chunked(6).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { ch ->
                                val isCur = b.id == currentBookId && ch == currentChapter
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(1.dp, if (isCur) palette.accent else palette.hairline, SquareShape)
                                        .background(if (isCur) palette.accentSubtle else palette.surfaceSubtle, SquareShape)
                                        .clickable { onSelectChapter(b.id, ch) }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = ch.toString(),
                                        color = if (isCur) palette.accent else palette.ink,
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

@Composable
private fun SearchView(
    palette: BsbPalette,
    repo: WebBibleRepository,
    onOpenResult: (SearchResultItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SearchScopeFilter.ALL) }
    var caseSensitive by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<SearchResultItem>>(emptyList()) }

    fun runSearch() {
        scope.launch {
            searching = true
            results = runCatching {
                repo.search(rawQuery = query, scope = filter, caseSensitive = caseSensitive)
            }.getOrDefault(emptyList())
            searching = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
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
                placeholder = { Text("Search scripture (use \"quotes\" for phrases)…", color = palette.inkMuted) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.ink,
                    unfocusedTextColor = palette.ink,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairline,
                ),
            )
            EditorialButton(palette, "Search") { runSearch() }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SearchScopeFilter.entries.forEach { sf ->
                val sel = filter == sf
                Box(
                    modifier = Modifier
                        .border(1.dp, if (sel) palette.accent else palette.hairline, SquareShape)
                        .background(if (sel) palette.accentSubtle else Color.Transparent, SquareShape)
                        .clickable {
                            filter = sf
                            if (query.isNotBlank()) runSearch()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(sf.label, color = if (sel) palette.accent else palette.inkSecondary, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .border(1.dp, if (caseSensitive) palette.accent else palette.hairline, SquareShape)
                    .background(if (caseSensitive) palette.accentSubtle else Color.Transparent, SquareShape)
                    .clickable {
                        caseSensitive = !caseSensitive
                        if (query.isNotBlank()) runSearch()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text("Match Case", color = if (caseSensitive) palette.accent else palette.inkSecondary, fontSize = 13.sp)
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
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.text,
                            color = palette.ink,
                            fontFamily = FontFamily.Serif,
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

@Composable
private fun LibraryView(
    palette: BsbPalette,
    archive: WebUserArchive,
    onJumpTo: (Int, Int, Int?) -> Unit,
    onRemoveHighlight: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text("Bookmarks (${archive.bookmarks.size})", color = palette.ink, fontFamily = FontFamily.Serif, fontSize = 18.sp)
        Spacer(Modifier.height(8.dp))
        if (archive.bookmarks.isEmpty()) {
            Text("No bookmarks yet. Click any verse in the reader to bookmark it.", color = palette.inkMuted, fontSize = 13.sp)
        } else {
            archive.bookmarks.forEach { bm ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onJumpTo(bm.bookId, bm.chapterNumber, bm.verseNumber) }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(bm.label, color = palette.accent, fontFamily = FontFamily.Serif, fontSize = 15.sp)
                    Text("Open →", color = palette.inkMuted, fontSize = 13.sp)
                }
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
            }
        }

        Spacer(Modifier.height(24.dp))
        Text("Highlights (${archive.highlights.size})", color = palette.ink, fontFamily = FontFamily.Serif, fontSize = 18.sp)
        Spacer(Modifier.height(8.dp))
        if (archive.highlights.isEmpty()) {
            Text("No highlights yet.", color = palette.inkMuted, fontSize = 13.sp)
        } else {
            archive.highlights.forEach { hl ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onJumpTo(hl.bookId, hl.chapterNumber, hl.verseNumber) }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${hl.bookName} ${hl.chapterNumber}:${hl.verseNumber}",
                            color = palette.highlightFor(hl.colorKey).pen,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                        Text(hl.snippet, color = palette.inkSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    EditorialButton(palette, "Remove") { onRemoveHighlight(hl.verseId) }
                }
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
            }
        }

        Spacer(Modifier.height(24.dp))
        Text("Margin Notes (${archive.notes.size})", color = palette.ink, fontFamily = FontFamily.Serif, fontSize = 18.sp)
        Spacer(Modifier.height(8.dp))
        if (archive.notes.isEmpty()) {
            Text("No margin notes yet.", color = palette.inkMuted, fontSize = 13.sp)
        } else {
            archive.notes.forEach { note ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onJumpTo(note.bookId, note.chapterNumber, note.verseNumber) }
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        "${note.bookName} ${note.chapterNumber}:${note.verseNumber}",
                        color = palette.accent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                    Text(note.body, color = palette.ink, fontSize = 14.sp)
                }
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
            }
        }
    }
}

@Composable
private fun SettingsView(
    palette: BsbPalette,
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Paper Palette", color = palette.ink, fontFamily = FontFamily.Serif, fontSize = 18.sp)
        ReadingTheme.entries.chunked(4).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    val sel = settings.theme == t
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, if (sel) palette.accent else palette.hairline, SquareShape)
                            .background(if (sel) palette.accentSubtle else palette.surfaceSubtle, SquareShape)
                            .clickable { onUpdate { it.copy(theme = t) } }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t.shortLabel, color = if (sel) palette.accent else palette.ink, fontSize = 13.sp)
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = palette.hairline)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Font Size (${settings.fontSizeSp.toInt()} sp)", color = palette.ink, fontSize = 15.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorialButton(palette, "A−") {
                    onUpdate { it.copy(fontSizeSp = (it.fontSizeSp - 1f).coerceIn(13f, 32f)) }
                }
                EditorialButton(palette, "A+") {
                    onUpdate { it.copy(fontSizeSp = (it.fontSizeSp + 1f).coerceIn(13f, 32f)) }
                }
            }
        }

        SettingToggleRow(palette, "Words of Jesus in Red", settings.redLetterEnabled) { v ->
            onUpdate { it.copy(redLetterEnabled = v) }
        }
        SettingToggleRow(palette, "Show Verse Numbers", settings.showVerseNumbers) { v ->
            onUpdate { it.copy(showVerseNumbers = v) }
        }
        SettingToggleRow(palette, "Show Section Headings", settings.showSectionHeadings) { v ->
            onUpdate { it.copy(showSectionHeadings = v) }
        }

        HorizontalDivider(thickness = 1.dp, color = palette.hairline)
        Text("Canonical Order", color = palette.ink, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CanonOrder.entries.forEach { order ->
                val sel = settings.canonOrder == order
                Box(
                    modifier = Modifier
                        .border(1.dp, if (sel) palette.accent else palette.hairline, SquareShape)
                        .background(if (sel) palette.accentSubtle else Color.Transparent, SquareShape)
                        .clickable { onUpdate { it.copy(canonOrder = order) } }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(order.label, color = if (sel) palette.accent else palette.inkSecondary, fontSize = 13.sp)
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = palette.hairline)
        Text(
            text = "Berean Standard Bible (BSB) — CC0 Public Domain. Running on Kotlin/Compose Multiplatform (Wasm) at bible.mybuggy.dev.",
            color = palette.inkMuted,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun SettingToggleRow(
    palette: BsbPalette,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = palette.ink, fontSize = 15.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun EditorialButton(
    palette: BsbPalette,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .border(1.dp, palette.hairline, SquareShape)
            .background(palette.surfaceSubtle, SquareShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(label, color = palette.ink, fontSize = 13.sp)
    }
}
