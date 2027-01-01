package io.github.mohamedxyz.prayercounter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.Status
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields
import java.util.Locale

@Composable
fun HistoryScreen(model: AppViewModel, state: UiState, modifier: Modifier) {
    val formats = LocalFormats.current
    val thisMonth = YearMonth.from(state.today)
    var monthsBack by rememberSaveable { mutableLongStateOf(0) }
    val month = thisMonth.minusMonths(monthsBack)
    var selectedDay by rememberSaveable { mutableLongStateOf(state.today.toEpochDay()) }
    val selected = LocalDate.ofEpochDay(selectedDay)
    var editing by rememberSaveable { mutableStateOf<Prayer?>(null) }

    Column(modifier) {
        Header(stringResource(R.string.tab_history))
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Section {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { monthsBack++ }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous_month))
                    }
                    Text(
                        formats.month(month), Modifier.weight(1f),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
                    )
                    IconButton(onClick = { monthsBack-- }, enabled = monthsBack > 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_month))
                    }
                }
                MonthGrid(state, month, selected) { selectedDay = it.toEpochDay() }
                Legend()
            }
            Section(formats.date(selected)) {
                Prayer.entries.forEachIndexed { i, prayer ->
                    if (i > 0) HorizontalDivider()
                    val entry = state.entry(selected, prayer)
                    val enabled = state.canLog(selected, prayer)
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled) { editing = prayer }
                            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(prayer.label), style = MaterialTheme.typography.bodyLarge)
                            val status = stringResource(
                                if (entry == null && selected == state.today) R.string.status_not_yet
                                else entry?.status.label,
                            )
                            Subtle(
                                if (entry?.automatic == true) stringResource(R.string.added_automatically, status)
                                else status,
                            )
                        }
                        if (entry != null) StatusIcon(entry.status)
                    }
                }
            }
        }
    }
    editing?.let { StatusDialog(model, state, selected, it) { editing = null } }
}

@Composable
private fun MonthGrid(state: UiState, month: YearMonth, selected: LocalDate, onPick: (LocalDate) -> Unit) {
    val formats = LocalFormats.current
    val firstWeekday = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val first = month.atDay(1)
    val lead = (first.dayOfWeek.value - firstWeekday.value + 7) % 7
    val start = first.minusDays(lead.toLong())
    val weeks = (lead + month.lengthOfMonth() + 6) / 7
    Column(Modifier.padding(horizontal = 8.dp)) {
        Row {
            repeat(7) {
                Text(
                    formats.weekday(start.plusDays(it.toLong())), Modifier.weight(1f).clearAndSetSemantics { },
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        repeat(weeks) { week ->
            Row {
                repeat(7) { weekday ->
                    val date = start.plusDays(week * 7L + weekday)
                    if (YearMonth.from(date) == month) {
                        DayCell(state, date, date == selected, Modifier.weight(1f)) { onPick(date) }
                    } else {
                        Box(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(state: UiState, date: LocalDate, selected: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val formats = LocalFormats.current
    val scheme = MaterialTheme.colorScheme
    val statuses = Prayer.entries.map { state.entry(date, it)?.status }
    val enabled = date <= state.today
    val prayed = statuses.count { it == Status.ON_TIME || it == Status.LATE }
    val description = stringResource(
        R.string.day_description, formats.date(date), formats.number(prayed),
    )
    Column(
        modifier.clip(RoundedCornerShape(10.dp))
            .then(if (selected) Modifier.border(2.dp, scheme.secondary, RoundedCornerShape(10.dp)) else Modifier)
            .clickable(enabled, onClick = onPick)
            .clearAndSetSemantics {
                contentDescription = description
                if (enabled) onClick { onPick(); true }
            }
            .height(52.dp).padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            formats.number(date.dayOfMonth),
            color = scheme.onSurface.copy(alpha = if (enabled) 1f else 0.35f),
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            statuses.forEach { Mark(it) }
        }
    }
}

/** Different shapes as well as colours: filled, ring, cross, dash, or a faint dot. */
@Composable
private fun Mark(status: Status?, modifier: Modifier = Modifier) {
    val color = if (status == null) MaterialTheme.colorScheme.outlineVariant else status.color()
    Canvas(modifier.size(6.dp)) {
        val line = 1.5.dp.toPx()
        when (status) {
            Status.ON_TIME -> drawCircle(color)
            Status.LATE -> drawCircle(color, size.minDimension / 2 - line / 2, style = Stroke(line))
            Status.MISSED -> {
                drawLine(color, Offset.Zero, Offset(size.width, size.height), line)
                drawLine(color, Offset(size.width, 0f), Offset(0f, size.height), line)
            }
            Status.EXEMPT -> drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), line)
            null -> drawCircle(color, size.minDimension / 5)
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Status.entries.forEach {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mark(it)
                Text(
                    stringResource(it.label), Modifier.padding(start = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
