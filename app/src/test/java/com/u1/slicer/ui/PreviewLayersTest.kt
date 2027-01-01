package com.u1.slicer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreviewLayersTest {
    @Test fun repeatedDisplayLabelsIncludeEveryMatchingPreviewLayer() {
        assertEquals(0 to 2, layerWindow("1", "1", 3, 6))
        assertEquals(3 to 4, layerWindow("2", "2", 3, 6))
        assertEquals(3 to 5, layerWindow("2", "3", 3, 6))
        for (total in 1..12) for (parsed in total..24) {
            for (label in 1..total) {
                val indices = (0 until parsed).filter { computeDisplayLayer(it, total, parsed) == label }
                assertEquals(indices.first() to indices.last(), layerWindow(label.toString(), label.toString(), total, parsed))
            }
        }
    }

    @Test fun oneBasedInclusiveRangeAndEndpoints() {
        assertEquals(39 to 44, layerWindow("40", "45", 100, 100))
        assertEquals(0 to 0, layerWindow("1", "1", 1, 1))
        assertEquals(0 to 120, layerWindow("1", "122", 122, 121))
        assertEquals(0 to 124, layerWindow("1", "122", 122, 125))
        assertEquals(1 to 1, layerWindow("5", "5", 10, 4))
    }

    @Test fun invalidRangeIsNeverApplied() {
        for ((lo, hi) in listOf("0" to "2", "45" to "40", "" to "2", "1" to "101")) {
            assertNull(layerWindow(lo, hi, 100, 100))
        }
        assertNull(layerWindow("1", "1", 1, 0))
    }
}
