package com.u1.slicer.ui

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.u1.slicer.data.OverrideMode
import com.u1.slicer.data.OverrideValue
import com.u1.slicer.data.SliceConfig
import com.u1.slicer.data.SlicingOverrides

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
    val enabled = if (overrides.supports.mode == OverrideMode.USE_FILE) {
        source["enable_support"]?.toString()?.let { it == "1" || it.equals("true", true) }
    } else null
    if (!(enabled ?: resolved.supportEnabled)) return null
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
