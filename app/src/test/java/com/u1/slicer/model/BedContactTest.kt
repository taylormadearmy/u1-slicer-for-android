package com.u1.slicer.model

import com.u1.slicer.data.PerObjectPose
import com.u1.slicer.viewer.MeshData
import com.u1.slicer.viewer.NativeRenderBatch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.FloatBuffer

class BedContactTest {
    private val zero = PerObjectPose()
    private fun batch(vararg xyz: Int): NativeRenderBatch {
        val geometry = FloatBuffer.allocate(xyz.size / 3 * MeshData.FLOATS_PER_VERTEX)
        for (i in xyz.indices) geometry.put(i / 3 * MeshData.FLOATS_PER_VERTEX + i % 3, xyz[i].toFloat())
        return NativeRenderBatch(geometry, null, xyz.size / 9)
    }

    // 10 x 20 x 30 tetrahedron. The actual flat contact on each side is
    // half the bounding rectangle. The sloped fourth face touches three edges.
    private val mesh = MeshData(
        listOf(
            batch(0,0,0, 0,20,0, 10,0,0,
                  0,0,0, 10,0,0, 0,0,30),
            batch(0,0,0, 0,0,30, 0,20,0,
                  10,0,0, 0,20,0, 0,0,30),
        ),
        0f, 0f, 0f, 10f, 20f, 30f,
    )

    @Test fun usesRealContactAcrossBatchesAndPreservesBufferPositions() = runTest {
        mesh.batches.first().geometry.position(5)
        val result = compareBedContact(mesh, zero, 100f, 100f, 100f)!!
        assertEquals(BedContact(100.0, 30f, zero), result.current)
        assertEquals(BedContact(300.0, 10f, zero.copy(rotYDeg = 270f)), result.best)
        assertEquals(5, mesh.batches.first().geometry.position())
    }

    @Test fun rectangularBedsCanRequireAnAdditionalTurnOrRuleOutTheLargestFace() = runTest {
        val yaw = compareBedContact(mesh, zero, 20f, 30f, 10f)!!
        assertEquals(BedContact(300.0, 10f, zero.copy(rotYDeg = 270f, rotZDeg = 90f)), yaw.best)
        val narrow = compareBedContact(mesh, zero, 10f, 30f, 20f)!!
        assertEquals(BedContact(150.0, 20f, zero.copy(rotXDeg = 90f)), narrow.best)
        assertNull(compareBedContact(mesh, zero, 9f, 9f, 30f)!!.best)
        assertNull(compareBedContact(mesh, zero, 100f, 100f, 9f)!!.best)
    }

    @Test fun leavesCurrentPoseWhenItIsTheBestFit() = runTest {
        val result = compareBedContact(mesh, zero, 10f, 20f, 30f)!!
        assertEquals(result.current, result.best)
    }

    @Test fun composesWithExistingRotationAndScaleInsteadOfResettingThem() = runTest {
        val pose = PerObjectPose(rotXDeg = 35f, scaleY = 1.5f)
        val best = compareBedContact(mesh, pose, 10f, 30f, 20f)!!.best!!
        assertEquals(pose.copy(rotXDeg = 125f), best.pose)
        val turned = compareBedContact(mesh, pose, 100f, 100f, 100f)!!.best!!
        assertEquals(pose.copy(rotXDeg = 0f, rotYDeg = 270f, rotZDeg = 35f), turned.pose)
    }

    @Test fun allThreeHighSidesCanBecomeTheBase() = runTest {
        val inverted = mesh.copy(batches = listOf(batch(
            10,20,30, 10,0,30, 0,20,30,
            10,20,30, 10,20,0, 0,20,30,
            10,20,30, 10,0,30, 10,20,0,
        )))
        assertEquals(zero.copy(rotYDeg = 90f), compareBedContact(inverted, zero, 30f, 20f, 10f)!!.best!!.pose)
        assertEquals(zero.copy(rotXDeg = 270f), compareBedContact(inverted, zero, 10f, 30f, 20f)!!.best!!.pose)
        assertEquals(zero.copy(rotXDeg = 180f), compareBedContact(inverted, zero, 10f, 20f, 30f)!!.best!!.pose)
    }

    @Test fun doesNotSuggestRotationsOnMissingMalformedOrNonFlatGeometry() = runTest {
        val sloped = mesh.copy(batches = listOf(batch(10,0,0, 0,20,0, 0,0,30)))
        assertNull(compareBedContact(sloped, zero, 100f, 100f, 100f)!!.best)
        assertNull(compareBedContact(mesh.copy(batches = emptyList()), zero, 100f, 100f, 100f))
        assertNull(compareBedContact(mesh.copy(modifierBlockStartTriangle = 1), zero, 100f, 100f, 100f))
        assertNull(compareBedContact(mesh.copy(maxX = 0f), zero, 100f, 100f, 100f))
        mesh.batches.first().geometry.put(0, Float.NaN)
        assertNull(compareBedContact(mesh, zero, 100f, 100f, 100f))
    }
}
