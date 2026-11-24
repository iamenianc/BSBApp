package com.bsbapp.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.data.repository.CrossRefPreview
import com.bsbapp.data.user.RibbonEntity
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.BsbPalettes
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlin.math.roundToInt

/**
 * Item 3: Swipe-down-to-dismiss modifier for portrait bottom sheets.
 */
private fun Modifier.swipeDownToDismiss(
    enabled: Boolean,
    onDismiss: () -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    this.pointerInput(onDismiss) {
        val thresholdPx = 48.dp.toPx()
        val flingVelocityPx = 300.dp.toPx()
        var totalDragY = 0f
        val velocityTracker = VelocityTracker()
        detectVerticalDragGestures(
            onDragStart = {
                totalDragY = 0f
                velocityTracker.resetTracking()
            },
            onVerticalDrag = { change, dragAmount ->
                if (dragAmount > 0f || totalDragY > 0f) {
                    totalDragY = (totalDragY + dragAmount).coerceAtLeast(0f)
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                }
            },
            onDragEnd = {
                val vy = velocityTracker.calculateVelocity().y
                if (totalDragY > thresholdPx || vy > flingVelocityPx) {
                    onDismiss()
                }
                totalDragY = 0f
            },
            onDragCancel = {
                totalDragY = 0f
            },
        )
    }
}

@Composable
private fun SheetDragHandlePill() {
    val palette = LocalBsbPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 7.dp, bottom = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(palette.hairline)
        )
    }
}

/**
 * Crafted editorial pill toggle with smooth thumb glide & color interpolation,
 * respecting LocalInstantCutMotion for E-Ink displays, plus TalkBack Role.Switch semantics (Polish #8).
 */
@Composable
fun ArchivalSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    fontFamily: FontFamily,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val instantCut = LocalInstantCutMotion.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) palette.accent else palette.surfaceSubtle,
        animationSpec = if (instantCut) snap() else tween(160),
        label = "switchTrack",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) palette.accent else palette.inkMuted.copy(alpha = 0.50f),
        animationSpec = if (instantCut) snap() else tween(160),
        label = "switchBorder",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) palette.paper else palette.inkSecondary,
        animationSpec = if (instantCut) snap() else tween(160),
        label = "switchThumb",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = if (instantCut) snap() else tween(160),
        label = "switchThumbOffset",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onToggle,
            )
            .semantics {
                stateDescription = if (checked) "On" else "Off"
            }
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 14.dp)) {
            BasicText(
                text = title,
                style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, color = palette.ink),
            )
            if (!subtitle.isNullOrBlank()) {
                BasicText(
                    text = subtitle,
                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, lineHeight = 16.sp, color = palette.inkSecondary),
                )
            }
        }
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(trackColor)
                .border(1.dp, borderColor, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}

/**
 * Buffered 60fps live editorial slider with − / + fine-step buttons (Polish #8):
 * drags preview smoothly in-memory with zero DataStore writes and commit cleanly on release!
 */
@Composable
fun EditorialSliderControl(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    stepDelta: Float?,
    fontFamily: FontFamily,
    onLivePreview: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    badgeText: String? = null,
    resetLabel: String? = null,
    onReset: (() -> Unit)? = null,
) {
    val palette = LocalBsbPalette.current
    var buffered by remember(value) { mutableFloatStateOf(value) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(
                    text = label,
                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, color = palette.ink),
                )
                if (badgeText != null) {
                    BasicText(
                        text = badgeText,
                        style = TextStyle(fontFamily = fontFamily, fontSize = 11.sp, fontStyle = FontStyle.Italic, color = palette.accent),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(
                    text = valueText,
                    style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.inkMuted, fontFeatureSettings = "lnum"),
                )
                if (resetLabel != null && onReset != null) {
                    BasicText(
                        text = resetLabel,
                        style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.accent, fontWeight = FontWeight.Medium),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 32.dp)
                            .clickable(onClick = onReset)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (stepDelta != null) {
                StepIconButton(
                    icon = EditorialIcons.Minus,
                    contentDescription = "Decrease $label",
                    onClick = {
                        val next = (buffered - stepDelta).coerceIn(valueRange.start, valueRange.endInclusive)
                        buffered = next
                        onLivePreview(next)
                        onCommit(next)
                    },
                )
            }
            Slider(
                value = buffered.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = { v ->
                    buffered = v
                    onLivePreview(v)
                },
                onValueChangeFinished = {
                    onCommit(buffered)
                },
                valueRange = valueRange,
                colors = SliderDefaults.colors(
                    thumbColor = palette.accent,
                    activeTrackColor = palette.accent,
                    inactiveTrackColor = palette.hairline,
                ),
                modifier = Modifier.weight(1f),
            )
            if (stepDelta != null) {
                StepIconButton(
                    icon = EditorialIcons.Plus,
                    contentDescription = "Increase $label",
                    onClick = {
                        val next = (buffered + stepDelta).coerceIn(valueRange.start, valueRange.endInclusive)
                        buffered = next
                        onLivePreview(next)
                        onCommit(next)
                    },
                )
            }
        }
    }
}

