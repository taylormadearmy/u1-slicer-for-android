package com.u1.slicer.bambu

import com.u1.slicer.buildProfileOverridesImpl
import com.u1.slicer.data.OverrideMode
import com.u1.slicer.data.OverrideValue
import com.u1.slicer.data.SliceConfig
import com.u1.slicer.data.SlicingOverrides
import com.u1.slicer.data.U1NozzleConfiguration
import com.u1.slicer.data.ExtruderPreset
import com.u1.slicer.ui.buildSupportFilamentOptions
import com.u1.slicer.gcode.GcodeToolSpace
import com.u1.slicer.gcode.resolveCanonicalExportMapping
import com.u1.slicer.machine.U1SliceNozzles
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class WhiteTailSupportRegressionTest {
    // Support settings from the CC0 WhiteTail+Skull+Mount.3mf supplied in the report.
    // Set U1_SKULL_3MF_FIXTURE to run these checks against the complete original archive.
    private val suppliedFile: File? get() = System.getenv("U1_SKULL_3MF_FIXTURE")?.let(::File)

    private fun settingsText(): String = suppliedFile?.let { file ->
        ZipFile(file).use { zip ->
            zip.getInputStream(requireNotNull(zip.getEntry("Metadata/project_settings.config")))
                .bufferedReader().use { it.readText() }
        }
    } ?: requireNotNull(javaClass.getResourceAsStream("/regression/whitetail-support-settings.json"))
        .bufferedReader().use { it.readText() }

    @Test
    fun enablingSupportsWithPlaInterfacePreservesSuppliedTreeSettings() {
        val source = JSONObject(settingsText())
        val interfaceTool = buildSupportFilamentOptions(
            extruderPresets = listOf(ExtruderPreset(1, materialType = "PLA")),
            colorMapping = listOf(3),
            filamentCount = 8,
        )[1].configValue
        assertEquals("E2 uses a synthetic filament after the eight file filaments", 10, interfaceTool)
        val overrides = buildProfileOverridesImpl(
            SliceConfig(),
            SlicingOverrides(
                supports = OverrideValue(OverrideMode.OVERRIDE, true),
                supportInterfaceFilament = OverrideValue(OverrideMode.OVERRIDE, interfaceTool),
            ),
            slotCount = 4,
            filamentCount = 8,
            hasSourceConfig = true,
        )
        val expectedFileSettings = mapOf(
            "support_type" to "tree(auto)",
            "support_on_build_plate_only" to "1",
            "support_interface_top_layers" to "2",
            "support_interface_bottom_layers" to "2",
            "support_speed" to "150",
            "tree_support_branch_angle" to "45",
            "tree_support_branch_diameter" to "2",
        )
        for ((key, expected) in expectedFileSettings) {
            assertEquals("Source fixture changed: $key", expected, source.getString(key))
            assertFalse("File setting must survive the override layer: $key", overrides.containsKey(key))
        }
        assertEquals("1", overrides["enable_support"])
        assertEquals("10", overrides["support_interface_filament"])
    }

    @Test
    fun suppliedFileMapsSkullToE4AndSyntheticPlaInterfaceToE2() {
        val canonical = suppliedFile?.let { requireNotNull(bambuCanonicalList(it)) }
            ?: requireNotNull(mergePaintStates(
                requireNotNull(buildFromProjectSettings(settingsText())),
                PaintColorDecoder.decodeStates("8"),
            ))
        assertEquals(8, canonical.size)
        assertEquals(mapOf(2 to 1), canonical.paintStateMap)
        val mapping = resolveCanonicalExportMapping(
            canonicalSize = canonical.size,
            confirmedMapping = listOf(3),
            confirmedMappingFileIndices = listOf(1),
            selectedExtruder = 3,
            requiredToolCount = 10,
        )
        assertEquals(3, mapping?.get(1))
        assertEquals(1, mapping?.get(9))
        U1SliceNozzles(0.4f, listOf(1, 9), GcodeToolSpace.CANONICAL)
            .validate(U1NozzleConfiguration(), mapping)
        println("WhiteTail fixture=${suppliedFile?.name ?: "recorded settings"} canonical=${canonical.size} paint=${canonical.paintStateMap} mapping=$mapping")
    }
}
