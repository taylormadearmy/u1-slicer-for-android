package com.u1.slicer.ui

import com.u1.slicer.data.SparseInfill
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import com.u1.slicer.data.SliceConfig
import com.u1.slicer.buildProfileOverridesImpl
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.*
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.u1.slicer.data.OverrideMode
import com.u1.slicer.util.toFloatLenient
import com.u1.slicer.data.OverrideValue
import com.u1.slicer.data.PlateType
import com.u1.slicer.data.SlicingOverrides
import com.u1.slicer.data.ExtruderPreset

/**
 * Shared slicing overrides UI components used by both SettingsScreen and PrepareScreen (ConfigCard).
 * All 5 accordion sections: Layer & Infill, Support, Prime Tower, Temperature, Other.
 */

@Composable
fun SlicingOverridesAccordion(
    overrides: SlicingOverrides,
    onOverridesChange: (SlicingOverrides) -> Unit,
    defaultExpandedSection: String? = null,
    plateType: PlateType? = null,
    onPlateTypeChange: ((PlateType) -> Unit)? = null,
    bedTemp: Int? = null,
    onBedTempChange: ((Int) -> Unit)? = null,
    sourceConfig: Map<String, Any>? = null,
    // Phase 2 §4 Step 7 — file-filament count drives the support-filament
    // dropdown's option range. OrcaSlicer's `support_filament` /
    // `support_interface_filament` config keys are 1-based indices into the
    // filament_colour array (file-filament space), not slot indices. When
    // null, falls back to the default 4-slot range for backwards-compat.
    filamentCount: Int? = null,
    extruderPresets: List<ExtruderPreset> = emptyList(),
    colorMapping: List<Int>? = null,
    effectiveLayerHeight: Float? = null,
    effectiveConfig: SliceConfig? = null,
    settingsError: String? = null,
    search: MutableState<String> = rememberSaveable { mutableStateOf("") },
    modifiedFilter: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
    saveImmediately: Boolean = false,
) {
    var expandedSection by rememberSaveable { mutableStateOf(defaultExpandedSection) }
    var modifiedOnly by modifiedFilter
    var query by search
    val filtering = modifiedOnly || query.isNotBlank()
    val job = remember(effectiveConfig, overrides) { effectiveConfig?.let { overrides.resolveInto(it) } }
    val profile = remember(job, overrides, sourceConfig != null) {
        job?.let { buildProfileOverridesImpl(it, overrides, it.extruderCount, hasSourceConfig = sourceConfig != null) }
    }
    val sections = mutableListOf<OverrideSection>()

    fun section(id: String, title: String, icon: ImageVector) {
        sections += OverrideSection(id, title, icon)
    }

    fun <T : Any> setting(
        label: String, key: String, fileKey: String, current: OverrideValue<T>,
        resolved: T? = null, unit: String = "",
        update: (OverrideValue<T>) -> SlicingOverrides,
        editor: @Composable (T, (T) -> Unit, () -> Unit) -> Unit,
    ) {
        // ORCA_DEFAULTS uses the same types as the corresponding OverrideValue properties.
        @Suppress("UNCHECKED_CAST")
        val factory = SlicingOverrides.ORCA_DEFAULTS.getValue(key) as T
        val file = sourceConfig?.get(fileKey)
        val summary = overrideSummary(current, factory, resolved, file, unit, settingsError, profile, fileKey)
        sections.last().rows += SettingRow(label, fileKey, current.mode) {
            OverrideRow(label, summary, current.mode, onModeChange = {
                onOverridesChange(update(current.copy(mode = it)))
            }) { close ->
                editor(current.value ?: resolved ?: factory, {
                    onOverridesChange(update(OverrideValue(OverrideMode.OVERRIDE, it)))
                    close()
                }, close)
            }
        }
    }


    section("layer", "Layer & Infill", Icons.Default.Layers)
    setting("Layer Height", "layerHeight", "layer_height", overrides.layerHeight, job?.layerHeight, unit = "mm",
        update = { overrides.copy(layerHeight = it) }) { value, commit, close ->
        OverrideFloatField("Layer Height", value, "mm", commit, close, min = 0.0001f)
    }
    setting("Infill Density", "infillDensity", "sparse_infill_density", overrides.infillDensity, job?.fillDensity, unit = "%",
        update = { overrides.copy(infillDensity = it) }) { value, commit, close ->
        OverrideFloatField("Infill Density", value * 100f, "%", { commit(it / 100f) }, close, max = 100f)
    }
    setting("Wall Count", "wallCount", "wall_loops", overrides.wallCount, job?.perimeters,
        update = { overrides.copy(wallCount = it) }) { value, commit, close ->
        OverrideIntField("Wall Count", value, "", commit, close)
    }
    setting("Wall Generator", "wallGenerator", "wall_generator", overrides.wallGenerator,
        update = { overrides.copy(wallGenerator = it) }) { value, commit, close ->
        ChoiceDialog("Wall Generator", value, listOf("classic" to "Classic", "arachne" to "Arachne"), commit, close)
    }
    setting("Seam Position", "seamPosition", "seam_position", overrides.seamPosition,
        update = { overrides.copy(seamPosition = it) }) { value, commit, close ->
        ChoiceDialog("Seam Position", value, listOf("nearest", "aligned", "aligned_back", "back", "random").map { it to formatFileValue(it) }, commit, close)
    }
    setting("Infill Pattern", "infillPattern", "sparse_infill_pattern", overrides.infillPattern, job?.fillPattern,
        update = { overrides.copy(infillPattern = it) }) { value, commit, close ->
        val patterns = remember { SparseInfill.choicesFor(com.u1.slicer.NativeLibrary().getCoreVersion()) }
        ChoiceDialog("Infill Pattern", SparseInfill.canonical(value), patterns, commit, close)
    }
    setting("Infill Speed", "sparseInfillSpeed", "sparse_infill_speed", overrides.sparseInfillSpeed, unit = "mm/s",
        update = { overrides.copy(sparseInfillSpeed = it) }) { value, commit, close ->
        OverrideIntField("Infill Speed", value, "mm/s", commit, close)
    }
    setting("Top Shell Layers", "topShellLayers", "top_shell_layers", overrides.topShellLayers, job?.topSolidLayers,
        update = { overrides.copy(topShellLayers = it) }) { value, commit, close ->
        OverrideIntField("Top Shell Layers", value, "", commit, close, range = 0..20)
    }
    setting("Bottom Shell Layers", "bottomShellLayers", "bottom_shell_layers", overrides.bottomShellLayers, job?.bottomSolidLayers,
        update = { overrides.copy(bottomShellLayers = it) }) { value, commit, close ->
        OverrideIntField("Bottom Shell Layers", value, "", commit, close, range = 0..20)
    }
    val surfacePatterns = listOf(
        "monotonic" to "Monotonic",
        "monotonicaline" to "Monotonic Line",
        "alignedrectilinear" to "Aligned Rectilinear",
        "concentric" to "Concentric",
        "hilbertcurve" to "Hilbert Curve",
        "archimedeanChords" to "Archimedean Chords",
        "octagramspiral" to "Octagram Spiral"
    )
    setting("Top Surface Pattern", "topSurfacePattern", "top_surface_pattern", overrides.topSurfacePattern,
        update = { overrides.copy(topSurfacePattern = it) }) { value, commit, close ->
        ChoiceDialog("Top Surface Pattern", value, surfacePatterns, commit, close)
    }
    setting("Bottom Surface Pattern", "bottomSurfacePattern", "bottom_surface_pattern", overrides.bottomSurfacePattern,
        update = { overrides.copy(bottomSurfacePattern = it) }) { value, commit, close ->
        ChoiceDialog("Bottom Surface Pattern", value, surfacePatterns, commit, close)
    }
    setting("Ironing", "ironing", "ironing_type", overrides.ironing,
        update = { overrides.copy(ironing = it) }) { value, commit, close ->
        ChoiceDialog("Ironing", value, listOf("no ironing" to "Off", "top" to "Top surfaces",
            "topmost" to "Topmost surface", "solid" to "All solid layers"), commit, close)
    }
    setting("Reduce Infill Retraction", "reduceInfillRetraction", "reduce_infill_retraction", overrides.reduceInfillRetraction,
        update = { overrides.copy(reduceInfillRetraction = it) }) { value, commit, close ->
        ChoiceDialog("Reduce Infill Retraction", value, listOf(true to "Enabled", false to "Disabled"), commit, close)
    }

    section("support", "Support", Icons.Default.Architecture)
    setting("Supports", "supports", "enable_support", overrides.supports, job?.supportEnabled,
        update = { overrides.copy(supports = it) }) { value, commit, close ->
        ChoiceDialog("Supports", value, listOf(true to "Enabled", false to "Disabled"), commit, close)
    }
    setting("Support Type", "supportType", "support_type", overrides.supportType, job?.supportType,
        update = { overrides.copy(supportType = it) }) { value, commit, close ->
        ChoiceDialog("Support Type", value, listOf("normal(auto)" to "Normal", "tree(auto)" to "Tree"), commit, close)
    }
    setting("Threshold Angle", "supportAngle", "support_threshold_angle", overrides.supportAngle, job?.supportAngle?.toInt(), unit = "°",
        update = { overrides.copy(supportAngle = it) }) { value, commit, close ->
        OverrideIntField("Threshold Angle", value, "°", commit, close, range = 0..90)
    }
    setting("Build Plate Only", "supportBuildPlateOnly", "support_on_build_plate_only", overrides.supportBuildPlateOnly,
        update = { overrides.copy(supportBuildPlateOnly = it) }) { value, commit, close ->
        ChoiceDialog("Build Plate Only", value, listOf(true to "Enabled", false to "Disabled"), commit, close)
    }
    setting("Support Pattern", "supportPattern", "support_base_pattern", overrides.supportPattern,
        update = { overrides.copy(supportPattern = it) }) { value, commit, close ->
        ChoiceDialog("Support Pattern", value, listOf("default", "rectilinear", "rectilinear_grid", "honeycomb", "lightning").map { it to formatFileValue(it) }, commit, close)
    }
    setting("Pattern Spacing", "supportPatternSpacing", "support_base_pattern_spacing", overrides.supportPatternSpacing, unit = "mm",
        update = { overrides.copy(supportPatternSpacing = it) }) { value, commit, close ->
        OverrideFloatField("Pattern Spacing", value, "mm", commit, close)
    }
    setting("Interface Top Layers", "supportInterfaceTopLayers", "support_interface_top_layers", overrides.supportInterfaceTopLayers,
        update = { overrides.copy(supportInterfaceTopLayers = it) }) { value, commit, close ->
        OverrideIntField("Interface Top Layers", value, "", commit, close, range = 0..10)
    }
    setting("Interface Bottom Layers", "supportInterfaceBottomLayers", "support_interface_bottom_layers", overrides.supportInterfaceBottomLayers,
        update = { overrides.copy(supportInterfaceBottomLayers = it) }) { value, commit, close ->
        OverrideIntField("Interface Bottom Layers", value, "", commit, close, range = 0..10)
    }
    val filamentOptions = (listOf(SupportFilamentOption(0, "Default")) +
        buildSupportFilamentOptions(extruderPresets, colorMapping, filamentCount))
        .map { it.configValue to it.label }
    setting("Support Filament", "supportFilament", "support_filament", overrides.supportFilament, job?.supportFilament,
        update = { overrides.copy(supportFilament = it) }) { value, commit, close ->
        ChoiceDialog("Support Filament", value, filamentOptions, commit, close)
    }
    setting("Interface Filament", "supportInterfaceFilament", "support_interface_filament", overrides.supportInterfaceFilament, job?.supportInterfaceFilament,
        update = { overrides.copy(supportInterfaceFilament = it) }) { value, commit, close ->
        ChoiceDialog("Interface Filament", value, filamentOptions, commit, close)
    }
    setting("XY Distance", "supportXyDistance", "support_object_xy_distance", overrides.supportXyDistance, unit = "mm",
        update = { overrides.copy(supportXyDistance = it) }) { value, commit, close ->
        OverrideFloatField("XY Distance", value, "mm", commit, close, max = 5f)
    }
    setting("Interface Pattern", "supportInterfacePattern", "support_interface_pattern", overrides.supportInterfacePattern,
        update = { overrides.copy(supportInterfacePattern = it) }) { value, commit, close ->
        ChoiceDialog("Interface Pattern", value, listOf("auto" to "Auto", "rectilinear" to "Rectilinear",
                        "concentric" to "Concentric", "rectilinear_grid" to "Rectilinear Grid"), commit, close)
    }
    setting("Interface Spacing", "supportInterfaceSpacing", "support_interface_spacing", overrides.supportInterfaceSpacing, unit = "mm",
        update = { overrides.copy(supportInterfaceSpacing = it) }) { value, commit, close ->
        OverrideFloatField("Interface Spacing", value, "mm", commit, close, max = 5f)
    }
    setting("Support Speed", "supportSpeed", "support_speed", overrides.supportSpeed, unit = "mm/s",
        update = { overrides.copy(supportSpeed = it) }) { value, commit, close ->
        OverrideIntField("Support Speed", value, "mm/s", commit, close)
    }
    setting("Branch Angle", "treeSupportBranchAngle", "tree_support_branch_angle", overrides.treeSupportBranchAngle, unit = "°",
        update = { overrides.copy(treeSupportBranchAngle = it) }) { value, commit, close ->
        OverrideIntField("Branch Angle", value, "°", commit, close, range = 0..60)
    }
    setting("Branch Distance", "treeSupportBranchDistance", "tree_support_branch_distance", overrides.treeSupportBranchDistance, unit = "mm",
        update = { overrides.copy(treeSupportBranchDistance = it) }) { value, commit, close ->
        OverrideFloatField("Branch Distance", value, "mm", commit, close, min = 0.5f, max = 20f)
    }
    setting("Branch Diameter", "treeSupportBranchDiameter", "tree_support_branch_diameter", overrides.treeSupportBranchDiameter, unit = "mm",
        update = { overrides.copy(treeSupportBranchDiameter = it) }) { value, commit, close ->
        OverrideFloatField("Branch Diameter", value, "mm", commit, close, min = 0.5f, max = 20f)
    }

    section("tower", "Prime Tower", Icons.Default.ViewInAr)
    setting("Prime Tower", "primeTower", "enable_prime_tower", overrides.primeTower, job?.wipeTowerEnabled,
        update = { overrides.copy(primeTower = it) }) { value, commit, close ->
        ChoiceDialog("Prime Tower", value, listOf(true to "Enabled", false to "Disabled"), commit, close)
    }
    setting("Prime Volume", "primeVolume", "prime_volume", overrides.primeVolume, unit = "mm³",
        update = { overrides.copy(primeVolume = it) }) { value, commit, close ->
        OverrideIntField("Prime Volume", value, "mm³", commit, close)
    }
    setting("Tower Brim Width", "primeTowerBrimWidth", "prime_tower_brim_width", overrides.primeTowerBrimWidth, unit = "mm",
        update = { overrides.copy(primeTowerBrimWidth = it) }) { value, commit, close ->
        OverrideFloatField("Tower Brim Width", value, "mm", commit, close)
    }
    setting("Brim Chamfer", "primeTowerBrimChamfer", "prime_tower_brim_chamfer", overrides.primeTowerBrimChamfer,
        update = { overrides.copy(primeTowerBrimChamfer = it) }) { value, commit, close ->
        ChoiceDialog("Brim Chamfer", value, listOf(true to "Enabled", false to "Disabled"), commit, close)
    }
    setting("Chamfer Max Width", "primeTowerChamferMaxWidth", "prime_tower_brim_chamfer_max_width", overrides.primeTowerChamferMaxWidth, unit = "mm",
        update = { overrides.copy(primeTowerChamferMaxWidth = it) }) { value, commit, close ->
        OverrideFloatField("Chamfer Max Width", value, "mm", commit, close)
    }
    setting("Tower Width", "primeTowerWidth", "prime_tower_width", overrides.primeTowerWidth, job?.wipeTowerWidth, unit = "mm",
        update = { overrides.copy(primeTowerWidth = it) }) { value, commit, close ->
        OverrideFloatField("Tower Width", value, "mm", commit, close)
    }
    setting("Tower Rotation", "wipeTowerRotationAngle", "wipe_tower_rotation_angle", overrides.wipeTowerRotationAngle, unit = "°",
        update = { overrides.copy(wipeTowerRotationAngle = it) }) { value, commit, close ->
        OverrideFloatField("Tower Rotation", value, "°", commit, close, min = -360f, max = 360f)
    }

    section("temp", "Temperature", Icons.Default.Thermostat)
    if (plateType != null && onPlateTypeChange != null) {
        sections.last().rows += SettingRow("Plate Type", "plate_type", null) {
            PlateTypeRow(plateType, onPlateTypeChange)
        }
    }
    if (bedTemp != null && onBedTempChange != null) {
        sections.last().rows += SettingRow("Bed Temp", "bed_temperature", null) {
            var editing by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { editing = true }) { Text("Bed Temp · $bedTemp°C · Plate setting") }
            if (editing) OverrideIntField("Bed Temp", bedTemp, "°C", {
                onBedTempChange(it)
                editing = false
            }, { editing = false })
        }
    }
    if (bedTemp == null || onBedTempChange == null || overrides.bedTemp.mode != OverrideMode.USE_FILE) {
        setting("Bed Temp", "bedTemp", "hot_plate_temp", overrides.bedTemp, job?.bedTemp, unit = "°C",
            update = { overrides.copy(bedTemp = it) }) { value, commit, close ->
            OverrideIntField("Bed Temp", value, "°C", commit, close)
        }
    }

    section("other", "Other", Icons.Default.Tune)
    setting("Brim Width", "brimWidth", "brim_width", overrides.brimWidth, job?.brimWidth, unit = "mm",
        update = { overrides.copy(brimWidth = it) }) { value, commit, close ->
        OverrideFloatField("Brim Width", value, "mm", commit, close)
    }
    setting("Skirt Loops", "skirtLoops", "skirt_loops", overrides.skirtLoops, job?.skirtLoops,
        update = { overrides.copy(skirtLoops = it) }) { value, commit, close ->
        OverrideIntField("Skirt Loops", value, "", commit, close)
    }
    sections.last().rows += SettingRow("Flow Calibration", "flow_calibration", null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Flow Calibration", style = MaterialTheme.typography.bodyMedium)
            Switch(
                checked = overrides.flowCalibration,
                onCheckedChange = { onOverridesChange(overrides.copy(flowCalibration = it)) }
            )
        }
    }

    val total = overrides.totalOverrideCount()
    val orcaCount = sections.sumOf { section -> section.rows.count { it.mode == OverrideMode.ORCA_DEFAULT } }
    Text(
        if (saveImmediately) "Overrides save immediately across projects."
        else "Save applies overrides across projects. Plate and bed changes save immediately.",
        style = MaterialTheme.typography.bodySmall
    )
    Text("File falls back to the job profile for missing values. Orca uses factory defaults. Tap a setting to change its source.",
        style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(
        value = query, onValueChange = { query = it },
        label = { Text("Search slice settings") },
        trailingIcon = if (query.isNotEmpty()) {{ TextButton(onClick = { query = "" }) { Text("Clear") } }} else null,
        modifier = Modifier.fillMaxWidth(), singleLine = true
    )
    FilterChip(selected = modifiedOnly, onClick = { modifiedOnly = !modifiedOnly },
        label = { Text("Modified only ($total)") })
    if (total + orcaCount > 0) {
        var confirmReset by rememberSaveable { mutableStateOf(false) }
        if (confirmReset) {
            AlertDialog(
                onDismissRequest = { confirmReset = false },
                title = { Text("Reset all slice settings to File?") },
                text = {
                    Text("This clears $total overrides and $orcaCount Orca selections, including hidden settings. " +
                        "Flow calibration, plate and direct bed temperature stay unchanged. " +
                        if (saveImmediately) "This applies immediately across projects." else "Save to apply across projects.")
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmReset = false
                        modifiedOnly = false
                        onOverridesChange(SlicingOverrides(flowCalibration = overrides.flowCalibration))
                    }) { Text("Reset all") }
                },
                dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
            )
        }
        TextButton(onClick = { confirmReset = true }) {
            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Reset all overrides and Orca selections to File")
        }
        Text("Keeps flow calibration, plate and direct bed temperature settings.",
            style = MaterialTheme.typography.bodySmall)
    }

    var found = false
    for (section in sections) {
        val rows = section.rows.filter { it.matches(query, modifiedOnly, section.title) }
        if (rows.isEmpty()) continue
        found = true
        key(section.id) {
            ExpandableOverrideSection(
                title = section.title, icon = section.icon,
                overrideCount = section.rows.count { it.mode == OverrideMode.OVERRIDE },
                expanded = filtering || expandedSection == section.id,
                onToggle = if (filtering) null else ({
                    expandedSection = if (expandedSection == section.id) null else section.id
                })
            ) {
                if (rows.any { it.fileKey == "layer_height" }) {
                    effectiveLayerHeight?.let {
                        Text("For this job: ${"%.2f".format(it)} mm", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (section.id == "support") {
                    Text("Support settings apply when supports are enabled. Branch settings require tree supports.",
                        style = MaterialTheme.typography.bodySmall)
                }
                for (row in rows) key(row.fileKey) { row.content() }
            }
        }
    }
    if (!found) Text("No matching settings")
}

private class OverrideSection(val id: String, val title: String, val icon: ImageVector) {
    val rows = mutableListOf<SettingRow>()
}

internal class SettingRow(
    val label: String, val fileKey: String, val mode: OverrideMode?,
    val content: @Composable () -> Unit,
) {
    fun matches(query: String, modifiedOnly: Boolean, section: String): Boolean =
        (!modifiedOnly || mode == OverrideMode.OVERRIDE) &&
            query.trim().split(' ').all { word ->
                "$section $label $fileKey".contains(word, ignoreCase = true)
            }
}

internal fun overrideSummary(
    current: OverrideValue<*>, factory: Any, resolved: Any?, file: Any?, unit: String, error: String?,
    profile: Map<String, Any>? = null, fileKey: String = "",
): String {
    if (error != null) return "Unavailable · $error"
    val raw = if (file is List<*>) file.firstOrNull() else file
    fun display(value: Any, fromFile: Boolean = false): String {
        if (factory is Boolean) return when (value.toString()) {
            "1", "true" -> "on"
            "0", "false" -> "off"
            else -> formatFileValue(value)
        }
        if (fileKey == SparseInfill.KEY) return SparseInfill.label(value.toString())
        if (factory is String) return value.toString().replace('_', ' ')
        if (unit == "mm/s" && value.toString() == "0") return "Auto"
        val number = if (unit == "%" && !fromFile && value is Float && value.isFinite())
            value.toString().toBigDecimal().movePointRight(2).stripTrailingZeros().toPlainString()
        else value.toString().removeSuffix(".0")
        return when {
            unit.isEmpty() || number.endsWith(unit) -> number
            unit == "%" || unit.startsWith("°") -> "$number$unit"
            else -> "$number $unit"
        }
    }
    val source = when (current.mode) {
        OverrideMode.OVERRIDE -> if (current.value != null) "Override" else "No override value"
        OverrideMode.ORCA_DEFAULT -> "Orca"
        OverrideMode.USE_FILE -> if (raw == null) "Job profile" else "File"
    }
    val selected = when (current.mode) {
        OverrideMode.OVERRIDE -> current.value
        OverrideMode.ORCA_DEFAULT -> factory
        OverrideMode.USE_FILE -> null
    }
    // A key omitted by the profile builder passes through from the source 3MF.
    if (current.mode == OverrideMode.USE_FILE && profile != null) {
        val emitted = profile[fileKey]
        if (emitted == null && raw != null) return "${display(raw, true)} · File"
        if (emitted != null && emitted !is List<*>) {
            val actual = display(emitted, true)
            if (raw != null && display(raw, true) != actual)
                return "$actual · Job (file has ${display(raw, true)})"
            return "$actual · Job profile"
        }
    }
    if (resolved != null) {
        val actual = display(resolved)
        if (selected != null && selected != resolved) return "$actual · Job ($source requested ${display(selected)})"
        if (current.mode == OverrideMode.USE_FILE && raw != null && display(raw, true) != actual)
            return "$actual · Job (file has ${display(raw, true)})"
        return "$actual · $source"
    }
    if (selected != null) return "${display(selected)} · $source"
    if (raw != null) return "${display(raw, true)} · File"
    return "Unavailable · No file or profile value"
}

// ---- Reusable override UI components ----

@Composable
fun ExpandableOverrideSection(
    title: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: (() -> Unit)?,
    overrideCount: Int = 0,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = onToggle != null) { onToggle?.invoke() }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                // F86: show modified count badge when section has overrides
                if (overrideCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "$overrideCount modified",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (onToggle != null) Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    "Toggle"
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
            }
        }
    }
}

