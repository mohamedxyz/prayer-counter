package io.github.mohamedxyz.prayercounter.domain

import com.batoulapps.adhan2.CalculationMethod
import com.batoulapps.adhan2.CalculationParameters
import com.batoulapps.adhan2.Coordinates
import com.batoulapps.adhan2.HighLatitudeRule
import com.batoulapps.adhan2.Madhab
import com.batoulapps.adhan2.PrayerAdjustments
import com.batoulapps.adhan2.PrayerTimes
import com.batoulapps.adhan2.data.DateComponents
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import kotlin.math.abs
import kotlin.math.sign

enum class Method(internal val preset: CalculationMethod?) {
    JAFARI(null),
    TEHRAN(null),
    MUSLIM_WORLD_LEAGUE(CalculationMethod.MUSLIM_WORLD_LEAGUE),
    EGYPTIAN(CalculationMethod.EGYPTIAN),
    KARACHI(CalculationMethod.KARACHI),
    UMM_AL_QURA(CalculationMethod.UMM_AL_QURA),
    DUBAI(CalculationMethod.DUBAI),
    QATAR(CalculationMethod.QATAR),
    KUWAIT(CalculationMethod.KUWAIT),
    MOONSIGHTING(CalculationMethod.MOON_SIGHTING_COMMITTEE),
    SINGAPORE(CalculationMethod.SINGAPORE),
    NORTH_AMERICA(CalculationMethod.NORTH_AMERICA),
    TURKEY(CalculationMethod.TURKEY);

    val isShia: Boolean get() = preset == null
}

data class Place(val latitude: Double, val longitude: Double, val name: String)

/** When a prayer may be logged, when it properly starts, and when it is over. */
data class Window(val loggableFrom: Instant, val start: Instant, val end: Instant)

data class DayTimes(val windows: Map<Prayer, Window>) {
    operator fun get(prayer: Prayer): Window = windows.getValue(prayer)
}

class PrayerTimesProvider(
    private val place: Place,
    private val method: Method,
    private val hanafiAsr: Boolean,
    private val zone: ZoneId,
) {
    private class Raw(
        val fajr: Instant, val sunrise: Instant, val dhuhr: Instant, val asr: Instant,
        val sunset: Instant, val maghrib: Instant, val isha: Instant,
    )

    private val rawCache = HashMap<LocalDate, Raw>()
    private val dayCache = HashMap<LocalDate, DayTimes>()

    fun day(date: LocalDate): DayTimes = dayCache.getOrPut(date) {
        val t = raw(date)
        val nextFajr = raw(date.plusDays(1)).fajr
        DayTimes(
            if (method.isShia) {
                // Religious midnight is halfway between sunset and the next Fajr.
                val midnight = t.sunset.plusMillis((nextFajr.toEpochMilli() - t.sunset.toEpochMilli()) / 2)
                mapOf(
                    Prayer.FAJR to Window(t.fajr, t.fajr, t.sunrise),
                    Prayer.DHUHR to Window(t.dhuhr, t.dhuhr, t.sunset),
                    Prayer.ASR to Window(t.dhuhr, t.asr, t.sunset),
                    Prayer.MAGHRIB to Window(t.maghrib, t.maghrib, midnight),
                    Prayer.ISHA to Window(t.maghrib, t.isha, midnight),
                )
            } else {
                // A fixed gap after Maghrib can overshoot a very short northern night.
                val isha = if (t.isha < nextFajr) t.isha else
                    t.sunset.plusMillis((nextFajr.toEpochMilli() - t.sunset.toEpochMilli()) / 2)
                // Asr and Isha are loggable early because travellers may combine prayers.
                mapOf(
                    Prayer.FAJR to Window(t.fajr, t.fajr, t.sunrise),
                    Prayer.DHUHR to Window(t.dhuhr, t.dhuhr, t.asr),
                    Prayer.ASR to Window(t.dhuhr, t.asr, t.sunset),
                    Prayer.MAGHRIB to Window(t.maghrib, t.maghrib, isha),
                    Prayer.ISHA to Window(t.maghrib, isha, nextFajr),
                )
            },
        )
    }

    /** The prayer day [now] belongs to. It only rolls over at Fajr. */
    fun prayerDate(now: Instant): LocalDate {
        // Near the edges of a time zone, or with a city far from the phone's zone,
        // Fajr can fall on the neighbouring calendar date.
        val date = now.atZone(zone).toLocalDate()
        return listOf(date.plusDays(1), date, date.minusDays(1)).firstOrNull { now >= raw(it).fajr }
            ?: date.minusDays(2)
    }

    private fun raw(date: LocalDate): Raw = rawCache.getOrPut(date) {
        val parts = DateComponents(date.year, date.monthValue, date.dayOfMonth)
        if (method.isShia) {
            val jafari = method == Method.JAFARI
            val t = compute(parts, angles(if (jafari) 16.0 else 17.7, 14.0))
            // The library treats Maghrib as sunset. Asking it for an "Isha" at the Maghrib
            // angle gives the moment the redness leaves the eastern sky.
            val maghrib = compute(parts, angles(16.0, if (jafari) 4.0 else 4.5)).isha
            Raw(
                t.fajr.java(), t.sunrise.java(), t.dhuhr.java(), t.asr.java(),
                t.maghrib.java(), maghrib.java(), maxOf(t.isha.java(), maghrib.java()),
            )
        } else {
            var params = method.preset!!.parameters
                .copy(madhab = if (hanafiAsr) Madhab.HANAFI else Madhab.SHAFI)
            if (method == Method.UMM_AL_QURA && HijrahDate.from(date).get(ChronoField.MONTH_OF_YEAR) == 9) {
                params = params.copy(prayerAdjustments = PrayerAdjustments(isha = 30))
            }
            val t = compute(parts, params)
            Raw(
                t.fajr.java(), t.sunrise.java(), t.dhuhr.java(), t.asr.java(),
                t.maghrib.java(), t.maghrib.java(), t.isha.java(),
            )
        }
    }

    private fun angles(fajr: Double, isha: Double): CalculationParameters =
        CalculationMethod.OTHER.parameters.copy(fajrAngle = fajr, ishaAngle = isha)

    /**
     * Near the poles the sun may not rise or set, or barely clears the horizon and gives an
     * Asr after sunset. Use the nearest latitude where the day makes sense.
     */
    private fun compute(date: DateComponents, params: CalculationParameters): PrayerTimes {
        // In northern summers twilight never ends. This rule scales with the method's own angles.
        val adjusted = params.copy(highLatitudeRule = HighLatitudeRule.TWILIGHT_ANGLE)
        var latitude = place.latitude
        while (true) {
            val times = try {
                PrayerTimes(Coordinates(latitude, place.longitude), date, adjusted)
            } catch (e: IllegalStateException) {
                if (abs(latitude) < 45) throw e
                null
            }
            if (times != null && (abs(latitude) < 45 || times.inOrder())) return times
            latitude -= sign(latitude)
        }
    }

    private fun PrayerTimes.inOrder() =
        fajr < sunrise && sunrise < dhuhr && dhuhr < asr && asr < maghrib && maghrib < isha

    private fun kotlin.time.Instant.java(): Instant = Instant.ofEpochMilli(toEpochMilliseconds())
}
