package com.u1.slicer.ui.printer

import org.junit.Assert.assertEquals
import org.junit.Test

class NozzleSummaryTest {
    @Test fun matchingNozzlesShareOneDiameter() {
        assertEquals("All nozzles · 0.4 mm", nozzleSummary(List(4) { 0.4f }))
        assertEquals("Nozzles", nozzleSummary(emptyList()))
    }

    @Test fun mixedNozzlesKeepEachLabelAndUnitTogether() {
        assertEquals(
            "E1 0.4 mm  E2 0.2 mm  E3 0.6 mm  E4 0.4 mm",
            nozzleSummary(listOf(0.4f, 0.2f, 0.6f, 0.4f))
        )
    }
}
