package com.bsbapp.web.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import bsbapp.webapp.generated.resources.Res
import bsbapp.webapp.generated.resources.alegreya_italic_variable
import bsbapp.webapp.generated.resources.alegreya_variable
import bsbapp.webapp.generated.resources.atkinson_next_italic_variable
import bsbapp.webapp.generated.resources.atkinson_next_variable
import bsbapp.webapp.generated.resources.eb_garamond_italic_variable
import bsbapp.webapp.generated.resources.eb_garamond_variable
import bsbapp.webapp.generated.resources.literata_italic_variable
import bsbapp.webapp.generated.resources.literata_variable
import bsbapp.webapp.generated.resources.source_serif_4_italic_variable
import bsbapp.webapp.generated.resources.source_serif_4_variable
import bsbapp.webapp.generated.resources.spectral_italic
import bsbapp.webapp.generated.resources.spectral_regular
import bsbapp.webapp.generated.resources.spectral_semibold
import com.bsbapp.web.data.FontChoice
import com.bsbapp.web.data.ReaderSettings
import com.bsbapp.web.data.ReadingTheme
import org.jetbrains.compose.resources.Font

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
    val accent: Color,
    val accentSubtle: Color,
    val selectionBg: Color,
    val highlights: Map<String, HighlightPigment>,
) {
    fun highlightFor(key: String): HighlightPigment =
        highlights[key] ?: highlights.values.first()
}

object BsbPalettes {
    private fun lightHighlights(isHighContrast: Boolean): Map<String, HighlightPigment> = mapOf(
        "OCHRE" to HighlightPigment("OCHRE", "Ochre", if (isHighContrast) Color(0x52D6A73A) else Color(0x3DD1A347), Color(0xFF9E7018), Color(0xFFC2922E)),
        "SAGE" to HighlightPigment("SAGE", "Sage", if (isHighContrast) Color(0x475E8C62) else Color(0x366B8E6E), Color(0xFF3E6B43), Color(0xFF5D8561)),
        "SLATE" to HighlightPigment("SLATE", "Slate", if (isHighContrast) Color(0x47567594) else Color(0x335B7894), Color(0xFF365573), Color(0xFF53728F)),
        "ROSE" to HighlightPigment("ROSE", "Rose", if (isHighContrast) Color(0x45A85C5C) else Color(0x33A66262), Color(0xFF8C3E3E), Color(0xFFA35858)),
    )

    private fun darkHighlights(isHighContrast: Boolean): Map<String, HighlightPigment> = mapOf(
        "OCHRE" to HighlightPigment("OCHRE", "Ochre", if (isHighContrast) Color(0x45C99C3B) else Color(0x38B88D35), Color(0xFFD9AE54), Color(0xFFC99D42)),
        "SAGE" to HighlightPigment("SAGE", "Sage", if (isHighContrast) Color(0x456E9E72) else Color(0x385E8A63), Color(0xFF8BB88F), Color(0xFF77A37B)),
        "SLATE" to HighlightPigment("SLATE", "Slate", if (isHighContrast) Color(0x45688EB3) else Color(0x385B7FA1), Color(0xFF8FB0CF), Color(0xFF799BBD)),
        "ROSE" to HighlightPigment("ROSE", "Rose", if (isHighContrast) Color(0x45BA6F6F) else Color(0x38A66060), Color(0xFFD48B8B), Color(0xFFC47A7A)),
    )

    val WarmCream = BsbPalette(
        theme = ReadingTheme.WARM_CREAM, isDark = false,
        paper = Color(0xFFF6F1E6), surface = Color(0xFFEDE6D6), surfaceSubtle = Color(0xFFF1EBDD),
        ink = Color(0xFF231F1A), inkSecondary = Color(0xFF665D50), inkMuted = Color(0xFF8A8070),
        hairline = Color(0xFFDAD0BC), accent = Color(0xFF8A3B2C), accentSubtle = Color(0x1F8A3B2C),
        selectionBg = Color(0x388A3B2C), highlights = lightHighlights(false),
    )

