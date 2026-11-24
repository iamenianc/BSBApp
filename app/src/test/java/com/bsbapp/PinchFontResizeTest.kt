package com.bsbapp

import androidx.compose.ui.geometry.Offset
import com.bsbapp.data.prefs.ReaderBounds
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.prefs.ReaderSettingsSnapshot
import com.bsbapp.ui.reader.PinchFontResizeMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinchFontResizeTest {

    @Test
    fun pinchToResizeDefaultsEnabledAndRoundTripsInSettingsSnapshot() {
        val defaults = ReaderSettings()
        assertTrue(defaults.pinchToResizeFont)
        assertTrue(defaults.toSnapshot().pinchToResizeFont)
        assertTrue(ReaderSettingsSnapshot().pinchToResizeFont)

        val disabled = defaults.copy(pinchToResizeFont = false)
        assertFalse(disabled.toSnapshot().pinchToResizeFont)
    }

    @Test
    fun spreadIncreasesAndPinchDecreasesQuantizedFontSizeInHalfSpSteps() {
        val padPx = 120f
        val anchorSpanPx = 300f
        val anchorSp = 17.5f

        // Unchanged span keeps font size identical
        assertEquals(
            17.5f,
            PinchFontResizeMath.computeQuantizedFontSizeSp(anchorSp, anchorSpanPx, anchorSpanPx, padPx),
            0.001f,
        )

        // Spreading fingers apart enlarges text in 0.5sp steps
        val larger = PinchFontResizeMath.computeQuantizedFontSizeSp(
            anchorFontSizeSp = anchorSp,
            anchorSpanPx = anchorSpanPx,
            currentSpanPx = anchorSpanPx + 150f,
            spanPaddingPx = padPx,
        )
        assertTrue("Expected larger font size than $anchorSp, got $larger", larger > anchorSp)
        assertEquals("Expected 0.5sp quantization", 0f, (larger * 2f) % 1f, 0.001f)

        // Pinching fingers closer shrinks text in 0.5sp steps
        val smaller = PinchFontResizeMath.computeQuantizedFontSizeSp(
            anchorFontSizeSp = anchorSp,
            anchorSpanPx = anchorSpanPx,
            currentSpanPx = anchorSpanPx - 150f,
            spanPaddingPx = padPx,
        )
        assertTrue("Expected smaller font size than $anchorSp, got $smaller", smaller < anchorSp)
        assertEquals("Expected 0.5sp quantization", 0f, (smaller * 2f) % 1f, 0.001f)
    }

    @Test
    fun spanPaddingPreventsHypersensitiveJumpsWhenFingersStartCloseTogether() {
        val padPx = 120f
        val closeStartSpan = 90f
        // Moving fingers apart by 90px (2x unpadded distance) should NOT double font size to 35sp
        val result = PinchFontResizeMath.computeQuantizedFontSizeSp(
            anchorFontSizeSp = 17.5f,
            anchorSpanPx = closeStartSpan,
            currentSpanPx = closeStartSpan + 90f,
            spanPaddingPx = padPx,
        )
        assertTrue("Expected smooth moderate increase (~25sp), got $result", result in 23.0f..27.0f)
    }

    @Test
    fun fontSizeClampsCleanlyToReaderBounds() {
        val padPx = 100f
        val huge = PinchFontResizeMath.computeQuantizedFontSizeSp(
            anchorFontSizeSp = 30f,
            anchorSpanPx = 100f,
            currentSpanPx = 1200f,
            spanPaddingPx = padPx,
        )
        assertEquals(ReaderBounds.MAX_FONT_SIZE_SP, huge, 0.001f)

        val tiny = PinchFontResizeMath.computeQuantizedFontSizeSp(
            anchorFontSizeSp = 14f,
            anchorSpanPx = 500f,
            currentSpanPx = 10f,
            spanPaddingPx = padPx,
        )
        assertEquals(ReaderBounds.MIN_FONT_SIZE_SP, tiny, 0.001f)
    }

    @Test
    fun computeSpanPxReturnsExactDistanceForTwoPointersAndSymmetricSpanForThree() {
        assertEquals(0f, PinchFontResizeMath.computeSpanPx(emptyList()), 0.001f)
        assertEquals(0f, PinchFontResizeMath.computeSpanPx(listOf(Offset(10f, 20f))), 0.001f)

        // 3-4-5 right triangle -> distance 50f
        val twoSpan = PinchFontResizeMath.computeSpanPx(
            listOf(Offset(0f, 0f), Offset(30f, 40f))
        )
        assertEquals(50f, twoSpan, 0.001f)

        // Three points on circle of radius 100 centered at (0,0) -> diameter 200f
        val r = 100f
        val h = (kotlin.math.sqrt(3.0) / 2.0 * r).toFloat()
        val threeSpan = PinchFontResizeMath.computeSpanPx(
            listOf(Offset(r, 0f), Offset(-r / 2f, h), Offset(-r / 2f, -h))
        )
        assertEquals(200f, threeSpan, 0.01f)
    }

    @Test
    fun formatFontSizeSpOmitsDecimalForWholeSizesAndPreservesHalfSteps() {
        assertEquals("11 sp", PinchFontResizeMath.formatFontSizeSp(11.0f))
        assertEquals("17.5 sp", PinchFontResizeMath.formatFontSizeSp(17.5f))
        assertEquals("24 sp", PinchFontResizeMath.formatFontSizeSp(24.0f))
        assertEquals("38 sp", PinchFontResizeMath.formatFontSizeSp(38.0f))
    }
}