@Composable
private fun StepIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(palette.paper)
            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = palette.inkSecondary, modifier = Modifier.size(16.dp))
    }
}

/**
 * Shared paper palette swatch with guaranteed contrasting outline across light/dark surfaces.
 */
@Composable
fun ThemeSwatchChip(
    theme: ReadingTheme,
    active: Boolean,
    fontFamily: FontFamily,
    onClick: () -> Unit,
    compact: Boolean = false,
) {
    val palette = LocalBsbPalette.current
    val p = BsbPalettes.forTheme(theme)
    val borderColor = when {
        active -> palette.accent
        theme.isDark != palette.isDark -> palette.ink.copy(alpha = 0.50f)
        else -> palette.inkMuted.copy(alpha = 0.45f)
    }
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = if (compact) 36.dp else 40.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(p.paper)
            .border(if (active) 2.dp else 1.dp, borderColor, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 7.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier
                .size(11.dp)
                .clip(CircleShape)
                .background(p.ink)
                .border(0.5.dp, p.inkMuted.copy(alpha = 0.4f), CircleShape)
        )
        BasicText(
            text = theme.label,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = if (compact) 12.sp else 12.5.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = p.ink,
            ),
        )
    }
}

/**
 * Unified Running Margin Header <-> Interactive Top Chrome Bar (Polish #5):
 * - Fixed 44dp height inside a stable system-bar inset slot -> ZERO vertical shift when summoning chrome!
 * - Eliminates the duplicate book/chapter header bar completely.
 */
@Composable
fun UnifiedReaderHeader(
    bookName: String,
    chapterNumber: Int,
    chromeVisible: Boolean,
    returnPoint: JumpReturnPoint?,
    fontChoice: FontChoice,
    horizontalPadding: Dp,
    onOpenPicker: () -> Unit,
    onReturnClick: () -> Unit,
    onToggleChrome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val instantCut = LocalInstantCutMotion.current

    val bgColor by animateColorAsState(
        targetValue = if (chromeVisible) palette.surface else Color.Transparent,
        animationSpec = if (instantCut) snap() else tween(180),
        label = "headerBg",
    )
    val hairlineColor by animateColorAsState(
        targetValue = if (chromeVisible) palette.hairline else Color.Transparent,
        animationSpec = if (instantCut) snap() else tween(180),
        label = "headerHairline",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(bgColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .clickable(onClick = onOpenPicker)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (chromeVisible) {
                    BasicText(
                        text = "$bookName $chapterNumber ▾",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.ink,
                        ),
                    )
                } else {
                    BasicText(
                        text = "${bookName.uppercase()}  ·  CH. $chapterNumber",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.14.sp,
                            color = palette.inkMuted,
                        ),
                    )
                }
            }

            if (returnPoint != null) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (chromeVisible) palette.paper else palette.surface)
                        .border(1.dp, palette.hairline, RoundedCornerShape(18.dp))
                        .clickable(onClick = onReturnClick)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = EditorialIcons.ReturnArrow,
                        contentDescription = "Return to prior passage",
                        tint = palette.accent,
                        modifier = Modifier.size(14.dp),
                    )
                    BasicText(
                        text = returnPoint.label,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 11.5.sp,
                            color = if (chromeVisible) palette.ink else palette.accent,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                        .clickable(onClick = onToggleChrome)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    BasicText(
                        text = "BSB",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 10.sp,
                            letterSpacing = 0.14.sp,
                            color = if (chromeVisible) palette.inkSecondary else palette.inkMuted,
                        ),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(hairlineColor))
    }
}

/**
 * Thumb-reach bottom dock with flat surface + hairline border (Rules 12 & 14).
 */
@Composable
fun ReaderBottomDock(
    bookName: String,
    chapterNumber: Int,
    fontChoice: FontChoice,
    onOpenPicker: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDisplay: () -> Unit,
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 8.dp),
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
                icon = EditorialIcons.Ribbon,
                label = "Ribbons",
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
                icon = EditorialIcons.Sliders,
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
            .defaultMinSize(minWidth = 48.dp, minHeight = 50.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 5.dp),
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 11.sp,
                color = palette.inkSecondary,
            ),
        )
    }
}

/**
 * Coordinated single bottom status slot combining transient status toasts & VersePeekPill
 * with AnimatedContent so they NEVER visually collide (Polish #7).
 */
private sealed interface BottomStatusState {
    data object Empty : BottomStatusState
    data class Toast(val message: String) : BottomStatusState
    data class Peek(val cue: VersePeekCue) : BottomStatusState
}

