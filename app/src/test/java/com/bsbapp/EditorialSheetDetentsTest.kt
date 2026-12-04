package com.bsbapp

import com.bsbapp.ui.reader.computeEditorialSheetDetents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorialSheetDetentsTest {

    @Test
    fun defaultPeekFillsHalfScreenHeightAcrossPortraitDevices() {
        // Compact phone (640dp), standard phone (800dp), Galaxy Flip (879dp), tall phone / tablet portrait (1004dp, 1280dp)
        listOf(640f, 800f, 879f, 1004f, 1280f).forEach { screenHeightDp ->
            val detents = computeEditorialSheetDetents(availableHeightDp = screenHeightDp)
            assertEquals(
                "Expected exact half-screen default height for $screenHeightDp dp",
                screenHeightDp * 0.50f,
                detents.peekHeightDp,
                0.001f,
            )
            assertEquals(
                "Expected 86% expanded height for $screenHeightDp dp",
                screenHeightDp * 0.86f,
                detents.fullHeightDp,
                0.001f,
            )
            assertTrue(detents.fullHeightDp > detents.peekHeightDp)
            assertTrue(detents.dismissThresholdDp < detents.peekHeightDp)
        }
    }

    @Test
    fun tallPortraitScreenIsNotCappedAtFixed440Dp() {
        val detents = computeEditorialSheetDetents(availableHeightDp = 1000f)
        assertEquals(500f, detents.peekHeightDp, 0.001f)
    }

    @Test
    fun tinySplitScreenWindowStillClampsSafely() {
        val detents = computeEditorialSheetDetents(availableHeightDp = 240f)
        assertEquals(160f, detents.peekHeightDp, 0.001f)
        assertEquals(206.4f, detents.fullHeightDp, 0.01f)
        assertTrue(detents.fullHeightDp <= 240f - 32f)
    }
}
