package com.u1.slicer.ui.printer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.u1.slicer.network.PrinterHistory
import com.u1.slicer.network.PrinterJob

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.u1.slicer.data.Printer
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrintHistoryButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test fun largeTextKeepsFilterAndNamedDetailsReachableInNarrowWindow() {
        val job = PrinterJob("gear.gcode", "Printer shutdown", 100000, 32, null, layers = 12)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MaterialTheme {
                    Box(Modifier.size(220.dp, 190.dp)) { HistoryList(PrinterHistory(listOf(job), null)) }
                }
            }
        }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(1)
        compose.onNodeWithText("All statuses").performScrollTo().performClick()
        compose.onNodeWithText("Printer shutdown").performClick()
        compose.onNodeWithText("Clear").performScrollTo().assertIsDisplayed().performClick()
        list.performScrollToIndex(2)
        val details = compose.onNodeWithContentDescription("Job details for gear.gcode")
        details.performScrollTo().assert(hasStateDescription("Collapsed")).performClick()
        details.assert(hasStateDescription("Expanded"))
        compose.onNodeWithText("Model layers  12").performScrollTo().assertIsDisplayed()
    }

    @Test fun combinesSearchAndStatusAndExpandsDetailsWithoutMoreRequests() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":{"jobs":[
                {"filename":"part.gcode","status":"completed","start_time":100},
                {"filename":"private/part-old.gcode","status":"error","start_time":200,
                 "total_duration":96,"metadata":{"layer_count":34,"estimated_time":120}},
                {"filename":"other.gcode","status":"error","start_time":300}
            ]}}"""))
            server.enqueue(MockResponse().setResponseCode(404))
            val printer = Printer("studio", "Studio", moonrakerUrl = server.url("/").toString())
            compose.setContent { MaterialTheme { PrintHistoryButton(printer, Modifier) } }
            compose.onNodeWithText("Print history").performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithText("Totals unavailable").fetchSemanticsNodes().isNotEmpty()
            }
            val list = compose.onNode(hasScrollToIndexAction())
            list.performScrollToIndex(1)
            compose.onNode(hasSetTextAction()).performTextInput("PART")
            compose.onNode(hasSetTextAction()).performImeAction()
            compose.onNodeWithText("Showing 2 of 3 recent jobs").assertExists()
            compose.onNodeWithText("All statuses").performScrollTo().performClick()
            compose.onNodeWithText("Failed").performClick()
            compose.onNodeWithText("Showing 1 of 3 recent jobs").assertExists()
            list.performScrollToIndex(2)
            compose.onNodeWithText("part-old.gcode").assertIsDisplayed()
            compose.onNodeWithText("Job details").performScrollTo().performClick()
            compose.onNodeWithText("Elapsed including pauses  1m 36s").assertExists()
            compose.onNodeWithText("Slicer estimate  2m 0s").assertExists()
            compose.onNodeWithText("Model layers  34").performScrollTo().assertIsDisplayed()
            list.performScrollToIndex(1)
            compose.onNodeWithText("Clear").performScrollTo().performClick()
            compose.onNodeWithText("Showing 3 of 3 recent jobs").assertExists()
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun opensOnDemandRetriesAndClearsHistoryWhenPrinterChanges() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403).setBody("private"))
            server.enqueue(MockResponse().setBody("""{"result":{"jobs":[
                {"filename":"private/widget.gcode","status":"completed","print_duration":64}
            ]}}"""))
            server.enqueue(MockResponse().setBody("""{"result":{"job_totals":{"total_jobs":7}}}"""))
            val printer = mutableStateOf(Printer("u1", "Studio", moonrakerUrl = server.url("/").toString()))
            compose.setContent { MaterialTheme { PrintHistoryButton(printer.value, Modifier) } }
            compose.waitForIdle()
            assertEquals(0, server.requestCount)
            compose.onNodeWithText("Print history").performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithText("API key", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("private", substring = true).assertDoesNotExist()
            compose.onNodeWithText("Refresh").performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithText("Printer totals").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Jobs  7").assertExists()
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
            compose.onNodeWithText("widget.gcode").assertIsDisplayed()
            compose.onNodeWithText("Completed").assertExists()
            compose.onNodeWithText("1m 4s").assertExists()
            compose.onNodeWithText("private", substring = true).assertDoesNotExist()
            compose.runOnIdle { printer.value = printer.value.copy(id = "other") }
            compose.onNodeWithText("Printer history").assertDoesNotExist()
            compose.onNodeWithText("widget.gcode").assertDoesNotExist()
            assertEquals(3, server.requestCount)
        }
    }
}
