package com.bsbapp.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.ui.theme.LocalBsbPalette
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal const val SCRUB_COMMIT_DEBOUNCE_MS: Long = 500L

internal enum class BibleScrubberScope(val label: String) {
    ALL("ALL"),
    OT("OT"),
    NT("NT");

    fun next(currentTestamentScope: BibleScrubberScope): BibleScrubberScope = when (this) {
        ALL -> currentTestamentScope
        OT, NT -> ALL
    }

    fun accessibilityDescription(currentTestamentScope: BibleScrubberScope): String = when (this) {
        ALL -> when (currentTestamentScope) {
            OT -> "Scrubber scope: All books. Tap to switch to Old Testament"
            NT -> "Scrubber scope: All books. Tap to switch to New Testament"
            ALL -> "Scrubber scope: All books"
        }
        OT -> "Scrubber scope: Old Testament. Tap to switch to all books"
        NT -> "Scrubber scope: New Testament. Tap to switch to all books"
    }
}

/**
 * Pure chapter-indexing and range-mapping model for the chapter scrubber,
 * supporting ALL, OT, and NT scopes.
 */
internal class BibleScrubberModel(allBooks: List<BookEntity>) {
    val bookStarts: List<Pair<BookEntity, Int>>
    val totalChapters: Int
    val otStartChapter: Int?
    val otEndChapter: Int?
    val ntStartChapter: Int?
    val ntEndChapter: Int?

    init {
        var acc = 0
        bookStarts = allBooks.map { book ->
            val start = acc + 1
            acc += book.chapterCount.coerceAtLeast(1)
            book to start
        }
        totalChapters = acc

        val otEntries = bookStarts.filter { (book, _) ->
            book.testament.equals("OT", ignoreCase = true)
        }
        otStartChapter = otEntries.firstOrNull()?.second
        otEndChapter = otEntries.lastOrNull()?.let { (book, start) ->
            start + book.chapterCount.coerceAtLeast(1) - 1
        }

        val ntEntries = bookStarts.filter { (book, _) ->
            book.testament.equals("NT", ignoreCase = true)
        }
        ntStartChapter = ntEntries.firstOrNull()?.second
        ntEndChapter = ntEntries.lastOrNull()?.let { (book, start) ->
            start + book.chapterCount.coerceAtLeast(1) - 1
        }
    }

    val canToggleTestamentScope: Boolean
        get() {
            val otStart = otStartChapter ?: return false
            val otEnd = otEndChapter ?: return false
            val ntStart = ntStartChapter ?: return false
            val ntEnd = ntEndChapter ?: return false
            return otEnd >= otStart && ntEnd >= ntStart
        }

    fun activeRange(scope: BibleScrubberScope): IntRange = when (scope) {
        BibleScrubberScope.OT -> {
            val start = otStartChapter
            val end = otEndChapter
            if (start != null && end != null && end >= start) start..end else 1..totalChapters.coerceAtLeast(1)
        }
        BibleScrubberScope.NT -> {
            val start = ntStartChapter
            val end = ntEndChapter
            if (start != null && end != null && end >= start) start..end else 1..totalChapters.coerceAtLeast(1)
        }
        BibleScrubberScope.ALL -> 1..totalChapters.coerceAtLeast(1)
    }

    fun isInScope(globalChapter: Int, scope: BibleScrubberScope): Boolean =
        globalChapter in activeRange(scope)

    fun globalChapterFor(bookId: Int, chapterNumber: Int): Int {
        if (totalChapters <= 0) return 1
        val entry = bookStarts.firstOrNull { it.first.id == bookId } ?: return 1
        val (book, start) = entry
        val clampedOffset = (chapterNumber - 1).coerceIn(0, book.chapterCount.coerceAtLeast(1) - 1)
        return (start + clampedOffset).coerceIn(1, totalChapters)
    }

