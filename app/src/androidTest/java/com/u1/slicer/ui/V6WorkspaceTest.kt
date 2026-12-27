package com.u1.slicer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.u1.slicer.PreviewEmptyState
import com.u1.slicer.PreparePanes
import com.u1.slicer.data.SliceJob
import com.u1.slicer.machine.PrinterWizardViewModel
import com.u1.slicer.machine.VendorCatalogEntry
import com.u1.slicer.machine.VendorCatalogIndex
import com.u1.slicer.ui.machine.PrinterWizardScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class V6WorkspaceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun directLayerSelectionValidatesBeforeApplying() {
        var applied: Pair<Int, Int>? = null
        compose.setContent {
            MaterialTheme { PreviewLayers(0, 99, 100, 100, true) { lo, hi -> applied = lo to hi } }
        }
        compose.onNodeWithText("Simplified preview", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Layers 1–100 of 100").performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("40")
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("30")
        compose.onNodeWithText("Show layers").assertIsNotEnabled()
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("45")
        compose.onNodeWithText("Show layers").performClick()
        compose.runOnIdle { assertEquals(39 to 44, applied) }
    }

    @Test fun catalogueBackRestoresManufacturerQuery() {
        val wizard = PrinterWizardViewModel(
            vendorNames = List(10) { "Vendor $it" },
            fetchIndex = { VendorCatalogIndex(it, "1", listOf(VendorCatalogEntry("Model A", "a")), emptyList()) },
            resolveMachine = { _, _ -> error("Unexpected profile download") },
            validate = { error("Unexpected validation") },
            save = { _, _, _ -> error("Unexpected save") }
        )
        compose.setContent { MaterialTheme { PrinterWizardScreen(wizard) {} } }
        compose.onNode(hasSetTextAction()).performTextInput("vendor 8")
        compose.onNodeWithText("Vendor 8").performClick()
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Model A").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Back").performClick()
        compose.onNodeWithText("Vendor 8").assertIsDisplayed()
        compose.onNodeWithText("Vendor 1").assertDoesNotExist()
    }

    @Test fun phoneInspectorCanCollapseWithoutLosingSelection() {
        var done = false
        compose.setContent {
            MaterialTheme {
                PreparePanes("Plate.3mf", "Right ear", 1, { done = true },
                    viewer = { Text("Bed") }, inspector = { Text("Transform tools") })
            }
        }
        compose.onNodeWithContentDescription("Collapse inspector").performClick()
        compose.onNodeWithText("Bed").assertIsDisplayed()
        compose.onNodeWithText("Right ear").assertIsDisplayed()
        compose.onNodeWithContentDescription("Show inspector").performClick()
        compose.onNodeWithText("Transform tools").assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        compose.runOnIdle { assertEquals(true, done) }
    }

    @Test fun suggestionsOnlySaveOnCreate() {
        val saved = mutableListOf<Pair<List<Int>, List<Int>>>()
        compose.setContent {
            MaterialTheme {
                CreateMixSlotDialog(
                    physicalFilamentColours = listOf(Color.Red, Color.Green, Color.Blue, Color.White),
                    physicalFilamentLabels = listOf("E1", "E2", "E3", "E4"),
                    suggestedPairs = listOf(listOf(2, 4)),
                    onConfirmN = { components, weights, _, _, _, _ -> saved.add(components to weights) },
                    onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("Suggested 50/50 mixes (1)").performScrollTo().performClick()
        compose.onNodeWithText("E2 + E4").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(0, saved.size) }
        compose.onNodeWithText("Create").performClick()
        compose.runOnIdle { assertEquals(listOf(listOf(2, 4) to listOf(50, 50)), saved) }
    }

    @Test fun missingProfileOffersSetupInsteadOfSlicing() {
        var opened = false
        compose.setContent {
            MaterialTheme {
                PreviewEmptyState(modelLoaded = true, onChooseProfile = { opened = true })
            }
        }
        compose.onNodeWithText("Slice Now").assertDoesNotExist()
        compose.onNodeWithText("Select a machine profile").performClick()
        compose.runOnIdle { assertEquals(true, opened) }
    }

    @Test fun filteredJobRequiresConfirmationAndCancelPreservesSelection() {
        val job = SliceJob(
            id = 1, modelName = "Badge.3mf", gcodePath = "test.gcode", totalLayers = 5,
            estimatedTimeSeconds = 80f, estimatedFilamentMm = 100f, layerHeight = 0.2f,
            fillDensity = 0.2f, nozzleTemp = 210, bedTemp = 60, supportEnabled = false, filamentType = "PLA"
        )
        val deleted = mutableListOf<Long>()
        compose.setContent {
            MaterialTheme {
                JobsScreen(
                    jobs = listOf(job.copy(id = 2, modelName = "Gear.stl"), job),
                    onDelete = { deleted.add(it.id) }, onDeleteAll = { error("Unexpected clear") }, onShare = {}
                )
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("badge")
        compose.onNodeWithText("Gear.stl").assertDoesNotExist()
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(emptyList<Long>(), deleted) }
        compose.onNodeWithText("Badge.3mf").assertExists()
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        compose.onNode(hasText("Delete") and hasAnyAncestor(isDialog())).performClick()
        compose.runOnIdle { assertEquals(listOf(1L), deleted) }
    }
}
