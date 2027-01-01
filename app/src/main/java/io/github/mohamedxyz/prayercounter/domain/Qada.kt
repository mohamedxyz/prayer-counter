package io.github.mohamedxyz.prayercounter.domain

import kotlin.math.ceil

enum class Reason { STARTING, MISSED, MADE_UP, CORRECTION }

data class QadaEntry(
    val id: Long = 0,
    val prayer: Prayer,
    val change: Int,
    val reason: Reason,
    val sourceDay: Long? = null,
    val shortened: Boolean = false,
    val createdAt: Long = 0,
)

/** Shortened prayers are owed separately, because they are made up with two rak'ahs. */
data class QadaKey(val prayer: Prayer, val shortened: Boolean = false)

object Qada {
    private const val DAY_MS = 86_400_000L

    fun owed(entries: List<QadaEntry>): Map<QadaKey, Int> =
        entries.groupBy { QadaKey(it.prayer, it.shortened) }
            .mapValues { (_, list) -> list.sumOf { it.change } }
            .filterValues { it > 0 }

    /** Rough number of days to owe for, from a period the user types in. */
    fun estimateDays(years: Int, months: Int, days: Int, exemptDaysPerMonth: Int): Int {
        val total = years * 365 + months * 30 + days
        val exempt = total / 30.0 * exemptDaysPerMonth.coerceIn(0, 30)
        return (total - exempt).toInt().coerceAtLeast(0)
    }

    fun madeUpSince(entries: List<QadaEntry>, since: Long): Int =
        -entries.filter { it.reason == Reason.MADE_UP && it.createdAt >= since }.sumOf { it.change }

    sealed interface Forecast {
        /** Less than a week of data. */
        data object TooEarly : Forecast
        /** New misses are keeping up with what is being made up. */
        data object NotShrinking : Forecast
        data class Days(val days: Int) : Forecast
    }

    /** Uses the net pace over the last 30 days: made up, minus newly missed. */
    fun forecast(entries: List<QadaEntry>, now: Long): Forecast {
        val first = entries.filter { it.reason == Reason.MADE_UP }.minOfOrNull { it.createdAt }
            ?: return Forecast.TooEarly
        val age = now - first
        if (age < 7 * DAY_MS) return Forecast.TooEarly
        val span = minOf(age, 30 * DAY_MS)
        val net = -entries
            .filter { it.reason == Reason.MADE_UP || it.reason == Reason.MISSED }
            .filter { it.createdAt >= now - span }
            .sumOf { it.change }
        if (net <= 0) return Forecast.NotShrinking
        val perDay = net / (span.toDouble() / DAY_MS)
        return Forecast.Days(ceil(owed(entries).values.sum() / perDay).toInt())
    }
}
