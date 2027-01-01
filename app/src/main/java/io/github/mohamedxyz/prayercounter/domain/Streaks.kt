package io.github.mohamedxyz.prayercounter.domain

object Streaks {
    /**
     * Days in a row one prayer was on time, ending today. Exempt days are skipped without
     * breaking the run. Today only breaks it once it is logged as late or missed.
     */
    fun current(today: Long, log: Map<Long, Status>): Int {
        var count = 0
        var day = today
        if (log[day] == null) day--
        while (true) {
            when (log[day]) {
                Status.ON_TIME -> count++
                Status.EXEMPT -> Unit
                else -> return count
            }
            day--
        }
    }

    fun all(today: Long, entries: List<LogEntry>): Map<Prayer, Int> {
        val byPrayer = entries.groupBy { it.prayer }
        return Prayer.entries.associateWith { p ->
            current(today, byPrayer[p].orEmpty().associate { it.day to it.status })
        }
    }
}
