package com.u1.slicer.data

import com.u1.slicer.bambu.BambuImportedConfigComposer
import com.u1.slicer.buildProfileOverridesImpl
import com.u1.slicer.slice.GenericMachineProfile
import com.u1.slicer.slice.SlicerTarget
import org.junit.Assert.*
import org.junit.Test

class SparseInfillTest {
    private val key = SparseInfill.KEY

    @Test fun onlyExposePatternsSupportedByTheLoadedRawStlBridge() {
        val legacy = listOf("gyroid", "grid", "line", "honeycomb", "rectilinear")
        for (version in listOf("", "Snapmaker Orca 2.2.4 (Android ARM64)", "Snapmaker Orca 2.4.30 (test)")) {
            assertEquals(legacy, SparseInfill.choicesFor(version).map { it.first })
        }
        assertEquals(SparseInfill.choices, SparseInfill.choicesFor("Snapmaker Orca 2.4.3 (Android ARM64)"))
        val mainline = "Mainline Orca 2.5.4 (Android ARM64, abc/def, dirty)"
        assertEquals(SparseInfill.choices, SparseInfill.choicesFor(mainline))
        for (other in listOf("Mainline Orca 2.5.40", "Mainline Orca 2.5.4-beta", "Snapmaker Orca 2.5.4")) {
            assertEquals(legacy, SparseInfill.choicesFor("$other (Android ARM64)").map { it.first })
        }
    }

    @Test fun everyChoiceResolvesIdenticallyForJniAndEmbeddedProfiles() {
        val keys = listOf("gyroid", "grid", "line", "honeycomb", "cubic", "triangles",
            "rectilinear", "adaptivecubic", "lightning", "crosshatch", "tpmsd", "tpmsfk")
        assertEquals(keys, SparseInfill.choices.map { it.first })
        for ((token, label) in SparseInfill.choices) {
            assertEquals(token, SparseInfill.canonical(label))
            assertEquals(label, SparseInfill.label(token))
            val ov = SlicingOverrides(infillPattern = OverrideValue(OverrideMode.OVERRIDE, token))
            val base = SliceConfig(fillPattern = "grid")
            assertEquals(token, ov.resolveInto(base).fillPattern)
            assertEquals(token, buildProfileOverridesImpl(base, ov, 1, hasSourceConfig = true)[key])
        }
    }

    @Test fun legacyPreferencesAndBackupsResolveToOrcaNames() {
        for ((old, token) in mapOf("lines" to "line", "adaptive_cubic" to "adaptivecubic",
            " TPMS-D " to "tpmsd", "TPMS_FK" to "tpmsfk", "Cross Hatch" to "crosshatch")) {
            val ov = SlicingOverrides(infillPattern = OverrideValue(OverrideMode.OVERRIDE, old))
            assertEquals(token, SlicingOverrides.fromJson(ov.toJson()).infillPattern.value)
            val base = SliceConfig(fillPattern = old)
            assertEquals(token, SlicingOverrides().resolveInto(base).fillPattern)
            assertEquals(token, buildProfileOverridesImpl(base, SlicingOverrides(), 1)[key])
        }
    }

    @Test fun fileModePreservesImportedPatternsAndDefaultExplicitlyResetsThem() {
        val base = SliceConfig(fillPattern = "grid")
        assertFalse(buildProfileOverridesImpl(base, SlicingOverrides(), 1, hasSourceConfig = true).containsKey(key))
        val reset = SlicingOverrides(infillPattern = OverrideValue(OverrideMode.ORCA_DEFAULT))
        assertEquals("gyroid", buildProfileOverridesImpl(base, reset, 1, hasSourceConfig = true)[key])
        assertEquals("tri-hexagon", SparseInfill.canonical("tri-hexagon"))
        assertEquals("lines", SparseInfill.normalizeSetting("support_base_pattern", "lines"))
    }

    @Test fun genericAndBambuProfilesNormalizeOnlyInfillAndRetainProvenance() {
        val source = mapOf(key to "adaptive_cubic")
        val generic = GenericMachineProfile.centauriCarbon()
        assertEquals("adaptivecubic", generic.compose(source)[key])
        assertEquals("tpmsfk", generic.compose(source, mapOf(key to "TPMS-FK"))[key])
        val bambu = BambuImportedConfigComposer.compose(SlicerTarget.BambuP1S, source)
        assertEquals("adaptivecubic", bambu.config[key])
        assertEquals("adaptive_cubic", bambu.provenance[key]?.sourceValue)
        assertEquals("adaptivecubic", bambu.provenance[key]?.finalValue)
        assertEquals(listOf("line", "tpmsd"), SparseInfill.normalizeSetting(key, listOf("lines", "TPMS-D")))
    }
}
