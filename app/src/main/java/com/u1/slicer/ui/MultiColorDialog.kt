package com.u1.slicer.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.u1.slicer.data.ExtruderPreset
import com.u1.slicer.data.FilamentProfile

/**
 * Per-extruder assignment used by the slicer.
 * Index = extruder slot (0-based). Color from the slot, temperature from the filament profile.
 */
data class ExtruderAssignment(
    val extruderIndex: Int,
    val color: String,        // from ExtruderPreset.color
    val temperature: Int = 210,
    val filamentName: String = ""
)

/**
 * Euclidean color distance in RGB space. Returns 0..441 (max sqrt(255²×3)).
 */
fun colorDistance(hex1: String, hex2: String): Double {
    fun parse(h: String): Triple<Int, Int, Int>? = try {
        val c = android.graphics.Color.parseColor(if (h.startsWith("#")) h else "#$h")
        Triple(android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c))
    } catch (_: Exception) { null }
    val (r1, g1, b1) = parse(hex1) ?: return Double.MAX_VALUE
    val (r2, g2, b2) = parse(hex2) ?: return Double.MAX_VALUE
    val dr = (r1 - r2).toDouble(); val dg = (g1 - g2).toDouble(); val db = (b1 - b2).toDouble()
    return kotlin.math.sqrt(dr * dr + dg * dg + db * db)
}

/** Find the extruder preset whose color is closest to the given hex color. */
fun findClosestExtruder(color: String, presets: List<ExtruderPreset>): ExtruderPreset? =
    presets.minByOrNull { colorDistance(color, it.color) }

/**
 * Ensure the initial color-to-slot mapping uses at least 2 distinct slots when the model
 * has >= 2 detected colors.
 *
 * When no extruder presets are configured (or all model colors are equidistant from a
 * single preset), findClosestExtruder returns the same slot for every color.  Passing
 * that collapsed mapping into applyMultiColorAssignments produces extruderCount=1, which
 * means slicing runs as single-extruder even though the model is multi-colour.
 *
 * This function detects that collapse and replaces the mapping with a sequential
 * 0,1,0,1,… distribution so the initial auto-apply always starts as multi-extruder.
 * The user can change the mapping at any time via the inline colour-assignment UI.
 *
 * @param rawMapping  One slot index per detected model colour.
 * @param colorCount  Number of detected model colours (= rawMapping.size).
 */
fun ensureMultiSlotMapping(rawMapping: List<Int>, colorCount: Int, slotCount: Int = 4): List<Int> {
    val slots = slotCount.coerceIn(1, 4)
    return when {
        colorCount <= 1 -> rawMapping
        colorCount <= slots && rawMapping.distinct().size < colorCount ->
            (0 until colorCount).toList()
        // F1 calendar regression: a Bambu file with 5 model colours auto-mapped via
        // findClosestExtruder against a device whose extruder presets only have two
        // populated colours collapsed to mapping=[0,0,3,3,0] — distinct slot count 2,
        // colorCount 5. The `colorCount <= 4` branch above doesn't catch this. Use a
        // duplicate-only redistribution: keep every first-occurrence assignment (the
        // user's match-by-color hits worth preserving) and reassign only the
        // duplicates to the unused physical slots. F1 [0,0,3,3,0] becomes [0,1,3,2,0]
        // — all 4 physical slots used, positions 0/2's hits preserved.
        colorCount > slots && rawMapping.distinct().filter { it in 0 until slots }.size < slots ->
            if (slots == 4) redistributeDuplicateSlots(rawMapping, slots)
            else (0 until colorCount).map { it % slots }
        rawMapping.distinct().size < 2 ->
            (0 until colorCount).map { it % slots }
        else -> rawMapping
    }
}

/**
 * Reassign duplicate slot entries in [rawMapping] to the unused physical slots
 * for the active profile. The first occurrence of each existing slot is kept; subsequent
 * occurrences become the next available unused slot in numeric order. When
 * unused slots are exhausted, leftover duplicates stay as-is.
 *
 * Designed for files with more model colours than physical extruders (4) where
 * the auto closest-color mapping has collapsed onto fewer than 4 distinct
 * slots — so initial preview/slice uses the full physical palette without
 * discarding any meaningful match-by-color hits the user's presets supplied.
 */
private fun redistributeDuplicateSlots(rawMapping: List<Int>, slotCount: Int): List<Int> {
    val result = rawMapping.toMutableList()
    val seen = mutableSetOf<Int>()
    val unused = ArrayDeque(
        (0 until slotCount).filter { slot -> rawMapping.none { it == slot } }
    )
    for (i in result.indices) {
        val slot = result[i]
        if (slot in 0 until slotCount && slot !in seen) {
            seen.add(slot)
        } else {
            val replacement = unused.removeFirstOrNull() ?: continue
            result[i] = replacement
            seen.add(replacement)
        }
    }
    return result
}

