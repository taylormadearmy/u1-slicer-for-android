package com.u1.slicer.gcode

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LivePrintPreviewTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun countsUtf8BytesAndCrLfAndFollowsReportedPosition() = runBlocking {
        val start = "; café 🛠\r\nM83\r\nT0\r\nG1 Z0.2\r\n"
        val first = "G1 X1 E1\r\n;LAYER_CHANGE\r\nG1 Z0.4\r\nT2\r\n"
        val file = temp.newFile().apply { writeText(start + first + "G1 X2 E1") }
        val preview = parseLivePrint(file, 270f, 270f)
        val a = start.toByteArray().size.toLong()
        val b = a + first.toByteArray().size
        assertNull(preview.layerAt(a - 1))
        assertEquals(0, preview.layerAt(a))
        assertEquals(0, preview.layerAt(b - 1))
        assertEquals(1, preview.layerAt(b))
        assertEquals(2, preview.nextChange(a)?.to)
        assertNull(preview.nextChange(file.length()))
    }

    @Test fun liveSamplingKeepsFirstExtrusionOfEachLayerWithinBudget() {
        val file = temp.newFile().apply {
            writeText("M83\n" + ("G1 X1 E1\nG1 X0\n".repeat(20) + ";LAYER_CHANGE\n").repeat(3))
        }
        val sampled = GcodeParser.parse(file, 270f, 270f, maxMoves = 5, maxLayers = 3, liveExtrusionsOnly = true)
        assertEquals(listOf(2, 43, 84), sampled.layers.map { it.moves.first().lineNumber })
        assertTrue(sampled.layers.sumOf { it.moves.size } <= 5)
        assertTrue(sampled.layers.all { layer -> layer.moves.all { it.type == MoveType.EXTRUDE } })
    }

    @Test fun refusesBinaryEmptyAndExcessivelyLongLines() {
        listOf("", "G1 X1", "G1 X1 E1\u0000", ";" + "x".repeat(65536) + "\nG1 X2 E1").forEach { body ->
            val file = temp.newFile().apply { writeText(body) }
            assertThrows(IllegalArgumentException::class.java) { runBlocking { parseLivePrint(file, 1f, 1f) } }
        }
    }

    @Test fun nextToolUsesMonotoneSlicerEstimatesOnly() = runBlocking {
        val first = "M73 P0 R50\nG1 X1 E1\n"
        val position = first.length.toLong()
        suspend fun preview(marks: String) = parseLivePrint(temp.newFile().apply {
            writeText(first + "; comment\n" + marks + "\nT1\nG1 X2 E2")
        }, 270f, 270f)
        val valid = preview("M73 P10 R45 ; R35\nM73 Q20 S12")
        assertEquals(5, valid.minutesUntilChange(position))
        assertNull(valid.minutesUntilChange(1000))
        assertNull(preview("M73 P10 R51\nM73 P20 R40").minutesUntilChange(position))
        assertNull(preview("M73 P10 ; R35").minutesUntilChange(position))
    }

    @Test fun trailingCommentsDoNotCountAsExtraLayers() {
        val file = temp.newFile().apply { writeText("G1 X1 E1\n;LAYER_CHANGE\n; footer") }
        assertEquals(1, GcodeParser.parse(file, 270f, 270f, maxLayers = 1).layers.size)
    }

    @Test fun guardsAgainstUnboundedLayers() {
        val file = temp.newFile().apply { writeText("G1 X1 E1\n;LAYER_CHANGE\nG1 X2 E2") }
        assertThrows(IllegalArgumentException::class.java) {
            GcodeParser.parse(file, 270f, 270f, maxLayers = 1)
        }
    }
}
