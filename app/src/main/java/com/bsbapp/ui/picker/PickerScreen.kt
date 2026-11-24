package com.bsbapp.ui.picker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.ChapterEntity
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.user.BookProgressEntity
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import org.koin.androidx.compose.koinViewModel

@Composable
fun PickerScreen(
    currentBookId: Int,
    currentChapter: Int,
    fontChoice: FontChoice,
    onNavigateToPassage: (bookId: Int, chapter: Int, verse: Int) -> Unit,
    onClose: () -> Unit,
    viewModel: PickerViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)

    fun navigateAndReset(bookId: Int, chapter: Int, verse: Int) {
        viewModel.onQuickRefChanged("")
        viewModel.clearSelectedBook()
        onNavigateToPassage(bookId, chapter, verse)
    }

    fun closeAndReset() {
        viewModel.onQuickRefChanged("")
        viewModel.clearSelectedBook()
        onClose()
    }

    // Item 5: System Back steps cleanly through Verse Grid -> Chapter Grid -> Book List before closing Picker
    BackHandler(enabled = state.selectedBook != null || state.selectedChapterForVerses != null) {
        when {
            state.selectedChapterForVerses != null -> viewModel.clearSelectedChapter()
            state.selectedBook != null -> viewModel.clearSelectedBook()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Flat editorial top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(palette.surface)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clickable {
                            when {
                                state.selectedChapterForVerses != null -> viewModel.clearSelectedChapter()
                                state.selectedBook != null -> viewModel.clearSelectedBook()
                                else -> closeAndReset()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.selectedBook != null) EditorialIcons.ArrowBack else EditorialIcons.Close,
                        contentDescription = "Back",
                        tint = palette.ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
                val titleText = when {
                    state.selectedBook != null && state.selectedChapterForVerses != null ->
                        "${state.selectedBook!!.name} ${state.selectedChapterForVerses!!.chapterNumber}"
                    state.selectedBook != null -> state.selectedBook!!.name
                    else -> "Books & Passages"
                }
                BasicText(
                    text = titleText,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.ink,
                    ),
                )
            }

            if (state.selectedBook == null) {
                Row(
                    modifier = Modifier.border(1.dp, palette.hairline),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CanonOrder.entries.forEach { order ->
                        val active = state.canonOrder == order
                        BasicText(
                            text = if (order == CanonOrder.PROTESTANT) "Protestant" else "Tanakh",
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 11.5.sp,
                                color = if (active) palette.paper else palette.inkSecondary,
                                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                            ),
                            modifier = Modifier
                                .background(if (active) palette.ink else palette.paper)
                                .clickable { viewModel.toggleCanonOrder(order) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        // Fast Reference Entry bar (Rule 15) — centered to 640dp max measure on wide screens (Refinement 7.4)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surfaceSubtle),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.paper)
                        .border(1.dp, palette.hairline)
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
                        if (state.quickRefInput.isEmpty()) {
                            BasicText(
                                text = "Quick jump (e.g. 1co 13 4, ps 119 105, mt 17:21)…",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, color = palette.inkMuted),
                            )
                        }
                        BasicTextField(
                            value = state.quickRefInput,
                            onValueChange = { viewModel.onQuickRefChanged(it) },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = fontFamily, fontSize = 15.sp, color = palette.ink),
                            cursorBrush = SolidColor(palette.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    state.parsedQuickRef?.let { ref ->
                                        navigateAndReset(ref.book.id, ref.startChapter, ref.startVerse ?: 1)
                                    }
                                }
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.quickRefInput.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clickable { viewModel.onQuickRefChanged("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = EditorialIcons.Close,
                                contentDescription = "Clear filter",
                                tint = palette.inkMuted,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
                state.parsedQuickRef?.let { ref ->
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.accentSubtle)
                            .border(1.dp, palette.accent.copy(alpha = 0.45f))
                            .clickable { navigateAndReset(ref.book.id, ref.startChapter, ref.startVerse ?: 1) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "Jump to ${ref.formatDisplay()}",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.accent),
                        )
                        BasicText(
                            text = "Go →",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, color = palette.accent),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        val selected = state.selectedBook
        val selectedCh = state.selectedChapterForVerses
        Box(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
        ) {
            when {
                selected == null -> {
                    BookListSection(
                        books = state.books,
                        bookProgressById = state.bookProgressById,
                        canonOrder = state.canonOrder,
                        currentBookId = currentBookId,
                        filterQuery = state.quickRefInput,
                        fontFamily = fontFamily,
                        onBookClick = { viewModel.selectBook(it) },
                    )
                }
                selectedCh != null -> {
                    // Optional 3-Step Book -> Chapter -> Verse Grid (Refinement 3)
                    VerseGridView(
                        book = selected,
                        chapter = selectedCh,
                        fontFamily = fontFamily,
                        onSelectVerse = { v -> navigateAndReset(selected.id, selectedCh.chapterNumber, v) },
                    )
                }
                else -> {
                    BookChapterAndPericopeView(
                        book = selected,
                        bookProgress = state.bookProgressById[selected.id],
                        currentBookId = currentBookId,
                        currentChapter = currentChapter,
                        pericopes = state.pericopes,
                        showPericopesTab = state.showPericopesTab,
                        fontFamily = fontFamily,
                        onSwitchTab = { viewModel.setPericopesTab(it) },
                        onContinueProgress = { ch, v -> navigateAndReset(selected.id, ch, v) },
                        onDirectOpenChapter = { ch -> navigateAndReset(selected.id, ch, 1) },
                        onSelectChapterForVerses = { ch -> viewModel.selectChapterForVerseGrid(ch) },
                        onSelectPericope = { ch, v -> navigateAndReset(selected.id, ch, v) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BookListSection(
    books: List<BookEntity>,
    bookProgressById: Map<Int, BookProgressEntity>,
    canonOrder: CanonOrder,
    currentBookId: Int,
    filterQuery: String,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onBookClick: (BookEntity) -> Unit,
) {
    val palette = LocalBsbPalette.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var compactGrid by remember { mutableStateOf(false) }

    // Item 5: Live book-name filtering when typing in the top quick-jump bar
    val trimmedQuery = filterQuery.trim()
    val bookNameQuery = trimmedQuery.replace(Regex("""\s+\d.*$"""), "").trim()
    val filteredBooks = if (bookNameQuery.isNotEmpty()) {
        books.filter { b ->
            b.name.contains(bookNameQuery, ignoreCase = true) ||
                b.shortName.contains(bookNameQuery, ignoreCase = true) ||
                b.code.contains(bookNameQuery, ignoreCase = true)
        }
    } else {
        books
    }

    val grouped: List<Pair<String, List<BookEntity>>> = when (canonOrder) {
        CanonOrder.PROTESTANT -> listOf(
            "OLD TESTAMENT" to filteredBooks.filter { it.testament == "OT" },
            "NEW TESTAMENT" to filteredBooks.filter { it.testament == "NT" },
        )
        CanonOrder.TANAKH -> listOf(
            "TORAH (LAW)" to filteredBooks.filter { it.tanakhSection == "Torah" },
            "NEVI’IM (PROPHETS)" to filteredBooks.filter { it.tanakhSection == "Nevi'im" },
            "KETUVIM (WRITINGS)" to filteredBooks.filter { it.tanakhSection == "Ketuvim" },
            "NEW TESTAMENT" to filteredBooks.filter { it.tanakhSection == "New Testament" },
        )
    }.filter { it.second.isNotEmpty() }

    val sectionHeaderIndex = remember(grouped, compactGrid) {
        val map = LinkedHashMap<String, Int>()
        var idx = 0
        for ((title, list) in grouped) {
            map[title] = idx
            idx += 1 + if (compactGrid) (list.size + 1) / 2 else list.size
        }
        map
    }

    // Item 5: Auto-scroll to currentBookId on launch
    LaunchedEffect(books.size, canonOrder, currentBookId, compactGrid) {
        if (bookNameQuery.isEmpty() && grouped.isNotEmpty()) {
            var flatIdx = 0
            for ((_, list) in grouped) {
                flatIdx++ // section header item
                val hit = list.indexOfFirst { it.id == currentBookId }
                if (hit >= 0) {
                    val rowOffset = if (compactGrid) hit / 2 else hit
                    listState.scrollToItem((flatIdx + rowOffset - 1).coerceAtLeast(0))
                    break
                }
                flatIdx += if (compactGrid) (list.size + 1) / 2 else list.size
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Testament / Tanakh quick-jump pills + compact 2-column grid toggle (Polish #9)
        if (grouped.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.paper)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    for ((title, _) in grouped) {
                        val chipLabel = when {
                            title.startsWith("OLD") -> "OT"
                            title.startsWith("NEW") -> "NT"
                            title.startsWith("TORAH") -> "Torah"
                            title.startsWith("NEVI") -> "Prophets"
                            title.startsWith("KETUVIM") -> "Writings"
                            else -> title.take(8)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.surfaceSubtle)
                                .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                                .clickable {
                                    sectionHeaderIndex[title]?.let { targetIdx ->
                                        scope.launch { listState.animateScrollToItem(targetIdx) }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            BasicText(
                                text = chipLabel,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkSecondary,
                                ),
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (compactGrid) palette.accentSubtle else palette.surfaceSubtle)
                        .border(1.dp, if (compactGrid) palette.accent else palette.hairline, RoundedCornerShape(14.dp))
                        .clickable { compactGrid = !compactGrid }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    BasicText(
                        text = if (compactGrid) "2-Col" else "List",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (compactGrid) palette.accent else palette.inkSecondary,
                        ),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline.copy(alpha = 0.7f)))
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            grouped.forEach { (sectionTitle, sectionBooks) ->
                item(key = "sec_$sectionTitle") {
                    BasicText(
                        text = sectionTitle,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 11.sp,
                            letterSpacing = 0.16.em,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkMuted,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp),
                    )
                }
                if (compactGrid) {
                    val pairs = sectionBooks.chunked(2)
                    items(items = pairs, key = { pair -> "grid_${pair.first().id}" }) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (book in pair) {
                                val isCurrent = book.id == currentBookId
                                val prog = bookProgressById[book.id]
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 46.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isCurrent) palette.accentSubtle else palette.surfaceSubtle)
                                        .border(
                                            width = 0.75.dp,
                                            color = if (isCurrent) palette.accent else palette.hairline,
                                            shape = RoundedCornerShape(6.dp),
                                        )
                                        .clickable { onBookClick(book) }
                                        .padding(horizontal = 11.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    BasicText(
                                        text = book.name,
                                        maxLines = 1,
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 14.sp,
                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (isCurrent) palette.accent else palette.ink,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    )
                                    BasicText(
                                        text = prog?.let { "${it.chapterNumber}:${it.verseNumber}" } ?: "${book.chapterCount}",
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 11.sp,
                                            color = if (prog != null) palette.accent else palette.inkMuted,
                                            fontFeatureSettings = "onum",
                                        ),
                                        modifier = Modifier.padding(start = 4.dp),
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(items = sectionBooks, key = { it.id }) { book ->
                        val isCurrent = book.id == currentBookId
                        val prog = bookProgressById[book.id]
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .background(if (isCurrent) palette.accentSubtle else palette.paper)
                                    .clickable { onBookClick(book) }
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    BasicText(
                                        text = book.name,
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 16.sp,
                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (isCurrent) palette.accent else palette.ink,
                                        ),
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (prog != null) {
                                        BasicText(
                                            text = "Ch. ${prog.chapterNumber}:${prog.verseNumber}",
                                            style = TextStyle(
                                                fontFamily = fontFamily,
                                                fontSize = 11.5.sp,
                                                color = palette.accent,
                                                fontFeatureSettings = "onum",
                                            ),
                                        )
                                    }
                                    BasicText(
                                        text = "${book.chapterCount} ch",
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 12.sp,
                                            color = palette.inkMuted,
                                            fontFeatureSettings = "onum",
                                        ),
                                    )
                                }
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .height(0.5.dp)
                                    .background(palette.hairline.copy(alpha = 0.7f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookChapterAndPericopeView(
    book: BookEntity,
    bookProgress: BookProgressEntity?,
    currentBookId: Int,
    currentChapter: Int,
    pericopes: List<com.bsbapp.data.bible.BlockEntity>,
    showPericopesTab: Boolean,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onSwitchTab: (Boolean) -> Unit,
    onContinueProgress: (chapter: Int, verse: Int) -> Unit,
    onDirectOpenChapter: (Int) -> Unit,
    onSelectChapterForVerses: (Int) -> Unit,
    onSelectPericope: (chapter: Int, verse: Int) -> Unit,
) {
    val palette = LocalBsbPalette.current
    val instantCut = LocalInstantCutMotion.current
    var pickVerseMode by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(initialPage = if (showPericopesTab) 1 else 0, pageCount = { 2 })

    LaunchedEffect(showPericopesTab) {
        val target = if (showPericopesTab) 1 else 0
        if (pagerState.currentPage != target) {
            if (instantCut) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        val isSections = pagerState.currentPage == 1
        if (isSections != showPericopesTab) {
            onSwitchTab(isSections)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surfaceSubtle)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            BasicText(
                text = "${book.genre} · ${book.chapterCount} chapters · ${book.verseCount} verses",
                style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, fontStyle = FontStyle.Italic, color = palette.inkSecondary),
            )

            // Fix 8: One-tap "Continue where you left off" per book!
            if (bookProgress != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.accentSubtle)
                        .border(1.dp, palette.accent.copy(alpha = 0.45f))
                        .clickable { onContinueProgress(bookProgress.chapterNumber, bookProgress.verseNumber) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "Continue at ${book.shortName} ${bookProgress.chapterNumber}:${bookProgress.verseNumber}",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accent),
                    )
                    BasicText(
                        text = "Resume →",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, color = palette.accent),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TabLink("Chapters", !showPericopesTab, fontFamily) { onSwitchTab(false) }
                    TabLink("Sections (${pericopes.size})", showPericopesTab, fontFamily) { onSwitchTab(true) }
                }
                if (!showPericopesTab) {
                    // Item 5: Toggle 1-tap chapter jump vs Pick Verse drill-down
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (pickVerseMode) palette.accent else palette.paper)
                            .border(1.dp, if (pickVerseMode) palette.accent else palette.hairline, RoundedCornerShape(16.dp))
                            .clickable { pickVerseMode = !pickVerseMode }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = if (pickVerseMode) "Pick Verse: On" else "Pick Verse",
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = if (pickVerseMode) FontWeight.Medium else FontWeight.Normal,
                                color = if (pickVerseMode) palette.paper else palette.inkSecondary,
                            ),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        // Item 3: Horizontal swipe between Chapters and Sections tabs
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            if (page == 0) {
                val chapters = (1..book.chapterCount).toList()
                val lastCh = bookProgress?.chapterNumber
                Column(modifier = Modifier.fillMaxSize()) {
                    BasicText(
                        text = if (pickVerseMode) {
                            "Tap a chapter to pick a verse"
                        } else {
                            "Tap a chapter to open · Long-press to pick verse"
                        },
                        style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, fontStyle = FontStyle.Italic, color = palette.inkMuted),
                        modifier = Modifier.padding(start = 18.dp, top = 10.dp, bottom = 2.dp),
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 62.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(chapters, key = { it }) { ch ->
                            val isCurrent = (book.id == currentBookId && ch == currentChapter) || ch == lastCh
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 52.dp, minHeight = 52.dp)
                                    .background(if (isCurrent) palette.accentSubtle else palette.surfaceSubtle)
                                    .border(1.dp, if (isCurrent) palette.accent else palette.hairline)
                                    .combinedClickable(
                                        onClick = {
                                            if (pickVerseMode) onSelectChapterForVerses(ch) else onDirectOpenChapter(ch)
                                        },
                                        onLongClick = { onSelectChapterForVerses(ch) },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = ch.toString(),
                                    style = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = 16.sp,
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isCurrent) palette.accent else palette.ink,
                                        textAlign = TextAlign.Center,
                                        fontFeatureSettings = "lnum",
                                    ),
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    items(pericopes, key = { it.id }) { heading ->
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { onSelectPericope(heading.chapterNumber, heading.startVerse ?: 1) }
                                    .padding(
                                        start = if (heading.style == "s2") 34.dp else 20.dp,
                                        end = 20.dp,
                                        top = 11.dp,
                                        bottom = 11.dp,
                                    ),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicText(
                                    text = heading.text,
                                    style = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = if (heading.style == "s2") 14.sp else 15.sp,
                                        fontStyle = if (heading.style == "s2") FontStyle.Italic else FontStyle.Normal,
                                        color = palette.ink,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(12.dp))
                                BasicText(
                                    text = "${heading.chapterNumber}:${heading.startVerse ?: 1}",
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.inkMuted),
                                )
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .height(0.5.dp)
                                    .background(palette.hairline.copy(alpha = 0.6f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerseGridView(
    book: BookEntity,
    chapter: ChapterEntity,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onSelectVerse: (Int) -> Unit,
) {
    val palette = LocalBsbPalette.current
    val verses = (1..chapter.verseCount.coerceAtLeast(1)).toList()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 50.dp)
                .background(palette.accentSubtle)
                .clickable { onSelectVerse(1) }
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Open Chapter ${chapter.chapterNumber} (v. 1) →",
                style = TextStyle(fontFamily = fontFamily, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accent),
            )
            BasicText(
                text = "${book.shortName} ${chapter.chapterNumber}:1",
                style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, color = palette.accent),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        BasicText(
            text = "OR JUMP TO VERSE",
            style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, letterSpacing = 0.16.em, color = palette.inkMuted),
            modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp),
        )

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 56.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(verses, key = { it }) { v ->
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .background(palette.surfaceSubtle)
                        .border(1.dp, palette.hairline)
                        .clickable { onSelectVerse(v) },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = v.toString(),
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 15.sp,
                            color = palette.ink,
                            textAlign = TextAlign.Center,
                            fontFeatureSettings = "lnum",
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TabLink(
    label: String,
    active: Boolean,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 13.5.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = if (active) palette.accent else palette.inkSecondary,
            ),
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .width(44.dp)
                .height(1.5.dp)
                .background(if (active) palette.accent else palette.surfaceSubtle)
        )
    }
}
