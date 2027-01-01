package io.github.mohamedxyz.prayercounter.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import io.github.mohamedxyz.prayercounter.data.SensorMode
import io.github.mohamedxyz.prayercounter.domain.LightClassifier
import kotlinx.coroutines.delay

data class SensorTestResult(
    val proximityCovers: Int,
    val lightCovers: Int,
    val brightEnough: Boolean,
    val mode: SensorMode,
)

/**
 * Watches both sensors while the user covers the phone a few times, and picks the one that saw it.
 * The first two seconds measure the normal light, so nothing may be in front of the phone yet.
 */
class SensorTest(context: Context, private val trace: SensorTrace) {
    private val sensors = context.getSystemService(SensorManager::class.java)

    suspend fun run(onProgress: (secondsLeft: Int, covering: Boolean) -> Unit): SensorTestResult {
        trace.clear()
        var near = false
        var proximityCovers = 0
        val samples = mutableListOf<Float>()
        var light: LightClassifier? = null
        var lightCovers = 0
        var lux = 0f
        val start = SystemClock.elapsedRealtime()
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                val time = SystemClock.elapsedRealtime() - start
                val value = event.values[0]
                if (event.sensor.type == Sensor.TYPE_PROXIMITY) {
                    trace.add(time, "proximity", value)
                    val nowNear = CounterEngine.isNear(value, event.sensor.maximumRange)
                    if (nowNear && !near && time > SETTLE_MS) proximityCovers++
                    near = nowNear
                } else {
                    trace.add(time, "light", value)
                    lux = value
                    val classifier = light
                    if (classifier == null) {
                        samples += value
                    } else {
                        val before = classifier.covered
                        if (classifier.update(value) && !before) lightCovers++
                    }
                }
            }
        }
        for (type in listOf(Sensor.TYPE_PROXIMITY, Sensor.TYPE_LIGHT)) {
            sensors.getDefaultSensor(type)?.let {
                sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
            }
        }
        try {
            var elapsed = 0L
            while (elapsed < TOTAL_MS) {
                onProgress(((TOTAL_MS - elapsed + 999) / 1000).toInt(), elapsed >= SETTLE_MS)
                delay(100)
                elapsed = SystemClock.elapsedRealtime() - start
                if (elapsed >= SETTLE_MS && light == null) {
                    light = LightClassifier(samples.sorted().getOrNull(samples.size / 2) ?: lux)
                }
            }
        } finally {
            sensors.unregisterListener(listener)
        }
        val bright = (samples.sorted().getOrNull(samples.size / 2) ?: 0f) >= LightClassifier.MIN_LUX
        return SensorTestResult(
            proximityCovers, lightCovers, bright, choose(proximityCovers, lightCovers, bright),
        )
    }

    companion object {
        private const val SETTLE_MS = 2_000L
        private const val TOTAL_MS = 12_000L

        /** The user covers the phone three times; seeing two is enough to trust a sensor. */
        fun choose(proximityCovers: Int, lightCovers: Int, brightEnough: Boolean): SensorMode = when {
            proximityCovers in 2..5 -> SensorMode.PROXIMITY
            brightEnough && lightCovers in 2..5 -> SensorMode.LIGHT
            else -> SensorMode.TAP
        }
    }
}
