package com.u1.slicer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.u1.slicer.gcode.GcodeLayer

/** Preview layers can be empty after stride sampling. Only match a retained XY move. */
internal fun layerForLine(layers: List<GcodeLayer>, input: String): Int? {
    val line = input.trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
    for ((index, layer) in layers.withIndex()) {
        val last = layer.moves.lastOrNull() ?: continue
        if (last.lineNumber >= line) {
            return index.takeIf { layer.moves.binarySearchBy(line) { it.lineNumber } >= 0 }
        }
    }
    return null
}

internal fun nextPlaybackLayer(current: Int, count: Int): Int {
    if (current >= count - 1) return 0
    // Keep playback under about a minute even on very tall or Z-hop heavy files.
    return (current + (count + 599) / 600).coerceAtMost(count - 1)
}

internal fun layerWindow(first: String, last: String, total: Int, parsed: Int): Pair<Int, Int>? {
    val lo = first.trim().toIntOrNull() ?: return null
    val hi = last.trim().toIntOrNull() ?: return null
    if (parsed < 1 || lo !in 1..total || hi !in lo..total) return null
    // computeDisplayLayer floors the scaled label and clamps leading zeroes to 1.
    fun firstAtOrAbove(layer: Int) = (((layer.toLong() * parsed + total - 1) / total) - 1).toInt()
    if (parsed >= total) {
        // Include every parsed entry with the requested label, even at a Z hop.
        val start = if (lo == 1) 0 else firstAtOrAbove(lo)
        val end = if (hi == total) parsed - 1 else firstAtOrAbove(hi + 1) - 1
        return start to end
    }
    // Sampling can omit a label altogether. Use the nearest available label.
    fun nearest(layer: Int): Int {
        val upper = firstAtOrAbove(layer)
        if (upper == 0) return 0
        val below = computeDisplayLayer(upper - 1, total, parsed)
        val above = computeDisplayLayer(upper, total, parsed)
        return if (layer - below < above - layer) upper - 1 else upper
    }
    return (if (lo == 1) 0 else nearest(lo)) to (if (hi == total) parsed - 1 else nearest(hi))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreviewLayers(
    low: Int, high: Int, total: Int, parsed: Int, simplified: Boolean,
    gcode: com.u1.slicer.gcode.ParsedGcode? = null,
    onChange: (Int, Int) -> Unit,
) {
    if (parsed == 0) return
    val from = computeDisplayLayer(low, total, parsed)
    val to = computeDisplayLayer(high, total, parsed)
    var editing by remember { mutableStateOf(false) }
    var playing by remember(gcode) { mutableStateOf(false) }
    val change by rememberUpdatedState(onChange)
    LaunchedEffect(playing, low, high) {
        if (!playing) return@LaunchedEffect
        if (low != 0 || high == parsed - 1) {
            playing = false
        } else {
            delay(100)
            change(0, nextPlaybackLayer(high, parsed))
        }
    }
    Column {
        if (simplified) Text(
            "Simplified preview · Export includes all moves",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (parsed > 1 && gcode != null) IconButton(onClick = {
                if (!playing && (low != 0 || high == parsed - 1)) onChange(0, 0)
                playing = !playing
            }) {
                if (playing) Icon(Icons.Default.Pause, "Pause layer playback")
                else Icon(Icons.Default.PlayArrow, "Play layers")
            }
            if (parsed > 1) TextButton(onClick = { playing = false; editing = true }) {
                Text("Layers $from–$to of $total")
            }
            val layer = gcode?.layers?.getOrNull(high)
            if (!playing && layer != null && gcode.insights != null) {
                PrintInsightsButton(gcode.insights, total, parsed, layer, to, simplified, onChange)
            }
            if (low != 0 || high != parsed - 1) {
                TextButton(onClick = { onChange(0, parsed - 1) }) { Text("Show all") }
            }
        }
    }
    if (editing) {
        var first by remember { mutableStateOf(from.toString()) }
        var last by remember { mutableStateOf(to.toString()) }
        var byLine by remember { mutableStateOf(false) }
        var line by remember { mutableStateOf("") }
        val range = if (byLine) layerForLine(gcode?.layers.orEmpty(), line)?.let { it to it }
            else layerWindow(first, last, total, parsed)
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Inspect layers") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (gcode != null) TextButton(onClick = { byLine = !byLine }) {
                        Text(if (byLine) "Enter layer range" else "Find layer by G-code line")
                    }
                    if (byLine) {
                        OutlinedTextField(line, { line = it }, label = { Text("G-code line") },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        Text(if (range == null) "Enter the line number of an XY move stored in this preview."
                            else "Layer ${computeDisplayLayer(range.first, total, parsed)}")
                    } else {
                        OutlinedTextField(first, { first = it }, label = { Text("First layer") },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        OutlinedTextField(last, { last = it }, label = { Text("Last layer") },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        if (range == null) Text("Enter layers 1 to $total in ascending order.", color = MaterialTheme.colorScheme.error)
                        else if (total > parsed) Text("Nearest available range: ${computeDisplayLayer(range.first, total, parsed)}–${computeDisplayLayer(range.second, total, parsed)}")
                    }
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
