package io.github.mohamedxyz.prayercounter.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.Qada
import io.github.mohamedxyz.prayercounter.domain.QadaKey

@Composable
fun QadaScreen(model: AppViewModel, state: UiState, modifier: Modifier) {
    val formats = LocalFormats.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var goalOpen by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Header(
            stringResource(R.string.qada_title),
            if (state.owedTotal == 0) stringResource(R.string.owe_none)
            else stringResource(R.string.owe_total, formats.number(state.owedTotal)),
        )
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.owedTotal > 0) {
                Section(stringResource(R.string.qada_today)) {
                    Column(Modifier.padding(16.dp)) {
                        val done = Qada.madeUpSince(state.qada, state.todayTimes[Prayer.FAJR].start.toEpochMilli())
                        val goal = state.settings.dailyGoal
                        Text(
                            stringResource(R.string.goal_progress, formats.number(done), formats.number(goal)),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        LinearProgressIndicator(
                            { (done.toFloat() / goal).coerceAtMost(1f) },
                            Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        )
                        Subtle(
                            when (val f = Qada.forecast(state.qada, state.now.toEpochMilli())) {
                                is Qada.Forecast.Days ->
                                    stringResource(R.string.forecast, formats.fullDate(state.today.plusDays(f.days.toLong())))
                                Qada.Forecast.NotShrinking -> stringResource(R.string.forecast_not_shrinking)
                                Qada.Forecast.TooEarly -> stringResource(R.string.forecast_early)
                            },
                        )
                        TextButton(onClick = { goalOpen = true }) { Text(stringResource(R.string.change_goal)) }
                    }
                }
            }
            Section(stringResource(R.string.owed_by_prayer)) {
                val rows = Prayer.entries.flatMap { listOf(QadaKey(it), QadaKey(it, shortened = true)) }
                    .filter { !it.shortened || it in state.owed }
                rows.forEachIndexed { i, key ->
                    if (i > 0) HorizontalDivider()
                    val owed = state.owed[key] ?: 0
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(name(key), style = MaterialTheme.typography.bodyLarge)
                            Text(formats.number(owed), style = MaterialTheme.typography.titleLarge)
                        }
                        FilledTonalButton(onClick = { model.madeUp(key) }, enabled = owed > 0) {
                            Text(stringResource(R.string.made_one_up))
                        }
                    }
                }
            }
            if (state.owedTotal > 0) Subtle(stringResource(R.string.qada_counter_hint))
            OutlinedButton(onClick = { editing = true }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.edit_amounts))
            }
        }
    }
    if (editing) {
        OwedDialog(state.owed, onDismiss = { editing = false }) { model.setOwed(it); editing = false }
    }
    if (goalOpen) {
        ChoiceDialog(
            stringResource(R.string.change_goal), listOf(1, 2, 3, 5, 10, 15, 20, 25), state.settings.dailyGoal,
            { formats.number(it) }, { goalOpen = false },
        ) { goal -> model.changeSettings { it.copy(dailyGoal = goal) } }
    }
}

@Composable
private fun name(key: QadaKey): String {
    val prayer = stringResource(key.prayer.label)
    return if (key.shortened) stringResource(R.string.prayer_shortened, prayer) else prayer
}

@Composable
private fun OwedDialog(owed: Map<QadaKey, Int>, onDismiss: () -> Unit, onSave: (Map<QadaKey, Int>) -> Unit) {
    val amounts = remember { mutableStateMapOf<QadaKey, Int>().apply { putAll(startingAmounts(owed)) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_amounts)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OwedEditor(amounts, onChange = { key, value -> amounts[key] = value })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(amounts.toMap()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun startingAmounts(owed: Map<QadaKey, Int>) = Prayer.entries.associate { QadaKey(it) to 0 } + owed

/** Fields for each amount, plus a calculator that adds an estimate to all five. */
@Composable
fun OwedEditor(amounts: Map<QadaKey, Int>, onChange: (QadaKey, Int) -> Unit) {
    val formats = LocalFormats.current
    var estimating by rememberSaveable { mutableStateOf(false) }
    if (estimating) {
        var years by rememberSaveable { mutableIntStateOf(0) }
        var months by rememberSaveable { mutableIntStateOf(0) }
        var days by rememberSaveable { mutableIntStateOf(0) }
        var exempt by rememberSaveable { mutableIntStateOf(0) }
        Subtle(stringResource(R.string.estimate_hint), Modifier.padding(bottom = 8.dp))
        NumberField(stringResource(R.string.years), years, 99) { years = it }
        NumberField(stringResource(R.string.months), months, 999) { months = it }
        NumberField(stringResource(R.string.days), days, 9_999) { days = it }
        NumberField(stringResource(R.string.exempt_days), exempt, 30) { exempt = it }
        val total = Qada.estimateDays(years, months, days, exempt)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { estimating = false }) { Text(stringResource(R.string.cancel)) }
            TextButton(
                onClick = {
                    Prayer.entries.forEach { onChange(QadaKey(it), (amounts[QadaKey(it)] ?: 0) + total) }
                    estimating = false
                },
                enabled = total > 0,
            ) { Text(stringResource(R.string.add_to_each, formats.number(total))) }
        }
    } else {
        amounts.keys.sortedWith(compareBy({ it.prayer }, { it.shortened })).forEach { key ->
            NumberField(name(key), amounts[key] ?: 0, 99_999) { onChange(key, it) }
        }
        TextButton(onClick = { estimating = true }) { Text(stringResource(R.string.estimate)) }
    }
}

@Composable
private fun NumberField(label: String, value: Int, max: Int, onChange: (Int) -> Unit) {
    val formats = LocalFormats.current
    OutlinedTextField(
        value = if (value == 0) "" else formats.number(value),
        onValueChange = { text ->
            // Keyboards may type either kind of digit.
            val digits = text.filter { it.isDigit() }.map { Character.digit(it, 10) }.joinToString("")
            onChange((digits.take(7).toIntOrNull() ?: 0).coerceAtMost(max))
        },
        label = { Text(label) },
        placeholder = { Text(formats.number(0)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    )
}
