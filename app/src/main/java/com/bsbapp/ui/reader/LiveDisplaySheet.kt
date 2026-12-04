package com.bsbapp.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.PageTapMode
import com.bsbapp.data.prefs.ReaderBounds
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class DisplaySheetTab(val label: String) {
    TYPE("Type"),
    PAPER("Paper"),
    READING("Reading"),
}

/**
 * Resizable, Tabbed Live Quick Display (Aa) Sheet (Items #10, #11, #12, #15):
 * - Portrait mode uses [ResizableEditorialSheet] (50% Half-Screen <-> 86% Expanded <-> Dismiss).
 * - Clean 48dp 3-tab strip (`Type · Paper · Reading`) with wide typography ranges
 *   (11–38 sp, 1.15×–2.25×, 25%–225%), Page-Turn Taps, and Chapter Numerals.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveDisplaySheet(
    settings: ReaderSettings,
    viewModel: ReaderViewModel,
    isSideSheet: Boolean,
    isFlexBottomDeck: Boolean,
    maxPortraitHeightDp: Dp,
    sideSheetWidthDp: Dp = 340.dp,
    onOpenFullSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(settings.fontChoice)
    val effectiveSp = settings.fontSizeSp * LocalDensity.current.fontScale
    var activeTab by remember { mutableStateOf(DisplaySheetTab.TYPE) }

    val formattedSizeSp = if (abs(settings.fontSizeSp - settings.fontSizeSp.roundToInt()) < 0.05f) {
        "${settings.fontSizeSp.roundToInt()} sp"
    } else {
        String.format(Locale.US, "%.1f sp", settings.fontSizeSp)
    }

    AdaptiveEditorialSheet(
        isSideSheet = isSideSheet,
        isFlexBottomDeck = isFlexBottomDeck,
        maxPortraitHeightDp = maxPortraitHeightDp,
        sideSheetWidthDp = sideSheetWidthDp,
        closeContentDescription = "Close display controls",
        onDismiss = onDismiss,
        headerTitle = {
            BasicText(
                text = "Aa",
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accent,
                ),
            )
            BasicText(
                text = "Display & Typography",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.ink,
                ),
            )
        },
        modifier = modifier,
    ) {
        // 48dp Tab strip (fontScale-safe with maxLines = 2)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surfaceSubtle)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            DisplaySheetTab.entries.forEach { tab ->
                val active = activeTab == tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { activeTab = tab }
                        .padding(top = 10.dp, bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = tab.label,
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
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.7f)
                            .height(2.dp)
                            .background(if (active) palette.accent else Color.Transparent)
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (activeTab) {
                DisplaySheetTab.TYPE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiveSectionHeader("TYPEFACE", fontFamily)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FontChoice.entries.chunked(3).forEach { rowChoices ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowChoices.forEach { choice ->
                                        val active = settings.fontChoice == choice
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (active) palette.accentSubtle else palette.paper)
                                                .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(6.dp))
                                                .clickable { viewModel.updateFontChoice(choice) }
                                                .padding(horizontal = 6.dp, vertical = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            BasicText(
                                                text = choice.shortLabel,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                style = TextStyle(
                                                    fontFamily = BsbFonts.forChoice(choice),
                                                    fontSize = 13.5.sp,
                                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (active) palette.accent else palette.ink,
                                                    textAlign = TextAlign.Center,
                                                ),
                                            )
                                        }
                                    }
                                    repeat(3 - rowChoices.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        EditorialSliderControl(
                            label = "Type Size",
                            valueText = formattedSizeSp,
                            badgeText = if (effectiveSp >= LARGE_PRINT_THRESHOLD_SP) "Large-Print" else null,
                            value = settings.fontSizeSp,
                            valueRange = ReaderBounds.MIN_FONT_SIZE_SP..ReaderBounds.MAX_FONT_SIZE_SP,
                            stepDelta = ReaderBounds.FONT_SIZE_STEP_SP,
                            fontFamily = fontFamily,
                            onLivePreview = { viewModel.previewFontSize(it) },
                            onCommit = { viewModel.updateFontSize(it) },
                        )

                        EditorialSliderControl(
                            label = "Line Spacing",
                            valueText = "${String.format(Locale.US, "%.2f", settings.lineHeightMultiplier)}×",
                            value = settings.lineHeightMultiplier,
                            valueRange = ReaderBounds.MIN_LINE_HEIGHT..ReaderBounds.MAX_LINE_HEIGHT,
                            stepDelta = ReaderBounds.LINE_HEIGHT_STEP,
                            fontFamily = fontFamily,
                            onLivePreview = { viewModel.previewLineHeight(it) },
                            onCommit = { viewModel.updateLineHeight(it) },
                        )

                        EditorialSliderControl(
                            label = "Page Margins",
                            valueText = "${(settings.marginScale * 100).roundToInt()}%",
                            value = settings.marginScale,
                            valueRange = ReaderBounds.MIN_MARGIN_SCALE..ReaderBounds.MAX_MARGIN_SCALE,
                            stepDelta = ReaderBounds.MARGIN_SCALE_STEP,
                            fontFamily = fontFamily,
                            onLivePreview = { viewModel.previewMarginScale(it) },
                            onCommit = { viewModel.updateMarginScale(it) },
                        )

                        EditorialSliderControl(
                            label = "Landscape Width",
                            valueText = "${(settings.landscapeWidthFraction * 100).roundToInt()}%",
                            value = settings.landscapeWidthFraction,
                            valueRange = ReaderBounds.MIN_LANDSCAPE_WIDTH_FRACTION..ReaderBounds.MAX_LANDSCAPE_WIDTH_FRACTION,
                            stepDelta = ReaderBounds.LANDSCAPE_WIDTH_STEP,
                            fontFamily = fontFamily,
                            onLivePreview = { viewModel.previewLandscapeWidthFraction(it) },
                            onCommit = { viewModel.updateLandscapeWidthFraction(it) },
                        )

                        ArchivalSwitchRow(
                            title = "Justified Prose & Hyphenation",
                            subtitle = "Disabled automatically on narrow columns to prevent spacing rivers",
                            checked = settings.justifyText,
                            fontFamily = fontFamily,
                            onToggle = { viewModel.updateJustifyText(it) },
                        )
                    }
                }
                DisplaySheetTab.PAPER -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiveSectionHeader("PAPER PALETTE", fontFamily)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ReadingTheme.entries.forEach { theme ->
                                ThemeSwatchChip(
                                    theme = theme,
                                    active = !settings.followSystemTheme && settings.theme == theme,
                                    fontFamily = fontFamily,
                                    compact = true,
                                    onClick = { viewModel.updateTheme(theme) },
                                )
                            }
                        }

                        ArchivalSwitchRow(
                            title = "Follow System Light / Dark",
                            subtitle = null,
                            checked = settings.followSystemTheme,
                            fontFamily = fontFamily,
                            onToggle = { viewModel.updateFollowSystemTheme(it) },
                        )

                        if (settings.followSystemTheme) {
                            LiveSectionHeader("PREFERRED LIGHT PAPER", fontFamily)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ReadingTheme.entries.filter { !it.isDark }.forEach { opt ->
                                    val active = settings.preferredLightTheme == opt
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (active) palette.accentSubtle else palette.paper)
                                            .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(6.dp))
                                            .clickable { viewModel.updatePreferredLightDarkThemes(opt, settings.preferredDarkTheme) }
                                            .padding(horizontal = 6.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BasicText(
                                            text = opt.shortLabel,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(
                                                fontFamily = fontFamily,
                                                fontSize = 12.sp,
                                                color = if (active) palette.accent else palette.inkSecondary,
                                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                                textAlign = TextAlign.Center,
                                            ),
                                        )
                                    }
                                }
                            }
                            LiveSectionHeader("PREFERRED DARK PAPER", fontFamily)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ReadingTheme.entries.filter { it.isDark }.forEach { opt ->
                                    val active = settings.preferredDarkTheme == opt
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (active) palette.accentSubtle else palette.paper)
                                            .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(6.dp))
                                            .clickable { viewModel.updatePreferredLightDarkThemes(settings.preferredLightTheme, opt) }
                                            .padding(horizontal = 6.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BasicText(
                                            text = opt.shortLabel,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(
                                                fontFamily = fontFamily,
                                                fontSize = 12.sp,
                                                color = if (active) palette.accent else palette.inkSecondary,
                                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                                textAlign = TextAlign.Center,
                                            ),
                                        )
                                    }
                                }
                            }
                        }

                        Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))

                        EditorialSliderControl(
                            label = "Screen Brightness",
                            valueText = if (settings.brightnessOverride < 0f) "System" else "${(settings.brightnessOverride * 100).roundToInt()}%",
                            value = if (settings.brightnessOverride < 0f) 0.5f else settings.brightnessOverride,
                            valueRange = 0.05f..1.0f,
                            stepDelta = null,
                            fontFamily = fontFamily,
                            resetLabel = if (settings.brightnessOverride >= 0f) "Reset" else null,
                            onReset = { viewModel.updateBrightnessOverride(-1f) },
                            onLivePreview = { viewModel.previewBrightnessOverride(it) },
                            onCommit = { viewModel.updateBrightnessOverride(it) },
                        )

                        ArchivalSwitchRow(
                            title = "E-Ink Instant-Cut Mode",
                            subtitle = "Disables animations for crisp e-paper page turns",
                            checked = settings.eInkMode,
                            fontFamily = fontFamily,
                            onToggle = { viewModel.updateEInkMode(it) },
                        )
                    }
                }
                DisplaySheetTab.READING -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiveSectionHeader("READING MODE", fontFamily)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ReadingMode.entries.forEach { mode ->
                                val active = settings.readingMode == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) palette.accentSubtle else palette.paper)
                                        .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(6.dp))
                                        .clickable { viewModel.updateReadingMode(mode) }
                                        .padding(vertical = 10.dp, horizontal = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BasicText(
                                        text = mode.label,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (active) palette.accent else palette.ink,
                                            textAlign = TextAlign.Center,
                                        ),
                                    )
                                }
                            }
                        }

                        LiveSectionHeader("PAGE-TURN TAPS", fontFamily)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PageTapMode.entries.forEach { mode ->
                                val active = settings.pageTapMode == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) palette.accentSubtle else palette.paper)
                                        .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(6.dp))
                                        .clickable { viewModel.updatePageTapMode(mode) }
                                        .padding(vertical = 8.dp, horizontal = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BasicText(
                                        text = mode.label,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 12.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (active) palette.accent else palette.ink,
                                            textAlign = TextAlign.Center,
                                        ),
                                    )
                                }
                            }
                        }
                        BasicText(
                            text = settings.pageTapMode.subtitle,
                            style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, color = palette.inkSecondary),
                        )

                        LiveSectionHeader("CHAPTER NUMERALS", fontFamily)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChapterNumeralStyle.entries.forEach { style ->
                                val active = settings.chapterNumeralStyle == style
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) palette.accentSubtle else palette.paper)
                                        .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(6.dp))
                                        .clickable { viewModel.updateChapterNumeralStyle(style) }
                                        .padding(vertical = 8.dp, horizontal = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BasicText(
                                        text = style.label,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (active) palette.accent else palette.ink,
                                            textAlign = TextAlign.Center,
                                        ),
                                    )
                                }
                            }
                        }

                        ArchivalSwitchRow(
                            title = "Volume Keys Turn Pages",
                            subtitle = "Use hardware Volume Up / Down to turn pages or step smoothly",
                            checked = settings.volumeKeyPageTurn,
                            fontFamily = fontFamily,
                            onToggle = { viewModel.updateVolumeKeyPageTurn(it) },
                        )
                        ArchivalSwitchRow(
                            title = "Pinch to Resize Text",
                            subtitle = "Use two-finger pinch gestures on the page to adjust type size",
                            checked = settings.pinchToResizeFont,
                            fontFamily = fontFamily,
                            onToggle = { viewModel.updatePinchToResizeFont(it) },
                        )

                        Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))
                        LiveSectionHeader("TEXT PRESENTATION", fontFamily)

                        ArchivalSwitchRow(
                            title = "Inline Verse Numbers",
                            subtitle = null,
                            checked = settings.showVerseNumbers,
                            fontFamily = fontFamily,
                            onToggle = { viewModel.updateShowVerseNumbers(it) },
                        )
                        ArchivalSwitchRow(
                            title = "Editorial Section Headings",
                            subtitle = null,
                            checked = settings.showSectionHeadings,
                            fontFamily = fontFamily,
                            onToggle = { viewModel.updateShowSectionHeadings(it) },
                        )
                        ArchivalSwitchRow(
                            title = "Words of Jesus (Red-Letter)",
                            subtitle = null,
                            checked = settings.redLetterEnabled,
                            fontFamily = fontFamily,
                            onToggle = { viewModel.updateRedLetter(it) },
                        )

                        Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.paper)
                                .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                .clickable(onClick = onOpenFullSettings)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = "Study Archive, Backup & Colophon →",
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.accent,
                                ),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
