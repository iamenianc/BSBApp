package com.bsbapp.ui.theme

import android.animation.ValueAnimator
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.bsbapp.R
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.prefs.ReadingTheme
import kotlin.math.roundToInt

@Immutable
data class HighlightPigment(
    val key: String,
    val label: String,
    val wash: Color,
    val pen: Color,
    val swatch: Color,
)

@Immutable
data class BsbPalette(
    val theme: ReadingTheme,
    val isDark: Boolean,
    val paper: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val hairline: Color,
    val accent: Color,            // Single muted archival rubric accent (Rule 11)
    val accentSubtle: Color,
    val onInkAccent: Color,       // WCAG AAA (>= 7:1) action color on inverse `ink` snackbars
    val selectionBg: Color,
    val spineShadow: Color,
    val highlights: Map<String, HighlightPigment>,
) {
    fun highlightFor(key: String): HighlightPigment =
        highlights[key] ?: highlights.values.first()
}

object BsbPalettes {

    private fun lightHighlights(isHighContrast: Boolean): Map<String, HighlightPigment> = mapOf(
        "OCHRE" to HighlightPigment(
            key = "OCHRE",
            label = "Ochre",
            wash = if (isHighContrast) Color(0x52D6A73A) else Color(0x3DD1A347),
            pen = Color(0xFF9E7018),
            swatch = Color(0xFFC2922E),
        ),
        "SAGE" to HighlightPigment(
            key = "SAGE",
            label = "Sage",
            wash = if (isHighContrast) Color(0x475E8C62) else Color(0x366B8E6E),
            pen = Color(0xFF3E6B43),
            swatch = Color(0xFF5D8561),
        ),
        "SLATE" to HighlightPigment(
            key = "SLATE",
            label = "Slate",
            wash = if (isHighContrast) Color(0x47567594) else Color(0x335B7894),
            pen = Color(0xFF365573),
            swatch = Color(0xFF53728F),
        ),
        "ROSE" to HighlightPigment(
            key = "ROSE",
            label = "Rose",
            wash = if (isHighContrast) Color(0x45A85C5C) else Color(0x33A66262),
            pen = Color(0xFF8C3E3E),
            swatch = Color(0xFFA35858),
        ),
    )

    private fun darkHighlights(isHighContrast: Boolean): Map<String, HighlightPigment> = mapOf(
        "OCHRE" to HighlightPigment(
            key = "OCHRE",
            label = "Ochre",
            wash = if (isHighContrast) Color(0x45C99C3B) else Color(0x38B88D35),
            pen = Color(0xFFD9AE54),
            swatch = Color(0xFFC99D42),
        ),
        "SAGE" to HighlightPigment(
            key = "SAGE",
            label = "Sage",
            wash = if (isHighContrast) Color(0x456E9E72) else Color(0x385E8A63),
            pen = Color(0xFF8BB88F),
            swatch = Color(0xFF77A37B),
        ),
        "SLATE" to HighlightPigment(
            key = "SLATE",
            label = "Slate",
            wash = if (isHighContrast) Color(0x45688EB3) else Color(0x385B7FA1),
            pen = Color(0xFF8FB0CF),
            swatch = Color(0xFF799BBD),
        ),
        "ROSE" to HighlightPigment(
            key = "ROSE",
            label = "Rose",
            wash = if (isHighContrast) Color(0x45BA6F6F) else Color(0x38A66060),
            pen = Color(0xFFD48B8B),
            swatch = Color(0xFFC47A7A),
        ),
    )

    val WarmCream = BsbPalette(
        theme = ReadingTheme.WARM_CREAM,
        isDark = false,
        paper = Color(0xFFF6F1E6),          // Natural uncoated archival paper (never #FFFFFF)
        surface = Color(0xFFEDE6D6),
        surfaceSubtle = Color(0xFFF1EBDD),
        ink = Color(0xFF231F1A),            // Deep warm carbon ink (never harsh #000000)
        inkSecondary = Color(0xFF665D50),
        inkMuted = Color(0xFF8A8070),
        hairline = Color(0xFFDAD0BC),
        accent = Color(0xFF8A3B2C),         // Muted archival rubric vermilion (contrast > 6.5:1)
        accentSubtle = Color(0x1F8A3B2C),
        onInkAccent = Color(0xFFF0B69E),    // >= 9:1 contrast on WarmCream ink (#231F1A)
        selectionBg = Color(0x388A3B2C),
        spineShadow = Color(0x16231F1A),
        highlights = lightHighlights(false),
    )

