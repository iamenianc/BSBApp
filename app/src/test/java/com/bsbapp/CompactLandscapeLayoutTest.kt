package com.bsbapp

import com.bsbapp.data.prefs.ReaderBounds
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.ui.reader.COMPACT_LANDSCAPE_TOTAL_IDLE_RAIL_WIDTH
import com.bsbapp.ui.reader.ReaderViewModel
import com.bsbapp.ui.reader.computeLandscapeMeasureDp
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CompactLandscapeLayoutTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun landscapeMeasureRespectsUserWidthFractionAndIdleRails() {
        val screenW = 840f
        val expectedUsableCompact = screenW - COMPACT_LANDSCAPE_TOTAL_IDLE_RAIL_WIDTH.value

        val compactFull = computeLandscapeMeasureDp(
            availableWidthDp = screenW,
            landscapeWidthFraction = 1.0f,
            isCompactLandscape = true,
        )
        assertEquals(expectedUsableCompact, compactFull, 0.01f)

        val compactNarrow = computeLandscapeMeasureDp(
            availableWidthDp = screenW,
            landscapeWidthFraction = ReaderBounds.MIN_LANDSCAPE_WIDTH_FRACTION,
            isCompactLandscape = true,
        )
        assertEquals(expectedUsableCompact * ReaderBounds.MIN_LANDSCAPE_WIDTH_FRACTION, compactNarrow, 0.01f)
        assertTrue(compactNarrow < compactFull)

        // Clamping beyond bounds
        val clampedHigh = computeLandscapeMeasureDp(screenW, 1.5f, isCompactLandscape = true)
        assertEquals(compactFull, clampedHigh, 0.01f)
        val clampedLow = computeLandscapeMeasureDp(screenW, 0.1f, isCompactLandscape = true)
        assertEquals(compactNarrow, clampedLow, 0.01f)

        // Non-compact landscape uses full available width without idle rail deduction
        val nonCompactFull = computeLandscapeMeasureDp(screenW, 1.0f, isCompactLandscape = false)
        assertEquals(screenW, nonCompactFull, 0.01f)
    }

    @Test
    fun viewModelPreviewsPersistsAndSnapshotsLandscapeWidthFraction() = runTest(mainDispatcherRule.dispatcher) {
        val store = TestFixtures.createRichFakeStore()
        val bibleRepo = BibleRepository(store, mainDispatcherRule.dispatcher)
        val userRepo = UserDataRepository(FakeUserDao(), mainDispatcherRule.dispatcher)
        val prefs = FakeReaderPreferencesStore(ReaderSettings())
        val vm = ReaderViewModel(bibleRepo, userRepo, prefs)
        advanceUntilIdle()

        assertEquals(ReaderBounds.DEFAULT_LANDSCAPE_WIDTH_FRACTION, vm.uiState.value.settings.landscapeWidthFraction, 0.001f)

        // Live preview quantizes to 0.05 steps
        vm.previewLandscapeWidthFraction(0.93f)
        assertEquals(0.95f, vm.uiState.value.settings.landscapeWidthFraction, 0.001f)

        // Commit persists to preferences and snapshot round-trip
        vm.updateLandscapeWidthFraction(0.70f)
        advanceUntilIdle()
        assertEquals(0.70f, prefs.currentSettings().landscapeWidthFraction, 0.001f)

        val snapshot = prefs.currentSettings().toSnapshot()
        assertEquals(0.70f, snapshot.landscapeWidthFraction, 0.001f)

        val restoredPrefs = FakeReaderPreferencesStore()
        restoredPrefs.restoreFromSnapshot(snapshot)
        assertEquals(0.70f, restoredPrefs.currentSettings().landscapeWidthFraction, 0.001f)
    }
}
