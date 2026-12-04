package com.bsbapp.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.BuildConfig
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.EditorialIcons
import com.bsbapp.ui.theme.LocalBsbPalette
import org.koin.compose.koinInject

/**
 * Quiet Colophon / About screen (Design Rule 1):
 * Displays the Berean Standard Bible Public Domain (CC0) edition notice,
 * bsb.db build metadata, offline-first guarantee, and SIL Open Font License (OFL) texts.
 */
@Composable
fun ColophonScreen(
    fontChoice: FontChoice,
    onBack: () -> Unit,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(fontChoice)
    val context = LocalContext.current
    val bibleRepo: BibleRepository = koinInject()

    var meta by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var expandedLicense by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        meta = bibleRepo.getMeta()
    }

    val licenseAssets = remember {
        listOf(
            "Literata (TypeTogether)" to "licenses/LITERATA_OFL.txt",
            "EB Garamond (Georg Duffner & Octavio Pardo)" to "licenses/EB_GARAMOND_OFL.txt",
            "Source Serif 4 (Adobe · Frank Grießhammer)" to "licenses/SOURCE_SERIF_4_OFL.txt",
            "Spectral (Production Type)" to "licenses/SPECTRAL_OFL.txt",
            "Alegreya (Huerta Tipográfica)" to "licenses/ALEGREYA_OFL.txt",
            "Atkinson Hyperlegible Next (Braille Institute)" to "licenses/ATKINSON_HYPERLEGIBLE_NEXT_OFL.txt",
            "Frank Ruhl Libre (Yanek Iontef)" to "licenses/FRANK_RUHL_LIBRE_OFL.txt",
        )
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
                .defaultMinSize(minHeight = 56.dp)
                .background(palette.surface)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(EditorialIcons.ArrowBack, contentDescription = "Back", tint = palette.ink, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(4.dp))
            BasicText(
                text = "Colophon",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = fontFamily, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = palette.ink),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            BasicText(
                text = "BSBApp · Version ${BuildConfig.VERSION_NAME}",
                style = TextStyle(fontFamily = fontFamily, fontSize = 19.sp, color = palette.ink),
            )

            BasicText(
                text = "An offline-first book-craft Bible reader set in Literata, EB Garamond, Source Serif 4, Spectral, Alegreya, Atkinson Hyperlegible Next, and Frank Ruhl Libre. Zero network permissions, zero telemetry, zero accounts.",
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 14.5.sp,
                    lineHeight = 22.sp,
                    color = palette.inkSecondary,
                ),
            )

            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(
                    text = "SCRIPTURE EDITION",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.sp, letterSpacing = 0.16.em, color = palette.inkMuted),
                )
                BasicText(
                    text = meta["edition_date"] ?: "2024 Berean Standard Bible (CC0 Public Domain)",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.ink),
                )
                BasicText(
                    text = "The Holy Bible, Berean Standard Bible (BSB), is dedicated to the Public Domain (CC0 1.0 Universal) by Bible Hub / Berean Bible. No copyright restrictions apply.",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 13.5.sp, lineHeight = 20.sp, color = palette.inkSecondary),
                )
                Spacer(Modifier.height(4.dp))
                val dbVersion = meta["db_version"] ?: "1"
                val books = meta["book_count"] ?: "66"
                val chapters = meta["chapter_count"] ?: "1189"
                val verses = meta["verse_count"] ?: "31086"
                val footnotes = meta["footnote_count"] ?: "4854"
                BasicText(
                    text = "Bundled bsb.db v$dbVersion · $books books · $chapters chapters · $verses verses · $footnotes footnotes",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 12.5.sp, fontStyle = FontStyle.Italic, color = palette.inkMuted),
                )
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicText(
                    text = "SIL OPEN FONT LICENSE (OFL 1.1) NOTICES",
                    style = TextStyle(fontFamily = fontFamily, fontSize = 11.sp, letterSpacing = 0.16.em, color = palette.inkMuted),
                )
                licenseAssets.forEach { (title, assetPath) ->
                    val isOpen = expandedLicense == assetPath
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.surfaceSubtle)
                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                            .clickable { expandedLicense = if (isOpen) null else assetPath }
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = title,
                                style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.ink),
                                modifier = Modifier.weight(1f),
                            )
                            BasicText(
                                text = if (isOpen) "Hide" else "View OFL",
                                style = TextStyle(fontFamily = fontFamily, fontSize = 12.sp, color = palette.accent),
                            )
                        }
                        if (isOpen) {
                            Spacer(Modifier.height(10.dp))
                            val licenseText = remember(assetPath) {
                                runCatching {
                                    context.assets.open(assetPath).bufferedReader().use { it.readText() }
                                }.getOrDefault("Licensed under the SIL Open Font License, Version 1.1.")
                            }
                            BasicText(
                                text = licenseText,
                                style = TextStyle(fontFamily = fontFamily, fontSize = 11.5.sp, lineHeight = 16.5.sp, color = palette.inkSecondary),
                            )
                        }
                    }
                }
            }
        }
    }
}