    val MutedStone = BsbPalette(
        theme = ReadingTheme.MUTED_STONE,
        isDark = false,
        paper = Color(0xFFE4E2DC),          // Dim-room stone paper
        surface = Color(0xFFD9D6CE),
        surfaceSubtle = Color(0xFFDFDDD6),
        ink = Color(0xFF22211E),
        inkSecondary = Color(0xFF5A5751),
        inkMuted = Color(0xFF7A7770),
        hairline = Color(0xFFC4C0B7),
        accent = Color(0xFF7B3528),
        accentSubtle = Color(0x1F7B3528),
        onInkAccent = Color(0xFFF0B69E),    // >= 9:1 contrast on MutedStone ink (#22211E)
        selectionBg = Color(0x387B3528),
        spineShadow = Color(0x1822211E),
        highlights = lightHighlights(false),
    )

    val SageGreen = BsbPalette(
        theme = ReadingTheme.SAGE_GREEN,
        isDark = false,
        paper = Color(0xFFE3EBE2),          // Calm botanical sage paper
        surface = Color(0xFFD6E1D5),
        surfaceSubtle = Color(0xFFDCE6DB),
        ink = Color(0xFF1A241C),            // Deep forest-charcoal ink (> 12:1 contrast)
        inkSecondary = Color(0xFF47574B),
        inkMuted = Color(0xFF66786A),
        hairline = Color(0xFFBDCAB9),
        accent = Color(0xFF7D3629),         // Muted archival rubric vermilion (> 6.5:1 contrast)
        accentSubtle = Color(0x1F7D3629),
        onInkAccent = Color(0xFFF0B69E),    // >= 9:1 contrast on SageGreen ink (#1A241C)
        selectionBg = Color(0x387D3629),
        spineShadow = Color(0x181A241C),
        highlights = lightHighlights(false),
    )

    val SoftCharcoal = BsbPalette(
        theme = ReadingTheme.SOFT_CHARCOAL,
        isDark = true,
        paper = Color(0xFF1B1A18),          // Calm low-halation charcoal
        surface = Color(0xFF24221F),
        surfaceSubtle = Color(0xFF201E1C),
        ink = Color(0xFFE5DEC9),            // Warm off-white ink
        inkSecondary = Color(0xFFA39B8B),
        inkMuted = Color(0xFF787164),
        hairline = Color(0xFF34312C),
        accent = Color(0xFFCD7C68),         // Soft vermilion contrast > 5.8:1
        accentSubtle = Color(0x26CD7C68),
        onInkAccent = Color(0xFF6E1B0F),    // >= 8.4:1 contrast on SoftCharcoal ink (#E5DEC9)
        selectionBg = Color(0x3DCD7C68),
        spineShadow = Color(0x30000000),
        highlights = darkHighlights(false),
    )

    val DarkBlue = BsbPalette(
        theme = ReadingTheme.DARK_BLUE,
        isDark = true,
        paper = Color(0xFF111B29),          // Calm deep midnight navy
        surface = Color(0xFF192638),
        surfaceSubtle = Color(0xFF152030),
        ink = Color(0xFFE2E8F0),            // Soft mist-white ink (> 13:1 contrast)
        inkSecondary = Color(0xFF9AA9BC),
        inkMuted = Color(0xFF6D7E94),
        hairline = Color(0xFF28384F),
        accent = Color(0xFFD6866E),         // Warm soft vermilion (> 6.0:1 contrast)
        accentSubtle = Color(0x26D6866E),
        onInkAccent = Color(0xFF6E1B0F),    // >= 8.5:1 contrast on DarkBlue ink (#E2E8F0)
        selectionBg = Color(0x3DD6866E),
        spineShadow = Color(0x38000000),
        highlights = darkHighlights(false),
    )

