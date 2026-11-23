package com.bsbapp.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.SearchScopeFilter
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import org.koin.androidx.compose.koinViewModel

@Composable
fun SearchScreen(
    currentBookId: Int,
    currentBookName: String,
    fontChoice: FontChoice,
    onJumpToResult: (bookId: Int, chapter: Int, verse: Int) -> Unit,
    onClose: () -> Unit,
    viewModel: SearchViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Search Input Header (full-bleed surface, inner bar centered at 640dp on wide screens)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surface),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(EditorialIcons.ArrowBack, contentDescription = "Close search", tint = palette.ink, modifier = Modifier.size(20.dp))
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(palette.paper)
                        .border(1.dp, palette.hairline)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (state.query.isEmpty()) {
                        BasicText(
                            text = "Search scripture or jump (e.g. jn 3:16, \"in the beginning\")",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, color = palette.inkMuted),
                        )
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = { viewModel.onQueryChanged(it) },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = fontFamily, fontSize = 15.5.sp, color = palette.ink),
                        cursorBrush = SolidColor(palette.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                state.parsedReference?.let { ref ->
                                    onJumpToResult(ref.book.id, ref.startChapter, ref.startVerse ?: 1)
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                }
                if (state.query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .clickable { viewModel.onQueryChanged("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(EditorialIcons.Close, contentDescription = "Clear query", tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Filter row: Current Book + Testament + Case-Sensitive LORD toggle + Genre chips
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
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (currentBookId > 0 && currentBookName.isNotBlank()) {
                    FilterChip(
                        label = "In $currentBookName",
                        active = state.selectedBookId == currentBookId,
                        fontFamily = fontFamily,
                        onClick = { viewModel.toggleCurrentBookFilter(currentBookId) },
                    )
                    Box(Modifier.width(1.dp).height(18.dp).background(palette.hairline))
                }
                SearchScopeFilter.entries.forEach { scope ->
                    FilterChip(
                        label = scope.label,
                        active = state.selectedBookId == null && state.scope == scope,
                        fontFamily = fontFamily,
                        onClick = { viewModel.setScope(scope) },
                    )
                }
                Box(Modifier.width(1.dp).height(18.dp).background(palette.hairline))
                FilterChip(
                    label = "Match Case (LORD)",
                    active = state.caseSensitive,
                    fontFamily = fontFamily,
                    onClick = { viewModel.toggleCaseSensitive() },
                )
                Box(Modifier.width(1.dp).height(18.dp).background(palette.hairline))
                SearchViewModel.GENRES.forEach { genre ->
                    FilterChip(
                        label = genre,
                        active = state.selectedGenre == genre,
                        fontFamily = fontFamily,
                        onClick = { viewModel.setGenre(genre) },
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        // Main search results & jump banner centered to 640dp max width on wide/landscape displays (Refinement 7.4)
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
        ) {
            // Instant parsed passage jump banner (Rule 15)
            state.parsedReference?.let { ref ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.accentSubtle)
                        .clickable { onJumpToResult(ref.book.id, ref.startChapter, ref.startVerse ?: 1) }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        BasicText(
                            text = ref.formatDisplay(),
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accent,
                            ),
                        )
                        BasicText(
                            text = "Direct passage jump",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.inkSecondary),
                        )
                    }
                    BasicText(
                        text = "Open →",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = palette.accent),
                    )
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
            }

            if (state.hasSearched) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = "${state.results.size}${if (state.results.size >= 150) "+" else ""} matches",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.inkMuted),
                    )
                    BasicText(
                        text = "${state.elapsedMs} ms offline",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, color = palette.inkMuted),
                    )
                }
            }

            if (!state.hasSearched && state.parsedReference == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BasicText(
                        text = "Offline FTS5 Search & Quick Jump",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, color = palette.ink),
                    )
                    BasicText(
                        text = "• Type any shorthand reference: 1co 13 4, ps 23, jn 3:16, mt 17:21\n" +
                            "• Wrap exact phrases in quotes: \"shepherd\", \"heavens and the earth\"\n" +
                            "• Toggle Match Case (LORD) to distinguish the Divine Name from Lord\n" +
                            "• Works identically with straight or curly punctuation (Paul's, don't)",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 13.5.sp,
                            lineHeight = 22.sp,
                            color = palette.inkSecondary,
                        ),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    items(
                        items = state.results,
                        key = { "${it.bookId}:${it.chapterNumber}:${it.startVerse}:${it.endVerse}" },
                    ) { hit ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToResult(hit.bookId, hit.chapterNumber, hit.startVerse) }
                                .padding(horizontal = 20.dp, vertical = 12.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicText(
                                    text = hit.referenceLabel,
                                    style = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.accent,
                                    ),
                                )
                                if (hit.isCrossVerse) {
                                    BasicText(
                                        text = "cross-verse phrase",
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 11.sp,
                                            fontStyle = FontStyle.Italic,
                                            color = palette.inkMuted,
                                        ),
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            val highlighted = highlightMatches(
                                text = hit.text,
                                query = state.query,
                                caseSensitive = state.caseSensitive,
                                accentColor = palette.accent,
                                bgColor = palette.accentSubtle,
                            )
                            BasicText(
                                text = highlighted,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 14.5.sp,
                                    lineHeight = 21.5.sp,
                                    color = palette.ink,
                                ),
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .height(0.5.dp)
                                .background(palette.hairline)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChip(
    label: String,
    active: Boolean,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    BasicText(
        text = label,
        style = TextStyle(
            fontFamily = fontFamily,
            fontSize = 12.sp,
            color = if (active) palette.paper else palette.inkSecondary,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
        ),
        modifier = Modifier
            .background(if (active) palette.accent else palette.paper)
            .border(1.dp, if (active) palette.accent else palette.hairline)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

private fun highlightMatches(
    text: String,
    query: String,
    caseSensitive: Boolean,
    accentColor: androidx.compose.ui.graphics.Color,
    bgColor: androidx.compose.ui.graphics.Color,
) = buildAnnotatedString {
    append(text)
    val terms = BibleRepository.normalizePunctuation(query)
        .replace("\"", "")
        .split(Regex("""\s+"""))
        .map { it.removeSuffix("*").trim() }
        .filter { it.length >= 2 }
    if (terms.isEmpty()) return@buildAnnotatedString

    val searchable = BibleRepository.normalizePunctuation(text)
    for (term in terms) {
        var idx = 0
        while (idx < searchable.length) {
            val found = searchable.indexOf(term, startIndex = idx, ignoreCase = !caseSensitive)
            if (found < 0) break
            addStyle(
                SpanStyle(
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    background = bgColor,
                ),
                found,
                (found + term.length).coerceAtMost(text.length),
            )
            idx = found + term.length
        }
    }
}
