package com.u1.slicer.model

import com.u1.slicer.data.PerObjectPose
import com.u1.slicer.viewer.MeshData
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class BedContact(
    val area: Double,
    val height: Float,
    val pose: PerObjectPose,
)

internal data class BedContactComparison(val current: BedContact, val best: BedContact?)

private const val FLAT_MM = 0.01

/**
 * Estimate contact from the triangles at each extreme of the preview, not
 * the bounding rectangle (which would count holes and gaps between feet).
 * Geometry is already in the current pose. Read it in place with a scene
 * lease held by the caller and keep memory independent of the triangle count.
 */
internal suspend fun compareBedContact(
    mesh: MeshData,
    pose: PerObjectPose,
    bedWidth: Float,
    bedDepth: Float,
    maxHeight: Float,
): BedContactComparison? {
    if (mesh.modifierBlockStartTriangle != null || mesh.vertexCount == 0) return null
    val low = floatArrayOf(mesh.minX, mesh.minY, mesh.minZ)
    val high = floatArrayOf(mesh.maxX, mesh.maxY, mesh.maxZ)
    val size = FloatArray(3) { high[it] - low[it] }
    if (size.any { !it.isFinite() || it <= 2 * FLAT_MM }) return null
    val areas = DoubleArray(6)
    val xyz = DoubleArray(9)
    val context = currentCoroutineContext()
    for (batch in mesh.batches) {
        val buffer = batch.geometry.duplicate()
        val stride = MeshData.FLOATS_PER_VERTEX
        if (batch.triangleCount > buffer.limit() / (3 * stride)) return null
        for (tri in 0 until batch.triangleCount) {
            if (tri % 4096 == 0) context.ensureActive()
            for (vertex in 0..2) {
                val start = (tri * 3 + vertex) * stride
                for (axis in 0..2) {
                    val coordinate = buffer.get(start + axis)
                    if (!coordinate.isFinite()) return null
                    xyz[vertex * 3 + axis] = coordinate.toDouble()
                }
            }
            for (axis in 0..2) {
                val a = xyz[axis]
                val b = xyz[axis + 3]
                val c = xyz[axis + 6]
                val side = when {
                    maxOf(a, b, c) <= low[axis] + FLAT_MM -> 0
                    minOf(a, b, c) >= high[axis] - FLAT_MM -> 1
                    else -> continue
                }
                val u = (axis + 1) % 3
                val v = (axis + 2) % 3
                val cross = (xyz[u + 3] - xyz[u]) * (xyz[v + 6] - xyz[v]) -
                    (xyz[u + 6] - xyz[u]) * (xyz[v + 3] - xyz[v])
                areas[axis * 2 + side] += abs(cross) / 2
            }
        }
    }
    val current = BedContact(areas[4], size[2], pose)
    var best: BedContact? = null
    // Prefer the current pose on ties. Each row lists the signed original
    // axes that will become X, Y, Z after a right-handed quarter/half turn.
    for ((x, y, z) in listOf(
        Triple(1, 2, 3), Triple(1, -2, -3),
        Triple(1, -3, 2), Triple(1, 3, -2),
        Triple(-3, 2, 1), Triple(3, 2, -1),
    )) {
        val area = areas[(abs(z) - 1) * 2 + if (z < 0) 1 else 0]
        val height = size[abs(z) - 1]
        if (area <= 0 || height > maxHeight) continue
        val width = size[abs(x) - 1]
        val depth = size[abs(y) - 1]
        val rotated = when {
            width <= bedWidth && depth <= bedDepth ->
                if (z == 3) pose else orientPose(pose, x, y, z)
            depth <= bedWidth && width <= bedDepth -> orientPose(pose, -y, x, z)
            else -> continue
        }
        if (best == null || area > best.area * 1.001 ||
            (area >= best.area && height < best.height - FLAT_MM)) {
            best = BedContact(area, height, rotated)
        }
    }
    return BedContactComparison(current, best)
}

/** Compose a world-space face turn with the object's existing Rz * Ry * Rx. */
private fun orientPose(pose: PerObjectPose, x: Int, y: Int, z: Int): PerObjectPose {
    val rx = Math.toRadians(pose.rotXDeg.toDouble())
    val ry = Math.toRadians(pose.rotYDeg.toDouble())
    val rz = Math.toRadians(pose.rotZDeg.toDouble())
    val cx = cos(rx)
    val cy = cos(ry)
    val cz = cos(rz)
    val sx = sin(rx)
    val sy = sin(ry)
    val sz = sin(rz)
    val rows = arrayOf(
        doubleArrayOf(cy * cz, cz * sx * sy - cx * sz, cx * cz * sy + sx * sz),
        doubleArrayOf(cy * sz, cx * cz + sx * sy * sz, cx * sy * sz - cz * sx),
        doubleArrayOf(-sy, cy * sx, cx * cy),
    )
    fun row(axis: Int) = rows[abs(axis) - 1].also { if (axis < 0) for (i in it.indices) it[i] = -it[i] }
    val a = row(x)
    val b = row(y)
    val c = row(z)
    val horizontal = hypot(a[0], b[0])
    val singular = horizontal < 1e-8
    fun degrees(angle: Double) = ((Math.toDegrees(angle) + 360) % 360).toFloat() % 360f
    return pose.copy(
        rotXDeg = if (singular) 0f else degrees(atan2(c[1], c[2])),
        rotYDeg = degrees(atan2(-c[0], horizontal)),
        rotZDeg = degrees(if (singular) atan2(-a[1], b[1]) else atan2(b[0], a[0])),
    )
}