    val AmoledDark = BsbPalette(
        theme = ReadingTheme.AMOLED_DARK,
        isDark = true,
        paper = Color(0xFF060606),          // True dark OLED with warm ink to avoid halation
        surface = Color(0xFF131211),
        surfaceSubtle = Color(0xFF0E0D0C),
        ink = Color(0xFFDDD5C4),
        inkSecondary = Color(0xFF968E80),
        inkMuted = Color(0xFF6B655B),
        hairline = Color(0xFF252320),
        accent = Color(0xFFCC7C68),
        accentSubtle = Color(0x26CC7C68),
        onInkAccent = Color(0xFF63170C),    // >= 8.4:1 contrast on AmoledDark ink (#DDD5C4)
        selectionBg = Color(0x3DCC7C68),
        spineShadow = Color(0x40000000),
        highlights = darkHighlights(false),
    )

    // WCAG AAA (>= 7:1 contrast for ink, secondary text, and accent) — Rule 10
    val HighContrastLight = BsbPalette(
        theme = ReadingTheme.HIGH_CONTRAST_LIGHT,
        isDark = false,
        paper = Color(0xFFFAF9F5),
        surface = Color(0xFFECEAE2),
        surfaceSubtle = Color(0xFFF3F1EA),
        ink = Color(0xFF0D0C0A),            // > 18:1 contrast
        inkSecondary = Color(0xFF2C2A26),   // > 13:1 contrast
        inkMuted = Color(0xFF47443E),       // > 9:1 contrast
        hairline = Color(0xFF8C887E),
        accent = Color(0xFF781E12),         // > 8.9:1 contrast
        accentSubtle = Color(0x24781E12),
        onInkAccent = Color(0xFFF5BDA6),    // >= 11:1 contrast on HighContrastLight ink (#0D0C0A)
        selectionBg = Color(0x3D781E12),
        spineShadow = Color(0x200D0C0A),
        highlights = lightHighlights(true),
    )

    val HighContrastDark = BsbPalette(
        theme = ReadingTheme.HIGH_CONTRAST_DARK,
        isDark = true,
        paper = Color(0xFF050505),
        surface = Color(0xFF161513),
        surfaceSubtle = Color(0xFF100F0E),
        ink = Color(0xFFF7F4EC),            // > 18:1 contrast
        inkSecondary = Color(0xFFD4CEC0),   // > 12.5:1 contrast
        inkMuted = Color(0xFFB5AEA0),       // > 9:1 contrast
        hairline = Color(0xFF5E5A52),
        accent = Color(0xFFF29680),         // > 9.1:1 contrast
        accentSubtle = Color(0x2BF29680),
        onInkAccent = Color(0xFF6E1B0F),    // >= 10:1 contrast on HighContrastDark ink (#F7F4EC)
        selectionBg = Color(0x45F29680),
        spineShadow = Color(0x45000000),
        highlights = darkHighlights(true),
    )

    fun forTheme(theme: ReadingTheme): BsbPalette = when (theme) {
        ReadingTheme.WARM_CREAM -> WarmCream
        ReadingTheme.MUTED_STONE -> MutedStone
        ReadingTheme.SAGE_GREEN -> SageGreen
        ReadingTheme.SOFT_CHARCOAL -> SoftCharcoal
        ReadingTheme.DARK_BLUE -> DarkBlue
        ReadingTheme.AMOLED_DARK -> AmoledDark
        ReadingTheme.HIGH_CONTRAST_LIGHT -> HighContrastLight
        ReadingTheme.HIGH_CONTRAST_DARK -> HighContrastDark
    }
}

