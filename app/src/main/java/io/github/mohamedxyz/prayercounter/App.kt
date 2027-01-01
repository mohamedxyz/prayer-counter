package io.github.mohamedxyz.prayercounter

import android.app.Application
import io.github.mohamedxyz.prayercounter.data.AppDatabase
import io.github.mohamedxyz.prayercounter.data.BackupFiles
import io.github.mohamedxyz.prayercounter.data.Cities
import io.github.mohamedxyz.prayercounter.data.Repository
import io.github.mohamedxyz.prayercounter.data.SettingsStore
import io.github.mohamedxyz.prayercounter.reminders.BackupJob
import io.github.mohamedxyz.prayercounter.reminders.Reminders
import io.github.mohamedxyz.prayercounter.sensor.CounterEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings by lazy { SettingsStore(this) }
    private val database by lazy { AppDatabase.open(this) }
    /** Replaced in tests, so they don't depend on the time of day. */
    internal var clock: () -> Long = System::currentTimeMillis
    val repository by lazy { Repository(database, settings, { clock() }) }
    val backups by lazy { BackupFiles(this, repository, settings) }
    val reminders by lazy { Reminders(this, this) }
    val counter by lazy { CounterEngine(this) }
    val cities by lazy { Cities(this) }

    override fun onCreate() {
        super.onCreate()
        BackupJob.schedule(this)
    }
}
