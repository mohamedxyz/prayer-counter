package io.github.mohamedxyz.prayercounter

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import io.github.mohamedxyz.prayercounter.data.Language
import io.github.mohamedxyz.prayercounter.data.SensorMode
import io.github.mohamedxyz.prayercounter.domain.Method
import io.github.mohamedxyz.prayercounter.domain.Place
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.Status
import io.github.mohamedxyz.prayercounter.reminders.ReminderReceiver
import io.github.mohamedxyz.prayercounter.reminders.Reminders
import io.github.mohamedxyz.prayercounter.reminders.SystemChangeReceiver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

/** The parts that talk to the phone: sensors, alarms and notifications. */
@RunWith(RobolectricTestRunner::class)
class DeviceTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val day = LocalDate.of(2026, 1, 15).toEpochDay()
    private var now = 0L

    private fun at(text: String) {
        now = LocalDateTime.parse(text).atZone(ZoneId.of("Asia/Baghdad")).toInstant().toEpochMilli()
    }

    @Before fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baghdad"))
        at("2026-01-15T14:00:00")
        app.clock = { now }
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        app.settings.update {
            it.copy(
                onboarded = true, language = Language.ENGLISH, method = Method.JAFARI,
                place = Place(32.0, 44.33, "Najaf"), trackingStart = now, caughtUpDay = day,
                remindBeforeEnd = true,
            )
        }
    }

    // Sensors

    private val sensors = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private fun addSensor(type: Int, max: Float): Sensor = ShadowSensor.newInstance(type).also {
        shadowOf(it).setMaximumRange(max)
        shadowOf(sensors).addSensor(it)
    }

    private fun send(sensor: Sensor, value: Float) = shadowOf(sensors).sendSensorEventToListeners(
        SensorEventBuilder.newBuilder().setSensor(sensor).setValues(floatArrayOf(value)).build(),
    )

    private fun elapse(ms: Long) = repeat((ms / 100).toInt()) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(100))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun sajda(sensor: Sensor, down: Float, up: Float) {
        send(sensor, down); elapse(4_000)
        send(sensor, up); elapse(3_000)
    }

    @Test fun `proximity sensor counts a whole prayer`() {
        val proximity = addSensor(Sensor.TYPE_PROXIMITY, 5f)
        app.counter.start(SensorMode.PROXIMITY, 4, vibrateFinal = true)
        send(proximity, 0f) // A hand putting the phone down.
        elapse(5_000)
        send(proximity, 5f)
        elapse(5_000)
        val vibrator = shadowOf(app.getSystemService(android.os.Vibrator::class.java))
        for (rakah in 1..4) {
            assertEquals(rakah, app.counter.flow.value!!.count.rakah)
            assertEquals("buzz only once in the last", rakah == 4, vibrator.isVibrating)
            elapse(20_000)
            if (rakah == 4) break
            sajda(proximity, 0f, 5f)
            send(proximity, 0f); elapse(4_000)
            send(proximity, 5f); elapse(800)
        }
        sajda(proximity, 0f, 5f)
        sajda(proximity, 0f, 5f)
        assertTrue(app.counter.flow.value!!.count.finished)
        assertFalse(app.counter.trace.isEmpty)
        app.counter.stop()
        assertNull(app.counter.flow.value)
        assertTrue(shadowOf(sensors).listeners.isEmpty())
    }

    @Test fun `light sensor counts, and falls back to tapping in the dark`() {
        val light = addSensor(Sensor.TYPE_LIGHT, 10_000f)
        app.counter.start(SensorMode.LIGHT, 2, vibrateFinal = false)
        // Shadowed while the phone is put down, then one reading once the hand is gone.
        repeat(4) { send(light, 20f); elapse(1_000) }
        send(light, 120f)
        elapse(7_000)
        assertEquals(SensorMode.LIGHT, app.counter.flow.value!!.mode)
        repeat(4) { sajda(light, 30f, 118f) }
        assertTrue(app.counter.flow.value!!.count.finished)

        app.counter.start(SensorMode.LIGHT, 2, vibrateFinal = false)
        repeat(7) { send(light, 2f); elapse(1_000) }
        assertEquals(SensorMode.TAP, app.counter.flow.value!!.mode)
        app.counter.stop()
    }

    @Test fun `a phone without the sensor uses tapping`() {
        app.counter.start(SensorMode.PROXIMITY, 3, vibrateFinal = false)
        assertEquals(SensorMode.TAP, app.counter.flow.value!!.mode)
        app.counter.tap()
        assertEquals("not while getting ready", 0, app.counter.flow.value!!.count.sajdas)
        elapse(7_000)
        app.counter.tap(); app.counter.tap()
        assertEquals("a double touch counts once", 1, app.counter.flow.value!!.count.sajdas)
        app.counter.stop()
    }

    // Reminders

    private val alarms = shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
    private val notifications = shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)

    private fun deliver(action: String, prayer: Prayer? = null) {
        // Robolectric doesn't deliver to manifest receivers that have no intent filter.
        val receiver = ReminderReceiver()
        app.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        val intent = Intent(action).setPackage(app.packageName)
        if (prayer != null) intent.putExtra(Reminders.EXTRA_DAY, day).putExtra(Reminders.EXTRA_PRAYER, prayer.name)
        app.sendBroadcast(intent)
        repeat(50) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }
        app.unregisterReceiver(receiver)
    }

    @Test fun `a reminder fires only for prayers not logged, then sets the next one`() {
        app.reminders.reschedule()
        // Sunset is 17:21, so the reminder is at 16:51.
        val first = alarms.peekNextScheduledAlarm()!!.triggerAtMs
        assertEquals("2026-01-15T16:51", LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(first), ZoneId.systemDefault()).toString())

        runBlocking { app.repository.setStatus(listOf(day to Prayer.DHUHR), Status.ON_TIME) }
        now = first
        deliver(Reminders.ACTION_ALARM)
        assertEquals(listOf("Asr ends at 5:21 PM"), notifications.allNotifications.map { shadowOf(it).contentTitle.toString().replace('\u202f', ' ') })
        assertTrue(alarms.peekNextScheduledAlarm()!!.triggerAtMs > first)

        deliver(Reminders.ACTION_PRAYED, Prayer.ASR)
        assertEquals(Status.ON_TIME, runBlocking { app.repository.entry(day, Prayer.ASR) }?.status)
        assertTrue(notifications.allNotifications.isEmpty())
    }

    @Test fun `a very late alarm doesn't remind about a prayer that is over`() {
        app.reminders.reschedule()
        at("2026-01-15T18:00:00")
        deliver(Reminders.ACTION_ALARM)
        assertTrue(notifications.allNotifications.isEmpty())
        assertEquals(Status.MISSED, runBlocking { app.repository.entry(day, Prayer.ASR) }?.status)
    }

    @Test fun `alarms come back after a reboot and stay off when reminders are off`() {
        assertNull(alarms.peekNextScheduledAlarm())
        SystemChangeReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNotNull(alarms.peekNextScheduledAlarm())
        app.settings.update { it.copy(remindBeforeEnd = false) }
        app.reminders.reschedule()
        assertNull(alarms.peekNextScheduledAlarm())
    }

    @Test fun `the app can't use the internet`() {
        val info = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        assertFalse(android.Manifest.permission.INTERNET in info.requestedPermissions.orEmpty())
    }
}
