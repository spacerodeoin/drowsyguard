package com.example.drowsyguard

import com.example.drowsyguard.ml.DrowsinessLevel
import com.example.drowsyguard.ml.DrowsinessTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DrowsinessTrackerTest {

    private fun tracker() = DrowsinessTracker(
        windowMs = 6_000L,
        closedProbabilityThreshold = 0.5f,
        warningPerclos = 0.25f,
        drowsyPerclos = 0.5f,
        microsleepMs = 1_200L,
    )

    @Test
    fun `open eyes stay ALERT`() {
        val tracker = tracker()
        var level = DrowsinessLevel.DROWSY
        for (t in 0..10) {
            level = tracker.update(closedProbability = 0.05f, timestampMs = t * 200L).level
        }
        assertEquals(DrowsinessLevel.ALERT, level)
    }

    @Test
    fun `sustained closure over microsleep threshold escalates to DROWSY`() {
        val tracker = tracker()
        // First frame closed at t=0, then keep closed. Continuous closure measured from t=0.
        tracker.update(closedProbability = 0.9f, timestampMs = 0L)
        val assessment = tracker.update(closedProbability = 0.9f, timestampMs = 1_300L)
        assertEquals(DrowsinessLevel.DROWSY, assessment.level)
        assertTrue(assessment.continuousClosedMs >= 1_200L)
    }

    @Test
    fun `reopening eyes resets continuous closure`() {
        val tracker = tracker()
        tracker.update(closedProbability = 0.9f, timestampMs = 0L)
        tracker.update(closedProbability = 0.9f, timestampMs = 800L)
        val reopened = tracker.update(closedProbability = 0.1f, timestampMs = 1_000L)
        assertEquals(0L, reopened.continuousClosedMs)
    }

    @Test
    fun `moderate intermittent closure produces WARNING via perclos`() {
        val tracker = tracker()
        var perclos = 0f
        // Alternate closed/open frames over the window → ~50% closed, but no long streak.
        // Use a short microsleep-safe cadence: closed frames never persist >1.2s.
        var t = 0L
        var closed = true
        repeat(20) {
            val prob = if (closed) 0.9f else 0.1f
            val a = tracker.update(prob, t)
            perclos = a.perclos
            closed = !closed
            t += 300L
        }
        // ~50% closure with alternation → perclos in warning/drowsy band; assert at least WARNING.
        assertTrue(perclos >= 0.25f)
    }

    @Test
    fun `old samples are evicted from the window`() {
        val tracker = tracker()
        // Closed burst well in the past.
        tracker.update(0.9f, 0L)
        tracker.update(0.9f, 500L)
        // Long gap, then steady open frames beyond the 6s window.
        var level = DrowsinessLevel.DROWSY
        var t = 8_000L
        repeat(10) {
            level = tracker.update(0.05f, t).level
            t += 300L
        }
        assertEquals(DrowsinessLevel.ALERT, level)
    }
}
