package com.u1.slicer.ui.printer

import com.u1.slicer.network.BedMeshRequest
import com.u1.slicer.network.parseBedMesh
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BedMeshTest {
    private fun response(matrix: String, extra: String = "") = JSONObject(
        """{"result":{"status":{"bed_mesh":{"probed_matrix":$matrix$extra}}}}"""
    )

    @Test fun readsPhysicalProbeGridBeforeInterpolatedData() {
        val mesh = parseBedMesh(response("[[-0.1,0,0.2],[0,0,0]]",
            ""","mesh_matrix":[[1,1],[1,1]],"profile_name":"test","mesh_min":[10,20],"mesh_max":[210,120]"""))!!
        assertFalse(mesh.interpolated)
        assertEquals("test", mesh.profile)
        assertEquals(0.3f, mesh.high - mesh.low, 0.0001f)
        assertEquals(0f, mesh.fraction(mesh.low), 0f)
        assertEquals(1f, mesh.fraction(mesh.high), 0f)
        val points = mesh.project(0f, 0f, 1f)
        assertEquals(-0.31f, points.first().x, 0.0001f)
        assertEquals(0.155f, points.last().depth, 0.0001f)
        assertEquals(listOf(0, 1), meshFaces(points, mesh.columns))
        val target = points[2]
        assertEquals(target, closestMeshPoint(points, target.x, target.y))
        assertNotEquals(points, mesh.project(1f, 0.8f, 1.2f))
    }

    @Test fun flatMeshStaysLevelAndDepthOrderReversesOnRotation() {
        val mesh = parseBedMesh(response("[]", ""","mesh_matrix":[[0,0],[0,0],[0,0]]"""))!!
        assertTrue(mesh.interpolated)
        assertEquals(0.5f, mesh.fraction(0f), 0f)
        assertEquals(listOf(2, 0), meshFaces(mesh.project(0f, 0.4f, 1f), 2))
        assertEquals(listOf(0, 2), meshFaces(mesh.project(3.14159f, 0.4f, 1f), 2))
        assertTrue(mesh.project(0f, 0f, 1f).all { it.y == 0f })
    }

    @Test fun missingRaggedOversizedAndInvalidMeshesAreUnavailable() {
        assertNull(parseBedMesh(JSONObject()))
        val tiny = parseBedMesh(response("[[0,0],[0,0]]", ""","mesh_min":[0,0],"mesh_max":[1e-42,1]"""))
        assertNull(tiny!!.bounds)
        listOf("[]", "[[]]", "[[0,0],[0]]", "[[0,null],[0,0]]", "[[0,0],[0,10000]]",
            List(102) { "[0,0]" }.joinToString(",", "[", "]")).forEach {
            assertNull(parseBedMesh(response(it)))
        }
    }

    @Test fun queriesOnlyBedMeshUsingConfiguredKey() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(response("[[0,0],[1,1]]").toString()))
            server.enqueue(MockResponse().setResponseCode(404))
            val url = server.url("/").toString()
            assertNotNull(runBlocking { BedMeshRequest(url, "test-key").fetch() })
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/printer/objects/query?bed_mesh", request.path)
            assertEquals("test-key", request.getHeader("X-Api-Key"))
            assertNull(runBlocking { BedMeshRequest(url, null).fetch() })
        }
    }
}
