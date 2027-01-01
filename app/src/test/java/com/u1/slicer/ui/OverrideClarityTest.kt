package com.u1.slicer.ui

import com.u1.slicer.data.OverrideMode
import com.u1.slicer.buildProfileOverridesImpl
import com.u1.slicer.data.OverrideValue
import com.u1.slicer.data.SliceConfig
import com.u1.slicer.data.SlicingOverrides
import com.u1.slicer.slice.SlicerTarget
import com.u1.slicer.util.toFloatLenient
import org.junit.Assert.*
import org.junit.Test

class OverrideClarityTest {
    @Test fun u1FirstLayerInfillTargetFollowsTheEditedSpeedOnlyForU1() {
        val u1 = SlicerTarget.SnapmakerU1
        assertEquals("105", u1FirstLayerInfillTarget(u1, SliceConfig().firstLayerSpeed))
        assertEquals("43.05", u1FirstLayerInfillTarget(u1, 20.5f))
        for (speed in listOf(null, 0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertNull(u1FirstLayerInfillTarget(u1, speed))
        }
        SlicerTarget.values().filter { it != u1 }.forEach { assertNull(u1FirstLayerInfillTarget(it, 50f)) }
    }

    @Test fun settingsKeepFractionalSpeedsAndRetractionWithoutRounding() {
        for (value in listOf(0f, 0.025f, 0.82f, 20.5f, 123.456f, 0.00001f)) {
            val text = settingsNumber(value)
            assertEquals(value, validDecimal(text, text.toFloatLenient(), 0f, Float.MAX_VALUE))
        }
        assertEquals("150", settingsNumber(150f))
        assertEquals("", settingsNumber(Float.NaN))
        assertEquals("", settingsNumber(Float.POSITIVE_INFINITY))
    }

    @Test fun useFileFollowsEmbeddedProfileEmissionAndPreservation() {
        val job = SliceConfig(supportEnabled = false, perimeters = 3)
        val overrides = SlicingOverrides()
        val profile = buildProfileOverridesImpl(job, overrides, 1, hasSourceConfig = true)
        assertEquals("on · File", overrideSummary(overrides.supports, false, job.supportEnabled,
            "1", "", null, profile, "enable_support"))
        assertEquals("3 · Job (file has 1)", overrideSummary(overrides.wallCount, 2, job.perimeters,
            "1", "", null, profile, "wall_loops"))
        assertEquals("arachne · Job profile", overrideSummary(overrides.wallGenerator, "arachne", null,
            null, "", null, profile, "wall_generator"))
        assertEquals("Auto · Orca", overrideSummary(OverrideValue<Int>(OverrideMode.ORCA_DEFAULT),
            0, null, null, "mm/s", null, profile, "support_speed"))
    }

    @Test fun layerSourcesFollowResolvedJob() {
        fun summary(setting: OverrideValue<Float>, file: Any?): String {
            val job = SlicingOverrides(layerHeight = setting).resolveInto(SliceConfig(layerHeight = 0.12f))
            return overrideSummary(setting, 0.2f, job.layerHeight, file, "mm", null)
        }
        assertEquals("0.12 mm · Job profile", summary(OverrideValue(), null))
        assertEquals("0.12 mm · File", summary(OverrideValue(), "0.12"))
        assertEquals("0.12 mm · Job (file has 0.3 mm)", summary(OverrideValue(), "0.3"))
        assertEquals("0.2 mm · Orca", summary(OverrideValue(OverrideMode.ORCA_DEFAULT, 0.3f), "0.12"))
        assertEquals("0.16 mm · Override", summary(OverrideValue(OverrideMode.OVERRIDE, 0.16f), null))
    }

    @Test fun showForcedTowerInsteadOfOrcaOff() {
        val overrides = SlicingOverrides(primeTower = OverrideValue(OverrideMode.ORCA_DEFAULT))
        val job = overrides.resolveInto(SliceConfig(extruderCount = 2))
        assertEquals("on · Job (Orca requested off)",
            overrideSummary(overrides.primeTower, false, job.wipeTowerEnabled, null, "", null))
    }

    @Test fun noInventedDefaultForMissingKeyOrFailedJob() {
        val setting = OverrideValue<Int>()
        assertTrue(overrideSummary(setting, 2, null, null, "", null).startsWith("Unavailable"))
        assertEquals("Unavailable · No nozzle", overrideSummary(setting, 2, null, "3", "", "No nozzle"))
        assertEquals("1 · File", overrideSummary(setting, 2, null, listOf("1"), "", null))
        assertEquals("15% · File", overrideSummary(OverrideValue<Float>(), 0.15f, 0.15f, "15%", "%", null))
    }

    @Test fun searchIncludesNestedSettingsAndRespectsOverrideCountContract() {
        fun row(mode: OverrideMode) = SettingRow("Branch Angle", "tree_support_branch_angle", mode) {}
        val branch = row(OverrideMode.OVERRIDE)
        assertTrue(branch.matches(" Support BRANCH ", true, "Support"))
        assertTrue(branch.matches("tree_support", false, "Support"))
        assertFalse(branch.matches("speed", false, "Support"))
        assertFalse(row(OverrideMode.ORCA_DEFAULT).matches("", true, "Support"))
        assertFalse(row(OverrideMode.USE_FILE).matches("", true, "Support"))
    }

    @Test fun decimalDraftRequiresCompleteFiniteInRangeNumber() {
        fun parse(text: String) = validDecimal(text, text.toFloatLenient(), 0f, 5f)
        for (text in listOf("", ".", "0,", "1.", "-1", "1,2.3", "NaN", "Infinity", "5.01", "1e2", "9".repeat(80))) {
            assertNull(text, parse(text))
        }
        assertEquals(0.16f, parse("0,16"))
        assertEquals(0.16f, parse(".16"))
        assertEquals(5f, parse("5.0"))
    }

    @Test fun integerDraftRejectsOverflowAndOutOfRangeInsteadOfClamping() {
        for (text in listOf("", "1.5", "-1", "21", "2147483648")) assertNull(validInteger(text, 0..20))
        assertEquals(0, validInteger("0", 0..20))
        assertEquals(20, validInteger("20", 0..20))
    }
}
