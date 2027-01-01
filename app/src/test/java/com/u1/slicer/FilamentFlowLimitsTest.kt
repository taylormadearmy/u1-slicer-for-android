package com.u1.slicer

import com.u1.slicer.SlicerViewModel.FilamentOverride
import com.u1.slicer.data.ExtruderPreset
import com.u1.slicer.data.FilamentNozzleChoice
import com.u1.slicer.data.FilamentProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilamentFlowLimitsTest {
    private val key = "filament_max_volumetric_speed"
    private val pla = FilamentProfile(
        id = 9, name = "PLA", material = "PLA", nozzleTemp = 220, bedTemp = 55,
        retractLength = 0.8f, retractSpeed = 40f, maxVolumetricSpeed = 15.5f,
    )
    private val choice = FilamentOverride(materialType = "PLA", nozzleChoice = FilamentNozzleChoice(pla))

    private val catalogue = FlowCatalogue(java.io.File("src/main/assets/filament-flow.tsv").inputStream())
    private fun flows(
        nozzle: Float = 0.4f, machine: String = "Bambu Lab H2D $nozzle nozzle",
        source: Map<String, Any> = emptyMap(), presets: List<ExtruderPreset> = emptyList(),
        profiles: List<FilamentProfile> = emptyList(),
    ) = FilamentFlows(catalogue, machine, nozzle, source, presets, profiles)

    @Test fun allBundledRowsAreReachableAndValid() {
        val lines = java.io.File("src/main/assets/filament-flow.tsv").readLines()
        assertTrue(lines.size > 900)
        for (line in lines) {
            val (printer, material, speed, ratio, origin) = line.split('\t')
            val row = catalogue.lookup(printer, 0.4f, material)
            assertEquals(FlowPreset(speed.toFloat(), ratio.toFloat(), origin), row)
            assertTrue(row.speed.isFinite() && row.speed > 0 && row.ratio > 0 && row.ratio <= 2)
        }
    }

    @Test fun editorAndNativeUseSameMaterialDefaults() {
        for (nozzle in listOf(0.2f, 0.4f, 0.6f, 0.8f)) {
            for (family in listOf("Bambu Lab H2D $nozzle nozzle", "Snapmaker U1 ($nozzle nozzle)", "Custom")) {
                val context = flows(nozzle, family)
                val types = listOf("PLA", "PETG", "ABS", "ASA", "PA", "PC", "TPU", "PVA")
                val settings = context.settings(types, emptyMap(), null)
                for ((i, material) in types.withIndex()) {
                    for (field in listOf(FLOW_SPEED, FLOW_RATIO)) {
                        val value = settings.nativeFlow(field, 1, i).single()
                        assertTrue(context.hint(material, null, field == FLOW_RATIO).startsWith("$value ("))
                    }
                }
            }
        }
    }

    @Test fun exactPresetThenFamilyThenSystemThenFallback() {
        assertEquals(15f, catalogue.lookup("Bambu Lab A1 0.4 nozzle", 0.4f, "ABS").speed)
        assertEquals(16f, catalogue.lookup("Bambu Lab H2D 0.4 nozzle", 0.4f, "ABS").speed)
        assertEquals(12f, catalogue.lookup("Custom", 0.4f, "ABS").speed)
        assertEquals(1.6f, catalogue.lookup("Bambu Lab H2D 0.2 nozzle", 0.2f, "PLA").speed)
        assertEquals(12f, catalogue.lookup("Bambu Lab H2D 0.4 nozzle", 0.4f, "PLA").speed)
        assertEquals(2f, catalogue.lookup("Custom", 0.2f, "PLA").speed)
        assertEquals(2f, catalogue.lookup("Custom", 0.4f, "Unknown").speed)
        assertEquals(5f, catalogue.lookup("Anycubic Kobra 3 0.4 nozzle", 0.4f, "ABS").speed)
    }

    @Test fun preserveImportedSpeedUnlessExplicitlyReplacedOnThatRow() {
        val source = mapOf(key to listOf("2", "7.5"), "filament_type" to listOf("PLA", "TPU"),
            FLOW_RATIO to "0.96;1.02")
        val context = flows(source = source, profiles = listOf(pla.copy(isDefault = true)))
        val types = listOf("PLA", "TPU")
        assertEquals(listOf("2.0", "7.5"), context.settings(types, emptyMap(), null)[key])
        val saved = choice.copy(nozzleChoice = FilamentNozzleChoice(pla.copy(flowRatio = 0.97f)))
        val settings = context.settings(types, mapOf(0 to saved), null)
        assertEquals(listOf("15.5", "7.5"), settings[key])
        assertEquals(listOf("0.97", "1.02"), settings[FLOW_RATIO])
        assertEquals("0.96 (project)", context.hint("PLA", null, true))
        assertEquals("7.5 (project)", context.hint("TPU", null, false))
        assertEquals("12.0", flows(machine = "Snapmaker U1 (0.4 nozzle)", source = source)
            .settings(types, emptyMap(), null).getValue(key).first())
    }

    @Test fun materialOnlyEditRetainsImportedFlowOnRemappedRow() {
        val context = flows(machine = "COSMOS", source = mapOf(
            "filament_type" to listOf("PLA", "PLA", "PLA"),
            FLOW_RATIO to listOf("1", "0.95", "0.966"), FLOW_SPEED to listOf("7", "15", "20")))
        val settings = context.settings(List(3) { "PLA" },
            mapOf(2 to FilamentOverride(materialType = "PETG")), listOf(0, 0, 0))
        assertEquals(0.966f, settings.nativeFlow(FLOW_RATIO, 1, 2).single())
        assertEquals(20f, settings.nativeFlow(FLOW_SPEED, 1, 2).single())
    }

    @Test fun remappedLinkedProfileWinsOverDefaultWithoutSpreadingToOtherMaterials() {
        val context = flows(presets = listOf(ExtruderPreset(index = 3, filamentProfileId = pla.id)),
            profiles = listOf(pla, pla.copy(id = 10, isDefault = true, maxVolumetricSpeed = 10f)))
        val result = context.settings(listOf("PLA", "PLA", "TPU"), emptyMap(), listOf(1, 3, 2))
        assertEquals(listOf("10.0", "15.5", "3.2"), result[key])
    }

    @Test fun invalidLimitsDoNotDisableTheCap() {
        for (speed in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertEquals(null, FilamentNozzleChoice(pla.copy(maxVolumetricSpeed = speed)).maxVolumetricSpeed)
        }
    }
}
