package io.github.mohamedxyz.prayercounter.data

import io.github.mohamedxyz.prayercounter.domain.LogEntry
import io.github.mohamedxyz.prayercounter.domain.Method
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.Qada
import io.github.mohamedxyz.prayercounter.domain.QadaEntry
import io.github.mohamedxyz.prayercounter.domain.Reason
import io.github.mohamedxyz.prayercounter.domain.Status
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Everything a backup restores. Location and the backup folder are left out on purpose. */
data class Backup(
    val createdAt: Long,
    val log: List<LogEntry>,
    val qada: List<QadaEntry>,
    val settings: Settings,
) {
    val days: Int get() = log.distinctBy { it.day }.size
    val owed: Int get() = Qada.owed(qada).values.sum()
}

class BackupException(val reason: Kind) : Exception(reason.name) {
    enum class Kind { NOT_A_BACKUP, DAMAGED, NEWER_VERSION }
}

object BackupCodec {
    const val VERSION = 1
    private const val APP = "prayer-counter"

    fun encode(backup: Backup): String = JSONObject().apply {
        put("app", APP)
        put("version", VERSION)
        put("createdAt", backup.createdAt)
        // Counts let a cut-off or hand-edited file be recognised.
        put("logCount", backup.log.size)
        put("qadaCount", backup.qada.size)
        put("log", JSONArray().apply {
            backup.log.forEach {
                put(JSONObject().apply {
                    put("day", it.day)
                    put("prayer", it.prayer.name)
                    put("status", it.status.name)
                    put("automatic", it.automatic)
                    put("shortened", it.shortened)
                    put("loggedAt", it.loggedAt)
                })
            }
        })
        put("qada", JSONArray().apply {
            backup.qada.forEach {
                put(JSONObject().apply {
                    put("prayer", it.prayer.name)
                    put("change", it.change)
                    put("reason", it.reason.name)
                    it.sourceDay?.let { day -> put("sourceDay", day) }
                    put("shortened", it.shortened)
                    put("createdAt", it.createdAt)
                })
            }
        })
        put("settings", JSONObject().apply {
            val s = backup.settings
            put("language", s.language.name)
            put("digits", s.digits.name)
            s.method?.let { put("method", it.name) }
            put("hanafiAsr", s.hanafiAsr)
            put("vibrateFinal", s.vibrateFinal)
            put("travelling", s.travelling)
            put("exemptMode", s.exemptMode)
            put("dailyGoal", s.dailyGoal)
            put("remindAtStart", s.remindAtStart)
            put("remindBeforeEnd", s.remindBeforeEnd)
            put("reminderPrayers", JSONArray(s.reminderPrayers.map { it.name }))
            put("minutesBeforeEnd", s.minutesBeforeEnd)
            put("trackingStart", s.trackingStart)
            put("caughtUpDay", s.caughtUpDay)
            s.gapFrom?.let { put("gapFrom", it) }
            put("reviewedAt", s.reviewedAt)
        })
    }.toString(1)

    /** Checks the whole file before returning, so a bad one can never be half-applied. */
    fun decode(text: String): Backup {
        val root = try {
            JSONObject(text)
        } catch (_: JSONException) {
            fail(BackupException.Kind.NOT_A_BACKUP)
        }
        if (root.optString("app") != APP) fail(BackupException.Kind.NOT_A_BACKUP)
        if (root.optInt("version", 0) > VERSION) fail(BackupException.Kind.NEWER_VERSION)
        return try {
            val log = root.getJSONArray("log").objects().map {
                LogEntry(
                    day = it.getLong("day"),
                    prayer = Prayer.valueOf(it.getString("prayer")),
                    status = Status.valueOf(it.getString("status")),
                    automatic = it.getBoolean("automatic"),
                    shortened = it.getBoolean("shortened"),
                    loggedAt = it.getLong("loggedAt"),
                )
            }
            val qada = root.getJSONArray("qada").objects().map {
                QadaEntry(
                    prayer = Prayer.valueOf(it.getString("prayer")),
                    change = it.getInt("change"),
                    reason = Reason.valueOf(it.getString("reason")),
                    sourceDay = if (it.has("sourceDay")) it.getLong("sourceDay") else null,
                    shortened = it.getBoolean("shortened"),
                    createdAt = it.getLong("createdAt"),
                )
            }
            val countsMatch = log.size == root.getInt("logCount") && qada.size == root.getInt("qadaCount")
            val unique = log.distinctBy { it.day to it.prayer }.size == log.size
            if (!countsMatch || !unique) fail(BackupException.Kind.DAMAGED)

            val s = root.getJSONObject("settings")
            val settings = Settings(
                language = Language.valueOf(s.getString("language")),
                digits = DigitStyle.valueOf(s.getString("digits")),
                method = if (s.has("method")) Method.valueOf(s.getString("method")) else null,
                hanafiAsr = s.getBoolean("hanafiAsr"),
                vibrateFinal = s.getBoolean("vibrateFinal"),
                travelling = s.getBoolean("travelling"),
                exemptMode = s.getBoolean("exemptMode"),
                dailyGoal = s.getInt("dailyGoal").coerceIn(1, 50),
                remindAtStart = s.getBoolean("remindAtStart"),
                remindBeforeEnd = s.getBoolean("remindBeforeEnd"),
                reminderPrayers = s.getJSONArray("reminderPrayers")
                    .let { a -> (0 until a.length()).map { Prayer.valueOf(a.getString(it)) } }.toSet(),
                minutesBeforeEnd = s.getInt("minutesBeforeEnd").coerceIn(5, 120),
                trackingStart = s.getLong("trackingStart"),
                caughtUpDay = s.getLong("caughtUpDay"),
                gapFrom = if (s.has("gapFrom")) s.getLong("gapFrom") else null,
                reviewedAt = s.getLong("reviewedAt"),
            )
            Backup(root.getLong("createdAt"), log, qada, settings)
        } catch (_: JSONException) {
            fail(BackupException.Kind.DAMAGED)
        } catch (_: IllegalArgumentException) {
            fail(BackupException.Kind.DAMAGED)
        }
    }

    private fun fail(kind: BackupException.Kind): Nothing = throw BackupException(kind)

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
}
