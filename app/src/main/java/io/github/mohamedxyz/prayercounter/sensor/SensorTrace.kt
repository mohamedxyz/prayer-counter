package io.github.mohamedxyz.prayercounter.sensor

import android.os.Build

class SensorTrace {
    private val lines = ArrayDeque<String>()

    val isEmpty: Boolean get() = lines.isEmpty()

    fun add(timeMs: Long, sensor: String, value: Float) {
        if (lines.size >= MAX_LINES) lines.removeFirst()
        lines += "$timeMs,$sensor,$value"
    }

    fun clear() = lines.clear()

    fun toText(): String = buildString {
        appendLine("# ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        appendLine("ms,sensor,value")
        lines.forEach { appendLine(it) }
    }

    private companion object {
        const val MAX_LINES = 4_000
    }
}
