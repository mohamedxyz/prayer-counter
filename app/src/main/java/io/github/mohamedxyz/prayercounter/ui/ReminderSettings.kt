package io.github.mohamedxyz.prayercounter.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.data.Settings
import io.github.mohamedxyz.prayercounter.domain.Prayer

private fun Context.open(vararg intents: Intent) {
    for (intent in intents) {
        try {
            startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            // Some phones leave out a settings page; try the next one.
        } catch (_: SecurityException) {
            // Or keep it to themselves.
        }
    }
}

private fun Context.appDetails() =
    Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

/** Battery instructions for brands that stop background apps. */
private val batterySteps: Int?
    get() = when (Build.MANUFACTURER.lowercase()) {
        "xiaomi", "redmi", "poco", "blackshark" -> R.string.battery_xiaomi
        "oppo", "realme", "oneplus" -> R.string.battery_oppo
        "huawei", "honor" -> R.string.battery_huawei
        "vivo", "samsung", "tecno", "infinix", "itel" -> R.string.battery_other
        else -> null
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderSettings(model: AppViewModel, settings: Settings) {
    val context = LocalContext.current
    val formats = LocalFormats.current
    var choosingMinutes by remember { mutableStateOf(false) }
    // Permissions can change while the app is in the background.
    var allowed by remember { mutableStateOf(model.reminders.notificationsAllowed) }
    var exact by remember { mutableStateOf(model.reminders.exactAllowed) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            allowed = model.reminders.notificationsAllowed
            exact = model.reminders.exactAllowed
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = model.reminders.notificationsAllowed
    }
    fun ask() {
        if (Build.VERSION.SDK_INT >= 33 && !allowed) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Section(stringResource(R.string.reminders)) {
        SwitchRow(
            stringResource(R.string.remind_end), settings.remindBeforeEnd, stringResource(R.string.remind_end_hint),
        ) { on -> if (on) ask(); model.changeSettings { it.copy(remindBeforeEnd = on) } }
        SwitchRow(stringResource(R.string.remind_start), settings.remindAtStart) { on ->
            if (on) ask()
            model.changeSettings { it.copy(remindAtStart = on) }
        }
        if (!settings.remindAtStart && !settings.remindBeforeEnd) return@Section

        if (!allowed) {
            ClickRow(
                stringResource(R.string.notifications_off), stringResource(R.string.notifications_off_hint),
            ) {
                context.open(
                    Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName),
                    context.appDetails(),
                )
            }
        }
        if (!exact && Build.VERSION.SDK_INT >= 31) {
            ClickRow(stringResource(R.string.exact_off), stringResource(R.string.exact_off_hint)) {
                context.open(
                    Intent(
                        SystemSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:${context.packageName}"),
                    ),
                    context.appDetails(),
                )
            }
        }
        if (settings.remindBeforeEnd) {
            ClickRow(
                stringResource(R.string.minutes_before), formats.number(settings.minutesBeforeEnd),
            ) { choosingMinutes = true }
        }
        FlowRow(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Prayer.entries.forEach { prayer ->
                val on = prayer in settings.reminderPrayers
                FilterChip(on, {
                    model.changeSettings {
                        it.copy(reminderPrayers = if (on) it.reminderPrayers - prayer else it.reminderPrayers + prayer)
                    }
                }, { Text(stringResource(prayer.label)) })
            }
        }
        HorizontalDivider()
        batterySteps?.let { steps ->
            Text(
                stringResource(R.string.battery_title), Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
                style = MaterialTheme.typography.titleSmall,
            )
            Subtle(stringResource(steps), Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            ClickRow(stringResource(R.string.open_app_settings)) { context.open(context.appDetails()) }
        }
        ClickRow(stringResource(R.string.test_reminder), stringResource(R.string.test_reminder_hint)) {
            ask()
            model.scheduleTestReminder()
        }
    }
    if (choosingMinutes) {
        ChoiceDialog(
            stringResource(R.string.minutes_before), listOf(10, 15, 20, 30, 45, 60), settings.minutesBeforeEnd,
            { formats.number(it) }, { choosingMinutes = false },
        ) { minutes -> model.changeSettings { it.copy(minutesBeforeEnd = minutes) } }
    }
}
