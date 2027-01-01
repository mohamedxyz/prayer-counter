package io.github.mohamedxyz.prayercounter.ui

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.mohamedxyz.prayercounter.App
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.data.Backup
import io.github.mohamedxyz.prayercounter.data.BackupException
import io.github.mohamedxyz.prayercounter.data.GapAnswer
import io.github.mohamedxyz.prayercounter.data.SensorMode
import io.github.mohamedxyz.prayercounter.data.Settings
import io.github.mohamedxyz.prayercounter.data.Undo
import io.github.mohamedxyz.prayercounter.domain.DayTimes
import io.github.mohamedxyz.prayercounter.domain.LogEntry
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.PrayerTimesProvider
import io.github.mohamedxyz.prayercounter.domain.Qada
import io.github.mohamedxyz.prayercounter.domain.QadaEntry
import io.github.mohamedxyz.prayercounter.domain.QadaKey
import io.github.mohamedxyz.prayercounter.domain.Status
import io.github.mohamedxyz.prayercounter.domain.Streaks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class UiState(
    val settings: Settings,
    val now: Instant,
    val today: LocalDate,
    val times: PrayerTimesProvider,
    val entries: Map<Pair<Long, Prayer>, LogEntry>,
    val qada: List<QadaEntry>,
    val streaks: Map<Prayer, Int>,
    val owed: Map<QadaKey, Int>,
    val unreviewed: List<LogEntry>,
) {
    val todayTimes: DayTimes = times.day(today)
    val owedTotal: Int = owed.values.sum()
    fun entry(day: LocalDate, prayer: Prayer): LogEntry? = entries[day.toEpochDay() to prayer]
    fun canLog(day: LocalDate, prayer: Prayer): Boolean =
        day <= today && now >= times.day(day)[prayer].loggableFrom

    /** The next prayer to begin, which after Isha is tomorrow's Fajr. */
    val next: Pair<Prayer, Instant> =
        Prayer.entries.map { it to todayTimes[it].start }.firstOrNull { it.second > now }
            ?: (Prayer.FAJR to times.day(today.plusDays(1))[Prayer.FAJR].start)
}

data class Message(
    @StringRes val text: Int,
    val args: List<Any> = emptyList(),
    val undo: Undo? = null,
)

/** What a counted prayer will be logged as. */
sealed interface CounterTarget {
    data class Daily(val prayer: Prayer) : CounterTarget
    data class MakeUp(val key: QadaKey) : CounterTarget
}

