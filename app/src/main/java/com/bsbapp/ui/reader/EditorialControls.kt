package com.bsbapp.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.ui.theme.BsbPalettes
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Crafted editorial toggle with >= 52dp touch height, smooth thumb glide & color interpolation,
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
