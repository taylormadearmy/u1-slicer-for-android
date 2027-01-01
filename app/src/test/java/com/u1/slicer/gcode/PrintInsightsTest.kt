package com.u1.slicer.gcode

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrintInsightsTest {
    @get:Rule val temp = TemporaryFolder()

    private fun parse(lines: String, cap: Int = 100, pauses: Boolean = false) =
        GcodeParser.parse(temp.newFile().apply { writeText(lines.trimIndent()) }, 270f, 270f, pauses, cap).insights!!

    @Test fun inheritsModalFeedAndIgnoresStartupTravelRetractsAndSubsequentLayers() {
        val result = parse("""
            ;TYPE:Outer wall
            G1 X1 E1 F9000
            ;LAYER_CHANGE
            G1 F3000
            G1 X2 E2
            G1 Z0.5
            G1 Z0.2
            ;TYPE:Bottom surface
            G1 X3 E3 F6300
            G1 X4 F18000
            G1 E2 F12000
            G1 X5 E1 F12000
            ;LAYER_CHANGE
            G1 X6 E4 F12000
            ;TYPE:Inner wall
            G1 X7 E5
        """, cap = 1)
        assertEquals(50f, result.wallPeak)
        assertEquals(105f, result.infillPeak)
        assertEquals(0, result.transitionCount)
    }

    @Test fun firstLayerShortcutSkipsPurgeAndIncludesExtrusionAfterTravelHop() {
        val code = """
            G1 X1 E1
            ; CHANGE_LAYER
            G1 X2 E2
            G1 Z1
            G0 X3
            G1 Z0.2
            G1 X4 E3
            ; CHANGE_LAYER
            G1 X5 E4
        """
        assertEquals(1..3, parse(code).firstLayerRange)
        assertNull(parse("G1 X1 E1").firstLayerRange)
        assertNull(parse(";LAYER_CHANGE\nG0 X1\n;LAYER_CHANGE\nG1 X2 E1").firstLayerRange)
        assertNull(parse(code, cap = 1).firstLayerRange)
    }

    @Test fun recordsOnlyRealExtrusionTransitionsDespitePreviewSampling() {
        val result = parse("""
            M83
            T2
            G1 X1 E1
            T3
            G1 X2
            T2
            G1 X3 E1
            ; layer_change
            T11
            G1 X4 E1
            T0
            G1 X5 E1
        """, cap = 1)
        assertEquals(listOf(ToolTransition(1, 10, 2, 11), ToolTransition(1, 12, 11, 0)), result.transitions)
        assertNull(result.infillPeak)
        assertNull(result.wallPeak)
    }

    @Test fun pausesAreNotToolChangesAndUnmarkedLayersDoNotInventPeaks() {
        val result = parse("""
            ;TYPE:Outer wall
            G1 X1 E1 F1200
            ; PAUSE_PRINT
            G1 X2 E2
        """, pauses = true)
        assertNull(result.wallPeak)
        assertEquals(0, result.transitionCount)
    }

    @Test fun orcaFeatureAndChangeLayerTagsMeasureOnlyFirstLayer() {
        val result = parse("""
            ; CHANGE_LAYER
            ; FEATURE: Outer wall
            G1 X1 E1 F3000
            ; CHANGE_LAYER
            G1 X2 E2 F6000
        """)
        assertEquals(50f, result.wallPeak)
    }

    @Test fun historyBoundDoesNotLimitTotal() {
        val builder = PrintInsightsBuilder()
        repeat(3000) { builder.extrusion(0, it + 1, it % 2, FeatureType.OTHER) }
        val result = builder.build()
        assertEquals(2999, result.transitionCount)
        assertEquals(2048, result.transitions.size)
    }
}