    val MutedStone = BsbPalette(
        theme = ReadingTheme.MUTED_STONE, isDark = false,
        paper = Color(0xFFEBE8E0), surface = Color(0xFFE0DCD2), surfaceSubtle = Color(0xFFE5E2D9),
        ink = Color(0xFF242320), inkSecondary = Color(0xFF5D5A52), inkMuted = Color(0xFF7D7970),
        hairline = Color(0xFFCEC9BD), accent = Color(0xFF7E3A2D), accentSubtle = Color(0x1F7E3A2D),
        selectionBg = Color(0x337E3A2D), highlights = lightHighlights(false),
    )

    val SageGreen = BsbPalette(
        theme = ReadingTheme.SAGE_GREEN, isDark = false,
        paper = Color(0xFFE6ECE4), surface = Color(0xFFD9E2D7), surfaceSubtle = Color(0xFFDFE7DD),
        ink = Color(0xFF1F2620), inkSecondary = Color(0xFF4F5D51), inkMuted = Color(0xFF6F7D71),
        hairline = Color(0xFFC2CEC0), accent = Color(0xFF7A382B), accentSubtle = Color(0x1F7A382B),
        selectionBg = Color(0x337A382B), highlights = lightHighlights(false),
    )

    val SoftCharcoal = BsbPalette(
        theme = ReadingTheme.SOFT_CHARCOAL, isDark = true,
        paper = Color(0xFF1C1B19), surface = Color(0xFF252320), surfaceSubtle = Color(0xFF211F1C),
        ink = Color(0xFFE6DFD3), inkSecondary = Color(0xFFA79E8F), inkMuted = Color(0xFF7D7568),
        hairline = Color(0xFF36322D), accent = Color(0xFFD47B6A), accentSubtle = Color(0x26D47B6A),
        selectionBg = Color(0x3AD47B6A), highlights = darkHighlights(false),
    )

    val DarkBlue = BsbPalette(
        theme = ReadingTheme.DARK_BLUE, isDark = true,
        paper = Color(0xFF131A24), surface = Color(0xFF1B2432), surfaceSubtle = Color(0xFF17202C),
        ink = Color(0xFFE2E6EC), inkSecondary = Color(0xFF9AA7B8), inkMuted = Color(0xFF707D8F),
        hairline = Color(0xFF2A3648), accent = Color(0xFFDC8675), accentSubtle = Color(0x26DC8675),
        selectionBg = Color(0x3ADC8675), highlights = darkHighlights(false),
    )

    val AmoledDark = BsbPalette(
        theme = ReadingTheme.AMOLED_DARK, isDark = true,
        paper = Color(0xFF000000), surface = Color(0xFF121212), surfaceSubtle = Color(0xFF0B0B0B),
        ink = Color(0xFFE8E2D8), inkSecondary = Color(0xFFA0988B), inkMuted = Color(0xFF736C62),
        hairline = Color(0xFF262421), accent = Color(0xFFDF8574), accentSubtle = Color(0x26DF8574),
        selectionBg = Color(0x3ADF8574), highlights = darkHighlights(false),
    )

    val HighContrastLight = BsbPalette(
        theme = ReadingTheme.HIGH_CONTRAST_LIGHT, isDark = false,
        paper = Color(0xFFFAF8F3), surface = Color(0xFFEEEAE0), surfaceSubtle = Color(0xFFF3F0E8),
        ink = Color(0xFF111111), inkSecondary = Color(0xFF3D3A34), inkMuted = Color(0xFF5A564E),
        hairline = Color(0xFFB5AFA2), accent = Color(0xFF8C2D19), accentSubtle = Color(0x228C2D19),
        selectionBg = Color(0x388C2D19), highlights = lightHighlights(true),
    )

