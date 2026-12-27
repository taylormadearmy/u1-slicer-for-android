package com.u1.slicer.ui

import com.u1.slicer.data.OverrideMode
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
}