@Composable
fun CoordinatedBottomStatusSlot(
    transientMessage: String?,
    versePeek: VersePeekCue?,
    ribbons: List<RibbonEntity>,
    fontChoice: FontChoice,
    isNarrowScreen: Boolean,
    onOpenPicker: () -> Unit,
    onOpenReferences: (VersePeekCue) -> Unit,
    onAddNote: () -> Unit,
    onDropRibbon: (RibbonEntity, VersePeekCue) -> Unit,
    onSummonChrome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val instantCut = LocalInstantCutMotion.current

    val state: BottomStatusState = when {
        transientMessage != null -> BottomStatusState.Toast(transientMessage)
        versePeek != null -> BottomStatusState.Peek(versePeek)
        else -> BottomStatusState.Empty
    }

    AnimatedContent(
        targetState = state,
        transitionSpec = {
            if (instantCut) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (fadeIn(tween(170)) + slideInVertically(tween(180)) { it / 4 }) togetherWith
                    (fadeOut(tween(130)) + slideOutVertically(tween(140)) { it / 4 })
            }
        },
        label = "bottomStatusSlot",
        modifier = modifier,
    ) { target ->
        when (target) {
            is BottomStatusState.Empty -> Unit
            is BottomStatusState.Toast -> {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.hairline, RoundedCornerShape(22.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(palette.accent))
                    BasicText(
                        text = target.message,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 13.sp,
                            color = palette.ink,
                        ),
                    )
                }
            }
            is BottomStatusState.Peek -> {
                VersePeekPill(
                    peek = target.cue,
                    ribbons = ribbons,
                    fontChoice = fontChoice,
                    isNarrowScreen = isNarrowScreen,
                    onOpenPicker = onOpenPicker,
                    onOpenReferences = { onOpenReferences(target.cue) },
                    onAddNote = onAddNote,
                    onDropRibbon = { r -> onDropRibbon(r, target.cue) },
                    onSummonChrome = onSummonChrome,
                )
            }
        }
    }
}

/**
 * Refined Verse-Peek Pill with airy pill geometry & clear hierarchy between verse coordinate
 * and tonal study chips (no cramped 5-divider strip — Polish #7).
 */
