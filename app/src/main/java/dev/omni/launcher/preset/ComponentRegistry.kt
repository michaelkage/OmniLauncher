package dev.omni.launcher.preset

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import dev.omni.launcher.apps.WeatherLocation
import dev.omni.launcher.apps.WeatherRefreshWorker
import dev.omni.launcher.apps.WeatherService
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.omni.launcher.apps.AppIconCache
import dev.omni.launcher.apps.LaunchableApp
import dev.omni.launcher.apps.AppUsageSignal
import dev.omni.launcher.apps.UsageIntelligence
import dev.omni.launcher.apps.AdaptiveTileSize
import dev.omni.launcher.apps.CurrencyRates
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private typealias ComponentRenderer = @Composable (LayoutComponent, List<LaunchableApp>, Map<String, AppUsageSignal>) -> Unit

object ComponentRegistry {
    private val renderers: Map<String, ComponentRenderer> = mapOf(
        "clock_widget" to { component, _, _ -> ClockRenderer(component) },
        "date_widget" to { _, _, _ -> DateRenderer() },
        "weather_widget" to { _, _, _ -> WeatherRenderer() },
        "currency_widget" to { _, _, _ -> CurrencyRenderer() },
        "expense_widget" to { _, _, _ -> ExpenseRenderer() },
        "search_widget" to { _, _, _ -> SearchRenderer() },
        "app_list_container" to { component, apps, _ -> ListRenderer(component, apps) },
        "list" to { component, apps, _ -> ListRenderer(component, apps) },
        "grid" to { component, apps, usage -> GridRenderer(component, apps, usage) },
        "dock" to { component, apps, _ -> DockRenderer(component, apps) },
        "stack" to { component, apps, usage -> StackRenderer(component, apps, usage) }
    )

    val registeredTypes: Set<String> get() = renderers.keys

    @Composable
    fun Render(component: LayoutComponent, apps: List<LaunchableApp>, usage: Map<String, AppUsageSignal> = emptyMap()) {
        val renderer = renderers[component.type]
        if (renderer == null) {
            Text("Unsupported component: ${component.type}", color = MaterialTheme.colorScheme.error)
        } else {
            renderer(component, apps, usage)
        }
    }
}

