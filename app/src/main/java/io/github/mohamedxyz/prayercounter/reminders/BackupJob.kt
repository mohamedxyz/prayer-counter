package io.github.mohamedxyz.prayercounter.reminders

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import io.github.mohamedxyz.prayercounter.App
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Checks daily whether the weekly backup is due. The app also checks whenever it opens. */
class BackupJob : JobService() {
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as App
        job = app.scope.launch {
            app.backups.backUpIfDue()
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return true
    }

    companion object {
        private const val ID = 1
        private const val DAY_MS = 86_400_000L

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(ID) != null) return
            scheduler.schedule(
                JobInfo.Builder(ID, ComponentName(context, BackupJob::class.java))
                    .setPeriodic(DAY_MS)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}
