package com.bsbapp.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion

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
    fontChoice: FontChoice,
    isNarrowScreen: Boolean,
    onOpenPicker: () -> Unit,
    onOpenReferences: (VersePeekCue) -> Unit,
    onAddNote: () -> Unit,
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
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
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
                    fontChoice = fontChoice,
                    isNarrowScreen = isNarrowScreen,
                    onOpenPicker = onOpenPicker,
                    onOpenReferences = { onOpenReferences(target.cue) },
                    onAddNote = onAddNote,
                )
            }
        }
    }
}

/**
 * Non-scrolling compact Verse-Peek cue (Item #13):
 * - Removes `.horizontalScroll(...)` so it NEVER hijacks horizontal page-turn swipes!
 * - Uses FlowRow to wrap gracefully at 200% fontScale without clipping.
 * - >= 44-48dp targets throughout; removes redundant Sliders button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VersePeekPill(
    peek: VersePeekCue,
    fontChoice: FontChoice,
    isNarrowScreen: Boolean,
    onOpenPicker: () -> Unit,
    onOpenReferences: () -> Unit,
    onAddNote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val hasRefs = peek.footnoteCount > 0 || peek.crossRefCount > 0

    val coordinateText = if (isNarrowScreen) peek.shortCoordinateLabel else peek.coordinateLabel

    Column(
        modifier = modifier.padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FlowRow(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(palette.surface)
                .border(1.dp, palette.inkMuted.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(4.dp))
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
                val refLabel = "${peek.footnoteCount + peek.crossRefCount}†"
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(4.dp))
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

            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(4.dp))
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
