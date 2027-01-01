package io.github.mohamedxyz.prayercounter.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mohamedxyz.prayercounter.BuildConfig
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.data.Backup
import io.github.mohamedxyz.prayercounter.data.DigitStyle
import io.github.mohamedxyz.prayercounter.data.Language
import io.github.mohamedxyz.prayercounter.data.Settings
import io.github.mohamedxyz.prayercounter.domain.Method
import java.time.Instant
import java.time.ZoneId

private enum class Picker { LOCATION, METHOD, LANGUAGE, DIGITS }

val Language.label: Int
    get() = when (this) {
        Language.SYSTEM -> R.string.language_system
        Language.ARABIC -> R.string.language_arabic
        Language.ENGLISH -> R.string.language_english
    }

private val DigitStyle.label: Int
    get() = when (this) {
        DigitStyle.AUTO -> R.string.digits_auto
        DigitStyle.WESTERN -> R.string.digits_western
        DigitStyle.ARABIC -> R.string.digits_arabic
    }

@Composable
fun SettingsScreen(model: AppViewModel, settings: Settings, modifier: Modifier, onLanguageChanged: () -> Unit) {
    var picker by remember { mutableStateOf<Picker?>(null) }
    Column(modifier) {
        Header(stringResource(R.string.tab_settings))
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Section(stringResource(R.string.prayer_times)) {
                ClickRow(stringResource(R.string.location), settings.place?.name) { picker = Picker.LOCATION }
                ClickRow(stringResource(R.string.method), settings.method?.let { stringResource(it.label) }) {
                    picker = Picker.METHOD
                }
                if (settings.method?.isShia == false) {
                    SwitchRow(
                        stringResource(R.string.hanafi_asr), settings.hanafiAsr, stringResource(R.string.hanafi_asr_hint),
                    ) { on -> model.changeSettings { it.copy(hanafiAsr = on) } }
                }
            }
            Section(stringResource(R.string.tracking)) {
                SwitchRow(
                    stringResource(R.string.travelling), settings.travelling, stringResource(R.string.travelling_hint),
                ) { on -> model.changeSettings { it.copy(travelling = on) } }
                SwitchRow(
                    stringResource(R.string.exempt_mode), settings.exemptMode, stringResource(R.string.exempt_mode_hint),
                ) { on -> model.changeSettings { it.copy(exemptMode = on) } }
            }
            ReminderSettings(model, settings)
            SensorCard(model, settings.sensorMode)
            Section(stringResource(R.string.counter_title)) {
                SwitchRow(stringResource(R.string.vibrate_final), settings.vibrateFinal) { on ->
                    model.changeSettingsNow { it.copy(vibrateFinal = on) }
                }
                ShareTraceRow(model)
            }
            BackupSection(model, settings, onLanguageChanged)
            Section(stringResource(R.string.display)) {
                ClickRow(stringResource(R.string.language), stringResource(settings.language.label)) {
                    picker = Picker.LANGUAGE
                }
                ClickRow(stringResource(R.string.digits), stringResource(settings.digits.label)) {
                    picker = Picker.DIGITS
                }
            }
            Section(stringResource(R.string.about)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.version, LocalFormats.current.digits(BuildConfig.VERSION_NAME)))
                    Subtle(stringResource(R.string.privacy))
                    Subtle(stringResource(R.string.rulings))
                    Subtle(stringResource(R.string.credits))
                }
            }
        }
    }
    val close = { picker = null }
    when (picker) {
        Picker.LOCATION -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.location)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    LocationPicker(model, settings.place) { place -> model.changeSettings { it.copy(place = place) } }
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } },
        )
        Picker.METHOD -> ChoiceDialog(
            stringResource(R.string.method), Method.entries, settings.method, { stringResource(it.label) }, close,
        ) { method -> model.changeSettings { it.copy(method = method) } }
        Picker.LANGUAGE -> ChoiceDialog(
            stringResource(R.string.language), Language.entries, settings.language, { stringResource(it.label) }, close,
        ) { language ->
            model.changeSettingsNow { it.copy(language = language) }
            onLanguageChanged()
        }
        Picker.DIGITS -> ChoiceDialog(
            stringResource(R.string.digits), DigitStyle.entries, settings.digits, { stringResource(it.label) }, close,
        ) { digits -> model.changeSettingsNow { it.copy(digits = digits) } }
        null -> Unit
    }
}

