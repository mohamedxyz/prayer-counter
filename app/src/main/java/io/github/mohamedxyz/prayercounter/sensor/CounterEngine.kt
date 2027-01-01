package io.github.mohamedxyz.prayercounter.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import io.github.mohamedxyz.prayercounter.data.SensorMode
import io.github.mohamedxyz.prayercounter.domain.LightClassifier
import io.github.mohamedxyz.prayercounter.domain.RakahCount
import io.github.mohamedxyz.prayercounter.domain.SajdaDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CounterState(
    /** Seconds left to put the phone down, then 0. */
    val getReady: Int,
    val count: RakahCount,
    val inSajda: Boolean = false,
    val mode: SensorMode,
)

/** Runs one counted prayer. Everything happens on the main thread. */
class CounterEngine(private val context: Context) {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val state = MutableStateFlow<CounterState?>(null)
    val flow = state.asStateFlow()

    /** Raw readings of the last session, for working out why a phone miscounts. */
    val trace = SensorTrace()

    private var detector = SajdaDetector()
    private var light: LightClassifier? = null
    private val lightSamples = mutableListOf<Float>()
    private var covered = false
    private var startedAt = 0L
    private var lastTap = 0L
    private var vibrate = true

    private val listener = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(event: SensorEvent) {
            val value = event.values[0]
            when (event.sensor.type) {
                Sensor.TYPE_PROXIMITY -> {
                    trace.add(elapsed(), "proximity", value)
                    covered = isNear(value, event.sensor.maximumRange)
                }
                Sensor.TYPE_LIGHT -> {
                    trace.add(elapsed(), "light", value)
                    val classifier = light
                    if (classifier == null) lightSamples += value else covered = classifier.update(value)
                }
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val s = state.value ?: return
            val elapsed = elapsed()
            if (elapsed < GET_READY_MS) {
                state.value = s.copy(getReady = ((GET_READY_MS - elapsed + 999) / 1000).toInt())
            } else {
                if (s.getReady != 0) finishGettingReady()
                if (s.mode != SensorMode.TAP) {
                    val risen = detector.update(covered, elapsed)
                    state.update { it?.copy(getReady = 0, inSajda = detector.inSajda) }
                    if (risen) change(+1)
                }
            }
            handler.postDelayed(this, TICK_MS)
        }
    }

    fun start(mode: SensorMode, target: Int, vibrateFinal: Boolean) {
        stop()
        vibrate = vibrateFinal
        detector = SajdaDetector()
        light = null
        lightSamples.clear()
        covered = false
        lastTap = 0
        trace.clear()
        startedAt = SystemClock.elapsedRealtime()
        val sensor = when (mode) {
            SensorMode.PROXIMITY -> sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)
            SensorMode.LIGHT -> sensors.getDefaultSensor(Sensor.TYPE_LIGHT)
            SensorMode.TAP -> null
        }
        val working = sensor != null &&
            sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI, handler)
        state.value = CounterState(
            getReady = (GET_READY_MS / 1000).toInt(),
            count = RakahCount(target),
            mode = if (working) mode else SensorMode.TAP,
        )
        handler.post(tick)
    }

    private fun finishGettingReady() {
        state.update { it?.copy(getReady = 0) }
        if (state.value?.mode != SensorMode.LIGHT) return
        // The last second, when the phone is on the mat and the hand is gone.
        val baseline = lightSamples.takeLast(5).sorted().let { it.getOrNull(it.size / 2) } ?: 0f
        if (baseline < LightClassifier.MIN_LUX) {
            state.update { it?.copy(mode = SensorMode.TAP) }
        } else {
            light = LightClassifier(baseline)
        }
    }

    fun tap() {
        val s = state.value ?: return
        val now = elapsed()
        if (s.mode != SensorMode.TAP || s.getReady > 0 || now - lastTap < MIN_TAP_GAP_MS) return
        lastTap = now
        change(+1)
    }

    /** Also used by the −1 / +1 buttons. */
    fun change(by: Int) {
        val before = state.value?.count ?: return
        val after = before.plus(by)
        state.update { it?.copy(count = after) }
        if (vibrate && after.entersFinal(before)) buzz()
    }

    fun stop() {
        handler.removeCallbacks(tick)
        sensors.unregisterListener(listener)
        state.value = null
    }

    @Suppress("DEPRECATION") // The replacement needs Android 12.
    private fun buzz() {
        context.getSystemService(Vibrator::class.java)
            ?.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun elapsed() = SystemClock.elapsedRealtime() - startedAt

    companion object {
        private const val GET_READY_MS = 6_000L
        private const val TICK_MS = 100L
        private const val MIN_TAP_GAP_MS = 1_500L

        /** Most sensors only say "0" or "max"; the few that measure can see far past a prayer mat. */
        fun isNear(value: Float, max: Float): Boolean = value < minOf(max, 10f)
    }
}
