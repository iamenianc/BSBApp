package com.bsbapp.web.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.web.data.BookEntity
import com.bsbapp.web.data.ChapterNumeralStyle
import com.bsbapp.web.data.FontChoice
import com.bsbapp.web.data.ReaderBounds
import com.bsbapp.web.data.ReaderSettings
import com.bsbapp.web.data.ReadingMode
import com.bsbapp.web.data.ReadingTheme
import com.bsbapp.web.theme.BsbPalette
import com.bsbapp.web.theme.EditorialIcons
import kotlin.math.roundToInt

val SquareShape = RoundedCornerShape(2.dp)

@Composable
fun EditorialButton(
    palette: BsbPalette,
    label: String,
    fontFamily: FontFamily = FontFamily.Serif,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .border(1.dp, if (selected) palette.accent else palette.hairline, SquareShape)
            .background(if (selected) palette.accentSubtle else palette.surfaceSubtle, SquareShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = if (selected) palette.accent else palette.ink,
            fontFamily = fontFamily,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
fun EditorialToggleRow(
    palette: BsbPalette,
    label: String,
    fontFamily: FontFamily,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = palette.ink, fontFamily = fontFamily, fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun EditorialStepperRow(
    palette: BsbPalette,
    label: String,
    valueText: String,
    fontFamily: FontFamily,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(label, color = palette.ink, fontFamily = fontFamily, fontSize = 14.sp)
            Text(valueText, color = palette.inkMuted, fontFamily = fontFamily, fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorialButton(palette, "−", fontFamily, onClick = onDecrement)
            EditorialButton(palette, "+", fontFamily, onClick = onIncrement)
        }
    }
}

@Composable
fun WebDockButton(
    palette: BsbPalette,
    icon: ImageVector,
    label: String,
    fontFamily: FontFamily,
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
            fontFamily = fontFamily,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val NUMBERED_HISTORY_BOOKS = setOf("1SA", "2SA", "1KI", "2KI", "1CH", "2CH")
private val SELF_CONTAINED_MT2_BOOKS = setOf("ACT", "REV")

@Composable
fun BookTitleHeader(
    book: BookEntity,
    palette: BsbPalette,
    fontFamily: FontFamily,
    fontSizeSp: Float,
) {
    val mt1 = book.mt1.trim()
    val mt2 = book.mt2.trim()
    val (eyebrow, mainTitle) = when {
        book.code in NUMBERED_HISTORY_BOOKS -> null to book.name
        book.code in SELF_CONTAINED_MT2_BOOKS -> null to mt2.ifEmpty { book.name }
        mt1.isNotEmpty() && mt2.isNotEmpty() -> mt2 to mt1
        else -> null to book.name
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!eyebrow.isNullOrBlank()) {
            Text(
                text = eyebrow.uppercase(),
                color = palette.inkSecondary,
                fontFamily = fontFamily,
                fontSize = 11.sp,
                letterSpacing = 0.14.em,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
        }
        Text(
            text = mainTitle,
            color = palette.ink,
            fontFamily = fontFamily,
            fontSize = (fontSizeSp * 1.55f).coerceIn(22f, 42f).sp,
            fontWeight = FontWeight.Normal,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(1.dp)
                .background(palette.hairline),
        )
    }
}

private enum class ScrubberScope(val label: String) {
    ALL("ALL"),
    OT("OT"),
    NT("NT"),
}

@Composable
fun ChapterScrubberBar(
    palette: BsbPalette,
    fontFamily: FontFamily,
    allBooks: List<BookEntity>,
    currentBookId: Int,
    currentChapter: Int,
    onScrubToPassage: (bookId: Int, chapter: Int) -> Unit,
) {
    var scope by remember { mutableStateOf(ScrubberScope.ALL) }
    val scopedBooks = remember(allBooks, scope) {
        when (scope) {
            ScrubberScope.ALL -> allBooks
            ScrubberScope.OT -> allBooks.filter { it.testament == "OT" }
            ScrubberScope.NT -> allBooks.filter { it.testament == "NT" }
        }
    }
    val slots = remember(scopedBooks) {
        buildList {
            for (b in scopedBooks) {
                for (ch in 1..b.chapterCount.coerceAtLeast(1)) {
                    add(Triple(b.id, b.shortName, ch))
                }
            }
        }
    }
    if (slots.size <= 1) return

    val currentIndex = remember(slots, currentBookId, currentChapter) {
        slots.indexOfFirst { it.first == currentBookId && it.third == currentChapter }.coerceAtLeast(0)
    }
    var draggingPos by remember(currentIndex) { mutableStateOf<Float?>(null) }
    val activeIdx = (draggingPos?.roundToInt() ?: currentIndex).coerceIn(0, slots.lastIndex)
    val previewSlot = slots[activeIdx]

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surface)
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .border(1.dp, palette.hairline, SquareShape)
                .background(palette.paper, SquareShape)
                .clickable {
                    scope = when (scope) {
                        ScrubberScope.ALL -> ScrubberScope.OT
                        ScrubberScope.OT -> ScrubberScope.NT
                        ScrubberScope.NT -> ScrubberScope.ALL
                    }
                }
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(scope.label, color = palette.accent, fontFamily = fontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }

        Slider(
            value = draggingPos ?: currentIndex.toFloat(),
            onValueChange = { draggingPos = it },
            onValueChangeFinished = {
                val target = slots[(draggingPos?.roundToInt() ?: currentIndex).coerceIn(0, slots.lastIndex)]
                draggingPos = null
                onScrubToPassage(target.first, target.third)
            },
            valueRange = 0f..slots.lastIndex.toFloat(),
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.hairline,
            ),
        )

        Text(
            text = "${previewSlot.second} ${previewSlot.third}",
            color = if (draggingPos != null) palette.accent else palette.inkMuted,
            fontFamily = fontFamily,
            fontSize = 11.5.sp,
            modifier = Modifier.widthIn(min = 56.dp),
            textAlign = TextAlign.End,
        )
    }
}

