package com.u1.slicer.ui.printer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.u1.slicer.gcode.parseLivePrint
import kotlinx.coroutines.runBlocking
import org.junit.rules.TemporaryFolder

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.u1.slicer.data.Printer
import com.u1.slicer.network.PrinterStatus
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LivePrintUiTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    @Test fun shortViewportKeepsModelAndToggleReachableAtLargeFontScale() {
        val file = temp.newFile().apply { writeText("G1 Z0.2\nG1 X10 E1\nT1\nG1 X25 E2") }
        val preview = runBlocking { parseLivePrint(file, 270f, 270f) }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MaterialTheme {
                    Box(Modifier.size(240.dp, 160.dp)) {
                        LivePrintChart(preview, 0, u1 = true, paused = false)
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Live 3D model").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Show full model").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Full 3D model").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Follow print").performScrollTo().assertIsDisplayed()
    }

    @Test fun loadsOnlyOnDemandFollowsProgressAndClosesWhenJobChanges() {
        MockWebServer().use { server ->
            val body = "M83\nM73 P10 R40\nG1 Z0.2\nG1 X1 E1\n;LAYER_CHANGE\nM73 P20 R35\nT2\nG1 Z0.4\nG1 X5 E1\n"
            server.enqueue(MockResponse().setBody(body))
            val printer = Printer("test", "Test", moonrakerUrl = server.url("/").toString())
            val state = mutableStateOf(PrinterStatus("printing", 0.25f, "example.gcode",
                fileSize = body.length.toLong(), filePosition = 32))
            compose.setContent { MaterialTheme { LivePrintButton(printer, state.value, 270f, 270f) } }
            compose.onNodeWithText("Live 3D preview").assertIsDisplayed()
            assertEquals(0, server.requestCount)
            compose.onNodeWithText("Live 3D preview").performClick()
            compose.waitUntil(10000) {
                compose.onAllNodesWithText("Next extrusion tool", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Show full model").performScrollTo().performClick()
            compose.onNodeWithText("Follow print").performScrollTo().performClick()
            compose.onNodeWithText("~5 min", substring = true).performScrollTo().assertIsDisplayed()
            compose.runOnIdle { state.value = state.value.copy(state = "paused") }
            compose.onNodeWithText("~5 min", substring = true).assertDoesNotExist()
            compose.runOnIdle { state.value = state.value.copy(filePosition = body.length.toLong()) }
            compose.onNodeWithText("Next extrusion tool", substring = true).assertDoesNotExist()
            compose.runOnIdle { state.value = state.value.copy(filename = "another.gcode") }
            compose.onNodeWithText("Close").assertDoesNotExist()
            assertEquals(1, server.requestCount)
        }
    }
}
