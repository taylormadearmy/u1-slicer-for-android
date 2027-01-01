package com.u1.slicer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertIsNotEnabled
import com.u1.slicer.FlowCatalogue
import com.u1.slicer.FilamentFlows
import androidx.test.platform.app.InstrumentationRegistry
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

    @Test fun defaultProfileShowsInheritedValuesAndSavesOverrides() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val flows = FilamentFlows(FlowCatalogue(context.assets.open("filament-flow.tsv")),
            "Bambu Lab H2D 0.4 nozzle", 0.4f, emptyMap(), emptyList(), emptyList())
        val saved = mutableStateOf(filament.copy(isDefault = true))
        compose.setContent {
            MaterialTheme {
                FilamentScreen(listOf(saved.value), {}, { saved.value = it }, {}, {}, {}, { 0 }, {},
                    expandProfilesByDefault = true, flows = flows)
            }
        }
        compose.onNodeWithText("12.0 (Generic PLA", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("0.98 (Generic PLA", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Edit").performScrollTo().performClick()
        compose.onNodeWithText("Inherited 12.0 (Generic PLA", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Inherited 0.98 (Generic PLA", substring = true).performScrollTo().assertIsDisplayed()
        val speed = compose.onNodeWithText("Max volumetric speed", substring = true)
        speed.performScrollTo().performTextReplacement("0")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        speed.performTextReplacement("9.5")
        compose.onNodeWithText("Flow ratio").performScrollTo().performTextReplacement("0.96")
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle {
            assertEquals(9.5f, saved.value.maxVolumetricSpeed)
            assertEquals(0.96f, saved.value.flowRatio)
            assertEquals(true, saved.value.isDefault)
        }
    }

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
