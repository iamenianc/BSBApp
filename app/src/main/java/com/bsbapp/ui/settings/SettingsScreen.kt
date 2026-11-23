package com.bsbapp.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.CanonOrder
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReaderPreferencesRepository
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.prefs.ReadingMode
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.ui.reader.ArchivalSwitchRow
import com.bsbapp.ui.reader.ReaderViewModel
import com.bsbapp.ui.reader.ThemeSwatchChip
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: ReaderSettings,
    readerViewModel: ReaderViewModel,
    onOpenColophon: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(settings.fontChoice)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val userRepo: UserDataRepository = koinInject()
    val bibleRepo: BibleRepository = koinInject()
    val prefsRepo: ReaderPreferencesRepository = koinInject()
    val effectiveSp = settings.fontSizeSp * LocalDensity.current.fontScale

    var backupStatus by remember { mutableStateOf<String?>(null) }

    // SAF launchers for Lossless JSON Backup/Restore (user.db + ReaderSettings) & Markdown Export (Rule 21 + Fix 10)
    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = userRepo.exportLosslessJson(prefsRepo)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                    backupStatus = "Exported lossless JSON archive (annotations + preferences)."
                }.onFailure {
                    backupStatus = "Export failed: ${it.message}"
                }
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Unable to read selected file")
                    val result = userRepo.importLosslessJson(raw, prefsRepo)
                    backupStatus = result.getOrElse { "Restore failed: ${it.message}" }
                }.onFailure {
                    backupStatus = "Restore failed: ${it.message}"
                }
            }
        }
    }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val md = userRepo.exportMarkdown(bibleRepo)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(md.toByteArray(Charsets.UTF_8))
                    }
                    backupStatus = "Exported Markdown study archive."
                }.onFailure {
                    backupStatus = "Export failed: ${it.message}"
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(palette.surface)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(EditorialIcons.Close, contentDescription = "Close display settings", tint = palette.ink, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(4.dp))
                BasicText(
                    text = "Typography & Display",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = palette.ink),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            // 1. Paper Palette (Rule 10 + Refinement 1 contrasting borders)
            SettingsSection("PAPER & CONTRAST", fontFamily) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReadingTheme.entries.forEach { theme ->
                        ThemeSwatchChip(
                            theme = theme,
                            active = !settings.followSystemTheme && settings.theme == theme,
                            fontFamily = fontFamily,
                            onClick = { readerViewModel.updateTheme(theme) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                SettingToggleRow(
                    title = "Follow System Light / Dark Mode",
                    subtitle = "Maps Android daylight & dark mode to your preferred paper palettes",
                    checked = settings.followSystemTheme,
                    fontFamily = fontFamily,
                    onToggle = { readerViewModel.updateFollowSystemTheme(it) },
                )
                if (settings.followSystemTheme) {
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        text = "Daylight Palette",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.inkSecondary),
                    )
                    Spacer(Modifier.height(5.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ReadingTheme.entries.filter { !it.isDark }.forEach { lightOpt ->
                            val active = settings.preferredLightTheme == lightOpt
                            BasicText(
                                text = lightOpt.label,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 12.sp,
                                    color = if (active) palette.accent else palette.ink,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                modifier = Modifier
                                    .background(if (active) palette.accentSubtle else palette.surfaceSubtle)
                                    .border(1.dp, if (active) palette.accent else palette.hairline)
                                    .clickable {
                                        readerViewModel.updatePreferredLightDarkThemes(lightOpt, settings.preferredDarkTheme)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        text = "Night Palette",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.inkSecondary),
                    )
                    Spacer(Modifier.height(5.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ReadingTheme.entries.filter { it.isDark }.forEach { darkOpt ->
                            val active = settings.preferredDarkTheme == darkOpt
                            BasicText(
                                text = darkOpt.label,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 12.sp,
                                    color = if (active) palette.accent else palette.ink,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                modifier = Modifier
                                    .background(if (active) palette.accentSubtle else palette.surfaceSubtle)
                                    .border(1.dp, if (active) palette.accent else palette.hairline)
                                    .clickable {
                                        readerViewModel.updatePreferredLightDarkThemes(settings.preferredLightTheme, darkOpt)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            // 2. Typeface & Measure (Rules 1, 2, 3, 4)
            SettingsSection("TYPOGRAPHY", fontFamily) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FontChoice.entries.forEach { choice ->
                        val active = settings.fontChoice == choice
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (active) palette.accentSubtle else palette.surfaceSubtle)
                                .border(1.dp, if (active) palette.accent else palette.hairline)
                                .clickable { readerViewModel.updateFontChoice(choice) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                BasicText(
                                    text = choice.label,
                                    style = TextStyle(
                                        fontFamily = BsbFonts.forChoice(choice),
                                        fontSize = 16.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = palette.ink,
                                    ),
                                )
                                BasicText(
                                    text = choice.subtitle,
                                    style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.inkSecondary),
                                )
                            }
                            if (active) {
                                Icon(EditorialIcons.Check, contentDescription = "Selected", tint = palette.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "Type Size (${settings.fontSizeSp.roundToInt()} sp)",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, color = palette.ink),
                    )
                    if (effectiveSp >= 24f) {
                        BasicText(
                            text = "Large-Print mode active",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, fontStyle = FontStyle.Italic, color = palette.accent),
                        )
                    }
                }
                Slider(
                    value = settings.fontSizeSp,
                    onValueChange = { readerViewModel.updateFontSize(it) },
                    valueRange = 14f..28f,
                    steps = 13,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.hairline,
                    ),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = "Line Spacing (${String.format("%.2f", settings.lineHeightMultiplier)}×)",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, color = palette.ink),
                    )
                }
                Slider(
                    value = settings.lineHeightMultiplier,
                    onValueChange = { readerViewModel.updateLineHeight(it) },
                    valueRange = 1.45f..1.75f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.hairline,
                    ),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = "Page Margins",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, color = palette.ink),
                    )
                    BasicText(
                        text = "${(settings.marginScale * 100).roundToInt()}%",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, color = palette.inkMuted),
                    )
                }
                Slider(
                    value = settings.marginScale,
                    onValueChange = { readerViewModel.updateMarginScale(it) },
                    valueRange = 0.75f..1.35f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.hairline,
                    ),
                )

                SettingToggleRow(
                    title = "Justified Prose & Hyphenation",
                    subtitle = "Balanced inter-word spacing; gracefully switches to ragged-right in large print",
                    checked = settings.justifyText,
                    fontFamily = fontFamily,
                    onToggle = { readerViewModel.updateJustifyText(it) },
                )
            }

            // 3. Reading Flow, Brightness & E-Ink (Rules 12, 15, 18)
            SettingsSection("READING FLOW & DISPLAY", fontFamily) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReadingMode.entries.forEach { mode ->
                        val active = settings.readingMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(if (active) palette.accentSubtle else palette.surfaceSubtle)
                                .border(1.dp, if (active) palette.accent else palette.hairline)
                                .clickable { readerViewModel.updateReadingMode(mode) }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = mode.label,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) palette.accent else palette.ink,
                                ),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                // Rule 15: Screen brightness kept inside settings sheet rather than overloading page margins
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = if (settings.brightnessOverride < 0f) "Screen Brightness (System)" else "Screen Brightness (${(settings.brightnessOverride * 100).roundToInt()}%)",
                        style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, color = palette.ink),
                    )
                    if (settings.brightnessOverride >= 0f) {
                        BasicText(
                            text = "Reset",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.accent),
                            modifier = Modifier.clickable { readerViewModel.updateBrightnessOverride(-1f) }.padding(4.dp),
                        )
                    }
                }
                Slider(
                    value = if (settings.brightnessOverride < 0f) 0.5f else settings.brightnessOverride,
                    onValueChange = { readerViewModel.updateBrightnessOverride(it) },
                    valueRange = 0.05f..1.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.hairline,
                    ),
                )

                SettingToggleRow(
                    title = "E-Ink / Instant-Cut Mode",
                    subtitle = "Eliminates fade & motion transitions for zero ghosting on e-ink displays",
                    checked = settings.eInkMode,
                    fontFamily = fontFamily,
                    onToggle = { readerViewModel.updateEInkMode(it) },
                )
                SettingToggleRow(
                    title = "Volume Keys Turn Pages",
                    subtitle = "Use hardware Volume Up / Down to turn pages or step smoothly by 85% screen height",
                    checked = settings.volumeKeyPageTurn,
                    fontFamily = fontFamily,
                    onToggle = { readerViewModel.updateVolumeKeyPageTurn(it) },
                )
                SettingToggleRow(
                    title = "Keep Screen Gently Awake",
                    subtitle = "Stays lit while reading and yields to system idle timeout when paused",
                    checked = settings.keepScreenAwake,
                    fontFamily = fontFamily,
                    onToggle = { readerViewModel.updateKeepScreenAwake(it) },
                )
            }

            // 4. Text Presentation & Canon (Rules 6, 9, 11, 17)
            SettingsSection("TEXT & CANON", fontFamily) {
                SettingToggleRow(
                    title = "Words of Jesus (Red-Letter)",
                    subtitle = "Uses the theme’s muted archival rubric accent for spoken words of Jesus",
                    checked = settings.redLetterEnabled,
                    fontFamily = fontFamily,
                    onToggle = { readerViewModel.updateRedLetter(it) },
                )
                SettingToggleRow(
                    title = "Show Inline Verse Numbers",
                    subtitle = "Off by default for uninterrupted narrative flow (single tap always peeks verse)",
                    checked = settings.showVerseNumbers,
                    fontFamily = fontFamily,
                    onToggle = { readerViewModel.updateShowVerseNumbers(it) },
                )
                SettingToggleRow(
                    title = "Show Editorial Section Headings",
                    subtitle = "Off by default; always available in Pericope Index & TalkBack landmarks",
                    checked = settings.showSectionHeadings,
                    fontFamily = fontFamily,
                    onToggle = { readerViewModel.updateShowSectionHeadings(it) },
                )

                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "Canonical Order",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, color = palette.ink),
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CanonOrder.entries.forEach { order ->
                        val active = settings.canonOrder == order
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(if (active) palette.accentSubtle else palette.surfaceSubtle)
                                .border(1.dp, if (active) palette.accent else palette.hairline)
                                .clickable { readerViewModel.updateCanonOrder(order) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = order.label,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 12.5.sp,
                                    color = if (active) palette.accent else palette.ink,
                                ),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                BasicText(
                    text = "Default Copy & Share Format",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, color = palette.ink),
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CopyFormat.entries.forEach { fmt ->
                        val active = settings.copyFormat == fmt
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(if (active) palette.accentSubtle else palette.surfaceSubtle)
                                .border(1.dp, if (active) palette.accent else palette.hairline)
                                .clickable { readerViewModel.updateCopyFormat(fmt) }
                                .padding(vertical = 9.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = fmt.label,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = 11.5.sp,
                                    color = if (active) palette.accent else palette.ink,
                                ),
                            )
                        }
                    }
                }
            }

            // 5. Local Backup & Portability (Rule 21)
            SettingsSection("LOCAL BACKUP & PORTABILITY", fontFamily) {
                BasicText(
                    text = "Your ribbons, highlights, margin notes, and bookmarks stay 100% offline on this device. Export a lossless JSON archive to migrate intact across devices, or Markdown for human-readable study notes.",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.sp, lineHeight = 19.sp, color = palette.inkSecondary),
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BackupActionButton("Export Lossless JSON Archive", fontFamily) {
                        exportJsonLauncher.launch("bsbapp-backup.json")
                    }
                    BackupActionButton("Restore from JSON Archive", fontFamily) {
                        importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                    BackupActionButton("Export Readable Markdown (.md)", fontFamily) {
                        exportMarkdownLauncher.launch("bsbapp-notes.md")
                    }
                }
                if (backupStatus != null) {
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        text = backupStatus!!,
                        style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, color = palette.accent),
                    )
                }
            }

            // 6. Quiet Colophon / About (Rule 1)
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = onOpenColophon)
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(EditorialIcons.Info, contentDescription = null, tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                    Column {
                        BasicText(
                            text = "Colophon & Font Licenses",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 15.sp, color = palette.ink),
                        )
                        BasicText(
                            text = "Berean Standard Bible (CC0) · bsb.db metadata · SIL OFL notices",
                            style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.inkSecondary),
                        )
                    }
                }
                Icon(EditorialIcons.ChevronRight, contentDescription = null, tint = palette.inkMuted, modifier = Modifier.size(18.dp))
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    content: @Composable () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        BasicText(
            text = title,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 11.sp,
                letterSpacing = 0.16.em,
                fontWeight = FontWeight.Medium,
                color = palette.inkMuted,
            ),
        )
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onToggle: (Boolean) -> Unit,
) {
    ArchivalSwitchRow(
        title = title,
        subtitle = subtitle,
        checked = checked,
        fontFamily = fontFamily,
        onToggle = onToggle,
    )
}

@Composable
private fun BackupActionButton(
    label: String,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onClick: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surfaceSubtle)
            .border(1.dp, palette.hairline)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        BasicText(
            text = label,
            style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, color = palette.ink),
        )
    }
}
