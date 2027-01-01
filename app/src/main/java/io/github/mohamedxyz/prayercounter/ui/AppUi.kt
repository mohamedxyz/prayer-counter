package io.github.mohamedxyz.prayercounter.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mohamedxyz.prayercounter.R
import kotlinx.coroutines.flow.collectLatest

enum class Tab(val label: Int, val icon: ImageVector) {
    TODAY(R.string.tab_today, Icons.Filled.Home),
    QADA(R.string.tab_qada, Icons.AutoMirrored.Filled.List),
    HISTORY(R.string.tab_history, Icons.Filled.DateRange),
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings),
}

private enum class Overlay { NONE, COUNTER_SETUP, REVIEW }

@Composable
fun AppUi(model: AppViewModel, onLanguageChanged: () -> Unit) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val formats = remember(context, settings.digits) { Formats(context, settings.digits) }
    val snackbars = remember { SnackbarHostState() }

    CompositionLocalProvider(LocalFormats provides formats) {
        AppTheme {
            LaunchedEffect(model, formats, resources) {
                model.messages.collectLatest { message ->
                    val args = message.args.map { if (it is Number) formats.number(it) else it }
                    val result = snackbars.showSnackbar(
                        resources.getString(message.text, *args.toTypedArray()),
                        actionLabel = message.undo?.let { resources.getString(R.string.undo) },
                        duration = if (message.undo != null) SnackbarDuration.Long else SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) message.undo?.let(model::undo)
                }
            }
            val needsSetup = !settings.onboarded || settings.place == null || settings.method == null
            val current = state
            when {
                needsSetup -> Scaffold(snackbarHost = { SnackbarHost(snackbars) }) { padding ->
                    OnboardingScreen(
                        model, settings, Modifier.padding(bottom = padding.calculateBottomPadding()), onLanguageChanged,
                    )
                }
                current == null -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                else -> Main(model, current, snackbars, onLanguageChanged)
            }
        }
    }
}

@Composable
private fun Main(
    model: AppViewModel,
    state: UiState,
    snackbars: SnackbarHostState,
    onLanguageChanged: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var overlay by rememberSaveable { mutableStateOf(Overlay.NONE) }
    val counting by model.counter.flow.collectAsStateWithLifecycle()

    counting?.let { CounterScreen(model, it); return }

    BackHandler(enabled = overlay != Overlay.NONE || tab != Tab.TODAY) {
        if (overlay != Overlay.NONE) overlay = Overlay.NONE else tab = Tab.TODAY
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbars) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach {
                    NavigationBarItem(
                        selected = tab == it && overlay == Overlay.NONE,
                        onClick = { tab = it; overlay = Overlay.NONE },
                        icon = { Icon(it.icon, contentDescription = null) },
                        label = { Text(stringResource(it.label), maxLines = 1) },
                    )
                }
            }
        },
    ) { padding ->
        // Headers draw behind the status bar themselves.
        val body = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())
        when (overlay) {
            Overlay.COUNTER_SETUP -> CounterSetupScreen(model, state, body, onClose = { overlay = Overlay.NONE })
            Overlay.REVIEW -> ReviewScreen(model, state, body, onClose = { overlay = Overlay.NONE })
            Overlay.NONE -> when (tab) {
                Tab.TODAY -> TodayScreen(
                    model, state, body,
                    onCount = { overlay = Overlay.COUNTER_SETUP },
                    onReview = { overlay = Overlay.REVIEW },
                )
                Tab.QADA -> QadaScreen(model, state, body)
                Tab.HISTORY -> HistoryScreen(model, state, body)
                Tab.SETTINGS -> SettingsScreen(model, state.settings, body, onLanguageChanged)
            }
        }
    }
    GapDialog(model, state)
}
