package io.github.mohamedxyz.prayercounter.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.data.Language
import io.github.mohamedxyz.prayercounter.data.Settings
import io.github.mohamedxyz.prayercounter.domain.Method
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.QadaKey

private const val LANGUAGE = 0
private const val LOCATION = 1
private const val METHOD = 2
private const val REMINDERS = 3
private const val OWED = 4

@Composable
fun OnboardingScreen(model: AppViewModel, settings: Settings, modifier: Modifier, onLanguageChanged: () -> Unit) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(LANGUAGE) }
    val amounts = remember {
        mutableStateMapOf<QadaKey, Int>().apply { Prayer.entries.forEach { put(QadaKey(it), 0) } }
    }
    // A restored backup leaves out the location, so only that is still missing.
    LaunchedEffect(settings.onboarded) { if (settings.onboarded) step = LOCATION }
    BackHandler(enabled = step > LANGUAGE && !settings.onboarded) { step-- }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::openImport) }

    Column(modifier.fillMaxSize().imePadding()) {
        Header(
            stringResource(
                when (step) {
                    LANGUAGE -> R.string.app_name
                    LOCATION -> R.string.setup_location
                    METHOD -> R.string.setup_method
                    REMINDERS -> R.string.setup_reminders
                    else -> R.string.setup_owed
                },
            ),
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (step) {
                LANGUAGE -> {
                    Text(stringResource(R.string.welcome), style = MaterialTheme.typography.bodyLarge)
                    val arabic = LocalFormats.current.isArabic
                    Section {
                        for (language in listOf(Language.ARABIC, Language.ENGLISH)) {
                            RadioRow(
                                stringResource(language.label),
                                selected = (language == Language.ARABIC) == arabic,
                            ) {
                                model.changeSettingsNow { it.copy(language = language) }
                                onLanguageChanged()
                            }
                        }
                    }
                    TextButton(onClick = { context.ifPossible { restore.launch(arrayOf("*/*")) } }) {
                        Text(stringResource(R.string.have_backup))
                    }
                }
                LOCATION -> {
                    Text(stringResource(R.string.setup_location_text), style = MaterialTheme.typography.bodyLarge)
                    LocationPicker(model, settings.place) { place ->
                        model.changeSettingsNow { it.copy(place = place) }
                    }
                }
                METHOD -> {
                    Text(stringResource(R.string.setup_method_text), style = MaterialTheme.typography.bodyLarge)
                    Section {
                        Method.entries.forEach { method ->
                            RadioRow(stringResource(method.label), settings.method == method) {
                                model.changeSettingsNow { it.copy(method = method) }
                            }
                        }
                    }
                    if (settings.method?.isShia == false) Section {
                        SwitchRow(
                            stringResource(R.string.hanafi_asr), settings.hanafiAsr,
                            stringResource(R.string.hanafi_asr_hint),
                        ) { on -> model.changeSettingsNow { it.copy(hanafiAsr = on) } }
                    }
                }
                REMINDERS -> {
                    Text(stringResource(R.string.setup_reminders_text), style = MaterialTheme.typography.bodyLarge)
                    ReminderSettings(model, settings)
                }
                OWED -> {
                    Text(stringResource(R.string.setup_owed_text), style = MaterialTheme.typography.bodyLarge)
                    OwedEditor(amounts) { key, value -> amounts[key] = value }
                }
            }
        }
        val ready = when (step) {
            LOCATION -> settings.place != null
            METHOD -> settings.method != null
            else -> true
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > LANGUAGE) {
                TextButton(onClick = { step-- }, Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.back)) }
            }
            Button(
                onClick = { if (step == OWED) model.finishOnboarding(amounts.toMap()) else step++ },
                enabled = ready, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) { Text(stringResource(if (step == OWED) R.string.finish else R.string.next)) }
        }
    }
    ImportDialog(model, onLanguageChanged)
}
