package com.u1.slicer.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LayerPlaybackTest {
    @Test fun restartsAdvancesAndAlwaysReachesFinalLayer() {
        assertEquals(0, nextPlaybackLayer(0, 1))
        assertEquals(0, nextPlaybackLayer(9, 10))
        assertEquals(8, nextPlaybackLayer(7, 10))
        assertEquals(2, nextPlaybackLayer(0, 601))
        assertEquals(2999, nextPlaybackLayer(2997, 3000))
    }
}
