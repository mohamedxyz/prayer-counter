package io.github.mohamedxyz.prayercounter.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.mohamedxyz.prayercounter.R
import io.github.mohamedxyz.prayercounter.data.City
import io.github.mohamedxyz.prayercounter.data.LocationReader
import io.github.mohamedxyz.prayercounter.domain.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

@Composable
fun LocationPicker(model: AppViewModel, current: Place?, onPick: (Place) -> Unit) {
    val context = LocalContext.current
    val formats = LocalFormats.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var otherZone by remember { mutableStateOf(false) }

    val locate: () -> Unit = {
        scope.launch {
            busy = true
            failed = false
            otherZone = false
            val location = LocationReader.read(context)
            if (location == null) {
                failed = true
            } else {
                val city = withContext(Dispatchers.Default) {
                    model.cities.nearest(location.latitude, location.longitude)
                }
                // Two decimals is about a kilometre: plenty for prayer times.
                val lat = Math.round(location.latitude * 100) / 100.0
                val lon = Math.round(location.longitude * 100) / 100.0
                onPick(Place(lat, lon, city.label(formats.isArabic)))
            }
            busy = false
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) locate() else failed = true
    }
    val results by produceState(emptyList<City>(), query) {
        value = withContext(Dispatchers.Default) { model.cities.search(query) }
    }

    Column {
        if (current != null) {
            Text(
                stringResource(R.string.location_current, current.name),
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Button(
            onClick = {
                val has = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
                if (has == PackageManager.PERMISSION_GRANTED) locate()
                else permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            },
            enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text(stringResource(if (busy) R.string.locating else R.string.use_my_location)) }
        if (failed) Subtle(stringResource(R.string.location_failed), Modifier.padding(top = 8.dp))
        OutlinedTextField(
            query, { query = it }, label = { Text(stringResource(R.string.search_city)) },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
        )
        if (query.isNotBlank() && results.isEmpty()) Subtle(stringResource(R.string.no_city))
        if (otherZone) {
            Text(stringResource(R.string.other_time_zone), color = MaterialTheme.colorScheme.error)
        }
        results.take(8).forEach { city ->
            ClickRow(
                city.label(formats.isArabic),
                city.countryName(LocalConfiguration.current.locales[0]),
            ) {
                otherZone = isOtherZone(city)
                query = ""
                onPick(city.toPlace(formats.isArabic))
            }
        }
    }
}

/** Prayer times are shown on the phone's clock, which looks wrong for a city in another zone. */
private fun isOtherZone(city: City): Boolean = try {
    val now = Instant.now()
    ZoneId.of(city.timeZone).rules.getOffset(now) != ZoneId.systemDefault().rules.getOffset(now)
} catch (_: java.time.DateTimeException) {
    false
}
