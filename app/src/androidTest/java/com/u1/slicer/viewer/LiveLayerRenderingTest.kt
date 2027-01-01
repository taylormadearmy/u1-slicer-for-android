package com.u1.slicer.viewer

import android.opengl.GLES30
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.u1.slicer.gcode.GcodeLayer
import com.u1.slicer.gcode.GcodeMove
import com.u1.slicer.gcode.MoveType
import com.u1.slicer.gcode.ParsedGcode
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LiveLayerRenderingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun upcomingLayersUseDottedBlueAndFullViewRestoresNormalColours() {
        lateinit var view: GcodeViewerView
        val ready = CountDownLatch(1)
        val gcode = ParsedGcode(List(2) { layer ->
            GcodeLayer(layer, 1f + layer, List(25) { line ->
                val y = 100f + layer * 40f + line
                GcodeMove(MoveType.EXTRUDE, 100f, y, 160f, y)
            })
        }, 270f, 270f)
        compose.setContent {
            AndroidView(modifier = Modifier.size(240.dp), factory = { context ->
                GcodeViewerView(context).also {
                    view = it
                    it.setOnContentReady { ready.countDown() }
                    it.setExtruderColors(listOf("#FF0000"))
                    it.setGcode(gcode)
                }
            })
        }
        assertTrue("No GL upload", ready.await(15, TimeUnit.SECONDS))
        val task = FutureTask {
            val pixels = ByteBuffer.allocateDirect(view.width * view.height * 4)
            fun blueCount(layer: Int?): Int {
                view.renderer.liveThroughLayer = layer
                view.renderer.onDrawFrame(null)
                pixels.clear()
                GLES30.glReadPixels(0, 0, view.width, view.height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
                assertEquals(GLES30.GL_NO_ERROR, GLES30.glGetError())
                var blue = 0
                while (pixels.hasRemaining()) {
                    val r = pixels.get().toInt() and 255
                    val g = pixels.get().toInt() and 255
                    val b = pixels.get().toInt() and 255
                    pixels.get()
                    if (r in 94..100 && g in 180..187 && b in 231..238) blue++
                }
                return blue
            }
            listOf(blueCount(null), blueCount(-1), blueCount(0), blueCount(1), blueCount(null))
        }
        view.queueEvent(task)
        val counts = task.get(15, TimeUnit.SECONDS)
        assertTrue("Expected both layers then one layer in blue: $counts", counts[1] > counts[2] && counts[2] > counts[0])
        assertEquals(counts[0], counts[3])
        assertEquals(counts[0], counts[4])
    }
}
