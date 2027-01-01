package io.github.mohamedxyz.prayercounter.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.data.GapAnswer
import io.github.mohamedxyz.prayercounter.domain.LogEntry
import io.github.mohamedxyz.prayercounter.domain.Status
import java.time.LocalDate

/** The prayers added as missed automatically, with quick ways to correct them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewScreen(model: AppViewModel, state: UiState, modifier: Modifier, onClose: () -> Unit) {
    val formats = LocalFormats.current
    var editing by remember { mutableStateOf<LogEntry?>(null) }
    LaunchedEffect(state.unreviewed.isEmpty()) { if (state.unreviewed.isEmpty()) onClose() }
    Column(modifier) {
        Header(stringResource(R.string.review_title), onBack = onClose)
        LazyColumn(Modifier.weight(1f)) {
            item {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.review_hint), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.mark_all), Modifier.padding(top = 16.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val all = state.unreviewed.map { it.day to it.prayer }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (status in listOf(Status.ON_TIME, Status.LATE, Status.EXEMPT)) {
                            OutlinedButton(onClick = { model.log(all, status) }) { Text(stringResource(status.label)) }
                        }
                        OutlinedButton(onClick = model::markReviewed) { Text(stringResource(R.string.keep_missed)) }
                    }
                }
            }
            items(state.unreviewed, key = { "${it.day}-${it.prayer}" }) { entry ->
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().clickable { editing = entry }.heightIn(min = 60.dp)
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(entry.prayer.label), style = MaterialTheme.typography.bodyLarge)
                        Subtle(formats.date(LocalDate.ofEpochDay(entry.day)))
                    }
                    StatusIcon(entry.status)
                }
            }
        }
    }
    editing?.let { StatusDialog(model, state, LocalDate.ofEpochDay(it.day), it.prayer) { editing = null } }
}

/** Asks about a long absence, or the days an imported backup doesn't cover. */
@Composable
fun GapDialog(model: AppViewModel, state: UiState) {
    val formats = LocalFormats.current
    val count by model.gapCount.collectAsStateWithLifecycle()
    val from = state.settings.gapFrom ?: return
    if (count == 0) return
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.gap_title)) },
        text = {
            Column {
                Text(
                    stringResource(
                        R.string.gap_text, formats.fullDate(LocalDate.ofEpochDay(from)), formats.number(count),
                    ),
                    Modifier.padding(bottom = 12.dp),
                )
                for ((answer, label) in listOf(
                    GapAnswer.PRAYED to R.string.gap_prayed,
                    GapAnswer.MISSED to R.string.gap_missed,
                    GapAnswer.EXEMPT to R.string.gap_exempt,
                )) {
                    OutlinedButton(
                        onClick = { model.answerGap(answer) },
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    ) { Text(stringResource(label)) }
                }
                Subtle(stringResource(R.string.gap_hint), Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {},
    )
}
