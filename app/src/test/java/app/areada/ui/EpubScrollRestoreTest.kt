package app.areada.ui

import app.areada.ui.reader.EpubScrollRestoreState
import app.areada.ui.reader.computeTargetScrollY
import app.areada.ui.reader.computeWebViewMaxScroll
import app.areada.ui.reader.computeWebViewScrollFraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubScrollRestoreTest {
    @Test
    fun computesMaxScrollAndFractionAccurately() {
        assertEquals(0, computeWebViewMaxScroll(range = 800, extent = 800))
        assertEquals(0, computeWebViewMaxScroll(range = 600, extent = 800))
        assertEquals(1200, computeWebViewMaxScroll(range = 2000, extent = 800))

        assertEquals(0f to false, computeWebViewScrollFraction(scrollY = 0, maxScroll = 0))
        assertEquals(0f to false, computeWebViewScrollFraction(scrollY = 10, maxScroll = 1))
        assertEquals(0.45f to true, computeWebViewScrollFraction(scrollY = 450, maxScroll = 1000))
        assertEquals(1f to true, computeWebViewScrollFraction(scrollY = 1200, maxScroll = 1000))
        assertEquals(0f to true, computeWebViewScrollFraction(scrollY = -20, maxScroll = 1000))
    }

    @Test
    fun computesTargetScrollYWithRoundingAndClamping() {
        assertEquals(0, computeTargetScrollY(maxScroll = 0, progress = 0.5f))
        assertEquals(0, computeTargetScrollY(maxScroll = -100, progress = 0.5f))
        assertEquals(333, computeTargetScrollY(maxScroll = 1000, progress = 0.3334f))
        assertEquals(1000, computeTargetScrollY(maxScroll = 1000, progress = 1.5f))
        assertEquals(0, computeTargetScrollY(maxScroll = 1000, progress = -0.2f))
    }

    @Test
    fun restoreStateStartsInactiveForZeroFraction() {
        val state = EpubScrollRestoreState(initialFraction = 0f)
        assertFalse(state.isPending)
        assertFalse(state.onTick(maxScroll = 1000, isFinalAttempt = false))
    }

    @Test
    fun restoreStateWaitsForLayoutAndStabilization() {
        val state = EpubScrollRestoreState(initialFraction = 0.62f)
        assertTrue(state.isPending)

        // Not yet laid out: must stay pending and must not apply
        assertFalse(state.onTick(maxScroll = 0, isFinalAttempt = false))
        assertTrue(state.isPending)
        assertFalse(state.shouldCancelOnDown())

        // First layout measurement arrives
        assertTrue(state.onTick(maxScroll = 1000, isFinalAttempt = false))
        assertTrue(state.isPending)
        assertTrue(state.shouldCancelOnDown())

        // Images/CSS expand height -> reapply and stay pending
        assertTrue(state.onTick(maxScroll = 1400, isFinalAttempt = false))
        assertTrue(state.isPending)

        // Height matches previous tick at attempt >= 3 -> finish cleanly
        assertTrue(state.onTick(maxScroll = 1400, isFinalAttempt = false))
        assertFalse(state.isPending)
    }

    @Test
    fun restoreStateCancelsImmediatelyOnUserScrollOrRequest() {
        val state = EpubScrollRestoreState(initialFraction = 0.5f)
        assertTrue(state.isPending)

        state.cancelByUser()
        assertFalse(state.isPending)
        assertTrue(state.cancelledByUser)

        state.prepareForPageFinished()
        assertFalse(state.isPending)
        assertFalse(state.onTick(maxScroll = 1000, isFinalAttempt = false))
    }

    @Test
    fun restoreStateResetReArmsForReloadedChapter() {
        val state = EpubScrollRestoreState(initialFraction = 0.5f)
        state.markScrollRequestHandled()
        assertFalse(state.isPending)
        assertTrue(state.cancelledByUser)

        state.reset(0.75f)
        assertTrue(state.isPending)
        assertFalse(state.cancelledByUser)
        assertEquals(0.75f, state.targetFraction, 0.0001f)
    }

    @Test
    fun restoreStateStopsOnFinalAttempt() {
        val state = EpubScrollRestoreState(initialFraction = 0.8f)
        assertFalse(state.onTick(maxScroll = 0, isFinalAttempt = true))
        assertFalse(state.isPending)
    }
}