    fun resolveGlobalChapter(globalIdx: Int): Pair<BookEntity, Int>? {
        if (bookStarts.isEmpty()) return null
        val clamped = globalIdx.coerceIn(1, totalChapters)
        var lo = 0
        var hi = bookStarts.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val (book, start) = bookStarts[mid]
            val end = start + book.chapterCount.coerceAtLeast(1) - 1
            when {
                clamped < start -> hi = mid - 1
                clamped > end -> lo = mid + 1
                else -> return book to (clamped - start + 1)
            }
        }
        val (lastBook, lastStart) = bookStarts.last()
        return lastBook to (clamped - lastStart + 1).coerceIn(1, lastBook.chapterCount.coerceAtLeast(1))
    }

    fun chapterToFraction(globalChapter: Int, scope: BibleScrubberScope): Float {
        val range = activeRange(scope)
        val span = (range.last - range.first).coerceAtLeast(1)
        return ((globalChapter - range.first).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    }

    fun fractionToChapter(fraction: Float, scope: BibleScrubberScope): Int {
        val range = activeRange(scope)
        val span = (range.last - range.first).coerceAtLeast(0)
        return (range.first + (fraction.coerceIn(0f, 1f) * span).roundToInt())
            .coerceIn(range.first, range.last)
    }

    fun formatCalloutLabel(book: BookEntity, chapter: Int): String =
        if (book.chapterCount > 1) {
            "${book.name} · Ch. $chapter"
        } else {
            book.name
        }
}

/**
 * Shared chapter scrubber with a single OT / NT / ALL scope toggle and a 500ms lift debounce
 * so the user can resume scrubbing from where they left off before navigation commits.
 */
