package com.u1.slicer.ui.printer

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.u1.slicer.network.BedMesh
import org.junit.Rule
import org.junit.Test

class BedMeshChartTest {
    @get:Rule val compose = createComposeRule()

    @Test fun accessibilityActionsReadIndividualPointsWithoutDragging() {
        val mesh = BedMesh(listOf(listOf(-0.1f, 0f), listOf(0f, 0.1f)), "default", false, null)
        compose.setContent { MaterialTheme { BedMeshChart(mesh) } }
        val node = compose.onNodeWithContentDescription("3D bed mesh")
        fun select(label: String, column: Int) {
            val actions = node.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            compose.runOnIdle { check(actions.single { it.label == label }.action()) }
            val reading = node.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            check(reading.startsWith("Row 1, column $column") && reading.contains("Z "))
        }
        select("Next point", 1)
        select("Next point", 2)
        select("Previous point", 1)
    }

    @Test fun viewTiltAndCompareNewReadingThenClearReference() {
        val bounds = BedMesh.Bounds(0f, 0f, 100f, 100f)
        val first = BedMesh(listOf(listOf(0f, 1f), listOf(0f, 1f)), "before", false, bounds)
        val mesh = mutableStateOf(first)
        val reference = mutableStateOf<BedMesh?>(null)
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MeshAnalysis(mesh.value, reference.value) { reference.value = it }
                }
            }
        }
        compose.onNodeWithText("View without tilt").assertDoesNotExist()
        compose.onNodeWithText("Compare, analyse or copy").performScrollTo().performClick()
        compose.onNodeWithText("View without tilt").performScrollTo().performClick()
        compose.onNodeWithText("Tilt removed", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Show original").performScrollTo().performClick()
        compose.onNodeWithText("Keep original as reference").performScrollTo().performClick()
        compose.runOnIdle { mesh.value = BedMesh(listOf(listOf(0f, 1f), listOf(0f, 2f)), "after", false, bounds) }
        compose.onNodeWithText("Compare with reference").performScrollTo().performClick()
        compose.onNodeWithText("Change from reference", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Clear reference").performScrollTo().performClick()
        compose.onNodeWithText("after ·", substring = true, ignoreCase = false).assertExists()
    }

    @Test fun inspectRotateAndReset() {
        val mesh = BedMesh(listOf(listOf(-0.1f, 0f), listOf(0f, 0.1f)), "default", false, null)
        compose.setContent { MaterialTheme { BedMeshChart(mesh) } }
        compose.onNodeWithText("default · 2 × 2 probed").assertIsDisplayed()
        val chart = compose.onNodeWithContentDescription("3D bed mesh")
        chart.performTouchInput { swipeLeft() }
        chart.performTouchInput { click(center) }
        compose.onNodeWithText("column", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Top view").performClick()
        compose.onNodeWithText("Low ", substring = true).performClick()
        compose.onNodeWithText("Row 1, column 1", substring = true).assertIsDisplayed()
        compose.onNodeWithText("High ", substring = true).performClick()
        compose.onNodeWithText("Row 2, column 2", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Reset view").performClick()
        compose.onNodeWithText("column", substring = true).assertDoesNotExist()
    }
}
