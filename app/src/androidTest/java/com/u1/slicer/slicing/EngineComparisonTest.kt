package com.u1.slicer.slicing

import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.u1.slicer.NativeLibrary
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

/** Compare identical bundled fixtures across APKs without exporting user projects. */
class EngineComparisonTest {
    @Test fun tetrahedron() = inspect("tetrahedron.stl")
    @Test fun benchy() = inspect("3DBenchy.stl")
    @Test fun multipart() = inspect("Button-for-S-trousers.3mf")

    private fun inspect(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File.createTempFile("engine-", "." + name.substringAfterLast('.'), instrumentation.targetContext.cacheDir)
        val lib = NativeLibrary()
        lib.clearModel()
        try {
            instrumentation.context.assets.open(name).use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            val start = SystemClock.elapsedRealtime()
            assertTrue(lib.loadModel(file.absolutePath))
            val loaded = SystemClock.elapsedRealtime()
            val result = requireNotNull(lib.slice(SlicingIntegrationTest.DEFAULT_CONFIG))
            val sliced = SystemClock.elapsedRealtime()
            assertTrue(result.errorMessage, result.success)
            assertTrue(result.totalLayers > 0)
            val commands = MessageDigest.getInstance("SHA-256")
            val controls = MessageDigest.getInstance("SHA-256")
            var moves = 0
            val tools = sortedSetOf<Int>()
            val toolSequence = MessageDigest.getInstance("SHA-256")
            val motion = setOf("G0", "G1", "G2", "G3")
            File(result.gcodePath).forEachLine { line ->
                val command = line.substringBefore(';').trim()
                if (command.isNotEmpty()) {
                    val bytes = (command + "\n").toByteArray()
                    commands.update(bytes)
                    val opcode = command.substringBefore(' ')
                    if (opcode in motion) moves++ else controls.update(bytes)
                    if (opcode.startsWith("T")) opcode.drop(1).toIntOrNull()?.let {
                        tools.add(it)
                        toolSequence.update(bytes)
                    }
                }
            }
            assertTrue(moves > 0)
            assertTrue("Unexpected physical tools $tools", tools.all { it in 0..3 })
            val summary = JSONObject()
                .put("fixture", name).put("engine", lib.getCoreVersion())
                .put("loadMs", loaded - start).put("sliceMs", sliced - loaded)
                .put("layers", result.totalLayers).put("moves", moves)
                .put("tools", tools.joinToString(",")).put("filamentMm", result.estimatedFilamentMm)
                .put("seconds", result.estimatedTimeSeconds)
                .put("toolSequence", toolSequence.digest().joinToString("") { "%02x".format(it) })
                .put("commands", commands.digest().joinToString("") { "%02x".format(it) })
                .put("nonMotion", controls.digest().joinToString("") { "%02x".format(it) })
            Log.i("V6EngineComparison", summary.toString())
        } finally {
            lib.clearModel()
            file.delete()
        }
    }
}
