package com.u1.slicer.ui.printer

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.u1.slicer.data.Printer
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimelapseLibraryDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun largeTextCanScrollPastSearchAndBackFromTheLastRecording() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":[{"name":"timelapse"}]}"""))
            val jobs = (1..12).joinToString { """{"path":"recording-$it.mp4","modified":$it,"size":800}""" }
            server.enqueue(MockResponse().setBody("""{"result":[$jobs]}"""))
            val printer = Printer("id", "Studio", moonrakerUrl = server.url("/").toString())
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                    MaterialTheme { TimelapseButton(printer, Modifier) }
                }
            }
            compose.onNodeWithText("Timelapses").performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithContentDescription("Sort recordings").fetchSemanticsNodes().isNotEmpty()
            }
            val list = compose.onNode(hasScrollToIndexAction())
            list.performScrollToNode(hasContentDescription("Save recording-1.mp4"))
            compose.onNodeWithContentDescription("Save recording-1.mp4").performScrollTo().assertIsDisplayed()
            list.performScrollToIndex(0)
            compose.onNodeWithText("Search recordings").assertIsDisplayed()
            compose.onNodeWithText("Close").performClick()
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun searchSortAndClearWorkWithoutAnotherPrinterRequest() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":[{"name":"timelapse"}]}"""))
            server.enqueue(MockResponse().setBody("""{"result":[
                {"path":"tray.mp4","modified":200,"size":123},
                {"path":"bin.mkv","modified":100,"size":456}
            ]}"""))
            val printer = Printer("id", "Studio", moonrakerUrl = server.url("/").toString())
            compose.setContent { MaterialTheme { TimelapseButton(printer, Modifier) } }
            compose.onNodeWithText("Timelapses").performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithText("tray.mp4").fetchSemanticsNodes().isNotEmpty()
            }
            fun top(path: String) = compose.onNodeWithText(path).fetchSemanticsNode().boundsInRoot.top
            assertTrue(top("tray.mp4") < top("bin.mkv"))
            compose.onNodeWithText("2 of 2", substring = true).assertIsDisplayed()
            compose.onNodeWithContentDescription("Sort recordings").performClick()
            compose.onNodeWithText("Largest first").performClick()
            assertTrue(top("bin.mkv") < top("tray.mp4"))
            compose.onNodeWithText("Search recordings").performTextInput("TRAY")
            compose.onNodeWithText("bin.mkv").assertDoesNotExist()
            compose.onNodeWithText("1 of 2", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Search recordings").performTextReplacement("missing")
            compose.onNodeWithText("No matching recordings.").assertIsDisplayed()
            compose.onNodeWithContentDescription("Clear search").performClick()
            compose.onNodeWithContentDescription("Save bin.mkv").assertExists()
            compose.onNodeWithText("Largest first", substring = true).assertIsDisplayed()
            assertEquals(2, server.requestCount)
        }
    }
}
