package com.u1.slicer.slicing

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.u1.slicer.NativeLibrary
import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Run the entire matrix in one Orchestrator process on each engine. */
class SmallRegionParityTest {
    @Test fun taperAndFullDensityControl() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val folder = Files.createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "taper-").toFile()
        // Four triangles with axis intercepts at 10 mm. The XY section shrinks
        // from 50 mm² to zero, crossing the default 15 mm² promotion threshold.
        val file = File(folder, "tetrahedron.stl")
        val lib = NativeLibrary()
        try {
            instrumentation.context.assets.open(file.name).use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            val reference = measure(lib, file, 10, 15)
            val larger = measure(lib, file, 14, 15)
            val full = measure(lib, file, 10, 100)

            assertTrue(larger.getInt("layers") > reference.getInt("layers"))
            assertEquals(reference.getInt("layers"), full.getInt("layers"))
            assertTrue(full.getDouble("solidMm") > reference.getDouble("solidMm"))
            assertEquals(0, full.getInt("sparseSegments"))
            assertEquals(0, full.getInt("bridgeSegments"))

            // The unpatched 2.4.3 engine is a negative control. Enable this
            // gate for the shipped engine and candidates targeting parity.
            if (InstrumentationRegistry.getArguments().getString("requireBridgeParity") == "true") {
                assertEquals(22, reference.getInt("bridgeSegments"))
                assertEquals(42.60, reference.getDouble("bridgeMm"), 0.01)
                assertEquals(2.23, reference.getDouble("bridgeFilamentMm"), 0.01)
                assertEquals(35, larger.getInt("bridgeSegments"))
                // Shipped 43.49 mm, late conversion and mainline 43.51 mm.
                assertEquals(43.49, larger.getDouble("bridgeMm"), 0.03)
                assertEquals(2.27, larger.getDouble("bridgeFilamentMm"), 0.01)
            }
        } finally {
            lib.clearModel()
            file.delete()
            folder.delete()
        }
    }

    private fun measure(lib: NativeLibrary, file: File, side: Int, density: Int): JSONObject {
        lib.clearModel()
        assertTrue(lib.loadModel(file.absolutePath))
        if (side != 10) {
            val scale = side / 10f
            assertTrue(lib.setModelScale(scale, scale, scale))
        }
        val baseline = SlicingIntegrationTest.DEFAULT_CONFIG
        val config = baseline.copy(
            fillDensity = density / 100f,
            fillPattern = if (density == 100) "rectilinear" else baseline.fillPattern
        )
        val result = requireNotNull(lib.slice(config))
        assertTrue(result.errorMessage, result.success)
        val paths = FixturePaths()
        var role = "Startup"
        val settings = JSONObject()
        val keys = setOf("sparse_infill_density", "minimum_sparse_infill_area", "sparse_infill_pattern",
            "line_width", "sparse_infill_line_width", "internal_solid_infill_line_width")
        File(result.gcodePath).forEachLine { line ->
            when {
                line.startsWith("; FEATURE:") || line.startsWith(";TYPE:") -> role = line.substringAfter(':').trim()
                line.startsWith("; ") -> {
                    val key = line.substringBefore(" =").removePrefix("; ")
                    if (key in keys) settings.put(key, line.substringAfter('=').trim())
                }
                else -> paths.accept(line.substringBefore(';').trim(), role)
            }
        }
        val report = paths.report()
        // Missing bridge deposition is the signal under investigation. Preserve
        // zero explicitly so the unpatched engine can complete the same run.
        val bridge = report.optJSONObject("Internal Bridge") ?: JSONObject()
        val sparse = report.optJSONObject("Sparse infill") ?: JSONObject()
        val solid = report.getJSONObject("Internal solid infill")
        val row = JSONObject()
            .put("engine", lib.getCoreVersion()).put("sideMm", side)
            .put("densityPct", density).put("settings", settings)
            .put("layers", result.totalLayers)
            .put("bridgeSegments", bridge.optInt("segments", 0))
            .put("bridgeMm", bridge.optDouble("xyMm", 0.0))
            .put("bridgeFilamentMm", bridge.optDouble("filamentMm", 0.0))
            .put("sparseSegments", sparse.optInt("segments", 0))
            .put("sparseMm", sparse.optDouble("xyMm", 0.0))
            .put("solidMm", solid.getDouble("xyMm"))
            .put("outerWallMm", report.getJSONObject("Outer wall").getDouble("xyMm"))
        Log.i("V6SmallRegion", row.toString())
        assertEquals("$density%", settings.getString("sparse_infill_density"))
        assertEquals(15.0, settings.getDouble("minimum_sparse_infill_area"), 0.001)
        assertTrue(result.totalLayers > 0 && row.getDouble("solidMm") > 0 && row.getDouble("outerWallMm") > 0)
        if (density < 100) assertTrue(row.getDouble("sparseMm") > 0)
        if (row.getInt("bridgeSegments") > 0) {
            assertTrue(row.getDouble("bridgeMm") > 0 && row.getDouble("bridgeFilamentMm") > 0)
        }
        return row
    }
}
