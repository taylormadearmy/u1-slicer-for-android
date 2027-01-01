package com.u1.slicer.ui.printer

import androidx.compose.material3.*
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.u1.slicer.network.BedMesh
import kotlin.math.abs

internal data class MeshFit(val mean: Double, val riseX: Double, val riseY: Double, val residual: BedMesh)

// A rectangular, evenly spaced grid has orthogonal centered X and Y axes.
// Each slope can therefore be fitted independently by least squares.
internal fun BedMesh.fitPlane(): MeshFit {
    val cx = (columns - 1) / 2.0
    val cy = (rows - 1) / 2.0
    var sum = 0.0
    var xz = 0.0
    var yz = 0.0
    var xx = 0.0
    var yy = 0.0
    for (r in heights.indices) for (c in heights[r].indices) {
        val z = heights[r][c].toDouble()
        sum += z
        xz += (c - cx) * z
        yz += (r - cy) * z
        xx += (c - cx) * (c - cx)
        yy += (r - cy) * (r - cy)
    }
    val mean = sum / (columns * rows)
    val dx = xz / xx
    val dy = yz / yy
    val adjusted = heights.mapIndexed { r, row -> row.mapIndexed { c, z ->
        val diff = z - mean - (c - cx) * dx - (r - cy) * dy
        if (abs(diff) < 1e-7) 0f else diff.toFloat()
    } }
    return MeshFit(mean, dx * (columns - 1), dy * (rows - 1),
        BedMesh(adjusted, "Tilt removed", interpolated, bounds))
}

internal fun BedMesh.differenceFrom(reference: BedMesh): BedMesh? {
    if (bounds == null || bounds != reference.bounds || rows != reference.rows ||
        columns != reference.columns || interpolated != reference.interpolated) return null
    return BedMesh(heights.mapIndexed { r, row -> row.mapIndexed { c, z ->
        z - reference.heights[r][c]
    } }, "Change from reference", interpolated, bounds)
}

internal fun BedMesh.csv(): String = buildString {
    val b = bounds
    appendLine(if (b == null) "row,column,z_mm" else "row,column,x_mm,y_mm,z_mm")
    heights.forEachIndexed { r, row -> row.forEachIndexed { c, z ->
        append("${r + 1},${c + 1},")
        if (b != null) {
            append(b.minX + (b.maxX - b.minX) * c / (columns - 1)).append(',')
            append(b.minY + (b.maxY - b.minY) * r / (rows - 1)).append(',')
        }
        appendLine(z)
    } }
}

@Composable
internal fun MeshAnalysis(
    mesh: BedMesh, reference: BedMesh?, scroll: ScrollState? = null, setReference: (BedMesh?) -> Unit,
) {
    val fit = remember(mesh) { mesh.fitPlane() }
    val delta = remember(mesh, reference) { reference?.let { mesh.differenceFrom(it) } }
    var displayed by remember(mesh, reference) { mutableStateOf(mesh) }
    var expanded by remember { mutableStateOf(reference != null) }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(displayed) { scroll?.scrollTo(0) }
    if (displayed !== mesh) {
        Text(if (displayed === delta) "Current minus reference in mm" else "Deviation from the fitted plane in mm")
        TextButton(onClick = { displayed = mesh }) { Text("Show original") }
    } else if (delta != null && reference !== mesh) {
        TextButton(onClick = { displayed = delta }) { Text("Compare with reference") }
    }
    BedMeshChart(displayed)
    HorizontalDivider()
    TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "Hide analysis" else "Compare, analyse or copy")
    }
    if (expanded) MeshAnalysisOptions(mesh, fit, displayed, reference, delta, setReference,
        { displayed = it }, { clipboard.setText(AnnotatedString(displayed.csv())) })
}

@Composable
private fun MeshAnalysisOptions(
    mesh: BedMesh, fit: MeshFit, displayed: BedMesh, reference: BedMesh?, delta: BedMesh?,
    setReference: (BedMesh?) -> Unit, show: (BedMesh) -> Unit, copy: () -> Unit,
) {
    Text("Original grid", style = MaterialTheme.typography.titleMedium)
    Text("Mean Z %.3f mm".format(fit.mean))
    Text("Fitted rise across X %+.3f mm and Y %+.3f mm".format(fit.riseX, fit.riseY))
    Text("Range after tilt removal %.3f mm".format(fit.residual.high - fit.residual.low))
    if (displayed !== fit.residual) {
        TextButton(onClick = { show(fit.residual) }) { Text("View without tilt") }
    }
    if (reference != null) {
        if (delta == null) Text("The reference needs matching bounds, dimensions and grid type.")
        else if (reference === mesh) Text("Reference held. Refresh to compare a new reading.")
        TextButton(onClick = { setReference(null) }) { Text("Clear reference") }
    } else if (mesh.bounds != null) {
        TextButton(onClick = { setReference(mesh) }) { Text("Keep original as reference") }
    }
    TextButton(onClick = copy) {
        Text("Copy displayed grid as CSV")
    }
    Text("These views leave the printer unchanged. Closing clears the reference.",
        style = MaterialTheme.typography.bodySmall)
}
