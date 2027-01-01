package com.u1.slicer.ui.printer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.u1.slicer.data.Printer
import com.u1.slicer.network.BedMesh
import com.u1.slicer.network.BedMeshRequest
import kotlinx.coroutines.CancellationException

@Composable
internal fun BedMeshButton(printer: Printer, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) { Text("Bed mesh") }
    if (!open) return
    var revision by remember { mutableIntStateOf(0) }
    var reference by remember { mutableStateOf<BedMesh?>(null) }
    var mesh by remember(revision) { mutableStateOf<BedMesh?>(null) }
    var error by remember(revision) { mutableStateOf<String?>(null) }
    val request = remember(revision) {
        runCatching { BedMeshRequest(printer.moonrakerUrl, printer.apiKey) }.getOrNull()
    }
    DisposableEffect(request) { onDispose { request?.cancel() } }
    LaunchedEffect(revision, request) {
        if (request == null) {
            error = "Check the printer address."
            return@LaunchedEffect
        }
        try {
            mesh = request.fetch()
            if (mesh == null) error = "No active bed mesh. Check that your printer supports bed leveling and has a mesh loaded."
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "Could not read the bed mesh. Check the printer connection and API key."
        }
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Bed mesh") },
        text = {
            val scroll = rememberScrollState()
            Column(Modifier.verticalScroll(scroll)) {
                val current = mesh
                when {
                    current != null -> MeshAnalysis(current, reference, scroll) { reference = it }
                    error != null -> Text(error.orEmpty())
                    else -> CircularProgressIndicator()
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
        dismissButton = { TextButton(onClick = { revision++ }) { Text("Refresh") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BedMeshChart(mesh: BedMesh) {
    val initialYaw = -0.55f
    val initialTilt = 0.75f
    var yaw by remember(mesh) { mutableFloatStateOf(initialYaw) }
    var tilt by remember(mesh) { mutableFloatStateOf(initialTilt) }
    var zoom by remember(mesh) { mutableFloatStateOf(1f) }
    var selected by remember(mesh) { mutableStateOf<MeshPoint?>(null) }
    val points = remember(mesh, yaw, tilt, zoom) { mesh.project(yaw, tilt, zoom) }
    val faces = remember(points) { meshFaces(points, mesh.columns) }
    val reading = selected?.let { p ->
        val label = mesh.bounds?.run {
            "X %.1f  Y %.1f".format(minX + (maxX - minX) * p.col / (mesh.columns - 1),
                minY + (maxY - minY) * p.row / (mesh.rows - 1))
        } ?: "Row ${p.row + 1}, column ${p.col + 1}"
        "$label  ·  Z %.3f mm".format(p.z)
    }
    val blue = Color(0xff2875d2)
    val middle = Color(0xff56c7b5)
    val orange = Color(0xffec763e)
    fun tint(z: Float): Color {
        val f = mesh.fraction(z).coerceIn(0f, 1f)
        return if (f < 0.5f) lerp(blue, middle, 2 * f) else lerp(middle, orange, 2 * f - 1)
    }
    val kind = if (mesh.interpolated) "interpolated" else "probed"
    Text(listOf(mesh.profile, "${mesh.columns} × ${mesh.rows} $kind").filter { it.isNotBlank() }.joinToString(" · "))
    Text("Height range %.3f mm".format(mesh.high - mesh.low), style = MaterialTheme.typography.titleMedium)
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clipToBounds()
        .semantics {
            contentDescription = "3D bed mesh"
            stateDescription = reading ?: "No point selected"
            val index = selected?.let { it.row * mesh.columns + it.col }
            customActions = buildList {
                if (index == null || index < points.lastIndex) add(CustomAccessibilityAction("Next point") {
                    selected = points[(index ?: -1) + 1]
                    true
                })
                if (index != null && index > 0) add(CustomAccessibilityAction("Previous point") {
                    selected = points[index - 1]
                    true
                })
            }
        }
        .pointerInput(points) {
            detectTapGestures { tap ->
                selected = closestMeshPoint(points, tap.x / size.width - 0.5f, tap.y / size.height - 0.5f)
            }
        }
        .pointerInput(mesh) {
            detectTransformGestures { _, pan, scale, _ ->
                yaw += pan.x * 5f / size.width
                tilt = (tilt - pan.y * 3f / size.height).coerceIn(0.12f, 1.57f)
                zoom = (zoom * scale).coerceIn(0.65f, 3f)
            }
        }) {
        fun MeshPoint.position() = Offset(center.x + x * size.width, center.y + y * size.height)
        val path = Path()
        val stroke = Stroke(0.65.dp.toPx())
        for (i in faces) {
            val a = points[i]
            val b = points[i + 1]
            val c = points[i + mesh.columns + 1]
            val d = points[i + mesh.columns]
            path.reset()
            path.moveTo(a.position().x, a.position().y)
            path.lineTo(b.position().x, b.position().y)
            path.lineTo(c.position().x, c.position().y)
            path.lineTo(d.position().x, d.position().y)
            path.close()
            drawPath(path, tint((a.z + b.z + c.z + d.z) / 4f))
            drawPath(path, Color.Black.copy(alpha = 0.32f), style = stroke)
        }
        if (points.size <= 625) for (point in points) {
            drawCircle(Color.Black.copy(alpha = 0.5f), 3.5.dp.toPx(), point.position())
            drawCircle(tint(point.z), 2.5.dp.toPx(), point.position())
        }
        selected?.let {
            val location = points[it.row * mesh.columns + it.col].position()
            drawCircle(Color.Black, 6.dp.toPx(), location)
            drawCircle(Color.White, 4.dp.toPx(), location)
        }
    }
    Box(Modifier.fillMaxWidth().height(6.dp).background(
        if (mesh.low == mesh.high) Brush.horizontalGradient(listOf(middle, middle))
        else Brush.horizontalGradient(listOf(blue, middle, orange))))
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { selected = points.first { it.z == mesh.low }; zoom = 1f }) {
            Text("Low %.3f mm".format(mesh.low))
        }
        TextButton(onClick = { selected = points.first { it.z == mesh.high }; zoom = 1f }) {
            Text("High %.3f mm".format(mesh.high))
        }
    }
    if (reading != null) Text(reading, style = MaterialTheme.typography.titleSmall)
    Text("Drag to rotate, pinch to zoom, tap a point to inspect. Height is exaggerated.",
        style = MaterialTheme.typography.bodySmall)
    FlowRow {
        TextButton(onClick = { yaw = 0f; tilt = (Math.PI / 2).toFloat(); zoom = 1.4f }) {
            Text("Top view")
        }
        TextButton(onClick = { yaw = initialYaw; tilt = initialTilt; zoom = 1f; selected = null }) {
            Text("Reset view")
        }
    }
}
