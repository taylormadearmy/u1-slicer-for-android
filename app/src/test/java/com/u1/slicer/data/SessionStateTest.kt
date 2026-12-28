package com.u1.slicer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStateTest {

    private fun sampleSession(
        customObjectPositions: FloatArray? = floatArrayOf(135f, 135f, 70f, 70f),
        customWipeTowerPos: Pair<Float, Float>? = 170f to 140f,
        additionalFiles: List<SessionState.AdditionalFile> = listOf(
            SessionState.AdditionalFile(path = "/cache/extra.stl", plateIdx = -1),
            SessionState.AdditionalFile(path = "/cache/multi.3mf", plateIdx = 2),
        ),
        selectedPlateId: Int? = 8,
        sliceJobId: Long? = 42L,
        wasSliceComplete: Boolean = false,
        gcodeToolSpace: String? = null,
    ) = SessionState(
        modelName = "Buzz Lightyear.3mf",
        rawInputPath = "/cache/buzz.3mf",
        sourceModelPath = "/cache/buzz.sanitized.3mf",
        currentModelPath = "/cache/buzz.embedded.plate8.3mf",
        multiPlateSourcePath = "/cache/buzz.sanitized.3mf",
        selectedPlateId = selectedPlateId,
        modelScale = Triple(0.95f, 0.95f, 0.95f),
        modelRotation = Triple(0f, 0f, 1.5707964f),
        copyCount = 2,
        customObjectPositions = customObjectPositions,
        customWipeTowerPos = customWipeTowerPos,
        additionalFiles = additionalFiles,
        sliceJobId = sliceJobId,
        wasSliceComplete = wasSliceComplete,
        savedAtEpochMs = 1716480000000L,
        appVersionCode = 295,
        gcodeToolSpace = gcodeToolSpace,
    )

    @Test fun previewFirstRequiresACompletedJobAndNoEditsSkippedBySilentLoad() {
        val simple = sampleSession(additionalFiles = emptyList(), wasSliceComplete = true)
        assertTrue(simple.canRestorePreviewFirst())
        assertFalse(simple.copy(sliceJobId = null).canRestorePreviewFirst())
        assertFalse(simple.copy(wasSliceComplete = false).canRestorePreviewFirst())
        assertFalse(sampleSession(wasSliceComplete = true).canRestorePreviewFirst())
        assertFalse(simple.copy(adaptiveLayerHeight = AdaptiveLayerHeightState(
            mode = AdaptiveLayerHeightState.Mode.ADAPTIVE,
        )).canRestorePreviewFirst())
    }

    @Test
    fun toJson_fromJson_roundTrip_basicFields() {
        val src = sampleSession()
        val json = SessionState.toJson(src)
        val parsed = SessionState.fromJson(json)
        assertNotNull(parsed)
        assertEquals(src.modelName, parsed!!.modelName)
        assertEquals(src.rawInputPath, parsed.rawInputPath)
        assertEquals(src.sourceModelPath, parsed.sourceModelPath)
        assertEquals(src.currentModelPath, parsed.currentModelPath)
        assertEquals(src.multiPlateSourcePath, parsed.multiPlateSourcePath)
        assertEquals(src.selectedPlateId, parsed.selectedPlateId)
        assertEquals(src.modelScale, parsed.modelScale)
        assertEquals(src.modelRotation, parsed.modelRotation)
        assertEquals(src.copyCount, parsed.copyCount)
        assertEquals(src.savedAtEpochMs, parsed.savedAtEpochMs)
        assertEquals(src.appVersionCode, parsed.appVersionCode)
        assertFalse(parsed.importedObjectsExposed)
    }

    @Test
    fun toJson_fromJson_roundTrip_customObjectPositions() {
        val src = sampleSession(customObjectPositions = floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f))
            .copy(importedObjectsExposed = true)
        val parsed = SessionState.fromJson(SessionState.toJson(src))!!
        assertNotNull(parsed.customObjectPositions)
        assertTrue(src.customObjectPositions!!.contentEquals(parsed.customObjectPositions!!))
        assertTrue(parsed.importedObjectsExposed)
        assertEquals(170f to 140f, parsed.customWipeTowerPos)
    }

    @Test
    fun toJson_fromJson_roundTrip_emptyAdditionalFiles() {
        val src = sampleSession(additionalFiles = emptyList())
        val parsed = SessionState.fromJson(SessionState.toJson(src))!!
        assertEquals(0, parsed.additionalFiles.size)
    }

    @Test
    fun toJson_fromJson_roundTrip_multipleAdditionalFiles() {
        val files = listOf(
            SessionState.AdditionalFile("/a.stl", -1),
            SessionState.AdditionalFile("/b.3mf", 3),
            SessionState.AdditionalFile("/c.obj", -1),
        )
        val src = sampleSession(additionalFiles = files)
        val parsed = SessionState.fromJson(SessionState.toJson(src))!!
        assertEquals(3, parsed.additionalFiles.size)
        assertEquals("/a.stl", parsed.additionalFiles[0].path)
        assertEquals(-1, parsed.additionalFiles[0].plateIdx)
        assertEquals("/b.3mf", parsed.additionalFiles[1].path)
        assertEquals(3, parsed.additionalFiles[1].plateIdx)
        assertEquals("/c.obj", parsed.additionalFiles[2].path)
    }

    @Test
    fun toJson_fromJson_roundTrip_nullablesAllNull() {
        val src = sampleSession(
            customObjectPositions = null,
            customWipeTowerPos = null,
            additionalFiles = emptyList(),
            selectedPlateId = null,
        )
        val parsed = SessionState.fromJson(SessionState.toJson(src))!!
        assertNull(parsed.customObjectPositions)
        assertNull(parsed.customWipeTowerPos)
        assertNull(parsed.selectedPlateId)
        assertEquals(0, parsed.additionalFiles.size)
    }

    @Test
    fun fromJson_malformedJson_returnsNull() {
        assertNull(SessionState.fromJson("this is not json"))
        assertNull(SessionState.fromJson(""))
        assertNull(SessionState.fromJson("{"))
    }

    @Test
    fun fromJson_missingVersionField_returnsNull() {
        val noVersion = """{"modelName":"x","rawInputPath":"/a","modelScale":{"x":1,"y":1,"z":1},"modelRotation":{"x":0,"y":0,"z":0},"copyCount":1,"savedAtEpochMs":0,"appVersionCode":0}"""
        assertNull(SessionState.fromJson(noVersion))
    }

    @Test
    fun fromJson_unknownSchemaVersion_returnsNull() {
        val futureVersion = """{"version":99,"modelName":"x","rawInputPath":"/a","modelScale":{"x":1,"y":1,"z":1},"modelRotation":{"x":0,"y":0,"z":0},"copyCount":1,"savedAtEpochMs":0,"appVersionCode":0}"""
        assertNull(SessionState.fromJson(futureVersion))
    }

    @Test
    fun fromJson_missingRequiredModelName_returnsNull() {
        val noName = """{"version":3,"rawInputPath":"/a","modelScale":{"x":1,"y":1,"z":1},"modelRotation":{"x":0,"y":0,"z":0},"copyCount":1,"savedAtEpochMs":0,"appVersionCode":0}"""
        assertNull(SessionState.fromJson(noName))
    }

    @Test
    fun fromJson_missingRequiredRawInputPath_returnsNull() {
        val noPath = """{"version":3,"modelName":"x","modelScale":{"x":1,"y":1,"z":1},"modelRotation":{"x":0,"y":0,"z":0},"copyCount":1,"savedAtEpochMs":0,"appVersionCode":0}"""
        assertNull(SessionState.fromJson(noPath))
    }

    @Test
    fun fromJson_oddLengthCustomObjectPositions_returnsNull() {
        val odd = """{"version":3,"modelName":"x","rawInputPath":"/a","modelScale":{"x":1,"y":1,"z":1},"modelRotation":{"x":0,"y":0,"z":0},"copyCount":1,"customObjectPositions":[1,2,3],"additionalFiles":[],"savedAtEpochMs":0,"appVersionCode":0}"""
        assertNull(SessionState.fromJson(odd))
    }

    @Test
    fun fromJson_pastSchemaVersion_returnsNull() {
        val past = """{"version":1,"modelName":"x","rawInputPath":"/a","modelScale":{"x":1,"y":1,"z":1},"modelRotation":{"x":0,"y":0,"z":0},"copyCount":1,"savedAtEpochMs":0,"appVersionCode":0}"""
        assertNull(SessionState.fromJson(past))
    }

    @Test
    fun toJson_fromJson_roundTrip_sliceJobIdAndWasSliceComplete() {
        val src = sampleSession(sliceJobId = 12345L)
            .copy(wasSliceComplete = true)
        val parsed = SessionState.fromJson(SessionState.toJson(src))!!
        assertEquals(12345L, parsed.sliceJobId)
        assertEquals(true, parsed.wasSliceComplete)
    }

    @Test
    fun toJson_fromJson_roundTrip_nullSliceJobIdAndFalseWasSliceComplete() {
        val src = sampleSession(sliceJobId = null).copy(wasSliceComplete = false)
        val parsed = SessionState.fromJson(SessionState.toJson(src))!!
        assertNull(parsed.sliceJobId)
        assertEquals(false, parsed.wasSliceComplete)
    }

    @Test
    fun projectMixes_nway_roundTripThroughSessionState() {
        val mix = MixedFilamentRow(
            id = 77L,
            components = listOf(1, 2, 3),
            weights = listOf(50, 30, 20),
            distributionMode = MixedFilamentRow.MixDistributionMode.LAYER_CYCLE,
            label = "E1+E2+E3",
            inLibrary = false,
        )
        val src = sampleSession().copy(projectMixes = listOf(mix))
        val parsed = SessionState.fromJson(SessionState.toJson(src))!!
        assertEquals(1, parsed.projectMixes.size)
        assertEquals(listOf(1, 2, 3), parsed.projectMixes[0].components)
        assertEquals(listOf(50, 30, 20), parsed.projectMixes[0].weights)
        assertEquals(MixedFilamentRow.MixDistributionMode.LAYER_CYCLE, parsed.projectMixes[0].distributionMode)
        assertEquals("E1+E2+E3", parsed.projectMixes[0].label)
        assertEquals(77L, parsed.projectMixes[0].id)
    }

    @Test
    fun gcodeToolSpace_roundTripsAndDefaultsToNullForOldJson() {
        val src = sampleSession(gcodeToolSpace = "PHYSICAL")
        val json = SessionState.toJson(src)
        val parsed = SessionState.fromJson(json)!!
        assertEquals("PHYSICAL", parsed.gcodeToolSpace)

        val stripped = org.json.JSONObject(json)
            .apply { remove("gcodeToolSpace") }
            .toString()
        val old = SessionState.fromJson(stripped)!!
        assertNull(old.gcodeToolSpace)
    }

    @Test
    fun sliceTargetId_roundTripsAndDefaultsToNullForOldJson() {
        val src = sampleSession().copy(sliceTargetId = "BambuA1Mini")
        val json = SessionState.toJson(src)
        val parsed = SessionState.fromJson(json)!!
        assertEquals("BambuA1Mini", parsed.sliceTargetId)

        val stripped = org.json.JSONObject(json)
            .apply { remove("sliceTargetId") }
            .toString()
        val old = SessionState.fromJson(stripped)!!
        assertNull(old.sliceTargetId)
    }

    @Test
    fun fromJson_acceptsExplicitNullOptionalFields() {
        val json = """
            {
              "version": 5,
              "modelName": "Cube.stl",
              "rawInputPath": "/cache/cube.stl",
              "sourceModelPath": null,
              "currentModelPath": null,
              "multiPlateSourcePath": null,
              "selectedPlateId": null,
              "modelScale": {"x": 1, "y": 1, "z": 1},
              "modelRotation": {"x": 0, "y": 0, "z": 0},
              "copyCount": 1,
              "customObjectPositions": null,
              "customWipeTowerPos": null,
              "additionalFiles": [],
              "sliceJobId": null,
              "gcodeToolSpace": null,
              "sliceTargetId": null,
              "selectedObjectIndex": null,
              "selectedVolumeIndex": null,
              "wasSliceComplete": false,
              "savedAtEpochMs": 1716480000000,
              "appVersionCode": 515
            }
        """.trimIndent()
        val parsed = SessionState.fromJson(json)
        assertNotNull("Explicit JSON nulls for optional fields must not fail SessionState restore", parsed)
        assertNull(parsed!!.sourceModelPath)
        assertNull(parsed.currentModelPath)
        assertNull(parsed.multiPlateSourcePath)
        assertNull(parsed.selectedPlateId)
        assertNull(parsed.customObjectPositions)
        assertNull(parsed.customWipeTowerPos)
        assertNull(parsed.sliceJobId)
        assertNull(parsed.gcodeToolSpace)
        assertNull(parsed.sliceTargetId)
        assertNull(parsed.selectedObjectIndex)
        assertNull(parsed.selectedVolumeIndex)
    }

    @Test
    fun silentBackgroundRestore_restoresMixesColourRemapsAndAdaptiveLayerHeight() {
        val candidates = listOf(
            java.io.File("app/src/main/java/com/u1/slicer/SlicerViewModel.kt"),
            java.io.File("../app/src/main/java/com/u1/slicer/SlicerViewModel.kt"),
            java.io.File("src/main/java/com/u1/slicer/SlicerViewModel.kt"),
        )
        val source = (candidates.firstOrNull { it.exists() }
            ?: error("SlicerViewModel.kt not found")).readText()
        val start = source.indexOf("private suspend fun runSilentBackgroundRestore(")
        assertTrue("runSilentBackgroundRestore not found", start >= 0)
        val bodyStart = source.indexOf('{', start)
        var depth = 0
        var end = bodyStart
        while (end < source.length) {
            when (source[end]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) break
                }
            }
            end++
        }
        val body = source.substring(bodyStart, end + 1)
        assertTrue("runSilentBackgroundRestore must restore projectMixes", body.contains("replaceProjectMixes(saved.projectMixes)"))
        assertTrue("runSilentBackgroundRestore must restore canonicalColourRemaps", body.contains("_canonicalColourRemaps.value = saved.canonicalColourRemaps"))
        assertTrue("runSilentBackgroundRestore must restore adaptiveLayerHeight", body.contains("applyAdaptiveLayerHeight(saved.adaptiveLayerHeight)"))
    }
}
