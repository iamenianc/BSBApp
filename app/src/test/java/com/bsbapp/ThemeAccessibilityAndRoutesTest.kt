package com.bsbapp

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.ui.navigation.AppRoute
import com.bsbapp.ui.navigation.ColophonRoute
import com.bsbapp.ui.navigation.LibraryRoute
import com.bsbapp.ui.navigation.PickerRoute
import com.bsbapp.ui.navigation.ReaderRoute
import com.bsbapp.ui.navigation.SearchRoute
import com.bsbapp.ui.navigation.SettingsRoute
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.BsbPalettes
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeAccessibilityAndRoutesTest {

    private fun contrastRatio(a: Color, b: Color): Float {
        val l1 = maxOf(a.luminance(), b.luminance())
        val l2 = minOf(a.luminance(), b.luminance())
        return (l1 + 0.05f) / (l2 + 0.05f)
    }

    @Test
    fun defaultPalettesAvoidPureWhitePaperAndPureBlackInkPerRule10() {
        val defaultThemes = listOf(
            ReadingTheme.WARM_CREAM,
            ReadingTheme.MUTED_STONE,
            ReadingTheme.SAGE_GREEN,
            ReadingTheme.SOFT_CHARCOAL,
            ReadingTheme.DARK_BLUE,
            ReadingTheme.AMOLED_DARK,
        )
        for (theme in defaultThemes) {
            val p = BsbPalettes.forTheme(theme)
            assertNotEquals("${theme.name} paper must never be pure #FFFFFF", Color.White, p.paper)
            assertNotEquals("${theme.name} ink must never be pure #000000", Color.Black, p.ink)
            assertEquals(theme.isDark, p.isDark)
        }
    }

    @Test
    fun highContrastPalettesMeetWcagAaaAcrossAllTextRolesAndHighlightWashes() {
        val hcThemes = listOf(ReadingTheme.HIGH_CONTRAST_LIGHT, ReadingTheme.HIGH_CONTRAST_DARK)
        for (theme in hcThemes) {
            val p = BsbPalettes.forTheme(theme)
            assertTrue("${theme.name} ink >= 7:1", contrastRatio(p.ink, p.paper) >= 7.0f)
            assertTrue("${theme.name} inkSecondary >= 7:1", contrastRatio(p.inkSecondary, p.paper) >= 7.0f)
            assertTrue("${theme.name} inkMuted >= 7:1", contrastRatio(p.inkMuted, p.paper) >= 7.0f)
            assertTrue("${theme.name} accent >= 7:1", contrastRatio(p.accent, p.paper) >= 7.0f)
            for ((key, pigment) in p.highlights) {
                val blendedPaper = pigment.wash.compositeOver(p.paper)
                val ratio = contrastRatio(p.ink, blendedPaper)
                assertTrue("${theme.name} $key wash ink contrast >= 7:1 (got $ratio)", ratio >= 7.0f)
            }
        }
    }

    @Test
    fun allSixPalettesMaintainLegibleInkOnEveryHighlightWashAndFallbackSafely() {
        for (theme in ReadingTheme.entries) {
            val p = BsbPalettes.forTheme(theme)
            assertTrue("${theme.name} primary ink >= 7:1", contrastRatio(p.ink, p.paper) >= 7.0f)
            assertTrue("${theme.name} accent >= 4.5:1", contrastRatio(p.accent, p.paper) >= 4.5f)
            for (colorKey in listOf("OCHRE", "SAGE", "SLATE", "ROSE")) {
                val pigment = p.highlightFor(colorKey)
                assertEquals(colorKey, pigment.key)
                val blendedPaper = pigment.wash.compositeOver(p.paper)
                val ratio = contrastRatio(p.ink, blendedPaper)
                assertTrue("${theme.name} $colorKey wash contrast >= 4.5:1 (got $ratio)", ratio >= 4.5f)
            }
            // Unknown color key falls back to first pigment without crashing
            assertEquals("OCHRE", p.highlightFor("NON_EXISTENT").key)
        }
    }

    @Test
    fun fontOpenTypeFeatureSettingsMatchTypefaceCapabilities() {
        val serifs = listOf(
            FontChoice.LITERATA,
            FontChoice.EB_GARAMOND,
            FontChoice.SOURCE_SERIF_4,
            FontChoice.SPECTRAL,
            FontChoice.ALEGREYA,
        )
        for (serif in serifs) {
            assertTrue("${serif.name} should support native small caps", BsbFonts.supportsSmallCapsFeature(serif))
            assertEquals("onum, liga, kern", BsbFonts.bodyFeatureSettings(serif))
            assertEquals("c2sc, kern, liga", BsbFonts.smallCapsFromCapsFeatureSettings(serif))
            assertEquals("smcp, kern, liga", BsbFonts.smallCapsFeatureSettings(serif))
            assertEquals("lnum, kern", BsbFonts.liningNumeralFeatureSettings(serif))
        }

        assertFalse(BsbFonts.supportsSmallCapsFeature(FontChoice.ATKINSON_HYPERLEGIBLE))
        assertEquals("kern, liga", BsbFonts.bodyFeatureSettings(FontChoice.ATKINSON_HYPERLEGIBLE))
        assertEquals("kern, liga", BsbFonts.smallCapsFromCapsFeatureSettings(FontChoice.ATKINSON_HYPERLEGIBLE))
        assertEquals("kern, liga", BsbFonts.smallCapsFeatureSettings(FontChoice.ATKINSON_HYPERLEGIBLE))
        assertEquals("lnum, kern", BsbFonts.liningNumeralFeatureSettings(FontChoice.ATKINSON_HYPERLEGIBLE))
    }

    @Test
    fun allNavigation3RoutesRoundTripThroughKotlinxSerialization() {
        val routes: List<AppRoute> = listOf(
            ReaderRoute,
            PickerRoute(currentBookId = 19, currentChapter = 23),
            SearchRoute(currentBookId = 43, currentBookName = "John"),
            LibraryRoute(initialTab = 2),
            SettingsRoute,
            ColophonRoute,
        )
        for (route in routes) {
            val encoded = Json.encodeToString<AppRoute>(route)
            val decoded = Json.decodeFromString<AppRoute>(encoded)
            assertEquals(route, decoded)
        }
    }
}
