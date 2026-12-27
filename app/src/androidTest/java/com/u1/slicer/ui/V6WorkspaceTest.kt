package com.u1.slicer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.u1.slicer.PreviewEmptyState
import com.u1.slicer.PreparePanes
import com.u1.slicer.data.SliceJob
import com.u1.slicer.data.SlicingOverrides
import com.u1.slicer.data.OverrideMode
import com.u1.slicer.data.OverrideValue
import com.u1.slicer.machine.PrinterWizardViewModel
import com.u1.slicer.machine.VendorCatalogEntry
import com.u1.slicer.machine.VendorCatalogIndex
import com.u1.slicer.ui.machine.PrinterWizardScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class V6WorkspaceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun matchingSupportMaterialsWritesOnlyTheMappedInterface() {
        val initial = SlicingOverrides(wallCount = OverrideValue(OverrideMode.OVERRIDE, 3))
        val updates = mutableListOf<SlicingOverrides>()
        val mix = MixedSupport(com.u1.slicer.data.ExtruderPreset(2),
            com.u1.slicer.data.ExtruderPreset(0, materialType = "PETG"), 1)
        compose.setContent { Column { MixedSupportAdvice(mix, initial) { updates.add(it) } } }
        compose.onNodeWithText("E3 (PLA)", substring = true).assertExists()
        compose.onNodeWithText("Use support filament for contact layers across projects").performClick()
        compose.runOnIdle {
            assertEquals(listOf(initial.copy(supportInterfaceFilament = OverrideValue(OverrideMode.OVERRIDE, 1))), updates)
        }
    }

    @Test fun paintDepthEditsAreLocalUntilDone() {
        val depth = com.u1.slicer.aipaint.PaintDepth(2, 3)
        val changes = mutableListOf<com.u1.slicer.aipaint.PaintDepth>()
        compose.setContent { PaintDepthButton(depth, depth) { changes.add(it) } }
        compose.onNodeWithText("Depth").performClick()
        compose.onNodeWithContentDescription("Increase Top depth").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(emptyList<Any>(), changes) }
        compose.onNodeWithText("Depth").performClick()
        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithContentDescription("Decrease Bottom depth").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.runOnIdle { assertEquals(listOf(depth.copy(bottom = 2)), changes) }
    }

    @Test fun supportBaseCorrectionPreservesOtherOverrides() {
        val initial = SlicingOverrides(
            supports = OverrideValue(OverrideMode.OVERRIDE, true),
            supportPattern = OverrideValue(OverrideMode.OVERRIDE, "lightning"),
            wallCount = OverrideValue(OverrideMode.OVERRIDE, 5)
        )
        val current = androidx.compose.runtime.mutableStateOf(initial)
        compose.setContent {
            Column {
                SupportPatternAdvice(com.u1.slicer.data.SliceConfig(), current.value, emptyMap()) {
                    current.value = it
                }
            }
        }
        val action = compose.onNodeWithText("Use default support base across projects")
        action.performClick()
        action.assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(initial.copy(supportPattern = OverrideValue(OverrideMode.OVERRIDE, "default")), current.value)
        }
    }

    @Test fun settingsDraftOnlyCommitsValidInputOnApply() {
        val updates = mutableListOf<SlicingOverrides>()
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SlicingOverridesAccordion(SlicingOverrides(), { updates.add(it) })
                }
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("layer height")
        compose.onNodeWithText("Layer Height").performScrollTo().performClick()
        compose.onNodeWithText("Override").performClick()
        val draft = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
        draft.performTextReplacement("0,")
        compose.onNodeWithText("Apply").assertIsNotEnabled()
        draft.performTextReplacement("0,16")
        compose.runOnIdle { assertEquals(0, updates.size) }
        compose.onNodeWithText("Apply").performClick()
        compose.runOnIdle { assertEquals(OverrideValue(OverrideMode.OVERRIDE, 0.16f), updates.single().layerHeight) }
    }

    @Test fun resetRequiresConfirmationAndKeepsCalibrationChoice() {
        val updates = mutableListOf<SlicingOverrides>()
        val original = SlicingOverrides(layerHeight = OverrideValue(OverrideMode.OVERRIDE, 0.16f),
            flowCalibration = false)
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SlicingOverridesAccordion(original, { updates.add(it) }, saveImmediately = true)
                }
            }
        }
        val reset = compose.onNodeWithText("Reset all overrides and Orca selections to File")
        reset.performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(0, updates.size) }
        reset.performClick()
        compose.onNodeWithText("Reset all").performClick()
        compose.runOnIdle { assertEquals(SlicingOverrides(flowCalibration = false), updates.single()) }
    }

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
