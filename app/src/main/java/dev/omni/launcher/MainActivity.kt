package dev.omni.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.core.content.ContextCompat
import dev.omni.launcher.access.AccessCapabilities
import dev.omni.launcher.access.AccessCapabilityProbe
import dev.omni.launcher.apps.AppCatalogue
import dev.omni.launcher.apps.LaunchableApp
import dev.omni.launcher.apps.AppUsageSignal
import dev.omni.launcher.apps.UsageIntelligence
import dev.omni.launcher.preset.ComponentRegistry
import dev.omni.launcher.preset.calculateDragTargetIndexFromCenters
import dev.omni.launcher.preset.PresetDocument
import dev.omni.launcher.preset.PresetRepository
import dev.omni.launcher.preset.appendComponent
import dev.omni.launcher.preset.componentsAtPath
import dev.omni.launcher.preset.updateComponentsAtPath
import dev.omni.launcher.preset.moveComponent
import dev.omni.launcher.preset.removeComponent
import dev.omni.launcher.theme.ThemePack
import dev.omni.launcher.theme.ThemePackRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appearance = getSharedPreferences("omni_launcher", Context.MODE_PRIVATE)
        setContent {
            var themeMode by remember { mutableStateOf(appearance.getString("theme_mode", "system") ?: "system") }
            var palette by remember { mutableStateOf(appearance.getString("theme_palette", "dynamic") ?: "dynamic") }
            var customThemePack by remember { mutableStateOf<ThemePack?>(null) }
            var customThemePackGeneration by remember { mutableStateOf(0) }
            LaunchedEffect(Unit) {
                val savedId = appearance.getString("custom_theme_pack_id", null)
                if (savedId != null) {
                    val requestGeneration = customThemePackGeneration
                    val restoredPack = withContext(Dispatchers.IO) {
                        runCatching { ThemePackRepository(this@MainActivity).load(savedId) }.getOrNull()
                    }
                    if (customThemePackGeneration == requestGeneration) {
                        customThemePack = restoredPack
                        if (restoredPack == null && palette == "custom") palette = "dynamic"
                    }
                }
            }
            OmniTheme(mode = themeMode, palette = palette, customPack = customThemePack) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    OmniHome(
                        themeMode = themeMode,
                        palette = palette,
                        customThemePack = customThemePack,
                        onCustomThemePackChange = { pack ->
                            customThemePackGeneration += 1
                            customThemePack = pack
                            appearance.edit().putString("custom_theme_pack_id", pack?.metadata?.id).apply()
                            if (pack != null) {
                                palette = "custom"
                                appearance.edit().putString("theme_palette", "custom").apply()
                            } else if (palette == "custom") {
                                palette = "dynamic"
                                appearance.edit().putString("theme_palette", "dynamic").apply()
                            }
                        },
                        onThemeModeChange = {
                            themeMode = it
                            appearance.edit().putString("theme_mode", it).apply()
                        },
                        onPaletteChange = {
                            palette = it
                            appearance.edit().putString("theme_palette", it).apply()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun OmniHome(
    themeMode: String,
    palette: String,
    customThemePack: ThemePack?,
    onCustomThemePackChange: (ThemePack?) -> Unit,
    onThemeModeChange: (String) -> Unit,
    onPaletteChange: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { PresetRepository(context) }
    val themePackRepository = remember { ThemePackRepository(context) }
    val preferences = remember { context.getSharedPreferences("omni_launcher", Context.MODE_PRIVATE) }
    var preset by remember { mutableStateOf<PresetDocument?>(null) }
    var selectedPresetId by remember { mutableStateOf(preferences.getString("active_preset", "minimal-wave") ?: "minimal-wave") }
    var savedPresetIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var savedPresetIndexGeneration by remember { mutableStateOf(0) }
    var presetLoadGeneration by remember { mutableStateOf(0) }
    var appCatalogueGeneration by remember { mutableStateOf(0) }
    var apps by remember { mutableStateOf<List<LaunchableApp>>(emptyList()) }
    var usageSignals by remember { mutableStateOf<Map<String, AppUsageSignal>>(emptyMap()) }
    var usageAccessEnabled by remember { mutableStateOf(false) }
    var adaptiveTilesEnabled by remember { mutableStateOf(preferences.getBoolean("adaptive_tiles_enabled", true)) }
    var pinnedPackages by remember { mutableStateOf(preferences.getStringSet("pinned_packages", mutableSetOf())?.toSet().orEmpty()) }
    var pinManagerOpen by remember { mutableStateOf(false) }
    var gestureSettingsOpen by remember { mutableStateOf(false) }
    var doubleTapAction by remember { mutableStateOf(preferences.getString("double_tap_action", "none") ?: "none") }
    var swipeLeftAction by remember { mutableStateOf(sanitizeGestureAction(preferences.getString("swipe_left_action", "none"))) }
    var swipeRightAction by remember { mutableStateOf(sanitizeGestureAction(preferences.getString("swipe_right_action", "none"))) }
    var swipeThresholdDp by remember { mutableStateOf(preferences.getFloat("swipe_threshold_dp", 72f).coerceIn(40f, 160f)) }
    var gestureFeedback by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var presetMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var accessDialogOpen by remember { mutableStateOf(false) }
    var appearanceDialogOpen by remember { mutableStateOf(false) }
    var themeManagerOpen by remember { mutableStateOf(false) }
    var installedThemePacks by remember { mutableStateOf<List<ThemePack>>(emptyList()) }
    var themePackBusy by remember { mutableStateOf(false) }
    var customizeDialogOpen by remember { mutableStateOf(false) }
    var layoutEditorOpen by remember { mutableStateOf(false) }
    var editorComponents by remember { mutableStateOf<List<dev.omni.launcher.preset.LayoutComponent>>(emptyList()) }
    var editorStackPath by remember { mutableStateOf<List<Int>>(emptyList()) }
    var draggingComponentIndex by remember { mutableStateOf<Int?>(null) }
    var dragTargetIndex by remember { mutableStateOf<Int?>(null) }
    var dragStartCenterPx by remember { mutableStateOf<Float?>(null) }
    var editorRowCenters by remember { mutableStateOf<Map<Int, Float>>(emptyMap()) }
    var addComponentMenuOpen by remember { mutableStateOf(false) }
    var customizeLabels by remember { mutableStateOf(true) }
    var customizeColumns by remember { mutableStateOf(4f) }
    var customizeMaxApps by remember { mutableStateOf(40f) }
    var accessStatus by remember { mutableStateOf<AccessCapabilities?>(null) }
    var accessChecking by remember { mutableStateOf(false) }
    var exportDocument by remember { mutableStateOf<PresetDocument?>(null) }
    var themePackToExport by remember { mutableStateOf<ThemePack?>(null) }

    LaunchedEffect(gestureFeedback) {
        if (gestureFeedback != null) {
            delay(1_400)
            gestureFeedback = null
        }
    }

    val effectiveUsageSignals = remember(usageSignals, pinnedPackages, apps) {
        val withPinned = usageSignals + pinnedPackages.associateWith { packageName ->
            usageSignals[packageName] ?: AppUsageSignal(packageName, 0L, 0L)
        }
        withPinned.mapValues { (packageName, signal) -> signal.copy(pinned = packageName in pinnedPackages) }
    }

    fun togglePinned(packageName: String) {
        val next = if (packageName in pinnedPackages) pinnedPackages - packageName else pinnedPackages + packageName
        pinnedPackages = next
        preferences.edit().putStringSet("pinned_packages", next).apply()
    }

    fun refreshApps() {
        val requestGeneration = appCatalogueGeneration + 1
        appCatalogueGeneration = requestGeneration
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { AppCatalogue(context).load() }
            }
            if (appCatalogueGeneration == requestGeneration) {
                result.onSuccess { apps = it }
                    .onFailure { error = "App catalogue: ${it.message ?: "refresh failed"}" }
            }
        }
    }

    fun refreshSavedPresetIds() {
        val requestGeneration = savedPresetIndexGeneration + 1
        savedPresetIndexGeneration = requestGeneration
        scope.launch {
            val result = withContext(Dispatchers.IO) { repository.savedPresetIds() }
            if (savedPresetIndexGeneration == requestGeneration) {
                savedPresetIds = result
            }
        }
    }

    fun selectPreset(selectionId: String) {
        val isSavedPreset = selectionId.startsWith("saved:")
        val presetId = if (isSavedPreset) selectionId.removePrefix("saved:") else selectionId
        val requestGeneration = presetLoadGeneration + 1
        presetLoadGeneration = requestGeneration
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    if (isSavedPreset) repository.loadSavedPreset(presetId)
                    else repository.loadBundledPreset(presetId)
                }
            }
            if (presetLoadGeneration == requestGeneration) {
                result.onSuccess {
                    preset = it
                    selectedPresetId = if (isSavedPreset) "saved:$presetId" else presetId
                    preferences.edit().putString("active_preset", selectedPresetId).apply()
                    error = null
                }.onFailure { error = it.message ?: "Preset could not be loaded" }
            }
        }
    }

    fun performGestureAction(configuredAction: String) {
        when (sanitizeGestureAction(configuredAction)) {
            "open_search" -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
            "open_settings" -> context.startActivity(Intent(Settings.ACTION_SETTINGS))
            "toggle_adaptive_tiles" -> {
                adaptiveTilesEnabled = !adaptiveTilesEnabled
                preferences.edit().putBoolean("adaptive_tiles_enabled", adaptiveTilesEnabled).apply()
            }
            "next_preset" -> {
                val choices = repository.bundledPresets
                if (choices.isNotEmpty()) {
                    val currentIndex = choices.indexOfFirst { it.id == selectedPresetId }.coerceAtLeast(-1)
                    selectPreset(choices[(currentIndex + 1) % choices.size].id)
                }
            }
        }
    }

    val usageAccessLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        scope.launch {
            val hasAccess = withContext(Dispatchers.IO) { UsageIntelligence.hasUsageAccess(context) }
            val snapshot = withContext(Dispatchers.IO) {
                if (hasAccess) UsageIntelligence.readToday(context) else emptyMap()
            }
            usageAccessEnabled = hasAccess
            usageSignals = snapshot
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("Could not open the selected archive.")
                        input.use { repository.importOmni(it) }
                    }
                }
                result.onSuccess { imported ->
                    presetLoadGeneration += 1
                    preset = imported
                    selectedPresetId = "saved:${imported.metadata.id}"
                    preferences.edit().putString("active_preset", selectedPresetId).apply()
                    savedPresetIds = withContext(Dispatchers.IO) { repository.savedPresetIds() }
                    error = null
                }.onFailure { error = "Import failed: ${it.message ?: "invalid archive"}" }
            }
        }
    }

    val themePackImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                themePackBusy = true
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("Could not open the selected theme pack.")
                        input.use { themePackRepository.import(it) }
                    }
                }
                result.onSuccess { pack ->
                    installedThemePacks = withContext(Dispatchers.IO) { themePackRepository.list().map { themePackRepository.load(it.id) } }
                    onCustomThemePackChange(pack)
                    error = "Imported theme: ${pack.metadata.name}."
                }.onFailure { error = "Theme import failed: ${it.message ?: "invalid theme pack"}" }
                themePackBusy = false            }
        }
    }

    val themePackExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val pack = themePackToExport
        themePackToExport = null
        if (uri != null && pack != null) {
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException("Could not create the theme file.")
                        output.use { themePackRepository.export(pack, it) }
                    }
                }
                result.onSuccess { error = "Exported theme: ${pack.metadata.name}." }
                    .onFailure { error = "Theme export failed: ${it.message ?: "could not write file"}" }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        val document = exportDocument
        exportDocument = null
        if (uri != null && document != null) {
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException("Could not create the destination file.")
                        repository.exportOmni(document, output)
                    }
                }
                result.onFailure { error = "Export failed: ${it.message ?: "could not write archive"}" }
                result.onSuccess { error = "Exported ${document.metadata.name}." }
            }
        }
    }

    LaunchedEffect(Unit) {
        // Do not let delayed startup restoration overwrite a preset selected by the user.
        val initialPresetGeneration = presetLoadGeneration
        val initialSelection = selectedPresetId
        val savedSelection = initialSelection.removePrefix("saved:")
        savedPresetIds = withContext(Dispatchers.IO) { repository.savedPresetIds() }
        val migrationDone = preferences.getBoolean("preset_selection_namespace_v1_migrated", false)
        val isLegacySavedSelection = !migrationDone &&
            !initialSelection.startsWith("saved:") &&
            initialSelection in savedPresetIds
        preferences.edit().putBoolean("preset_selection_namespace_v1_migrated", true).apply()
        if (presetLoadGeneration == initialPresetGeneration) {
            selectPreset(
                if (initialSelection.startsWith("saved:") || isLegacySavedSelection) "saved:$savedSelection"
                else initialSelection
            )
        }
        refreshApps()
        installedThemePacks = withContext(Dispatchers.IO) { runCatching { themePackRepository.list().map { themePackRepository.load(it.id) } }.getOrDefault(emptyList()) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            val snapshot = withContext(Dispatchers.IO) {
                if (UsageIntelligence.hasUsageAccess(context)) UsageIntelligence.readToday(context) else emptyMap()
            }
            usageAccessEnabled = snapshot.isNotEmpty() || withContext(Dispatchers.IO) {
                UsageIntelligence.hasUsageAccess(context)
            }
            usageSignals = snapshot
            delay(60L * 60L * 1_000L)
        }
    }

    DisposableEffect(context) {
        val packageFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                refreshApps()
            }
        }
        ContextCompat.registerReceiver(context, receiver, packageFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    "OMNI",
                    modifier = Modifier.pointerInput(doubleTapAction) {
                        detectTapGestures(onDoubleTap = {
                            when (doubleTapAction) {
                                "toggle_adaptive_tiles" -> {
                                    adaptiveTilesEnabled = !adaptiveTilesEnabled
                                    preferences.edit().putBoolean("adaptive_tiles_enabled", adaptiveTilesEnabled).apply()
                                }
                                "open_search" -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
                                "open_settings" -> context.startActivity(Intent(Settings.ACTION_SETTINGS))
                            }
                        })
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                Text(preset?.metadata?.name ?: "Loading preset…", style = MaterialTheme.typography.labelMedium)
            }
            Row {
                TextButton(onClick = { presetMenuOpen = true }) { Text("Presets") }
                DropdownMenu(expanded = presetMenuOpen, onDismissRequest = { presetMenuOpen = false }) {
                    repository.bundledPresets.forEach { choice ->
                        DropdownMenuItem(
                            text = { Text(choice.title) },
                            onClick = { presetMenuOpen = false; selectPreset(choice.id) }
                        )
                    }
                    savedPresetIds.forEach { id ->
                        DropdownMenuItem(
                            text = { Text("Saved: $id") },
                            onClick = { presetMenuOpen = false; selectPreset("saved:$id") }
                        )
                    }
                }
                TextButton(onClick = { moreMenuOpen = true }) { Text("More") }
                DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Import preset") },
                        onClick = { moreMenuOpen = false; importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }
                    )
                    DropdownMenuItem(
                        text = { Text("Export preset") },
                        enabled = preset != null,
                        onClick = {
                            moreMenuOpen = false
                            exportDocument = preset
                            exportLauncher.launch("${preset?.metadata?.id ?: "omni"}.omni")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Appearance") },
                        onClick = { moreMenuOpen = false; appearanceDialogOpen = true }
                    )
                    DropdownMenuItem(
                        text = { Text("Theme manager") },
                        onClick = {
                            moreMenuOpen = false
                            scope.launch {
                                installedThemePacks = withContext(Dispatchers.IO) { runCatching { themePackRepository.list().map { themePackRepository.load(it.id) } }.getOrDefault(emptyList()) }
                                themeManagerOpen = true
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Edit layout") },
                        enabled = preset != null,
                        onClick = {
                            moreMenuOpen = false
                            val current = preset
                            if (current != null) {
                                editorComponents = current.layout.components
                                editorStackPath = emptyList()
                                editorRowCenters = emptyMap()
                                layoutEditorOpen = true
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Customize") },
                        enabled = preset != null,
                        onClick = {
                            moreMenuOpen = false
                            val current = preset
                            if (current != null) {
                                val all = flattenComponents(current.layout.components)
                                customizeLabels = all.firstOrNull { it.type in setOf("grid", "list", "dock", "app_list_container") }?.showLabels ?: true
                                customizeColumns = (all.firstOrNull { it.type == "grid" }?.columns ?: 4).toFloat()
                                customizeMaxApps = (all.firstOrNull { it.type in setOf("grid", "list", "dock", "app_list_container") }?.maxVisibleItems ?: 40).toFloat()
                                customizeDialogOpen = true
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Adaptive app tiles · ${if (adaptiveTilesEnabled && usageAccessEnabled) "On" else "Off"}") },
                        onClick = {
                            adaptiveTilesEnabled = !adaptiveTilesEnabled
                            preferences.edit().putBoolean("adaptive_tiles_enabled", adaptiveTilesEnabled).apply()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Prioritise apps · ${pinnedPackages.size}") },
                        onClick = {
                            moreMenuOpen = false
                            pinManagerOpen = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (usageAccessEnabled) "Usage access settings" else "Grant usage access") },
                        onClick = {
                            moreMenuOpen = false
                            usageAccessLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Gestures") },
                        onClick = { moreMenuOpen = false; gestureSettingsOpen = true }
                    )
                    DropdownMenuItem(
                        text = { Text("Access capabilities") },
                        onClick = { moreMenuOpen = false; accessDialogOpen = true }
                    )
                }
            }
        }

        if (error != null) {
            Text(error!!, color = if (error!!.startsWith("Exported")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }

        val document = preset
        if (document == null) {
            Text("No valid preset is active. Choose another preset or inspect the validation error.")
        } else {
            if (gestureFeedback != null) {
                Text(
                    text = gestureFeedback!!,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().pointerInput(swipeLeftAction, swipeRightAction, swipeThresholdDp) {
                    var distance = 0f
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            distance += dragAmount
                            change.consume()
                        },
                        onDragEnd = {
                            resolveHorizontalSwipeAction(distance, swipeThresholdDp.dp.toPx(), swipeLeftAction, swipeRightAction)
                                ?.let { action ->
                                    val direction = if (distance < 0f) "Left" else "Right"
                                    val label = when (action) {
                                        "open_search" -> "Google search"
                                        "open_settings" -> "Android settings"
                                        "toggle_adaptive_tiles" -> "Adaptive tiles toggled"
                                        "next_preset" -> "Next preset"
                                        else -> "No action assigned"
                                    }
                                    gestureFeedback = "Swipe $direction · $label"
                                    performGestureAction(action)
                                }
                            distance = 0f
                        },
                        onDragCancel = { distance = 0f }
                    )
                },
                contentPadding = PaddingValues(
                    start = document.layout.padding.left.dp,
                    top = document.layout.padding.top.dp,
                    end = document.layout.padding.right.dp,
                    bottom = document.layout.padding.bottom.dp
                ),
                horizontalAlignment = when (document.layout.alignment.lowercase()) {
                    "center" -> androidx.compose.ui.Alignment.CenterHorizontally
                    "end", "right" -> androidx.compose.ui.Alignment.End
                    else -> androidx.compose.ui.Alignment.Start
                },
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(document.layout.components) { _, component ->
                    ComponentRegistry.Render(component, apps, if (adaptiveTilesEnabled) effectiveUsageSignals else emptyMap())
                }
            }
        }
    }



    if (gestureSettingsOpen) {
        AlertDialog(
            onDismissRequest = { gestureSettingsOpen = false },
            title = { Text("Gesture settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Double-tap the OMNI logo on the home screen")
                    listOf(
                        "none" to "Do nothing",
                        "toggle_adaptive_tiles" to "Toggle adaptive app tiles",
                        "open_search" to "Open Google",
                        "open_settings" to "Open Android settings"
                    ).forEach { (value, label) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                doubleTapAction = value
                                preferences.edit().putString("double_tap_action", value).apply()
                            }.padding(vertical = 6.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.RadioButton(
                                selected = doubleTapAction == value,
                                onClick = {
                                    doubleTapAction = value
                                    preferences.edit().putString("double_tap_action", value).apply()
                                }
                            )
                            Text(label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    Text("Swipe horizontally across the app area. Select an action in the left or right column.")
                    Text("Swipe distance: ${swipeThresholdDp.toInt()} dp", style = MaterialTheme.typography.labelMedium)
                    Slider(value = swipeThresholdDp, onValueChange = { value ->
                        swipeThresholdDp = value
                        preferences.edit().putFloat("swipe_threshold_dp", value).apply()
                    }, valueRange = 40f..160f)
                    Text("Action                         Left       Right", style = MaterialTheme.typography.labelSmall)
                    listOf(
                        "none" to "Do nothing",
                        "open_search" to "Open Google",
                        "open_settings" to "Open Android settings",
                        "toggle_adaptive_tiles" to "Toggle adaptive tiles",
                        "next_preset" to "Cycle to next preset"
                    ).forEach { (value, label) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            androidx.compose.material3.RadioButton(
                                selected = swipeLeftAction == value,
                                onClick = {
                                    swipeLeftAction = sanitizeGestureAction(value)
                                    preferences.edit().putString("swipe_left_action", swipeLeftAction).apply()
                                }
                            )
                            androidx.compose.material3.RadioButton(
                                selected = swipeRightAction == value,
                                onClick = {
                                    swipeRightAction = sanitizeGestureAction(value)
                                    preferences.edit().putString("swipe_right_action", swipeRightAction).apply()
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { gestureSettingsOpen = false }) { Text("Done") }
            }
        )
    }

    if (layoutEditorOpen) {
        AlertDialog(
            onDismissRequest = { layoutEditorOpen = false },
            title = { Text("Visual layout editor") },
            text = {
                val currentComponents = runCatching {
                    componentsAtPath(editorComponents, editorStackPath)
                }.getOrDefault(emptyList())
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                if (editorStackPath.isEmpty()) "Root layout"
                                else "Inside stack · depth ${editorStackPath.size}",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "Edit components at this level. Open a stack to edit its children.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (editorStackPath.isNotEmpty()) {
                            TextButton(onClick = {
                                editorStackPath = editorStackPath.dropLast(1)
                                editorRowCenters = emptyMap()
                            }) {
                                Text("Back")
                            }
                        }
                    }
                    Row {
                        TextButton(onClick = { addComponentMenuOpen = true }) { Text("Add component") }
                        DropdownMenu(
                            expanded = addComponentMenuOpen,
                            onDismissRequest = { addComponentMenuOpen = false }
                        ) {
                            listOf(
                                "clock_widget" to "Clock",
                                "date_widget" to "Date",
                                "weather_widget" to "Weather",
                                "currency_widget" to "Currency rates",
                                "expense_widget" to "Expense tracker",
                                "search_widget" to "Google search",
                                "grid" to "App grid",
                                "list" to "App list",
                                "dock" to "Dock",
                                "stack" to "Stack"
                            ).forEach { (type, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        val component = when (type) {
                                            "clock_widget" -> dev.omni.launcher.preset.LayoutComponent(type = type, style = "minimal_text_24h")
                                            "date_widget" -> dev.omni.launcher.preset.LayoutComponent(type = type)
                                            "weather_widget" -> dev.omni.launcher.preset.LayoutComponent(type = type)
                                            "currency_widget" -> dev.omni.launcher.preset.LayoutComponent(type = type)
                                            "grid" -> dev.omni.launcher.preset.LayoutComponent(type = type, columns = 4, maxVisibleItems = 40)
                                            "list" -> dev.omni.launcher.preset.LayoutComponent(type = type, maxVisibleItems = 40)
                                            "dock" -> dev.omni.launcher.preset.LayoutComponent(type = type, maxVisibleItems = 5)
                                            else -> dev.omni.launcher.preset.LayoutComponent(type = type)
                                        }
                                        editorComponents = updateComponentsAtPath(editorComponents, editorStackPath) {
                                            appendComponent(it, component)
                                        }
                                        addComponentMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                    if (currentComponents.isEmpty()) {
                        Text("Nothing here yet. Add a component to this level.")
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 390.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(currentComponents) { index, component ->
                                Column(
                                    modifier = Modifier.fillMaxWidth()
                                        .onGloballyPositioned { coordinates ->
                                            val center = coordinates.positionInParent().y + coordinates.size.height / 2f
                                            if (editorRowCenters[index] != center) {
                                                editorRowCenters = editorRowCenters + (index to center)
                                            }
                                        }
                                        .background(
                                            color = when {
                                                draggingComponentIndex == index -> MaterialTheme.colorScheme.secondaryContainer
                                                dragTargetIndex == index && draggingComponentIndex != index -> MaterialTheme.colorScheme.tertiaryContainer
                                                else -> Color.Transparent
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${index + 1}. ${component.type.replace('_', ' ')}",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        if (component.type == "stack") {
                                            TextButton(onClick = {
                                                editorStackPath = editorStackPath + index
                                                editorRowCenters = emptyMap()
                                            }) { Text("Open stack") }
                                        }
                                    }
                                    if (component.type in setOf("grid", "list", "app_list_container", "dock")) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                        ) {
                                            Text("Show app labels", style = MaterialTheme.typography.bodySmall)
                                            Switch(
                                                checked = component.showLabels,
                                                onCheckedChange = { checked ->
                                                    editorComponents = updateComponentsAtPath(editorComponents, editorStackPath) { items ->
                                                        items.toMutableList().also { it[index] = component.copy(showLabels = checked) }
                                                    }
                                                }
                                            )
                                        }
                                        Text("Visible apps: ${component.maxVisibleItems ?: 40}", style = MaterialTheme.typography.bodySmall)
                                        Slider(
                                            value = (component.maxVisibleItems ?: 40).toFloat(),
                                            onValueChange = { value ->
                                                editorComponents = updateComponentsAtPath(editorComponents, editorStackPath) { items ->
                                                    items.toMutableList().also { it[index] = component.copy(maxVisibleItems = value.toInt()) }
                                                }
                                            },
                                            valueRange = 8f..80f,
                                            steps = 17
                                        )
                                    }
                                    if (component.type == "grid") {
                                        Text("Grid columns: ${component.columns}", style = MaterialTheme.typography.bodySmall)
                                        Slider(
                                            value = component.columns.toFloat(),
                                            onValueChange = { value ->
                                                editorComponents = updateComponentsAtPath(editorComponents, editorStackPath) { items ->
                                                    items.toMutableList().also { it[index] = component.copy(columns = value.toInt()) }
                                                }
                                            },
                                            valueRange = 1f..8f,
                                            steps = 6
                                        )
                                    }
                                    Text("Spacing: ${component.spacing} dp", style = MaterialTheme.typography.bodySmall)
                                    Slider(
                                        value = component.spacing.toFloat(),
                                        onValueChange = { value ->
                                            editorComponents = updateComponentsAtPath(editorComponents, editorStackPath) { items ->
                                                items.toMutableList().also { it[index] = component.copy(spacing = value.toInt()) }
                                            }
                                        },
                                        valueRange = 0f..64f,
                                        steps = 15
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            "Hold ↕ Drag",
                                            modifier = Modifier
                                                .semantics {
                                                    contentDescription = "Reorder component ${index + 1}. Long press and drag to change its position. Move up and Move down actions are also available."
                                                    stateDescription = when {
                                                        draggingComponentIndex == index -> "Dragging"
                                                        draggingComponentIndex != null && dragTargetIndex == index -> "Drop target"
                                                        else -> "Not being moved"
                                                    }
                                                    customActions = buildList {
                                                        if (index > 0) {
                                                            add(CustomAccessibilityAction("Move up") {
                                                                editorComponents = updateComponentsAtPath(editorComponents, editorStackPath) {
                                                                    moveComponent(it, index, -1)
                                                                }
                                                                true
                                                            })
                                                        }
                                                        if (index < currentComponents.lastIndex) {
                                                            add(CustomAccessibilityAction("Move down") {
                                                                editorComponents = updateComponentsAtPath(editorComponents, editorStackPath) {
                                                                    moveComponent(it, index, 1)
                                                                }
                                                                true
                                                            })
                                                        }
                                                    }
                                                }
                                                .pointerInput(index) {
                                                var totalDrag = 0f
                                                val threshold = 42.dp.toPx()
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        totalDrag = 0f
                                                        dragStartCenterPx = editorRowCenters[index]
                                                        draggingComponentIndex = index
                                                        dragTargetIndex = index
                                                    },
                                                    onDragEnd = {
                                                        val destination = (dragTargetIndex ?: index)
                                                            .coerceIn(0, currentComponents.lastIndex)
                                                        val offset = destination - index
                                                        if (offset != 0) {
                                                            editorComponents = updateComponentsAtPath(
                                                                editorComponents,
                                                                editorStackPath
                                                            ) { items -> moveComponent(items, index, offset) }
                                                        }
                                                        draggingComponentIndex = null
                                                        dragTargetIndex = null
                                                        dragStartCenterPx = null
                                                    },
                                                    onDragCancel = {
                                                        totalDrag = 0f
                                                        draggingComponentIndex = null
                                                        dragTargetIndex = null
                                                        dragStartCenterPx = null
                                                    }
                                                ) { change, dragAmount ->
                                                    change.consume()
                                                    totalDrag += dragAmount.y
                                                    val measuredStart = dragStartCenterPx
                                                    val measuredTarget = measuredStart?.let {
                                                        calculateDragTargetIndexFromCenters(
                                                            draggedCenterPx = it + totalDrag,
                                                            rowCenters = editorRowCenters,
                                                            itemCount = currentComponents.size
                                                        )
                                                    } ?: -1
                                                    dragTargetIndex = if (measuredTarget >= 0) measuredTarget else {
                                                        calculateDragTargetIndex(
                                                            startIndex = index,
                                                            dragDistancePx = totalDrag,
                                                            rowHeightPx = threshold,
                                                            itemCount = currentComponents.size
                                                        )
                                                    }
                                                }
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        TextButton(
                                            enabled = index > 0,
                                            onClick = {
                                                editorComponents = updateComponentsAtPath(editorComponents, editorStackPath) {
                                                    moveComponent(it, index, -1)
                                                }
                                            }
                                        ) { Text("Move up") }
                                        TextButton(
                                            enabled = index < currentComponents.lastIndex,
                                            onClick = {
                                                editorComponents = updateComponentsAtPath(editorComponents, editorStackPath) {
                                                    moveComponent(it, index, 1)
                                                }
                                            }
                                        ) { Text("Move down") }
                                        TextButton(onClick = {
                                            editorComponents = updateComponentsAtPath(editorComponents, editorStackPath) {
                                                removeComponent(it, index)
                                            }
                                            if (editorStackPath.isNotEmpty()) {
                                                val parentPath = editorStackPath.dropLast(1)
                                                val parentItems = componentsAtPath(editorComponents, parentPath)
                                                if (editorStackPath.last() !in parentItems.indices) {
                                                    editorStackPath = parentPath
                                                }
                                            }
                                        }) { Text("Remove") }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val current = preset
                    if (current != null) {
                        val updated = current.copy(layout = current.layout.copy(components = editorComponents))
                        scope.launch {
                            val result = runCatching {
                                withContext(Dispatchers.IO) {
                                    val issues = repository.validate(updated)
                                    require(issues.isEmpty()) {
                                        issues.joinToString("\n") { "${it.path}: ${it.message}" }
                                    }
                                    repository.saveImportedPreset(updated)
                                }
                            }
                            result.onSuccess {
                                presetLoadGeneration += 1
                                preset = updated
                                selectedPresetId = "saved:${updated.metadata.id}"
                                preferences.edit().putString("active_preset", selectedPresetId).apply()
                                refreshSavedPresetIds()
                                error = "Saved visual layout."
                                layoutEditorOpen = false
                            }.onFailure { error = "Could not save layout: ${it.message}" }
                        }
                    }
                }) { Text("Save layout") }
            },
            dismissButton = {
                TextButton(onClick = { layoutEditorOpen = false }) { Text("Cancel") }
            }
        )
    }

    if (customizeDialogOpen) {
        AlertDialog(
            onDismissRequest = { customizeDialogOpen = false },
            title = { Text("Customize launcher") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("App labels", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Text(if (customizeLabels) "Show app names" else "Hide app names")
                        Switch(checked = customizeLabels, onCheckedChange = { customizeLabels = it })
                    }
                    Text("Grid columns: ${customizeColumns.toInt()}", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = customizeColumns,
                        onValueChange = { customizeColumns = it },
                        valueRange = 3f..8f,
                        steps = 4
                    )
                    Text("Maximum apps per component: ${customizeMaxApps.toInt()}", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = customizeMaxApps,
                        onValueChange = { customizeMaxApps = it },
                        valueRange = 8f..80f,
                        steps = 17
                    )
                    Text(
                        "These settings update the active preset and are saved on this device. You can still export it as an .omni file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val current = preset
                    if (current != null) {
                        val updated = current.copy(
                            layout = current.layout.copy(
                                components = customizeComponents(
                                    current.layout.components,
                                    customizeLabels,
                                    customizeColumns.toInt(),
                                    customizeMaxApps.toInt()
                                )
                            )
                        )
                        scope.launch {
                            val result = runCatching {
                                withContext(Dispatchers.IO) { repository.saveImportedPreset(updated) }
                            }
                            result.onSuccess {
                                presetLoadGeneration += 1
                                preset = updated
                                selectedPresetId = "saved:${updated.metadata.id}"
                                preferences.edit().putString("active_preset", selectedPresetId).apply()
                                refreshSavedPresetIds()
                                error = "Saved launcher customizations."
                                customizeDialogOpen = false
                            }.onFailure { error = "Could not save customizations: ${it.message}" }
                        }
                    }
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { customizeDialogOpen = false }) { Text("Cancel") }
            }
        )
    }

    if (themeManagerOpen) {
        AlertDialog(
            onDismissRequest = { if (!themePackBusy) themeManagerOpen = false },
            title = { Text("Theme manager") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Import a JSON theme pack, then tap an installed theme to apply it.")
                    TextButton(
                        enabled = !themePackBusy,
                        onClick = { themePackImportLauncher.launch(arrayOf("application/json", "text/plain")) }
                    ) { Text(if (themePackBusy) "Importing…" else "Import theme pack") }
                    if (installedThemePacks.isEmpty()) {                        Text("No imported themes yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(installedThemePacks, key = { _, item -> item.metadata.id }) { _, pack ->
                                val metadata = pack.metadata
                                val isActive = customThemePack?.metadata?.id == metadata.id && palette == "custom"
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(metadata.name, style = MaterialTheme.typography.titleSmall)
                                    Text("by ${metadata.author} · v${metadata.version}", style = MaterialTheme.typography.bodySmall)
                                    Text("Light", style = MaterialTheme.typography.labelSmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        listOf(pack.palettes.light.primary, pack.palettes.light.secondary, pack.palettes.light.tertiary, pack.palettes.light.background, pack.palettes.light.surface).forEach { value ->
                                            androidx.compose.foundation.layout.Box(
                                                Modifier.size(22.dp).background(Color(android.graphics.Color.parseColor(value)))
                                            )
                                        }
                                    }
                                    Text("Dark", style = MaterialTheme.typography.labelSmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        listOf(pack.palettes.dark.primary, pack.palettes.dark.secondary, pack.palettes.dark.tertiary, pack.palettes.dark.background, pack.palettes.dark.surface).forEach { value ->
                                            androidx.compose.foundation.layout.Box(
                                                Modifier.size(22.dp).background(Color(android.graphics.Color.parseColor(value)))
                                            )
                                        }
                                    }
                                    Text(if (isActive) "Currently applied" else "Not currently applied", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Row {
                                        TextButton(
                                            enabled = !isActive,
                                            onClick = {
                                                onCustomThemePackChange(pack)
                                                error = "Applied theme: ${pack.metadata.name}."
                                            }
                                        ) { Text("Apply") }
                                        TextButton(onClick = {
                                            themePackToExport = pack
                                            themePackExportLauncher.launch("${metadata.id}.json")
                                        }) { Text("Export") }
                                        TextButton(onClick = {
                                        scope.launch {
                                            val removed = withContext(Dispatchers.IO) { themePackRepository.remove(metadata.id) }
                                            installedThemePacks = withContext(Dispatchers.IO) { themePackRepository.list().map { themePackRepository.load(it.id) } }
                                            if (removed && customThemePack?.metadata?.id == metadata.id) onCustomThemePackChange(null)
                                            error = if (removed) "Removed theme ${metadata.name}." else "Theme was not found."
                                        }
                                    }) { Text("Remove") }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { themeManagerOpen = false }) { Text("Done") } }
        )
    }

    if (appearanceDialogOpen) {
        AlertDialog(
            onDismissRequest = { appearanceDialogOpen = false },
            title = { Text("Appearance") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Theme", style = MaterialTheme.typography.titleSmall)
                    listOf("system" to "Follow device", "light" to "Light", "dark" to "Dark").forEach { (value, label) ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(
                                selected = themeMode == value,
                                onClick = { onThemeModeChange(value) }
                            )
                            Text(label, modifier = Modifier.clickable { onThemeModeChange(value) })
                        }
                    }
                    Text("Colour style", style = MaterialTheme.typography.titleSmall)
                    listOf(
                        "dynamic" to "Material You (wallpaper)",
                        "ocean" to "Ocean",
                        "forest" to "Forest",
                        "plum" to "Plum",
                        "custom" to "Imported theme"
                    ).filter { it.first != "custom" || customThemePack != null }.forEach { (value, label) ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(
                                selected = palette == value,
                                onClick = { onPaletteChange(value) }
                            )
                            Text(label, modifier = Modifier.clickable { onPaletteChange(value) })
                        }
                    }
                    Text(
                        if (palette == "custom" && customThemePack != null) "Using imported theme: ${customThemePack.metadata.name}." else "Material You wallpaper colours are available on Android 12 and newer. Other palettes work as fallbacks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { appearanceDialogOpen = false }) { Text("Done") }
            }
        )
    }

    if (pinManagerOpen) {
        AlertDialog(
            onDismissRequest = { pinManagerOpen = false },
            title = { Text("Prioritise your apps") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Pinned apps rise above usage-based ranking and receive a larger tile when adaptive tiles are enabled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (apps.isEmpty()) {
                        Text("Your app catalogue is still loading.")
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                            itemsIndexed(apps, key = { _, app -> app.packageName + "/" + app.activityName }) { _, app ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { togglePinned(app.packageName) }.padding(vertical = 4.dp),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = app.packageName in pinnedPackages,
                                        onCheckedChange = { togglePinned(app.packageName) }
                                    )
                                    Text(app.label, modifier = Modifier.weight(1f), maxLines = 1)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pinManagerOpen = false }) { Text("Done") } }
        )
    }

    if (accessDialogOpen) {
        AlertDialog(
            onDismissRequest = { accessDialogOpen = false },
            title = { Text("Optional system access") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Standard launcher features do not require elevated access.")
                    Text(
                        when {
                            accessChecking -> "Checking access…"
                            accessStatus == null -> "Shizuku and root are optional and independent."
                            else -> buildString {
                                append("Shizuku app: ")
                                append(if (accessStatus?.shizukuInstalled == true) "detected" else "not detected")
                                append("\nRoot grant: ")
                                append(if (accessStatus?.rootGranted == true) "available" else "not checked or not granted")
                            }
                        }
                    )
                    TextButton(
                        enabled = !accessChecking,
                        onClick = {
                            accessChecking = true
                            scope.launch {
                                accessStatus = AccessCapabilityProbe.inspect(context)
                                accessChecking = false
                            }
                        }
                    ) { Text("Detect Shizuku") }
                    TextButton(
                        enabled = !accessChecking,
                        onClick = {
                            accessChecking = true
                            scope.launch {
                                accessStatus = AccessCapabilityProbe.inspect(context, requestRootPrompt = true)
                                accessChecking = false
                            }
                        }
                    ) { Text("Request root check") }
                }
            },
            confirmButton = { TextButton(onClick = { accessDialogOpen = false }) { Text("Close") } }
        )
    }
}


private fun flattenComponents(components: List<dev.omni.launcher.preset.LayoutComponent>): List<dev.omni.launcher.preset.LayoutComponent> =
    components.flatMap { listOf(it) + flattenComponents(it.children) }

private fun customizeComponents(
    components: List<dev.omni.launcher.preset.LayoutComponent>,
    showLabels: Boolean,
    columns: Int,
    maxApps: Int
): List<dev.omni.launcher.preset.LayoutComponent> = components.map { component ->
    val isAppComponent = component.type in setOf("grid", "list", "dock", "app_list_container")
    component.copy(
        showLabels = if (isAppComponent) showLabels else component.showLabels,
        columns = if (component.type == "grid") columns.coerceIn(3, 8) else component.columns,
        maxVisibleItems = if (isAppComponent) maxApps.coerceIn(8, 80) else component.maxVisibleItems,
        children = customizeComponents(component.children, showLabels, columns, maxApps)
    )
}