class CounterSession(val target: CounterTarget, val day: Long, val onTime: Boolean, val shortened: Boolean)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    val repository = app.repository
    val backups = app.backups
    val reminders = app.reminders
    val counter = app.counter
    val cities = app.cities
    val settings: StateFlow<Settings> = app.settings.flow

    private val messageChannel = Channel<Message>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    val pendingImport = MutableStateFlow<Pair<Backup, Backup>?>(null)
    val canUndoImport = MutableStateFlow(backups.canUndoImport)
    val gapCount = MutableStateFlow(0)
    var session: CounterSession? = null
        private set

    private val clock = flow {
        while (true) {
            repository.catchUp()
            gapCount.value = repository.gapPrayers().size
            emit(repository.now())
            delay(15_000)
        }
    }

    /** Null until loaded, and during onboarding. */
    val state: StateFlow<UiState?> = combine(
        clock, settings, repository.log, repository.qada,
    ) { now, s, log, qada ->
        val times = repository.times(s)
        if (!s.onboarded || times == null) return@combine null
        val today = times.prayerDate(now)
        UiState(
            settings = s,
            now = now,
            today = today,
            times = times,
            entries = log.associateBy { it.day to it.prayer },
            qada = qada,
            streaks = Streaks.all(today.toEpochDay(), log),
            owed = Qada.owed(qada),
            unreviewed = log.filter { it.automatic && it.status == Status.MISSED && it.loggedAt > s.reviewedAt }
                .sortedWith(compareByDescending<LogEntry> { it.day }.thenBy { it.prayer }),
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Called whenever the app comes to the front. */
    fun onResume() {
        viewModelScope.launch {
            repository.catchUp()
            reminders.reschedule()
            backups.backUpIfDue()
        }
    }

    private fun say(@StringRes text: Int, vararg args: Any, undo: Undo? = null) {
        messageChannel.trySend(Message(text, args.toList(), undo))
    }

    fun undo(action: Undo) = viewModelScope.launch { repository.undo(action) }.let { }

    // Logging

    fun log(targets: List<Pair<Long, Prayer>>, status: Status?, shortened: Boolean? = null) {
        viewModelScope.launch {
            val undo = repository.setStatus(targets, status, shortened)
            targets.forEach { reminders.dismiss(it.second) }
            say(R.string.saved, undo = undo)
        }
    }

    fun notYet() = say(R.string.not_time_yet)

    fun markReviewed() = changeSettings { it.copy(reviewedAt = repository.now().toEpochMilli()) }

    fun answerGap(answer: GapAnswer) {
        viewModelScope.launch {
            repository.answerGap(answer)
            gapCount.value = 0
            say(R.string.saved)
        }
    }

    // Counter

    fun startCounter(target: CounterTarget, shortened: Boolean) {
        val s = state.value ?: return
        val (prayer, short) = when (target) {
            is CounterTarget.Daily -> target.prayer to (shortened && target.prayer.canShorten)
            is CounterTarget.MakeUp -> target.key.prayer to target.key.shortened
        }
        session = CounterSession(
            target, s.today.toEpochDay(), repository.now() < s.todayTimes[prayer].end, short,
        )
        counter.start(s.settings.sensorMode ?: SensorMode.PROXIMITY, prayer.rakats(short), s.settings.vibrateFinal)
    }

    fun finishCounter(save: Boolean) {
        val done = session
        session = null
        counter.stop()
        if (!save || done == null) return
        when (val target = done.target) {
            is CounterTarget.Daily -> log(
                listOf(done.day to target.prayer),
                if (done.onTime) Status.ON_TIME else Status.LATE,
                done.shortened,
            )
            is CounterTarget.MakeUp -> madeUp(target.key)
        }
    }

    // Qada

    fun madeUp(key: QadaKey) {
        viewModelScope.launch {
            repository.madeUp(key)?.let { say(R.string.made_up_saved, undo = it) }
        }
    }

    fun setOwed(amounts: Map<QadaKey, Int>) {
        viewModelScope.launch { say(R.string.saved, undo = repository.setOwed(amounts)) }
    }

    // Settings

    /** Settles past prayers under the old settings first, so a change never rewrites them. */
    fun changeSettings(change: (Settings) -> Settings) {
        viewModelScope.launch {
            repository.catchUp()
            app.settings.update(change)
            reminders.reschedule()
        }
    }

    /** For language and onboarding, where the screen must update at once. */
    fun changeSettingsNow(change: (Settings) -> Settings) = app.settings.update(change)

    fun finishOnboarding(owed: Map<QadaKey, Int>) {
        viewModelScope.launch {
            val now = repository.now()
            val today = repository.times()?.prayerDate(now)?.toEpochDay() ?: return@launch
            repository.setOwed(owed)
            app.settings.update {
                it.copy(onboarded = true, trackingStart = now.toEpochMilli(), caughtUpDay = today, reviewedAt = now.toEpochMilli())
            }
            reminders.reschedule()
        }
    }

    fun scheduleTestReminder() {
        reminders.scheduleTest()
        say(R.string.test_reminder_scheduled)
    }

    // Backup

    fun export(uri: Uri) = viewModelScope.launch {
        try {
            backups.export(uri)
            say(R.string.export_done)
        } catch (_: IOException) {
            say(R.string.export_failed)
        } catch (_: SecurityException) {
            say(R.string.export_failed)
        }
    }.let { }

    fun share(onReady: (File) -> Unit) = viewModelScope.launch {
        try {
            onReady(backups.shareFile())
        } catch (_: IOException) {
            say(R.string.export_failed)
        }
    }.let { }

    fun openImport(uri: Uri) = viewModelScope.launch {
        try {
            val backup = backups.read(uri)
            pendingImport.value = repository.snapshot() to backup
        } catch (e: BackupException) {
            say(
                when (e.reason) {
                    BackupException.Kind.NOT_A_BACKUP -> R.string.import_not_backup
                    BackupException.Kind.DAMAGED -> R.string.import_damaged
                    BackupException.Kind.NEWER_VERSION -> R.string.import_newer
                },
            )
        } catch (_: IOException) {
            say(R.string.import_unreadable)
        } catch (_: SecurityException) {
            say(R.string.import_unreadable)
        }
    }.let { }

    fun confirmImport(onDone: () -> Unit) = viewModelScope.launch {
        val backup = pendingImport.value?.second ?: return@launch
        pendingImport.value = null
        replace(R.string.import_done, onDone) { backups.import(backup) }
    }.let { }

    fun undoImport(onDone: () -> Unit) = viewModelScope.launch {
        replace(R.string.import_undone, onDone) { backups.undoImport() }
    }.let { }

    private suspend fun replace(@StringRes success: Int, onDone: () -> Unit, action: suspend () -> Unit) {
        try {
            action()
            repository.catchUp()
            reminders.reschedule()
            say(success)
            onDone()
        } catch (_: IOException) {
            say(R.string.import_failed)
        } catch (_: BackupException) {
            say(R.string.import_failed)
        } catch (_: android.database.SQLException) {
            say(R.string.import_failed)
        }
        canUndoImport.value = backups.canUndoImport
    }

    fun chooseBackupFolder(uri: Uri) = viewModelScope.launch {
        backups.chooseFolder(uri)
        say(if (backups.backUpIfDue(force = true)) R.string.backup_saved else R.string.backup_failed)
    }.let { }

    fun zone(): ZoneId = ZoneId.systemDefault()

    override fun onCleared() = counter.stop()
}
