package com.u1.slicer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import com.u1.slicer.network.NozzleSide
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.u1.slicer.data.CanonicalFilamentList
import com.u1.slicer.data.FilamentEntry
import com.u1.slicer.data.FilamentSource
import com.u1.slicer.data.defaultExtruderPresets
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FilamentMappingLayoutTest {
    @get:Rule val compose = createComposeRule()

    private fun assertOneLine(label: String) {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        // Compose can report width overflow when a fractional paragraph width rounds to
        // integer pixels. Check the actual final character and the visible node bounds.
        val bounds = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val right = layout.getBoundingBox(label.lastIndex).right
        assertTrue("$label lines=${layout.lineCount}, last glyph=$right, bounds=$bounds",
            layout.lineCount == 1 && !layout.isLineEllipsized(0) && layout.getLineEnd(0) == label.length &&
                right <= bounds.width + 1 && layout.getLineBottom(0) <= bounds.height + 1)
    }

    @Test fun h2dLeftNarrowPhone() = checkPhone("mapping", NozzleSide.LEFT)
    @Test fun h2dRightNarrowPhone() = checkPhone("mapping", NozzleSide.RIGHT)
    @Test fun h2dSwitchableNarrowPhone() = checkPhone("fts", NozzleSide.LEFT)
    @Test fun h2dAssignmentNarrowPhone() = checkPhone("assignment")
    @Test fun singleNozzleAmsNarrowPhone() = checkPhone("mapping")
    @Test fun syncNarrowPhone() = checkPhone("sync")
    @Test fun multiColorNarrowPhone() = checkPhone("multi")
    @Test fun uploadH2dNarrowPhone() = checkPhone("upload", NozzleSide.RIGHT)
    @Test fun uploadGenericNarrowPhone() = checkPhone("upload")
    @Test fun physicalSlotsNarrowPhone() = checkPhone("physical")

    @Test fun h2dPetgDoesNotTreatFirstBlackPlaTrayAsSliceMaterial() = checkBlackTrays("PETG")
    @Test fun h2dPcDoesNotTreatFirstBlackPlaTrayAsSliceMaterial() = checkBlackTrays("PC")

    private fun checkBlackTrays(material: String) {
        val filament = CanonicalFilamentList(listOf(FilamentEntry(0, "#000000", material, FilamentSource.STL_DEFAULT)))
        val pla = defaultExtruderPresets().first().copy(index = 0, color = "#000000", materialType = "PLA", displayLabel = "AMS 1 / 1")
        val matching = pla.copy(index = 9, materialType = material, displayLabel = "AMS 3 / 2")
        compose.setContent {
            MaterialTheme {
                FilamentMappingDialog(filament, listOf(pla, matching),
                    requiredNozzleSides = listOf(NozzleSide.LEFT),
                    slotNozzleRoutes = listOf(0, 9).associateWith { BambuSlotNozzleRoute(NozzleSide.LEFT) },
                    sliceTimeMaterials = listOf(material), onConfirm = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText("AMS 3 / 2 · $material · Left").assertIsDisplayed()
        compose.onNodeWithText("Sliced as", substring = true).assertDoesNotExist()
        compose.onNodeWithText("AMS 3 / 2 · $material · Left").performClick()
        compose.onNodeWithText("AMS 1 / 1 · PLA · Left").performClick()
        compose.onNodeWithText("Sliced as $material but slot has PLA", substring = true).assertIsDisplayed()
    }

    private fun checkPhone(mode: String, side: NozzleSide = NozzleSide.UNKNOWN) {
        val list = CanonicalFilamentList(listOf(FilamentEntry(0, "#9D2235", "PLA", FilamentSource.FILE_COLOUR)))
        val physical = mode == "physical"
        val presets = listOf(defaultExtruderPresets().first().copy(displayLabel = if (physical) null else "AMS 1 / 4"))
        val sides = if (side == NozzleSide.UNKNOWN) emptyList() else listOf(side)
        compose.setContent {
            val density = LocalDensity.current.density * LocalConfiguration.current.screenWidthDp / 320f
            CompositionLocalProvider(LocalDensity provides Density(density, 1.4f)) {
                MaterialTheme {
                    when (mode) {
                        "assignment" -> H2DNozzleAssignmentCard(listOf("#9D2235"), listOf("PLA"), listOf(1), {})
                        "multi" -> MultiColorDialog(listOf("#9D2235"), presets, emptyList(), onConfirm = {}, onDismiss = {})
                        "upload" -> UploadConfirmationDialog(list, requiredNozzleSides = sides,
                            onConfirm = {}, onDismiss = {})
                        "sync" -> SyncFilamentsDialog(list, presets, onConfirm = {}, onRestoreAll = {}, onDismiss = {})
                        else -> FilamentMappingDialog(list, presets, initialMapping = listOf(0),
                            physicalSlotSpace = physical, requiredNozzleSides = sides,
                            slotNozzleRoutes = if (sides.isEmpty()) emptyMap() else mapOf(0 to BambuSlotNozzleRoute(side, mode == "fts")),
                            onConfirm = {}, onDismiss = {})
                    }
                }
            }
        }
        val source = if (physical) "E1" else if (mode == "multi") "Color 1" else "Filament 1"
        assertOneLine(source)
        if (mode == "assignment") {
            listOf("Auto", "Left", "Right").forEach(::assertOneLine)
            return
        }
        if (sides.isNotEmpty()) assertOneLine(nozzleSideLabel(side))
        if (mode != "upload") {
            val tray = presets.first().label + (if (mode == "multi") "" else " · PLA") +
                if (mode == "fts") " · FTS" else if (sides.isEmpty()) "" else " · " + nozzleSideLabel(side).removeSuffix(" nozzle")
            val field = compose.onNodeWithText(tray, useUnmergedTree = true).assertIsDisplayed()
            val bottom = compose.onNodeWithText("#9D2235", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.bottom
            assertTrue("Picker must sit below the source", field.fetchSemanticsNode().boundsInRoot.top >= bottom)
            field.performClick()
            if (mode == "multi") compose.onNodeWithText("$tray · PLA").assertIsDisplayed()
            else compose.onAllNodesWithText(tray, useUnmergedTree = true).assertCountEquals(2)
        }
    }

    @Test
    fun fourFilamentLabelsAndPickersAreVisibleWithoutScrolling() {
        assertMappingVisible(4, (1..4).flatMap { filament ->
            listOf("Filament $filament", "E$filament · PLA")
        } + listOf("Auto-suggest", "Send to Printer"))
    }

    @Test
    fun singleFilamentLabelAndPickerAreVisible() {
        assertMappingVisible(1, listOf("Filament 1", "#FF0000", "E1 · PLA", "Send to Printer"))
    }

    private fun assertMappingVisible(count: Int, expected: List<String>) {
        val presets = defaultExtruderPresets()
        val filaments = presets.take(count).map { preset ->
            FilamentEntry(preset.index, preset.color, "PLA", FilamentSource.FILE_COLOUR)
        }
        compose.setContent {
            MaterialTheme {
                FilamentMappingDialog(
                    canonicalList = CanonicalFilamentList(filaments),
                    extruderPresets = presets,
                    initialMapping = List(count) { it },
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }
        expected.forEach { text ->
            compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
        }
    }
}
