package com.u1.slicer

import com.u1.slicer.SlicerViewModel.FilamentOverride
import com.u1.slicer.bambu.resolveTargetedSliceConfig
import com.u1.slicer.data.CanonicalFilamentList
import com.u1.slicer.data.ExtruderPreset
import com.u1.slicer.data.FilamentEntry
import com.u1.slicer.data.FilamentNozzleChoice
import com.u1.slicer.data.FilamentProfile
import com.u1.slicer.data.FilamentSource
import com.u1.slicer.data.SliceConfig
import com.u1.slicer.data.SlicingOverrides
import com.u1.slicer.data.resolvePerFilamentTypeAndTemp
import com.u1.slicer.slice.SlicerTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrepareNozzleTemperaturesTest {
    @Test fun pcUsesDistinctLayerTemperaturesUnlessUserProvidesAProfile() {
        val pc = FilamentOverride(materialType = "PC")
        val edits = mapOf(0 to pc)
        val result = applyPrepareNozzleTemperatures(SliceConfig(), edits)
        assertEquals(280, result.nozzleTemp)
        assertEquals(270, result.filamentNozzleTempInitialLayers.first())
        assertFalse(edits.nozzleChoices().getValue(0).usableOn(275))
        val custom = pc.copy(nozzleChoice = FilamentNozzleChoice("Custom PC", "PC", 265, 275))
        val configured = applyPrepareNozzleTemperatures(SliceConfig(), mapOf(0 to custom))
        assertEquals(265, configured.nozzleTemp)
        assertEquals(275, configured.filamentNozzleTempInitialLayers.first())
    }

    @get:Rule val temp = TemporaryFolder()
    private val petg = FilamentProfile(
        id = 43, name = "Clear PETG", material = "PETG", nozzleTemp = 250, nozzleTempInitialLayer = 255,
        bedTemp = 70, retractLength = 0.8f, retractSpeed = 45f,
    )
    private val edit = FilamentOverride(materialType = "PETG", nozzleChoice = FilamentNozzleChoice(petg))
    private val canonical = CanonicalFilamentList(
        List(2) { FilamentEntry(it, "#FFFFFF", "PLA", FilamentSource.FILE_COLOUR) }
    )
    private val presets = listOf(ExtruderPreset(0, filamentProfileId = 1), ExtruderPreset(1))
    private val library = listOf(petg, petg.copy(id = 1, material = "PLA", nozzleTemp = 211))

    @Test fun pcSlotProfileKeepsCustomFirstLayerEvenWhenRegularTempMatchesDefault() {
        val slots = listOf(ExtruderPreset(0, materialType = "PC", filamentProfileId = 43))
        val saved = petg.copy(material = "PC", nozzleTemp = 280, nozzleTempInitialLayer = 275)
        fun resolve(profiles: List<FilamentProfile>, first: Boolean) = resolvePerFilamentTypeAndTemp(
            canonical.copy(filaments = canonical.filaments.take(1)), emptyMap(), listOf(0), slots,
            profiles, firstLayer = first,
        ).second
        assertEquals(listOf(270), resolve(emptyList(), true))
        assertEquals(listOf(280), resolve(emptyList(), false))
        val profile = buildProfileOverridesImpl(
            SliceConfig(), SlicingOverrides(), slotCount = 1,
            nozzleTemps = resolve(listOf(saved), false), initialNozzleTemps = resolve(listOf(saved), true),
        )
        assertEquals(listOf("280"), profile["nozzle_temperature"])
        assertEquals(listOf("275"), profile["nozzle_temperature_initial_layer"])
    }

    @Test
    fun rejectsInvalidLibraryValuesAndRechecksLimitsAcrossPrinterChanges() {
        val saved = FilamentNozzleChoice(petg)
        assertTrue(saved.usableOn(255))
        assertFalse(saved.usableOn(254))
        assertFalse(saved.copy(temperature = 0).usableOn(300))
        assertFalse(saved.copy(temperature = 999).usableOn(300))
        assertFalse(saved.copy(firstLayerTemperature = -1).usableOn(300))
        assertFalse(saved.copy(material = " ").usableOn(300))
        assertFalse(saved.copy(material = "PLA;PETG").usableOn(300))
        assertFalse(saved.copy(material = "PLA\nG1").usableOn(300))
    }

    @Test
    fun explicitFirstLayerHeatDoesNotTruncateSupportPadding() {
        val profile = buildProfileOverridesImpl(
            SliceConfig(nozzleTemp = 210), SlicingOverrides(), slotCount = 3,
            nozzleTemps = listOf(250), nozzleChoices = mapOf(0 to edit).nozzleChoices(),
        )
        assertEquals(listOf("250", "210", "210"), profile["nozzle_temperature"])
        assertEquals(listOf("255", "210", "210"), profile["nozzle_temperature_initial_layer"])
    }

    @Test
    fun savedTemperatureStaysOnItsOwnFileIndexEvenWhenBothRowsShareASlot() {
        val resolved = resolvePerFilamentTypeAndTemp(
            canonical, mapOf(1 to (null to "PETG")), listOf(0, 0), presets, library,
            nozzleChoices = mapOf(1 to edit).nozzleChoices(),
        )
        assertEquals(listOf("PLA", "PETG"), resolved.first)
        assertEquals(listOf(211, 250), resolved.second)
    }

    @Test
    fun headerAndFirstLayerUseTheSameRemappedSlot() {
        fun resolve(first: Boolean) = resolveNozzleTempsForHeaderPatch(
            canonical, mapOf(0 to (null to "PETG")), listOf(1, 0), presets, library,
            nozzleChoices = mapOf(0 to edit).nozzleChoices(), firstLayer = first,
        )
        val gcode = temp.newFile()
        gcode.writeText("; nozzle_temperature = 220,220\n; nozzle_temperature_initial_layer = 220,220\nG1 X3\n")
        assertTrue(fixNozzleTemperatureHeader(gcode.path, resolve(false), resolve(true)))
        assertEquals(
            listOf("; nozzle_temperature = 211,250", "; nozzle_temperature_initial_layer = 211,255", "G1 X3"),
            gcode.readLines(),
        )
    }

    @Test
    fun nonCanonicalOverridePreservesSupportAndDoesNotBorrowAnotherProfilesTemperature() {
        fun resolve(override: FilamentOverride, first: Boolean = false) =
            applyNonCanonicalOverride(listOf("PLA", "PVA"), listOf(211, 200), override, first)
        assertEquals(listOf("PETG", "PVA") to listOf(250, 200), resolve(edit))
        assertEquals(listOf(255, 200), resolve(edit, true).second)
        assertEquals(listOf(235, 200), resolve(edit.copy(nozzleChoice = null)).second)
        assertEquals(nozzleTempDefaultForMaterial("ABS"), resolve(edit.copy(materialType = "ABS")).second.first())
        assertEquals(250, FilamentNozzleChoice(petg.copy(nozzleTempInitialLayer = null)).firstLayerTemperature)
    }

    @Test
    fun a1MiniStlReceivesActualNozzleArraysAndKeepsTheExistingBedSetting() {
        val base = resolveTargetedSliceConfig(
            SlicerTarget.BambuA1Mini,
            SliceConfig(
                extruderTemps = intArrayOf(211), filamentTypes = arrayOf("PLA"),
                filamentNozzleTempInitialLayers = intArrayOf(215), bedTemp = 65,
            ),
        )
        val result = applyPrepareNozzleTemperatures(base, mapOf(0 to edit))
        assertEquals(listOf("PETG"), result.filamentTypes.toList())
        assertEquals(listOf(250), result.extruderTemps.toList())
        assertEquals(listOf(255), result.filamentNozzleTempInitialLayers.toList())
        assertEquals(65, result.bedTemp)
        assertEquals(211, base.extruderTemps.single())
        val profile = buildProfileOverridesImpl(
            result, SlicingOverrides(), slotCount = 1, nozzleChoices = mapOf(0 to edit).nozzleChoices(),
        )
        val explicit = buildExplicitBambuProfileOverrides(profile, SlicingOverrides(), true, true)
        assertEquals(listOf("250"), explicit["nozzle_temperature"])
        assertEquals(listOf("255"), explicit["nozzle_temperature_initial_layer"])
    }

    @Test
    fun sourceRemapTouchesOnlyTheSelectedFilamentAndIgnoresColourOnlyEdits() {
        val base = SliceConfig(extruderTemps = intArrayOf(212))
        val edits = mapOf(0 to FilamentOverride(color = "#000000"), 4 to edit)
        assertSame(base, applyPrepareNozzleTemperatures(base, edits))
        assertEquals(250, applyPrepareNozzleTemperatures(base, edits, singleSourceIndex = 4).extruderTemps.single())
    }

    @Test
    fun materialOnlyEditReplacesStaleSlotHeatOnBothLayersWithoutChangingTheOtherNozzle() {
        val base = SliceConfig(
            extruderCount = 2, extruderTemps = intArrayOf(212, 215),
            filamentNozzleTempInitialLayers = intArrayOf(216, 218),
        )
        val updated = applyPrepareNozzleTemperatures(base, mapOf(1 to FilamentOverride(materialType = "PETG")))
        assertEquals(listOf(212, 235), updated.extruderTemps.toList())
        assertEquals(listOf(216, 235), updated.filamentNozzleTempInitialLayers.toList())
    }
}
