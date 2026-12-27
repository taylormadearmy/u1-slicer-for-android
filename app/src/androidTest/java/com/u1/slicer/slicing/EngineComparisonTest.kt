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
    @Test fun tetrahedron() { inspect("tetrahedron.stl") }
    @Test fun benchy() { inspect("3DBenchy.stl") }
    @Test fun multipart() { inspect("Button-for-S-trousers.3mf") }

    @Test fun repeatableStlCommands() {
        val first = inspect("tetrahedron.stl")
        val second = inspect("tetrahedron.stl")
        org.junit.Assert.assertEquals(first.getString("motion"), second.getString("motion"))
        org.junit.Assert.assertEquals(first.getString("nonMotion"), second.getString("nonMotion"))
    }

    private fun inspect(name: String): JSONObject {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        // Klipper exclusion commands use the model name. Randomize only the directory.
        val folder = java.nio.file.Files.createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "engine-").toFile()
        val file = File(folder, name)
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
            val movement = MessageDigest.getInstance("SHA-256")
            val featureCounts = sortedMapOf<String, Int>()
            val paths = if (name.endsWith(".stl")) FixturePaths() else null
            val controlCounts = sortedMapOf<String, Int>()
            val lastFan = mutableMapOf<String, String>()
            val fanChanges = mutableListOf<String>()
            var layer = 0
            var feature = "Startup"
            var moves = 0
            val tools = sortedSetOf<Int>()
            val toolSequence = MessageDigest.getInstance("SHA-256")
            val motion = setOf("G0", "G1", "G2", "G3")
            File(result.gcodePath).forEachLine { line ->
                if (line.startsWith("; CHANGE_LAYER") || line.startsWith(";LAYER_CHANGE")) layer++
                if (line.startsWith("; FEATURE:") || line.startsWith(";TYPE:")) {
                    feature = line.substringAfter(':').trim()
                }
                val command = line.substringBefore(';').trim()
                if (command.isNotEmpty()) {
                    paths?.accept(command, feature)
                    val bytes = (command + "\n").toByteArray()
                    commands.update(bytes)
                    val opcode = command.substringBefore(' ')
                    if (opcode == "M106" || opcode == "M107") {
                        val args = command.split(' ')
                        val channel = args.firstOrNull { it.startsWith("P") } ?: "P0"
                        val speed = if (opcode == "M107") "S0" else args.firstOrNull { it.startsWith("S") } ?: "S255"
                        if (lastFan.put(channel, speed) != speed) fanChanges.add("$layer $channel $speed")
                    }
                    if (opcode in motion) {
                        moves++
                        movement.update(bytes)
                        featureCounts[feature] = (featureCounts[feature] ?: 0) + 1
                    } else {
                        controls.update(bytes)
                        controlCounts[opcode] = (controlCounts[opcode] ?: 0) + 1
                    }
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
                .put("layerMarkers", layer)
                .put("fanTransitions", fanChanges.size)
                .put("firstFanChanges", org.json.JSONArray(fanChanges.take(12)))
                .put("fanSequence", MessageDigest.getInstance("SHA-256")
                    .digest(fanChanges.joinToString("\n").toByteArray()).joinToString("") { "%02x".format(it) })
                .put("features", JSONObject().apply { featureCounts.forEach { (key, count) -> put(key, count) } })
                .put("controls", JSONObject().apply { controlCounts.forEach { (key, count) -> put(key, count) } })
                .put("motion", movement.digest().joinToString("") { "%02x".format(it) })
                .put("toolSequence", toolSequence.digest().joinToString("") { "%02x".format(it) })
                .put("commands", commands.digest().joinToString("") { "%02x".format(it) })
                .put("nonMotion", controls.digest().joinToString("") { "%02x".format(it) })
            Log.i("V6EngineComparison", summary.toString())
            if (paths != null) Log.i("V6FixturePaths", JSONObject().put("fixture", name).put("engine", lib.getCoreVersion())
                .put("paths", paths.report()).toString())
            return summary
        } finally {
            lib.clearModel()
            file.delete()
            folder.delete()
        }
    }
}
