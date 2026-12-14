package com.u1.slicer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.u1.slicer.data.FilamentProfile
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FilamentCardTest {
    @get:Rule val compose = createComposeRule()

    private val filament = FilamentProfile(
        id = 1, name = "Inland PLA+ U1", material = "PLA", nozzleTemp = 220,
        bedTemp = 60, retractLength = 0.8f, retractSpeed = 45f,
    )

    @Test
    fun collapsedCardExpandsAndKeepsActionsWorking() {
        var applied = 0
        compose.setContent {
            MaterialTheme {
                FilamentCard(filament, false, {}, {}, { applied++ }, {})
            }
        }
        compose.onNodeWithText(filament.name).assertIsDisplayed()
        compose.onNodeWithText("Nozzle").assertDoesNotExist()
        compose.onNodeWithText("Apply").assertDoesNotExist()
        compose.onNodeWithText(filament.name).performClick()
        compose.onNodeWithText("Nozzle").assertIsDisplayed()
        compose.onNodeWithText("Apply").performClick()
        compose.runOnIdle { assertEquals(1, applied) }
        compose.onNodeWithContentDescription("Collapse ${filament.name}").performClick()
        compose.onNodeWithText("Apply").assertDoesNotExist()
    }

    @Test
    fun changingDefaultUpdatesExistingCard() {
        val expanded = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                FilamentCard(filament, expanded.value, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Apply").assertIsDisplayed()
        compose.runOnIdle { expanded.value = false }
        compose.onNodeWithText("Apply").assertDoesNotExist()
    }
}