@Composable
private fun ClockRenderer(component: LayoutComponent) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1_000)
        }
    }
    val pattern = if (component.style in setOf("minimal_text_24h", "digital_24h", "editorial_24h")) {
        "HH:mm"
    } else {
        "h:mm a"
    }
    val digital = component.style == "digital_24h"
    val editorial = component.style == "editorial_24h"
    Text(
        text = now.format(DateTimeFormatter.ofPattern(pattern)),
        modifier = Modifier.clickable { LauncherActionRegistry.perform(context, "open_alarms") },
        fontSize = when {
            digital -> 42.sp
            editorial -> 56.sp
            else -> 48.sp
        },
        fontWeight = when {
            digital -> FontWeight.SemiBold
            editorial -> FontWeight.ExtraLight
            else -> FontWeight.Light
        },
        fontFamily = if (digital) FontFamily.Monospace else FontFamily.Default,
        letterSpacing = if (digital) 2.sp else 0.sp,
        color = MaterialTheme.colorScheme.onBackground
    )
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun DateRenderer() {
    val context = LocalContext.current
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            today = LocalDate.now()
            delay(60_000)
        }
    }
    Text(
        text = today.format(DateTimeFormatter.ofPattern("EEEE, MMMM d")),
        modifier = Modifier.clickable { LauncherActionRegistry.perform(context, "open_calendar") },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun CurrencyRenderer() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(WeatherRefreshWorker.PREFS, android.content.Context.MODE_PRIVATE) }
    var rates by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var updatedAt by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        WeatherRefreshWorker.schedule(context)
        while (true) {
            val raw = prefs.getString(WeatherRefreshWorker.KEY_CURRENCY_RATES, null)
            rates = runCatching {
                if (raw.isNullOrBlank()) emptyMap() else kotlinx.serialization.json.Json.parseToJsonElement(raw).jsonObject.mapValues { it.value.jsonPrimitive.content.toDouble() }
            }.getOrDefault(emptyMap())
            updatedAt = prefs.getLong(WeatherRefreshWorker.KEY_CURRENCY_UPDATED, 0L)
            delay(30_000L)
        }
    }
    Card(modifier = Modifier.fillMaxWidth().clickable {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=1+USD+to+NGN")))
    }) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("USD exchange rates", style = MaterialTheme.typography.titleMedium)
            if (rates.isEmpty()) Text("Rates loading · tap for converter", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    rates.forEach { (code, rate) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(code, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(java.text.NumberFormat.getNumberInstance().format(rate), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text("1 USD · background refresh · " + if (updatedAt > 0L) java.text.DateFormat.getTimeInstance().format(java.util.Date(updatedAt)) else "waiting",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WeatherRenderer() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(WeatherRefreshWorker.PREFS, android.content.Context.MODE_PRIVATE) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var chooserOpen by remember { mutableStateOf(false) }
    var consentDialog by remember { mutableStateOf(false) }
    var cityDialog by remember { mutableStateOf(false) }
    var cityQuery by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Choose a city or enable device location") }
    var temperature by remember { mutableStateOf(prefs.getString(WeatherRefreshWorker.KEY_WEATHER_TEMP, null)) }
    var description by remember { mutableStateOf(prefs.getString(WeatherRefreshWorker.KEY_WEATHER_CODE, null)) }
    var cityName by remember { mutableStateOf(prefs.getString(WeatherRefreshWorker.KEY_CITY, null)) }
    var updatedAt by remember { mutableStateOf(prefs.getLong(WeatherRefreshWorker.KEY_WEATHER_UPDATED, 0L)) }
    var busy by remember { mutableStateOf(false) }

    fun enableDeviceLocation() {
        if (!WeatherLocation.hasPermission(context)) { consentDialog = true; return }
        scope.launch {
            busy = true
            val fixed = withContext(Dispatchers.IO) { runCatching { withTimeout(15_000L) { WeatherLocation.refreshCurrentLocation(context) } }.getOrDefault(false) }
            if (fixed) {
                prefs.edit().putBoolean("location_consent", true).remove(WeatherRefreshWorker.KEY_CITY).apply()
                cityName = null
                WeatherRefreshWorker.schedule(context)
                val lat = prefs.getString(WeatherRefreshWorker.KEY_LAT, null)?.toDoubleOrNull()
                val lon = prefs.getString(WeatherRefreshWorker.KEY_LON, null)?.toDoubleOrNull()
                if (lat != null && lon != null) {
                    val weather = withContext(Dispatchers.IO) { runCatching { WeatherService.fetch(lat, lon) } }
                    weather.onSuccess {
                        temperature = it.temperatureC.toString(); description = it.description
                        updatedAt = System.currentTimeMillis()
                        prefs.edit().putString(WeatherRefreshWorker.KEY_WEATHER_TEMP, temperature)
                            .putString(WeatherRefreshWorker.KEY_WEATHER_CODE, description)
                            .putLong(WeatherRefreshWorker.KEY_WEATHER_UPDATED, updatedAt).apply()
                        status = "Using device location"
                    }.onFailure { status = "Location saved · weather refresh failed" }
                }
            } else { status = "Couldn't get a fresh fix · choose a city"; cityDialog = true }
            busy = false
        }
    }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            prefs.edit().putBoolean("location_consent", true).apply()
            enableDeviceLocation()
        } else status = "Permission denied · choose a city instead"
    }

    LaunchedEffect(Unit) {
        val lat = prefs.getString(WeatherRefreshWorker.KEY_LAT, null)?.toDoubleOrNull()
        val lon = prefs.getString(WeatherRefreshWorker.KEY_LON, null)?.toDoubleOrNull()
        if (lat != null && lon != null) WeatherRefreshWorker.schedule(context)
        while (true) {
            temperature = prefs.getString(WeatherRefreshWorker.KEY_WEATHER_TEMP, null)
            description = prefs.getString(WeatherRefreshWorker.KEY_WEATHER_CODE, null)
            cityName = prefs.getString(WeatherRefreshWorker.KEY_CITY, null)
            updatedAt = prefs.getLong(WeatherRefreshWorker.KEY_WEATHER_UPDATED, 0L)
            delay(30_000L)
        }
    }

    Card(modifier = Modifier.fillMaxWidth().clickable { chooserOpen = true }) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Weather", style = MaterialTheme.typography.titleMedium)
                androidx.compose.material3.TextButton(onClick = { chooserOpen = true }) { Text("Change") }
            }
            if (temperature != null && description != null) {
                Text("${temperature!!.toDoubleOrNull()?.let { "%.0f".format(it) } ?: temperature}°C · $description",
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text((cityName ?: "Device location") + " · " +
                    if (updatedAt > 0L) "Updated ${java.text.DateFormat.getTimeInstance().format(java.util.Date(updatedAt))}" else status,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else Text(if (busy) "Refreshing…" else status, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (chooserOpen) androidx.compose.material3.AlertDialog(
        onDismissRequest = { chooserOpen = false }, title = { Text("Weather location") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Choose a city manually or use your device location.")
            androidx.compose.material3.TextButton(onClick = { chooserOpen = false; cityDialog = true }) { Text("Enter a city") }
            androidx.compose.material3.TextButton(onClick = {
                chooserOpen = false
                if (WeatherLocation.hasPermission(context)) enableDeviceLocation() else consentDialog = true
            }) { Text("Use device location") }
            androidx.compose.material3.TextButton(onClick = {
                chooserOpen = false
                prefs.edit().remove(WeatherRefreshWorker.KEY_LAT).remove(WeatherRefreshWorker.KEY_LON)
                    .remove(WeatherRefreshWorker.KEY_CITY).putBoolean("location_consent", false).apply()
                cityName = null; temperature = null; description = null
                status = "Weather location disabled"
            }) { Text("Turn off weather location") }
        } },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { chooserOpen = false }) { Text("Done") } }
    )

    if (consentDialog) androidx.compose.material3.AlertDialog(
        onDismissRequest = { consentDialog = false }, title = { Text("Allow device location?") },
        text = { Text("Omni uses approximate or precise location only to request local weather from Open-Meteo. Coordinates are stored on this device for hourly refresh. No background location permission is requested. You can use a city instead.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            consentDialog = false
            locationPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        }) { Text("Allow location") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { consentDialog = false }) { Text("Not now") } }
    )

    if (cityDialog) androidx.compose.material3.AlertDialog(
        onDismissRequest = { cityDialog = false }, title = { Text("Set weather city") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Search by city name. The selected city coordinates are saved on this device.")
            OutlinedTextField(value = cityQuery, onValueChange = { cityQuery = it.take(80) }, label = { Text("City") }, singleLine = true)
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } },
        confirmButton = { androidx.compose.material3.TextButton(enabled = cityQuery.trim().length >= 2 && !busy, onClick = {
            scope.launch {
                busy = true; status = "Finding city…"
                val result = withContext(Dispatchers.IO) { runCatching {
                    val city = WeatherService.geocode(cityQuery)
                    city to WeatherService.fetch(city.latitude, city.longitude)
                } }
                result.onSuccess { (city, weather) ->
                    WeatherLocation.saveCity(context, city)
                    prefs.edit().putBoolean("location_consent", false).apply()
                    cityName = listOf(city.name, city.country).filter { it.isNotBlank() }.joinToString(", ")
                    temperature = weather.temperatureC.toString(); description = weather.description
                    updatedAt = System.currentTimeMillis()
                    prefs.edit().putString(WeatherRefreshWorker.KEY_WEATHER_TEMP, temperature)
                        .putString(WeatherRefreshWorker.KEY_WEATHER_CODE, description)
                        .putLong(WeatherRefreshWorker.KEY_WEATHER_UPDATED, updatedAt).apply()
                    WeatherRefreshWorker.schedule(context); status = "Using $cityName"; cityDialog = false
                }.onFailure { status = it.message ?: "City not found · try another spelling" }
                busy = false
            }
        }) { Text(if (busy) "Searching…" else "Save city") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { cityDialog = false }) { Text("Cancel") } }
    )
}

