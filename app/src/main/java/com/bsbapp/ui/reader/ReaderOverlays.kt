package com.bsbapp.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.PageTapMode
import com.bsbapp.data.prefs.ReaderBounds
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
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive multi-detent resizable editorial sheet (Item #11):
 * - Smooth finger-tracking vertical drag on a 48dp handle/header zone across
 *   Compact Peek (~40%) <-> Expanded (~86%) <-> Dismiss (0%), with fling velocity snapping.
 * - Includes a 1-tap 48dp Expand/Collapse chevron button and 48dp Close button.
 * - Respects LocalInstantCutMotion for E-Ink displays.
 */
@Composable
fun ResizableEditorialSheet(
    availableHeightDp: Dp,
    defaultPeekFraction: Float = 0.42f,
    expandedFraction: Float = 0.86f,
    onDismiss: () -> Unit,
    headerTitle: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    bodyContent: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalBsbPalette.current
    val instantCut = LocalInstantCutMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val peekHeightDp = (availableHeightDp.value * defaultPeekFraction).coerceIn(240f, 440f)
    val fullHeightDp = (availableHeightDp.value * expandedFraction).coerceIn(peekHeightDp + 100f, availableHeightDp.value - 32f)
    val dismissThresholdDp = peekHeightDp * 0.62f

    val sheetHeightDp = remember(availableHeightDp) { Animatable(peekHeightDp) }
    val isExpanded = sheetHeightDp.value >= (peekHeightDp + fullHeightDp) * 0.5f

    fun snapToHeight(targetDp: Float) {
        scope.launch {
            if (instantCut) sheetHeightDp.snapTo(targetDp)
            else sheetHeightDp.animateTo(targetDp, tween(200))
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(sheetHeightDp.value.dp)
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .background(palette.surface)
            .navigationBarsPadding(),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        // Interactive 48dp+ drag handle + header zone
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(peekHeightDp, fullHeightDp, instantCut, onDismiss) {
                    val velocityTracker = VelocityTracker()
                    val flingPxPerSec = 550.dp.toPx()
                    detectVerticalDragGestures(
                        onDragStart = { velocityTracker.resetTracking() },
                        onVerticalDrag = { change, dragAmountPx ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val deltaDp = -dragAmountPx / density.density
                            val next = (sheetHeightDp.value + deltaDp).coerceIn(110f, fullHeightDp)
                            scope.launch { sheetHeightDp.snapTo(next) }
                        },
                        onDragEnd = {
                            val vy = velocityTracker.calculateVelocity().y
                            val cur = sheetHeightDp.value
                            when {
                                vy > flingPxPerSec -> {
                                    if (cur > peekHeightDp + 36f) snapToHeight(peekHeightDp) else onDismiss()
                                }
                                vy < -flingPxPerSec -> snapToHeight(fullHeightDp)
                                cur < dismissThresholdDp -> onDismiss()
                                cur >= (peekHeightDp + fullHeightDp) * 0.5f -> snapToHeight(fullHeightDp)
                                else -> snapToHeight(peekHeightDp)
                            }
                        },
                        onDragCancel = {
                            val target = if (sheetHeightDp.value >= (peekHeightDp + fullHeightDp) * 0.5f) fullHeightDp else peekHeightDp
                            snapToHeight(target)
                        },
                    )
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.inkMuted.copy(alpha = 0.55f))
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = headerTitle,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable {
                                snapToHeight(if (isExpanded) peekHeightDp else fullHeightDp)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isExpanded) EditorialIcons.ChevronDown else EditorialIcons.ChevronUp,
                            contentDescription = if (isExpanded) "Collapse sheet" else "Expand sheet",
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = EditorialIcons.Close,
                            contentDescription = "Close sheet",
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            content = bodyContent,
        )
    }
}

/**
 * Crafted editorial pill toggle with >= 52dp touch height, smooth thumb glide & color interpolation,
 * respecting LocalInstantCutMotion for E-Ink displays, plus TalkBack Role.Switch semantics.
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
            .defaultMinSize(minHeight = 52.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onToggle,
            )
            .semantics {
                stateDescription = if (checked) "On" else "Off"
            }
            .padding(vertical = 8.dp),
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
 * Buffered 60fps live editorial slider with 48dp − / + fine-step buttons, isDragging guard
 * (so DataStore emissions never snap back mid-drag), and haptic step quantization.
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
    val haptics = LocalHapticFeedback.current
    var isDragging by remember { mutableStateOf(false) }
    var buffered by remember { mutableFloatStateOf(value) }
    LaunchedEffect(value, isDragging) {
        if (!isDragging) buffered = value
    }

    fun quantize(raw: Float): Float {
        val clamped = raw.coerceIn(valueRange.start, valueRange.endInclusive)
        val step = stepDelta ?: return clamped
        return ((clamped / step).roundToInt() * step).coerceIn(valueRange.start, valueRange.endInclusive)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(onClick = onReset)
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        BasicText(
                            text = resetLabel,
                            style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.accent, fontWeight = FontWeight.Medium),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (stepDelta != null) {
                StepIconButton(
                    icon = EditorialIcons.Minus,
                    contentDescription = "Decrease $label",
                    onClick = {
                        val next = quantize(buffered - stepDelta)
                        buffered = next
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLivePreview(next)
                        onCommit(next)
                    },
                )
            }
            Slider(
                value = buffered.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = { v ->
                    isDragging = true
                    val q = quantize(v)
                    if (stepDelta != null && abs(q - buffered) >= stepDelta * 0.5f) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    buffered = q
                    onLivePreview(q)
                },
                onValueChangeFinished = {
                    val committed = quantize(buffered)
                    buffered = committed
                    isDragging = false
                    onCommit(committed)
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
                        val next = quantize(buffered + stepDelta)
                        buffered = next
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
            .size(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(palette.paper)
            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
    }
}

/**
 * Shared paper palette swatch with >= 48dp height and guaranteed contrasting outline across light/dark surfaces.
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
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(p.paper)
            .border(if (active) 2.dp else 1.dp, borderColor, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 11.dp else 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(p.ink)
                .border(0.5.dp, p.inkMuted.copy(alpha = 0.4f), CircleShape)
        )
        BasicText(
            text = theme.label,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = if (compact) 12.5.sp else 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = p.ink,
            ),
        )
    }
}

/**
 * Unified Running Margin Header <-> Interactive Top Chrome Bar (Items #7 & #15):
 * - Dynamic minHeight = 48dp (zero vertical clipping at 150%-200% fontScale!).
 * - True 0.14.em tracking on running head; suppresses idle book title on opening title pages.
 * - Eliminates top/bottom book-name & static "BSB" duplication.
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
    rightLocatorText: String? = null,
    suppressBookTitleInIdle: Boolean = false,
    onMeasuredHeightDp: ((Dp) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice, opticalSizeSp = 10f)
    val instantCut = LocalInstantCutMotion.current
    val density = LocalDensity.current
    val fontScale = density.fontScale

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
                    .clickable(onClick = onOpenPicker)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val allowedLines = if (chromeVisible || fontScale >= 1.4f) 2 else 1
                if (chromeVisible) {
                    BasicText(
                        text = "$bookName $chapterNumber ▾",
                        maxLines = allowedLines,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.ink,
                        ),
                    )
                } else if (!suppressBookTitleInIdle) {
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

            if (returnPoint != null) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (chromeVisible) palette.paper else palette.surface)
                        .border(1.dp, palette.hairline, RoundedCornerShape(18.dp))
                        .clickable(onClick = onReturnClick)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 12.sp,
                            color = if (chromeVisible) palette.ink else palette.accent,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
            } else if (!rightLocatorText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(onClick = onToggleChrome)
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
                            color = if (chromeVisible) palette.inkSecondary else palette.inkMuted,
                            fontFeatureSettings = BsbFonts.liningNumeralFeatureSettings(fontChoice),
                        ),
                    )
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(hairlineColor))
    }
}

/**
 * Thumb-reach bottom dock with integrated 48dp chapter scrubber (Scroll & Paginated modes),
 * TypographyAa display icon, and fontScale-safe dynamic minHeight (Items #12 & #15).
 */
@Composable
fun ReaderBottomDock(
    bookName: String,
    chapterNumber: Int,
    chapterCount: Int = 1,
    fontChoice: FontChoice,
    onOpenPicker: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDisplay: () -> Unit,
    onStepChapter: ((Int) -> Unit)? = null,
    onScrubToChapter: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val haptics = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface)
            .navigationBarsPadding()
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        // Integrated 48dp Bottom-Dock Chapter Scrubber (replaces edge-colliding 30dp side scrubber!)
        if (chapterCount > 1 && onScrubToChapter != null) {
            var isScrubbing by remember { mutableStateOf(false) }
            var scrubVal by remember(chapterNumber) { mutableFloatStateOf(chapterNumber.coerceIn(1, chapterCount).toFloat()) }
            val activeCh = if (isScrubbing) scrubVal.roundToInt().coerceIn(1, chapterCount) else chapterNumber.coerceIn(1, chapterCount)

            if (isScrubbing) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.paper)
                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        BasicText(
                            text = "$bookName · Chapter $activeCh of $chapterCount",
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accent,
                                fontFeatureSettings = "lnum",
                            ),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable {
                            onStepChapter?.invoke(-1) ?: onScrubToChapter((chapterNumber - 1).coerceAtLeast(1))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = EditorialIcons.ChevronLeft,
                        contentDescription = "Previous chapter",
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Slider(
                    value = scrubVal.coerceIn(1f, chapterCount.toFloat()),
                    onValueChange = { v ->
                        val nextCh = v.roundToInt().coerceIn(1, chapterCount)
                        if (nextCh != scrubVal.roundToInt()) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        isScrubbing = true
                        scrubVal = v
                    },
                    onValueChangeFinished = {
                        val target = scrubVal.roundToInt().coerceIn(1, chapterCount)
                        isScrubbing = false
                        onScrubToChapter(target)
                    },
                    valueRange = 1f..chapterCount.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.hairline,
                    ),
                    modifier = Modifier.weight(1f),
                )

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable {
                            onStepChapter?.invoke(1) ?: onScrubToChapter((chapterNumber + 1).coerceAtMost(chapterCount))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = EditorialIcons.ChevronRight,
                        contentDescription = "Next chapter",
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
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

/**
 * Coordinated single bottom status slot combining Reader Undo snackbar, transient status toasts,
 * and non-scrolling VersePeekPill with AnimatedContent so they NEVER visually collide.
 */
private sealed interface BottomStatusState {
    data object Empty : BottomStatusState
    data class Undo(val action: ReaderUndoAction) : BottomStatusState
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
    pendingUndo: ReaderUndoAction? = null,
    onUndoDelete: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val instantCut = LocalInstantCutMotion.current

    val state: BottomStatusState = when {
        pendingUndo != null -> BottomStatusState.Undo(pendingUndo)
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
            is BottomStatusState.Undo -> {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.ink)
                        .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BasicText(
                        text = target.action.message,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 13.5.sp,
                            color = palette.paper,
                        ),
                    )
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(onClick = onUndoDelete)
                            .padding(horizontal = 10.dp),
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
                )
            }
        }
    }
}

