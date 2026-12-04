package com.bsbapp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.ui.picker.BOOK_PICKER_DRAWER_PANEL_TAG
import com.bsbapp.ui.picker.BOOK_PICKER_DRAWER_ROOT_TAG
import com.bsbapp.ui.picker.BookPickerEdgeDrawer
import com.bsbapp.ui.theme.BsbAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookPickerEdgeDrawerInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun swipingFromLeftEdgeGraduallyRevealsBookMenuAndSwipingLeftClosesIt() {
        var isOpen by mutableStateOf(false)
        var readerTapCount by mutableIntStateOf(0)
        val observedProgress = mutableListOf<Float>()

        composeRule.setContent {
            BsbAppTheme(settings = ReaderSettings()) {
                BookPickerEdgeDrawer(
                    isOpen = isOpen,
                    edgeSwipeEnabled = true,
                    onOpenChange = { isOpen = it },
                    onProgressChanged = { observedProgress.add(it) },
                    drawerContent = {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            BasicText("Books & Passages")
                        }
                    },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("reader_surface")
                            .clickable { readerTapCount++ },
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText("Genesis 1:1")
                    }
                }
            }
        }

        // Initially closed: book menu is not composed and taps reach reader normally
        composeRule.onNodeWithText("Books & Passages").assertDoesNotExist()
        composeRule.onNodeWithTag("reader_surface").performTouchInput { click(Offset(10f, centerY)) }
        composeRule.waitForIdle()
        assertEquals(1, readerTapCount)
        assertFalse(isOpen)

        // Swiping from mid-screen rightward must NOT open the left-edge drawer
        composeRule.onNodeWithTag(BOOK_PICKER_DRAWER_ROOT_TAG).performTouchInput {
            swipeRight(startX = width * 0.45f, endX = width * 0.90f, durationMillis = 250L)
        }
        composeRule.waitForIdle()
        assertFalse("Mid-screen swipe must not open book menu", isOpen)
        composeRule.onNodeWithText("Books & Passages").assertDoesNotExist()

        // Short slow left-edge peek (< 28%) reveals gradually then snaps back closed without clicking reader
        val tapsBeforePeek = readerTapCount
        observedProgress.clear()
        composeRule.onNodeWithTag(BOOK_PICKER_DRAWER_ROOT_TAG).performTouchInput {
            val cy = centerY
            down(Offset(4f, cy))
            val steps = 8
            val targetX = width * 0.16f
            for (i in 1..steps) {
                advanceEventTime(35L)
                moveTo(Offset(4f + (targetX - 4f) * (i.toFloat() / steps), cy))
            }
            advanceEventTime(120L)
            up()
        }
        composeRule.waitForIdle()
        assertFalse("Short slow left-edge peek should snap back closed", isOpen)
        assertTrue(
            "Expected partial reveal progress during short peek, got $observedProgress",
            observedProgress.any { it in 0.04f..0.24f },
        )
        assertEquals("Short edge peek must not trigger reader click", tapsBeforePeek, readerTapCount)
        composeRule.onNodeWithText("Books & Passages").assertDoesNotExist()

        // Gradual swipe from the left edge tracks intermediate progress (0 < p < 1) and settles open
        val tapsBeforeEdgeOpen = readerTapCount
        observedProgress.clear()
        composeRule.onNodeWithTag(BOOK_PICKER_DRAWER_ROOT_TAG).performTouchInput {
            val cy = centerY
            down(Offset(4f, cy))
            val steps = 12
            val targetX = width * 0.65f
            for (i in 1..steps) {
                advanceEventTime(20L)
                moveTo(Offset(4f + (targetX - 4f) * (i.toFloat() / steps), cy))
            }
            advanceEventTime(20L)
            up()
        }
        composeRule.waitForIdle()
        assertTrue("Expected drawer to settle open after left-edge swipe", isOpen)
        assertTrue(
            "Expected intermediate reveal progress values during drag, got $observedProgress",
            observedProgress.any { it in 0.05f..0.60f },
        )
        composeRule.onNodeWithText("Books & Passages").assertIsDisplayed()
        assertEquals("Edge swipe must not trigger reader click", tapsBeforeEdgeOpen, readerTapCount)

        // Swiping left on the open book menu dismisses it back to the reader
        composeRule.onNodeWithTag(BOOK_PICKER_DRAWER_PANEL_TAG).performTouchInput {
            swipeLeft(startX = width * 0.80f, endX = width * 0.10f, durationMillis = 240L)
        }
        composeRule.waitForIdle()
        assertFalse("Expected drawer to close after leftward swipe", isOpen)
        composeRule.onNodeWithText("Books & Passages").assertDoesNotExist()
    }
}
