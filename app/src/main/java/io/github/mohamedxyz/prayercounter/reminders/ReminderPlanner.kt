package io.github.mohamedxyz.prayercounter.reminders

import io.github.mohamedxyz.prayercounter.data.Settings
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.PrayerTimesProvider
import java.time.Duration
import java.time.Instant

enum class ReminderKind { STARTED, ENDING }

data class Reminder(val at: Instant, val day: Long, val prayer: Prayer, val kind: ReminderKind)

object ReminderPlanner {
    /** The first reminder strictly after [after], or null if reminders are off. */
    fun next(times: PrayerTimesProvider, s: Settings, after: Instant): Reminder? {
        if (!s.remindAtStart && !s.remindBeforeEnd) return null
        val today = times.prayerDate(after)
        return (0L..2L).asSequence().flatMap { offset ->
            val date = today.plusDays(offset)
            val day = times.day(date)
            s.reminderPrayers.asSequence().flatMap { prayer ->
                val w = day[prayer]
                buildList {
                    if (s.remindAtStart) {
                        add(Reminder(w.start, date.toEpochDay(), prayer, ReminderKind.STARTED))
                    }
                    if (s.remindBeforeEnd) {
                        // A short window must not warn before the prayer has even begun.
                        val at = maxOf(w.end.minus(Duration.ofMinutes(s.minutesBeforeEnd.toLong())), w.start)
                        add(Reminder(at, date.toEpochDay(), prayer, ReminderKind.ENDING))
                    }
                }
            }
        }.filter { it.at > after }.minWithOrNull(compareBy({ it.at }, { it.prayer }))
    }

    /** Everything due in the same minute, because Dhuhr and Asr can end together. */
    fun due(times: PrayerTimesProvider, s: Settings, from: Instant, to: Instant): List<Reminder> {
        val found = mutableListOf<Reminder>()
        var cursor = from
        while (true) {
            val next = next(times, s, cursor) ?: break
            if (next.at > to) break
            found += all(times, s, next.at)
            cursor = next.at
        }
        return found
    }

    private fun all(times: PrayerTimesProvider, s: Settings, at: Instant): List<Reminder> =
        s.reminderPrayers.sorted().mapNotNull { next(times, s.copy(reminderPrayers = setOf(it)), at.minusMillis(1)) }
            .filter { it.at == at }
}
