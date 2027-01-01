package com.u1.slicer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.u1.slicer.gcode.PrintInsights

@Composable
internal fun PrintInsightsButton(
    insights: PrintInsights,
    total: Int,
    parsed: Int,
    layer: com.u1.slicer.gcode.GcodeLayer,
    displayLayer: Int,
    simplified: Boolean,
    onChange: (Int, Int) -> Unit,
) {
    var open by remember(insights) { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("Inspect") }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("G-code details") },
        text = {
            LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val range = insights.firstLayerRange
                val hasSpeeds = insights.wallPeak != null || insights.infillPeak != null
                if (hasSpeeds || range != null) {
                    item {
                        Text("First layer", style = MaterialTheme.typography.titleMedium)
                        insights.wallPeak?.let { Text("Walls  %.1f mm/s".format(it)) }
                        insights.infillPeak?.let { Text("Infill and bottom surfaces  %.1f mm/s".format(it)) }
                        if (hasSpeeds) Text("Peak requested speeds for linear extrusion moves. Actual speeds depend on printer limits.",
                            style = MaterialTheme.typography.bodySmall)
                        if (range != null && range.first >= 0 && range.last < parsed) {
                            OutlinedButton(onClick = {
                                open = false
                                onChange(range.first, range.last)
                            }) { Text("Show first layer only") }
                        }
                    }
                }
                item { MoveInspector(layer, displayLayer, simplified) }
                if (insights.transitionCount > 0) {
                    item {
                        Text("Tool changes · ${insights.transitionCount}", style = MaterialTheme.typography.titleMedium)
                        Text("Select a change to isolate its preview layer. T numbers are G-code tools before printer mapping.",
                            style = MaterialTheme.typography.bodySmall)
                        if (insights.transitionCount > insights.transitions.size) {
                            Text("Showing the first ${insights.transitions.size} changes.")
                        }
                    }
                    items(insights.transitions) { change ->
                        val changeLayer = computeDisplayLayer(change.layerIndex, total, parsed)
                        OutlinedButton(onClick = {
                            open = false
                            onChange(change.layerIndex, change.layerIndex)
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text("T${change.from} → T${change.to}  ·  Layer $changeLayer  ·  Line ${change.line}")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } }
    )
}
