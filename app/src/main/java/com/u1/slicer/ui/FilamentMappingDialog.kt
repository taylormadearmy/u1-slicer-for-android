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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.u1.slicer.data.CanonicalFilamentList
import com.u1.slicer.data.ExtruderPreset
import com.u1.slicer.data.FilamentSource
import com.u1.slicer.network.NozzleSide

internal fun shouldShowFilamentMappingNickname(
    showNicknameInTitle: Boolean,
    activeNickname: String,
): Boolean = showNicknameInTitle && activeNickname.isNotBlank()

/**
 * Phase 2.4 — print-time **Filament mapping** dialog.
 *
 * Appears when the user taps Send to Printer. Lets the user assign each of
 * the file's filaments to one of the four physical extruder slots. Auto-
 * suggests via colour-distance match against extruder presets; user can
 * override any row. Two filaments mapping to the same slot triggers the
 * inline "what should happen?" picker (pause / same colour / reslice merged).
 *
 * Returns the user's chosen `colorMapping: List<Int>` via [onConfirm].
 *
 * @param canonicalList The file's canonical filament list (per
 *   [com.u1.slicer.data.canonicalListAtLoad]).
 * @param extruderPresets The user's saved physical-slot loadout.
 * @param initialMapping If non-null and matching `canonicalList.size`, used
 *   as the starting picker state. Lets the dialog remember per-file
 *   mappings across reopens (Phase 2.4 persistence is a follow-up — for
 *   now the caller passes the existing colorMapping if present).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilamentMappingDialog(
    canonicalList: CanonicalFilamentList,
    extruderPresets: List<ExtruderPreset>,
    initialMapping: List<Int>? = null,
    /**
     * v2.0.0 systematic fix — when [canonicalList] is plate-narrowed
     * (e.g. Border Collie 2-of-5, Buzz plate 1 4-of-11), the dialog must
     * label each row by the original canonical fileIdx so labels match
     * Prepare's filament list and the Slice Summary chips. When null, row
     * labels fall back to the positional index (single-plate canonical-wide
     * dialogs).
     */
    plateFileIndices: List<Int>? = null,
    /**
     * Explicit material overrides the user set on the Prepare screen, keyed
     * by canonical fileIndex. Combined with [sliceTimeColorMapping] to
     * reconstruct the effective material the G-code was actually sliced with,
     * so the mismatch warning reflects real temperature conflicts rather than
     * file-declared vs slot differences that the slicer already resolved.
     */
    filamentMaterialOverrides: Map<Int, String?> = emptyMap(),
    /**
     * The colorMapping active at slice time (canonical fileIndex → physical
     * slot index). Used to look up the slot-preset material used when the
     * G-code temperatures were generated, so the warning fires when the user
     * re-maps to a slot with a different material than what was sliced.
     */
    sliceTimeColorMapping: List<Int>? = null,
    /**
     * B128 — the material the slice actually used per canonical fileIndex
     * (from the shared per-filament resolver). When provided it is the source
     * of truth for the "Sliced as X" mismatch check, so a declared multi-colour
     * filament that sliced with the FILE's material doesn't fire a false
     * mismatch against the slot preset. Falls back to the slot-preset lookup
     * (legacy behaviour) when null.
     */
    sliceTimeMaterials: List<String>? = null,
    /**
     * B144 — when true, the dialog's rows address PHYSICAL extruder slots
     * (a mix-tool-space slice), not the model's file filaments. Row titles
     * read "E<n>" instead of "Filament <n>" and the header asks the user to
     * map printed extruders to nozzles. The swatch, picker, mismatch chip,
     * and duplicate-slot overlap chip are unchanged.
     */
    physicalSlotSpace: Boolean = false,
    /** Required H2D nozzle side per visible row. Empty keeps legacy behaviour. */
    requiredNozzleSides: List<NozzleSide> = emptyList(),
    /** Live tray-to-nozzle topology keyed by the MQTT/AMS slot index. */
    slotNozzleRoutes: Map<Int, BambuSlotNozzleRoute> = emptyMap(),
    onConfirm: (List<Int>) -> Unit,
    onDismiss: () -> Unit,
    activeNickname: String = "",
    showNicknameInTitle: Boolean = false,
    title: String = "Filament mapping",
    supportingText: String? = null,
    confirmLabel: String = "Send to Printer",
    invalidMappingMessage: ((List<Int>) -> String?)? = null,
) {
    // M3 from post-Buzz code review (2026-04-30): when [plateFileIndices] is
    // supplied it MUST be the same size as [canonicalList.filaments], because
    // each row at position `idx` looks up its display fileIdx via
    // plateFileIndices[idx]. Mismatched sizes silently fall back to
    // positional `idx`, producing inconsistent labels within the dialog.
    require(plateFileIndices == null || plateFileIndices.size == canonicalList.size) {
        "FilamentMappingDialog: plateFileIndices.size (${plateFileIndices?.size}) " +
            "must match canonicalList.size (${canonicalList.size})"
    }
    val mapping = remember(canonicalList, extruderPresets, initialMapping, requiredNozzleSides, slotNozzleRoutes) {
        val seed = if (initialMapping != null && initialMapping.size == canonicalList.size) {
            initialMapping
        } else if (requiredNozzleSides.isNotEmpty()) {
            autoSuggestSideAwareMapping(
                canonicalList = canonicalList,
                extruderPresets = extruderPresets,
                requiredNozzleSides = requiredNozzleSides,
                slotNozzleRoutes = slotNozzleRoutes,
            )
        } else {
            autoSuggestMapping(canonicalList, extruderPresets)
        }
        seed.toMutableStateList()
    }
    val validationMessage = invalidMappingMessage?.invoke(mapping.toList())

    FilamentDialog(onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (shouldShowFilamentMappingNickname(showNicknameInTitle, activeNickname)) {
                    Text(
                        "Send to $activeNickname",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    supportingText ?: when {
                        requiredNozzleSides.isNotEmpty() ->
                            "Map each filament to an AMS or external spool that can feed its H2D nozzle."
                        physicalSlotSpace ->
                            "Map each printed extruder to a physical nozzle."
                        canonicalList.size == 1 ->
                            "Pick which physical extruder to print this on."
                        else ->
                            "Assign each of the ${canonicalList.size} filaments to a physical extruder."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    // Keep one- and two-filament H2D mappings compact. The
                    // previous max-height-only modifier made LazyColumn take
                    // the full 360dp allowance even when it contained one
                    // row, leaving a large empty block in the upload dialog.
                    modifier = Modifier
                        .wrapContentHeight()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(canonicalList.filaments) { idx, entry ->
                        // v2.0.0 systematic fix — when the dialog is showing a
                        // plate-narrowed canonical list, the row's display
                        // label must use the original canonical fileIdx (so
                        // it matches Prepare's filament list and the Slice
                        // Summary chips), not the narrowed positional index.
                        // Border Collie: narrowed list = canonical[1..2],
                        // labels must read "Filament 2", "Filament 3" — NOT
                        // "Filament 1", "Filament 2".
                        val displayFileIndex = plateFileIndices?.getOrNull(idx) ?: idx
                        // B118: mirror PerFilamentResolver.resolvePerFilamentTypeAndTemp's
                        // `colorMapping?.getOrNull(i) ?: 0` default. Without the `?: 0`
                        // here, single-colour 3MFs (which carry null colorMapping) made
                        // `sliceTimeSlot = null` → sliceTimeSlotMaterial = null →
                        // `slicedWithMaterial` fell through to the file's declared
                        // material ("PLA") even though the slicer's resolver actually
                        // ran with slot-0's preset material (e.g. PETG). DC15's report:
                        // Jumping_frog.3mf sliced with E1=PETG slot showed "Sliced as
                        // PLA but slot has PETG" warning when mapped to a PETG slot.
                        // B121: for support/interface rows (displayFileIndex ≥ size of
                        // sliceTimeColorMapping), fall back to displayFileIndex rather
                        // than 0. For a single-colour STL, canonical index 1 (support)
                        // was sliced on physical slot 1 (E2); using 0 incorrectly
                        // reports "Sliced as E1 material" for the support row.
                        val sliceTimeSlot = sliceTimeColorMapping?.getOrNull(displayFileIndex)
                            ?: displayFileIndex
                        // B128: prefer the actual sliced material (file-declared
                        // when applicable) so the mismatch check matches the
                        // slice; fall back to the slot preset when the caller
                        // didn't supply resolved materials.
                        val sliceTimeSlotMaterial = sliceTimeMaterials?.getOrNull(displayFileIndex)
                            ?: extruderPresets.firstOrNull { it.index == sliceTimeSlot }?.materialType
                        FilamentMappingRow(
                            fileIndex = displayFileIndex,
                            physicalSlotSpace = physicalSlotSpace,
                            fileColor = entry.color,
                            filamentMaterial = entry.materialType,
                            overrideMaterial = filamentMaterialOverrides[displayFileIndex],
                            sliceTimeSlotMaterial = sliceTimeSlotMaterial,
                            sourceLabel = if (slotNozzleRoutes.isNotEmpty() || requiredNozzleSides.isNotEmpty())
                                sliceTimeSlotMaterial?.takeIf { it.isNotBlank() } ?: sourceShortLabel(entry.source)
                            else sourceShortLabel(entry.source),
                            extruderPresets = extruderPresets,
                            selectedSlot = mapping.getOrElse(idx) { 0 },
                            requiredNozzleSide = requiredNozzleSides.getOrElse(idx) { NozzleSide.UNKNOWN },
                            slotNozzleRoutes = slotNozzleRoutes,
                            onSlotPicked = { slot ->
                                if (idx < mapping.size) mapping[idx] = slot
                            },
                        )
                    }
                }

                // Overlap chip — count filaments mapping to the same slot.
                val duplicateSlots = mapping.groupingBy { it }.eachCount()
                    .filterValues { it > 1 }.keys
                if (duplicateSlots.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            duplicateSlots.forEach { slot ->
                                val sharingIndices = mapping.mapIndexedNotNull { i, s ->
                                    if (s == slot) {
                                        // Use canonical fileIdx for the label
                                        // when the dialog is plate-narrowed.
                                        ((plateFileIndices?.getOrNull(i) ?: i) + 1)
                                    } else null
                                }
                                Text(
                                    "E${slot + 1} chosen for filaments ${sharingIndices.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            Text(
                                "These will print as the same physical filament — " +
                                    "the printer won't pause to swap unless you've set " +
                                    "that up separately.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Auto-suggest reset
                OutlinedButton(
                    onClick = {
                        val fresh = if (requiredNozzleSides.isNotEmpty()) {
                            autoSuggestSideAwareMapping(
                                canonicalList = canonicalList,
                                extruderPresets = extruderPresets,
                                requiredNozzleSides = requiredNozzleSides,
                                slotNozzleRoutes = slotNozzleRoutes,
                            )
                        } else {
                            autoSuggestMapping(canonicalList, extruderPresets)
                        }
                        mapping.clear()
                        mapping.addAll(fresh)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    androidx.compose.material3.Icon(
                        Icons.Default.AutoFixHigh, null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Auto-suggest", style = MaterialTheme.typography.labelMedium)
                }

                Spacer(Modifier.height(12.dp))

                if (validationMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            validationMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }

                FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(mapping.toList()) },
                        enabled = validationMessage == null,
                    ) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilamentMappingRow(
    fileIndex: Int,
    physicalSlotSpace: Boolean = false,
    fileColor: String,
    filamentMaterial: String?,
    overrideMaterial: String?,
    sliceTimeSlotMaterial: String?,
    sourceLabel: String?,
    extruderPresets: List<ExtruderPreset>,
    selectedSlot: Int,
    requiredNozzleSide: NozzleSide = NozzleSide.UNKNOWN,
    slotNozzleRoutes: Map<Int, BambuSlotNozzleRoute> = emptyMap(),
    onSlotPicked: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    // For the mismatch warning, resolve from the physical presets.
    val selectedPreset =
        extruderPresets.firstOrNull { it.index == selectedSlot } ?: extruderPresets.firstOrNull()

    // Phase 2.8 — material mismatch detection.
    // Reconstructs the effective material the G-code was sliced with, following
    // resolvePerFilamentTypeAndTemp's priority: explicit Prepare override →
    // slot-preset-at-slice-time → file-declared. Warns when the slot the user
    // has now picked in this dialog differs from that sliced-with material,
    // meaning the loaded spool's temperature profile won't match the G-code.
    val slotMaterial = selectedPreset?.materialType
    val slicedWithMaterial = resolveSlicedWithMaterial(
        overrideMaterial = overrideMaterial,
        sliceTimeSlotMaterial = sliceTimeSlotMaterial,
        filamentMaterial = filamentMaterial,
    )
    val mismatch = slicedWithMaterial != null
        && slotMaterial != null
        && !slicedWithMaterial.equals(slotMaterial, ignoreCase = true)
    val selectedRoute = slotNozzleRoutes[selectedSlot]
    val nozzleMismatch = !isBambuSlotCompatibleWithNozzle(requiredNozzleSide, selectedRoute)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                RoundedCornerShape(8.dp)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilamentPickerLayout(
            detailed = requiredNozzleSide != NozzleSide.UNKNOWN || selectedPreset?.displayLabel != null || selectedRoute != null,
            source = {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(parseHexColor(fileColor))
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                )
                Column(modifier = Modifier.weight(1f)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            // B144: a physical-slot row addresses nozzle E<n>, not a file filament.
                            if (physicalSlotSpace) "E${fileIndex + 1}" else "Filament ${fileIndex + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (requiredNozzleSide != NozzleSide.UNKNOWN) {
                            NozzleSidePill(requiredNozzleSide)
                        }
                    }
                    Text(
                        fileColor.uppercase(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (sourceLabel != null) {
                        Text(
                            sourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            fontSize = 10.sp,
                        )
                    }
                }
            },
        ) {
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = buildString {
                        append(selectedPreset?.label ?: "E1")
                        append(" · ")
                        append(selectedPreset?.materialType ?: "PLA")
                        selectedRoute?.takeIf { it.side != NozzleSide.UNKNOWN || it.switchable }?.let { route ->
                            append(" · ")
                            append(if (route.switchable) "FTS" else nozzleSideLabel(route.side).removeSuffix(" nozzle"))
                        }
                    },
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    selectedPreset?.let { parseHexColor(it.color) } ?: Color.White
                                )
                        )
                    },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodySmall,
                    singleLine = false
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    extruderPresets.forEach { preset ->
                        val route = slotNozzleRoutes[preset.index]
                        val compatible = isBambuSlotCompatibleWithNozzle(requiredNozzleSide, route)
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(parseHexColor(preset.color))
                                            .border(
                                                0.5.dp,
                                                MaterialTheme.colorScheme.outline,
                                                CircleShape
                                            )
                                    )
                                    Text(
                                        buildString {
                                            append("${preset.label} · ${preset.materialType}")
                                            route?.takeIf { it.side != NozzleSide.UNKNOWN || it.switchable }?.let {
                                                append(" · ")
                                                append(if (it.switchable) "FTS" else nozzleSideLabel(it.side).removeSuffix(" nozzle"))
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            },
                            enabled = compatible,
                            onClick = { onSlotPicked(preset.index); expanded = false }
                        )
                    }
                }
            }
        }
        if (mismatch) {
            // Material-mismatch chip — non-blocking advisory.
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(
                    "Sliced as $slicedWithMaterial but slot has $slotMaterial — temps may not match",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        if (nozzleMismatch) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(
                    "${selectedPreset?.label ?: "Selected slot"} feeds the " +
                        "${nozzleSideLabel(selectedRoute?.side ?: NozzleSide.UNKNOWN).lowercase()}; " +
                        "this filament is assigned to the ${nozzleSideLabel(requiredNozzleSide).lowercase()}.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

// A dialog creates a separate Android window. Keep the screen's display and font
// scaling so the row breakpoints and text measurements agree with its host.
@Composable
internal fun FilamentDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalDensity provides density, content = content)
    }
}

// Reserve space for both the source label and the picker's two icons.
// AMS labels and nozzle routes need a full line on phones.
@Composable
internal fun FilamentPickerLayout(
    detailed: Boolean,
    modifier: Modifier = Modifier,
    source: @Composable RowScope.() -> Unit,
    picker: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val sourceWidth = 42.dp + (if (detailed) 182.dp else 78.dp) * scale
        val pickerWidth = 106.dp + (if (detailed) 170.dp else 54.dp) * scale
        if (maxWidth >= sourceWidth + 8.dp + pickerWidth) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.width(sourceWidth), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp), content = source)
                Box(Modifier.weight(1f)) { picker() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp), content = source)
                picker()
            }
        }
    }
}

