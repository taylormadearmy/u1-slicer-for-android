package com.u1.slicer.ui

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.u1.slicer.data.OverrideMode
import com.u1.slicer.data.ExtruderPreset
import com.u1.slicer.data.OverrideValue
import com.u1.slicer.data.SliceConfig
import com.u1.slicer.data.SlicingOverrides

private fun supportsEnabled(resolved: SliceConfig, overrides: SlicingOverrides, source: Map<String, Any>): Boolean {
    if (overrides.supports.mode != OverrideMode.USE_FILE) return resolved.supportEnabled
    return when (source["enable_support"]?.toString()?.lowercase()) {
        "1", "true" -> true
        "0", "false" -> false
        else -> resolved.supportEnabled
    }
}

internal data class MixedSupport(val base: ExtruderPreset, val contact: ExtruderPreset, val baseValue: Int)

internal fun mixedSupport(
    config: SliceConfig, overrides: SlicingOverrides, source: Map<String, Any>,
    presets: List<ExtruderPreset>, mapping: List<Int>?, filamentCount: Int?
): MixedSupport? {
    val resolved = overrides.resolveInto(config)
    if (!supportsEnabled(resolved, overrides, source)) return null
    fun value(mode: OverrideMode, key: String, fallback: Int) =
        if (mode == OverrideMode.USE_FILE) source[key]?.toString()?.toIntOrNull() ?: fallback else fallback
    val base = value(overrides.supportFilament.mode, "support_filament", resolved.supportFilament)
    val contact = value(overrides.supportInterfaceFilament.mode, "support_interface_filament", resolved.supportInterfaceFilament)
    if (base <= 0 || contact <= 0 || base == contact) return null
    val options = buildSupportFilamentOptions(presets, mapping, filamentCount)
    fun preset(id: Int): ExtruderPreset? {
        val slot = mapping?.getOrNull(id - 1) ?: options.indexOfFirst { it.configValue == id }
        return presets.firstOrNull { it.index == slot && it.materialType.isNotBlank() }
    }
    val a = preset(base) ?: return null
    val b = preset(contact) ?: return null
    return if (a.materialType.trim().equals(b.materialType.trim(), true)) null else MixedSupport(a, b, base)
}

@Composable
internal fun MixedSupportAdvice(mix: MixedSupport, overrides: SlicingOverrides, onChange: (SlicingOverrides) -> Unit) {
    val base = "E${mix.base.index + 1} (${mix.base.materialType})"
    val contact = "E${mix.contact.index + 1} (${mix.contact.materialType})"
    Text("Supports use $base and contact layers use $contact. Keep this pairing for a separate interface material, or match them to reduce tool changes.")
    TextButton(onClick = {
        onChange(overrides.copy(supportInterfaceFilament = OverrideValue(OverrideMode.OVERRIDE, mix.baseValue)))
    }) { Text("Use support filament for contact layers across projects") }
}

internal fun lightningSupportAdvice(
    config: SliceConfig, overrides: SlicingOverrides, source: Map<String, Any>
): String? {
    val pattern = when (overrides.supportPattern.mode) {
        OverrideMode.USE_FILE -> source["support_base_pattern"]?.toString()
        OverrideMode.ORCA_DEFAULT -> null
        OverrideMode.OVERRIDE -> overrides.supportPattern.value
    }
    if (pattern != "lightning") return null
    val resolved = overrides.resolveInto(config)
    if (!supportsEnabled(resolved, overrides, source)) return null
    val type = if (overrides.supportType.mode == OverrideMode.USE_FILE) {
        source["support_type"]?.toString() ?: resolved.supportType
    } else resolved.supportType
    val tree = type.startsWith("tree")
    val style = source["support_style"]?.toString()
    if (tree && style in setOf("tree_slim", "tree_strong", "tree_hybrid")) return null
    return "Lightning support bases require Tree Slim, Strong or Hybrid. " +
        if (tree) "Organic trees may use a different base pattern." else "Normal supports may use Rectilinear instead."
}

@Composable
internal fun SupportPatternAdvice(
    config: SliceConfig, overrides: SlicingOverrides, source: Map<String, Any>,
    onChange: (SlicingOverrides) -> Unit
) {
    val message = lightningSupportAdvice(config, overrides, source) ?: return
    Text(message)
    TextButton(onClick = {
        onChange(overrides.copy(supportPattern = OverrideValue(OverrideMode.OVERRIDE, "default")))
    }) { Text("Use default support base across projects") }
}
