package com.u1.slicer.ui.printer

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.u1.slicer.data.Printer
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class BedMeshWorkflowTest {
    @get:Rule val compose = createComposeRule()

    private fun grid(name: String, high: Double) = MockResponse().setBody("""
        {"result":{"status":{"bed_mesh":{
          "profile_name":"$name","mesh_min":[10,10],"mesh_max":[240,240],
          "probed_matrix":[[0.1,0.2],[0.3,$high]]
        }}}}
    """.trimIndent())

    private fun awaitReading(text: String) {
        compose.waitUntil(5000) {
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun recoverFromMissingGridCompareReadingsAndForgetReferenceOnClose() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(grid("before", 0.4))
            server.enqueue(grid("after", 0.6))
            server.enqueue(grid("reopened", 0.6))
            val printer = Printer("id", "Studio", moonrakerUrl = server.url("/").toString(), apiKey = "fixture")
            compose.setContent { MaterialTheme { BedMeshButton(printer) } }
            compose.onNodeWithText("Bed mesh").assertIsDisplayed()
            assertEquals(0, server.requestCount)
            compose.onNodeWithText("Bed mesh").performClick()
            awaitReading("No active bed mesh")
            compose.onNodeWithText("Refresh").performClick()
            awaitReading("before ·")
            compose.onNodeWithText("Compare, analyse or copy").performScrollTo().performClick()
            compose.onNodeWithText("Keep original as reference").performScrollTo().performClick()
            compose.onNodeWithText("Reference held", substring = true).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Refresh").performClick()
            awaitReading("after ·")
            compose.onNodeWithText("Compare with reference").assertIsDisplayed().performClick()
            compose.onNodeWithText("Height range %.3f mm".format(0.2f)).assertIsDisplayed()
            compose.onNodeWithText("High %.3f mm".format(0.2f)).performScrollTo().performClick()
            compose.onNodeWithText("X %.1f  Y %.1f".format(240f, 240f), substring = true)
                .performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Close").performClick()
            compose.onNodeWithText("Bed mesh").performClick()
            awaitReading("reopened ·")
            compose.onNodeWithText("Compare with reference").assertDoesNotExist()
            compose.onNodeWithText("Compare, analyse or copy").performScrollTo().performClick()
            compose.onNodeWithText("Keep original as reference").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Close").performClick()
            assertEquals(4, server.requestCount)
            repeat(4) {
                val request = server.takeRequest()
                assertEquals("GET", request.method)
                assertEquals("/printer/objects/query?bed_mesh", request.path)
                assertEquals("fixture", request.getHeader("X-Api-Key"))
            }
        }
    }
}
