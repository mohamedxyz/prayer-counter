package io.github.mohamedxyz.prayercounter.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.Status
import java.time.Duration
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun TodayScreen(
    model: AppViewModel, state: UiState, modifier: Modifier,
    onCount: () -> Unit, onReview: () -> Unit,
) {
    val formats = LocalFormats.current
    var editing by rememberSaveable { mutableStateOf<Prayer?>(null) }

    val onTap: (Prayer) -> Unit = { prayer ->
        when {
            !state.canLog(state.today, prayer) -> model.notYet()
            state.entry(state.today, prayer) == null ->
                model.log(listOf(state.today.toEpochDay() to prayer), Status.ON_TIME)
            else -> editing = prayer
        }
    }
    val onHold: (Prayer) -> Unit = { prayer ->
        if (state.canLog(state.today, prayer)) editing = prayer else model.notYet()
    }

    Column(modifier) {
        Header(stringResource(R.string.app_name), formats.date(state.today))
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.unreviewed.isNotEmpty()) UnreviewedCard(model, state, onReview)
            if (state.settings.exemptMode) Notice(stringResource(R.string.exempt_on))
            if (state.settings.travelling) Notice(stringResource(R.string.travel_on))
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f) {
                    PrayerList(state, onTap, onHold)
                } else {
                    DayCircle(state, minOf(maxWidth, 380.dp), onTap, onHold)
                }
            }
            Text(
                if (state.owedTotal == 0) stringResource(R.string.owe_none)
                else stringResource(R.string.owe_total, formats.number(state.owedTotal)),
                style = MaterialTheme.typography.titleLarge,
            )
            Button(onCount, Modifier.fillMaxWidth().widthIn(max = 420.dp).heightIn(min = 56.dp)) {
                Text(stringResource(R.string.start_counter), fontSize = 18.sp)
            }
            Subtle(stringResource(R.string.today_hint))
        }
    }
    editing?.let { StatusDialog(model, state, state.today, it) { editing = null } }
}

@Composable
private fun Notice(text: String) {
    Section { Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun UnreviewedCard(model: AppViewModel, state: UiState, onReview: () -> Unit) {
    val formats = LocalFormats.current
    Section {
        Text(
            if (state.unreviewed.size == 1) stringResource(R.string.auto_missed_one)
            else stringResource(R.string.auto_missed, formats.number(state.unreviewed.size)),
            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
            style = MaterialTheme.typography.bodyLarge,
        )
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = model::markReviewed) { Text(stringResource(R.string.thats_right)) }
            TextButton(onClick = onReview) { Text(stringResource(R.string.fix)) }
        }
    }
}

/** Degrees clockwise from the right, like a clock face, in both languages. */
private val angles = mapOf(
    Prayer.FAJR to 180f, Prayer.DHUHR to 270f, Prayer.ASR to 360f,
    Prayer.MAGHRIB to 414f, Prayer.ISHA to 486f,
)
private const val FULL_TURN = 540f

/** Where the day has got to on the ring, moving evenly between one prayer and the next. */
internal fun ringAngle(state: UiState): Float {
    val stops = Prayer.entries.map { state.todayTimes[it].start to angles.getValue(it) } +
        (state.times.day(state.today.plusDays(1))[Prayer.FAJR].start to FULL_TURN)
    val i = stops.indexOfLast { it.first <= state.now }
    if (i < 0) return 180f
    if (i == stops.lastIndex) return FULL_TURN
    val (from, a) = stops[i]
    val (to, b) = stops[i + 1]
    val total = Duration.between(from, to).toMillis().coerceAtLeast(1)
    return a + (b - a) * (Duration.between(from, state.now).toMillis().toFloat() / total)
}

