package com.u1.slicer.slicing

import androidx.test.platform.app.InstrumentationRegistry
import com.u1.slicer.NativeLibrary
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class MainlinePilotTest {
    @Test fun unsupportedJobsFailClearlyAndDoNotPoisonNextSlice() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val file = File.createTempFile("mainline", ".stl", inst.targetContext.cacheDir)
        val lib = NativeLibrary()
        val base = SlicingIntegrationTest.DEFAULT_CONFIG
        try {
            assertTrue(lib.getCoreVersion().startsWith("Mainline Orca 2.5.4 ("))
            inst.context.assets.open("tetrahedron.stl").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            lib.clearModel()
            assertTrue(lib.loadModel(file.absolutePath))
            for ((job, reason) in listOf(
                base.copy(extruderCount = 2) to "single-tool",
                base.copy(wipeTowerEnabled = true) to "single-tool",
                base.copy(supportFilament = 2) to "single-tool",
                base.copy(supportInterfaceFilament = 2) to "single-tool",
                base.copy(mixedFilamentDefinitions = "test-mix") to "ColorMix"
            )) {
                val result = requireNotNull(lib.slice(job))
                assertTrue(result.errorMessage, !result.success && result.errorMessage.contains(reason))
            }
            val result = requireNotNull(lib.slice(base))
            assertTrue(result.errorMessage, result.success && result.totalLayers > 0)
            assertTrue(File(result.gcodePath).useLines { lines ->
                lines.none { it.trim().matches(Regex("T[1-9][0-9]*(\\s.*)?")) }
            })
        } finally {
            lib.clearModel()
            file.delete()
        }
    }

    @Test fun importedMaterialsCannotSilentlyCollapseToToolZero() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val lib = NativeLibrary()
        val file = File.createTempFile("materials", ".3mf", inst.targetContext.cacheDir)
        try {
            for ((name, reason) in listOf(
                "calib-cube-10-dual-colour-merged.3mf" to "additional tools",
                "Articulated+Fish+(3).3mf" to "Painted projects"
            )) {
                lib.clearModel()
                inst.context.assets.open(name).use { input ->
                    file.outputStream().use { input.copyTo(it) }
                }
                assertTrue(name, lib.loadModel(file.absolutePath))
                val result = requireNotNull(lib.slice(SlicingIntegrationTest.DEFAULT_CONFIG))
                assertTrue("$name: ${result.errorMessage}", !result.success && result.errorMessage.contains(reason))
            }
        } finally {
            lib.clearModel()
            file.delete()
        }
    }
}