/**
 * Non-scrolling compact Verse-Peek Pill (Item #13):
 * - Removes `.horizontalScroll(...)` so it NEVER hijacks horizontal page-turn swipes!
 * - Uses FlowRow to wrap gracefully at 200% fontScale without clipping.
 * - >= 44-48dp targets throughout; removes redundant Sliders button.
 */
@OptIn(ExperimentalLayoutApi::class)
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
        AnimatedVisibility(
            visible = showRibbonStrip && ribbons.isNotEmpty(),
            enter = if (instantCut) EnterTransition.None else fadeIn(tween(150)) + slideInVertically(tween(160)) { it / 3 },
            exit = if (instantCut) ExitTransition.None else fadeOut(tween(120)),
        ) {
            FlowRow(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.hairline, RoundedCornerShape(18.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ribbons.forEach { ribbon ->
                    val rColor = palette.ribbonColor(ribbon.colorKey)
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.paper)
                            .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                            .clickable {
                                showRibbonStrip = false
                                onDropRibbon(ribbon)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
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

        // Main non-scrolling cohesive pill
        FlowRow(
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(palette.surface)
                .border(1.dp, palette.inkMuted.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenPicker)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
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
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.accentSubtle)
                        .clickable(onClick = onOpenReferences)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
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
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (showRibbonStrip) palette.accentSubtle else palette.paper.copy(alpha = 0.72f))
                        .clickable {
                            if (ribbons.size == 1) onDropRibbon(ribbons.first()) else showRibbonStrip = !showRibbonStrip
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = EditorialIcons.Ribbon,
                        contentDescription = "Drop ribbon here",
                        tint = if (showRibbonStrip) palette.accent else palette.inkSecondary,
                        modifier = Modifier.size(14.dp),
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
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (peek.noteCount > 0) palette.accentSubtle else palette.paper.copy(alpha = 0.72f))
                    .clickable(onClick = onAddNote)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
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
        }
    }
}

