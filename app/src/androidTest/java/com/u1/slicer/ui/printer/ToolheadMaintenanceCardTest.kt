package com.u1.slicer.ui.printer

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.u1.slicer.data.Printer
import com.u1.slicer.network.ExtruderStatus
import com.u1.slicer.network.PrinterStatus
import com.u1.slicer.network.ToolheadMaintenance
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ToolheadMaintenanceCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun userCanInspectLiveCountersAndTheyDisappearWhenUnavailable() {
        val printer = Printer("u1", "U1")
        val head = ExtruderStatus(2, 0f, 0f, maintenance = ToolheadMaintenance(50, 40, 1, null))
        val status = mutableStateOf(PrinterStatus("standby", 0f, extruders = listOf(head)))
        compose.setContent { MaterialTheme { ToolheadMaintenanceCard(printer, status.value) } }
        compose.onNodeWithText("Total switches", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Toolhead maintenance").assert(hasStateDescription("Collapsed")).performClick()
        compose.onNodeWithText("Toolhead maintenance").assert(hasStateDescription("Expanded"))
        compose.onNodeWithText("E3", substring = true).assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText("Since maintenance  40", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Retries  1", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Errors", substring = true).assertDoesNotExist()
        compose.runOnIdle {
            val updated = head.copy(maintenance = ToolheadMaintenance(51, 41, 1, 0))
            status.value = status.value.copy(extruders = listOf(updated))
        }
        compose.onNodeWithText("Since maintenance  41", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Errors  0", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Toolhead maintenance").performClick()
        compose.onNodeWithText("Total switches", substring = true).assertDoesNotExist()
        compose.runOnIdle { status.value = status.value.copy(extruders = emptyList()) }
        compose.onNodeWithText("Toolhead maintenance").assertDoesNotExist()
    }
}
