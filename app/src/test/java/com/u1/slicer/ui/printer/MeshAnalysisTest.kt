package com.u1.slicer.ui.printer

import com.u1.slicer.network.BedMesh
import org.junit.Assert.*
import org.junit.Test

class MeshAnalysisTest {
    private val bounds = BedMesh.Bounds(10f, 20f, 30f, 40f)
    private val plane = BedMesh(listOf(listOf(1f, 2f, 3f), listOf(-1f, 0f, 1f)), "a", false, bounds)

    @Test fun rectangularTiltAndOffsetAreRemovedWithoutChangingOriginal() {
        val fit = plane.fitPlane()
        assertEquals(1.0, fit.mean, 1e-8)
        assertEquals(2.0, fit.riseX, 1e-8)
        assertEquals(-2.0, fit.riseY, 1e-8)
        assertEquals(0f, fit.residual.high, 0f)
        assertEquals(0f, fit.residual.low, 0f)
        assertEquals(3f, plane.high, 0f)
    }

    @Test fun localDeviationsArePreserved() {
        val mesh = BedMesh(listOf(listOf(1f, -1f), listOf(-1f, 1f)), "", true, null)
        assertEquals(mesh.heights, mesh.fitPlane().residual.heights)
        assertTrue(mesh.csv().startsWith("row,column,z_mm\n1,1,1.0\n"))
    }

    @Test fun comparisonsRequireMatchingCoordinatesGridAndSource() {
        val reference = BedMesh(plane.heights.map { row -> row.map { it + 1f } }, "b", false, bounds)
        assertEquals(-1f, plane.differenceFrom(reference)!!.high, 0f)
        assertNull(plane.differenceFrom(BedMesh(plane.heights, "", true, bounds)))
        assertNull(plane.differenceFrom(BedMesh(plane.heights, "", false, bounds.copy(minX = 9f))))
        assertNull(plane.differenceFrom(BedMesh(plane.heights, "", false, null)))
        assertNull(plane.differenceFrom(BedMesh(plane.heights.map { it.take(2) }, "", false, bounds)))
        assertTrue(plane.csv().endsWith("2,3,30.0,40.0,1.0\n"))
    }
}
