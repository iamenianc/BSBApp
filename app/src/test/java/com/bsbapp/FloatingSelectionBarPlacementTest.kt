package com.bsbapp

import com.bsbapp.ui.reader.computeFloatingSelectionBarPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingSelectionBarPlacementTest {

    @Test
    fun placesAboveSelectedVerseWhenRoomAboveIsAvailable() {
        val placement = computeFloatingSelectionBarPlacement(
            barWidthPx = 280f,
            barHeightPx = 56f,
            safeLeftPx = 16f,
            safeTopPx = 40f,
            safeRightPx = 396f,
            safeBottomPx = 820f,
            anchorTopYPx = 320f,
            anchorBottomYPx = 348f,
            anchorCenterXPx = 200f,
            aboveClearancePx = 12f,
            belowClearancePx = 36f,
        )
        assertTrue("Should prefer placing above selection", placement.placedAbove)
        assertEquals(252f, placement.yPx, 0.01f) // 320 - 12 - 56
        assertEquals(60f, placement.xPx, 0.01f) // 200 - 140
    }

    @Test
    fun flipsBelowSelectedVerseWhenVerseIsNearTopOfScreen() {
        val placement = computeFloatingSelectionBarPlacement(
            barWidthPx = 280f,
            barHeightPx = 56f,
            safeLeftPx = 16f,
            safeTopPx = 40f,
            safeRightPx = 396f,
            safeBottomPx = 820f,
            anchorTopYPx = 76f,
            anchorBottomYPx = 104f,
            anchorCenterXPx = 210f,
            aboveClearancePx = 12f,
            belowClearancePx = 36f,
        )
        assertFalse("Should flip below when space above is insufficient", placement.placedAbove)
        assertEquals(140f, placement.yPx, 0.01f) // 104 + 36
        assertTrue("Bar top must clear selection handles", placement.yPx >= 104f + 36f - 0.01f)
    }

    @Test
    fun tallSelectionSpanningViewportPicksSideWithMoreSpaceAndClampsInBounds() {
        val placement = computeFloatingSelectionBarPlacement(
            barWidthPx = 280f,
            barHeightPx = 112f,
            safeLeftPx = 16f,
            safeTopPx = 40f,
            safeRightPx = 396f,
            safeBottomPx = 820f,
            anchorTopYPx = 110f,
            anchorBottomYPx = 720f,
            anchorCenterXPx = 200f,
            aboveClearancePx = 12f,
            belowClearancePx = 36f,
        )
        // spaceAbove = (110 - 12) - 40 = 58; spaceBelow = 820 - (720 + 36) = 64 -> below wins
        assertFalse(placement.placedAbove)
        assertEquals(820f - 112f, placement.yPx, 0.01f)
    }

    @Test
    fun horizontalPlacementAlwaysFloatsAwayFromEdges() {
        val leftAnchored = computeFloatingSelectionBarPlacement(
            barWidthPx = 280f,
            barHeightPx = 56f,
            safeLeftPx = 16f,
            safeTopPx = 40f,
            safeRightPx = 800f,
            safeBottomPx = 600f,
            anchorTopYPx = 250f,
            anchorBottomYPx = 280f,
            anchorCenterXPx = 40f,
            aboveClearancePx = 12f,
            belowClearancePx = 36f,
        )
        assertEquals(16f, leftAnchored.xPx, 0.01f)

        val rightAnchored = computeFloatingSelectionBarPlacement(
            barWidthPx = 280f,
            barHeightPx = 56f,
            safeLeftPx = 16f,
            safeTopPx = 40f,
            safeRightPx = 800f,
            safeBottomPx = 600f,
            anchorTopYPx = 250f,
            anchorBottomYPx = 280f,
            anchorCenterXPx = 780f,
            aboveClearancePx = 12f,
            belowClearancePx = 36f,
        )
        assertEquals(520f, rightAnchored.xPx, 0.01f)
    }

    @Test
    fun nullAnchorFallsBackCleanlyInsideSafeBounds() {
        val placement = computeFloatingSelectionBarPlacement(
            barWidthPx = 280f,
            barHeightPx = 56f,
            safeLeftPx = 16f,
            safeTopPx = 40f,
            safeRightPx = 400f,
            safeBottomPx = 800f,
            anchorTopYPx = null,
            anchorBottomYPx = null,
            anchorCenterXPx = null,
            aboveClearancePx = 12f,
            belowClearancePx = 36f,
        )
        assertTrue(placement.xPx in 16f..(400f - 280f))
        assertTrue(placement.yPx in 40f..(800f - 56f))
    }
}