@Composable
private fun DayCircle(state: UiState, width: Dp, onTap: (Prayer) -> Unit, onHold: (Prayer) -> Unit) {
    val formats = LocalFormats.current
    val node = 92.dp
    val track = MaterialTheme.colorScheme.outlineVariant
    val gold = MaterialTheme.colorScheme.secondary
    val progress = ringAngle(state)
    Layout(
        modifier = Modifier.size(width, width - 16.dp)
            .semantics { isTraversalGroup = true }
            .drawBehind {
                val r = (size.width - node.toPx()) / 2
                val center = Offset(size.width / 2, size.height / 2)
                val topLeft = Offset(center.x - r, center.y - r)
                drawCircle(track, r, center, style = Stroke(3.dp.toPx()))
                drawArc(
                    gold, 180f, progress - 180f, false, topLeft, Size(r * 2, r * 2),
                    style = Stroke(5.dp.toPx(), cap = StrokeCap.Round),
                )
            },
        content = {
            Column(Modifier.widthIn(max = width - node * 2), horizontalAlignment = Alignment.CenterHorizontally) {
                val (prayer, at) = state.next
                Text(stringResource(prayer.label), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.in_time, formats.duration(Duration.between(state.now, at))),
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Prayer.entries.forEach { Node(state, it, node, onTap, onHold) }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val center = measurables[0].measure(loose)
        val nodes = measurables.drop(1).map { it.measure(loose) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val cx = constraints.maxWidth / 2f
            val cy = constraints.maxHeight / 2f
            val r = (constraints.maxWidth - node.toPx()) / 2
            // place(), not placeRelative(): the circle is not mirrored in Arabic.
            center.place((cx - center.width / 2f).toInt(), (cy - center.height / 2f).toInt())
            nodes.forEachIndexed { i, p ->
                val a = angles.getValue(Prayer.entries[i]) * PI / 180
                p.place(
                    (cx + r * cos(a) - p.width / 2f).toInt(),
                    (cy + r * sin(a) - p.height / 2f).toInt(),
                )
            }
        }
    }
}

@Composable
private fun description(state: UiState, prayer: Prayer): String {
    val formats = LocalFormats.current
    return stringResource(
        R.string.prayer_description,
        stringResource(prayer.label),
        formats.time(state.todayTimes[prayer].start),
        stringResource(state.entry(state.today, prayer)?.status.label),
        formats.number(state.streaks[prayer] ?: 0),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Node(state: UiState, prayer: Prayer, size: Dp, onTap: (Prayer) -> Unit, onHold: (Prayer) -> Unit) {
    val formats = LocalFormats.current
    val scheme = MaterialTheme.colorScheme
    val status = state.entry(state.today, prayer)?.status
    val window = state.todayTimes[prayer]
    val open = state.now >= window.start && state.now < window.end
    val background = when (status) {
        Status.ON_TIME -> scheme.primary
        Status.LATE -> scheme.secondaryContainer
        else -> scheme.surfaceContainerHigh
    }
    val ink = when (status) {
        Status.ON_TIME -> scheme.onPrimary
        Status.LATE -> scheme.onSecondaryContainer
        Status.MISSED -> scheme.error
        else -> scheme.onSurface
    }
    val border: Color = when {
        status == Status.MISSED -> scheme.error
        status == null && open -> scheme.secondary
        else -> scheme.outlineVariant
    }
    val text = description(state, prayer)
    Column(
        Modifier.size(size).clip(CircleShape).background(background)
            .border(if (status == null && open) 3.dp else 1.5.dp, border, CircleShape)
            .combinedClickable(onLongClick = { onHold(prayer) }) { onTap(prayer) }
            .clearAndSetSemantics {
                contentDescription = text
                traversalIndex = prayer.ordinal.toFloat()
                onClick { onTap(prayer); true }
                onLongClick { onHold(prayer); true }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (status != null) Icon(status.icon, null, Modifier.size(18.dp), tint = ink)
        Text(
            stringResource(prayer.label), color = ink, fontSize = 15.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
        Text(formats.shortTime(window.start), color = ink, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1)
        Text(
            stringResource(R.string.streak_short, formats.number(state.streaks[prayer] ?: 0)),
            color = ink, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1,
        )
    }
}

/** Used instead of the circle on very small screens and with very large text. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PrayerList(state: UiState, onTap: (Prayer) -> Unit, onHold: (Prayer) -> Unit) {
    val formats = LocalFormats.current
    Section {
        val (next, at) = state.next
        Text(
            stringResource(next.label) + " " +
                stringResource(R.string.in_time, formats.duration(Duration.between(state.now, at))),
            Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium,
        )
        Prayer.entries.forEach { prayer ->
            HorizontalDivider()
            val status = state.entry(state.today, prayer)?.status
            val text = description(state, prayer)
            Row(
                Modifier.fillMaxWidth()
                    .combinedClickable(onLongClick = { onHold(prayer) }) { onTap(prayer) }
                    .clearAndSetSemantics {
                        contentDescription = text
                        onClick { onTap(prayer); true }
                        onLongClick { onHold(prayer); true }
                    }
                    .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(prayer.label), style = MaterialTheme.typography.bodyLarge)
                    Subtle(
                        formats.time(state.todayTimes[prayer].start) + "  " +
                            stringResource(R.string.streak_short, formats.number(state.streaks[prayer] ?: 0)),
                    )
                }
                if (status != null) StatusIcon(status)
                else Box(Modifier.size(20.dp).border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape))
            }
        }
    }
}
