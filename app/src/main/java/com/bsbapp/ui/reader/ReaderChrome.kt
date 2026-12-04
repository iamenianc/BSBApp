package com.bsbapp.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette

/**
 * Quiet editorial running margin header:
 * - Dynamic minHeight = 48dp (zero vertical clipping at 150%-200% fontScale).
 * - True 0.14.em tracking on running head; suppresses book title on opening title pages.
 * - Never activates top-of-screen menu chrome; all navigation lives in the bottom dock.
 */
@Composable
fun UnifiedReaderHeader(
    bookName: String,
    backStack: List<JumpReturnPoint>,
    fontChoice: FontChoice,
    horizontalPadding: Dp,
    onSelectBackStackIndex: (Int) -> Unit,
    rightLocatorText: String? = null,
    suppressBookTitleInIdle: Boolean = false,
    readingMode: ReadingMode? = null,
    onToggleReadingMode: (() -> Unit)? = null,
    onMeasuredHeightDp: ((Dp) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice, opticalSizeSp = 10f)
    val density = LocalDensity.current
    val fontScale = density.fontScale
    var historyMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                onMeasuredHeightDp?.invoke(with(density) { coords.size.height.toDp() })
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = horizontalPadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val allowedLines = if (fontScale >= 1.4f) 2 else 1
                if (!suppressBookTitleInIdle) {
                    BasicText(
                        text = bookName.uppercase(),
                        maxLines = allowedLines,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.14.em,
                            color = palette.inkMuted,
                        ),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (readingMode != null && onToggleReadingMode != null) {
                    val isPaginated = readingMode == ReadingMode.PAGINATED
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(onClick = onToggleReadingMode),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isPaginated) EditorialIcons.BookOpen else EditorialIcons.ListView,
                            contentDescription = if (isPaginated) {
                                "Paginated mode enabled; switch to continuous scroll"
                            } else {
                                "Scroll mode enabled; switch to paginated mode"
                            },
                            tint = if (isPaginated) palette.accent else palette.inkSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                if (backStack.isNotEmpty()) {
                    Box {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable { historyMenuExpanded = true },
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    imageVector = EditorialIcons.ReturnArrow,
                                    contentDescription = "Previously viewed references",
                                    tint = palette.accent,
                                    modifier = Modifier.size(22.dp),
                                )
                                Icon(
                                    imageVector = EditorialIcons.ChevronDown,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = historyMenuExpanded,
                            onDismissRequest = { historyMenuExpanded = false },
                            containerColor = palette.surface,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            border = BorderStroke(1.dp, palette.hairline),
                        ) {
                            backStack.asReversed().forEachIndexed { reversedIdx, entry ->
                                val originalIdx = backStack.lastIndex - reversedIdx
                                DropdownMenuItem(
                                    text = {
                                        BasicText(
                                            text = entry.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(
                                                fontFamily = fontFamily,
                                                fontSize = 13.5.sp,
                                                color = palette.ink,
                                                fontFeatureSettings = BsbFonts.liningNumeralFeatureSettings(fontChoice),
                                            ),
                                        )
                                    },
                                    onClick = {
                                        historyMenuExpanded = false
                                        onSelectBackStackIndex(originalIdx)
                                    },
                                )
                            }
                        }
                    }
                } else if (!rightLocatorText.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        BasicText(
                            text = rightLocatorText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 10.5.sp,
                                letterSpacing = 0.08.em,
                                color = palette.inkMuted,
                                fontFeatureSettings = BsbFonts.liningNumeralFeatureSettings(fontChoice),
                            ),
                        )
                    }
                } else if (readingMode == null) {
                    Spacer(Modifier.width(8.dp))
                }
            }
        }
    }
}

/**
 * Thumb-reach bottom dock with integrated 48dp chapter scrubber (Scroll & Paginated modes),
 * TypographyAa display icon, and fontScale-safe dynamic minHeight (Items #12 & #15).
 */
@Composable
fun ReaderBottomDock(
    bookName: String,
    currentBookId: Int,
    chapterNumber: Int,
    allBooks: List<BookEntity>,
    fontChoice: FontChoice,
    onOpenPicker: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDisplay: () -> Unit,
    onStepChapter: ((Int) -> Unit)? = null,
    onScrubToPassage: ((bookId: Int, chapter: Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface)
            .navigationBarsPadding()
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        // Integrated 48dp Bottom-Dock Chapter Scrubber (OT / NT / ALL toggle + 500ms lift debounce)
        if (onScrubToPassage != null && allBooks.sumOf { it.chapterCount.coerceAtLeast(1) } > 1) {
            BibleChapterScrubber(
                currentBookId = currentBookId,
                chapterNumber = chapterNumber,
                allBooks = allBooks,
                fontFamily = fontFamily,
                onScrubToPassage = onScrubToPassage,
                calloutBackgroundColor = palette.paper,
                calloutFontSize = 12.sp,
                calloutTopPadding = 6.dp,
                rowMinHeight = 48.dp,
                rowHorizontalPadding = 12.dp,
            )
            Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline.copy(alpha = 0.7f)))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            DockActionButton(
                icon = EditorialIcons.BookOpen,
                label = "$bookName $chapterNumber",
                fontFamily = fontFamily,
                onClick = onOpenPicker,
                modifier = Modifier.weight(1.35f),
            )
            DockActionButton(
                icon = EditorialIcons.Bookmark,
                label = "Archive",
                fontFamily = fontFamily,
                onClick = onOpenLibrary,
                modifier = Modifier.weight(1f),
            )
            DockActionButton(
                icon = EditorialIcons.Search,
                label = "Search",
                fontFamily = fontFamily,
                onClick = onOpenSearch,
                modifier = Modifier.weight(1f),
            )
            DockActionButton(
                icon = EditorialIcons.TypographyAa,
                label = "Display",
                fontFamily = fontFamily,
                onClick = onOpenDisplay,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DockActionButton(
    icon: ImageVector,
    label: String,
    fontFamily: FontFamily,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 52.dp)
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
        BasicText(
            text = label,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 11.sp,
                color = palette.inkSecondary,
                textAlign = TextAlign.Center,
            ),
        )
    }
}
