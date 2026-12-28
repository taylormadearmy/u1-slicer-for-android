package com.u1.slicer

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.u1.slicer.data.Printer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PreparePrinterPickerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun summaryAndGearAreIndependentActions() {
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                PrepareMachineSummary(PrepareMachine("Workshop", "Connected", true), true,
                    { actions.add("choose") }, { actions.add("edit") })
            }
        }
        compose.onNodeWithText("Workshop").performClick()
        compose.onNodeWithContentDescription("Printer settings").performClick()
        compose.runOnIdle { assertEquals(listOf("choose", "edit"), actions) }
    }

    @Test fun selectedPrinterAndManagementActionsAreAccessible() {
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    PrinterChoices(listOf(Printer("a", "Workshop"), Printer("b", "Garage")),
                        "a", "Connected · 0.4 mm", true,
                        { actions.add(it) }, { actions.add("add") }, { actions.add("manage") })
                }
            }
        }
        compose.onNodeWithText("Workshop").assertIsSelected()
        compose.onNodeWithText("Garage").assertIsNotSelected().performClick()
        compose.onNodeWithText("Add printer").performClick()
        compose.onNodeWithText("Manage printers").performClick()
        compose.runOnIdle { assertEquals(listOf("b", "add", "manage"), actions) }
    }
}