private enum class DisplaySheetTab(val label: String) {
    TYPE("Type"),
    PAPER("Paper"),
    READING("Reading"),
}

@Composable
fun LiveDisplaySheet(
    palette: BsbPalette,
    fontFamily: FontFamily,
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onOpenFullSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    var activeTab by remember { mutableStateOf(DisplaySheetTab.TYPE) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 760.dp)
            .background(palette.surface)
            .border(1.dp, palette.hairline, SquareShape)
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Aa", color = palette.accent, fontFamily = fontFamily, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Display & Typography", color = palette.ink, fontFamily = fontFamily, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorialButton(palette, "All Settings", fontFamily, onClick = onOpenFullSettings)
                EditorialButton(palette, "Close", fontFamily, onClick = onDismiss)
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DisplaySheetTab.entries.forEach { tab ->
                val sel = activeTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, if (sel) palette.accent else palette.hairline, SquareShape)
                        .background(if (sel) palette.accentSubtle else palette.paper, SquareShape)
                        .clickable { activeTab = tab }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tab.label, color = if (sel) palette.accent else palette.inkSecondary, fontFamily = fontFamily, fontSize = 13.sp)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (activeTab) {
                DisplaySheetTab.TYPE -> {
                    Text("Typeface", color = palette.inkSecondary, fontFamily = fontFamily, fontSize = 12.sp)
                    FontChoice.entries.chunked(3).forEach { row ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { fc ->
                                val sel = settings.fontChoice == fc
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(1.dp, if (sel) palette.accent else palette.hairline, SquareShape)
                                        .background(if (sel) palette.accentSubtle else palette.paper, SquareShape)
                                        .clickable { onUpdate { it.copy(fontChoice = fc) } }
                                        .padding(vertical = 8.dp, horizontal = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(fc.shortLabel, color = if (sel) palette.accent else palette.ink, fontFamily = fontFamily, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    EditorialStepperRow(
                        palette = palette,
                        label = "Font Size",
                        valueText = "${((settings.fontSizeSp * 10).roundToInt() / 10f)} sp",
                        fontFamily = fontFamily,
                        onDecrement = {
                            onUpdate { it.copy(fontSizeSp = (it.fontSizeSp - ReaderBounds.FONT_SIZE_STEP_SP).coerceIn(ReaderBounds.MIN_FONT_SIZE_SP, ReaderBounds.MAX_FONT_SIZE_SP)) }
                        },
                        onIncrement = {
                            onUpdate { it.copy(fontSizeSp = (it.fontSizeSp + ReaderBounds.FONT_SIZE_STEP_SP).coerceIn(ReaderBounds.MIN_FONT_SIZE_SP, ReaderBounds.MAX_FONT_SIZE_SP)) }
                        },
                    )
                    EditorialStepperRow(
                        palette = palette,
                        label = "Line Height",
                        valueText = "${((settings.lineHeightMultiplier * 100).roundToInt() / 100f)}×",
                        fontFamily = fontFamily,
                        onDecrement = {
                            onUpdate { it.copy(lineHeightMultiplier = (it.lineHeightMultiplier - ReaderBounds.LINE_HEIGHT_STEP).coerceIn(ReaderBounds.MIN_LINE_HEIGHT, ReaderBounds.MAX_LINE_HEIGHT)) }
                        },
                        onIncrement = {
                            onUpdate { it.copy(lineHeightMultiplier = (it.lineHeightMultiplier + ReaderBounds.LINE_HEIGHT_STEP).coerceIn(ReaderBounds.MIN_LINE_HEIGHT, ReaderBounds.MAX_LINE_HEIGHT)) }
                        },
                    )
                    EditorialStepperRow(
                        palette = palette,
                        label = "Margins",
                        valueText = "${(settings.marginScale * 100).roundToInt()}%",
                        fontFamily = fontFamily,
                        onDecrement = {
                            onUpdate { it.copy(marginScale = (it.marginScale - ReaderBounds.MARGIN_SCALE_STEP).coerceIn(ReaderBounds.MIN_MARGIN_SCALE, ReaderBounds.MAX_MARGIN_SCALE)) }
                        },
                        onIncrement = {
                            onUpdate { it.copy(marginScale = (it.marginScale + ReaderBounds.MARGIN_SCALE_STEP).coerceIn(ReaderBounds.MIN_MARGIN_SCALE, ReaderBounds.MAX_MARGIN_SCALE)) }
                        },
                    )
                    EditorialToggleRow(palette, "Justify Text", fontFamily, settings.justifyText) { v ->
                        onUpdate { it.copy(justifyText = v) }
                    }
                }

                DisplaySheetTab.PAPER -> {
                    ReadingTheme.entries.chunked(4).forEach { row ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { t ->
                                val sel = !settings.followSystemTheme && settings.theme == t
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(1.dp, if (sel) palette.accent else palette.hairline, SquareShape)
                                        .background(if (sel) palette.accentSubtle else palette.paper, SquareShape)
                                        .clickable { onUpdate { it.copy(theme = t, followSystemTheme = false) } }
                                        .padding(vertical = 10.dp, horizontal = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(t.shortLabel, color = if (sel) palette.accent else palette.ink, fontFamily = fontFamily, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    EditorialToggleRow(palette, "Follow System Light / Dark", fontFamily, settings.followSystemTheme) { v ->
                        onUpdate { it.copy(followSystemTheme = v) }
                    }
                    EditorialToggleRow(palette, "E-Ink Instant-Cut Mode", fontFamily, settings.eInkMode) { v ->
                        onUpdate { it.copy(eInkMode = v) }
                    }
                }

                DisplaySheetTab.READING -> {
                    Text("Reading Flow", color = palette.inkSecondary, fontFamily = fontFamily, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReadingMode.entries.forEach { mode ->
                            EditorialButton(palette, mode.label, fontFamily, selected = settings.readingMode == mode) {
                                onUpdate { it.copy(readingMode = mode) }
                            }
                        }
                    }
                    Text("Chapter Numerals", color = palette.inkSecondary, fontFamily = fontFamily, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChapterNumeralStyle.entries.forEach { style ->
                            EditorialButton(palette, style.label, fontFamily, selected = settings.chapterNumeralStyle == style) {
                                onUpdate { it.copy(chapterNumeralStyle = style) }
                            }
                        }
                    }
                    EditorialToggleRow(palette, "Words of Jesus in Red", fontFamily, settings.redLetterEnabled) { v ->
                        onUpdate { it.copy(redLetterEnabled = v) }
                    }
                    EditorialToggleRow(palette, "Inline Verse Numbers", fontFamily, settings.showVerseNumbers) { v ->
                        onUpdate { it.copy(showVerseNumbers = v) }
                    }
                    EditorialToggleRow(palette, "Section Headings", fontFamily, settings.showSectionHeadings) { v ->
                        onUpdate { it.copy(showSectionHeadings = v) }
                    }
                }
            }
        }
    }
}
