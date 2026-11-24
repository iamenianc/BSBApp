package com.bsbapp.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(
    initialTab: Int,
    currentBookId: Int,
    currentChapter: Int,
    currentVerse: Int,
    fontChoice: FontChoice,
    onJumpToPassage: (bookId: Int, chapter: Int, verse: Int) -> Unit,
    onClose: () -> Unit,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val instantCut = LocalInstantCutMotion.current
    val scope = rememberCoroutineScope()
    var activeTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    val pagerState = rememberPagerState(initialPage = activeTab, pageCount = { 4 })

    LaunchedEffect(pagerState.currentPage) {
        if (activeTab != pagerState.currentPage) {
            activeTab = pagerState.currentPage
        }
    }

    val tabs = listOf("Ribbons", "Notes", "Highlights", "Saved")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .background(palette.surface)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(EditorialIcons.Close, contentDescription = "Close", tint = palette.ink, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(4.dp))
                BasicText(
                    text = "Ribbons & Archive",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = fontFamily, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = palette.ink),
                )
            }

            // Flat hairline tab bar centered at 640dp max on wide displays (>= 48dp, maxLines = 2)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surfaceSubtle),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    tabs.forEachIndexed { idx, label ->
                        val active = activeTab == idx
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    activeTab = idx
                                    scope.launch {
                                        if (instantCut) pagerState.scrollToPage(idx)
                                        else pagerState.animateScrollToPage(idx)
                                    }
                                }
                                .padding(top = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BasicText(
                                text = label,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) palette.accent else palette.inkSecondary,
                                    textAlign = TextAlign.Center,
                                ),
                            )
                            Spacer(Modifier.height(8.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth(0.7f)
                                    .height(1.5.dp)
                                    .background(if (active) palette.accent else palette.surfaceSubtle)
                            )
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

            val curBookName = state.booksById[currentBookId]?.shortName ?: ""

            Box(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally)
            ) {
                // Item 3: Horizontal swipe gestures between Ribbons, Notes, Highlights, and Saved tabs
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                when (page) {
                    0 -> {
                        // Two-line editorial Ribbon cards with distinct action pills (Polish #11)
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 72.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item {
                                BasicText(
                                    text = "Track parallel reading tracks like physical book ribbons. Tap any ribbon to open its place, or move it to your current line ($curBookName $currentChapter:$currentVerse).",
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, lineHeight = 19.sp, color = palette.inkSecondary),
                                )
                            }
                            items(state.ribbons, key = { it.id }) { ribbon ->
                                val bName = state.booksById[ribbon.bookId]?.name ?: "Book ${ribbon.bookId}"
                                val rColor = palette.ribbonColor(ribbon.colorKey)
                                var editingName by remember(ribbon.id) { mutableStateOf<String?>(null) }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.surfaceSubtle)
                                        .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                        .clickable {
                                            if (editingName == null) {
                                                onJumpToPassage(ribbon.bookId, ribbon.chapterNumber, ribbon.verseNumber)
                                            }
                                        }
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    // Line 1: Color accent bar + Ribbon title + coordinate & relative time
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            Modifier
                                                .width(4.dp)
                                                .height(38.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(rColor)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            BasicText(
                                                text = ribbon.name,
                                                style = TextStyle(fontFamily = fontFamily, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = palette.ink),
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            BasicText(
                                                text = "$bName ${ribbon.chapterNumber}:${ribbon.verseNumber}  ·  ${formatRelativeTime(ribbon.updatedAt)}",
                                                style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, color = palette.inkSecondary),
                                            )
                                        }
                                    }

                                    // Line 2: Clean action pills (no cramped horizontal overload)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            RibbonActionPill(
                                                label = "Move here",
                                                isAccent = true,
                                                fontFamily = fontFamily,
                                                onClick = { viewModel.moveRibbonTo(ribbon, currentBookId, currentChapter, currentVerse) },
                                            )
                                            RibbonActionPill(
                                                label = if (editingName != null) "Cancel" else "Rename",
                                                isAccent = false,
                                                fontFamily = fontFamily,
                                                onClick = { editingName = if (editingName == null) ribbon.name else null },
                                            )
                                        }
                                        if (state.ribbons.size > 2) {
                                            Box(
                                                modifier = Modifier
                                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                    .clickable { viewModel.removeRibbon(ribbon) },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = EditorialIcons.Trash,
                                                    contentDescription = "Remove ribbon",
                                                    tint = palette.inkMuted,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }

                                    if (editingName != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(palette.paper)
                                                    .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                            ) {
                                                BasicTextField(
                                                    value = editingName!!,
                                                    onValueChange = { editingName = it },
                                                    singleLine = true,
                                                    textStyle = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, color = palette.ink),
                                                    cursorBrush = SolidColor(palette.accent),
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            }
                                            RibbonActionPill(
                                                label = "Save",
                                                isAccent = true,
                                                fontFamily = fontFamily,
                                                onClick = {
                                                    viewModel.renameRibbon(ribbon, editingName!!)
                                                    editingName = null
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            if (state.ribbons.size < 4) {
                                item {
                                    val nextColors = listOf("CRIMSON", "INDIGO", "OLIVE", "OCHRE")
                                    val usedColors = state.ribbons.map { it.colorKey }.toSet()
                                    val pickColor = nextColors.firstOrNull { it !in usedColors } ?: "OCHRE"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                            .clickable {
                                                viewModel.addRibbon(
                                                    name = "Study Ribbon",
                                                    colorKey = pickColor,
                                                    bookId = currentBookId,
                                                    chapter = currentChapter,
                                                    verse = currentVerse,
                                                )
                                            }
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(EditorialIcons.Plus, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                        BasicText(
                                            text = "Add reading ribbon at $curBookName $currentChapter:$currentVerse",
                                            style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, color = palette.accent),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        if (state.notes.isEmpty()) {
                            EmptyArchiveNotice("No margin notes yet. Long-press any word while reading to anchor a note.", fontFamily)
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 72.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(state.notes, key = { it.id }) { note ->
                                    val bName = state.booksById[note.bookId]?.name ?: ""
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(palette.surfaceSubtle)
                                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                            .clickable { onJumpToPassage(note.bookId, note.chapterNumber, note.startVerse) }
                                            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                BasicText(
                                                    text = "$bName ${note.chapterNumber}:${note.startVerse}",
                                                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accent),
                                                )
                                                BasicText(
                                                    text = formatRelativeTime(note.updatedAt),
                                                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, color = palette.inkMuted),
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                    .clickable { viewModel.deleteNote(note) },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    EditorialIcons.Trash,
                                                    contentDescription = "Delete note",
                                                    tint = palette.inkMuted,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        if (note.exactQuote.isNotBlank()) {
                                            BasicText(
                                                text = "“${note.exactQuote}”",
                                                style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, fontStyle = FontStyle.Italic, color = palette.inkSecondary),
                                                modifier = Modifier.padding(end = 8.dp),
                                            )
                                        }
                                        BasicText(
                                            text = note.body,
                                            style = TextStyle(fontFamily = fontFamily, fontSize = 14.5.sp, lineHeight = 21.sp, color = palette.ink),
                                            modifier = Modifier.padding(end = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        if (state.highlights.isEmpty()) {
                            EmptyArchiveNotice("No highlights yet. Long-press any verse word while reading to mark it with archival pen or wash.", fontFamily)
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 72.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(state.highlights, key = { it.id }) { hl ->
                                    val bName = state.booksById[hl.bookId]?.name ?: ""
                                    val pig = palette.highlightFor(hl.colorKey)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(palette.surfaceSubtle)
                                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                            .clickable { onJumpToPassage(hl.bookId, hl.chapterNumber, hl.startVerse) }
                                            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(Modifier.width(3.5.dp).height(40.dp).clip(RoundedCornerShape(2.dp)).background(pig.swatch))
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                BasicText(
                                                    text = "$bName ${hl.chapterNumber}:${hl.startVerse}",
                                                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.accent),
                                                )
                                                BasicText(
                                                    text = formatRelativeTime(hl.createdAt),
                                                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, color = palette.inkMuted),
                                                )
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            BasicText(
                                                text = "“${hl.exactQuote}”",
                                                style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, lineHeight = 20.sp, color = palette.ink),
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                .clickable { viewModel.deleteHighlight(hl) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                EditorialIcons.Trash,
                                                contentDescription = "Remove highlight",
                                                tint = palette.inkMuted,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 72.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            item {
                                BasicText(
                                    text = "BOOKMARKS",
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.sp, letterSpacing = 0.14.em, color = palette.inkMuted),
                                )
                            }
                            if (state.bookmarks.isEmpty()) {
                                item {
                                    BasicText(
                                        text = "No bookmarks saved yet.",
                                        style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, fontStyle = FontStyle.Italic, color = palette.inkMuted),
                                    )
                                }
                            } else {
                                items(state.bookmarks, key = { "bm_${it.id}" }) { bm ->
                                    val bName = state.booksById[bm.bookId]?.name ?: ""
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(palette.surfaceSubtle)
                                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                            .clickable { onJumpToPassage(bm.bookId, bm.chapterNumber, bm.verseNumber) }
                                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                BasicText(
                                                    text = "$bName ${bm.chapterNumber}:${bm.verseNumber}",
                                                    style = TextStyle(fontFamily = fontFamily, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = palette.ink),
                                                )
                                                BasicText(
                                                    text = formatRelativeTime(bm.createdAt),
                                                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, color = palette.inkMuted),
                                                )
                                            }
                                            if (bm.label.isNotBlank()) {
                                                BasicText(
                                                    text = bm.label,
                                                    style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, color = palette.inkSecondary),
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                .clickable { viewModel.deleteBookmark(bm) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                EditorialIcons.Trash,
                                                contentDescription = "Delete bookmark",
                                                tint = palette.inkMuted,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                Spacer(Modifier.height(10.dp))
                                BasicText(
                                    text = "RECENT PASSAGES",
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.sp, letterSpacing = 0.14.em, color = palette.inkMuted),
                                )
                            }
                            items(state.history.take(25), key = { "hist_${it.id}" }) { h ->
                                val bName = state.booksById[h.bookId]?.name ?: ""
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable { onJumpToPassage(h.bookId, h.chapterNumber, h.verseNumber) }
                                        .padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    BasicText(
                                        text = "$bName ${h.chapterNumber}:${h.verseNumber}",
                                        style = TextStyle(fontFamily = fontFamily, fontSize = 14.5.sp, color = palette.ink),
                                    )
                                    BasicText(
                                        text = formatRelativeTime(h.visitedAt),
                                        style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.inkMuted),
                                    )
                                }
                                Box(Modifier.fillMaxWidth().height(0.5.dp).background(palette.hairline.copy(alpha = 0.6f)))
                            }
                        }
                    }
                }
                }
            }
        }

        // Transient safe-delete "Removed ... · Undo" floating bar (Polish #11)
        AnimatedVisibility(
            visible = state.pendingUndo != null,
            enter = if (instantCut) EnterTransition.None else fadeIn(tween(160)) + slideInVertically(tween(180)) { it / 2 },
            exit = if (instantCut) ExitTransition.None else fadeOut(tween(130)) + slideOutVertically(tween(150)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            state.pendingUndo?.let { deleted ->
                Row(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.ink)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "Removed ${deleted.label}",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, color = palette.paper),
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable { viewModel.undoLastDelete() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = "UNDO",
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 12.5.sp,
                                letterSpacing = 0.10.em,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.onInkAccent,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RibbonActionPill(
    label: String,
    isAccent: Boolean,
    fontFamily: FontFamily,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (isAccent) palette.accentSubtle else palette.paper)
            .border(1.dp, if (isAccent) palette.accent.copy(alpha = 0.45f) else palette.hairline, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 12.5.sp,
                fontWeight = if (isAccent) FontWeight.Medium else FontWeight.Normal,
                color = if (isAccent) palette.accent else palette.inkSecondary,
            ),
        )
    }
}

@Composable
private fun EmptyArchiveNotice(
    message: String,
    fontFamily: FontFamily,
) {
    val palette = LocalBsbPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(28.dp),
    ) {
        BasicText(
            text = message,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 14.5.sp,
                lineHeight = 22.sp,
                fontStyle = FontStyle.Italic,
                color = palette.inkSecondary,
            ),
        )
    }
}

private fun formatRelativeTime(timestampMillis: Long): String {
    if (timestampMillis <= 0L) return ""
    val diff = (System.currentTimeMillis() - timestampMillis).coerceAtLeast(0L)
    val mins = diff / 60_000L
    val hours = mins / 60L
    val days = hours / 24L
    return when {
        mins < 1L -> "Just now"
        mins < 60L -> "${mins}m ago"
        hours < 24L -> "${hours}h ago"
        days == 1L -> "Yesterday"
        days < 7L -> "${days}d ago"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMillis))
    }
}
