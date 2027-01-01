package com.u1.slicer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.u1.slicer.gcode.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PrintInsightsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun narrowPreviewKeepsAllActionsVisibleAndRangeFieldsScrollable() {
        var selected: Pair<Int, Int>? = null
        val gcode = ParsedGcode(List(6) { GcodeLayer(it, it * .2f, emptyList()) }, 270f, 270f,
            insights = PrintInsights(50f, 105f, emptyList(), 0))
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(210.dp)) {
                    PreviewLayers(3, 3, 3, 6, false, gcode) { a, b -> selected = a to b }
                }
            }
        }
        compose.onNodeWithContentDescription("Play layers").assertIsDisplayed()
        compose.onNodeWithText("Inspect").assertIsDisplayed()
        compose.onNodeWithText("Show all").assertIsDisplayed()
        compose.onNodeWithText("Layers 2–2 of 3").assertIsDisplayed().performClick()
        compose.onNodeWithText("First layer").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Last layer").performScrollTo().performTextReplacement("1")
        compose.onNodeWithText("Enter layers", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Last layer").performScrollTo().performTextReplacement("2")
        compose.onNodeWithText("Show layers").performClick()
        compose.runOnIdle { assertEquals(3 to 4, selected) }
    }

    @Test fun selectLayerByExactSourceLine() {
        var selected: Pair<Int, Int>? = null
        val gcode = ParsedGcode(List(3) { i -> GcodeLayer(i, i * .2f, listOf(
            GcodeMove(MoveType.EXTRUDE, 0f, 0f, 3f, 4f, lineNumber = 10 + i)
        )) }, 270f, 270f)
        compose.setContent {
            MaterialTheme { PreviewLayers(0, 2, 3, 3, false, gcode) { a, b -> selected = a to b } }
        }
        compose.onNodeWithText("Layers ", substring = true).performClick()
        compose.onNodeWithText("Find layer by G-code line").performClick()
        compose.onNodeWithText("Show layers").assertIsNotEnabled()
        compose.onNodeWithText("G-code line").performTextInput("11")
        compose.onNodeWithText("Show layers").performClick()
        compose.runOnIdle { assertEquals(1 to 1, selected) }
    }

    @Test fun playbackRestartsFromFullViewAndPausesAtCurrentLayer() {
        val high = mutableIntStateOf(99)
        val gcode = ParsedGcode(List(100) { GcodeLayer(it, it * .2f, emptyList()) }, 270f, 270f)
        compose.setContent {
            MaterialTheme { PreviewLayers(0, high.intValue, 100, 100, false, gcode) { _, b -> high.intValue = b } }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Play layers").performClick()
        compose.mainClock.advanceTimeBy(450)
        compose.onNodeWithContentDescription("Pause layer playback").performClick()
        compose.mainClock.advanceTimeBy(50)
        val paused = high.intValue
        org.junit.Assert.assertTrue(paused in 1..8)
        compose.mainClock.advanceTimeBy(500)
        assertEquals(paused, high.intValue)
        compose.mainClock.autoAdvance = true
    }

    @Test fun firstLayerShortcutSelectsWholeMarkedRangeInOneTap() {
        var selected: Pair<Int, Int>? = null
        val gcode = ParsedGcode(List(6) { GcodeLayer(it, it * .2f, emptyList()) }, 270f, 270f,
            insights = PrintInsights(null, null, emptyList(), 0, 1..3))
        compose.setContent {
            MaterialTheme { PreviewLayers(0, 5, 6, 6, false, gcode) { a, b -> selected = a to b } }
        }
        compose.onNodeWithText("Inspect").performClick()
        compose.onNodeWithText("Show first layer only").performClick()
        compose.runOnIdle { assertEquals(1 to 3, selected) }
    }

    @Test fun inspectShowsFeedratesAndCanIsolateToolChange() {
        var selected: Pair<Int, Int>? = null
        val gcode = ParsedGcode(List(3) { GcodeLayer(it, it * .2f, emptyList()) }, 270f, 270f,
            insights = PrintInsights(50f, 105f, listOf(ToolTransition(1, 20, 1, 2)), 1))
        compose.setContent {
            MaterialTheme { PreviewLayers(0, 2, 3, 3, false, gcode) { a, b -> selected = a to b } }
        }
        compose.onNodeWithText("Inspect").performClick()
        compose.onNodeWithText("Infill and bottom surfaces", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("T1 → T2", substring = true).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1 to 1, selected) }
    }
}
