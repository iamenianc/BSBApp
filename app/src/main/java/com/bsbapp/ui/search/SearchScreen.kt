package com.bsbapp.ui.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.SearchScopeFilter
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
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
    val instantCut = LocalInstantCutMotion.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var genresExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(currentBookId) {
        viewModel.syncCurrentBook(currentBookId)
    }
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
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(EditorialIcons.ArrowBack, contentDescription = "Close search", tint = palette.ink, modifier = Modifier.size(20.dp))
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(5.dp))
                        .background(palette.paper)
                        .border(1.dp, palette.hairline, RoundedCornerShape(5.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (state.query.isEmpty()) {
                        BasicText(
                            text = "Search scripture or jump (e.g. jn 3:16, \"in the beginning\")",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
                                val ref = state.parsedReference
                                if (ref != null && state.query.any { it.isDigit() }) {
                                    onJumpToResult(ref.book.id, ref.startChapter, ref.startVerse ?: 1)
                                } else {
                                    keyboardController?.hide()
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                }
                if (state.query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable { viewModel.onQueryChanged("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(EditorialIcons.Close, contentDescription = "Clear query", tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Primary Scope Bar: All · OT · NT · In [Book] · LORD Case + expandable Genre toggle (Polish #11)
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
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (currentBookId > 0 && currentBookName.isNotBlank()) {
                        FilterChip(
                            label = "In $currentBookName",
                            active = state.selectedBookId == currentBookId,
                            fontFamily = fontFamily,
                            onClick = { viewModel.toggleCurrentBookFilter(currentBookId) },
                        )
                    }
                    SearchScopeFilter.entries.forEach { scope ->
                        FilterChip(
                            label = scope.label,
                            active = state.selectedBookId == null && state.scope == scope,
                            fontFamily = fontFamily,
                            onClick = { viewModel.setScope(scope) },
                        )
                    }
                    FilterChip(
                        label = "LORD Case",
                        active = state.caseSensitive,
                        fontFamily = fontFamily,
                        onClick = { viewModel.toggleCaseSensitive() },
                    )
                    FilterChip(
                        label = state.selectedGenre?.let { "Genre: $it ${if (genresExpanded) "▴" else "▾"}" }
                            ?: if (genresExpanded) "Genre ▴" else "Genre ▾",
                        active = state.selectedGenre != null || genresExpanded,
                        fontFamily = fontFamily,
                        onClick = { genresExpanded = !genresExpanded },
                    )
                }

                // Secondary expandable Genre row (keeps primary bar calm & uncluttered!)
                AnimatedVisibility(
                    visible = genresExpanded,
                    enter = if (instantCut) EnterTransition.None else fadeIn(tween(150)) + expandVertically(tween(170)),
                    exit = if (instantCut) ExitTransition.None else fadeOut(tween(120)) + shrinkVertically(tween(140)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 14.dp, end = 14.dp, bottom = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        // Main search results & jump banner centered to 640dp max width on wide/landscape displays
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
        ) {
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
                            "• Toggle LORD Case to distinguish the Divine Name from Lord\n" +
                            "• Works identically with straight or curly punctuation (Paul's, don't)",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 13.5.sp,
                            lineHeight = 22.sp,
                            color = palette.inkSecondary,
                        ),
                    )
                }
            } else if (state.hasSearched && state.results.isEmpty()) {
                val hasActiveFilters = state.selectedBookId != null ||
                    state.scope != SearchScopeFilter.ALL ||
                    state.selectedGenre != null ||
                    state.caseSensitive
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BasicText(
                        text = "No matching verses found.",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, color = palette.ink),
                    )
                    BasicText(
                        text = if (hasActiveFilters) {
                            "Try broadening your active scope, genre, or LORD Case filters."
                        } else {
                            "Try a shorter word stem or check spelling."
                        },
                        style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, lineHeight = 20.sp, color = palette.inkSecondary),
                    )
                    if (hasActiveFilters) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.accentSubtle)
                                .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                .clickable {
                                    viewModel.setScope(SearchScopeFilter.ALL)
                                    if (state.selectedGenre != null) viewModel.setGenre(state.selectedGenre!!)
                                    if (state.caseSensitive) viewModel.toggleCaseSensitive()
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = "Clear filters",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = palette.accent),
                            )
                        }
                    }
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
    fontFamily: FontFamily,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) palette.accent else palette.paper)
            .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 12.sp,
                color = if (active) palette.paper else palette.inkSecondary,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            ),
        )
    }
}

/**
 * Word-boundary-aware match highlighting with exact character-index mapping back to [text]
 * so searching "son" never highlights inside "prison" or "season" and curly quotes never shift offsets (Polish #11).
 */
internal fun highlightMatches(
    text: String,
    query: String,
    caseSensitive: Boolean,
    accentColor: Color,
    bgColor: Color,
) = buildAnnotatedString {
    append(text)
    val rawTokens = BibleRepository.normalizePunctuation(query)
        .replace("\"", "")
        .split(Regex("""\s+"""))
        .map { it.trim() }
        .filter { it.removeSuffix("*").length >= 2 }
    if (rawTokens.isEmpty() || text.isEmpty()) return@buildAnnotatedString

    // Build exact 1:1 normalized string + raw index map (handles any char-length normalization cleanly)
    val normBuilder = StringBuilder(text.length)
    val normToRaw = IntArray(text.length + 1)
    var outIdx = 0
    for (rawIdx in text.indices) {
        val ch = text[rawIdx]
        val mapped = when (ch) {
            '\u2018', '\u2019', '\u02BC' -> '\''
            '\u201C', '\u201D' -> '"'
            '\u2013', '\u2014' -> '-'
            else -> ch
        }
        normBuilder.append(mapped)
        normToRaw[outIdx++] = rawIdx
    }
    normToRaw[outIdx] = text.length
    val searchable = normBuilder.toString()

    fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '\''

    for (rawToken in rawTokens) {
        val isPrefix = rawToken.endsWith("*")
        val term = rawToken.removeSuffix("*")
        if (term.isEmpty()) continue

        var idx = 0
        while (idx <= searchable.length - term.length) {
            val found = searchable.indexOf(term, startIndex = idx, ignoreCase = !caseSensitive)
            if (found < 0) break
            val endNorm = found + term.length
            val startBoundaryOk = found == 0 || !isWordChar(searchable[found - 1])
            val endBoundaryOk = isPrefix || endNorm >= searchable.length || !isWordChar(searchable[endNorm])
            if (startBoundaryOk && endBoundaryOk) {
                val rawStart = normToRaw[found].coerceIn(0, text.length)
                val rawEnd = normToRaw[endNorm.coerceAtMost(outIdx)].coerceIn(rawStart, text.length)
                if (rawEnd > rawStart) {
                    addStyle(
                        SpanStyle(
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor,
                            background = bgColor,
                        ),
                        rawStart,
                        rawEnd,
                    )
                }
            }
            idx = found + 1
        }
    }
}
