package io.github.mohamedxyz.prayercounter.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.mohamedxyz.prayercounter.App
import io.github.mohamedxyz.prayercounter.MainActivity
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.Status
import io.github.mohamedxyz.prayercounter.ui.Formats
import io.github.mohamedxyz.prayercounter.ui.label
import io.github.mohamedxyz.prayercounter.ui.localized
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate

class Reminders(private val context: Context, private val app: App) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    val exactAllowed: Boolean
        get() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    val notificationsAllowed: Boolean
        get() = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Only the next reminder is ever scheduled; each one schedules the one after it. */
    fun reschedule(after: Instant = app.repository.now()) {
        val intent = pending(ACTION_ALARM)
        alarms.cancel(intent)
        val times = app.repository.times() ?: return
        if (!app.settings.current.onboarded) return
        val next = ReminderPlanner.next(times, app.settings.current, after) ?: return
        prefs.edit().putLong(LAST_CHECK, after.toEpochMilli()).apply()
        schedule(next.at.toEpochMilli(), intent)
    }

    fun scheduleTest() = schedule(System.currentTimeMillis() + 60_000, pending(ACTION_TEST))

    private fun schedule(at: Long, intent: PendingIntent) {
        try {
            if (exactAllowed) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
                return
            }
        } catch (_: SecurityException) {
            // Permission was taken away between the check and the call.
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    }

    private fun pending(action: String) = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    internal suspend fun onAlarm() {
        val s = app.settings.current
        val times = app.repository.times() ?: return
        val now = app.repository.now()
        val since = Instant.ofEpochMilli(prefs.getLong(LAST_CHECK, now.toEpochMilli() - 60_000))
        for (reminder in ReminderPlanner.due(times, s, since, now)) {
            // The phone may deliver an alarm late. Still useful, unless the prayer is over.
            val over = times.day(LocalDate.ofEpochDay(reminder.day))[reminder.prayer].end <= now
            val logged = app.repository.entry(reminder.day, reminder.prayer) != null
            if (!over && !logged && !s.exemptMode) show(reminder)
        }
        app.repository.catchUp()
        reschedule(now)
    }

    private fun show(reminder: Reminder) {
        val c = context.localized()
        val window = app.repository.times()!!.day(LocalDate.ofEpochDay(reminder.day))[reminder.prayer]
        val name = c.getString(reminder.prayer.label)
        val formats = Formats(c, app.settings.current.digits)
        val title = when (reminder.kind) {
            ReminderKind.STARTED -> c.getString(R.string.reminder_started, name)
            ReminderKind.ENDING -> c.getString(R.string.reminder_ending, name, formats.time(window.end))
        }
        val done = Intent(context, ReminderReceiver::class.java).setAction(ACTION_PRAYED)
            .putExtra(EXTRA_DAY, reminder.day).putExtra(EXTRA_PRAYER, reminder.prayer.name)
        val doneIntent = PendingIntent.getBroadcast(
            context, 10 + reminder.prayer.ordinal, done,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        post(
            id(reminder.prayer),
            builder(c, title)
                .addAction(0, c.getString(R.string.reminder_prayed), doneIntent)
                .setTimeoutAfter((window.end.toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(60_000))
                .build(),
        )
    }

    internal fun showTest() {
        val c = context.localized()
        post(TEST_ID, builder(c, c.getString(R.string.reminder_test_title)).build())
    }

    private fun builder(c: Context, title: String): NotificationCompat.Builder {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, c.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_HIGH),
        )
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
    }

    private fun post(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) return
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    fun dismiss(prayer: Prayer) = NotificationManagerCompat.from(context).cancel(id(prayer))

    private fun id(prayer: Prayer) = 100 + prayer.ordinal

    companion object {
        const val ACTION_ALARM = "alarm"
        const val ACTION_TEST = "test"
        const val ACTION_PRAYED = "prayed"
        const val EXTRA_DAY = "day"
        const val EXTRA_PRAYER = "prayer"
        private const val LAST_CHECK = "last_check"
        private const val CHANNEL = "prayers"
        private const val TEST_ID = 99
    }
}

/** Handles our own alarms and the notification's "Prayed" button. Not reachable by other apps. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as App
        val result = goAsync()
        app.scope.launch {
            try {
                when (intent.action) {
                    Reminders.ACTION_ALARM -> app.reminders.onAlarm()
                    Reminders.ACTION_TEST -> app.reminders.showTest()
                    Reminders.ACTION_PRAYED -> markPrayed(app, intent)
                }
            } finally {
                result.finish()
            }
        }
    }

    private suspend fun markPrayed(app: App, intent: Intent) {
        val prayer = Prayer.valueOf(intent.getStringExtra(Reminders.EXTRA_PRAYER) ?: return)
        val day = intent.getLongExtra(Reminders.EXTRA_DAY, 0)
        app.repository.setStatus(listOf(day to prayer), Status.ON_TIME)
        app.reminders.dismiss(prayer)
    }
}

/** Alarms are lost on reboot and wrong after a clock change, so set them again. */
class SystemChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        (context.applicationContext as App).reminders.reschedule()
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
