package io.github.mohamedxyz.prayercounter

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.mohamedxyz.prayercounter.ui.AppUi
import io.github.mohamedxyz.prayercounter.ui.AppViewModel
import io.github.mohamedxyz.prayercounter.ui.localized

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.localized())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Every screen has a dark header behind the status bar, in both themes.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent { AppUi(model, onLanguageChanged = ::recreate) }
    }

    override fun onResume() {
        super.onResume()
        model.onResume()
    }
}
