package com.bsbapp.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import com.bsbapp.ui.theme.LocalInstantCutMotion

internal val COMPACT_LANDSCAPE_LEFT_RAIL_WIDTH: Dp = 116.dp
internal val COMPACT_LANDSCAPE_RIGHT_RAIL_WIDTH: Dp = 52.dp
internal val COMPACT_LANDSCAPE_IDLE_RAIL_WIDTH: Dp = COMPACT_LANDSCAPE_RIGHT_RAIL_WIDTH
internal val COMPACT_LANDSCAPE_TOTAL_IDLE_RAIL_WIDTH: Dp =
    COMPACT_LANDSCAPE_LEFT_RAIL_WIDTH + COMPACT_LANDSCAPE_RIGHT_RAIL_WIDTH
internal val COMPACT_LANDSCAPE_ACTION_RAIL_WIDTH: Dp = 78.dp
internal val COMPACT_LANDSCAPE_SCRUBBER_BAR_HEIGHT: Dp = 56.dp

/**
 * Rotates a composable -90 degrees (reading bottom-to-top, like a classic book spine) while
 * swapping measured width and height so parent layouts size it without clipping.
 */
private fun Modifier.rotateVerticalSpine(): Modifier = this
    .layout { measurable, constraints ->
        val swappedConstraints = constraints.copy(
            minWidth = constraints.minHeight,
            maxWidth = constraints.maxHeight,
            minHeight = constraints.minWidth,
            maxHeight = constraints.maxWidth,
        )
        val placeable = measurable.measure(swappedConstraints)
        layout(placeable.height, placeable.width) {
            placeable.place(
                x = -(placeable.width - placeable.height) / 2,
                y = (placeable.width - placeable.height) / 2,
            )
        }
    }
    .graphicsLayer { rotationZ = -90f }

/**
 * Compact Landscape Idle Edge-Rail Layout:
 * Moves all idle running chrome (book title, verse locator, reading mode toggle, history return
 * arrow, and page folio) off the top and bottom onto readable left/right edge rails so scripture
 * occupies nearly 100% of vertical screen height.
 */
