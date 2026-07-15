package com.example.drowsyguard.ml

/** Aggregated drowsiness level derived from a stream of per-frame eye states. */
enum class DrowsinessLevel { ALERT, WARNING, DROWSY }

/**
 * Immutable snapshot of the tracker's current assessment.
 *
 * @param level current debounced drowsiness level
 * @param perclos fraction [0,1] of recent frames with eyes closed (PERCLOS metric)
 * @param continuousClosedMs how long the eyes have been continuously closed, in ms
 */
data class DrowsinessAssessment(
    val level: DrowsinessLevel,
    val perclos: Float,
    val continuousClosedMs: Long,
)

/**
 * Turns noisy per-frame eye-closed predictions into a stable drowsiness signal using two
 * complementary heuristics:
 *
 *  1. **PERCLOS** — the proportion of eye-closure over a sliding time window. Elevated
 *     PERCLOS is the standard, well-validated indicator of drowsiness.
 *  2. **Continuous closure** — a single sustained eye closure (a microsleep) escalates
 *     straight to [DrowsinessLevel.DROWSY] even before the window fills.
 *
 * The class is pure (no Android dependencies) and takes timestamps as parameters, which
 * makes it fully unit-testable.
 */
class DrowsinessTracker(
    private val windowMs: Long = 6_000L,
    private val closedProbabilityThreshold: Float = 0.5f,
    private val warningPerclos: Float = 0.25f,
    private val drowsyPerclos: Float = 0.5f,
    private val microsleepMs: Long = 1_200L,
) {
    private data class Sample(val timestampMs: Long, val closed: Boolean)

    private val samples = ArrayDeque<Sample>()
    private var closedSinceMs: Long? = null

    /**
     * Record a frame and return the updated assessment.
     *
     * @param closedProbability probability the eyes are closed this frame, in [0,1]
     * @param timestampMs monotonic timestamp of the frame (e.g. SystemClock.elapsedRealtime)
     */
    fun update(closedProbability: Float, timestampMs: Long): DrowsinessAssessment {
        val closed = closedProbability >= closedProbabilityThreshold

        samples.addLast(Sample(timestampMs, closed))
        evictOlderThan(timestampMs - windowMs)

        closedSinceMs = when {
            closed && closedSinceMs == null -> timestampMs
            !closed -> null
            else -> closedSinceMs
        }
        val continuousClosedMs = closedSinceMs?.let { timestampMs - it } ?: 0L

        val perclos = if (samples.isEmpty()) {
            0f
        } else {
            samples.count { it.closed }.toFloat() / samples.size
        }

        val level = when {
            continuousClosedMs >= microsleepMs -> DrowsinessLevel.DROWSY
            perclos >= drowsyPerclos -> DrowsinessLevel.DROWSY
            perclos >= warningPerclos -> DrowsinessLevel.WARNING
            else -> DrowsinessLevel.ALERT
        }

        return DrowsinessAssessment(level, perclos, continuousClosedMs)
    }

    /** Reset all state, e.g. when the face is lost or monitoring is paused. */
    fun reset() {
        samples.clear()
        closedSinceMs = null
    }

    private fun evictOlderThan(cutoffMs: Long) {
        while (samples.isNotEmpty() && samples.first().timestampMs < cutoffMs) {
            samples.removeFirst()
        }
    }
}
