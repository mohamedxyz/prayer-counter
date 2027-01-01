package io.github.mohamedxyz.prayercounter

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.test.core.app.ActivityScenario
import io.github.mohamedxyz.prayercounter.data.Language
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Opens every tab in each language, theme and size, which fails if any of them crashes. */
class ScreensTest : AppFlow() {
    private fun look(name: String, language: Language, tabs: List<String>) {
        seed(language)
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor(hasText(tabs.last()))
            waitFor(hasClickAction() and hasText(tabs[1]))
            shot("$name-today")
            for (i in 1..3) { click(tabs[i]); shot("$name-$i") }
        }
    }

    private val arabic = listOf("اليوم", "القضاء", "السجل", "الإعدادات")
    private val english = listOf("Today", "Qada", "History", "Settings")

    @Test fun `arabic, right to left`() = look("ar", Language.ARABIC, arabic)

    @Test @Config(qualifiers = "w393dp-h851dp-night-xhdpi")
    fun `arabic, dark`() = look("ar-dark", Language.ARABIC, arabic)

    @Test @Config(qualifiers = "w393dp-h851dp-night-xhdpi")
    fun `english, dark`() = look("dark", Language.ENGLISH, english)

    @Test @Config(qualifiers = "w320dp-h533dp-hdpi", sdk = [26])
    fun `small old phone`() = look("small", Language.ENGLISH, english)

    @Test fun `very large text uses a list`() {
        RuntimeEnvironment.setFontScale(1.8f)
        look("large", Language.ENGLISH, english)
    }
}
