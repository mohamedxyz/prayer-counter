package io.github.mohamedxyz.prayercounter

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import io.github.mohamedxyz.prayercounter.data.Language
import io.github.mohamedxyz.prayercounter.data.SensorMode
import io.github.mohamedxyz.prayercounter.domain.Method
import io.github.mohamedxyz.prayercounter.domain.Place
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.QadaKey
import io.github.mohamedxyz.prayercounter.domain.Status
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** Drives the real app. Set SCREENSHOT_DIR to keep pictures of each screen. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp-xhdpi")
abstract class AppFlow {
    @get:Rule val compose = createEmptyComposeRule()
    protected val app = ApplicationProvider.getApplicationContext<App>()
    protected val zone = ZoneId.of("Asia/Baghdad")
    protected val day = LocalDate.of(2026, 1, 15)
    protected var now = 0L

    protected fun at(text: String) { now = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli() }

    @Before fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baghdad"))
        at("2026-01-15T14:00:00")
        app.clock = { now }
    }

    protected fun waitFor(matcher: SemanticsMatcher) = try {
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: ComposeTimeoutException) {
        shot("failed-${now / 60000 % 10000}")
        throw AssertionError("Never appeared: ${matcher.description}", e)
    }

    protected fun click(text: String) {
        waitFor(hasText(text) and hasClickAction())
        compose.onAllNodes(hasText(text) and hasClickAction()).onLast().performClick()
        compose.waitForIdle()
    }

    protected fun scrollClick(text: String) {
        waitFor(hasText(text) and hasClickAction())
        compose.onAllNodes(hasText(text) and hasClickAction()).onFirst().performScrollTo().performClick()
        compose.waitForIdle()
    }

    protected fun shot(name: String) {
        val dir = System.getProperty("screenshots").orEmpty()
        if (dir.isEmpty()) return
        compose.waitForIdle()
        val root = compose.onAllNodes(isRoot()).onLast().fetchSemanticsNode().root as ViewRootForTest
        compose.runOnUiThread {
            val view = root.view.rootView
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** A believable fortnight of data, so screens are not empty. */
    protected fun seed(language: Language = Language.ENGLISH) = runBlocking {
        val today = day.toEpochDay()
        app.settings.update {
            it.copy(
                onboarded = true, language = language, method = Method.JAFARI, place = Place(32.0, 44.33, "Najaf"),
                trackingStart = now - Duration.ofDays(20).toMillis(), caughtUpDay = today - 1,
                sensorMode = SensorMode.TAP, reviewedAt = now,
            )
        }
        app.repository.setOwed(Prayer.entries.associate { QadaKey(it) to 30 + it.ordinal })
        for (d in 1L..14) for (p in Prayer.entries) {
            val status = when ((d * 7 + p.ordinal * 3) % 17) {
                0L -> Status.LATE
                5L -> Status.MISSED
                else -> Status.ON_TIME
            }
            app.repository.setStatus(listOf(today - d to p), status)
        }
        app.repository.setStatus(listOf(today to Prayer.FAJR), Status.ON_TIME)
    }

    /** Moves the phone's own clock, which the counter runs on. */
    protected fun wait(time: Duration) {
        ShadowSystemClock.advanceBy(time)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }
}
