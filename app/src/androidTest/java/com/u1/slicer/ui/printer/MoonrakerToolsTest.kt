package com.u1.slicer.ui.printer

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.u1.slicer.data.Printer
import com.u1.slicer.data.HostType
import com.u1.slicer.data.MachineKind
import kotlinx.coroutines.CompletableDeferred
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MoonrakerToolsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun editingKeyDuringConnectionTestDiscardsLateSuccess() {
        val printer = Printer("u1", "Studio", moonrakerUrl = "http://192.0.2.1:7125", apiKey = "old")
        val first = CompletableDeferred<String?>()
        val tested = mutableListOf<String?>()
        compose.setContent {
            MaterialTheme {
                PrinterEditDialog(printer, onSave = {}, onDismiss = {}, onTest = {
                    tested.add(it.apiKey)
                    if (tested.size == 1) first.await() else "New key rejected"
                })
            }
        }
        compose.onNodeWithText("Test connection").performScrollTo().performClick()
        compose.onNodeWithText("Testing...").assertExists()
        compose.onNodeWithText("API key (optional)").performScrollTo().performTextReplacement("new")
        first.complete(null)
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Test connection").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("OK").assertDoesNotExist()
        compose.onNodeWithText("Test connection").performScrollTo().performClick()
        compose.onNodeWithText("New key rejected").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf("old", "new"), tested) }
    }

    @Test fun switchingToU1TestsAndSavesMoonrakerWithoutGenericHostCredentials() {
        val printer = Printer(
            "generic", "Studio", hostType = HostType.PRUSALINK, machine = MachineKind.GENERIC_KLIPPER,
            moonrakerUrl = "192.0.2.1", apiKey = "old-key", username = "old", password = "old-password",
        )
        var tested: Printer? = null
        var saved: Printer? = null
        compose.setContent {
            MaterialTheme {
                PrinterEditDialog(printer, onSave = { saved = it }, onTest = { tested = it; null }, onDismiss = {})
            }
        }
        compose.onNodeWithText("Generic Klipper").performScrollTo().performClick()
        compose.onNode(hasText("Snapmaker U1") and hasAnyAncestor(isPopup())).performClick()
        compose.onNodeWithText("Host type").assertDoesNotExist()
        compose.onNodeWithText("Test connection").performScrollTo().performClick()
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle {
            val draft = requireNotNull(tested)
            assertEquals(HostType.MOONRAKER, draft.hostType)
            assertEquals("http://192.0.2.1:7125", draft.moonrakerUrl)
            assertNull(draft.apiKey)
            assertNull(draft.username)
            assertNull(draft.password)
            assertEquals(draft, saved)
        }
    }

    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    @Test fun playPauseAndSeekOnLocalRecordingThenReturnToDownloads() {
        // Generated silent 20-second baseline AVC test pattern, no external media or printer.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bytes = instrumentation.context.assets.open("timelapse-test.mp4").use { it.readBytes() }
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":[{"name":"timelapse"}]}"""))
            server.enqueue(MockResponse().setBody("""{"result":[{"path":"part.mp4","size":${bytes.size}}]}"""))
            // ExoPlayer can reopen the stream after seeking. A server without
            // Range support responds with the full body on each request.
            repeat(4) {
                server.enqueue(MockResponse().setHeader("Content-Type", "video/mp4").setBody(okio.Buffer().write(bytes)))
            }
            val printer = Printer("u1", "Studio", moonrakerUrl = server.url("/").toString(), apiKey = "test")
            compose.setContent { MaterialTheme { TimelapseButton(printer, Modifier) } }
            compose.onNodeWithText("Timelapses").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("part.mp4").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("part.mp4").performClick()
            compose.onNodeWithText("Back to recordings").assertIsDisplayed()
            lateinit var view: PlayerView
            onView(isAssignableFrom(PlayerView::class.java)).check { node, error ->
                if (error != null) throw error
                view = node as PlayerView
            }
            fun awaitPlayer(predicate: (Player) -> Boolean) = compose.waitUntil(10000) {
                var ready = false
                instrumentation.runOnMainSync { ready = view.player?.let(predicate) == true }
                ready
            }
            awaitPlayer { it.isPlaying && it.isCurrentMediaItemSeekable }
            instrumentation.runOnMainSync {
                assertEquals("timelapse", view.player?.currentMediaItem?.localConfiguration?.uri?.scheme)
                // Keep the controls visible throughout Espresso's pause, seek and resume actions.
                view.controllerShowTimeoutMs = 0
                view.setControllerAnimationEnabled(false)
                view.showController()
            }
            awaitPlayer { view.isControllerFullyVisible }
            val control = onView(withId(androidx.media3.ui.R.id.exo_play_pause))
            control.perform(click())
            awaitPlayer { !it.playWhenReady }
            onView(withId(androidx.media3.ui.R.id.exo_progress)).perform(click())
            awaitPlayer { !it.playWhenReady && it.currentPosition in 8000L..12000L }
            control.perform(click())
            awaitPlayer { it.isPlaying }
            compose.onNodeWithText("Back to recordings").performClick()
            compose.onNodeWithContentDescription("Save part.mp4").assertIsDisplayed()
            compose.runOnIdle { assertNull(view.player) }
            assertTrue(server.requestCount >= 3)
            repeat(2) { server.takeRequest() }
            repeat(server.requestCount - 2) {
                val request = server.takeRequest()
                assertEquals("/server/files/timelapse/part.mp4", request.path)
                assertEquals("test", request.getHeader("X-Api-Key"))
            }
        }
    }

    @Test fun changedAddressClearsPreviousKeyAndNewKeyReachesTestAndSave() {
        val printer = Printer("u1", "Studio", moonrakerUrl = "http://192.0.2.1:7125", apiKey = "old")
        val tested = mutableListOf<Printer>()
        var saved: Printer? = null
        compose.setContent {
            MaterialTheme {
                PrinterEditDialog(printer, onSave = { saved = it }, onTest = { tested.add(it); null }, onDismiss = {})
            }
        }
        compose.onNodeWithText("Printer URL").performScrollTo().performTextReplacement("192.0.2.2")
        compose.onNodeWithText("Test connection").performScrollTo().performClick()
        compose.runOnIdle { assertNull(tested.single().apiKey) }
        compose.onNodeWithText("API key (optional)").performScrollTo().performTextInput("replacement")
        compose.onNodeWithText("Test connection").performScrollTo().performClick()
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle {
            assertEquals("replacement", tested.last().apiKey)
            assertEquals("http://192.0.2.2:7125", saved?.moonrakerUrl)
            assertEquals(tested.last(), saved)
        }
    }

    @Test fun recordingsLoadOnDemandAndRefreshAfterAuthenticationError() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(MockResponse().setBody("""{"result":[{"name":"camera"}]}"""))
            server.enqueue(MockResponse().setBody("""{"result":[{"path":"part.mp4","size":42}]}"""))
            val printer = Printer("u1", "Studio", moonrakerUrl = server.url("/").toString(), apiKey = "test")
            compose.setContent { MaterialTheme { TimelapseButton(printer, Modifier) } }
            compose.waitForIdle()
            assertEquals(0, server.requestCount)
            compose.onNodeWithText("Timelapses").performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithText("API key", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Refresh").performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithText("part.mp4").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("part.mp4").assertIsDisplayed().assertHasClickAction()
            compose.onNodeWithText("Close").performClick()
            compose.onNodeWithText("part.mp4").assertDoesNotExist()
            assertEquals(3, server.requestCount)
            repeat(3) { assertEquals("test", server.takeRequest().getHeader("X-Api-Key")) }
        }
    }
}
