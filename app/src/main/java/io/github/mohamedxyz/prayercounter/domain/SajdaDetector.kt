package io.github.mohamedxyz.prayercounter.domain

/**
 * Turns a jittery "is the sensor covered?" signal into sajdas.
 *
 * A sajda is counted when the head comes back up, so the rak'ah number changes as you rise
 * and never while you are still down. Short flickers in either direction are ignored.
 *
 * Sensors only report changes, so call [update] regularly with the latest reading.
 */
class SajdaDetector(
    private val minCoveredMs: Long = 500,
    private val minClearMs: Long = 700,
) {
    /** True while a confirmed sajda is in progress. */
    var inSajda = false
        private set

    // Starts covered so a hand or pocket over the sensor at the start is not a sajda:
    // the sensor has to be seen clear once before anything counts.
    private var armed = false
    private var candidateSince: Long? = null

    /** Returns true at the moment a sajda is completed. */
    fun update(covered: Boolean, timeMs: Long): Boolean {
        val settled = if (armed) inSajda else true
        if (covered == settled) {
            candidateSince = null
            return false
        }
        val since = candidateSince ?: timeMs.also { candidateSince = it }
        val needed = if (covered) minCoveredMs else minClearMs
        if (timeMs - since < needed) return false

        candidateSince = null
        if (!armed) {
            armed = true
            return false
        }
        inSajda = covered
        return !covered
    }
}

/** Decides "covered" from a light sensor by comparing with the light level before the prayer. */
class LightClassifier(private var baseline: Float) {
    var covered = false
        private set

    fun update(lux: Float): Boolean {
        covered = if (covered) lux < baseline * 0.7f else lux < baseline * 0.5f
        // Follow slow changes such as sunset, but only while nothing is in front of the phone.
        if (!covered) baseline += (lux - baseline) * 0.02f
        return covered
    }

    companion object {
        /** Below this, a shadow is too close to the sensor's own noise. */
        const val MIN_LUX = 8f
    }
}

data class RakahCount(val target: Int, val sajdas: Int = 0) {
    val finished: Boolean get() = sajdas >= target * 2
    val rakah: Int get() = (sajdas / 2 + 1).coerceAtMost(target)
    val isFinal: Boolean get() = rakah == target

    /** Sajdas done in the current rak'ah: 0, 1, or 2 once the prayer is complete. */
    val sajdasInRakah: Int get() = if (finished) 2 else sajdas % 2

    /** True only on the step that moves into the last rak'ah. */
    fun entersFinal(previous: RakahCount): Boolean =
        sajdas > previous.sajdas && sajdas == (target - 1) * 2

    fun plus(change: Int) = copy(sajdas = (sajdas + change).coerceIn(0, target * 2))
}
