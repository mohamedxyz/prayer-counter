package io.github.mohamedxyz.prayercounter.domain

import java.time.Instant
import java.time.LocalDate

object CatchUp {
    /** Longer absences are asked about instead of being added as missed. */
    const val MAX_AUTOMATIC_DAYS = 30L

    /**
     * Prayers from [fromDay] on whose time has ended and that began at or after [trackingStart].
     * The caller skips the ones that are already logged.
     */
    fun ended(
        times: PrayerTimesProvider,
        fromDay: Long,
        trackingStart: Instant,
        now: Instant,
    ): List<Pair<Long, Prayer>> {
        val today = times.prayerDate(now).toEpochDay()
        return (fromDay..today).flatMap { day ->
            val dayTimes = times.day(LocalDate.ofEpochDay(day))
            Prayer.entries
                .filter { dayTimes[it].start >= trackingStart && dayTimes[it].end <= now }
                .map { day to it }
        }
    }
}
