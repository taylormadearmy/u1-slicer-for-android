package com.u1.slicer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.u1.slicer.gcode.KlipperCommandFinding
import com.u1.slicer.machine.GcodeFlavor
import com.u1.slicer.slice.SliceTargetFamily
import com.u1.slicer.slice.SlicerTarget

internal fun klipperCompatibilitySummary(
    target: SlicerTarget,
    flavor: GcodeFlavor,
    findings: List<KlipperCommandFinding>,
): String? {
    if (flavor != GcodeFlavor.KLIPPER || target.family == SliceTargetFamily.BAMBU ||
        target == SlicerTarget.GenericMarlin || findings.isEmpty()) return null
    return findings.joinToString(" · ") { "${it.command} (line ${it.line})" }
}

@Composable
internal fun KlipperCompatibilityNotice(
    target: SlicerTarget,
    flavor: GcodeFlavor,
    findings: List<KlipperCommandFinding>,
) {
    val summary = klipperCompatibilitySummary(target, flavor, findings) ?: return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Check Klipper compatibility", style = MaterialTheme.typography.titleSmall)
            Text(summary, style = MaterialTheme.typography.labelLarge)
            Text(
                "These Marlin commands may need Klipper macros. Check your printer configuration before printing. The G-code is unchanged.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
