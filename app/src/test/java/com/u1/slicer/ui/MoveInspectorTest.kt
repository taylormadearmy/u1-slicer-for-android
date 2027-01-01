package com.u1.slicer.ui

import com.u1.slicer.gcode.GcodeMove
import com.u1.slicer.gcode.GcodeParser
import com.u1.slicer.gcode.MoveType
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class MoveInspectorTest {
    @Test fun preservesSourceLinesAndMultiDigitToolNumbersWithoutLabellingTravelAsExtrusion() {
        val file = File.createTempFile("inspection", ".gcode")
        try {
            file.writeText("T11\n;TYPE:Support interface\nG1 X10 Y20 E2\nG0 X25 Y30\n")
            val moves = GcodeParser.parse(file, 270f, 270f).layers.single().moves
            assertEquals("Line 3 · Support interface · Preview tool T11", moves[0].inspectionLabel())
            assertEquals("Line 4 · Travel · Preview tool T11", moves[1].inspectionLabel())
        } finally {
            file.delete()
        }
    }

    @Test fun unknownMetadataGetsNeutralFallbackAndVeryLongLabelsAreBounded() {
        val move = GcodeMove(MoveType.EXTRUDE, 1f, 2f, 3f, 4f)
        assertEquals("Extrusion · Preview tool T0", move.inspectionLabel())
        assertEquals("Extrusion · Preview tool T0", move.copy(featureLabel = "OTHER").inspectionLabel())
        assertEquals("a".repeat(80) + " · Preview tool T0",
            move.copy(featureLabel = "a".repeat(500)).inspectionLabel())
    }
}
