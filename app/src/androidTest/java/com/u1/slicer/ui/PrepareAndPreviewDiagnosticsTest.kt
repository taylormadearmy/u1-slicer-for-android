package com.u1.slicer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.u1.slicer.PrintSetupSection
import com.u1.slicer.SlicerViewModel.FilamentOverride
import com.u1.slicer.data.ExtruderPreset
import com.u1.slicer.data.FilamentNozzleChoice
import com.u1.slicer.data.FilamentProfile
import com.u1.slicer.gcode.KlipperCommandFinding
import com.u1.slicer.machine.GcodeFlavor
import com.u1.slicer.slice.SlicerTarget
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrepareAndPreviewDiagnosticsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun negativeEulerAngleIsEditableWithoutAPendingChangeAndControlsNameTheirAxis() {
        val rotation = mutableStateOf(-90f)
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(240.dp)) {
                    AxisSlider("Rotate X", rotation.value, 0) { rotation.value = it }
                }
            }
        }
        compose.onNodeWithText("270.0").assertIsDisplayed()
        compose.onNodeWithText("Enter 0 to 360 degrees").assertDoesNotExist()
        compose.onNodeWithText("Apply", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Rotate X in degrees").assertIsDisplayed()
        compose.onNodeWithContentDescription("Rotate X plus 90 degrees").performClick()
        compose.onNodeWithText("0.0").assertIsDisplayed()
        compose.onNodeWithContentDescription("Rotate X minus 90 degrees").performClick()
        compose.onNodeWithText("270.0").assertIsDisplayed()
    }

    @Test fun compactSourceNumberSurvivesOnANarrowScreenAndInSyncDialog() {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(280.dp).verticalScroll(rememberScrollState())) {
                    PrintSetupSection(
                        detectedColors = listOf("#123456"), colorMapping = null,
                        displayFileIndices = listOf(2), extruderPresets = listOf(ExtruderPreset(0)),
                        slotCount = 1, filaments = emptyList(), onMappingChange = {}, isBambuPrinter = true,
                    )
                }
            }
        }
        compose.onNodeWithText("Filament 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Change colour for Filament 3, #123456").assertIsDisplayed()
        compose.onNodeWithContentDescription("Change material for Filament 3, PLA").assertIsDisplayed()
        compose.onNodeWithText("Use loaded printer spools (1)").performScrollTo().performClick()
        compose.onNode(hasText("Filament 3") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNodeWithText("Filament 1").assertDoesNotExist()
    }

    @Test fun lastColourCanBeReachedInALongRemapDialog() {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PrintSetupSection(
                        detectedColors = List(16) { "#123456" }, colorMapping = null,
                        extruderPresets = listOf(ExtruderPreset(0)), filaments = emptyList(), onMappingChange = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Remap file colours to tools").performClick()
        compose.onNodeWithContentDescription("Filament 16 to E4").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Apply").performClick()
        compose.onNodeWithText("Colour remap").assertDoesNotExist()
    }

    @Test fun singleFilamentCanSelectSavedNozzleTemperaturesAndReturnToDefault() {
        val saved = FilamentProfile(
            id = 1, name = "Clear PETG", material = "PETG", nozzleTemp = 250,
            nozzleTempInitialLayer = 255, bedTemp = 70, retractLength = 0.8f, retractSpeed = 45f,
        )
        val edits = mutableStateOf(emptyMap<Int, FilamentOverride>())
        compose.setContent {
            MaterialTheme {
                PrintSetupSection(
                    detectedColors = emptyList(), colorMapping = null, extruderPresets = listOf(ExtruderPreset(0)),
                    filaments = listOf(saved, saved.copy(id = 2, name = "Too hot", nozzleTempInitialLayer = 302)),
                    onMappingChange = {}, filamentOverrides = edits.value,
                    onNozzleChoice = { row, profile ->
                        edits.value = mapOf(row to FilamentOverride(
                            materialType = profile.material, nozzleChoice = FilamentNozzleChoice(profile),
                        ))
                    },
                    onMaterialOverride = { row, material ->
                        edits.value = if (material == null) emptyMap() else mapOf(row to FilamentOverride(materialType = material))
                    },
                )
            }
        }
        compose.onNodeWithText("PLA").performClick()
        compose.onNodeWithText("Too hot").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Clear PETG").performScrollTo().performClick()
        compose.onNodeWithText("250°C").assertIsDisplayed()
        compose.onNodeWithText("Clear PETG · First layer 255°C").assertIsDisplayed()
        compose.onNodeWithText("PETG").performClick()
        compose.onNodeWithText("Reset to default").performScrollTo().performClick()
        compose.onNodeWithText("PLA").assertIsDisplayed()
        compose.onNodeWithText("250°C").assertDoesNotExist()
    }

    @Test fun compatibilityWarningGoesAwayWhenThePrinterChanges() {
        val target = mutableStateOf(SlicerTarget.GenericKlipper)
        compose.setContent {
            MaterialTheme {
                KlipperCompatibilityNotice(
                    target.value, GcodeFlavor.KLIPPER, listOf(KlipperCommandFinding("M205", 42)),
                )
            }
        }
        compose.onNodeWithText("M205 (line 42)").assertIsDisplayed()
        compose.runOnIdle { target.value = SlicerTarget.BambuA1Mini }
        compose.onNodeWithText("Check Klipper compatibility").assertDoesNotExist()
    }
}
