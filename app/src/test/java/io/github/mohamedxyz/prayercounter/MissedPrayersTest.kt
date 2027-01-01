package io.github.mohamedxyz.prayercounter

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import kotlinx.coroutines.runBlocking
import org.junit.Test

class MissedPrayersTest : AppFlow() {
    @Test fun `missed prayers are announced, fixed and made up`() {
        seed()
        at("2026-01-15T18:00:00")
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor(hasText("2 prayers were added as missed"))
            shot("11-today-missed")
            val before = runBlocking { app.repository.owed().values.sum() }
            click("Fix")
            waitFor(hasText("Added as missed"))
            shot("12-review")
            click("Prayed on time")
            waitFor(hasText("You owe: ${before - 2}"))
            click("Qada")
            waitFor(hasText("Made one up"))
            compose.onAllNodes(hasText("Made one up")).onFirst().performClick()
            waitFor(hasText("You owe: ${before - 3}"))
            shot("13-qada")
            click("History")
            shot("14-history")
            click("Settings")
            shot("15-settings")
        }
    }
}
