package io.github.mohamedxyz.prayercounter

import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.mohamedxyz.prayercounter.data.SensorMode
import io.github.mohamedxyz.prayercounter.domain.Method
import io.github.mohamedxyz.prayercounter.domain.Place
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.QadaKey
import io.github.mohamedxyz.prayercounter.reminders.ReminderReceiver
import io.github.mohamedxyz.prayercounter.reminders.Reminders
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on a real Android system. scripts/emulator-check.sh moves the proximity sensor meanwhile. */
@RunWith(AndroidJUnit4::class)
class OnDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as App

    private fun waitUntil(what: String, seconds: Int, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + seconds * 1000
        while (!condition()) {
            assertTrue("Timed out: $what", SystemClock.elapsedRealtime() < end)
            SystemClock.sleep(200)
        }
    }

    @Before fun setUp() {
        if (Build.VERSION.SDK_INT >= 33) {
            val command = "pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS"
            ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand(command),
            ).use { it.readBytes() }
        }
        val now = System.currentTimeMillis()
        app.settings.update {
            it.copy(
                onboarded = true, method = Method.JAFARI, place = Place(32.0, 44.33, "Najaf"),
                trackingStart = now, caughtUpDay = now / 86_400_000, gapFrom = null,
            )
        }
    }

    @Test fun opensAndKeepsData() {
        runBlocking { app.repository.setOwed(mapOf(QadaKey(Prayer.FAJR) to 7)) }
        ActivityScenario.launch(MainActivity::class.java).use {
            SystemClock.sleep(2_000)
            it.recreate()
            SystemClock.sleep(1_000)
        }
        assertEquals(7, runBlocking { app.repository.owed()[QadaKey(Prayer.FAJR)] })
    }

    @Test fun showsAReminder() {
        app.sendBroadcast(Intent(app, ReminderReceiver::class.java).setAction(Reminders.ACTION_TEST))
        val manager = app.getSystemService(NotificationManager::class.java)
        waitUntil("notification", 20) { manager.activeNotifications.isNotEmpty() }
    }

    @Test fun countsWithTheProximitySensor() {
        instrumentation.runOnMainSync { app.counter.start(SensorMode.PROXIMITY, 2, vibrateFinal = true) }
        assertEquals(SensorMode.PROXIMITY, app.counter.flow.value?.mode)
        waitUntil("4 sajdas, saw ${app.counter.flow.value}", 150) { app.counter.flow.value?.count?.finished == true }
        instrumentation.runOnMainSync { app.counter.stop() }
    }
}
