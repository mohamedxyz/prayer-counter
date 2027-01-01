package io.github.mohamedxyz.prayercounter.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.data.SensorMode
import io.github.mohamedxyz.prayercounter.sensor.SensorTest
import io.github.mohamedxyz.prayercounter.sensor.SensorTestResult
import kotlinx.coroutines.launch

val SensorMode.label: Int
    get() = when (this) {
        SensorMode.PROXIMITY -> R.string.mode_proximity
        SensorMode.LIGHT -> R.string.mode_light
        SensorMode.TAP -> R.string.mode_tap
    }

/** Shows the detection mode in use, runs the sensor test, and allows a manual choice. */
@Composable
fun SensorCard(model: AppViewModel, mode: SensorMode?) {
    val context = LocalContext.current
    val formats = LocalFormats.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    var result by remember { mutableStateOf<SensorTestResult?>(null) }
    var choosing by remember { mutableStateOf(false) }

    Section(stringResource(R.string.sensor_title)) {
        Column(Modifier.padding(16.dp)) {
            val running = progress
            if (running != null) {
                Text(
                    stringResource(if (running.second) R.string.sensor_cover_now else R.string.sensor_wait),
                    style = MaterialTheme.typography.titleMedium,
                )
                Subtle(formats.number(running.first))
                LinearProgressIndicator({ 1f - running.first / 12f }, Modifier.fillMaxWidth().padding(top = 8.dp))
                return@Column
            }
            Text(
                if (mode == null) stringResource(R.string.sensor_untested)
                else stringResource(R.string.sensor_using, stringResource(mode.label)),
                style = MaterialTheme.typography.bodyLarge,
            )
            result?.let {
                Subtle(
                    stringResource(
                        R.string.sensor_result,
                        formats.number(it.proximityCovers), formats.number(it.lightCovers),
                    ),
                    Modifier.padding(top = 4.dp),
                )
                if (it.mode == SensorMode.TAP) Subtle(stringResource(R.string.sensor_tap_only), Modifier.padding(top = 4.dp))
            }
            Button(
                onClick = {
                    scope.launch {
                        try {
                            val r = SensorTest(context, model.counter.trace).run { left, cover -> progress = left to cover }
                            result = r
                            model.changeSettingsNow { it.copy(sensorMode = r.mode) }
                        } finally {
                            progress = null
                        }
                    }
                },
                Modifier.fillMaxWidth().padding(top = 12.dp),
            ) { Text(stringResource(R.string.sensor_run)) }
            TextButton(onClick = { choosing = true }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.sensor_choose))
            }
        }
    }
    if (choosing) {
        ChoiceDialog(
            stringResource(R.string.sensor_choose), SensorMode.entries, mode,
            { stringResource(it.label) }, { choosing = false },
        ) { picked -> model.changeSettingsNow { it.copy(sensorMode = picked) } }
    }
}
