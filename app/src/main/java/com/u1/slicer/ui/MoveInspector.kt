package com.u1.slicer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.u1.slicer.gcode.GcodeLayer
import com.u1.slicer.gcode.GcodeMove
import com.u1.slicer.gcode.MoveType
import kotlin.math.roundToInt
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

internal fun GcodeMove.xyDistance() = hypot(x1.toDouble() - x0, y1.toDouble() - y0)

internal data class PathTotals(val printing: Double, val travel: Double)

internal fun GcodeLayer.pathTotals(): PathTotals {
    var printing = 0.0
    var travel = 0.0
    for (move in moves) {
        if (move.type == MoveType.TRAVEL) travel += move.xyDistance() else printing += move.xyDistance()
    }
    return PathTotals(printing, travel)
}

internal fun GcodeMove.inspectionLabel(): String {
    // A travel move inherits the previous TYPE comment. Don't label it as
    // though the printer were still extruding a wall or support.
    val feature = when {
        type == MoveType.TRAVEL -> "Travel"
        featureLabel.isBlank() || featureLabel == "OTHER" -> "Extrusion"
        else -> featureLabel.take(80)
    }
    val source = if (lineNumber > 0) "Line $lineNumber · " else ""
    // For manual swaps the preview index represents a colour segment.
    return "${source}$feature · Preview tool T$extruder"
}

/** Keep the full layer scan off the UI thread and independent of slider changes. */
@Composable
internal fun MoveInspector(layer: GcodeLayer, displayLayer: Int, simplified: Boolean) {
    val moves = layer.moves
    Column(Modifier.fillMaxWidth()) {
        Text("Layer $displayLayer · Z %.3f mm".format(layer.z), style = MaterialTheme.typography.titleMedium)
        if (simplified) {
            Text("Only sampled moves are available.", style = MaterialTheme.typography.bodySmall)
        }
        if (moves.isEmpty()) {
            Text("No preview moves on this layer.")
        } else {
            MoveDetails(layer)
            if (!simplified) {
                val totals by produceState<PathTotals?>(null, layer) {
                    value = null
                    value = withContext(Dispatchers.Default) { layer.pathTotals() }
                }
                totals?.let {
                    Text("Layer XY paths · Printing %.1f mm · Travel %.1f mm".format(it.printing, it.travel),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun MoveDetails(layer: GcodeLayer) {
    val moves = layer.moves
    var position by rememberSaveable(layer.index, moves.size) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth()) {
        val index = position.coerceIn(moves.indices)
        val move = moves[index]
        Text("Move ${index + 1} of ${moves.size}")
        if (moves.size > 1) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = index > 0, onClick = { position = index - 1 }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Previous move")
                }
                Slider(
                    value = index.toFloat(),
                    onValueChange = { position = it.roundToInt().coerceIn(moves.indices) },
                    valueRange = 0f..moves.lastIndex.toFloat(),
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Move number" },
                )
                IconButton(enabled = index < moves.lastIndex, onClick = { position = index + 1 }) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next move")
                }
            }
        }
        Text(move.inspectionLabel())
        val feed = if (move.requestedMmPerSecond > 0f)
            " · Requested %.1f mm/s".format(move.requestedMmPerSecond) else ""
        Text("XY %.3f mm".format(move.xyDistance()) + feed, style = MaterialTheme.typography.bodySmall)
        Text("From   X %.3f   Y %.3f mm".format(move.x0, move.y0), style = MaterialTheme.typography.bodySmall)
        Text("To        X %.3f   Y %.3f mm".format(move.x1, move.y1), style = MaterialTheme.typography.bodySmall)
    }
}
