package com.u1.slicer.ui.printer

import com.u1.slicer.network.BedMesh
import kotlin.math.cos
import kotlin.math.sin

internal data class MeshPoint(val x: Float, val y: Float, val depth: Float, val z: Float, val row: Int, val col: Int)

internal fun BedMesh.project(yaw: Float, tilt: Float, zoom: Float): List<MeshPoint> {
    val c = cos(yaw)
    val s = sin(yaw)
    val up = sin(tilt)
    val back = cos(tilt)
    val width = bounds?.run { maxX - minX } ?: (columns - 1).toFloat()
    val height = bounds?.run { maxY - minY } ?: (rows - 1).toFloat()
    val scale = 0.62f * zoom / maxOf(width, height)
    return List(rows * columns) { i ->
        val row = i / columns
        val col = i % columns
        val x = (col.toFloat() / (columns - 1) - 0.5f) * width * scale
        val y = (row.toFloat() / (rows - 1) - 0.5f) * height * scale
        val z = heights[row][col]
        val relief = (fraction(z) - 0.5f) * 0.18f * zoom
        val distance = s * x + c * y
        MeshPoint(c * x - s * y, -distance * up - relief * back,
            distance * back - relief * up, z, row, col)
    }
}

// Traverse projected quadrilaterals from the far edge towards the viewer.
internal fun meshFaces(points: List<MeshPoint>, columns: Int): List<Int> =
    (0 until points.size - columns).filter { (it + 1) % columns != 0 }
        .sortedByDescending { points[it].depth + points[it + 1].depth +
            points[it + columns].depth + points[it + columns + 1].depth }

internal fun closestMeshPoint(points: List<MeshPoint>, x: Float, y: Float): MeshPoint? =
    points.minByOrNull { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) }
