package io.github.mohamedxyz.prayercounter.data

import android.content.Context
import androidx.core.content.edit
import io.github.mohamedxyz.prayercounter.domain.Method
import io.github.mohamedxyz.prayercounter.domain.Place
import io.github.mohamedxyz.prayercounter.domain.Prayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Language(val tag: String?) { SYSTEM(null), ARABIC("ar"), ENGLISH("en") }
enum class DigitStyle { AUTO, WESTERN, ARABIC }
enum class SensorMode { PROXIMITY, LIGHT, TAP }

data class Settings(
    val onboarded: Boolean = false,
    val language: Language = Language.SYSTEM,
    val digits: DigitStyle = DigitStyle.AUTO,
    val place: Place? = null,
    val method: Method? = null,
    val hanafiAsr: Boolean = false,
    /** Null until the sensor test has run. */
    val sensorMode: SensorMode? = null,
    val vibrateFinal: Boolean = true,
    val travelling: Boolean = false,
    /** While on, prayers that pass unlogged are marked exempt instead of missed. */
    val exemptMode: Boolean = false,
    val dailyGoal: Int = 5,
    val remindAtStart: Boolean = false,
    val remindBeforeEnd: Boolean = false,
    val reminderPrayers: Set<Prayer> = Prayer.entries.toSet(),
    val minutesBeforeEnd: Int = 30,

    /** When tracking began, in epoch milliseconds. Earlier prayers never count as missed. */
    val trackingStart: Long = 0,
    /** Every ended prayer before this day has been dealt with. */
    val caughtUpDay: Long = 0,
    /** Set when a long gap needs the user's answer before anything is added. */
    val gapFrom: Long? = null,
    /** Automatic misses logged up to this moment have been seen. */
    val reviewedAt: Long = 0,

    val backupFolder: String? = null,
    val lastBackupAt: Long = 0,
    val backupFailed: Boolean = false,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val flow = state.asStateFlow()
    val current: Settings get() = state.value

    @Synchronized
    fun update(change: (Settings) -> Settings) {
        val next = change(state.value)
        write(next)
        state.value = next
    }

    private fun read() = with(prefs) {
        val d = Settings()
        Settings(
            onboarded = getBoolean("onboarded", false),
            language = enum("language", d.language),
            digits = enum("digits", d.digits),
            place = getString("place_name", null)?.let {
                Place(getString("lat", "0")!!.toDouble(), getString("lon", "0")!!.toDouble(), it)
            },
            method = enumOrNull<Method>("method"),
            hanafiAsr = getBoolean("hanafi_asr", d.hanafiAsr),
            sensorMode = enumOrNull<SensorMode>("sensor_mode"),
            vibrateFinal = getBoolean("vibrate_final", d.vibrateFinal),
            travelling = getBoolean("travelling", d.travelling),
            exemptMode = getBoolean("exempt_mode", d.exemptMode),
            dailyGoal = getInt("daily_goal", d.dailyGoal),
            remindAtStart = getBoolean("remind_start", d.remindAtStart),
            remindBeforeEnd = getBoolean("remind_end", d.remindBeforeEnd),
            reminderPrayers = getStringSet("reminder_prayers", null)
                ?.mapNotNull { name -> Prayer.entries.find { it.name == name } }?.toSet()
                ?: d.reminderPrayers,
            minutesBeforeEnd = getInt("minutes_before_end", d.minutesBeforeEnd),
            trackingStart = getLong("tracking_start", 0),
            caughtUpDay = getLong("caught_up_day", 0),
            gapFrom = if (contains("gap_from")) getLong("gap_from", 0) else null,
            reviewedAt = getLong("reviewed_at", 0),
            backupFolder = getString("backup_folder", null),
            lastBackupAt = getLong("last_backup_at", 0),
            backupFailed = getBoolean("backup_failed", false),
        )
    }

    private fun write(s: Settings) = prefs.edit {
        putBoolean("onboarded", s.onboarded)
        putString("language", s.language.name)
        putString("digits", s.digits.name)
        putString("place_name", s.place?.name)
        putString("lat", s.place?.latitude?.toString())
        putString("lon", s.place?.longitude?.toString())
        putString("method", s.method?.name)
        putBoolean("hanafi_asr", s.hanafiAsr)
        putString("sensor_mode", s.sensorMode?.name)
        putBoolean("vibrate_final", s.vibrateFinal)
        putBoolean("travelling", s.travelling)
        putBoolean("exempt_mode", s.exemptMode)
        putInt("daily_goal", s.dailyGoal)
        putBoolean("remind_start", s.remindAtStart)
        putBoolean("remind_end", s.remindBeforeEnd)
        putStringSet("reminder_prayers", s.reminderPrayers.map { it.name }.toSet())
        putInt("minutes_before_end", s.minutesBeforeEnd)
        putLong("tracking_start", s.trackingStart)
        putLong("caught_up_day", s.caughtUpDay)
        if (s.gapFrom != null) putLong("gap_from", s.gapFrom) else remove("gap_from")
        putLong("reviewed_at", s.reviewedAt)
        putString("backup_folder", s.backupFolder)
        putLong("last_backup_at", s.lastBackupAt)
        putBoolean("backup_failed", s.backupFailed)
    }

    private inline fun <reified T : Enum<T>> enumOrNull(key: String): T? =
        prefs.getString(key, null)?.let { name -> enumValues<T>().find { it.name == name } }

    private inline fun <reified T : Enum<T>> enum(key: String, default: T): T = enumOrNull<T>(key) ?: default

    companion object {
        const val FILE = "settings"
    }
}