internal fun formatFileValue(value: Any): String = when (value) {
    is Boolean -> if (value) "on" else "off"
    is String -> when {
        value == "1" -> "on"
        value == "0" -> "off"
        value.endsWith("%") -> value
        value.contains("(") -> value.substringBefore("(").trim()
            .replaceFirstChar { it.uppercase() }
        else -> value.split("_").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
    }
    is Number -> value.toString()
    is List<*> -> value.firstOrNull()?.let { formatFileValue(it) } ?: value.toString()
    else -> value.toString()
}

internal data class SupportFilamentOption(
    val configValue: Int,
    val label: String,
)

internal fun buildSupportFilamentOptions(
    extruderPresets: List<ExtruderPreset>,
    colorMapping: List<Int>?,
    filamentCount: Int?,
    slotCount: Int = 4,
): List<SupportFilamentOption> {
    val presetsBySlot = extruderPresets.associateBy { it.index }
    val usedConfigValues = mutableSetOf<Int>()
    return (0 until slotCount).map { slot ->
        val mappedFileIndex = colorMapping
            ?.indexOfFirst { it == slot }
            ?.takeIf { it >= 0 }
        val preferredValue = when {
            mappedFileIndex != null -> mappedFileIndex + 1
            colorMapping == null -> slot + 1
            else -> null
        }
        val configValue = if (preferredValue != null && preferredValue !in usedConfigValues) {
            preferredValue
        } else {
            val minimumSynthetic = (filamentCount ?: 0) + 1
            generateSequence(maxOf(slot + 1, minimumSynthetic)) { it + 1 }
                .first { it !in usedConfigValues }
        }
        usedConfigValues += configValue

        val preset = presetsBySlot[slot]
        val material = preset?.materialType?.takeIf { it.isNotBlank() } ?: "PLA"
        val color = preset?.color?.takeIf { it.isNotBlank() }?.uppercase()
        val colorLabel = color?.let { " · $it" }.orEmpty()
        SupportFilamentOption(
            configValue = configValue,
            label = "E${slot + 1} · $material$colorLabel",
        )
    }
}