@Composable
private fun NozzleSidePill(side: NozzleSide) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        shape = RoundedCornerShape(50),
    ) {
        Text(
            nozzleSideLabel(side),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            fontSize = 9.sp,
        )
    }
}

/**
 * B118 — pure helper for the Map & Print dialog's "Sliced as X but slot has Y"
 * warning. Mirrors [com.u1.slicer.data.resolvePerFilamentTypeAndTemp]'s
 * cascade so the dialog's reported material agrees with what the slicer
 * actually used.
 *
 * Caller is responsible for resolving `sliceTimeSlotMaterial` from the
 * extruder presets, using the slot-0 default when `sliceTimeColorMapping`
 * is null or has no entry at the row's fileIndex — matching the resolver's
 * `colorMapping?.getOrNull(i) ?: 0`.
 *
 * Reported by DC15 (Discord 2026-05-16): single-colour 3MF (Jumping_frog)
 * sliced with E1=PETG showed "Sliced as PLA but slot has PETG" when the user
 * mapped to a PETG slot at print time, because the helper was falling
 * through to the file's declared material instead of consulting the slot
 * preset that the slicer had actually used.
 */
internal fun resolveSlicedWithMaterial(
    overrideMaterial: String?,
    sliceTimeSlotMaterial: String?,
    filamentMaterial: String?,
): String? = overrideMaterial ?: sliceTimeSlotMaterial ?: filamentMaterial