@Composable
internal fun CompactLandscapeEdgeLayout(
    bookName: String,
    backStack: List<JumpReturnPoint>,
    fontChoice: FontChoice,
    readingMode: ReadingMode,
    verseLocatorText: String?,
    pageFolioText: String?,
    suppressBookTitle: Boolean,
    onToggleReadingMode: () -> Unit,
    onSelectBackStackIndex: (Int) -> Unit,
    onEdgeTapped: () -> Unit,
    modifier: Modifier = Modifier,
    centerContent: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalBsbPalette.current
    val railFont = BsbFonts.forChoice(fontChoice, opticalSizeSp = 14f)
    var historyMenuExpanded by remember { mutableStateOf(false) }

    val horizontalEdgeInsets = WindowInsets.displayCutout
        .union(WindowInsets.navigationBars)
        .only(WindowInsetsSides.Horizontal)

    Row(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(horizontalEdgeInsets),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left idle rail: horizontal book title + inward-aligned chapter:verse locator
        Column(
            modifier = Modifier
                .width(COMPACT_LANDSCAPE_LEFT_RAIL_WIDTH)
                .fillMaxHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onEdgeTapped,
                )
                .padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (!suppressBookTitle) {
                    BasicText(
                        text = bookName.uppercase(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = railFont,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.04.em,
                            color = palette.inkSecondary,
                            textAlign = TextAlign.End,
                        ),
                    )
                }
            }

            if (!verseLocatorText.isNullOrBlank()) {
                BasicText(
                    text = verseLocatorText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = railFont,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.03.em,
                        color = palette.inkSecondary,
                        textAlign = TextAlign.End,
                        fontFeatureSettings = BsbFonts.liningNumeralFeatureSettings(fontChoice),
                    ),
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else {
                Spacer(Modifier.height(4.dp))
            }
        }

        // Center scripture column: full vertical height
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            content = centerContent,
        )

        // Right idle rail: reading mode toggle + history return dropdown at top, clear page folio at bottom
        Column(
            modifier = Modifier
                .width(COMPACT_LANDSCAPE_RIGHT_RAIL_WIDTH)
                .fillMaxHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onEdgeTapped,
                )
                .padding(vertical = 6.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val isPaginated = readingMode == ReadingMode.PAGINATED
                Box(
                    modifier = Modifier
                        .size(48.dp)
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
                        modifier = Modifier.size(22.dp),
                    )
                }

                if (backStack.isNotEmpty()) {
                    Box {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clickable { historyMenuExpanded = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(1.dp),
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
                                    modifier = Modifier.size(15.dp),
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
                                                fontFamily = railFont,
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
                }
            }

            if (!pageFolioText.isNullOrBlank()) {
                BasicText(
                    text = pageFolioText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = railFont,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkSecondary,
                        textAlign = TextAlign.Center,
                        fontFeatureSettings = BsbFonts.liningNumeralFeatureSettings(fontChoice),
                    ),
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            } else {
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

/**
 * Compact Landscape Summoned Navigation Overlay:
 * - Bottom edge (to the left of the right rail): Horizontal whole-Bible chapter scrubber bar with
 *   Prev/Next chapter buttons and floating book/chapter callout.
 * - Right edge: Vertical action rail (Book/Chapter Picker, Study Archive, Search, Display Aa).
 * Overlays the scripture without reflowing layout.
 */
@Composable
internal fun CompactLandscapeNavOverlay(
    visible: Boolean,
    bookName: String,
    currentBookId: Int,
    chapterNumber: Int,
    allBooks: List<BookEntity>,
    fontChoice: FontChoice,
    onOpenPicker: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDisplay: () -> Unit,
    onStepChapter: (Int) -> Unit,
    onScrubToPassage: (bookId: Int, chapter: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val instantCut = LocalInstantCutMotion.current
    val fontFamily = BsbFonts.forChoice(fontChoice)

    val bottomEnter = if (instantCut) EnterTransition.None else fadeIn(tween(160)) + slideInVertically(tween(190)) { it }
    val bottomExit = if (instantCut) ExitTransition.None else fadeOut(tween(130)) + slideOutVertically(tween(150)) { it }
    val rightEnter = if (instantCut) EnterTransition.None else fadeIn(tween(160)) + slideInHorizontally(tween(190)) { it }
    val rightExit = if (instantCut) ExitTransition.None else fadeOut(tween(130)) + slideOutHorizontally(tween(150)) { it }

    val totalChapters = remember(allBooks) { allBooks.sumOf { it.chapterCount.coerceAtLeast(1) } }

    val leftInsets = WindowInsets.displayCutout
        .union(WindowInsets.navigationBars)
        .only(WindowInsetsSides.Left)
    val rightInsets = WindowInsets.displayCutout
        .union(WindowInsets.navigationBars)
        .only(WindowInsetsSides.Right)

    Row(modifier = modifier.fillMaxSize()) {
        // Left & center area: horizontal chapter scrubber bar docked along bottom edge
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            if (totalChapters > 1) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = visible,
                    enter = bottomEnter,
                    exit = bottomExit,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    BibleChapterScrubber(
                        currentBookId = currentBookId,
                        chapterNumber = chapterNumber,
                        allBooks = allBooks,
                        fontFamily = fontFamily,
                        onScrubToPassage = onScrubToPassage,
                        calloutBackgroundColor = palette.surface,
                        calloutFontSize = 12.5.sp,
                        calloutTopPadding = 0.dp,
                        calloutBottomPadding = 8.dp,
                        rowMinHeight = COMPACT_LANDSCAPE_SCRUBBER_BAR_HEIGHT,
                        rowHorizontalPadding = 12.dp,
                        rowVerticalPadding = 2.dp,
                        resetScopeTrigger = visible,
                        rowContainer = { scrubberRow ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(palette.surface)
                                    .windowInsetsPadding(leftInsets)
                                    .navigationBarsPadding(),
                            ) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                                scrubberRow()
                            }
                        },
                    )
                }
            }
        }

        // Right edge: Vertical action rail (Picker, Archive, Search, Display)
        AnimatedVisibility(
            visible = visible,
            enter = rightEnter,
            exit = rightExit,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(palette.surface)
                    .statusBarsPadding()
                    .windowInsetsPadding(rightInsets)
                    .width(COMPACT_LANDSCAPE_ACTION_RAIL_WIDTH),
            ) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(palette.hairline))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    EdgeRailActionButton(
                        icon = EditorialIcons.BookOpen,
                        label = "$bookName $chapterNumber",
                        fontFamily = fontFamily,
                        onClick = onOpenPicker,
                    )
                    EdgeRailActionButton(
                        icon = EditorialIcons.Bookmark,
                        label = "Archive",
                        fontFamily = fontFamily,
                        onClick = onOpenLibrary,
                    )
                    EdgeRailActionButton(
                        icon = EditorialIcons.Search,
                        label = "Search",
                        fontFamily = fontFamily,
                        onClick = onOpenSearch,
                    )
                    EdgeRailActionButton(
                        icon = EditorialIcons.TypographyAa,
                        label = "Display",
                        fontFamily = fontFamily,
                        onClick = onOpenDisplay,
                    )
                }
            }
        }
    }
}

@Composable
private fun EdgeRailActionButton(
    icon: ImageVector,
    label: String,
    fontFamily: FontFamily,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minWidth = 48.dp, minHeight = 52.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = palette.ink,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = label,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 10.5.sp,
                color = palette.inkSecondary,
                textAlign = TextAlign.Center,
                fontFeatureSettings = "lnum",
            ),
        )
    }
}