@Composable
private fun SearchRenderer() {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    fun search() {
        val term = query.trim()
        if (term.isNotEmpty()) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + android.net.Uri.encode(term)))
            context.startActivity(intent)
        }
    }
    androidx.compose.material3.OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text("Search Google") },
        trailingIcon = {
            androidx.compose.material3.TextButton(onClick = { search() }, enabled = query.isNotBlank()) {
                Text("Search")
            }
        }
    )
}

@Composable
private fun ExpenseRenderer() {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("omni_expenses", android.content.Context.MODE_PRIVATE) }
    val month = remember { java.time.YearMonth.now().toString() }
    var entries by remember(month) {
        mutableStateOf(runCatching {
            val raw = preferences.getString("entries_$month", "[]") ?: "[]"
            val array = JSONArray(raw)
            List(array.length()) { index -> array.getJSONObject(index) }
        }.getOrDefault(emptyList()))
    }
    var dialogOpen by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val total = entries.sumOf { it.optDouble("amount", 0.0) }
    Card(modifier = Modifier.fillMaxWidth().clickable { dialogOpen = true }) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Expenses · $month", style = MaterialTheme.typography.titleMedium)
            Text(java.text.NumberFormat.getCurrencyInstance(java.util.Locale("en", "NG")).format(total),
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("${entries.size} logged · tap to add an expense", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            entries.takeLast(3).asReversed().forEach { entry ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(entry.optString("note", "Expense"), maxLines = 1, modifier = Modifier.weight(1f))
                    Text(java.text.NumberFormat.getCurrencyInstance(java.util.Locale("en", "NG"))
                        .format(entry.optDouble("amount", 0.0)))
                }
            }
        }
    }
    if (dialogOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { dialogOpen = false },
            title = { Text("Log an expense") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedTextField(
                        value = amount, onValueChange = { amount = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) },
                        label = { Text("Amount (NGN)") }, singleLine = true
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = note, onValueChange = { note = it.take(48) },
                        label = { Text("What was it for?") }, singleLine = true
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    val value = amount.toDoubleOrNull()
                    if (value != null && value > 0.0 && value.isFinite()) {
                        val next = JSONArray()
                        entries.forEach { next.put(it) }
                        next.put(JSONObject().put("amount", value).put("note", note.ifBlank { "Expense" })
                            .put("created_at", System.currentTimeMillis()))
                        preferences.edit().putString("entries_$month", next.toString()).apply()
                        entries = List(next.length()) { index -> next.getJSONObject(index) }
                        amount = ""
                        note = ""
                        dialogOpen = false
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { dialogOpen = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ListRenderer(component: LayoutComponent, apps: List<LaunchableApp>) {
    var query by remember { mutableStateOf("") }
    val visible = remember(apps, component.filter, component.maxVisibleItems, query) {
        filteredApps(component, apps, query)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (component.showSearch) {
            AppSearchField(query = query, onQueryChange = { query = it })
        }
        if (visible.isEmpty()) {
            Text("No apps found", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(component.spacing.dp)
            ) {
                items(visible, key = { it.packageName + "/" + it.activityName }) { app ->
                    AppRow(app, component.showLabels)
                }
            }
        }
    }
}

@Composable
private fun GridRenderer(component: LayoutComponent, apps: List<LaunchableApp>, usage: Map<String, AppUsageSignal>) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, component.filter, component.maxVisibleItems, query) {
        filteredApps(component, apps, query)
    }
    val rankedApps = remember(filtered, usage) {
        if (usage.isEmpty()) emptyList() else UsageIntelligence.rank(filtered, usage)
    }
    val visible = remember(filtered, rankedApps, usage.isEmpty(), component.behavior) {
        if (usage.isEmpty() || component.behavior == "alphabetical") filtered
        else rankedApps.map { it.app }
    }
    val adaptiveTiles = remember(rankedApps) {
        rankedApps.associate { it.app.packageName to it.tileSize }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (component.showSearch) {
            AppSearchField(query = query, onQueryChange = { query = it })
        }
        if (visible.isEmpty()) {
            Text("No apps found", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(component.columns.coerceIn(1, 8)),
                modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(component.spacing.dp),
                horizontalArrangement = Arrangement.spacedBy(component.spacing.dp)
            ) {
                gridItems(
                    visible,
                    key = { it.packageName + "/" + it.activityName },
                    span = { app ->
                        if (adaptiveTiles[app.packageName] == AdaptiveTileSize.SMALL) GridItemSpan(1)
                        else GridItemSpan(minOf(2, component.columns.coerceIn(1, 8)))
                    }
                ) { app ->
                    AppTile(app, component.showLabels, adaptiveTiles[app.packageName] ?: AdaptiveTileSize.SMALL, usage[app.packageName])
                }
            }
        }
    }
}

@Composable
private fun DockRenderer(component: LayoutComponent, apps: List<LaunchableApp>) {
    val visible = remember(apps, component.filter, component.maxVisibleItems) {
        filteredApps(component, apps).take(component.maxVisibleItems ?: 5)
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(component.spacing.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        visible.forEach { app -> AppTile(app, component.showLabels, fillWidth = false) }
    }
}

@Composable
private fun StackRenderer(component: LayoutComponent, apps: List<LaunchableApp>, usage: Map<String, AppUsageSignal>) {
    Column(verticalArrangement = Arrangement.spacedBy(component.spacing.dp)) {
        if (component.children.isEmpty()) {
            Text("Empty stack", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            component.children.forEach { child ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        ComponentRegistry.Render(child, apps, usage)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(app: LaunchableApp, showLabel: Boolean) {
    val context = LocalContext.current
    val iconBitmap by produceState<ImageBitmap?>(null, app.icon) {
        value = withContext(Dispatchers.IO) { AppIconCache.bitmap(app.icon) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.componentName)) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconBitmap != null) {
            androidx.compose.foundation.Image(
                bitmap = iconBitmap!!,
                contentDescription = if (showLabel) null else app.label,
                modifier = Modifier.size(40.dp)
            )
        } else {
            Spacer(Modifier.size(40.dp))
        }
        if (showLabel) {
            Text(
                app.label,
                modifier = Modifier.padding(start = 14.dp),
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

@Composable
private fun AppTile(app: LaunchableApp, showLabel: Boolean, tileSize: AdaptiveTileSize = AdaptiveTileSize.SMALL, usage: AppUsageSignal? = null, fillWidth: Boolean = true) {
    val context = LocalContext.current
    val iconBitmap by produceState<ImageBitmap?>(null, app.icon) {
        value = withContext(Dispatchers.IO) { AppIconCache.bitmap(app.icon) }
    }
    Column(
        modifier = Modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(64.dp))
            .heightIn(min = when (tileSize) {
                AdaptiveTileSize.LARGE -> 132.dp
                AdaptiveTileSize.MEDIUM -> 84.dp
                AdaptiveTileSize.SMALL -> 64.dp
            })
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(18.dp))
            .clickable(role = Role.Button) { context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.componentName)) }
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val iconSize = when (tileSize) {
            AdaptiveTileSize.LARGE -> 56.dp
            AdaptiveTileSize.MEDIUM -> 48.dp
            AdaptiveTileSize.SMALL -> 40.dp
        }
        if (iconBitmap != null) {
            androidx.compose.foundation.Image(
                bitmap = iconBitmap!!,
                contentDescription = if (showLabel) null else app.label,
                modifier = Modifier.size(iconSize)
            )
        } else {
            Spacer(Modifier.size(iconSize))
        }
        if (showLabel) {
            Text(
                app.label,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (tileSize == AdaptiveTileSize.LARGE && usage != null) {
            Text(
                formatUsageDuration(usage.foregroundMillis),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal fun formatUsageDuration(foregroundMillis: Long): String {
    val totalMinutes = foregroundMillis.coerceAtLeast(0L) / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
}

@Composable
private fun AppSearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text("Search apps") }
    )
}

internal fun matchesAppSearch(label: String, packageName: String, query: String): Boolean {
    val normalized = query.trim()
    return normalized.isEmpty() ||
        label.contains(normalized, ignoreCase = true) ||
        packageName.contains(normalized, ignoreCase = true)
}

private fun filteredApps(
    component: LayoutComponent,
    apps: List<LaunchableApp>,
    query: String = ""
): List<LaunchableApp> {
    val excluded = component.filter?.excludePackages.orEmpty().toSet()
    val filtered = apps.filterNot { it.packageName in excluded }
        .filter { matchesAppSearch(it.label, it.packageName, query) }
    val ordered = orderApps(filtered, component.behavior) { it.label }
    return component.maxVisibleItems?.let { ordered.take(it.coerceIn(1, 500)) } ?: ordered
}

internal fun <T> orderApps(
    apps: List<T>,
    behavior: String?,
    label: (T) -> String
): List<T> = if (behavior == "alphabetical") {
    apps.sortedBy { label(it).lowercase() }
} else {
    apps
}
