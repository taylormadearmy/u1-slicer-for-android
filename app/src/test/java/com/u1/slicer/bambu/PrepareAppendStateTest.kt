package com.u1.slicer.bambu

import com.u1.slicer.computePlateFileIndices
import com.u1.slicer.data.CanonicalFilamentList
import com.u1.slicer.data.FilamentEntry
import com.u1.slicer.data.FilamentSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrepareAppendStateTest {
    // Grinch2.3mf declares five filaments, but orange (4) is unused.
    // Plate 1 uses red/black/white (1,3,5), plate 2 green/black (2,3).
    private val colors = listOf("#D02727", "#00AE42", "#000000", "#F99963", "#FFFFFF")
    private val canonical = CanonicalFilamentList(colors.mapIndexed { index, color ->
        FilamentEntry(index, color, "PLA", FilamentSource.FILE_COLOUR)
    })

    private fun info(used: Set<Int>, plateId: Int) = ThreeMfInfo(
        objects = emptyList(),
        plates = listOf(ThreeMfPlate(plateId, "Plate $plateId", emptyList(), filamentIndices = used)),
        isBambu = true,
        isMultiPlate = true,
        detectedColors = used.sorted().map { colors[it - 1] },
        detectedExtruderCount = 5,
        usedExtruderIndices = used,
    )

    private fun bed(vararg extruders: Int) = NativePlateState(
        usedExtruders = extruders.toSet(),
        hasPaintData = false,
        objects = extruders.mapIndexed { index, extruder ->
            NativePlateState.ObjectEntry(index, extruder, listOf(
                NativePlateState.VolumeEntry(0, 0, false, false),
            ))
        },
    )

    @Test fun `Grinch plate one then plate two exposes green before slicing`() {
        val result = prepareInfoAfterAppend(info(setOf(1, 3, 5), 1), bed(1, 3, 5, 3, 2), canonical)
        assertEquals(listOf(colors[0], colors[1], colors[2], colors[4]), result.detectedColors)
        assertEquals(setOf(1, 2, 3, 5), result.usedExtruderIndices)
        assertEquals(setOf(1, 2, 3, 5), result.volumeExtruders)
        assertEquals(5, result.detectedExtruderCount)
        assertFalse(result.detectedColors.contains(colors[3]))
        assertEquals(listOf(0, 1, 2, 4), computePlateFileIndices(result, 1, canonical.size))
    }

    @Test fun `Grinch plate two then plate one gives the same palette`() {
        val result = prepareInfoAfterAppend(info(setOf(2, 3), 2), bed(3, 2, 1, 3, 5), canonical)
        assertEquals(listOf(colors[0], colors[1], colors[2], colors[4]), result.detectedColors)
        assertEquals(listOf(0, 1, 2, 4), computePlateFileIndices(result, 2, canonical.size))
        assertTrue(result.plates.isEmpty())
    }

    @Test fun `paint states and inherited object extruders remain visible`() {
        val nativeState = bed(2, 3).copy(usedExtruders = setOf(1, 2, 3, 5), hasPaintData = true)
        val result = prepareInfoAfterAppend(info(setOf(2, 3), 2), nativeState, canonical)
        assertTrue(result.hasPaintData)
        assertEquals(listOf(colors[0], colors[1], colors[2], colors[4]), result.detectedColors)
        assertEquals(setOf(2, 3), result.volumeExtruders)
        assertEquals(mapOf("0" to 2, "1" to 3), result.objectExtruderMap)
    }

    @Test fun `layer tool colors survive a geometry only append`() {
        val previous = info(setOf(2, 5), 1).copy(hasLayerToolChanges = true)
        val result = prepareInfoAfterAppend(previous, bed(1, 2), canonical)
        assertEquals(setOf(1, 2, 5), result.usedExtruderIndices)
        assertEquals(listOf(colors[0], colors[1], colors[4]), result.detectedColors)
        assertTrue(result.hasLayerToolChanges)
    }

    @Test fun `adding green preserves red black and white slot assignments`() {
        val previous = info(setOf(1, 3, 5), 1)
        val current = prepareInfoAfterAppend(previous, bed(1, 2, 3, 5), canonical)
        assertEquals(listOf(2, 1, 0, 0, 3), colorMappingAfterAppend(
            previous, current, listOf(2, 0, 3), canonical.size, 4,
        ))
    }

    @Test fun `reverse append preserves green and black assignments`() {
        val previous = info(setOf(2, 3), 2)
        val current = prepareInfoAfterAppend(previous, bed(1, 2, 3, 5), canonical)
        assertEquals(listOf(0, 2, 1, 0, 3), colorMappingAfterAppend(
            previous, current, listOf(2, 1), canonical.size, 4,
        ))
        val full = listOf(3, 2, 1, 0, 0)
        assertEquals(full, colorMappingAfterAppend(previous, current, full, canonical.size, 4))
    }
}