@Composable
fun VersePeekPill(
    peek: VersePeekCue,
    ribbons: List<RibbonEntity>,
    fontChoice: FontChoice,
    isNarrowScreen: Boolean,
    onOpenPicker: () -> Unit,
    onOpenReferences: () -> Unit,
    onAddNote: () -> Unit,
    onDropRibbon: (RibbonEntity) -> Unit,
    onSummonChrome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val instantCut = LocalInstantCutMotion.current
    val hasRefs = peek.footnoteCount > 0 || peek.crossRefCount > 0
    var showRibbonStrip by remember(peek.blockId, peek.verseNumber) { mutableStateOf(false) }

    val coordinateText = if (isNarrowScreen) peek.shortCoordinateLabel else peek.coordinateLabel

    Column(
        modifier = modifier.padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Optional floating ribbon strip hovering cleanly above the main pill
        AnimatedVisibility(
            visible = showRibbonStrip && ribbons.isNotEmpty(),
            enter = if (instantCut) EnterTransition.None else fadeIn(tween(150)) + slideInVertically(tween(160)) { it / 3 },
            exit = if (instantCut) ExitTransition.None else fadeOut(tween(120)),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.hairline, RoundedCornerShape(18.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ribbons.forEach { ribbon ->
                    val rColor = palette.ribbonColor(ribbon.colorKey)
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 34.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.paper)
                            .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                            .clickable {
                                showRibbonStrip = false
                                onDropRibbon(ribbon)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(rColor))
                        BasicText(
                            text = ribbon.name,
                            style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.ink),
                        )
                    }
                }
            }
        }

        // Main cohesive pill with contrasting surface/border separation
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(palette.surface)
                .border(1.dp, palette.inkMuted.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Primary focal coordinate -> 1-tap Picker
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenPicker)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                BasicText(
                    text = coordinateText,
                    maxLines = 1,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.ink,
                    ),
                )
                BasicText(
                    text = "▾",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.sp, color = palette.inkMuted),
                )
            }

            if (hasRefs) {
                val refLabel = buildString {
                    if (peek.footnoteCount > 0) append("${peek.footnoteCount}†")
                    if (peek.footnoteCount > 0 && peek.crossRefCount > 0) append(" · ")
                    if (peek.crossRefCount > 0) append("${peek.crossRefCount}‡")
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 34.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.accentSubtle)
                        .clickable(onClick = onOpenReferences)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = refLabel,
                        maxLines = 1,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 12.sp,
                            color = palette.accent,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }

            if (ribbons.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 34.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (showRibbonStrip) palette.accentSubtle else palette.paper.copy(alpha = 0.72f))
                        .clickable {
                            if (ribbons.size == 1) onDropRibbon(ribbons.first()) else showRibbonStrip = !showRibbonStrip
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = EditorialIcons.Ribbon,
                        contentDescription = "Drop ribbon here",
                        tint = if (showRibbonStrip) palette.accent else palette.inkSecondary,
                        modifier = Modifier.size(13.5.dp),
                    )
                    BasicText(
                        text = "Ribbon",
                        maxLines = 1,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 12.sp,
                            color = if (showRibbonStrip) palette.accent else palette.inkSecondary,
                        ),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 34.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (peek.noteCount > 0) palette.accentSubtle else palette.paper.copy(alpha = 0.72f))
                    .clickable(onClick = onAddNote)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = if (peek.noteCount > 0) "Note (${peek.noteCount})" else "+ Note",
                    maxLines = 1,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 12.sp,
                        color = if (peek.noteCount > 0) palette.accent else palette.inkSecondary,
                        fontWeight = if (peek.noteCount > 0) FontWeight.Medium else FontWeight.Normal,
                    ),
                )
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onSummonChrome),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = EditorialIcons.Sliders,
                    contentDescription = "Open navigation controls",
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Streamlined 2-Tier Floating Editorial Selection Bar (Polish #6):
 * - Tier 1: Verse coordinate badge, compact scope pills (Verse, +1v, -1v), and primary actions (Note, Copy, Share, Save, Close).
 * - Tier 2: Pigment swatches with active ring + check on current highlight, plus remembered segmented Wash · Pen · Bar toggle.
 */
@Composable
fun CompactSelectionBar(
    bookName: String,
    selection: ActiveWordSelection,
    lastHighlightStyle: String,
    copyFormat: CopyFormat,
    fontChoice: FontChoice,
    isCompactLandscape: Boolean,
    onNudgeStart: (Int) -> Unit,
    onNudgeEnd: (Int) -> Unit,
    onExpandWholeVerse: () -> Unit,
    onNudgeVerseRange: (Int) -> Unit,
    onSelectHighlightStyle: (String) -> Unit,
    onApplyHighlight: (colorKey: String, styleKey: String) -> Unit,
    onUpdateHighlightStyle: (styleKey: String) -> Unit = {},
    onRemoveHighlight: () -> Unit,
    onAddNote: () -> Unit,
    onCopy: (CopyFormat) -> Unit,
    onShare: (CopyFormat) -> Unit,
    onBookmark: () -> Unit,
    onChangeCopyFormat: (CopyFormat) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    var selectedStyle by remember(selection.existingHighlightStyleKey, lastHighlightStyle) {
        mutableStateOf(selection.existingHighlightStyleKey ?: lastHighlightStyle.ifBlank { "WASH" })
    }
    var showCopyFormats by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = if (isCompactLandscape) 16.dp else 10.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.surface)
            .border(1.dp, palette.inkMuted.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
    ) {
        // Tier 1: Coordinate badge + compact scope pills + primary editorial actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                BasicText(
                    text = selection.formatVerseRange(bookName),
                    maxLines = 1,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accent,
                    ),
                )
                Spacer(Modifier.width(2.dp))
                if (!selection.isMultiVerseOrWholeVerse) {
                    SmallChip("‹ Start", fontFamily) { onNudgeStart(-1) }
                    if (selection.endWordIdx > selection.startWordIdx) {
                        SmallChip("Start ›", fontFamily) { onNudgeStart(1) }
                        SmallChip("‹ End", fontFamily) { onNudgeEnd(-1) }
                    }
                    SmallChip("End ›", fontFamily) { onNudgeEnd(1) }
                    SmallChip("Verse", fontFamily, onClick = onExpandWholeVerse)
                    SmallChip("+1v", fontFamily) { onNudgeVerseRange(1) }
                } else {
                    if (selection.startVerse > 1) {
                        SmallChip("‹ Start", fontFamily) { onNudgeStart(-1) }
                    }
                    if (selection.endVerse > selection.startVerse) {
                        SmallChip("Start ›", fontFamily) { onNudgeStart(1) }
                        SmallChip("−1v", fontFamily) { onNudgeVerseRange(-1) }
                    }
                    SmallChip("+1v", fontFamily) { onNudgeVerseRange(1) }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                SelectionIconAction(EditorialIcons.Note, "Note", onAddNote)
                SelectionIconAction(EditorialIcons.Copy, "Copy") { onCopy(copyFormat) }
                SelectionIconAction(EditorialIcons.Share, "Share") { onShare(copyFormat) }
                SelectionIconAction(EditorialIcons.Ribbon, "Bookmark", onBookmark)
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(EditorialIcons.Close, contentDescription = "Clear selection", tint = palette.inkSecondary, modifier = Modifier.size(17.dp))
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))

        // Tier 2: Archival pigment swatches (active ring + check on current highlight) + segmented Wash·Pen·Bar + Copy format cue
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("OCHRE", "SAGE", "SLATE", "ROSE").forEach { key ->
                    val pig = palette.highlightFor(key)
                    val isCurrentColor = selection.existingHighlightColorKey == key
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (isCurrentColor) 2.dp else 1.dp,
                                color = if (isCurrentColor) palette.ink else palette.hairline,
                                shape = CircleShape,
                            )
                            .padding(if (isCurrentColor) 2.5.dp else 0.dp)
                            .clip(CircleShape)
                            .background(pig.swatch)
                            .clickable {
                                onSelectHighlightStyle(selectedStyle)
                                onApplyHighlight(key, selectedStyle)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isCurrentColor) {
                            Icon(
                                imageVector = EditorialIcons.Check,
                                contentDescription = "Active highlight",
                                tint = palette.paper,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
                if (selection.existingHighlightId != null) {
                    SmallChip("Clear", fontFamily, onClick = onRemoveHighlight)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // Segmented Wash · Pen · Bar toggle (remembers last used style across selections!)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.paper)
                        .border(1.dp, palette.hairline, RoundedCornerShape(6.dp)),
                ) {
                    listOf("WASH" to "Wash", "UNDERLINE" to "Pen", "MARGIN_BAR" to "Bar").forEach { (key, label) ->
                        val active = selectedStyle == key
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .background(if (active) palette.accentSubtle else Color.Transparent)
                                .clickable {
                                    selectedStyle = key
                                    onSelectHighlightStyle(key)
                                    if (selection.existingHighlightId != null) {
                                        onUpdateHighlightStyle(key)
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = label,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 11.5.sp,
                                    color = if (active) palette.accent else palette.inkSecondary,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                            )
                        }
                    }
                }

                // Quiet toggle for CopyFormat picker if reader wants a different format
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 34.dp, minHeight = 36.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (showCopyFormats) palette.accentSubtle else Color.Transparent)
                        .clickable { showCopyFormats = !showCopyFormats },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        EditorialIcons.Sliders,
                        contentDescription = "Copy format options",
                        tint = if (showCopyFormats) palette.accent else palette.inkMuted,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        if (showCopyFormats) {
            Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CopyFormat.entries.forEach { fmt ->
                    val active = copyFormat == fmt
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (active) palette.accentSubtle else palette.paper)
                            .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(5.dp))
                            .clickable {
                                onChangeCopyFormat(fmt)
                                onCopy(fmt)
                                showCopyFormats = false
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = fmt.label,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 11.5.sp,
                                color = if (active) palette.accent else palette.inkSecondary,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallChip(
    label: String,
    fontFamily: FontFamily,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(palette.paper)
            .border(1.dp, palette.hairline, RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 11.5.sp,
                color = palette.ink,
            ),
        )
    }
}