@Composable
internal fun BibleChapterScrubber(
    currentBookId: Int,
    chapterNumber: Int,
    allBooks: List<BookEntity>,
    fontFamily: FontFamily,
    onScrubToPassage: (bookId: Int, chapter: Int) -> Unit,
    calloutBackgroundColor: Color,
    calloutFontSize: TextUnit = 12.sp,
    calloutTopPadding: Dp = 6.dp,
    calloutBottomPadding: Dp = 0.dp,
    rowMinHeight: Dp = 48.dp,
    rowHorizontalPadding: Dp = 12.dp,
    rowVerticalPadding: Dp = 0.dp,
    resetScopeTrigger: Boolean = true,
    rowContainer: @Composable (content: @Composable () -> Unit) -> Unit = { it() },
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val haptics = LocalHapticFeedback.current
    val model = remember(allBooks) { BibleScrubberModel(allBooks) }
    if (model.totalChapters <= 1) return

    val currentGlobalChapter = remember(model, currentBookId, chapterNumber) {
        model.globalChapterFor(currentBookId, chapterNumber)
    }

    var scope by remember(model) { mutableStateOf(BibleScrubberScope.ALL) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember(model) {
        mutableFloatStateOf(model.chapterToFraction(currentGlobalChapter, BibleScrubberScope.ALL))
    }
    var pendingCommitGlobal by remember { mutableStateOf<Int?>(null) }
    var commitEpoch by remember { mutableIntStateOf(0) }
    var lastSyncedGlobalChapter by remember(model) { mutableIntStateOf(currentGlobalChapter) }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isTouchActive = isPressed || isDragged

    LaunchedEffect(resetScopeTrigger) {
        if (!resetScopeTrigger) {
            pendingCommitGlobal = null
            isScrubbing = false
            scope = BibleScrubberScope.ALL
            scrubFraction = model.chapterToFraction(currentGlobalChapter, BibleScrubberScope.ALL)
        }
    }

    LaunchedEffect(currentGlobalChapter) {
        if (currentGlobalChapter != lastSyncedGlobalChapter) {
            lastSyncedGlobalChapter = currentGlobalChapter
            if (!model.isInScope(currentGlobalChapter, scope)) {
                scope = BibleScrubberScope.ALL
            }
            if (!isScrubbing && pendingCommitGlobal == null) {
                scrubFraction = model.chapterToFraction(currentGlobalChapter, scope)
            }
        }
    }

    // Cancel pending lift debounce immediately if the user touches back down within 500ms;
    // if they lift again without triggering onValueChangeFinished, re-arm the 500ms debounce.
    LaunchedEffect(isTouchActive) {
        if (isTouchActive) {
            if (pendingCommitGlobal != null) {
                pendingCommitGlobal = null
            }
        } else if (isScrubbing && pendingCommitGlobal == null) {
            pendingCommitGlobal = model.fractionToChapter(scrubFraction, scope)
            commitEpoch++
        }
    }

    LaunchedEffect(pendingCommitGlobal, commitEpoch) {
        val targetGlobal = pendingCommitGlobal ?: return@LaunchedEffect
        delay(SCRUB_COMMIT_DEBOUNCE_MS)
        pendingCommitGlobal = null
        isScrubbing = false
        model.resolveGlobalChapter(targetGlobal)?.let { (targetBook, targetCh) ->
            onScrubToPassage(targetBook.id, targetCh)
        }
    }

    val activeGlobal = if (isScrubbing) {
        model.fractionToChapter(scrubFraction, scope)
    } else {
        currentGlobalChapter
    }
    val resolvedActive = model.resolveGlobalChapter(activeGlobal)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (isScrubbing && resolvedActive != null) {
            val (scrubBook, scrubCh) = resolvedActive
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = calloutTopPadding, bottom = calloutBottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(calloutBackgroundColor)
                        .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    BasicText(
                        text = model.formatCalloutLabel(scrubBook, scrubCh),
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = calloutFontSize,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent,
                            fontFeatureSettings = "lnum",
                        ),
                    )
                }
            }
        }

        rowContainer {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = rowMinHeight)
                    .padding(horizontal = rowHorizontalPadding, vertical = rowVerticalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (model.canToggleTestamentScope) {
                    val currentTestamentScope = when {
                        model.isInScope(currentGlobalChapter, BibleScrubberScope.OT) -> BibleScrubberScope.OT
                        model.isInScope(currentGlobalChapter, BibleScrubberScope.NT) -> BibleScrubberScope.NT
                        else -> BibleScrubberScope.ALL
                    }
                    val isFiltered = scope != BibleScrubberScope.ALL
                    Box(
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .border(
                                width = 1.dp,
                                color = if (isFiltered) palette.accent.copy(alpha = 0.55f) else palette.hairline,
                                shape = RoundedCornerShape(4.dp),
                            )
                            .clickable(role = Role.Button) {
                                val nextScope = scope.next(currentTestamentScope)
                                val anchorChapter = if (isScrubbing) {
                                    model.fractionToChapter(scrubFraction, scope)
                                } else {
                                    currentGlobalChapter
                                }
                                pendingCommitGlobal = null
                                isScrubbing = false
                                scope = nextScope
                                scrubFraction = model.chapterToFraction(anchorChapter, nextScope)
                            }
                            .semantics {
                                contentDescription = scope.accessibilityDescription(currentTestamentScope)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = scope.label,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isFiltered) palette.accent else palette.inkSecondary,
                            ),
                        )
                    }
                }

                Slider(
                    value = scrubFraction.coerceIn(0f, 1f),
                    onValueChange = { rawFraction ->
                        val clamped = rawFraction.coerceIn(0f, 1f)
                        pendingCommitGlobal = null
                        val prevChapter = model.fractionToChapter(scrubFraction, scope)
                        val nextChapter = model.fractionToChapter(clamped, scope)
                        if (nextChapter != prevChapter) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        isScrubbing = true
                        scrubFraction = clamped
                    },
                    onValueChangeFinished = {
                        pendingCommitGlobal = model.fractionToChapter(scrubFraction, scope)
                        commitEpoch++
                    },
                    valueRange = 0f..1f,
                    interactionSource = interactionSource,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.hairline,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
