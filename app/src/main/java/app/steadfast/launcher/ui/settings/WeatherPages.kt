package app.steadfast.launcher.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.steadfast.launcher.AppViewModel
import app.steadfast.launcher.ChooserTarget
import app.steadfast.launcher.slot
import app.steadfast.launcher.data.WeatherParsing
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.AqiScale
import app.steadfast.launcher.model.GeoPlace
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.WeatherSource
import app.steadfast.launcher.data.Fuzzy
import app.steadfast.launcher.ui.components.ChoiceChips
import app.steadfast.launcher.ui.components.PageScaffold
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.SectionLabel
import app.steadfast.launcher.ui.components.SettingRow
import app.steadfast.launcher.ui.components.ToggleRow
import app.steadfast.launcher.ui.components.pressable
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun WeatherPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val w = s.weather
    val snap by vm.weather.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<GeoPlace>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf(false) }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.useMyLocation() else vm.weatherError = "Location permission was not granted. You can still search for a city."
    }

    val focus = androidx.compose.ui.platform.LocalFocusManager.current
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

    PageScaffold("Weather", onBack = { vm.pop() }) {
        Text(
            "Shows the temperature and air quality under your clock. Data comes from Open-Meteo, with no account or key. Your place is only sent to Open-Meteo when it refreshes.",
            color = p.textDim, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        SectionLabel("Show")
        ToggleRow("Weather and air quality", if (w.enabled && !w.hasPlace) "Choose a place below to start" else null, w.enabled) { on ->
            vm.updateWeather { it.copy(enabled = on) }
            if (on) vm.refreshWeather(force = true)
        }

        SectionLabel("Place")
        SettingRow(
            if (w.hasPlace) w.place else "No place chosen",
            if (w.hasPlace) (if (w.source == WeatherSource.GPS) "From your location" else "From city search") else "Search for a city, or use your location.",
        )
        Row(Modifier.padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicTextField(
                query, { query = it.replace("\n", "") }, singleLine = true,
                textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 18.sp), cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }),
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(p.text.copy(alpha = 0.07f)).padding(horizontal = 16.dp, vertical = 14.dp),
                decorationBox = { inner -> if (query.isEmpty()) Text("Search for a city", color = p.textDim, fontSize = 18.sp); inner() },
            )
            PillButton("Search", ::search, enabled = query.trim().length >= 2 && !searching)
        }
        if (searching) Text("Searching…", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        if (searchError) Text("Couldn't reach the search service. Check your connection.", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        results?.let { list ->
            if (list.isEmpty() && !searching && !searchError) Text("No matching places.", color = p.textDim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            list.forEach { place ->
                SettingRow(place.name, place.detail.ifBlank { null }, onClick = { vm.choosePlace(place); results = null; query = "" }) {
                    SIcon(SIcons.Check, p.textDim, size = 18.dp)
                }
            }
        }
        Box(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
            PillButton(
                "Use my location",
                onClick = { if (vm.hasLocationPermission()) vm.useMyLocation() else locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
                filled = false,
            )
        }

        SectionLabel("Units")
        ChoiceChips(listOf(false to "Celsius", true to "Fahrenheit"), w.fahrenheit, { f -> vm.updateWeather { it.copy(fahrenheit = f) } })
        ChoiceChips(listOf(AqiScale.US to "US AQI", AqiScale.EU to "European AQI"), w.aqiScale, { a -> vm.updateWeather { it.copy(aqiScale = a) } })

        if (w.enabled && w.hasPlace) {
            SectionLabel("Latest")
            val summary = WeatherParsing.summary(snap, w.fahrenheit, w.aqiScale)
            SettingRow(
                if (summary.isEmpty()) (if (vm.weatherBusy) "Loading…" else "Nothing yet") else summary,
                if (snap.fetchedAt > 0) "Updated ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(snap.fetchedAt))} · ${snap.place}" else null,
            )
            snap.highC?.let { hi ->
                SettingRow("Today", "High ${WeatherParsing.temp(hi, w.fahrenheit)}, low ${WeatherParsing.temp(snap.lowC, w.fahrenheit)}")
            }
            WeatherParsing.aqiValue(snap, w.aqiScale)?.let { v ->
                SettingRow("Air quality", "${WeatherParsing.aqiCategory(v, w.aqiScale)}${snap.pm25?.let { " · PM2.5 ${"%.0f".format(it)} µg/m³" } ?: ""}")
            }
            vm.weatherError?.let { Text(it, color = androidx.compose.ui.graphics.Color(0xFFFF6B6B), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }
            Box(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                PillButton(if (vm.weatherBusy) "Refreshing…" else "Refresh now", { vm.refreshWeather(force = true) }, filled = false, enabled = !vm.weatherBusy)
            }
        } else vm.weatherError?.let {
            Text(it, color = androidx.compose.ui.graphics.Color(0xFFFF6B6B), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        }

        Text(
            "Weather data by Open-Meteo.com, licensed CC BY 4.0.",
            color = p.textDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
        )
    }
}

/** Pick the app that opens from a shortcut or gesture. A new app only arrives after the 7 + 3 day wait. */
@Composable
fun AppChooserPage(vm: AppViewModel, s: Settings) {
    val p = LocalPalette.current
    val target = vm.chooserTarget
    val installed by vm.installed.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val current = vm.currentApp(s, target)
    val waiting = s.pending.firstOrNull { it.slot == target.slot() }
    val hasDefault = target == ChooserTarget.CLOCK || target == ChooserTarget.CALENDAR || target == ChooserTarget.WEATHER
    val shown = remember(installed, query) {
        if (query.isBlank()) installed else installed.mapNotNull { a -> Fuzzy.score(a.label, query).takeIf { it >= 0 }?.let { a to it } }.sortedByDescending { it.second }.map { it.first }
    }
    val title = when (target) {
        ChooserTarget.CLOCK -> "Clock app"
        ChooserTarget.CALENDAR -> "Calendar app"
        ChooserTarget.WEATHER -> "Weather app"
        else -> "Choose an app"
    }
    val defaultNote = when (target) {
        ChooserTarget.CLOCK -> "Opens your alarms"
        ChooserTarget.CALENDAR -> "Opens your calendar"
        else -> "Opens your weather app"
    }

    PageScaffold(title, onBack = { vm.pop() }, scroll = false) {
        if (waiting != null) {
            val now by rememberStampNow(vm)
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp)).background(p.text.copy(alpha = 0.07f)).padding(16.dp)) {
                Text("${waiting.app.label} is waiting", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                PendingControls(vm, waiting, now, Modifier.padding(top = 4.dp))
            }
        } else {
            Text(
                "A new app takes 7 days, then you confirm, then 3 more days. Switching back to the default is instant.",
                color = p.textDim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).clip(RoundedCornerShape(50)).background(p.text.copy(alpha = 0.08f)).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SIcon(SIcons.Search, tint = p.textDim, size = 20.dp)
            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                if (query.isEmpty()) Text("Filter apps", color = p.textDim, fontSize = 16.sp)
                BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(fontFamily = app.steadfast.launcher.ui.theme.LocalAppFont.current, color = p.text, fontSize = 16.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth())
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            if (hasDefault) item(key = "default") {
                ChooserRow("System default", defaultNote, current == null && waiting == null) { vm.setChosenApp(target, null) }
            }
            items(shown, key = { it.key }) { ref ->
                ChooserRow(ref.label, if (waiting?.app?.key == ref.key) "Waiting" else null, current?.key == ref.key) { vm.setChosenApp(target, ref) }
            }
        }
    }
}

@Composable
private fun ChooserRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.985f, onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 18.sp, maxLines = 1)
            if (subtitle != null) Text(subtitle, color = p.textDim, fontSize = 13.sp)
        }
        if (selected) SIcon(SIcons.Check, p.accent, size = 22.dp, strokeWidth = 2.4f)
    }
}
