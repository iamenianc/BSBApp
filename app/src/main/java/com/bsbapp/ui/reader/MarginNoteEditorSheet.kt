package com.bsbapp.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette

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
    isSideSheet: Boolean = false,
    sideSheetWidthDp: Dp = 340.dp,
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

    val rightEdgeInsets = WindowInsets.displayCutout
        .union(WindowInsets.navigationBars)
        .only(WindowInsetsSides.Right)

    @Composable
    fun NoteEditorColumn(colModifier: Modifier) {
        Column(modifier = colModifier) {
            if (!isSideSheet) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
            }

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
                    .weight(1f, fill = isSideSheet)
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
                        .heightIn(min = if (isSideSheet) 88.dp else 104.dp, max = 210.dp)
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
                            .heightIn(min = if (isSideSheet) 68.dp else 84.dp)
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

    if (isSideSheet && !isFlexBottomDeck) {
        Row(
            modifier = modifier
                .width(sideSheetWidthDp)
                .fillMaxHeight()
                .background(palette.surface)
                .windowInsetsPadding(rightEdgeInsets)
                .statusBarsPadding()
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Box(Modifier.width(1.dp).fillMaxHeight().background(palette.hairline))
            NoteEditorColumn(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        NoteEditorColumn(
            modifier
                .then(if (isFlexBottomDeck) Modifier.fillMaxSize() else Modifier.fillMaxWidth().statusBarsPadding())
                .imePadding()
                .navigationBarsPadding()
                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .background(palette.surface)
        )
    }
}
