package com.u1.slicer

import com.u1.slicer.SlicerViewModel.FilamentOverride
import com.u1.slicer.data.FilamentNozzleChoice
import com.u1.slicer.data.SliceConfig

// Keep both layers together through machine-limit checks, embedding, JNI and export.
// Values from the bundled bambu_profile_chain/fdm_filament_pc.json.
internal val defaultPcNozzle = FilamentNozzleChoice("PC", "PC", 280, 270)

internal fun Map<Int, FilamentOverride>.nozzleChoices(): Map<Int, FilamentNozzleChoice> =
    mapNotNull { (index, edit) ->
        val choice = edit.nozzleChoice?.takeIf { it.material == edit.materialType }
            ?: edit.materialType?.takeIf { it.equals("PC", ignoreCase = true) }
                ?.let { defaultPcNozzle.copy(material = it) }
        choice?.let { index to it }
    }.toMap()

/**
 * Raw geometry reads JNI arrays directly. Bambu also reapplies these temperatures
 * after loading an embedded profile. A file edit must reach both paths without
 * changing the physical slot preset or overriding a different filament.
 */
internal fun applyPrepareNozzleTemperatures(
    config: SliceConfig,
    edits: Map<Int, FilamentOverride>,
    singleSourceIndex: Int? = null,
): SliceConfig {
    val count = config.extruderCount
    fun editAt(index: Int) = edits[singleSourceIndex ?: index]
    if ((0 until count).none { editAt(it)?.materialType != null }) return config
    val choices = edits.nozzleChoices()
    val types = Array(count) { index ->
        editAt(index)?.materialType ?: config.filamentTypes.getOrNull(index) ?: config.filamentType
    }
    val temps = IntArray(count) { index ->
        choices[singleSourceIndex ?: index]?.temperature
            ?: editAt(index)?.materialType?.let(::nozzleTempDefaultForMaterial)
            ?: config.extruderTemps.getOrNull(index) ?: config.nozzleTemp
    }
    val firstTemps = IntArray(count) { index ->
        if (editAt(index)?.materialType == null) {
            config.filamentNozzleTempInitialLayers.getOrNull(index) ?: temps[index]
        } else {
            choices[singleSourceIndex ?: index]?.firstLayerTemperature ?: temps[index]
        }
    }
    return config.copy(
        filamentType = types.first(),
        filamentTypes = types,
        nozzleTemp = temps.first(),
        extruderTemps = temps,
        filamentNozzleTempInitialLayers = firstTemps,
    )
}
