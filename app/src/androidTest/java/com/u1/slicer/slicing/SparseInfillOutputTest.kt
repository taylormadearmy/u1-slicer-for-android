package com.u1.slicer.slicing

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.u1.slicer.NativeLibrary
import com.u1.slicer.bambu.ProfileEmbedder
import com.u1.slicer.bambu.ThreeMfParser
import com.u1.slicer.buildProfileOverridesImpl
import com.u1.slicer.data.OverrideMode
import com.u1.slicer.data.OverrideValue
import com.u1.slicer.data.SliceConfig
import com.u1.slicer.data.SlicingOverrides
import com.u1.slicer.data.SparseInfill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Separate tests let Orchestrator reclaim native slice memory between patterns. */
@RunWith(AndroidJUnit4::class)
class SparseInfillOutputTest {
    @Test fun gyroid() = checkOutput("gyroid")
    @Test fun grid() = checkOutput("grid")
    @Test fun line() = checkOutput("line", "lines")
    @Test fun honeycomb() = checkOutput("honeycomb")
    @Test fun cubic() = checkOutput("cubic")
    @Test fun triangles() = checkOutput("triangles")
    @Test fun rectilinear() = checkOutput("rectilinear")
    @Test fun adaptiveCubic() = checkOutput("adaptivecubic", "adaptive_cubic")
    @Test fun lightning() = checkOutput("lightning")
    @Test fun crosshatch() = checkOutput("crosshatch")
    @Test fun tpmsD() = checkOutput("tpmsd")
    @Test fun tpmsFK() = checkOutput("tpmsfk")

    private fun checkOutput(expected: String, input: String = expected) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val dir = File(context.cacheDir, "infill-output").apply { mkdirs() }
        val native = NativeLibrary()
        val overrides = SlicingOverrides(infillPattern = OverrideValue(OverrideMode.OVERRIDE, input))
        // A conflicting JNI value on the second slice proves the authored profile wins.
        val base = SliceConfig(fillPattern = if (expected == "grid") "gyroid" else "grid",
            firstLayerHeight = 0.2f, fillDensity = 0.25f)
        val raw = File(dir, "cube.stl")
        // Enlarge the one-layer ASCII validation slab to leave room for sparse paths.
        context.assets.open("machine/profile-validation-cube.stl").bufferedReader().use { reader ->
            raw.writeText(reader.readText().replace(" 10", " 30").replace(" 0.2", " 8"))
        }
        val version = native.getCoreVersion()
        val legacy = version.startsWith("Snapmaker Orca 2.2.4 (")
        val rawSupported = !legacy || expected in setOf("gyroid", "grid", "line", "honeycomb", "rectilinear")
        assertEquals(rawSupported, SparseInfill.choicesFor(version).any { it.first == expected })
        if (rawSupported) assertSlice(native, raw, overrides.resolveInto(base), expected)

        val source = File(dir, "OrcaCube_v2.3mf")
        instrumentation.context.assets.open(source.name).use { stream ->
            source.outputStream().use { stream.copyTo(it) }
        }
        val info = ThreeMfParser.parse(source)
        val embedder = ProfileEmbedder(context)
        val imported = embedder.buildConfig(info,
            sourceConfig = mapOf("sparse_infill_pattern" to input),
            overrides = buildProfileOverridesImpl(base, SlicingOverrides(), 1, hasSourceConfig = true))
        assertEquals(expected, imported["sparse_infill_pattern"])
        val profile = embedder.buildConfig(info,
            sourceConfig = mapOf("sparse_infill_pattern" to base.fillPattern),
            overrides = buildProfileOverridesImpl(base, overrides, 1, hasSourceConfig = true))
        assertSlice(native, embedder.embed(source, profile, dir, info), base, expected)
    }

    private fun assertSlice(native: NativeLibrary, model: File, config: SliceConfig, expected: String) {
        val case = "${model.name} ($expected)"
        native.clearModel()
        try {
            assertTrue(case, native.loadModel(model.absolutePath))
            val result = requireNotNull(native.slice(config)) { case }
            assertTrue("$case ${result.errorMessage}", result.success)
            var pattern: String? = null
            var sparse = false
            var deposited = false
            File(result.gcodePath).forEachLine { line ->
                when {
                    line.startsWith("; sparse_infill_pattern = ") -> pattern = line.substringAfter(" = ").trim()
                    line.startsWith(";TYPE:") || line.startsWith("; FEATURE:") ->
                        sparse = line.substringAfter(':').trim() == "Sparse infill"
                    sparse && (line.startsWith("G1 ") || line.startsWith("G2 ") || line.startsWith("G3 ")) &&
                        (" X" in line || " Y" in line) &&
                        (line.substringAfter(" E", "").substringBefore(' ').toFloatOrNull() ?: 0f) > 0f ->
                        deposited = true
                }
            }
            assertEquals(case, expected, pattern)
            assertTrue("$case produced no sparse infill extrusion", deposited)
        } finally {
            native.clearModel()
        }
    }
}