@OptIn(ExperimentalTextApi::class)
object BsbFonts {
    val literata: FontFamily by lazy {
        FontFamily(
            Font(
                resId = R.font.literata_variable,
                weight = FontWeight.Normal,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(400),
                    FontVariation.opticalSizing(18.sp),
                ),
            ),
            Font(
                resId = R.font.literata_variable,
                weight = FontWeight.Medium,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(500),
                    FontVariation.opticalSizing(18.sp),
                ),
            ),
            Font(
                resId = R.font.literata_variable,
                weight = FontWeight.SemiBold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(600),
                    FontVariation.opticalSizing(18.sp),
                ),
            ),
            Font(
                resId = R.font.literata_variable,
                weight = FontWeight.Bold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(700),
                    FontVariation.opticalSizing(18.sp),
                ),
            ),
            Font(
                resId = R.font.literata_italic_variable,
                weight = FontWeight.Normal,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(400),
                    FontVariation.opticalSizing(18.sp),
                ),
            ),
            Font(
                resId = R.font.literata_italic_variable,
                weight = FontWeight.SemiBold,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(600),
                    FontVariation.opticalSizing(18.sp),
                ),
            ),
        )
    }

    val ebGaramond: FontFamily by lazy {
        FontFamily(
            Font(
                resId = R.font.eb_garamond_variable,
                weight = FontWeight.Normal,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                resId = R.font.eb_garamond_variable,
                weight = FontWeight.Medium,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(500)),
            ),
            Font(
                resId = R.font.eb_garamond_variable,
                weight = FontWeight.SemiBold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(600)),
            ),
            Font(
                resId = R.font.eb_garamond_variable,
                weight = FontWeight.Bold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(700)),
            ),
            Font(
                resId = R.font.eb_garamond_italic_variable,
                weight = FontWeight.Normal,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                resId = R.font.eb_garamond_italic_variable,
                weight = FontWeight.SemiBold,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(600)),
            ),
        )
    }

    val spectral: FontFamily by lazy {
        FontFamily(
            Font(
                resId = R.font.spectral_regular,
                weight = FontWeight.Normal,
                style = FontStyle.Normal,
            ),
            Font(
                resId = R.font.spectral_medium,
                weight = FontWeight.Medium,
                style = FontStyle.Normal,
            ),
            Font(
                resId = R.font.spectral_semibold,
                weight = FontWeight.SemiBold,
                style = FontStyle.Normal,
            ),
            Font(
                resId = R.font.spectral_bold,
                weight = FontWeight.Bold,
                style = FontStyle.Normal,
            ),
            Font(
                resId = R.font.spectral_italic,
                weight = FontWeight.Normal,
                style = FontStyle.Italic,
            ),
            Font(
                resId = R.font.spectral_semibold_italic,
                weight = FontWeight.SemiBold,
                style = FontStyle.Italic,
            ),
        )
    }

    val alegreya: FontFamily by lazy {
        FontFamily(
            Font(
                resId = R.font.alegreya_variable,
                weight = FontWeight.Normal,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                resId = R.font.alegreya_variable,
                weight = FontWeight.Medium,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(500)),
            ),
            Font(
                resId = R.font.alegreya_variable,
                weight = FontWeight.SemiBold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(600)),
            ),
            Font(
                resId = R.font.alegreya_variable,
                weight = FontWeight.Bold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(700)),
            ),
            Font(
                resId = R.font.alegreya_italic_variable,
                weight = FontWeight.Normal,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                resId = R.font.alegreya_italic_variable,
                weight = FontWeight.SemiBold,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(600)),
            ),
        )
    }

    val atkinsonNext: FontFamily by lazy {
        FontFamily(
            Font(
                resId = R.font.atkinson_next_variable,
                weight = FontWeight.Normal,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                resId = R.font.atkinson_next_variable,
                weight = FontWeight.Medium,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(500)),
            ),
            Font(
                resId = R.font.atkinson_next_variable,
                weight = FontWeight.SemiBold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(600)),
            ),
            Font(
                resId = R.font.atkinson_next_variable,
                weight = FontWeight.Bold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(700)),
            ),
            Font(
                resId = R.font.atkinson_next_italic_variable,
                weight = FontWeight.Normal,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                resId = R.font.atkinson_next_italic_variable,
                weight = FontWeight.SemiBold,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(600)),
            ),
        )
    }

    val frankRuhlHebrew: FontFamily by lazy {
        FontFamily(
            Font(
                resId = R.font.frank_ruhl_libre_variable,
                weight = FontWeight.Normal,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                resId = R.font.frank_ruhl_libre_variable,
                weight = FontWeight.Medium,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(500)),
            ),
            Font(
                resId = R.font.frank_ruhl_libre_variable,
                weight = FontWeight.Bold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(700)),
            ),
        )
    }

    private val literataOpszCache = java.util.concurrent.ConcurrentHashMap<Int, FontFamily>()
    private val sourceSerif4OpszCache = java.util.concurrent.ConcurrentHashMap<Int, FontFamily>()

    private fun buildSourceSerif4Family(opszSp: Int): FontFamily = FontFamily(
        Font(
            resId = R.font.source_serif_4_variable,
            weight = FontWeight.Normal,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(400),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
        Font(
            resId = R.font.source_serif_4_variable,
            weight = FontWeight.Medium,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(500),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
        Font(
            resId = R.font.source_serif_4_variable,
            weight = FontWeight.SemiBold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(600),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
        Font(
            resId = R.font.source_serif_4_variable,
            weight = FontWeight.Bold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(700),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
        Font(
            resId = R.font.source_serif_4_italic_variable,
            weight = FontWeight.Normal,
            style = FontStyle.Italic,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(400),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
        Font(
            resId = R.font.source_serif_4_italic_variable,
            weight = FontWeight.SemiBold,
            style = FontStyle.Italic,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(600),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
    )

    private fun buildLiterataFamily(opszSp: Int): FontFamily = FontFamily(
        Font(
            resId = R.font.literata_variable,
            weight = FontWeight.Normal,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(400),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
        Font(
            resId = R.font.literata_variable,
            weight = FontWeight.Medium,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(500),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
        Font(
            resId = R.font.literata_variable,
            weight = FontWeight.SemiBold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(600),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
        Font(
            resId = R.font.literata_variable,
            weight = FontWeight.Bold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(700),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
        Font(
            resId = R.font.literata_italic_variable,
            weight = FontWeight.Normal,
            style = FontStyle.Italic,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(400),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
        Font(
            resId = R.font.literata_italic_variable,
            weight = FontWeight.SemiBold,
            style = FontStyle.Italic,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(600),
                FontVariation.opticalSizing(opszSp.sp),
            ),
        ),
    )

    /**
     * Dynamic Literata optical sizing (`opsz` 7..72) in cached buckets:
     * 10sp (micro/running heads), 12..34sp (2sp body steps), 42sp (display titles & drop chapter numerals).
     */
    fun literataForOpticalSize(opticalSizeSp: Float): FontFamily {
        val bucket = when {
            opticalSizeSp <= 11f -> 10
            opticalSizeSp >= 36f -> 42
            else -> ((opticalSizeSp / 2f).roundToInt() * 2).coerceIn(12, 34)
        }
        return literataOpszCache.getOrPut(bucket) { buildLiterataFamily(bucket) }
    }

    /**
     * Dynamic Source Serif 4 optical sizing (`opsz` 8..60) in cached buckets matching Literata.
     */
    fun sourceSerif4ForOpticalSize(opticalSizeSp: Float): FontFamily {
        val bucket = when {
            opticalSizeSp <= 11f -> 10
            opticalSizeSp >= 36f -> 42
            else -> ((opticalSizeSp / 2f).roundToInt() * 2).coerceIn(12, 34)
        }
        return sourceSerif4OpszCache.getOrPut(bucket) { buildSourceSerif4Family(bucket) }
    }

    fun forChoice(choice: FontChoice, opticalSizeSp: Float = 18f): FontFamily = when (choice) {
        FontChoice.LITERATA -> literataForOpticalSize(opticalSizeSp)
        FontChoice.EB_GARAMOND -> ebGaramond
        FontChoice.SOURCE_SERIF_4 -> sourceSerif4ForOpticalSize(opticalSizeSp)
        FontChoice.SPECTRAL -> spectral
        FontChoice.ALEGREYA -> alegreya
        FontChoice.ATKINSON_HYPERLEGIBLE -> atkinsonNext
    }

    fun supportsSmallCapsFeature(choice: FontChoice): Boolean = when (choice) {
        FontChoice.LITERATA,
        FontChoice.EB_GARAMOND,
        FontChoice.SOURCE_SERIF_4,
        FontChoice.SPECTRAL,
        FontChoice.ALEGREYA -> true
        FontChoice.ATKINSON_HYPERLEGIBLE -> false
    }

    fun bodyFeatureSettings(choice: FontChoice): String = when (choice) {
        FontChoice.LITERATA,
        FontChoice.EB_GARAMOND,
        FontChoice.SOURCE_SERIF_4,
        FontChoice.SPECTRAL,
        FontChoice.ALEGREYA -> "onum, liga, kern"
        FontChoice.ATKINSON_HYPERLEGIBLE -> "kern, liga"
    }

    fun smallCapsFromCapsFeatureSettings(choice: FontChoice): String =
        if (supportsSmallCapsFeature(choice)) "c2sc, kern, liga" else "kern, liga"

    fun smallCapsFeatureSettings(choice: FontChoice): String =
        if (supportsSmallCapsFeature(choice)) "smcp, kern, liga" else "kern, liga"

    fun liningNumeralFeatureSettings(choice: FontChoice): String = "lnum, kern"
}

val LocalBsbPalette = staticCompositionLocalOf { BsbPalettes.WarmCream }
val LocalInstantCutMotion = staticCompositionLocalOf { false }

@Composable
fun BsbAppTheme(
    settings: ReaderSettings,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val systemDark = isSystemInDarkTheme()

    fun readSystemHighContrast(): Boolean = runCatching {
        Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1
    }.getOrDefault(false)

    fun readSystemReducedMotion(): Boolean {
        val animatorsDisabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            !ValueAnimator.areAnimatorsEnabled()
        } else {
            false
        }
        val scaleZero = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
        return animatorsDisabled || scaleZero
    }

    var systemHighContrast by remember(context) { mutableStateOf(readSystemHighContrast()) }
    var systemReducedMotion by remember(context) { mutableStateOf(readSystemReducedMotion()) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemHighContrast = readSystemHighContrast()
                systemReducedMotion = readSystemReducedMotion()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val baseTheme = if (settings.followSystemTheme) {
        if (systemDark) settings.preferredDarkTheme else settings.preferredLightTheme
    } else {
        settings.theme
    }

    val resolvedTheme = when {
        systemHighContrast -> if (baseTheme.isDark) {
            ReadingTheme.HIGH_CONTRAST_DARK
        } else {
            ReadingTheme.HIGH_CONTRAST_LIGHT
        }
        else -> baseTheme
    }

    val palette = BsbPalettes.forTheme(resolvedTheme)
    val instantCut = settings.eInkMode || systemReducedMotion

    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.paper,
            background = palette.paper,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.hairline,
            outlineVariant = palette.hairline,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.paper,
            background = palette.paper,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.hairline,
            outlineVariant = palette.hairline,
        )
    }

    val uiFont = BsbFonts.forChoice(settings.fontChoice)
    val baseTypo = Typography()
    val typography = remember(uiFont) {
        Typography(
            displayLarge = baseTypo.displayLarge.copy(fontFamily = uiFont),
            displayMedium = baseTypo.displayMedium.copy(fontFamily = uiFont),
            headlineLarge = baseTypo.headlineLarge.copy(fontFamily = uiFont),
            headlineMedium = baseTypo.headlineMedium.copy(fontFamily = uiFont),
            headlineSmall = baseTypo.headlineSmall.copy(fontFamily = uiFont),
            titleLarge = baseTypo.titleLarge.copy(fontFamily = uiFont),
            titleMedium = baseTypo.titleMedium.copy(fontFamily = uiFont),
            titleSmall = baseTypo.titleSmall.copy(fontFamily = uiFont),
            bodyLarge = baseTypo.bodyLarge.copy(fontFamily = uiFont),
            bodyMedium = baseTypo.bodyMedium.copy(fontFamily = uiFont),
            bodySmall = baseTypo.bodySmall.copy(fontFamily = uiFont),
            labelLarge = baseTypo.labelLarge.copy(fontFamily = uiFont),
            labelMedium = baseTypo.labelMedium.copy(fontFamily = uiFont),
            labelSmall = baseTypo.labelSmall.copy(fontFamily = uiFont),
        )
    }

    CompositionLocalProvider(
        LocalBsbPalette provides palette,
        LocalInstantCutMotion provides instantCut,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
