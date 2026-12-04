package com.bsbapp

import com.bsbapp.ui.picker.BookPickerEdgeSwipeMath
import com.bsbapp.ui.picker.EdgeDragDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookPickerEdgeSwipeTest {

    @Test
    fun drawerWidthIsFullWidthOnPhonesAndCappedSidePanelOnWideScreens() {
        assertEquals(360f, BookPickerEdgeSwipeMath.computeDrawerWidthDp(360f), 0.01f)
        assertEquals(412f, BookPickerEdgeSwipeMath.computeDrawerWidthDp(412f), 0.01f)
        assertEquals(599f, BookPickerEdgeSwipeMath.computeDrawerWidthDp(599f), 0.01f)

        // Wide / landscape / tablet screens cap drawer width at 460dp
        assertEquals(460f, BookPickerEdgeSwipeMath.computeDrawerWidthDp(600f), 0.01f)
        assertEquals(460f, BookPickerEdgeSwipeMath.computeDrawerWidthDp(840f), 0.01f)
        assertEquals(460f, BookPickerEdgeSwipeMath.computeDrawerWidthDp(1080f), 0.01f)
    }

    @Test
    fun leftEdgeZoneRespectsLeftInsetAndRejectsMidScreenTouches() {
        assertTrue(BookPickerEdgeSwipeMath.isInLeftEdgeZone(startXPx = 0f, leftInsetPx = 0f, edgeZonePx = 120f))
        assertTrue(BookPickerEdgeSwipeMath.isInLeftEdgeZone(startXPx = 120f, leftInsetPx = 0f, edgeZonePx = 120f))
        assertFalse(BookPickerEdgeSwipeMath.isInLeftEdgeZone(startXPx = 121f, leftInsetPx = 0f, edgeZonePx = 120f))
        assertFalse(BookPickerEdgeSwipeMath.isInLeftEdgeZone(startXPx = -1f, leftInsetPx = 0f, edgeZonePx = 120f))

        // Camera cutout or nav inset shifts the trigger boundary inward
        assertTrue(BookPickerEdgeSwipeMath.isInLeftEdgeZone(startXPx = 180f, leftInsetPx = 80f, edgeZonePx = 120f))
        assertFalse(BookPickerEdgeSwipeMath.isInLeftEdgeZone(startXPx = 205f, leftInsetPx = 80f, edgeZonePx = 120f))
    }

    @Test
    fun openDragLockCapturesRightwardDragAndAbortsVerticalOrLeftwardDrag() {
        val slop = 24f
        assertEquals(EdgeDragDecision.PENDING, BookPickerEdgeSwipeMath.evaluateOpenDragLock(10f, 2f, slop))
        assertEquals(EdgeDragDecision.CAPTURE, BookPickerEdgeSwipeMath.evaluateOpenDragLock(26f, 4f, slop))
        assertEquals(EdgeDragDecision.ABORT, BookPickerEdgeSwipeMath.evaluateOpenDragLock(6f, 32f, slop))
        assertEquals(EdgeDragDecision.ABORT, BookPickerEdgeSwipeMath.evaluateOpenDragLock(6f, -32f, slop))
        assertEquals(EdgeDragDecision.ABORT, BookPickerEdgeSwipeMath.evaluateOpenDragLock(-24f, 0f, slop))
    }

    @Test
    fun closeDragLockCapturesLeftwardDragAndAbortsVerticalOrRightwardDrag() {
        val slop = 24f
        assertEquals(EdgeDragDecision.PENDING, BookPickerEdgeSwipeMath.evaluateCloseDragLock(-10f, 2f, slop))
        assertEquals(EdgeDragDecision.CAPTURE, BookPickerEdgeSwipeMath.evaluateCloseDragLock(-30f, 4f, slop))
        assertEquals(EdgeDragDecision.ABORT, BookPickerEdgeSwipeMath.evaluateCloseDragLock(-6f, 34f, slop))
        assertEquals(EdgeDragDecision.ABORT, BookPickerEdgeSwipeMath.evaluateCloseDragLock(26f, 0f, slop))
    }

    @Test
    fun progressAndTranslationTrackFingerGraduallyFromOffscreenLeftToZero() {
        val widthPx = 1000f
        assertEquals(0f, BookPickerEdgeSwipeMath.computeOpenProgress(0f, 0f, widthPx), 0.001f)
        assertEquals(0.25f, BookPickerEdgeSwipeMath.computeOpenProgress(0f, 250f, widthPx), 0.001f)
        assertEquals(0.60f, BookPickerEdgeSwipeMath.computeOpenProgress(0f, 600f, widthPx), 0.001f)
        assertEquals(1f, BookPickerEdgeSwipeMath.computeOpenProgress(0f, 1400f, widthPx), 0.001f)
        assertEquals(0f, BookPickerEdgeSwipeMath.computeOpenProgress(0f, -100f, widthPx), 0.001f)

        assertEquals(-1000f, BookPickerEdgeSwipeMath.computePanelTranslationX(0f, widthPx), 0.01f)
        assertEquals(-750f, BookPickerEdgeSwipeMath.computePanelTranslationX(0.25f, widthPx), 0.01f)
        assertEquals(-400f, BookPickerEdgeSwipeMath.computePanelTranslationX(0.60f, widthPx), 0.01f)
        assertEquals(0f, BookPickerEdgeSwipeMath.computePanelTranslationX(1f, widthPx), 0.01f)
    }

    @Test
    fun settleDecisionUsesHysteresisAndFlingVelocityOverrides() {
        val fling = 900f

        // Opening from closed: >= 28% commits open; < 28% snaps back closed unless flung right
        assertFalse(BookPickerEdgeSwipeMath.shouldSettleOpen(0.20f, 0f, fling, wasOpenAtStart = false))
        assertTrue(BookPickerEdgeSwipeMath.shouldSettleOpen(0.30f, 0f, fling, wasOpenAtStart = false))
        assertTrue(BookPickerEdgeSwipeMath.shouldSettleOpen(0.10f, 1000f, fling, wasOpenAtStart = false))
        assertFalse(BookPickerEdgeSwipeMath.shouldSettleOpen(0.80f, -1000f, fling, wasOpenAtStart = false))

        // Closing from open: < 72% closes; >= 72% stays open unless flung left
        assertTrue(BookPickerEdgeSwipeMath.shouldSettleOpen(0.80f, 0f, fling, wasOpenAtStart = true))
        assertFalse(BookPickerEdgeSwipeMath.shouldSettleOpen(0.65f, 0f, fling, wasOpenAtStart = true))
        assertFalse(BookPickerEdgeSwipeMath.shouldSettleOpen(0.90f, -1000f, fling, wasOpenAtStart = true))
        assertTrue(BookPickerEdgeSwipeMath.shouldSettleOpen(0.20f, 1000f, fling, wasOpenAtStart = true))
    }

    @Test
    fun systemGestureExclusionRectCapsVerticalBandAtMaxHeightAndCentersIt() {
        val rect = BookPickerEdgeSwipeMath.computeExclusionRect(
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            leftInsetPx = 0f,
            edgeZonePx = 120f,
            maxBandHeightPx = 600f,
        )
        assertEquals(0f, rect.left, 0.01f)
        assertEquals(120f, rect.right, 0.01f)
        assertEquals(600f, rect.height, 0.01f)
        assertEquals(900f, rect.top, 0.01f)
        assertEquals(1500f, rect.bottom, 0.01f)
    }
}
