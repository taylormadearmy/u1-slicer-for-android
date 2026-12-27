package com.u1.slicer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

internal fun layerWindow(first: String, last: String, total: Int, parsed: Int): Pair<Int, Int>? {
    val lo = first.trim().toIntOrNull() ?: return null
    val hi = last.trim().toIntOrNull() ?: return null
    if (parsed < 1 || lo !in 1..total || hi !in lo..total) return null
    // Invert computeDisplayLayer's floor mapping, including repeated labels.
    fun nearest(layer: Int): Int {
        val upper = (((layer.toLong() * parsed + total - 1) / total) - 1).toInt()
        if (upper == 0) return 0
        val below = computeDisplayLayer(upper - 1, total, parsed)
        val above = computeDisplayLayer(upper, total, parsed)
        return if (layer - below < above - layer) upper - 1 else upper
    }
    return (if (lo == 1) 0 else nearest(lo)) to (if (hi == total) parsed - 1 else nearest(hi))
}

@Composable
internal fun PreviewLayers(
    low: Int, high: Int, total: Int, parsed: Int, simplified: Boolean,
    onChange: (Int, Int) -> Unit,
) {
    if (parsed == 0) return
    val from = computeDisplayLayer(low, total, parsed)
    val to = computeDisplayLayer(high, total, parsed)
    var editing by remember { mutableStateOf(false) }
    Column {
        if (simplified) Text(
            "Simplified preview · Export includes all moves",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        if (parsed > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { editing = true }, modifier = Modifier.weight(1f)) {
                Text("Layers $from–$to of $total")
            }
            if (low != 0 || high != parsed - 1) {
                TextButton(onClick = { onChange(0, parsed - 1) }) { Text("Show all") }
            }
        }
    }
    if (editing) {
        var first by remember { mutableStateOf(from.toString()) }
        var last by remember { mutableStateOf(to.toString()) }
        val range = layerWindow(first, last, total, parsed)
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Inspect layers") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(first, { first = it }, label = { Text("First layer") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(last, { last = it }, label = { Text("Last layer") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    if (range == null) Text("Enter layers 1 to $total in ascending order.", color = MaterialTheme.colorScheme.error)
                    else if (total != parsed) Text("Nearest available range: ${computeDisplayLayer(range.first, total, parsed)}–${computeDisplayLayer(range.second, total, parsed)}")
                }
            },
            confirmButton = {
                TextButton(enabled = range != null, onClick = {
                    range?.let { onChange(it.first, it.second) }
                    editing = false
                }) { Text("Show layers") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } }
        )
    }
}
