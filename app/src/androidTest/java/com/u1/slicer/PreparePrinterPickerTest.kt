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

    @Test fun betaInformationOpensWithoutSwitchingPrinter() {
        val actions = mutableListOf<String>()
        val bambu = Printer("b", "Garage", com.u1.slicer.data.PrinterKind.BAMBU_LAN,
            bambu = com.u1.slicer.data.BambuConfig("192.0.2.1", "12345678", "serial",
                com.u1.slicer.data.BambuModel.A1_MINI, 0.4f))
        compose.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    PrinterChoices(listOf(Printer("a", "Workshop"), bambu), "a", "Offline", false,
                        { actions.add(it) }, {}, {})
                }
            }
        }
        compose.onAllNodesWithText("Beta").assertCountEquals(1)
        compose.onNodeWithText("Beta").performClick()
        compose.onNodeWithText("H2D and A1 Mini", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Workshop").assertIsSelected()
        compose.runOnIdle { assertEquals(emptyList<String>(), actions) }
    }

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