private fun sourceShortLabel(source: FilamentSource): String? = when (source) {
    FilamentSource.PAINT_DERIVED -> "paint segment"
    FilamentSource.LAYER_TOOL -> "layer tool"
    FilamentSource.STL_DEFAULT -> "STL default"
    FilamentSource.OBJECT_DEFAULT -> "object default"
    FilamentSource.FILE_COLOUR -> null  // most common, hide label
    FilamentSource.SUPPORT_FILAMENT -> "support"
    FilamentSource.PHYSICAL_SLOT -> null  // B144: physical-slot row, title already reads "E<n>"
}

/**
 * Visible for testing — auto-suggests a [colorMapping] from the canonical
 * list against the user's extruder presets via colour-distance match. This
 * is exactly the same logic as today's slice-time
 * [findClosestExtruder]-driven flow, but applied at print time so the
 * user always sees and confirms the suggestion before the G-code uploads.
 */
internal fun autoSuggestMapping(
    canonicalList: CanonicalFilamentList,
    extruderPresets: List<ExtruderPreset>,
): List<Int> = if (extruderPresets.any { it.displayLabel != null }) {
    // Loaded AMS spools in Prepare have no nozzle constraint until send time.
    autoSuggestSideAwareMapping(canonicalList, extruderPresets, emptyList(), emptyMap())
} else canonicalList.filaments.map { entry ->
    findClosestExtruder(entry.color, extruderPresets)?.index ?: 0
}

