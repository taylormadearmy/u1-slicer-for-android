package com.u1.slicer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.u1.slicer.PreviewEmptyState
import com.u1.slicer.data.SliceJob
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class V6WorkspaceTest {
    @get:Rule val compose = createComposeRule()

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
