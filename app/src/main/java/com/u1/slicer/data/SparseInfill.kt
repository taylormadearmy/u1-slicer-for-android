package com.u1.slicer.data

/** Orca wire values shared by both pickers and the profile writers. */
object SparseInfill {
    const val KEY = "sparse_infill_pattern"
    val choices = listOf(
        "gyroid" to "Gyroid",
        "grid" to "Grid",
        "line" to "Line",
        "honeycomb" to "Honeycomb",
        "cubic" to "Cubic",
        "triangles" to "Triangles",
        "rectilinear" to "Rectilinear",
        "adaptivecubic" to "Adaptive cubic",
        "lightning" to "Lightning",
        "crosshatch" to "Crosshatch",
        "tpmsd" to "TPMS-D",
        "tpmsfk" to "TPMS-FK",
    )

    // Global overrides also apply to raw STL. The packaged pre-v6 bridge maps
    // any other raw pattern to Gyroid, even if an embedded profile accepts it.
    private val legacyChoices = choices.filter { it.first in setOf("grid", "gyroid", "line", "honeycomb", "rectilinear") }

    fun choicesFor(version: String) = when {
        version.startsWith("Snapmaker Orca 2.4.3 (") -> choices
        version.startsWith("Mainline Orca 2.5.4 (") -> choices
        else -> legacyChoices
    }

    // Preserve other Orca patterns from imported profiles, including hyphenated names.
    fun canonical(value: String): String {
        val token = value.trim().lowercase().filterNot { it in "_- " }
        if (token == "lines") return "line"
        return choices.firstOrNull { it.first == token }?.first ?: value
    }

    fun label(value: String): String {
        val key = canonical(value)
        return choices.firstOrNull { it.first == key }?.second ?: value
    }

    fun normalizeSetting(key: String, value: Any): Any = when {
        key != KEY -> value
        value is String -> canonical(value)
        value is List<*> -> value.map { if (it is String) canonical(it) else it }
        else -> value
    }
}
