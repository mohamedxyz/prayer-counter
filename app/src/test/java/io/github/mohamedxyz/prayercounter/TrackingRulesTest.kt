package io.github.mohamedxyz.prayercounter

import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.Qada
import io.github.mohamedxyz.prayercounter.domain.QadaEntry
import io.github.mohamedxyz.prayercounter.domain.QadaKey
import io.github.mohamedxyz.prayercounter.domain.Reason
import io.github.mohamedxyz.prayercounter.domain.Status.EXEMPT
import io.github.mohamedxyz.prayercounter.domain.Status.LATE
import io.github.mohamedxyz.prayercounter.domain.Status.MISSED
import io.github.mohamedxyz.prayercounter.domain.Status.ON_TIME
import io.github.mohamedxyz.prayercounter.domain.Streaks
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingRulesTest {
    private val day = 86_400_000L

    @Test fun `streak counts back from today`() {
        assertEquals(3, Streaks.current(10, mapOf(10L to ON_TIME, 9L to ON_TIME, 8L to ON_TIME, 7L to MISSED)))
        assertEquals("today not logged yet", 2, Streaks.current(10, mapOf(9L to ON_TIME, 8L to ON_TIME)))
        assertEquals(0, Streaks.current(10, mapOf(10L to MISSED, 9L to ON_TIME)))
        assertEquals("late breaks it", 1, Streaks.current(10, mapOf(10L to ON_TIME, 9L to LATE, 8L to ON_TIME)))
        assertEquals("a gap breaks it", 1, Streaks.current(10, mapOf(10L to ON_TIME, 8L to ON_TIME)))
        assertEquals(0, Streaks.current(10, emptyMap()))
    }

    @Test fun `exempt days pause a streak`() {
        assertEquals(2, Streaks.current(10, mapOf(10L to ON_TIME, 9L to EXEMPT, 8L to EXEMPT, 7L to ON_TIME)))
    }

    private fun entry(change: Int, reason: Reason, at: Long, short: Boolean = false) =
        QadaEntry(prayer = Prayer.ASR, change = change, reason = reason, createdAt = at, shortened = short)

    @Test fun `shortened prayers are owed separately`() {
        val owed = Qada.owed(listOf(entry(5, Reason.STARTING, 0), entry(2, Reason.MISSED, 0, true), entry(-1, Reason.MADE_UP, 0)))
        assertEquals(mapOf(QadaKey(Prayer.ASR) to 4, QadaKey(Prayer.ASR, true) to 2), owed)
    }

    @Test fun `estimate removes exempt days`() {
        assertEquals(365, Qada.estimateDays(1, 0, 0, 0))
        assertEquals(24, Qada.estimateDays(0, 1, 0, 6))
        assertEquals(0, Qada.estimateDays(0, 1, 0, 30))
    }

    @Test fun `forecast uses net pace and needs a week`() {
        val start = entry(100, Reason.STARTING, 0)
        val made = (0..9).map { entry(-2, Reason.MADE_UP, it * day) }
        assertEquals(Qada.Forecast.TooEarly, Qada.forecast(listOf(start), 10 * day))
        assertEquals(Qada.Forecast.TooEarly, Qada.forecast(listOf(start) + made, 6 * day))
        // 20 made up in 10 days is 2 a day, with 80 left.
        assertEquals(Qada.Forecast.Days(40), Qada.forecast(listOf(start) + made, 10 * day))
        val missed = (0..9).map { entry(2, Reason.MISSED, it * day) }
        assertEquals(Qada.Forecast.NotShrinking, Qada.forecast(listOf(start) + made + missed, 10 * day))
    }
}
