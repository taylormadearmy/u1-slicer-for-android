package com.u1.slicer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.u1.slicer.SliceCompleteActionBar
import com.u1.slicer.bambu.ThreeMfPlate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ScreenshotReviewTest {
    @get:Rule val compose = createComposeRule()

    @Test fun disabledSendingHasAnExplanation() {
        compose.setContent {
            MaterialTheme {
                SliceCompleteActionBar(onShare = {}, onSave = {}, canMapAndPrint = false, canUploadOnly = false)
            }
        }
        compose.onNodeWithText("Sending is unavailable", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Save").assertIsEnabled()
    }

    @Test fun offlineShowsLocalActionsAndExplainsHowToEnableSending() {
        val offline = mutableStateOf(true)
        compose.setContent {
            MaterialTheme { SliceCompleteActionBar(onShare = {}, onSave = {}, offline = offline.value) }
        }
        compose.onNodeWithText("Share").assertIsDisplayed()
        compose.onNodeWithText("Save").assertIsDisplayed()
        compose.onNodeWithText("Add a printer address", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Map & Print").assertDoesNotExist()
        compose.onNodeWithText("Upload Only").assertDoesNotExist()
        compose.runOnIdle { offline.value = false }
        compose.onNodeWithText("Map & Print").assertIsDisplayed()
        compose.onNodeWithText("Upload Only").assertIsDisplayed()
    }

    @Test fun plateCountAndObjectCountsIncludeTheLastScrollablePlate() {
        val plates = (1..9).map { ThreeMfPlate(it, "Part $it", List(it) { n -> n.toString() }) }
        var selected = 0
        compose.setContent {
            MaterialTheme { PlateSelectDialog(plates, 270f, 270f, { selected = it }, {}) }
        }
        compose.onNodeWithText("Select Plate (9)").assertIsDisplayed()
        compose.onNodeWithText("1 object").assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(8)
        compose.onNodeWithText("9 objects").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(9, selected) }
    }
}
