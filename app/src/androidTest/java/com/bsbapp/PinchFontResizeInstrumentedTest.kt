package com.bsbapp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bsbapp.ui.reader.pinchToResizeFont
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PinchFontResizeInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pinchOutEnlargesPinchInShrinksAndSingleTapPassesThrough() {
        var fontSizeSp by mutableFloatStateOf(17.5f)
        var committedSp by mutableFloatStateOf(17.5f)
        var tapCount by mutableIntStateOf(0)

        composeRule.setContent {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("pinch_canvas")
                    .pinchToResizeFont(
                        enabled = true,
                        currentFontSizeSp = fontSizeSp,
                        onPinchStart = {},
                        onPinchFontSizeChange = { fontSizeSp = it },
                        onPinchEnd = { committedSp = it },
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("child_tap")
                        .clickable { tapCount++ }
                )
            }
        }

        // Single-finger tap must pass through unconsumed to child
        composeRule.onNodeWithTag("child_tap").performTouchInput { click() }
        composeRule.waitForIdle()
        assertEquals(1, tapCount)
        assertEquals(17.5f, fontSizeSp, 0.001f)

        // Two-finger spread enlarges text without triggering child tap
        composeRule.onNodeWithTag("pinch_canvas").performTouchInput {
            val cy = centerY
            val cx = centerX
            pinch(
                start0 = Offset(cx - 60f, cy),
                end0 = Offset(cx - 220f, cy),
                start1 = Offset(cx + 60f, cy),
                end1 = Offset(cx + 220f, cy),
                durationMillis = 250L,
            )
        }
        composeRule.waitForIdle()
        assertTrue("Expected fontSizeSp to increase after pinch-out, got $fontSizeSp", fontSizeSp > 17.5f)
        assertEquals(fontSizeSp, committedSp, 0.001f)
        assertEquals("Pinch gesture must not trigger child click", 1, tapCount)

        val enlargedSp = fontSizeSp

        // Two-finger pinch inward shrinks text without triggering child tap
        composeRule.onNodeWithTag("pinch_canvas").performTouchInput {
            val cy = centerY
            val cx = centerX
            pinch(
                start0 = Offset(cx - 220f, cy),
                end0 = Offset(cx - 50f, cy),
                start1 = Offset(cx + 220f, cy),
                end1 = Offset(cx + 50f, cy),
                durationMillis = 250L,
            )
        }
        composeRule.waitForIdle()
        assertTrue("Expected fontSizeSp to decrease after pinch-in, got $fontSizeSp vs $enlargedSp", fontSizeSp < enlargedSp)
        assertEquals(fontSizeSp, committedSp, 0.001f)
        assertEquals("Pinch gesture must not trigger child click", 1, tapCount)
    }
}
