package com.bsbapp

import com.bsbapp.ui.reader.clampFloatingBoxOffset
import com.bsbapp.ui.reader.computeFloatingReferencePlacement
import com.bsbapp.ui.reader.isBottomEdgeSwipeUpTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingReferencePlacementTest {

    @Test
    fun shortBoxPlacesBelowAnchorWhenVerseIsInUpperHalf() {
        val placement = computeFloatingReferencePlacement(
            boxWidthPx = 360f,
            boxHeightPx = 150f,
            safeLeftPx = 12f,
            safeTopPx = 40f,
            safeRightPx = 396f,
            safeBottomPx = 820f,
            anchorXPx = 200f,
            anchorYPx = 220f,
            clearancePx = 22f,
        )
        // Below anchor: 220 + 22 = 242, fits easily before 820
        assertEquals(242f, placement.yPx, 0.01f)
        assertTrue(placement.xPx in 12f..36f)
    }

    @Test
    fun shortBoxFlipsAboveAnchorWhenVerseIsNearBottom() {
        val placement = computeFloatingReferencePlacement(
            boxWidthPx = 360f,
            boxHeightPx = 160f,
            safeLeftPx = 12f,
            safeTopPx = 40f,
            safeRightPx = 396f,
            safeBottomPx = 820f,
            anchorXPx = 200f,
            anchorYPx = 740f,
            clearancePx = 22f,
        )
        // Below would be 762..922 (overflows 820), so flips above: 740 - 22 - 160 = 558
        assertEquals(558f, placement.yPx, 0.01f)
        assertTrue("Popup bottom should clear the tapped verse", placement.yPx + 160f <= 740f - 22f + 0.01f)
    }

    @Test
    fun tallBoxNearMiddlePicksSideWithMoreRoomAndStaysInBounds() {
        val placement = computeFloatingReferencePlacement(
            boxWidthPx = 360f,
            boxHeightPx = 420f,
            safeLeftPx = 12f,
            safeTopPx = 40f,
            safeRightPx = 396f,
            safeBottomPx = 820f,
            anchorXPx = 200f,
            anchorYPx = 460f,
            clearancePx = 22f,
        )
        // spaceBelow = 820 - 482 = 338, spaceAbove = 438 - 40 = 398 -> picks top edge (safeTopPx)
        assertEquals(40f, placement.yPx, 0.01f)
    }

    @Test
    fun wideScreenCentersAroundHorizontalAnchorAndClampsWithinSafeEdges() {
        val leftTap = computeFloatingReferencePlacement(
            boxWidthPx = 380f,
            boxHeightPx = 180f,
            safeLeftPx = 12f,
            safeTopPx = 24f,
            safeRightPx = 988f,
            safeBottomPx = 600f,
            anchorXPx = 120f,
            anchorYPx = 150f,
            clearancePx = 22f,
        )
        assertEquals(12f, leftTap.xPx, 0.01f)

        val rightTap = computeFloatingReferencePlacement(
            boxWidthPx = 380f,
            boxHeightPx = 180f,
            safeLeftPx = 12f,
            safeTopPx = 24f,
            safeRightPx = 988f,
            safeBottomPx = 600f,
            anchorXPx = 920f,
            anchorYPx = 150f,
            clearancePx = 22f,
        )
        assertEquals(608f, rightTap.xPx, 0.01f)
    }

    @Test
    fun nullAnchorDefaultsInsideSafeBounds() {
        val placement = computeFloatingReferencePlacement(
            boxWidthPx = 360f,
            boxHeightPx = 180f,
            safeLeftPx = 12f,
            safeTopPx = 40f,
            safeRightPx = 800f,
            safeBottomPx = 820f,
            anchorXPx = null,
            anchorYPx = null,
            clearancePx = 22f,
        )
        assertTrue(placement.xPx in 12f..(800f - 360f))
        assertTrue(placement.yPx in 40f..(820f - 180f))
    }

    @Test
    fun dragClampNeverEscapesViewportSafeBounds() {
        val clamped = clampFloatingBoxOffset(
            xPx = -100f,
            yPx = 2000f,
            minX = 12f,
            maxX = 420f,
            minY = 40f,
            maxY = 600f,
        )
        assertEquals(12f, clamped.xPx, 0.01f)
        assertEquals(600f, clamped.yPx, 0.01f)
    }

    @Test
    fun bottomEdgeSwipeUpTriggersOnlyFromBottomZoneAndUpward() {
        assertTrue(
            isBottomEdgeSwipeUpTrigger(
                startYPx = 810f,
                viewportHeightPx = 840f,
                edgeZoneHeightPx = 68f,
                deltaXPx = 6f,
                deltaYPx = -36f,
                minSwipeUpPx = 24f,
            )
        )
        assertFalse(
            "Mid-screen upward scroll must not hijack bottom-edge menu gesture",
            isBottomEdgeSwipeUpTrigger(
                startYPx = 500f,
                viewportHeightPx = 840f,
                edgeZoneHeightPx = 68f,
                deltaXPx = 0f,
                deltaYPx = -60f,
                minSwipeUpPx = 24f,
            )
        )
        assertFalse(
            "Horizontal swipe near bottom must not trigger menu",
            isBottomEdgeSwipeUpTrigger(
                startYPx = 810f,
                viewportHeightPx = 840f,
                edgeZoneHeightPx = 68f,
                deltaXPx = 50f,
                deltaYPx = -26f,
                minSwipeUpPx = 24f,
            )
        )
    }
}
