package io.github.mohamedxyz.prayercounter

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import io.github.mohamedxyz.prayercounter.data.SensorMode
import java.time.Duration
import org.junit.Before
import org.junit.Test

class FirstLaunchTest : AppFlow() {
    @Test fun `first launch to first counted prayer`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor(hasText("English"))
            shot("01-welcome")
            click("Next")
            compose.onNodeWithText("Next").assertIsNotEnabled()
            compose.onNode(hasSetTextAction()).performTextInput("najaf")
            waitFor(hasText("Iraq"))
            shot("02-location")
            compose.onAllNodes(hasText("Iraq") and hasClickAction()).onFirst().performClick()
            click("Next")
            compose.onNodeWithText("Next").assertIsNotEnabled()
            click("Jafari (Leva Institute, Qum)")
            shot("03-method")
            click("Next")
            scrollClick("Before time runs out")
            shot("04-reminders")
            click("Next")
            scrollClick("Estimate from a period")
            compose.onNode(hasSetTextAction() and hasText("Months")).performTextInput("1")
            scrollClick("Add 30 to each")
            shot("05-owed")
            click("Finish")
            waitFor(hasText("You owe: 150"))

            // Log Dhuhr with one tap on the circle, then undo it.
            val dhuhr = hasContentDescription("Dhuhr,", substring = true)
            compose.onNode(dhuhr).performSemanticsAction(SemanticsActions.OnClick)
            waitFor(hasContentDescription("Prayed on time", substring = true))
            click("Undo")
            waitFor(dhuhr and hasContentDescription("Not logged", substring = true))

            // Count it instead, by tapping.
            app.settings.update { s -> s.copy(sensorMode = SensorMode.TAP) }
            scrollClick("Start counter")
            click("Dhuhr")
            shot("06-counter-setup")
            click("Start")
            waitFor(hasText("Put the phone down and take your hand away"))
            shot("07-get-ready")
            wait(Duration.ofSeconds(7))
            waitFor(hasText("of 4"))
            repeat(8) { i ->
                compose.onNodeWithTag("counter").performClick()
                wait(Duration.ofSeconds(2))
                if (i == 2) shot("08-counting")
                if (i == 5) { waitFor(hasText("Final rak'ah")); shot("09-final") }
            }
            waitFor(hasText("All rak'ahs counted"))
            shot("10-counted")
            click("Log this prayer")
            waitFor(dhuhr and hasContentDescription("Prayed on time", substring = true))
        }
    }
}
