package io.github.mohamedxyz.prayercounter

import io.github.mohamedxyz.prayercounter.data.Settings
import io.github.mohamedxyz.prayercounter.domain.Method
import io.github.mohamedxyz.prayercounter.domain.Place
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.PrayerTimesProvider
import io.github.mohamedxyz.prayercounter.reminders.ReminderKind
import io.github.mohamedxyz.prayercounter.reminders.ReminderPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class PrayerTimesTest {
    private val najaf = Place(32.0, 44.33, "Najaf")
    private val baghdad = ZoneId.of("Asia/Baghdad")
    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(baghdad).toInstant()
    private fun provider(method: Method = Method.JAFARI, hanafi: Boolean = false) =
        PrayerTimesProvider(najaf, method, hanafi, baghdad)

    /** reference_times.txt comes from Aladhan, a separate implementation. */
    @Test fun `times match an independent calculator within two minutes`() {
        val lines = javaClass.getResource("/reference_times.txt")!!.readText().trim().lines()
        assertTrue(lines.size >= 12)
        for (line in lines) {
            val f = line.split('|')
            val method = Method.valueOf(f[0])
            val zone = ZoneId.of(f[3])
            val day = PrayerTimesProvider(Place(f[1].toDouble(), f[2].toDouble(), ""), method, false, zone)
                .day(LocalDate.parse(f[4]))
            fun check(name: String, expected: String, actual: Instant) {
                val diff = Duration.between(LocalTime.parse(expected), actual.atZone(zone).toLocalTime()).toMinutes()
                val wrapped = minOf(Math.abs(diff), 1440 - Math.abs(diff))
                assertTrue("$line $name was ${actual.atZone(zone).toLocalTime()}", wrapped <= 2)
            }
            check("Fajr", f[5], day[Prayer.FAJR].start)
            check("Sunrise", f[6], day[Prayer.FAJR].end)
            check("Dhuhr", f[7], day[Prayer.DHUHR].start)
            check("Asr", f[8], day[Prayer.ASR].start)
            check("Sunset", f[9], day[Prayer.ASR].end)
            check("Maghrib", f[10], day[Prayer.MAGHRIB].start)
            check("Isha", f[11], day[Prayer.ISHA].start)
        }
    }

    @Test fun `religious midnight is halfway from sunset to the next fajr`() {
        val day = provider().day(LocalDate.of(2026, 1, 15))
        val sunset = day[Prayer.ASR].end
        val fajr = provider().day(LocalDate.of(2026, 1, 16))[Prayer.FAJR].start
        assertEquals(Duration.between(sunset, fajr).dividedBy(2), Duration.between(sunset, day[Prayer.ISHA].end))
    }

    @Test fun `every window is in order all year, even far north`() {
        for (place in listOf(najaf, Place(51.5, -0.12, ""), Place(69.65, 18.96, ""), Place(-54.8, -68.3, ""))) {
            for (method in Method.entries) {
                val p = PrayerTimesProvider(place, method, false, ZoneId.of("UTC"))
                for (offset in 0L..364 step 7) {
                    val date = LocalDate.of(2026, 1, 1).plusDays(offset)
                    val day = p.day(date)
                    for (prayer in Prayer.entries) {
                        val w = day[prayer]
                        assertTrue("$place $method $date $prayer $w", w.start <= w.end && w.loggableFrom <= w.start)
                    }
                    val starts = Prayer.entries.map { day[it].start }
                    assertEquals("$place $method $date", starts.sorted(), starts)
                }
            }
        }
    }

    @Test fun `the day changes at fajr, not midnight`() {
        assertEquals(LocalDate.of(2026, 1, 15), provider().prayerDate(at("2026-01-16T01:00:00")))
        assertEquals(LocalDate.of(2026, 1, 16), provider().prayerDate(at("2026-01-16T06:30:00")))
    }

    @Test fun `hanafi asr is later and umm al-qura delays isha in ramadan`() {
        val date = LocalDate.of(2026, 1, 15)
        assertTrue(provider(Method.KARACHI, true).day(date)[Prayer.ASR].start > provider(Method.KARACHI).day(date)[Prayer.ASR].start)
        fun gap(d: LocalDate) = provider(Method.UMM_AL_QURA).day(d).let {
            Duration.between(it[Prayer.MAGHRIB].start, it[Prayer.ISHA].start).toMinutes()
        }
        assertEquals(90, gap(date))
        assertEquals(120, gap(LocalDate.of(2026, 3, 1)))
    }

    @Test fun `reminders come in order and respect settings`() {
        val s = Settings(remindAtStart = true, remindBeforeEnd = true, minutesBeforeEnd = 30)
        val t = provider()
        var now = at("2026-01-15T01:00:00")
        val seen = (1..10).map { ReminderPlanner.next(t, s, now)!!.also { r -> assertTrue(r.at > now); now = r.at } }
        assertEquals(Prayer.FAJR to ReminderKind.STARTED, seen[0].prayer to seen[0].kind)
        assertEquals(Prayer.FAJR to ReminderKind.ENDING, seen[1].prayer to seen[1].kind)
        assertNull(ReminderPlanner.next(t, Settings(), now))
        assertNull(ReminderPlanner.next(t, s.copy(reminderPrayers = emptySet()), now))
    }

    @Test fun `dhuhr and asr ending together both get a reminder`() {
        val s = Settings(remindBeforeEnd = true)
        val due = ReminderPlanner.due(provider(), s, at("2026-01-15T16:00:00"), at("2026-01-15T17:00:00"))
        assertEquals(listOf(Prayer.DHUHR, Prayer.ASR), due.map { it.prayer })
    }
}
