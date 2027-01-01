package com.u1.slicer

import com.u1.slicer.SlicerViewModel.FilamentOverride
import com.u1.slicer.data.ExtruderPreset
import com.u1.slicer.data.FilamentNozzleChoice
import com.u1.slicer.data.FilamentProfile
import java.io.InputStream

internal const val FLOW_SPEED = "filament_max_volumetric_speed"
internal const val FLOW_RATIO = "filament_flow_ratio"

internal data class FlowPreset(val speed: Float, val ratio: Float, val origin: String)

internal class FlowCatalogue(stream: InputStream) {
    private val rows = stream.bufferedReader().useLines { lines ->
        lines.associate { line ->
            val (printer, material, speed, ratio, name) = line.split('\t')
            (printer to material) to FlowPreset(speed.toFloat(), ratio.toFloat(), name)
        }
    }

    fun lookup(printer: String, diameter: Float, material: String): FlowPreset {
        val type = material.trim().uppercase()
        rows[printer to type]?.let { return it }
        val bambu = printer.startsWith("Bambu Lab ")
        if (bambu && diameter == 0.2f) rows["BBL02" to type]?.let { return it }
        val base = (if (bambu) rows["BBL" to type] else null) ?: rows["*" to type]
        if (base == null) return FlowPreset(2f, 1f, "Orca fallback")
        if (diameter < 0.4f) return base.copy(speed = minOf(2f, base.speed), origin = "Small nozzle fallback")
        return base
    }
}

private fun Map<String, Any>.flowValues(key: String): List<String> = when (val raw = get(key)) {
    is List<*> -> raw.map { it.toString().trim() }
    null -> emptyList()
    else -> raw.toString().split(',', ';').map { it.trim() }
}

private fun List<String>.at(index: Int) = getOrNull(index) ?: singleOrNull()

/** Both the editor and slice path resolve each field independently, without filling from a neighbouring tool. */
internal class FilamentFlows(
    private val catalogue: FlowCatalogue,
    private val printer: String,
    private val diameter: Float,
    project: Map<String, Any>,
    private val presets: List<ExtruderPreset>,
    private val library: List<FilamentProfile>,
) {
    private val materials = project.flowValues("filament_type")
    private val speeds = project.flowValues(FLOW_SPEED)
    private val ratios = project.flowValues(FLOW_RATIO)

    private fun resolve(
        type: String, index: Int, slot: Int, ratio: Boolean,
        choice: FilamentNozzleChoice? = null, excludedId: Long? = null,
        editingSourceRow: Boolean = false,
    ): Pair<Float, String> {
        fun Float?.valid() = this?.takeIf { it.isFinite() && it > 0 && (!ratio || it <= 2) }
        fun FilamentProfile.value() = (if (ratio) flowRatio else maxVolumetricSpeed).valid()
        if (choice != null) {
            (if (ratio) choice.flowRatio else choice.maxVolumetricSpeed).valid()?.let { return it to choice.name }
        }
        val sourceType = materials.at(index)
        // Preserve the U1 safety overlay for imported volumetric speeds.
        if ((ratio || !printer.startsWith("Snapmaker U1 (")) &&
            (editingSourceRow || sourceType.isNullOrBlank() || type.equals(sourceType, true))) {
            (if (ratio) ratios else speeds).at(index)?.toFloatOrNull().valid()?.let { return it to "project" }
        }
        val id = presets.firstOrNull { it.index == slot }?.filamentProfileId
        val matching = library.filter { it.id != excludedId && it.material.equals(type, true) }
        for (profile in listOfNotNull(matching.firstOrNull { it.id == id }, matching.firstOrNull { it.isDefault })) {
            profile.value()?.let { return it to profile.name }
        }
        val preset = catalogue.lookup(printer, diameter, type)
        return (if (ratio) preset.ratio else preset.speed) to preset.origin
    }

    fun settings(types: List<String>, edits: Map<Int, FilamentOverride>, slots: List<Int>?): Map<String, List<String>> {
        val choices = edits.nozzleChoices()
        fun values(ratio: Boolean) = types.mapIndexed { i, type ->
            val material = edits[i]?.materialType ?: materials.at(i)?.ifBlank { null } ?: type
            // Imported settings belong to the file row even after a material-only edit.
            resolve(material, i, slots?.getOrNull(i) ?: i, ratio, choices[i],
                editingSourceRow = edits[i]?.materialType != null).first.toString()
        }
        return mapOf(FLOW_SPEED to values(false), FLOW_RATIO to values(true))
    }

    fun hint(material: String, id: Long?, ratio: Boolean): String {
        val indices = (0 until maxOf(1, materials.size, speeds.size, ratios.size, presets.size))
            .filter { materials.at(it).let { t -> t.isNullOrBlank() || t.equals(material, true) } }
            .ifEmpty { listOf(0) }
        return indices.map { resolve(material, it, it, ratio, excludedId = id) }.distinct()
            .joinToString { (value, origin) -> "$value ($origin)" }
    }
}

internal fun Map<String, Any>.nativeFlow(key: String, count: Int, start: Int): FloatArray {
    val values = flowValues(key)
    return FloatArray(count) { i -> values.getOrElse(start + i) { values.last() }.toFloat() }
}
