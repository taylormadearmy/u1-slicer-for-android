package com.u1.slicer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.u1.slicer.gcode.GcodeLayer
import com.u1.slicer.gcode.GcodeMove
import com.u1.slicer.gcode.MoveType
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MoveInspectorUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun steppingMovesUpdatesCoordinatesAndResetsOnLayerChange() {
        val travel = GcodeMove(MoveType.TRAVEL, 0f, 0f, 1f, 2f, lineNumber = 11)
        val extrusion = GcodeMove(MoveType.EXTRUDE, 1f, 2f, 3f, 4f, 2, lineNumber = 15, featureLabel = "Brim")
        val layer = mutableStateOf(GcodeLayer(2, 0.6f, listOf(travel, extrusion)))
        compose.setContent { MaterialTheme { MoveInspector(layer.value, layer.value.index + 1, true) } }
        compose.onNodeWithText("Only sampled moves are available.").assertIsDisplayed()
        compose.onNodeWithText("Move 1 of 2").assertIsDisplayed()
        compose.onNodeWithContentDescription("Previous move").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Next move").performClick()
        compose.onNodeWithText("Line 15 · Brim · Preview tool T2").assertIsDisplayed()
        compose.onNodeWithText("From   X %.3f   Y %.3f mm".format(1f, 2f)).assertIsDisplayed()
        compose.onNodeWithText("To        X %.3f   Y %.3f mm".format(3f, 4f)).assertIsDisplayed()
        compose.onNodeWithContentDescription("Next move").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Previous move").performClick()
        compose.onNodeWithText("Move 1 of 2").assertIsDisplayed()
        compose.onNodeWithContentDescription("Next move").performClick()
        compose.runOnIdle { layer.value = layer.value.copy(index = 3) }
        compose.onNodeWithText("Move 1 of 2").assertIsDisplayed()
        compose.runOnIdle { layer.value = layer.value.copy(moves = listOf(extrusion)) }
        compose.onNodeWithText("Move 1 of 1").assertIsDisplayed()
        compose.onNodeWithContentDescription("Next move").assertDoesNotExist()
        compose.runOnIdle { layer.value = layer.value.copy(moves = emptyList()) }
        compose.onNodeWithText("No preview moves on this layer.").assertIsDisplayed()
    }
}
