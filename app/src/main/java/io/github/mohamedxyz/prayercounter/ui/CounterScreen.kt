package io.github.mohamedxyz.prayercounter.ui

import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.data.SensorMode
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.QadaKey
import io.github.mohamedxyz.prayercounter.sensor.CounterState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CounterSetupScreen(model: AppViewModel, state: UiState, modifier: Modifier, onClose: () -> Unit) {
    val open = Prayer.entries.filter { state.canLog(state.today, it) }
    var prayer by rememberSaveable {
        mutableStateOf(open.firstOrNull { state.entry(state.today, it) == null } ?: open.lastOrNull() ?: Prayer.FAJR)
    }
    var makeUp by rememberSaveable { mutableStateOf(false) }
    var shortened by rememberSaveable { mutableStateOf(state.settings.travelling) }
    val key = QadaKey(prayer, shortened && prayer.canShorten)
    val owed = state.owed[key] ?: 0

    Column(modifier) {
        Header(stringResource(R.string.counter_title), onBack = onClose)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Section(stringResource(R.string.which_prayer)) {
                FlowRow(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Prayer.entries.forEach {
                        FilterChip(
                            selected = prayer == it, onClick = { prayer = it },
                            enabled = makeUp || it in open,
                            label = { Text(stringResource(it.label)) },
                        )
                    }
                }
                if (prayer.canShorten) {
                    SwitchRow(stringResource(R.string.shortened), shortened) { shortened = it }
                }
                if (state.owedTotal > 0) {
                    SwitchRow(
                        stringResource(R.string.count_as_make_up), makeUp,
                        stringResource(R.string.count_as_make_up_hint, LocalFormats.current.number(owed)),
                    ) {
                        makeUp = it
                        if (!it && prayer !in open) prayer = open.lastOrNull() ?: Prayer.FAJR
                    }
                }
            }
            SensorCard(model, state.settings.sensorMode)
            Section(stringResource(R.string.how_to_place)) {
                Text(stringResource(R.string.place_phone), Modifier.padding(16.dp))
            }
        }
        Button(
            onClick = {
                onClose()
                model.startCounter(
                    if (makeUp) CounterTarget.MakeUp(key) else CounterTarget.Daily(prayer), shortened,
                )
            },
            enabled = !makeUp || owed > 0,
            modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 56.dp),
        ) { Text(stringResource(R.string.start), fontSize = 18.sp) }
    }
}

private val Ink = Color(0xFF050706)
private val Faint = Color(0xFF8C8266)

/** Deliberately plain: one number, and a dot for each sajda. */
@Composable
fun CounterScreen(model: AppViewModel, counter: CounterState) {
    val formats = LocalFormats.current
    val session = model.session
    var confirmExit by remember { mutableStateOf(false) }
    KeepScreenOnAndDim(dim = counter.getReady == 0)
    BackHandler { confirmExit = true }

    val tapMode = counter.mode == SensorMode.TAP
    Box(
        Modifier.fillMaxSize().background(Ink).testTag("counter")
            .then(
                if (tapMode) Modifier.clickable(
                    remember { MutableInteractionSource() }, null,
                    onClickLabel = stringResource(R.string.count_sajda), onClick = model.counter::tap,
                ) else Modifier,
            )
            .safeDrawingPadding().padding(24.dp),
    ) {
        Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            val prayer = when (val t = session?.target) {
                is CounterTarget.Daily -> t.prayer
                is CounterTarget.MakeUp -> t.key.prayer
                null -> null
            }
            if (prayer != null) Text(stringResource(prayer.label), color = Faint, fontSize = 20.sp)
            if (tapMode) Text(stringResource(R.string.tap_mode_hint), color = Faint, textAlign = TextAlign.Center)
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            if (counter.getReady > 0) {
                Text(
                    stringResource(R.string.put_phone_down), color = Gold, fontSize = 24.sp,
                    textAlign = TextAlign.Center, lineHeight = 32.sp,
                )
                Text(formats.number(counter.getReady), color = Gold, fontSize = 96.sp)
            } else {
                Text(
                    formats.number(counter.count.rakah), color = Gold, fontSize = 220.sp,
                    fontWeight = FontWeight.Light, lineHeight = 230.sp,
                )
                Text(
                    when {
                        counter.count.finished -> stringResource(R.string.all_counted)
                        counter.count.isFinal -> stringResource(R.string.final_rakah)
                        else -> stringResource(R.string.of_total, formats.number(counter.count.target))
                    },
                    color = if (counter.count.isFinal) Gold else Faint, fontSize = 22.sp,
                )
                Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    repeat(2) { i ->
                        val done = i < counter.count.sajdasInRakah
                        val active = counter.inSajda && i == counter.count.sajdasInRakah
                        Box(
                            Modifier.size(20.dp).clip(CircleShape)
                                .background(if (done) Gold else if (active) Faint else Color(0xFF2A2820)),
                        )
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            if (counter.getReady == 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    FaintButton(stringResource(R.string.minus_sajda, formats.number(1))) { model.counter.change(-1) }
                    FaintButton(stringResource(R.string.plus_sajda, formats.number(1))) { model.counter.change(+1) }
                }
            }
            if (counter.count.finished) {
                Button(
                    onClick = { model.finishCounter(save = true) },
                    Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 64.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color(0xFF2A1F00)),
                ) { Text(stringResource(R.string.log_it), fontSize = 20.sp) }
            } else {
                FaintButton(stringResource(R.string.end_prayer), Modifier.fillMaxWidth()) { confirmExit = true }
            }
        }
    }
    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text(stringResource(R.string.end_title)) },
            text = { Text(stringResource(R.string.end_text)) },
            confirmButton = {
                TextButton(onClick = { model.finishCounter(save = true) }) { Text(stringResource(R.string.end_log)) }
            },
            dismissButton = {
                TextButton(onClick = { model.finishCounter(save = false) }) { Text(stringResource(R.string.end_discard)) }
            },
        )
    }
}

@Composable
private fun FaintButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TextButton(onClick, modifier.heightIn(min = 56.dp)) { Text(text, color = Faint, fontSize = 17.sp) }
}

/** Also locks rotation, since a phone lying flat can flip at any moment. */
@Composable
private fun KeepScreenOnAndDim(dim: Boolean) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity) {
        val window = activity.window
        val rotation = activity.requestedOrientation
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        onDispose {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity.requestedOrientation = rotation
        }
    }
    DisposableEffect(activity, dim) {
        val window = activity.window
        if (dim) window.attributes = window.attributes.apply { screenBrightness = 0.15f }
        onDispose {
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
}
