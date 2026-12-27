package com.u1.slicer.ui

import com.u1.slicer.data.OverrideMode
import com.u1.slicer.data.ExtruderPreset
import com.u1.slicer.data.OverrideValue
import com.u1.slicer.data.SliceConfig
import com.u1.slicer.data.SlicingOverrides
import org.junit.Assert.*
import org.junit.Test

class SupportPatternAdviceTest {
    private val source = mapOf("enable_support" to "1", "support_type" to "tree(auto)",
        "support_style" to "organic", "support_base_pattern" to "lightning")
    private fun advice(overrides: SlicingOverrides = SlicingOverrides(), values: Map<String, Any> = source) =
        lightningSupportAdvice(SliceConfig(), overrides, values)

    @Test fun organicAndNormalWarnButSupportedTreesDoNot() {
        assertTrue(advice()!!.contains("Organic"))
        for (style in listOf("tree_slim", "tree_hybrid", "tree_strong")) {
            val file = source + ("support_style" to style)
            assertNull(advice(values = file))
            assertTrue(advice(SlicingOverrides(supportType = OverrideValue(OverrideMode.OVERRIDE, "normal(auto)")),
                file)!!.contains("Normal"))
        }
    }

    @Test fun correctionOrDisabledSupportClearsAdviceWithoutChangingFile() {
        assertNull(advice(SlicingOverrides(supportPattern = OverrideValue(OverrideMode.OVERRIDE, "default"))))
        assertNull(advice(SlicingOverrides(supportPattern = OverrideValue(OverrideMode.ORCA_DEFAULT))))
        assertNull(advice(SlicingOverrides(supports = OverrideValue(OverrideMode.OVERRIDE, false))))
        assertNull(advice(values = source + ("enable_support" to "0")))
        assertNotNull(advice())
    }

    @Test fun lightningInfillAloneIsUnrelated() {
        assertNull(advice(values = source - "support_base_pattern" + ("sparse_infill_pattern" to "lightning")))
    }

    @Test fun mappedMaterialAdviceUsesFileIdsAndLeavesIntentionalPairsAlone() {
        val presets = listOf(ExtruderPreset(0), ExtruderPreset(2, materialType = "PETG"))
        val file = source + mapOf("support_filament" to "1", "support_interface_filament" to "2")
        fun pair(ov: SlicingOverrides = SlicingOverrides(), mapping: List<Int> = listOf(2, 0)) =
            mixedSupport(SliceConfig(), ov, file, presets, mapping, 2)
        assertEquals(MixedSupport(presets[1], presets[0], 1), pair())
        assertNull(pair(mapping = listOf(0, 0)))
        assertNull(pair(mapping = listOf(0, 1)))
        assertNull(pair(SlicingOverrides(supports = OverrideValue(OverrideMode.OVERRIDE, false))))
        for (id in listOf(0, 1)) {
            assertNull(pair(SlicingOverrides(supportInterfaceFilament = OverrideValue(OverrideMode.OVERRIDE, id))))
        }
    }

    @Test fun syntheticSupportSlotResolvesButUnknownMaterialDoesNot() {
        val file = source + mapOf("support_filament" to "1", "support_interface_filament" to "4")
        fun find(material: String) = mixedSupport(SliceConfig(), SlicingOverrides(), file,
            listOf(ExtruderPreset(0), ExtruderPreset(2, materialType = material)), listOf(0, 0), 2)
        assertEquals(2, find("PETG")?.contact?.index)
        assertNull(find("pla"))
        assertNull(find(""))
    }
}
