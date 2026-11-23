package com.bsbapp.ui.picker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
                                else -> onClose()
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
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.paper)
                        .border(1.dp, palette.hairline)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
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
                                    onNavigateToPassage(ref.book.id, ref.startChapter, ref.startVerse ?: 1)
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                state.parsedQuickRef?.let { ref ->
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.accentSubtle)
                            .border(1.dp, palette.accent.copy(alpha = 0.45f))
                            .clickable { onNavigateToPassage(ref.book.id, ref.startChapter, ref.startVerse ?: 1) }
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
                        onSelectVerse = { v -> onNavigateToPassage(selected.id, selectedCh.chapterNumber, v) },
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
                        onContinueProgress = { ch, v -> onNavigateToPassage(selected.id, ch, v) },
                        onSelectChapter = { ch -> viewModel.selectChapterForVerseGrid(ch) },
                        onSelectPericope = { ch, v -> onNavigateToPassage(selected.id, ch, v) },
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
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onBookClick: (BookEntity) -> Unit,
) {
    val palette = LocalBsbPalette.current
    val grouped: List<Pair<String, List<BookEntity>>> = when (canonOrder) {
        CanonOrder.PROTESTANT -> listOf(
            "OLD TESTAMENT" to books.filter { it.testament == "OT" },
            "NEW TESTAMENT" to books.filter { it.testament == "NT" },
        )
        CanonOrder.TANAKH -> listOf(
            "TORAH (LAW)" to books.filter { it.tanakhSection == "Torah" },
            "NEVI’IM (PROPHETS)" to books.filter { it.tanakhSection == "Nevi'im" },
            "KETUVIM (WRITINGS)" to books.filter { it.tanakhSection == "Ketuvim" },
            "NEW TESTAMENT" to books.filter { it.tanakhSection == "New Testament" },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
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
                        .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
                )
            }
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
    onSelectChapter: (Int) -> Unit,
    onSelectPericope: (chapter: Int, verse: Int) -> Unit,
) {
    val palette = LocalBsbPalette.current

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
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TabLink("Chapters", !showPericopesTab, fontFamily) { onSwitchTab(false) }
                TabLink("Sections (${pericopes.size})", showPericopesTab, fontFamily) { onSwitchTab(true) }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        if (!showPericopesTab) {
            val chapters = (1..book.chapterCount).toList()
            val lastCh = bookProgress?.chapterNumber
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 62.dp),
                modifier = Modifier.fillMaxSize(),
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
                            .clickable { onSelectChapter(ch) },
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
