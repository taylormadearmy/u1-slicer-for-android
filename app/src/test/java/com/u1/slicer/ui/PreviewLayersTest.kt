package com.u1.slicer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreviewLayersTest {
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
