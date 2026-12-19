package app.steadfast.launcher.ui.onboarding

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.data.WeatherParsing
import app.steadfast.launcher.model.GeoPlace
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.WeatherSource
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/**
 * Setup step: an optional weather and air-quality line under the clock. It says plainly that an outside service is used,
 * then lets the person search for a city or use their location. Skipping leaves it off.
 */
@Composable
fun WeatherStep(vm: AppViewModel, s: Settings, onContinue: () -> Unit) {
    val p = LocalPalette.current
    val look = LocalLook.current
    val w = s.weather
    val snap by vm.weather.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<GeoPlace>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf(false) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val chosen = w.enabled && w.hasPlace

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.useMyLocation() else vm.weatherError = "Location permission was not granted. You can still search for a city."
    }
    fun search() {
        if (query.trim().length < 2) return
        focus.clearFocus()
        searching = true; searchError = false
        scope.launch {
            val r = vm.searchPlaces(query)
            searching = false
            searchError = r == null
            results = r
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Show the weather?", color = p.text, fontSize = 36.sp, fontWeight = FontWeight.ExtraLight, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(
            "Optional. Shows the temperature and air quality under your clock.",
            color = p.textDim, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 36.dp),
        )
        Spacer(Modifier.height(12.dp))
        // The disclaimer: what leaves the phone, to whom, and how to stop it.
        Column(
            Modifier.padding(horizontal = 24.dp).clip(look.shape(16.dp)).background(p.text.copy(alpha = 0.07f)).padding(16.dp),
        ) {
            Text("This uses an outside service", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Steadfast asks Open-Meteo (open-meteo.com) for the weather. It receives your place, rounded to about 1 km, about every 30 minutes while you use the launcher, and whatever a network request normally reveals, such as your IP address. Searching for a city sends what you type. There is no account and nothing is sold. Air quality is a computer model, so treat it as an estimate. You can turn this off any time in Settings > Weather.",
                color = p.textDim, fontSize = 13.sp, lineHeight = 19.sp,
            )
        }
        Spacer(Modifier.height(16.dp))

        if (chosen) {
            // Only show a reading that belongs to this place; right after a change the old one is still stored.
            val summary = if (snap.lat == w.lat && snap.lon == w.lon) WeatherParsing.summary(snap, w.fahrenheit, w.aqiScale) else ""
            SettingRow(
                w.place,
                if (summary.isNotEmpty()) summary else if (vm.weatherBusy) "Loading…" else if (w.source == WeatherSource.GPS) "From your location" else "From city search",
            ) { SIcon(SIcons.Check, p.accent, size = 20.dp) }
        }

        Row(Modifier.padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicTextField(
                query, { query = it.replace("\n", "") }, singleLine = true,
                textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 17.sp), cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }),
                modifier = Modifier.weight(1f).clip(look.shape(16.dp)).background(p.text.copy(alpha = 0.07f)).padding(horizontal = 16.dp, vertical = 14.dp),
                decorationBox = { inner -> if (query.isEmpty()) Text("Search for a city", color = p.textDim, fontSize = 17.sp); inner() },
            )
            PillButton("Search", ::search, enabled = query.trim().length >= 2 && !searching, small = true)
        }
        if (searching) Text("Searching…", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
        if (searchError) Text("Couldn't reach the search service. Check your connection.", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
        results?.let { list ->
            if (list.isEmpty() && !searching && !searchError) Text("No matching places.", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
            list.forEach { place ->
                SettingRow(place.name, place.detail.ifBlank { null }, onClick = { vm.choosePlace(place); results = null; query = "" })
            }
        }
        Spacer(Modifier.height(6.dp))
        PillButton(
            "Use my location",
            onClick = { if (vm.hasLocationPermission()) vm.useMyLocation() else locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
            filled = false,
        )
        vm.weatherError?.let {
            Text(it, color = look.danger, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 36.dp, vertical = 8.dp))
        }
        Spacer(Modifier.height(14.dp))
        PillButton(if (chosen) "Continue" else "Skip", onClick = onContinue, filled = chosen)
        Text(
            "Weather data by Open-Meteo.com, CC BY 4.0.",
            color = p.textDim, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp, start = 36.dp, end = 36.dp),
        )
    }
}