@Composable
private fun ShareTraceRow(model: AppViewModel) {
    val context = LocalContext.current
    ClickRow(stringResource(R.string.share_trace), stringResource(R.string.share_trace_hint)) {
        if (!model.counter.trace.isEmpty) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, model.counter.trace.toText())
            context.startActivity(Intent.createChooser(send, null))
        }
    }
}

@Composable
private fun BackupSection(model: AppViewModel, settings: Settings, onLanguageChanged: () -> Unit) {
    val context = LocalContext.current
    val formats = LocalFormats.current
    val canUndo by model.canUndoImport.collectAsStateWithLifecycle()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(model::export)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::openImport) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        it?.let(model::chooseBackupFolder)
    }
    Section(stringResource(R.string.backup)) {
        ClickRow(stringResource(R.string.export), stringResource(R.string.export_hint)) {
            context.ifPossible { save.launch(model.backups.fileName()) }
        }
        ClickRow(stringResource(R.string.share_backup)) {
            model.share { file ->
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val send = Intent(Intent.ACTION_SEND).setType("application/json")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = android.content.ClipData.newRawUri(null, uri)
                context.startActivity(Intent.createChooser(send, null))
            }
        }
        // Many apps hand over JSON files as an unknown type, so accept anything and check the contents.
        ClickRow(stringResource(R.string.import_backup), stringResource(R.string.import_hint)) {
            context.ifPossible { open.launch(arrayOf("*/*")) }
        }
        if (canUndo) ClickRow(stringResource(R.string.undo_import)) { model.undoImport(onLanguageChanged) }
        SwitchRow(
            stringResource(R.string.auto_backup), settings.backupFolder != null,
            when {
                settings.backupFolder == null -> stringResource(R.string.auto_backup_hint)
                settings.backupFailed -> stringResource(R.string.auto_backup_failed)
                settings.lastBackupAt == 0L -> stringResource(R.string.auto_backup_none)
                else -> stringResource(
                    R.string.auto_backup_last,
                    formats.fullDate(
                        Instant.ofEpochMilli(settings.lastBackupAt).atZone(ZoneId.systemDefault()).toLocalDate(),
                    ),
                )
            },
        ) { on -> if (on) context.ifPossible { folder.launch(null as Uri?) } else model.backups.forgetFolder() }
        if (settings.backupFolder != null) {
            Subtle(stringResource(R.string.auto_backup_warning), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
        }
    }
    ImportDialog(model, onLanguageChanged)
}

/** A few stripped-down phones have no file picker. */
inline fun android.content.Context.ifPossible(action: () -> Unit) = try {
    action()
} catch (_: ActivityNotFoundException) {
    android.widget.Toast.makeText(this, R.string.no_file_picker, android.widget.Toast.LENGTH_LONG).show()
}

@Composable
fun ImportDialog(model: AppViewModel, onDone: () -> Unit) {
    val pending by model.pendingImport.collectAsStateWithLifecycle()
    val (phone, backup) = pending ?: return
    val formats = LocalFormats.current

    @Composable
    fun summary(title: Int, b: Backup) = stringResource(title, formats.number(b.days), formats.number(b.owed))
    val dismiss = { model.pendingImport.value = null }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.import_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(summary(R.string.import_phone, phone))
                Text(summary(R.string.import_file, backup))
                Subtle(
                    stringResource(
                        R.string.import_made,
                        formats.fullDate(
                            Instant.ofEpochMilli(backup.createdAt).atZone(ZoneId.systemDefault()).toLocalDate(),
                        ),
                    ),
                )
                Text(stringResource(R.string.import_warning))
            }
        },
        confirmButton = {
            TextButton(onClick = { model.confirmImport(onDone) }) { Text(stringResource(R.string.replace)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
