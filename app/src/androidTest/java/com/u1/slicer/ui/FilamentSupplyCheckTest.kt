package com.u1.slicer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.u1.slicer.SliceCompleteSummaryCard
import com.u1.slicer.data.SliceResult
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FilamentSupplyCheckTest {
    @get:Rule val compose = createComposeRule()

    @Test fun closingWithInvalidEntriesDoesNotMakeTheCheckLookComplete() {
        compose.setContent {
            MaterialTheme {
                Column {
                    FilamentSupplyCheck(1, mapOf(1 to "10.00".toBigDecimal()), physicalTools = true)
                }
            }
        }
        compose.onNodeWithText("Check remaining filament").performClick()
        compose.onNodeWithText("Estimate filament cost").performScrollTo().performClick()
        compose.onNodeWithText("E2 available (g)").performScrollTo().performTextReplacement("1.2.3")
        compose.onNodeWithText("E2 price per kg").performScrollTo().performTextReplacement("-12")
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("0 of 1 checked · 1 invalid").assertIsDisplayed()
        compose.onNodeWithText("0 short", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Check invalid prices").assertIsDisplayed()
    }

    @Test fun optionalPricesShowPartialThenTotalCostAndResetWithThePreview() {
        val artifact = mutableStateOf(1)
        compose.setContent {
            MaterialTheme {
                Column {
                    FilamentSupplyCheck(
                        artifactId = artifact.value,
                        needs = mapOf(1 to "250.00".toBigDecimal(), 3 to "100.00".toBigDecimal()),
                        physicalTools = false,
                    )
                }
            }
        }
        compose.onNodeWithText("Check remaining filament").performClick()
        compose.onNodeWithText("Filament 2 price per kg").assertDoesNotExist()
        compose.onNodeWithText("Estimate filament cost").performScrollTo().performClick()
        compose.onNodeWithText("Filament 2 price per kg").performScrollTo().performTextReplacement("12,50")
        compose.onNodeWithText("Filament 2 cost 3.13").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Partial filament cost 3.13 · 1 of 2 priced").assertIsDisplayed()
        compose.onNodeWithText("Check remaining filament").performClick()
        compose.onNodeWithText("Filament 4 price per kg").performScrollTo().performTextReplacement("25")
        compose.onNodeWithText("Estimated filament cost 5.63").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Estimated filament cost 5.63").assertIsDisplayed()
        compose.onNodeWithText("checked", substring = true).assertDoesNotExist()
        compose.runOnIdle { artifact.value = 2 }
        compose.onNodeWithText("Estimated filament cost 5.63").assertDoesNotExist()
    }

    @Test fun sparseFileRowsCheckIndependentlyAndNewPreviewClearsAmounts() {
        val result = mutableStateOf(SliceResult(true, false, "", "one", 10, 100f, 5000f, 15f))
        compose.setContent {
            MaterialTheme {
                SliceCompleteSummaryCard(
                    result = result.value,
                    hasFilamentFooterOrder = true,
                    perExtruderFilamentMm = listOf(0f, 2000f, 0f, 3000f),
                    perExtruderFilamentGrams = listOf(0f, 6f, 0f, 9f),
                    plateFileIndices = listOf(1, 3),
                )
            }
        }
        compose.onNodeWithText("Filament 2 available (g)").assertDoesNotExist()
        compose.onNodeWithText("Check remaining filament").performClick()
        compose.onNodeWithText("Filament 1 available (g)").assertDoesNotExist()
        compose.onNodeWithText("Filament 2 available (g)").performScrollTo().performTextReplacement("5,5")
        compose.onNodeWithText("Short by 0.50 g").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("1 of 2 checked · 1 short").assertIsDisplayed()
        compose.onNodeWithText("Check remaining filament").performClick()
        compose.onNodeWithText("Filament 4 available (g)").performScrollTo().performTextReplacement("10")
        compose.onNodeWithText("Estimated surplus 1.00 g").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("2 of 2 checked · 1 short").assertIsDisplayed()
        compose.runOnIdle { result.value = result.value.copy(gcodePath = "two") }
        compose.onNodeWithText("2 of 2 checked · 1 short").assertDoesNotExist()
    }

    @Test fun mixRowsUsePhysicalToolsAndAllowClearingTheCheck() {
        compose.setContent {
            MaterialTheme {
                SliceCompleteSummaryCard(
                    result = SliceResult(true, false, "", "mix", 10, 100f, 2200f, 7f),
                    hasFilamentFooterOrder = true,
                    perExtruderFilamentMm = listOf(0f, 0f, 2200f),
                    mixToolSpacePalette = listOf("#FF0000", "#00FF00", "#0000FF"),
                )
            }
        }
        compose.onNodeWithText("Check remaining filament").performClick()
        compose.onNodeWithText("E3 available (g)").performScrollTo().performTextReplacement("7")
        compose.onNodeWithText("No margin").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Estimate filament cost").performScrollTo().performClick()
        compose.onNodeWithText("E3 price per kg").performScrollTo().performTextReplacement("20")
        compose.onNodeWithText("E3 cost 0.14").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Clear").performClick()
        compose.onNodeWithText("E3 price per kg").assertDoesNotExist()
        compose.onNodeWithText("Unchecked").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Estimated filament cost", substring = true).assertDoesNotExist()
        compose.onNodeWithText("checked", substring = true).assertDoesNotExist()
    }
}