@Composable
private fun OverrideRow(
    label: String, summary: String, mode: OverrideMode, onModeChange: (OverrideMode) -> Unit,
    editor: @Composable (() -> Unit) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clickable { menu = true }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                Text(summary, style = MaterialTheme.typography.bodySmall,
                    color = if (mode == OverrideMode.OVERRIDE) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ExpandMore, "Change source or value")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            for (choice in OverrideMode.entries) {
                DropdownMenuItem(text = { Text(when (choice) {
                    OverrideMode.USE_FILE -> "File"
                    OverrideMode.ORCA_DEFAULT -> "Orca"
                    OverrideMode.OVERRIDE -> "Override"
                }) }, onClick = {
                    menu = false
                    if (choice == OverrideMode.OVERRIDE) editing = true else onModeChange(choice)
                })
            }
        }
    }
    if (editing) editor { editing = false }
}

@Composable
private fun <T> ChoiceDialog(
    label: String, value: T, options: List<Pair<T, String>>, commit: (T) -> Unit, close: () -> Unit,
) {
    AlertDialog(onDismissRequest = close, title = { Text(label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for ((option, name) in options) {
                    Row(Modifier.fillMaxWidth().clickable { commit(option) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = value == option, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Cancel") } })
}

private val decimalPattern = Regex("""-?(?:[0-9]+(?:[.,][0-9]+)?|[.,][0-9]+)""")

internal fun validDecimal(text: String, parsed: Float?, min: Float, max: Float): Float? =
    parsed?.takeIf { decimalPattern.matches(text.trim()) && it.isFinite() && it in min..max }

internal fun validInteger(text: String, range: IntRange): Int? =
    text.trim().toIntOrNull()?.takeIf { it in range }

@Composable
private fun OverrideFloatField(
    label: String, value: Float, unit: String, commit: (Float) -> Unit, close: () -> Unit,
    min: Float = 0f, max: Float = Float.MAX_VALUE,
) {
    val initial = if (value.isFinite()) value.toString().toBigDecimal().stripTrailingZeros().toPlainString() else ""
    val hint = if (max == Float.MAX_VALUE) "Enter a number ≥ $min" else "Enter a number from $min to $max"
    NumberDialog(label, initial, unit, KeyboardType.Decimal, hint, commit, close) {
        validDecimal(it, it.toFloatLenient(), min, max)
    }
}

@Composable
private fun OverrideIntField(
    label: String, value: Int, unit: String, commit: (Int) -> Unit, close: () -> Unit,
    range: IntRange = 0..Int.MAX_VALUE,
) {
    val hint = if (range.last == Int.MAX_VALUE) "Enter a whole number ≥ ${range.first}"
        else "Enter a whole number from ${range.first} to ${range.last}"
    NumberDialog(label, value.toString(), unit, KeyboardType.Number, hint, commit, close) {
        validInteger(it, range)
    }
}

@Composable
private fun <T : Any> NumberDialog(
    label: String, initial: String, unit: String, keyboard: KeyboardType, hint: String,
    commit: (T) -> Unit, close: () -> Unit, parse: (String) -> T?,
) {
    var draft by rememberSaveable { mutableStateOf(initial) }
    val parsed = parse(draft)
    AlertDialog(
        onDismissRequest = close,
        title = { Text(label) },
        text = {
            OutlinedTextField(
                value = draft, onValueChange = { draft = it },
                suffix = { Text(unit) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboard),
                isError = parsed == null,
                supportingText = { if (parsed == null) Text(hint) },
            )
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = { parsed?.let(commit) }) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

/**
 * Plate type selector row: four chips for Textured PEI, Smooth PEI, Cool Plate, Engineering Plate.
 * Selecting a plate updates the bed temperature preset automatically via [onPlateChange].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlateTypeRow(
    selectedPlate: PlateType,
    onPlateChange: (PlateType) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Plate Type", style = MaterialTheme.typography.bodyMedium)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            PlateType.entries.forEachIndexed { index, plate ->
                SegmentedButton(
                    selected = selectedPlate == plate,
                    onClick = { onPlateChange(plate) },
                    shape = SegmentedButtonDefaults.itemShape(index, PlateType.entries.size)
                ) {
                    Text(
                        when (plate) {
                            PlateType.TEXTURED_PEI -> "Textured"
                            PlateType.SMOOTH_PEI -> "Smooth"
                            PlateType.COOL_PLATE -> "Cool"
                            PlateType.ENGINEERING_PLATE -> "Eng."
                        },
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}
