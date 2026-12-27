package com.u1.slicer.ui

import com.u1.slicer.data.MixedFilamentRow
import com.u1.slicer.data.defaultExtruderPresets
import org.junit.Assert.assertEquals
import org.junit.Test

class MixSuggestionsTest {
    private val slots = defaultExtruderPresets()

    @Test fun uniquePairsUsePhysicalSlotOrder() {
        assertEquals(
            listOf(listOf(1, 2), listOf(1, 3), listOf(1, 4), listOf(2, 3), listOf(2, 4), listOf(3, 4)),
            suggestedMixPairs(slots.reversed() + slots, emptyList())
        )
    }

    @Test fun excludesEmptyDuplicateColourAndDifferentMaterial() {
        val presets = listOf(slots[0], slots[1].copy(materialType = "empty"),
            slots[2].copy(color = slots[0].color.lowercase()), slots[3].copy(materialType = "PETG"))
        assertEquals(emptyList<List<Int>>(), suggestedMixPairs(presets, emptyList()))
    }

    @Test fun reversedSavedPairIsSkippedButUnequalBlendRemainsEligible() {
        val row = MixedFilamentRow(1, listOf(4, 2), listOf(50, 50),
            MixedFilamentRow.MixDistributionMode.LAYER_CYCLE, "Saved", true)
        val available = listOf(slots[1], slots[3])
        assertEquals(emptyList<List<Int>>(), suggestedMixPairs(available, listOf(row)))
        assertEquals(listOf(listOf(2, 4)), suggestedMixPairs(available, listOf(row.copy(weights = listOf(20, 80)))))
    }
}
