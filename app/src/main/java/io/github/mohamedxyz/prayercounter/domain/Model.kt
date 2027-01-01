package io.github.mohamedxyz.prayercounter.domain

enum class Prayer(private val fullRakats: Int) {
    FAJR(2), DHUHR(4), ASR(4), MAGHRIB(3), ISHA(4);

    /** Travel only shortens the four-rak'ah prayers. */
    val canShorten: Boolean get() = fullRakats == 4

    fun rakats(shortened: Boolean): Int = if (shortened && canShorten) 2 else fullRakats
}

enum class Status { ON_TIME, LATE, MISSED, EXEMPT }

/** One prayer on one day. [day] is an epoch day; a day runs from Fajr to the next Fajr. */
data class LogEntry(
    val day: Long,
    val prayer: Prayer,
    val status: Status,
    val automatic: Boolean = false,
    val shortened: Boolean = false,
    val loggedAt: Long = 0,
)