    val HighContrastDark = BsbPalette(
        theme = ReadingTheme.HIGH_CONTRAST_DARK, isDark = true,
        paper = Color(0xFF0A0A0A), surface = Color(0xFF191919), surfaceSubtle = Color(0xFF121212),
        ink = Color(0xFFF5F2EB), inkSecondary = Color(0xFFC2BCB0), inkMuted = Color(0xFF948E82),
        hairline = Color(0xFF45423D), accent = Color(0xFFF09482), accentSubtle = Color(0x2BF09482),
        selectionBg = Color(0x40F09482), highlights = darkHighlights(true),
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

@Composable
fun rememberBsbFontFamily(choice: FontChoice): FontFamily = when (choice) {
    FontChoice.LITERATA -> FontFamily(
        Font(Res.font.literata_variable, FontWeight.Normal),
        Font(Res.font.literata_variable, FontWeight.Medium),
        Font(Res.font.literata_variable, FontWeight.SemiBold),
        Font(Res.font.literata_italic_variable, FontWeight.Normal, FontStyle.Italic),
    )
    FontChoice.EB_GARAMOND -> FontFamily(
        Font(Res.font.eb_garamond_variable, FontWeight.Normal),
        Font(Res.font.eb_garamond_variable, FontWeight.Medium),
        Font(Res.font.eb_garamond_variable, FontWeight.SemiBold),
        Font(Res.font.eb_garamond_italic_variable, FontWeight.Normal, FontStyle.Italic),
    )
    FontChoice.SOURCE_SERIF_4 -> FontFamily(
        Font(Res.font.source_serif_4_variable, FontWeight.Normal),
        Font(Res.font.source_serif_4_variable, FontWeight.Medium),
        Font(Res.font.source_serif_4_variable, FontWeight.SemiBold),
        Font(Res.font.source_serif_4_italic_variable, FontWeight.Normal, FontStyle.Italic),
    )
    FontChoice.SPECTRAL -> FontFamily(
        Font(Res.font.spectral_regular, FontWeight.Normal),
        Font(Res.font.spectral_semibold, FontWeight.Medium),
        Font(Res.font.spectral_semibold, FontWeight.SemiBold),
        Font(Res.font.spectral_italic, FontWeight.Normal, FontStyle.Italic),
    )
    FontChoice.ALEGREYA -> FontFamily(
        Font(Res.font.alegreya_variable, FontWeight.Normal),
        Font(Res.font.alegreya_variable, FontWeight.Medium),
        Font(Res.font.alegreya_variable, FontWeight.SemiBold),
        Font(Res.font.alegreya_italic_variable, FontWeight.Normal, FontStyle.Italic),
    )
    FontChoice.ATKINSON_HYPERLEGIBLE -> FontFamily(
        Font(Res.font.atkinson_next_variable, FontWeight.Normal),
        Font(Res.font.atkinson_next_variable, FontWeight.Medium),
        Font(Res.font.atkinson_next_variable, FontWeight.SemiBold),
        Font(Res.font.atkinson_next_italic_variable, FontWeight.Normal, FontStyle.Italic),
    )
}

val LocalBsbPalette = staticCompositionLocalOf { BsbPalettes.WarmCream }

@Composable
fun BsbWebTheme(
    settings: ReaderSettings,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val effectiveTheme = if (settings.followSystemTheme) {
        if (systemDark) settings.preferredDarkTheme else settings.preferredLightTheme
    } else {
        settings.theme
    }
    val palette = BsbPalettes.forTheme(effectiveTheme)
    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            background = palette.paper,
            surface = palette.surface,
            onBackground = palette.ink,
            onSurface = palette.ink,
            outline = palette.hairline,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            background = palette.paper,
            surface = palette.surface,
            onBackground = palette.ink,
            onSurface = palette.ink,
            outline = palette.hairline,
        )
    }

    CompositionLocalProvider(LocalBsbPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
