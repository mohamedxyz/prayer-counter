package io.github.mohamedxyz.prayercounter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.Status
import java.time.LocalDate

/** Green band with the star pattern, used at the top of every screen. */
@Composable
fun Header(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(DeepGreen)
            .starPattern(Gold.copy(alpha = 0.16f))
            .windowInsetsPadding(WindowInsets.statusBars)
            .heightIn(min = 72.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Gold)
            }
            Spacer(Modifier.width(8.dp))
        }
        Column {
            Text(
                title, color = Gold, style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            if (subtitle != null) {
                Text(subtitle, color = Color(0xFFE6EFE8), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun Section(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp).semantics { heading() },
            )
        }
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            content = content,
        )
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Subtle(subtitle)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
fun ClickRow(title: String, subtitle: String? = null, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (subtitle != null) Subtle(subtitle)
    }
}

@Composable
fun Subtle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun RadioRow(title: String, selected: Boolean, subtitle: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, enabled = enabled, modifier = Modifier.padding(horizontal = 8.dp))
        Column(Modifier.padding(start = 4.dp)) {
            Text(
                title, style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
            )
            if (subtitle != null) Subtle(subtitle)
        }
    }
}

/** A list of choices in a dialog that closes on selection. */
@Composable
fun <T> ChoiceDialog(
    title: String, options: List<T>, selected: T?, label: @Composable (T) -> String,
    onDismiss: () -> Unit, onPick: (T) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { option ->
                    RadioRow(label(option), option == selected) { onPick(option); onDismiss() }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

val Status.icon: ImageVector
    get() = when (this) {
        Status.ON_TIME -> Icons.Filled.Check
        Status.LATE -> Icons.Filled.Refresh
        Status.MISSED -> Icons.Filled.Close
        Status.EXEMPT -> Dash
    }

@Composable
fun Status?.color(): Color = when (this) {
    Status.ON_TIME -> MaterialTheme.colorScheme.primary
    Status.LATE -> MaterialTheme.colorScheme.secondary
    Status.MISSED -> MaterialTheme.colorScheme.error
    Status.EXEMPT, null -> MaterialTheme.colorScheme.outline
}

/** Lets the user set any status for one prayer. */
@Composable
fun StatusDialog(model: AppViewModel, state: UiState, day: LocalDate, prayer: Prayer, onDismiss: () -> Unit) {
    val formats = LocalFormats.current
    val entry = state.entry(day, prayer)
    val ended = state.now >= state.times.day(day)[prayer].end
    var shortened by remember { mutableStateOf(entry?.shortened ?: state.settings.travelling) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(prayer.label)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Subtle(formats.date(day), Modifier.padding(bottom = 8.dp))
                // "Not prayed yet" only makes sense while there is still time.
                val options = if (ended) Status.entries else listOf(null) + Status.entries
                options.forEach { status ->
                    RadioRow(
                        stringResource(status.label),
                        selected = entry?.status == status,
                        subtitle = when (status) {
                            Status.LATE -> stringResource(R.string.status_late_hint)
                            Status.MISSED -> stringResource(R.string.status_missed_hint)
                            else -> null
                        },
                    ) {
                        model.log(listOf(day.toEpochDay() to prayer), status, shortened)
                        onDismiss()
                    }
                }
                if (prayer.canShorten) {
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(shortened, role = Role.Checkbox) {
                                shortened = it
                                if (entry != null) model.log(listOf(day.toEpochDay() to prayer), entry.status, it)
                            }
                            .heightIn(min = 52.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(shortened, onCheckedChange = null)
                        Text(stringResource(R.string.shortened), Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
fun StatusIcon(status: Status, modifier: Modifier = Modifier) {
    Icon(status.icon, stringResource(status.label), modifier.size(22.dp), tint = status.color())
}