/**
 * Dialog shown when a multi-color 3MF is loaded.
 *
 * Shows each detected model color and lets the user choose which extruder slot it maps to.
 * Extruder dropdowns display the slot's physical filament color.
 * Auto-maps by color distance between model color and slot color.
 *
 * @param detectedColors  Hex colors detected from the 3MF (one per object/extruder)
 * @param extruderPresets Current extruder slot config (color + material type from Printer page)
 * @param filaments       Filament library, used to look up temperature for the assigned slot's profile
 * @param onConfirm       Called with (extruderIndex per detected color)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiColorDialog(
    detectedColors: List<String>,
    extruderPresets: List<ExtruderPreset>,
    filaments: List<FilamentProfile>,
    currentMapping: List<Int>? = null,
    onConfirm: (List<Int>) -> Unit,   // extruderIndex for each detectedColor
    onDismiss: () -> Unit
) {
    // Seed from the ViewModel's active mapping if available and size matches — this ensures
    // the dialog shows exactly what is currently slicing (post-ensureMultiSlotMapping) rather
    // than recomputing from raw findClosestExtruder, which can collapse distinct model colors
    // onto the same slot and silently drop an extruder when the user confirms.
    val initialMapping = remember(detectedColors, extruderPresets, currentMapping) {
        if (currentMapping != null && currentMapping.size == detectedColors.size) {
            currentMapping
        } else {
            detectedColors.map { modelColor ->
                val closest = findClosestExtruder(modelColor, extruderPresets)
                closest?.index ?: 0
            }
        }
    }

    val mapping = remember(initialMapping) { initialMapping.toMutableStateList() }

    FilamentDialog(onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text("Multi-Color Detected", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                val hasPresetColors = extruderPresets.any { it.color != "#FFFFFF" && it.color != "#ffffff" }
                Text(
                    if (hasPresetColors)
                        "${detectedColors.size} color(s) detected. Mapped to nearest extruder — override if needed."
                    else
                        "${detectedColors.size} color(s) detected. Assign each to an extruder slot.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))

                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(detectedColors) { colorIdx, modelColor ->
                        ColorToExtruderRow(
                            modelColor = modelColor,
                            colorIndex = colorIdx,
                            selectedExtruder = mapping.getOrElse(colorIdx) { 0 },
                            extruderPresets = extruderPresets,
                            onSelect = { extruderIdx -> if (colorIdx < mapping.size) mapping[colorIdx] = extruderIdx }
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                val uniqueExtruders = mapping.distinct().size
                if (uniqueExtruders > 1) {
                    Text(
                        "Using $uniqueExtruders extruders — a wipe tower will be added.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onConfirm(mapping.toList()) }) { Text("Apply") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorToExtruderRow(
    modelColor: String,
    colorIndex: Int,
    selectedExtruder: Int,
    extruderPresets: List<ExtruderPreset>,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedPreset = extruderPresets.firstOrNull { it.index == selectedExtruder }
        ?: extruderPresets.firstOrNull()

    FilamentPickerLayout(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        detailed = selectedPreset?.displayLabel != null,
        source = {
            // Model color swatch
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(parseHexColor(modelColor))
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text("Color ${colorIndex + 1}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(modelColor.uppercase(), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface)
            }
        },
    ) {
        // Extruder slot picker
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = selectedPreset?.label ?: "E1",
                onValueChange = {},
                readOnly = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(selectedPreset?.let { parseHexColor(it.color) } ?: Color.White)
                    )
                },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall,
                singleLine = false
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                extruderPresets.forEach { preset ->
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(modifier = Modifier.size(14.dp).clip(CircleShape)
                                    .background(parseHexColor(preset.color))
                                    .border(0.5.dp, MaterialTheme.colorScheme.outline, CircleShape))
                                Text("${preset.label} · ${preset.materialType}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface)
                            }
                        },
                        onClick = { onSelect(preset.index); expanded = false }
                    )
                }
            }
        }
    }
}

fun parseHexColor(hex: String): Color {
    return try {
        val cleaned = hex.removePrefix("#")
        when (cleaned.length) {
            6 -> Color(android.graphics.Color.parseColor("#FF$cleaned"))
            8 -> Color(android.graphics.Color.parseColor("#$cleaned"))
            else -> Color.Gray
        }
    } catch (_: Exception) {
        Color.Gray
    }
}
