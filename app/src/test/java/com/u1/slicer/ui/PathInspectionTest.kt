package com.u1.slicer.ui

import com.u1.slicer.gcode.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PathInspectionTest {
    @get:Rule val temp = TemporaryFolder()

    private fun parse(text: String, limit: Int = 500) = GcodeParser.parse(
        temp.newFile().apply { writeText(text) }, 270f, 270f, maxMoves = limit)

    @Test fun tabsPlusSignsAndModalFeedAreRetained() {
        val layer = parse("\tG1\tF+1200\nG0\tX+3\tY4\nG1 X6 Y+8 E1\nG1 X9 Y12 E2 F600").layers.single()
        assertEquals(listOf(20f, 20f, 10f), layer.moves.map { it.requestedMmPerSecond })
        assertEquals(PathTotals(10.0, 5.0), layer.pathTotals())
    }

    @Test fun relativeExtrusionsUpdateAbsolutePositionUntilReset() {
        val layer = parse("G92\tE10\nM83\nG1 X1 E1\nM82\nG1 X2 E10\nG92 E0\nG1 X3 E1").layers.single()
        assertEquals(listOf(MoveType.EXTRUDE, MoveType.TRAVEL, MoveType.EXTRUDE), layer.moves.map { it.type })
    }

    @Test fun sourceLookupRejectsMissingMovesAndHandlesEmptyLayers() {
        val parsed = parse("G1 X1\n; comment\nG1 X2\nG1 Z1\nG1 X3")
        val layers = listOf(GcodeLayer(0, 0f, emptyList())) + parsed.layers
        assertEquals(1, layerForLine(layers, " 3 "))
        assertEquals(2, layerForLine(layers, "5"))
        for (s in listOf("0", "2", "4", "6", "x", "")) assertNull(layerForLine(layers, s))
        assertTrue(parse("G1 X1\nG1 X2", 1).isPreviewSimplified)
    }
}
