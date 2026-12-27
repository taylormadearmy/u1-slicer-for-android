package com.u1.slicer.aipaint

import com.u1.slicer.slice.SlicerTarget
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PaintDepthTest {
    @Test fun mainlineDepthTranslationIsScopedToU1AndExactVersion() {
        val version = "Mainline Orca 2.5.4 (Android ARM64, abc/def, dirty)"
        SlicerTarget.values().forEach {
            assertEquals(it == SlicerTarget.SnapmakerU1, PaintDepth.supported(it, version))
        }
        assertFalse(PaintDepth.supported(SlicerTarget.SnapmakerU1, version.replace("2.5.4", "2.5.40")))
    }

    @Test fun onlyU1WithExactCandidateRuntime() {
        val version = "Snapmaker Orca 2.4.3 (Android ARM64, abc/def, dirty)"
        SlicerTarget.values().forEach {
            assertEquals(it == SlicerTarget.SnapmakerU1, PaintDepth.supported(it, version))
        }
        for (other in listOf("2.2.4", "2.4.30", "2.4.3-beta", "2.4.4")) {
            assertFalse(PaintDepth.supported(SlicerTarget.SnapmakerU1, version.replace("2.4.3", other)))
        }
    }

    @Test fun missingKeysInheritProcessThenEngineWithoutWritingDefaults() {
        val depth = PaintDepth.read(mapOf(PaintDepth.TOP to -1, PaintDepth.BOTTOM to "bad"))
        assertEquals(4 to 3, depth.effective())
        assertEquals(1 to 8, depth.effective(PaintDepth(0, 8)))
        assertTrue(depth.settings().isEmpty())
    }

    @Test fun linkedAndSeparateChangesPreserveUntouchedRawValues() {
        val depth = PaintDepth.read(mapOf(PaintDepth.TOP to "0", PaintDepth.BOTTOM to 12))
        assertEquals(1 to 12, depth.effective(PaintDepth(3, 3)))
        assertEquals(PaintDepth(0, 5), depth.change(5, editTop = false, linked = false))
        assertEquals(PaintDepth(6, 12), depth.change(6, editTop = true, linked = false))
        assertEquals(PaintDepth(2, 2), depth.change(2, editTop = false, linked = true))
    }

    @Test fun smartPaintSettingsRoundTripZeroWithoutInventingBottomOrLosingMix() {
        val regions = listOf(AiRegion(0, "Base", "#101010"), AiRegion(1, "Light", "#FFFFFF"))
        val json = JSONObject(PaintedMeshWriter.buildProjectSettings(
            regions, fullSpectrumPhysicalCount = 2, paintDepth = PaintDepth(top = 0)
        ))
        assertEquals("0", json.getString(PaintDepth.TOP))
        assertFalse(json.has(PaintDepth.BOTTOM))
        assertEquals("2", json.getString("full_spectrum_physical_count"))
        assertEquals(2, json.getJSONArray("filament_colour").length())
    }
}