@Composable
private fun SelectionIconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = palette.ink, modifier = Modifier.size(17.dp))
    }
}

/**
 * Live Quick Display (Aa) Sheet overlaying Scripture with debounced 60fps sliders & −/+ fine controls (Polish #8).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveDisplaySheet(
    settings: ReaderSettings,
    viewModel: ReaderViewModel,
    isSideSheet: Boolean,
    isFlexBottomDeck: Boolean,
    maxPortraitHeightDp: Dp,
    onOpenFullSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(settings.fontChoice)
    val effectiveSp = settings.fontSizeSp * LocalDensity.current.fontScale

    val containerMod = when {
        isFlexBottomDeck -> modifier
            .fillMaxSize()
            .background(palette.surface)
            .navigationBarsPadding()
        isSideSheet -> modifier
            .width(340.dp)
            .fillMaxHeight()
            .background(palette.surface)
            .displayCutoutPadding()
            .statusBarsPadding()
            .navigationBarsPadding()
        else -> modifier
            .fillMaxWidth()
            .heightIn(max = maxPortraitHeightDp)
            .background(palette.surface)
            .navigationBarsPadding()
    }

    Row(modifier = containerMod) {
        if (isSideSheet && !isFlexBottomDeck) {
            Box(Modifier.width(1.dp).fillMaxHeight().background(palette.hairline))
        }
        Column(modifier = Modifier.weight(1f)) {
            if (!isSideSheet || isFlexBottomDeck) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
            }
            if (!isSideSheet && !isFlexBottomDeck) {
                SheetDragHandlePill()
            }

            // Header (swipe down to dismiss in portrait mode — Item 3)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .swipeDownToDismiss(enabled = !isSideSheet && !isFlexBottomDeck, onDismiss = onDismiss)
                    .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.ink,
                        ),
                    )
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        EditorialIcons.Close,
                        contentDescription = "Close display controls",
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 1. Paper Palette Swatches + Follow System
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiveSectionHeader("PAPER PALETTE", fontFamily)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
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
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ReadingTheme.entries.filter { !it.isDark }.forEach { opt ->
                                val active = settings.preferredLightTheme == opt
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (active) palette.accentSubtle else palette.paper)
                                        .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(4.dp))
                                        .clickable { viewModel.updatePreferredLightDarkThemes(opt, settings.preferredDarkTheme) }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BasicText(
                                        text = opt.label.substringBefore(" "),
                                        maxLines = 1,
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 11.sp,
                                            color = if (active) palette.accent else palette.inkSecondary,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                    )
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ReadingTheme.entries.filter { it.isDark }.forEach { opt ->
                                val active = settings.preferredDarkTheme == opt
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (active) palette.accentSubtle else palette.paper)
                                        .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(4.dp))
                                        .clickable { viewModel.updatePreferredLightDarkThemes(settings.preferredLightTheme, opt) }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BasicText(
                                        text = opt.label.substringBefore(" "),
                                        maxLines = 1,
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 11.sp,
                                            color = if (active) palette.accent else palette.inkSecondary,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }

                Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))

                // 2. Typeface & Buffered Live Typography Sliders with −/+ fine controls
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LiveSectionHeader("TYPEFACE", fontFamily)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        FontChoice.entries.forEach { choice ->
                            val active = settings.fontChoice == choice
                            val shortLabel = when (choice) {
                                FontChoice.LITERATA -> "Literata"
                                FontChoice.EB_GARAMOND -> "Garamond"
                                FontChoice.ATKINSON_HYPERLEGIBLE -> "Atkinson"
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (active) palette.accentSubtle else palette.paper)
                                    .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(4.dp))
                                    .clickable { viewModel.updateFontChoice(choice) }
                                    .padding(horizontal = 6.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = shortLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = BsbFonts.forChoice(choice),
                                        fontSize = 13.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) palette.accent else palette.ink,
                                    ),
                                )
                            }
                        }
                    }

                    EditorialSliderControl(
                        label = "Type Size",
                        valueText = "${settings.fontSizeSp.roundToInt()} sp",
                        badgeText = if (effectiveSp >= 24f) "Large-Print" else null,
                        value = settings.fontSizeSp,
                        valueRange = 14f..28f,
                        stepDelta = 1f,
                        fontFamily = fontFamily,
                        onLivePreview = { viewModel.previewFontSize(it) },
                        onCommit = { viewModel.updateFontSize(it) },
                    )

                    EditorialSliderControl(
                        label = "Line Spacing",
                        valueText = "${String.format("%.2f", settings.lineHeightMultiplier)}×",
                        value = settings.lineHeightMultiplier,
                        valueRange = 1.45f..1.75f,
                        stepDelta = 0.05f,
                        fontFamily = fontFamily,
                        onLivePreview = { viewModel.previewLineHeight(it) },
                        onCommit = { viewModel.updateLineHeight(it) },
                    )

                    EditorialSliderControl(
                        label = "Page Margins",
                        valueText = "${(settings.marginScale * 100).roundToInt()}%",
                        value = settings.marginScale,
                        valueRange = 0.75f..1.35f,
                        stepDelta = 0.05f,
                        fontFamily = fontFamily,
                        onLivePreview = { viewModel.previewMarginScale(it) },
                        onCommit = { viewModel.updateMarginScale(it) },
                    )

                    ArchivalSwitchRow(
                        title = "Justified Prose & Hyphenation",
                        subtitle = null,
                        checked = settings.justifyText,
                        fontFamily = fontFamily,
                        onToggle = { viewModel.updateJustifyText(it) },
                    )
                }

                Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))

                // 3. Reading Mode, Brightness, E-Ink & Hardware Keys
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiveSectionHeader("READING FLOW", fontFamily)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        ReadingMode.entries.forEach { mode ->
                            val active = settings.readingMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (active) palette.accentSubtle else palette.paper)
                                    .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(4.dp))
                                    .clickable { viewModel.updateReadingMode(mode) }
                                    .padding(vertical = 9.dp, horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = mode.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) palette.accent else palette.ink,
                                    ),
                                )
                            }
                        }
                    }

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
                        subtitle = null,
                        checked = settings.eInkMode,
                        fontFamily = fontFamily,
                        onToggle = { viewModel.updateEInkMode(it) },
                    )
                    ArchivalSwitchRow(
                        title = "Volume Keys Turn Pages",
                        subtitle = "Use hardware Volume Up / Down to turn pages or step smoothly",
                        checked = settings.volumeKeyPageTurn,
                        fontFamily = fontFamily,
                        onToggle = { viewModel.updateVolumeKeyPageTurn(it) },
                    )
                }

                Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))

                // 4. Text Presentation Toggles
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                }

                Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))

                // 5. Link to Full Settings (Canon, Copy Format, JSON/Markdown Backup, Colophon)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.paper)
                        .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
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

                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun LiveSectionHeader(title: String, fontFamily: FontFamily) {
    val palette = LocalBsbPalette.current
    BasicText(
        text = title,
        style = TextStyle(
            fontFamily = fontFamily,
            fontSize = 10.5.sp,
            letterSpacing = 0.14.em,
            fontWeight = FontWeight.Medium,
            color = palette.inkMuted,
        ),
    )
}

/**
 * Anchored Footnote & Multi-Passage Cross-Reference Sheet with generous footnote rhythm,
 * distinct verse-reference badges, and superscript verse numbers inside passage previews (Polish #10).
 */
