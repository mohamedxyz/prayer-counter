package io.github.mohamedxyz.prayercounter.ui

import android.content.Context
import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.data.DigitStyle
import io.github.mohamedxyz.prayercounter.data.Language
import io.github.mohamedxyz.prayercounter.data.SettingsStore
import io.github.mohamedxyz.prayercounter.domain.Method
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.Status
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** This context in the app's language, which may differ from the phone's. */
fun Context.localized(): Context {
    val stored = getSharedPreferences(SettingsStore.FILE, Context.MODE_PRIVATE).getString("language", null)
    val system = resources.configuration.locales[0]
    val tag = Language.entries.find { it.name == stored }?.tag
        ?: if (system.language == "ar") "ar" else "en"
    val locale = if (system.language == tag) system else Locale.forLanguageTag(tag)
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    return createConfigurationContext(config)
}

/** Numbers, times and dates in the user's language and digits. */
class Formats(private val context: Context, style: DigitStyle) {
    private val locale: Locale = context.resources.configuration.locales[0]
    val isArabic: Boolean = locale.language == "ar"
    private val arabicDigits = when (style) {
        DigitStyle.AUTO -> isArabic
        DigitStyle.WESTERN -> false
        DigitStyle.ARABIC -> true
    }

    fun number(value: Number): String = digits(value.toString())

    /** Converts every digit in [text], whichever kind it uses now. */
    fun digits(text: String): String = buildString {
        for (c in text) {
            val d = if (c.isDigit()) Character.digit(c, 10) else -1
            append(if (d < 0) c else if (arabicDigits) '٠' + d else '0' + d)
        }
    }

    fun time(at: Instant): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm a"
        return digits(DateTimeFormatter.ofPattern(pattern, locale).format(at.atZone(ZoneId.systemDefault())))
    }

    /** Without AM/PM, for tight spaces where the prayer's name already makes it clear. */
    fun shortTime(at: Instant): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"
        return digits(DateTimeFormatter.ofPattern(pattern, locale).format(at.atZone(ZoneId.systemDefault())))
    }

    fun date(date: LocalDate): String =
        digits(DateTimeFormatter.ofPattern(if (isArabic) "EEEE، d MMMM" else "EEEE, MMMM d", locale).format(date))

    fun fullDate(date: LocalDate): String =
        digits(DateTimeFormatter.ofPattern("d MMMM yyyy", locale).format(date))

    fun month(month: YearMonth): String =
        digits(DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(month))

    fun weekday(date: LocalDate): String =
        DateTimeFormatter.ofPattern("EEEEE", locale).format(date)

    fun duration(d: Duration): String {
        // Round up, so "0 minutes" never shows while there is still time.
        val minutes = (d.seconds + 59) / 60
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0L -> context.getString(R.string.duration_m, number(m))
            m == 0L -> context.getString(R.string.duration_h, number(h))
            else -> context.getString(R.string.duration_hm, number(h), number(m))
        }
    }
}

val LocalFormats = staticCompositionLocalOf<Formats> { error("No formats") }

@get:StringRes
val Prayer.label: Int
    get() = when (this) {
        Prayer.FAJR -> R.string.fajr
        Prayer.DHUHR -> R.string.dhuhr
        Prayer.ASR -> R.string.asr
        Prayer.MAGHRIB -> R.string.maghrib
        Prayer.ISHA -> R.string.isha
    }

@get:StringRes
val Status?.label: Int
    get() = when (this) {
        Status.ON_TIME -> R.string.status_on_time
        Status.LATE -> R.string.status_late
        Status.MISSED -> R.string.status_missed
        Status.EXEMPT -> R.string.status_exempt
        null -> R.string.status_none
    }

@get:StringRes
val Method.label: Int
    get() = when (this) {
        Method.JAFARI -> R.string.method_jafari
        Method.TEHRAN -> R.string.method_tehran
        Method.MUSLIM_WORLD_LEAGUE -> R.string.method_mwl
        Method.EGYPTIAN -> R.string.method_egyptian
        Method.KARACHI -> R.string.method_karachi
        Method.UMM_AL_QURA -> R.string.method_umm_al_qura
        Method.DUBAI -> R.string.method_dubai
        Method.QATAR -> R.string.method_qatar
        Method.KUWAIT -> R.string.method_kuwait
        Method.MOONSIGHTING -> R.string.method_moonsighting
        Method.SINGAPORE -> R.string.method_singapore
        Method.NORTH_AMERICA -> R.string.method_north_america
        Method.TURKEY -> R.string.method_turkey
    }