/**
 * Upload-Only confirmation sheet (2026-06-03). The send-to-hold path ships
 * the CANONICAL G-code body and lets the printer's Filament Setup map it, so
 * there is no in-app slot picker here — this read-only sheet just confirms
 * the upload and tells the user the printer will ask for nozzle assignment.
 *
 * @param canonicalList The file's canonical filament list (colour + material).
 * @param plateFileIndices When plate-narrowed, the canonical fileIdx per row
 *   (for "Filament N" labels matching Prepare); null → positional.
 * @param modelName Shown as the sheet subtitle.
 * @param slicedMaterials Resolved per-canonical-fileIndex material the G-code
 *   was actually sliced with (slot presets / Prepare overrides win over the
 *   file-declared material). Indexed by canonical fileIndex. When present it is
 *   shown instead of the file-declared `entry.materialType`, so the sheet
 *   matches the Per-Extruder slice summary (e.g. PETG, not the file's PLA).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UploadConfirmationDialog(
    canonicalList: CanonicalFilamentList,
    plateFileIndices: List<Int>? = null,
    modelName: String? = null,
    slicedMaterials: List<String>? = null,
    physicalToolSpace: Boolean = false,
    requiredNozzleSides: List<NozzleSide> = emptyList(),
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    title: String = "Upload to printer",
    noteText: String? = null,
    confirmLabel: String = "Upload",
) {
    FilamentDialog(onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (!modelName.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        modelName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(canonicalList.filaments) { idx, entry ->
                        val displayFileIndex = plateFileIndices?.getOrNull(idx) ?: idx
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(entry.color))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        if (physicalToolSpace) "E${displayFileIndex + 1}" else "Filament ${displayFileIndex + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    requiredNozzleSides.getOrNull(idx)
                                        ?.takeIf { it != NozzleSide.UNKNOWN }
                                        ?.let { NozzleSidePill(it) }
                                }
                                Text(
                                    // Show what the G-code was sliced with (slot
                                    // preset / override wins), matching the
                                    // Per-Extruder summary; fall back to the
                                    // file-declared material only if unresolved.
                                    slicedMaterials?.getOrNull(displayFileIndex)
                                        ?: entry.materialType ?: "—",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        noteText ?: if (physicalToolSpace) {
                            "This file already contains E-slot tool changes. Keep the printer's filament assignment matched to these slots when starting it from storage."
                        } else {
                            "When you start this print on the printer, it will ask you to assign each colour to a nozzle."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                Spacer(Modifier.height(12.dp))
                FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onConfirm) { Text(confirmLabel) }
                }
            }
        }
    }
}
