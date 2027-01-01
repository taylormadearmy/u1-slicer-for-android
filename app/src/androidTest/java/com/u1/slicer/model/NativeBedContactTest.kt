package com.u1.slicer.model

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.u1.slicer.NativeLibrary
import com.u1.slicer.data.PerObjectPose
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeBedContactTest {
    @Test fun applyingSuggestionToSidewaysBenchyMatchesNativePreview() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File.createTempFile("contact", ".stl", instrumentation.targetContext.cacheDir)
        val native = NativeLibrary()
        try {
            instrumentation.context.assets.open("3DBenchy.stl").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            assertTrue(native.loadModel(file.absolutePath))
            val sideways = PerObjectPose(rotXDeg = 90f)
            assertTrue(native.nativeSetObjectRotation(0, sideways.rotXDeg, 0f, 0f))
            // Compare the same triangles across both poses, without adaptive decimation.
            val before = requireNotNull(native.getPreparePreviewMesh(300_000)?.toMeshData())
            val comparison = requireNotNull(compareBedContact(before, sideways, 270f, 270f, 270f))
            val suggested = requireNotNull(comparison.best)
            assertTrue(suggested.area > comparison.current.area)
            val pose = suggested.pose
            assertTrue(native.nativeSetObjectRotation(0, pose.rotXDeg, pose.rotYDeg, pose.rotZDeg))
            val after = requireNotNull(native.getPreparePreviewMesh(300_000)?.toMeshData())
            val applied = requireNotNull(compareBedContact(after, pose, 270f, 270f, 270f))
            assertEquals(suggested.height, applied.current.height, 0.01f)
            assertEquals(suggested.area, applied.current.area, suggested.area * 0.01)
        } finally {
            native.clearModel()
            file.delete()
        }
    }
}