/**
 * Breathable 3-Row Non-Overflowing Selection Bar (Item #12):
 * - Row 1: Full verse coordinate + clear 48dp scope chips + 48dp Close button.
 * - Row 2: 4 pigment circles inside 48dp hit boxes + 48dp Clear + FlowRow-safe 48dp Wash · Pen · Bar (live editing!).
 * - Row 3: 4 evenly-spaced 48dp labeled actions (Note, Copy, Share, Bookmark) + 48dp QuoteFormat toggle.
 */
@OptIn(ExperimentalLayoutApi::class)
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
        // Row 1: Coordinate + clear 48dp scope chips + 48dp Close button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Box(
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    contentAlignment = Alignment.CenterStart,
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
                }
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

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(EditorialIcons.Close, contentDescription = "Clear selection", tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
            }
        }

        Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))

        // Row 2: 4 pigment circles inside 48dp hit boxes + 48dp Clear + Wash · Pen · Bar
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOf("OCHRE", "SAGE", "SLATE", "ROSE").forEach { key ->
                    val pig = palette.highlightFor(key)
                    val isCurrentColor = selection.existingHighlightColorKey == key
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                onSelectHighlightStyle(selectedStyle)
                                onApplyHighlight(key, selectedStyle)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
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
                                .background(pig.swatch),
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
                }
                if (selection.existingHighlightId != null) {
                    Spacer(Modifier.width(4.dp))
                    SmallChip("Clear", fontFamily, onClick = onRemoveHighlight)
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.paper)
                    .border(1.dp, palette.hairline, RoundedCornerShape(6.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("WASH" to "Wash", "UNDERLINE" to "Pen", "MARGIN_BAR" to "Bar").forEach { (key, label) ->
                    val active = selectedStyle == key
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .background(if (active) palette.accentSubtle else Color.Transparent)
                            .clickable {
                                selectedStyle = key
                                onSelectHighlightStyle(key)
                                if (selection.existingHighlightId != null) {
                                    onUpdateHighlightStyle(key)
                                }
                            }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = label,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 12.sp,
                                color = if (active) palette.accent else palette.inkSecondary,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                        )
                    }
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))

        // Row 3: 4 evenly-spaced 48dp labeled actions (Note, Copy, Share, Bookmark) + QuoteFormat toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            SelectionLabeledAction(EditorialIcons.Note, "Note", fontFamily, onAddNote, Modifier.weight(1f))
            SelectionLabeledAction(EditorialIcons.Copy, "Copy", fontFamily, { onCopy(copyFormat) }, Modifier.weight(1f))
            SelectionLabeledAction(EditorialIcons.Share, "Share", fontFamily, { onShare(copyFormat) }, Modifier.weight(1f))
            SelectionLabeledAction(EditorialIcons.Bookmark, "Bookmark", fontFamily, onBookmark, Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (showCopyFormats) palette.accentSubtle else Color.Transparent)
                    .clickable { showCopyFormats = !showCopyFormats },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = EditorialIcons.QuoteFormat,
                    contentDescription = "Copy format options",
                    tint = if (showCopyFormats) palette.accent else palette.inkSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (showCopyFormats) {
            Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.hairline))
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CopyFormat.entries.forEach { fmt ->
                    val active = copyFormat == fmt
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) palette.accentSubtle else palette.paper)
                            .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(6.dp))
                            .clickable {
                                onChangeCopyFormat(fmt)
                                onCopy(fmt)
                                showCopyFormats = false
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = fmt.label,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 12.sp,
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
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(palette.paper)
            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 12.sp,
                color = palette.ink,
            ),
        )
    }
}

