package com.u1.slicer.ui.printer

import com.u1.slicer.network.TimelapseClip
import org.junit.Assert.*
import org.junit.Test

class TimelapseLibraryTest {
    private val clips = listOf(
        TimelapseClip("camera", "New/bolt.mp4", 12, 30),
        TimelapseClip("camera", "old/Bolt.mp4", 24, 10),
        TimelapseClip("camera", "old/Anchor.mkv", 36, 10),
        TimelapseClip("camera", "alpha.webm", null, 0),
    )

    @Test fun filtersPathAndTotalsOnlyMatchingRecordings() {
        val folder = timelapseLibrary(clips, "  OLD/ ", TimelapseSort.NAME)
        assertEquals(listOf(clips[2], clips[1]), folder.clips)
        assertEquals(60L, folder.knownBytes)
        assertFalse(folder.hasUnknownSizes)
        assertEquals(36L, timelapseLibrary(clips, "BOLT", TimelapseSort.NAME).knownBytes)
        assertTrue(timelapseLibrary(clips, "missing", TimelapseSort.NAME).clips.isEmpty())
    }

    @Test fun ordersUnknownValuesLastAndBreaksTiesByFilenameThenPath() {
        fun order(sort: TimelapseSort) = timelapseLibrary(clips, "", sort).clips.map { clips.indexOf(it) }
        assertEquals(listOf(0, 2, 1, 3), order(TimelapseSort.NEWEST))
        assertEquals(listOf(2, 1, 0, 3), order(TimelapseSort.OLDEST))
        assertEquals(listOf(2, 1, 0, 3), order(TimelapseSort.LARGEST))
        assertEquals(listOf(3, 2, 0, 1), order(TimelapseSort.NAME))
    }

    @Test fun totalIsALowerBoundWhenMetadataIsMissingOrWouldOverflow() {
        val total = timelapseLibrary(clips, "", TimelapseSort.NEWEST)
        assertTrue(total.hasUnknownSizes)
        assertEquals(72L, total.knownBytes)
        val overflow = timelapseLibrary(
            listOf(clips.first().copy(bytes = Long.MAX_VALUE), clips[1]), "", TimelapseSort.LARGEST,
        )
        assertTrue(overflow.hasUnknownSizes)
        assertEquals(Long.MAX_VALUE, overflow.knownBytes)
    }
}