@Composable
fun AnchoredReferenceSheet(
    sheet: ReferenceSheetState,
    fontChoice: FontChoice,
    isSideSheet: Boolean,
    isFlexBottomDeck: Boolean,
    maxPortraitHeightDp: Dp,
    onJumpToTarget: (bookId: Int, chapter: Int, verse: Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    var expandedXrefIds by remember(sheet.title) { mutableStateOf(emptySet<Int>()) }

    val containerMod = when {
        isFlexBottomDeck -> modifier
            .fillMaxSize()
            .background(palette.surface)
            .navigationBarsPadding()
        isSideSheet -> modifier
            .width(340.dp)
            .fillMaxHeight()
            .background(palette.surface)
            .displayCutoutPadding()
            .statusBarsPadding()
            .navigationBarsPadding()
        else -> modifier
            .fillMaxWidth()
            .heightIn(max = maxPortraitHeightDp)
            .background(palette.surface)
            .navigationBarsPadding()
    }

    Row(modifier = containerMod) {
        if (isSideSheet && !isFlexBottomDeck) {
            Box(Modifier.width(1.dp).fillMaxHeight().background(palette.hairline))
        }
        Column(modifier = Modifier.weight(1f)) {
            if (!isSideSheet || isFlexBottomDeck) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
            }
            if (!isSideSheet && !isFlexBottomDeck) {
                SheetDragHandlePill()
            }

            // Header (swipe down to dismiss in portrait mode — Item 3)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .swipeDownToDismiss(enabled = !isSideSheet && !isFlexBottomDeck, onDismiss = onDismiss)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = "Notes & References · ${sheet.title}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.ink,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(EditorialIcons.Close, contentDescription = "Close references", tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (sheet.omittedVerseNotice != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.accentSubtle)
                            .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
                            .padding(11.dp)
                    ) {
                        BasicText(
                            text = sheet.omittedVerseNotice,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = palette.ink,
                            ),
                        )
                    }
                }

                // Footnotes with clear vertical rhythm & distinct verse-reference badges (Polish #10)
                if (sheet.footnotes.isNotEmpty()) {
                    val xrefById = remember(sheet.crossRefPreviews) {
                        sheet.crossRefPreviews.associateBy { it.crossRef.id }
                    }
                    BasicText(
                        text = "FOOTNOTES",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.14.em,
                            color = palette.inkMuted,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        sheet.footnotes.forEachIndexed { idx, (fn, spans) ->
                            val isFocused = sheet.focusedFootnoteId == fn.id
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (isFocused) palette.paper else palette.paper.copy(alpha = 0.55f))
                                    .border(
                                        1.dp,
                                        if (isFocused) palette.accent.copy(alpha = 0.55f) else palette.hairline.copy(alpha = 0.7f),
                                        RoundedCornerShape(5.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                // Distinct verse-reference badge
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(palette.accentSubtle)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        BasicText(
                                            text = "v. ${fn.refLabel}",
                                            style = TextStyle(
                                                fontFamily = fontFamily,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.accent,
                                                fontFeatureSettings = "lnum",
                                            ),
                                        )
                                    }
                                    if (isFocused) {
                                        BasicText(
                                            text = "Selected",
                                            style = TextStyle(
                                                fontFamily = fontFamily,
                                                fontSize = 10.5.sp,
                                                fontStyle = FontStyle.Italic,
                                                color = palette.inkMuted,
                                            ),
                                        )
                                    }
                                }

                                val richFn = buildAnnotatedString {
                                    for (sp in spans) {
                                        when (sp.t) {
                                            "fqa" -> {
                                                pushStyle(SpanStyle(fontStyle = FontStyle.Italic, color = palette.ink))
                                                append(sp.s)
                                                pop()
                                            }
                                            "fv" -> {
                                                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = palette.accent))
                                                append(sp.s)
                                                pop()
                                            }
                                            "ref" -> {
                                                val xref = sp.refId?.let { xrefById[it]?.crossRef }
                                                val tb = xref?.targetBookId
                                                val sc = xref?.targetStartChapter
                                                if (tb != null && sc != null) {
                                                    val sv = xref.targetStartVerse ?: 1
                                                    withLink(
                                                        LinkAnnotation.Clickable(
                                                            tag = "xref_${sp.refId}",
                                                            styles = TextLinkStyles(
                                                                style = SpanStyle(
                                                                    color = palette.accent,
                                                                    textDecoration = TextDecoration.Underline,
                                                                )
                                                            ),
                                                            linkInteractionListener = {
                                                                onJumpToTarget(tb, sc, sv)
                                                            },
                                                        )
                                                    ) {
                                                        append(sp.s)
                                                    }
                                                } else {
                                                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic, color = palette.inkSecondary))
                                                    append(sp.s)
                                                    pop()
                                                }
                                            }
                                            else -> {
                                                pushStyle(SpanStyle(color = palette.ink))
                                                append(sp.s)
                                                pop()
                                            }
                                        }
                                    }
                                }
                                BasicText(
                                    text = richFn,
                                    style = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = 14.sp,
                                        lineHeight = 21.5.sp,
                                    ),
                                )
                            }
                            if (idx < sheet.footnotes.lastIndex) {
                                // Subtle breathing rhythm already handled by Arrangement.spacedBy(12.dp)
                            }
                        }
                    }
                }

                // Multi-Passage Cross-References with superscript verse numbers in previews (Polish #10)
                if (sheet.crossRefPreviews.isNotEmpty()) {
                    if (sheet.footnotes.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                    }
                    BasicText(
                        text = "CROSS-REFERENCES",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.14.em,
                            color = palette.inkMuted,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    sheet.crossRefPreviews.forEach { preview: CrossRefPreview ->
                        val xref = preview.crossRef
                        val isExpanded = xref.id in expandedXrefIds
                        val visibleVerses = if (isExpanded) preview.verses else preview.verses.take(3)
                        val canJump = xref.targetBookId != null && xref.targetStartChapter != null

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .background(palette.paper)
                                .border(1.dp, palette.hairline, RoundedCornerShape(5.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                BasicText(
                                    text = xref.displayText,
                                    style = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.ink,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                if (canJump) {
                                    BasicText(
                                        text = "Jump →",
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.accent,
                                        ),
                                        modifier = Modifier
                                            .clickable {
                                                onJumpToTarget(
                                                    xref.targetBookId!!,
                                                    xref.targetStartChapter!!,
                                                    xref.targetStartVerse ?: 1,
                                                )
                                            }
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                    )
                                } else {
                                    BasicText(
                                        text = "Historical ref",
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 11.sp,
                                            fontStyle = FontStyle.Italic,
                                            color = palette.inkMuted,
                                        ),
                                    )
                                }
                            }

                            if (visibleVerses.isNotEmpty()) {
                                val previewAnnotated = buildAnnotatedString {
                                    visibleVerses.forEachIndexed { vIdx, v ->
                                        if (vIdx > 0) append("  ")
                                        pushStyle(
                                            SpanStyle(
                                                fontSize = 0.70.em,
                                                baselineShift = BaselineShift.Superscript,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.accent.copy(alpha = 0.85f),
                                                fontFeatureSettings = "lnum",
                                            )
                                        )
                                        append("${v.verseNumber}\u00A0")
                                        pop()
                                        append(v.text.replace('\n', ' '))
                                    }
                                }
                                BasicText(
                                    text = previewAnnotated,
                                    style = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = 13.5.sp,
                                        lineHeight = 20.5.sp,
                                        color = palette.inkSecondary,
                                    ),
                                )
                                if (preview.verses.size > 3) {
                                    BasicText(
                                        text = if (isExpanded) "Show less" else "Show more (${preview.verses.size - 3} more verses)",
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = 12.sp,
                                            color = palette.accent,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        modifier = Modifier
                                            .clickable {
                                                expandedXrefIds = if (isExpanded) {
                                                    expandedXrefIds - xref.id
                                                } else {
                                                    expandedXrefIds + xref.id
                                                }
                                            }
                                            .padding(top = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Decluttered, auto-focused Margin Note Editor Sheet (Polish #10):
 * - Header contains only the title, Cancel, and Save.
 * - TextField auto-focuses immediately on open.
 * - "+ Add another note" and "Delete" sit cleanly in a quiet bottom utility row when editing.
 */
@Composable
fun MarginNoteEditorSheet(
    editor: NoteEditorState,
    bookName: String,
    fontChoice: FontChoice,
    isFlexBottomDeck: Boolean,
    onBodyChange: (String) -> Unit,
    onStartNewNote: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val verseRange = if (editor.endVerse > editor.startVerse) "${editor.startVerse}–${editor.endVerse}" else "${editor.startVerse}"
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(editor.existingNoteId, editor.chapterNumber, editor.startVerse) {
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = modifier
            .then(if (isFlexBottomDeck) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
            .background(palette.surface)
            .imePadding()
            .navigationBarsPadding()
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
        if (!isFlexBottomDeck) {
            SheetDragHandlePill()
        }
        // Clean, uncluttered 3-part header (swipe down to dismiss — Item 3)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .swipeDownToDismiss(enabled = !isFlexBottomDeck, onDismiss = onDismiss)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = "Margin Note · $bookName ${editor.chapterNumber}:$verseRange",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                ),
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "Cancel",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, color = palette.inkSecondary),
                    )
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(palette.accent)
                        .clickable(onClick = onSave)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "Save",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.paper),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .then(if (isFlexBottomDeck) Modifier.verticalScroll(rememberScrollState()) else Modifier)
        ) {
            if (editor.exactQuote.isNotBlank()) {
                BasicText(
                    text = "“${editor.exactQuote}”",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 12.5.sp,
                        fontStyle = FontStyle.Italic,
                        color = palette.inkSecondary,
                    ),
                )
                Spacer(Modifier.height(10.dp))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 104.dp, max = 210.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(palette.paper)
                    .border(1.dp, palette.hairline, RoundedCornerShape(5.dp))
                    .padding(12.dp)
            ) {
                if (editor.body.isEmpty()) {
                    BasicText(
                        text = "Write a quiet margin reflection…",
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 14.5.sp,
                            color = palette.inkMuted,
                        ),
                    )
                }
                BasicTextField(
                    value = editor.body,
                    onValueChange = onBodyChange,
                    textStyle = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        color = palette.ink,
                    ),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp)
                        .focusRequester(focusRequester),
                )
            }

            if (editor.existingNoteId != 0L) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .clickable(onClick = onStartNewNote)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicText(
                            text = "+ Add another note on this verse",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, color = palette.accent, fontWeight = FontWeight.Medium),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .clickable(onClick = onDelete)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = EditorialIcons.Trash,
                            contentDescription = "Delete note",
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                        BasicText(
                            text = "Delete",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, color = palette.inkSecondary),
                        )
                    }
                }
            }
        }
    }
}