@Composable
private fun SelectionLabeledAction(
    icon: ImageVector,
    label: String,
    fontFamily: FontFamily,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = label, tint = palette.ink, modifier = Modifier.size(17.dp))
        Spacer(Modifier.height(2.dp))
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

private enum class DisplaySheetTab(val label: String) {
    TYPE("Type"),
    PAPER("Paper"),
    READING("Reading"),
}

/**
 * Resizable, Tabbed Live Quick Display (Aa) Sheet (Items #10, #11, #12, #15):
 * - Portrait mode uses [ResizableEditorialSheet] (40% Peek <-> 86% Expanded <-> Dismiss).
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

    @Composable
    fun ColumnScope.SheetTabsAndContent() {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) palette.accentSubtle else palette.paper)
                                        .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(6.dp))
                                        .clickable { viewModel.updateFontChoice(choice) }
                                        .padding(horizontal = 6.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BasicText(
                                        text = shortLabel,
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
                        }

                        EditorialSliderControl(
                            label = "Type Size",
                            valueText = formattedSizeSp,
                            badgeText = if (effectiveSp >= 24f) "Large-Print" else null,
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

    if (!isSideSheet && !isFlexBottomDeck) {
        ResizableEditorialSheet(
            availableHeightDp = maxPortraitHeightDp,
            defaultPeekFraction = 0.42f,
            expandedFraction = 0.86f,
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
            SheetTabsAndContent()
        }
    } else {
        val containerMod = if (isFlexBottomDeck) {
            modifier.fillMaxSize().background(palette.surface).navigationBarsPadding()
        } else {
            modifier
                .width(340.dp)
                .fillMaxHeight()
                .background(palette.surface)
                .displayCutoutPadding()
                .statusBarsPadding()
                .navigationBarsPadding()
        }
        Row(modifier = containerMod) {
            if (isSideSheet && !isFlexBottomDeck) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(palette.hairline))
            }
            Column(modifier = Modifier.weight(1f)) {
                if (isFlexBottomDeck) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BasicText(
                            text = "Aa",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.accent),
                        )
                        BasicText(
                            text = "Display & Typography",
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.ink),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(EditorialIcons.Close, contentDescription = "Close display controls", tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                SheetTabsAndContent()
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
 * Resizable Anchored Footnote & Cross-Reference Sheet with LazyColumn auto-scroll to focusedFootnoteId
 * and >= 48dp Jump/Show more/Close targets (Items #11, #12, #14).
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
    val listState = rememberLazyListState()

    // Auto-scroll directly to focusedFootnoteId when opened from a specific margin dagger!
    LaunchedEffect(sheet.focusedFootnoteId, sheet.footnotes.size) {
        val focusId = sheet.focusedFootnoteId ?: return@LaunchedEffect
        val fnIdx = sheet.footnotes.indexOfFirst { it.first.id == focusId }
        if (fnIdx >= 0) {
            val offset = (if (sheet.omittedVerseNotice != null) 1 else 0) + 1 // +1 for FOOTNOTES header
            listState.scrollToItem((offset + fnIdx).coerceAtLeast(0))
        }
    }

    @Composable
    fun ReferenceBody() {
        val xrefById = remember(sheet.crossRefPreviews) {
            sheet.crossRefPreviews.associateBy { it.crossRef.id }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sheet.omittedVerseNotice != null) {
                item(key = "omitted_notice") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.accentSubtle)
                            .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                            .padding(12.dp)
                    ) {
                        BasicText(
                            text = sheet.omittedVerseNotice,
                            style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, lineHeight = 19.sp, color = palette.ink),
                        )
                    }
                }
            }

            if (sheet.footnotes.isNotEmpty()) {
                item(key = "fn_header") {
                    LiveSectionHeader("FOOTNOTES", fontFamily)
                }
                itemsIndexed(sheet.footnotes, key = { _, pair -> "fn_${pair.first.id}" }) { _, (fn, spans) ->
                    val isFocused = sheet.focusedFootnoteId == fn.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isFocused) palette.paper else palette.paper.copy(alpha = 0.55f))
                            .border(
                                1.dp,
                                if (isFocused) palette.accent.copy(alpha = 0.55f) else palette.hairline.copy(alpha = 0.7f),
                                RoundedCornerShape(6.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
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
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 10.5.sp, fontStyle = FontStyle.Italic, color = palette.inkMuted),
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
                                                        style = SpanStyle(color = palette.accent, textDecoration = TextDecoration.Underline)
                                                    ),
                                                    linkInteractionListener = { onJumpToTarget(tb, sc, sv) },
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
                            style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, lineHeight = 21.5.sp),
                        )
                    }
                }
            }

            if (sheet.crossRefPreviews.isNotEmpty()) {
                item(key = "xref_header") {
                    if (sheet.footnotes.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(palette.hairline))
                    }
                    LiveSectionHeader("CROSS-REFERENCES", fontFamily)
                }
                itemsIndexed(sheet.crossRefPreviews, key = { _, p -> "xr_${p.crossRef.id}" }) { _, preview: CrossRefPreview ->
                    val xref = preview.crossRef
                    val isExpanded = xref.id in expandedXrefIds
                    val visibleVerses = if (isExpanded) preview.verses else preview.verses.take(3)
                    val canJump = xref.targetBookId != null && xref.targetStartChapter != null

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.paper)
                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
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
                                style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.ink),
                                modifier = Modifier.weight(1f),
                            )
                            if (canJump) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .clickable {
                                            onJumpToTarget(
                                                xref.targetBookId!!,
                                                xref.targetStartChapter!!,
                                                xref.targetStartVerse ?: 1,
                                            )
                                        }
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    BasicText(
                                        text = "Jump →",
                                        style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.accent),
                                    )
                                }
                            } else {
                                BasicText(
                                    text = "Historical ref",
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.sp, fontStyle = FontStyle.Italic, color = palette.inkMuted),
                                )
                            }
                        }

                        if (visibleVerses.isNotEmpty()) {
                            val previewAnnotated = buildAnnotatedString {
                                visibleVerses.forEachIndexed { vIdx, v ->
                                    if (vIdx > 0) append("  ")
                                    pushStyle(
                                        SpanStyle(
                                            fontSize = 0.68.em,
                                            baselineShift = BaselineShift(0.30f),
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
                                style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, lineHeight = 20.5.sp, color = palette.inkSecondary),
                            )
                            if (preview.verses.size > 3) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable {
                                            expandedXrefIds = if (isExpanded) expandedXrefIds - xref.id else expandedXrefIds + xref.id
                                        },
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    BasicText(
                                        text = if (isExpanded) "Show less" else "Show more (${preview.verses.size - 3} more verses)",
                                        style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, color = palette.accent, fontWeight = FontWeight.Medium),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (!isSideSheet && !isFlexBottomDeck) {
        ResizableEditorialSheet(
            availableHeightDp = maxPortraitHeightDp,
            defaultPeekFraction = 0.48f,
            expandedFraction = 0.86f,
            onDismiss = onDismiss,
            headerTitle = {
                BasicText(
                    text = "Notes & References · ${sheet.title}",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.ink),
                )
            },
            modifier = modifier,
        ) {
            ReferenceBody()
        }
    } else {
        val containerMod = if (isFlexBottomDeck) {
            modifier.fillMaxSize().background(palette.surface).navigationBarsPadding()
        } else {
            modifier
                .width(340.dp)
                .fillMaxHeight()
                .background(palette.surface)
                .displayCutoutPadding()
                .statusBarsPadding()
                .navigationBarsPadding()
        }
        Row(modifier = containerMod) {
            if (isSideSheet && !isFlexBottomDeck) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(palette.hairline))
            }
            Column(modifier = Modifier.weight(1f)) {
                if (isFlexBottomDeck) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = "Notes & References · ${sheet.title}",
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.ink),
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(EditorialIcons.Close, contentDescription = "Close references", tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    ReferenceBody()
                }
            }
        }
    }
}

/**
 * Keyboard-safe, always-scrollable, discard-guarded Margin Note Editor Sheet (Item #14):
 * - Always scrolls inside `weight(1f, fill = false).verticalScroll(...)` across portrait, landscape,
 *   and Flex Mode so "+ Add another note" and "Delete" (48dp targets) are NEVER trapped behind the IME!
 * - Guards unsaved changes against silent discard on Cancel / Back / scrim tap.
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
    showDiscardPrompt: Boolean = false,
    onRequestDismiss: () -> Unit = onDismiss,
    onCancelDiscardPrompt: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val verseRange = if (editor.endVerse > editor.startVerse) "${editor.startVerse}–${editor.endVerse}" else "${editor.startVerse}"
    val focusRequester = remember { FocusRequester() }
    var localConfirmDiscard by remember(editor.existingNoteId, editor.chapterNumber, editor.startVerse) { mutableStateOf(false) }
    val showGuard = (showDiscardPrompt || localConfirmDiscard) && editor.hasUnsavedChanges

    LaunchedEffect(editor.existingNoteId, editor.chapterNumber, editor.startVerse) {
        runCatching { focusRequester.requestFocus() }
    }

    fun handleAttemptClose() {
        if (editor.hasUnsavedChanges) {
            localConfirmDiscard = true
        } else {
            onRequestDismiss()
        }
    }

    Column(
        modifier = modifier
            .then(if (isFlexBottomDeck) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
            .statusBarsPadding()
            .imePadding()
            .navigationBarsPadding()
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .background(palette.surface)
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        // Fixed top header (>= 52dp, fontScale-safe)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = "Margin Note · $bookName ${editor.chapterNumber}:$verseRange",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                ),
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable { handleAttemptClose() }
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
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.accent)
                        .clickable(onClick = onSave)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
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

        if (showGuard) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.accentSubtle)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "Unsaved changes",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.ink),
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable {
                                localConfirmDiscard = false
                                onCancelDiscardPrompt()
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = "Keep editing",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = palette.ink),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable {
                                localConfirmDiscard = false
                                onCancelDiscardPrompt()
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = "Discard",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accent),
                        )
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
        }

        // Always-scrollable body in ALL form factors so Delete / + Add another note are ALWAYS reachable above IME!
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            if (editor.exactQuote.isNotBlank()) {
                BasicText(
                    text = "“${editor.exactQuote}”",
                    maxLines = 3,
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
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.paper)
                    .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                    .padding(12.dp)
            ) {
                if (editor.body.isEmpty()) {
                    BasicText(
                        text = "Write a quiet margin reflection…",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 14.5.sp, color = palette.inkMuted),
                    )
                }
                BasicTextField(
                    value = editor.body,
                    onValueChange = {
                        localConfirmDiscard = false
                        onCancelDiscardPrompt()
                        onBodyChange(it)
                    },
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
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(onClick = onStartNewNote)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicText(
                            text = "+ Add another note",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, color = palette.accent, fontWeight = FontWeight.Medium),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(onClick = onDelete)
                            .padding(horizontal = 8.dp),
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
                            style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, color = palette.inkSecondary),
                        )
                    }
                }
            }
        }
    }
}
