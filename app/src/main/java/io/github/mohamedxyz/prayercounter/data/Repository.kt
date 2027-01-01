package io.github.mohamedxyz.prayercounter.data

import androidx.room.withTransaction
import io.github.mohamedxyz.prayercounter.domain.CatchUp
import io.github.mohamedxyz.prayercounter.domain.LogEntry
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.PrayerTimesProvider
import io.github.mohamedxyz.prayercounter.domain.Qada
import io.github.mohamedxyz.prayercounter.domain.QadaEntry
import io.github.mohamedxyz.prayercounter.domain.QadaKey
import io.github.mohamedxyz.prayercounter.domain.Reason
import io.github.mohamedxyz.prayercounter.domain.Status
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId

/** What an action changed, so it can be reversed exactly. */
class Undo(
    internal val logBefore: List<Triple<Long, Prayer, LogRow?>> = emptyList(),
    internal val added: List<Long> = emptyList(),
    internal val removed: List<QadaRow> = emptyList(),
)

/** How to record the prayers in a long gap. */
enum class GapAnswer { PRAYED, MISSED, EXEMPT }

class Repository(
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val dao = db.dao()
    private val catchUpLock = Mutex()

    val log: Flow<List<LogEntry>> = dao.observeLog().map { rows -> rows.map { it.toEntry() } }
    val qada: Flow<List<QadaEntry>> = dao.observeQada().map { rows -> rows.map { it.toEntry() } }

    fun now(): Instant = Instant.ofEpochMilli(clock())

    fun times(s: Settings = settings.current): PrayerTimesProvider? {
        val place = s.place ?: return null
        val method = s.method ?: return null
        return PrayerTimesProvider(place, method, s.hanafiAsr, zone())
    }

    suspend fun entry(day: Long, prayer: Prayer): LogEntry? = dao.log(day, prayer)?.toEntry()

    /** Logs one or more prayers together. A null [status] means "not prayed yet". */
    suspend fun setStatus(
        targets: List<Pair<Long, Prayer>>,
        status: Status?,
        shortened: Boolean? = null,
    ): Undo = db.withTransaction {
        val before = mutableListOf<Triple<Long, Prayer, LogRow?>>()
        val added = mutableListOf<Long>()
        val removed = mutableListOf<QadaRow>()
        for ((day, prayer) in targets) {
            val old = dao.log(day, prayer)
            val short = prayer.canShorten &&
                (shortened ?: old?.shortened ?: settings.current.travelling)
            before += Triple(day, prayer, old)
            write(day, prayer, status, short, automatic = false, added, removed)
        }
        Undo(before, added, removed)
    }

    private suspend fun write(
        day: Long, prayer: Prayer, status: Status?, shortened: Boolean, automatic: Boolean,
        added: MutableList<Long>, removed: MutableList<QadaRow>,
    ) {
        val stale = dao.missedEntries(day, prayer)
        dao.deleteQada(stale.map { it.id })
        removed += stale
        if (status == null) {
            dao.deleteLog(day, prayer)
        } else {
            dao.putLog(LogRow(day, prayer, status, automatic, shortened, clock()))
        }
        if (status == Status.MISSED) {
            added += addQada(prayer, +1, Reason.MISSED, shortened, day)
        }
        // The prayer may already have been taken off as "made up". Without this, fixing its
        // log entry as well would count it twice and hide a debt that is really there.
        for (short in stale.map { it.shortened }.distinct()) {
            val owed = dao.owed(prayer, short)
            if (owed < 0) added += addQada(prayer, -owed, Reason.CORRECTION, short)
        }
    }

    private suspend fun addQada(
        prayer: Prayer, change: Int, reason: Reason, shortened: Boolean, day: Long? = null,
    ): Long = dao.addQada(QadaRow(0, prayer, change, reason, day, shortened, clock()))

    /** Takes one off what is owed. Returns null if none is owed. */
    suspend fun madeUp(key: QadaKey): Undo? = db.withTransaction {
        if (dao.owed(key.prayer, key.shortened) <= 0) return@withTransaction null
        Undo(added = listOf(addQada(key.prayer, -1, Reason.MADE_UP, key.shortened)))
    }

    /** Sets the amounts owed directly, recording only the difference. */
    suspend fun setOwed(amounts: Map<QadaKey, Int>): Undo = db.withTransaction {
        val first = dao.allQada().none { it.reason == Reason.STARTING }
        Undo(added = amounts.mapNotNull { (key, wanted) ->
            val change = wanted.coerceAtLeast(0) - dao.owed(key.prayer, key.shortened)
            if (change == 0) return@mapNotNull null
            addQada(key.prayer, change, if (first) Reason.STARTING else Reason.CORRECTION, key.shortened)
        })
    }

    suspend fun undo(action: Undo) = db.withTransaction {
        dao.deleteQada(action.added)
        action.removed.forEach { dao.addQada(it) }
        action.logBefore.forEach { (day, prayer, row) ->
            if (row != null) dao.putLog(row) else dao.deleteLog(day, prayer)
        }
    }

    /**
     * Records every prayer whose time has passed without being logged. Safe to run at any time
     * and any number of times. A long absence is left for the user to answer instead.
     */
    suspend fun catchUp() = catchUpLock.withLock {
        val s = settings.current
        val times = times(s) ?: return@withLock
        if (!s.onboarded) return@withLock
        val now = now()
        val today = times.prayerDate(now).toEpochDay()

        // If the phone's clock was briefly wrong, drop misses it invented in the future.
        db.withTransaction {
            dao.logSince(today + 1).filter { it.automatic }.forEach {
                write(it.day, it.prayer, null, false, automatic = true, mutableListOf(), mutableListOf())
            }
        }

        val from = s.gapFrom ?: s.caughtUpDay
        if (s.gapFrom != null || today - from > CatchUp.MAX_AUTOMATIC_DAYS) {
            if (unlogged(times, from, now).isNotEmpty()) {
                settings.update { it.copy(gapFrom = from) }
                return@withLock
            }
        }
        fill(times, from, now, if (s.exemptMode) Status.EXEMPT else Status.MISSED, automatic = true)
        // Yesterday stays open: its Isha can end after the new day has begun.
        settings.update { it.copy(gapFrom = null, caughtUpDay = today - 1) }
    }

    /** The unanswered prayers in a long gap. */
    suspend fun gapPrayers(): List<Pair<Long, Prayer>> {
        val s = settings.current
        val times = times(s) ?: return emptyList()
        return unlogged(times, s.gapFrom ?: return emptyList(), now())
    }

    suspend fun answerGap(answer: GapAnswer) = catchUpLock.withLock {
        val s = settings.current
        val times = times(s) ?: return@withLock
        val from = s.gapFrom ?: return@withLock
        val now = now()
        val status = when (answer) {
            GapAnswer.PRAYED -> Status.ON_TIME
            GapAnswer.MISSED -> Status.MISSED
            GapAnswer.EXEMPT -> Status.EXEMPT
        }
        fill(times, from, now, status, automatic = false)
        settings.update { it.copy(gapFrom = null, caughtUpDay = times.prayerDate(now).toEpochDay() - 1) }
    }

    private suspend fun unlogged(times: PrayerTimesProvider, from: Long, now: Instant): List<Pair<Long, Prayer>> {
        val logged = dao.logSince(from).map { it.day to it.prayer }.toSet()
        return CatchUp.ended(times, from, Instant.ofEpochMilli(settings.current.trackingStart), now)
            .filterNot { it in logged }
    }

    private suspend fun fill(
        times: PrayerTimesProvider, from: Long, now: Instant, status: Status, automatic: Boolean,
    ) = db.withTransaction {
        val travelling = settings.current.travelling
        for ((day, prayer) in unlogged(times, from, now)) {
            write(day, prayer, status, travelling && prayer.canShorten, automatic, mutableListOf(), mutableListOf())
        }
    }

    suspend fun snapshot(): Backup = db.withTransaction {
        Backup(
            createdAt = clock(),
            log = dao.allLog().map { it.toEntry() },
            qada = dao.allQada().map { it.toEntry() },
            settings = settings.current,
        )
    }

    /** Replaces everything in one transaction; if it fails, the old data is still there. */
    suspend fun replaceAll(backup: Backup) = catchUpLock.withLock {
        db.withTransaction {
            dao.clearLog()
            dao.clearQada()
            backup.log.forEach { dao.putLog(it.toRow()) }
            backup.qada.forEach { dao.addQada(it.copy(id = 0).toRow()) }
        }
        val from = backup.settings
        // Days since the backup was made are unknown, not missed, so always ask about them.
        val stale = clock() - backup.createdAt > 12 * 3_600_000L
        settings.update {
            from.copy(
                onboarded = true,
                place = it.place,
                method = from.method ?: it.method,
                sensorMode = it.sensorMode,
                trackingStart = if (from.trackingStart > 0) from.trackingStart else clock(),
                gapFrom = from.gapFrom ?: if (stale) from.caughtUpDay else null,
                backupFolder = it.backupFolder,
                lastBackupAt = it.lastBackupAt,
                backupFailed = it.backupFailed,
            )
        }
    }

    suspend fun owed(): Map<QadaKey, Int> = Qada.owed(dao.allQada().map { it.toEntry() })
}
