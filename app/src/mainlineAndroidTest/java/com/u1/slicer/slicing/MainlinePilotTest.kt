package com.u1.slicer.slicing

import androidx.test.platform.app.InstrumentationRegistry
import com.u1.slicer.NativeLibrary
import com.u1.slicer.aipaint.AiRegion
import com.u1.slicer.aipaint.PaintedMeshWriter
import com.u1.slicer.bambu.ProfileEmbedder
import com.u1.slicer.machine.MachineFamily
import com.u1.slicer.machine.MachineProfile
import com.u1.slicer.machine.resolveMachineSliceConfig
import com.u1.slicer.slice.GenericMachineProfile
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class MainlinePilotTest {
    @Test fun objectLabelsFollowSelectedTargetAcrossRawSlices() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val lib = NativeLibrary()
        val base = SlicingIntegrationTest.DEFAULT_CONFIG
        val stl = File.createTempFile("labels", ".stl", inst.targetContext.cacheDir)
        val selected = File.createTempFile("marlin", ".json", inst.targetContext.cacheDir)
        try {
            inst.context.assets.open("tetrahedron.stl").use { input ->
                stl.outputStream().use { input.copyTo(it) }
            }
            lib.clearModel()
            assertTrue(lib.loadModel(stl.absolutePath))
            val u1 = requireNotNull(lib.slice(base))
            assertTrue(u1.errorMessage, u1.success)
            val commands = File(u1.gcodePath).readLines().map { it.trim() }
            for (op in listOf("DEFINE", "START", "END")) {
                assertTrue(op, commands.any { it.startsWith("EXCLUDE_OBJECT_$op NAME=") })
            }
            assertTrue(commands.none { it.startsWith("M486 ") })

            val json = inst.context.assets.open("generic_marlin_machine.json").bufferedReader().use { it.readText() }
            val profile = requireNotNull(MachineProfile.fromResolvedOrcaJson(json, MachineFamily.GENERIC))
            val config = GenericMachineProfile.fromJson(profile.machineJson).compose(emptyMap())
            selected.writeText(ProfileEmbedder(inst.targetContext).serializeConfig(config))
            lib.clearModel()
            assertTrue(lib.loadModel(stl.absolutePath))
            assertTrue(lib.loadProfile(selected.absolutePath))
            val marlin = requireNotNull(lib.slice(resolveMachineSliceConfig(profile, base)))
            assertTrue(marlin.errorMessage, marlin.success)
            val lines = File(marlin.gcodePath).readLines().map { it.trim() }
            assertTrue(lines.none { it.startsWith("EXCLUDE_OBJECT_") })
            assertTrue(lines.any { it.startsWith("M104 ") })
        } finally {
            lib.clearModel()
            stl.delete()
            selected.delete()
        }
    }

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
                base.copy(supportFilament = -1) to "Support tool",
                base.copy(supportInterfaceFilament = -1) to "Support tool",
                base.copy(supportFilament = 2) to "Support tool",
                base.copy(supportInterfaceFilament = 2) to "Support tool",
                base.copy(mixedFilamentDefinitions = "test-mix") to "ColorMix"
            )) {
                val result = requireNotNull(lib.slice(job))
                assertTrue(result.errorMessage, !result.success && result.errorMessage.contains(reason))
            }
            for (tower in listOf(false, true)) {
                val dual = requireNotNull(lib.slice(base.copy(extruderCount = 2, wipeTowerEnabled = tower)))
                assertTrue(dual.errorMessage, dual.success && dual.totalLayers > 0)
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

    @Test fun recipesValidateComponentsAndRetainSeparateVirtualSlots() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val lib = NativeLibrary()
        val file = File.createTempFile("recipes", ".stl", inst.targetContext.cacheDir)
        try {
            inst.context.assets.open("tetrahedron.stl").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            lib.clearModel()
            assertTrue(lib.loadModel(file.absolutePath))
            val base = SlicingIntegrationTest.DEFAULT_CONFIG.copy(extruderCount = 4)
            for (recipe in listOf(
                "1,5,1,50", "2,2,1,50", "1,2,1,101", "1,2,1,50;",
                "1,2,1,1,30,0,g123,w70/30", "1,2,1,1,30,0,g12,w0/0"
            )) {
                val result = requireNotNull(lib.slice(base.copy(mixedFilamentDefinitions = recipe)))
                assertTrue("$recipe produced ${result.errorMessage}",
                    !result.success && result.errorMessage.contains("ColorMix"))
            }
            val recipe = "1,2,1,50;4,3,1,1,30,0,g432,w50/30/20,t1,f1,i0"
            val result = requireNotNull(lib.slice(base.copy(mixedFilamentDefinitions = recipe)))
            assertTrue(result.errorMessage, result.success)
            val gcode = File(result.gcodePath).readText()
            assertTrue(gcode.contains("mixed_filament_definitions = $recipe"))
            assertTrue(gcode.contains("filament_is_mixed = 0,0,0,0,1,1"))
            assertTrue(gcode.contains("filament_map = 1,2,3,4,1,4"))
            assertTrue(gcode.lineSequence().none { it.trim().matches(Regex("T[45](\\s.*)?")) })
        } finally {
            lib.clearModel()
            file.delete()
        }
    }

    @Test fun missingVolumeAndPaintSlotsFailBeforeOrcaNormalizesThem() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val lib = NativeLibrary()
        val stl = File.createTempFile("slots", ".stl", inst.targetContext.cacheDir)
        val painted = File.createTempFile("slots", ".3mf", inst.targetContext.cacheDir)
        val base = SlicingIntegrationTest.DEFAULT_CONFIG.copy(extruderCount = 4)
        val oneMix = base.copy(mixedFilamentDefinitions = "1,2,1,50")
        fun expectMissingSlot() {
            val result = requireNotNull(lib.slice(oneMix))
            assertTrue(result.errorMessage, !result.success && result.errorMessage.contains("filament palette"))
        }
        try {
            inst.context.assets.open("tetrahedron.stl").use { input ->
                stl.outputStream().use { input.copyTo(it) }
            }
            lib.clearModel()
            assertTrue(lib.loadModel(stl.absolutePath))
            assertTrue(lib.nativeSetVolumeExtruder(0, 0, 6))
            expectMissingSlot()
            assertTrue(lib.nativeSetVolumeExtruder(0, 0, 5))
            val valid = requireNotNull(lib.slice(oneMix))
            assertTrue(valid.errorMessage, valid.success)

            // Paint state 6 aliases channel 2 only for an unmixed four-slot palette.
            val a = floatArrayOf(0f, 0f, 0f)
            val b = floatArrayOf(10f, 0f, 0f)
            val c = floatArrayOf(0f, 10f, 0f)
            val d = floatArrayOf(0f, 0f, 10f)
            PaintedMeshWriter.write(
                positions = a + c + b + a + b + d + a + d + c + b + c + d,
                regionIds = intArrayOf(0, 5, 5, 5),
                regions = (0..3).map { AiRegion(id = it, label = "Slot $it", suggestedColour = "#888888", slot = it) },
                outputFile = painted,
                printerColours = listOf("#FF0000", "#00FF00", "#0000FF", "#FFFF00"),
                mixDisplayColours = listOf("#808000", "#008080"),
            )
            lib.clearModel()
            assertTrue(lib.loadModel(painted.absolutePath))
            expectMissingSlot()
            val aliased = requireNotNull(lib.slice(base))
            assertTrue(aliased.errorMessage, aliased.success)
            val tools = extrudingTools(File(aliased.gcodePath).readLines().map { it.substringBefore(';').trim() })
            assertTrue("Expected H2C channel 2 to extrude, got $tools", 1 in tools)
        } finally {
            lib.clearModel()
            stl.delete()
            painted.delete()
        }
    }

    @Test fun importedMaterialsCannotSilentlyCollapseToToolZero() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val lib = NativeLibrary()
        val file = File.createTempFile("materials", ".3mf", inst.targetContext.cacheDir)
        try {
            for ((name, expected) in listOf(
                "calib-cube-10-dual-colour-merged.3mf" to setOf(0, 1),
                // Fish has two painted regions and a fourth-slot base.
                "Articulated+Fish+(3).3mf" to setOf(0, 1, 3)
            )) {
                lib.clearModel()
                inst.context.assets.open(name).use { input ->
                    file.outputStream().use { input.copyTo(it) }
                }
                assertTrue(name, lib.loadModel(file.absolutePath))
                val result = requireNotNull(lib.slice(SlicingIntegrationTest.DEFAULT_CONFIG))
                assertTrue("$name: ${result.errorMessage}", result.success)
                val commands = File(result.gcodePath).useLines { lines ->
                    lines.map { it.substringBefore(';').trim() }.filter { it.isNotBlank() }.toList()
                }
                val tools = extrudingTools(commands)
                assertTrue("$name expected $expected to extrude, got $tools", tools == expected)
            }
        } finally {
            lib.clearModel()
            file.delete()
        }
    }
}
