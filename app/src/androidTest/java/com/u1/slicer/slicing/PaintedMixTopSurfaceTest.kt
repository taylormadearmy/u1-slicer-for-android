package com.u1.slicer.slicing

import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.ByteOrder

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.u1.slicer.NativeLibrary
import com.u1.slicer.aipaint.AiRegion
import com.u1.slicer.aipaint.PaintDepth
import com.u1.slicer.slice.SlicerTarget
import com.u1.slicer.aipaint.PaintedMeshWriter
import com.u1.slicer.data.MixedFilamentRow
import com.u1.slicer.data.SliceConfig
import com.u1.slicer.viewer.StlParser
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * B146/B147 gate — a model PAINTED (Smart Paint) to a MIX slot must apply the
 * within-layer top-surface mix split for ALL top-mix modes, exactly as the
 * object/part-assignment path already does.
 *
 * RED→GREEN history (do not weaken): the painted path encodes the mix per-triangle
 * as an mmu paint state and the engine resolves it through `apply_mm_segmentation`.
 * Before B146, that pass COLLAPSED the painted mix channel onto a single physical
 * tool per layer for ALL modes, so `region.config().solid_infill_filament` was a
 * single physical slot (3 or 4), never the mix id. The GCode top-surface split and
 * the ToolOrdering component registration BOTH gate on `is_mixed(solid_infill_filament)`,
 * so the within-layer split never engaged. Confirmed empirically on-device with native
 * instrumentation (B146DBG): `is_mixed=0`, `region_sif=3/4`, `seq=(null)`.
 *
 * B146 fixed proportional/dither/ironing-glaze modes but accidentally excluded
 * STRIPES (top_mix_mode == 0) and STRIPES + fine_top_lines — both still collapsed.
 * B147 broadens the condition to `mixed_row->enabled` (any enabled painted mix keeps
 * its mix id, regardless of mode flags).
 *
 * This file tests both DITHER (existing B146 gate) and STRIPES (new B147 gate).
 * Gate for each: at least one layer must place BOTH mix-component tools (T2 + T3)
 * on its `;TYPE:Top surface` extrusion lines.
 */
@RunWith(AndroidJUnit4::class)



class PaintedMixTopSurfaceTest {

    private companion object {
        const val TAG = "PaintedMixTopSurface"
        const val ASSET = "3DBenchy.stl"
    }

    private lateinit var lib: NativeLibrary
    private lateinit var cacheDir: File

    @Before
    fun setup() {
        assertTrue("Native library required", NativeLibrary.isLoaded)
        lib = NativeLibrary()
        lib.clearModel()
        cacheDir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        cacheDir.mkdirs()
    }

    @After
    fun teardown() {
        lib.clearModel()
    }

    private fun badgePositions(): FloatArray {
        val corners = (0..7).map { i ->
            listOf(if (i % 4 in 1..2) 24f else 0f, if (i % 4 >= 2) 24f else 0f, if (i >= 4) 3f else 0f)
        }
        return listOf(
            4,5,6, 4,6,7, 0,2,1, 0,3,2,
            0,1,5, 0,5,4, 1,2,6, 1,6,5, 2,3,7, 2,7,6, 3,0,4, 3,4,7,
        ).flatMap { corners[it] }.toFloatArray()
    }

    @Test
    fun fullyPaintedBadge_preservesBothComponentsWithAndWithoutTower() {
        val palette = listOf("#000000", "#FF0000", "#00FF00", "#0000FF")
        val slots = palette.mapIndexed { i, colour -> AiRegion(i, "Slot $i", colour, slot = i) }
        val (_, recipe) = SurfaceColorMixTestSupport.buildRecipeAndSlot(
            listOf(3, 4), listOf(50, 50), MixedFilamentRow.MixDistributionMode.SAME_LAYER_DOTS,
            canonicalCount = 4,
        )
        val file = File(cacheDir, "fully_painted_badge.3mf")
        PaintedMeshWriter.write(
            badgePositions(), IntArray(12) { 4 }, slots, file,
            printerColours = palette, mixDisplayColours = listOf("#00FFFF"),
        )
        val observed = listOf(false, true).map { tower ->
            lib.clearModel()
            assertTrue(lib.loadModel(file.absolutePath))
            val result = requireNotNull(lib.slice(makeConfig(recipe).copy(wipeTowerEnabled = tower)))
            assertTrue(result.errorMessage, result.success)
            val gcode = File(result.gcodePath).readText()
            val body = bodyExtrudingTools(gcode)
            val top = perLayerTopTools(gcode).values.any { 2 in it && 3 in it }
            logToolEvidence(gcode, "badge tower=$tower body=$body mixedTop=$top")
            Triple(tower, body, top)
        }
        assertTrue("Expected only T2 and T3 in the body and both on top: $observed",
            observed.all { (_, body, top) -> body == setOf(2, 3) && top })
    }

    private fun logToolEvidence(gcode: String, label: String) {
        val commands = gcode.lineSequence().map { it.trim() }.filter { it.startsWith("T") }
            .groupingBy { it }.eachCount()
        Log.i(TAG, "$label commands=$commands")
        gcode.lineSequence().filter { it.startsWith("; filament used") ||
            it.startsWith("; mixed_filament_definitions =") || it.startsWith("; enable_prime_tower =") }
            .forEach { Log.i(TAG, it) }
    }

    @Test
    fun paintDepth_badgeChangesPhysicalLayersAndPreservesMixTopLines() {
        org.junit.Assume.assumeTrue(PaintDepth.supported(SlicerTarget.SnapmakerU1, lib.getCoreVersion()))
        // Closed 24 x 24 x 3 mm badge. White top, cream bottom, black walls.
        val positions = badgePositions()
        val palette = listOf("#111111", "#FFFFFF", "#FFFFCC", "#DDFFFF")
        val slots = palette.mapIndexed { i, colour -> AiRegion(i, "Slot $i", colour) }

        fun sliceBadge(depth: PaintDepth, recipe: String = ""): String {
            lib.clearModel()
            val file = File(cacheDir, "depth_badge.3mf")
            val top = if (recipe.isEmpty()) 1 else 4
            PaintedMeshWriter.write(
                positions, intArrayOf(top, top, 2, 2, 0, 0, 0, 0, 0, 0, 0, 0), slots, file,
                printerColours = palette, paintDepth = depth,
                mixDisplayColours = if (recipe.isEmpty()) emptyList() else listOf("#EEEEEE"),
            )
            assertTrue(lib.loadModel(file.absolutePath))
            val result = requireNotNull(lib.slice(makeConfig(recipe)))
            assertTrue(result.errorMessage, result.success)
            return File(result.gcodePath).readText()
        }

        fun checkLayers(depth: PaintDepth, top: Int, bottom: Int) {
            val layers = mutableMapOf<Int, MutableSet<Int>>()
            var layer = -1
            var tool = -1
            var part = false
            for (line in sliceBadge(depth).lineSequence().map { it.trim() }) {
                when {
                    line.startsWith(";LAYER_CHANGE") -> { layer++; part = false }
                    line.startsWith(";TYPE:") -> part = listOf("surface", "infill", "wall").any {
                        line.contains(it, ignoreCase = true)
                    }
                    line.matches(toolRe) -> tool = line.drop(1).toInt()
                    part && isExtrudingMove(line) && line.contains('X') ->
                        layers.getOrPut(tool) { mutableSetOf() }.add(layer)
                }
            }
            Log.i(TAG, "Badge $depth extruding layers $layers")
            assertTrue("Missing dark body: $layers", layers[0].orEmpty().isNotEmpty())
            org.junit.Assert.assertEquals("White top $layers", (layer - top + 1..layer).toSet(), layers[1])
            org.junit.Assert.assertEquals("Cream bottom $layers", (0 until bottom).toSet(), layers[2])
        }
        checkLayers(PaintDepth(0, 1), top = 1, bottom = 1)
        checkLayers(PaintDepth(4, 3), top = 4, bottom = 3)

        val (_, recipe) = SurfaceColorMixTestSupport.buildRecipeAndSlot(
            listOf(3, 4), listOf(50, 50), MixedFilamentRow.MixDistributionMode.SAME_LAYER_DOTS,
            canonicalCount = 4, fineTopLines = true,
        )
        val tools = perLayerTopTools(sliceBadge(PaintDepth(4, 3), recipe))
        assertTrue("Expected both mix components on top: $tools", tools.values.any { 2 in it && 3 in it })
    }

    private fun asset(name: String): File {
        val file = File(cacheDir, name)
        InstrumentationRegistry.getInstrumentation().context
            .assets.open(name).use { it.copyTo(file.outputStream()) }
        return file
    }

    private fun makeConfig(recipe: String) = SliceConfig(
        layerHeight = 0.2f,
        firstLayerHeight = 0.2f,
        perimeters = 2,
        topSolidLayers = 3,
        bottomSolidLayers = 3,
        fillDensity = 0.15f,
        fillPattern = "gyroid",
        printSpeed = 150f,
        travelSpeed = 200f,
        firstLayerSpeed = 50f,
        nozzleTemp = 220,
        bedTemp = 65,
        nozzleDiameter = 0.4f,
        filamentDiameter = 1.75f,
        retractLength = 0.8f,
        retractSpeed = 45f,
        extruderCount = 4,
        extruderTemps = IntArray(4) { 220 },
        wipeTowerEnabled = true,
        mixedFilamentDefinitions = recipe,
    )

    /** Flat trianglePositions (9 floats/triangle) extracted from the STL's 10-float vertex buffer. */
    private fun readTrianglePositions(stl: File): FloatArray {
        val mesh = StlParser.parse(stl)
        val vc = mesh.vertexCount
        val buf = mesh.vertices
        val out = FloatArray(vc * 3)
        for (i in 0 until vc) {
            out[i * 3 + 0] = buf[i * 10 + 0]
            out[i * 3 + 1] = buf[i * 10 + 1]
            out[i * 3 + 2] = buf[i * 10 + 2]
        }
        return out
    }

    private val toolRe = Regex("^T\\d+$")
    private val extrudingMoveRe = Regex("""G1 .*\bE\+?(\d*\.?\d+)""")
    private fun isExtrudingMove(line: String): Boolean = extrudingMoveRe.containsMatchIn(line)

    /** Distinct tools that issue at least one positive-E extruding move anywhere in the file. */
    private fun extrudingToolsWholeFile(gcode: String): Set<Int> {
        val tools = mutableSetOf<Int>()
        var current = -1
        for (raw in gcode.lineSequence()) {
            val t = raw.trim()
            when {
                t.matches(toolRe) -> current = t.substring(1).toInt()
                current >= 0 && isExtrudingMove(t) -> tools.add(current)
            }
        }
        return tools
    }

    /**
     * Distinct tools extruding in BODY regions — not inside a ;TYPE:Top surface
     * block and not inside a prime/wipe tower block. >=2 means the mix blends the body.
     */
    private fun bodyExtrudingTools(gcode: String): Set<Int> {
        val tools = mutableSetOf<Int>()
        var current = -1
        var inTop = false
        var inTower = false
        for (raw in gcode.lineSequence()) {
            val t = raw.trim()
            when {
                t.startsWith(";TYPE:") -> {
                    inTop = t.equals(";TYPE:Top surface", ignoreCase = true)
                    inTower = t.contains("Prime tower", ignoreCase = true) ||
                        t.contains("Wipe tower", ignoreCase = true)
                }
                t.matches(toolRe) -> current = t.substring(1).toInt()
                !inTop && !inTower && current >= 0 && isExtrudingMove(t) -> tools.add(current)
            }
        }
        return tools
    }

    /** Per-layer set of tools extruding inside ;TYPE:Top surface blocks. */
    private fun perLayerTopTools(gcode: String): Map<Int, Set<Int>> {
        val out = mutableMapOf<Int, MutableSet<Int>>()
        var layerIdx = -1
        var current = -1
        var inTop = false
        for (raw in gcode.lineSequence()) {
            val t = raw.trim()
            when {
                t.startsWith(";LAYER_CHANGE") -> { layerIdx++; inTop = false }
                t.startsWith(";TYPE:") -> inTop = t.equals(";TYPE:Top surface", ignoreCase = true)
                t.matches(toolRe) -> current = t.substring(1).toInt()
                inTop && layerIdx >= 0 && current >= 0 && isExtrudingMove(t) ->
                    out.getOrPut(layerIdx) { mutableSetOf() }.add(current)
            }
        }
        return out
    }

    /**
     * B147 gate — STRIPES mode (top_mix_mode == 0) painted mix must split the top
     * surface. Before B147, the collapse-prevention condition in apply_mm_segmentation
     * only covered proportional/dither/ironing-glaze, so STRIPES mode collapsed to one
     * physical tool per layer and produced no within-layer split on the top surface.
     */
    @Test
    fun paintedMix_stripesMode_topSurfaceSplits() {
        val stl = asset(ASSET)
        val positions = readTrianglePositions(stl)
        val nTri = positions.size / 9
        assertTrue("STL must have triangles", nTri > 0)

        val (_, recipe) = SurfaceColorMixTestSupport.buildRecipeAndSlot(
            componentSlots = listOf(3, 4),
            weights = listOf(50, 50),
            distributionMode = MixedFilamentRow.MixDistributionMode.SAME_LAYER_DOTS,
            canonicalCount = 4,
            topMixMode = MixedFilamentRow.TopMixMode.STRIPES,
        )

        val mixRegionId = 4
        val regionIds = IntArray(nTri) { mixRegionId }
        val regions = (0..3).map { s ->
            AiRegion(id = s, label = "Slot ${s + 1}", suggestedColour = "#888888", slot = s)
        }
        val painted = File(cacheDir, "painted_mix_stripes_${System.currentTimeMillis()}.3mf")
        PaintedMeshWriter.write(
            positions = positions,
            regionIds = regionIds,
            regions = regions,
            outputFile = painted,
            printerColours = listOf("#000000", "#FF0000", "#00FF00", "#0000FF"),
            mixDisplayColours = listOf("#00FFFF"),
        )
        assertTrue("painted 3MF must be written", painted.length() > 0)
        assertTrue("loadModel must succeed", lib.loadModel(painted.absolutePath))

        val result = lib.slice(makeConfig(recipe)) ?: error("slice() returned null")
        assertTrue("slice must succeed, error='${result.errorMessage}'", result.success)
        val gcode = File(result.gcodePath).readText()

        val bodyTools = bodyExtrudingTools(gcode).sorted()
        if (bodyTools.size < 2) logToolEvidence(gcode, "stripes")
        assertTrue(
            "precondition: painted STRIPES mix must blend the body (>=2 tools), got body=$bodyTools",
            bodyTools.size >= 2,
        )

        val topByLayer = perLayerTopTools(gcode)
        val topLayersWithMix = topByLayer.entries.filter { 2 in it.value && 3 in it.value }
        val topSummary = topByLayer.entries.sortedBy { it.key }
            .joinToString(" ") { (l, s) -> "L$l${s.sorted()}" }
            .ifEmpty { "(no top-surface extrusion)" }
        assertTrue(
            "B147: STRIPES mode painted mix must apply within-layer top-surface split: " +
                "expected >=1 layer with BOTH T2+T3 in ;TYPE:Top surface, got " +
                "${topLayersWithMix.size}. body=$bodyTools | top per layer: $topSummary",
            topLayersWithMix.isNotEmpty(),
        )
    }

    @Test
    fun paintedMix_allTrianglesToMixSlot_topSurfaceSplits() {
        val stl = asset(ASSET)
        val positions = readTrianglePositions(stl)
        val nTri = positions.size / 9
        assertTrue("STL must have triangles", nTri > 0)

        // 2-component mix [E3,E4] @ 50/50, DITHER top mix mode (clear within-layer
        // signal). canonicalCount=4 matches the painted 3MF's physical-region count
        // so the recipe's mix slot lines up with the painted physical count.
        val (recipeMixSlot, recipe) = SurfaceColorMixTestSupport.buildRecipeAndSlot(
            componentSlots = listOf(3, 4),
            weights = listOf(50, 50),
            distributionMode = MixedFilamentRow.MixDistributionMode.SAME_LAYER_DOTS,
            canonicalCount = 4,
            topMixMode = MixedFilamentRow.TopMixMode.DITHER,
        )
        Log.i(TAG, "recipe mix slot (1-based) = $recipeMixSlot ; recipe = $recipe")

        // Painted 3MF: 4 physical slot regions (E1-E4); every triangle painted to the
        // first MIX slot = 0-based regionId 4 (physicalCount=4 → usesMixSlot true).
        val mixRegionId = 4
        val regionIds = IntArray(nTri) { mixRegionId }
        val regions = (0..3).map { s ->
            AiRegion(id = s, label = "Slot ${s + 1}", suggestedColour = "#888888", slot = s)
        }
        val printerColours = listOf("#000000", "#FF0000", "#00FF00", "#0000FF")
        val mixDisplayColours = listOf("#00FFFF")

        val painted = File(cacheDir, "painted_mix_${System.currentTimeMillis()}.3mf")
        PaintedMeshWriter.write(
            positions = positions,
            regionIds = regionIds,
            regions = regions,
            outputFile = painted,
            printerColours = printerColours,
            mixDisplayColours = mixDisplayColours,
        )
        assertTrue("painted 3MF must be written (len>0)", painted.length() > 0)

        // Load the painted 3MF and slice with the recipe — NO nativeSetVolumeExtruder
        // (this is the painted path, not object-assignment).
        assertTrue("loadModel must succeed for painted 3MF", lib.loadModel(painted.absolutePath))

        val result = lib.slice(makeConfig(recipe)) ?: error("slice() returned null")
        assertTrue("slice must succeed, error='${result.errorMessage}'", result.success)
        val gcode = File(result.gcodePath).readText()

        // Precondition: the mix reached the engine as >=2 physical tools and blends
        // the body — guards against a regression that folds the mix to one slot
        // before slicing (which would make the top-surface gate vacuously fail).
        val wholeFileTools = extrudingToolsWholeFile(gcode).sorted()
        if (wholeFileTools.size < 2) logToolEvidence(gcode, "dither")
        val bodyTools = bodyExtrudingTools(gcode).sorted()
        assertTrue(
            "precondition: painted mix must reach the engine as >=2 physical tools " +
                "blending the body, got whole-file=$wholeFileTools body=$bodyTools",
            bodyTools.size >= 2,
        )

        // Gate: at least one layer places BOTH mix-component tools (T2 + T3) on its
        // ;TYPE:Top surface lines. Before the fix this was always 0 for the painted
        // path (mix collapsed to one physical slot per layer pre-slice).
        val topByLayer = perLayerTopTools(gcode)
        val topLayersWithMix = topByLayer.entries.filter { 2 in it.value && 3 in it.value }
        val topSummary = topByLayer.entries.sortedBy { it.key }
            .joinToString(" ") { (l, s) -> "L$l${s.sorted()}" }
            .ifEmpty { "(no top-surface extrusion)" }
        assertTrue(
            "painted mix must apply the within-layer top-surface split: expected >=1 " +
                "layer with BOTH T2+T3 in ;TYPE:Top surface blocks, got " +
                "${topLayersWithMix.size}. body tools=$bodyTools whole-file=$wholeFileTools | " +
                "top-surface per layer: $topSummary",
            topLayersWithMix.isNotEmpty(),
        )
    }
}

private val com.u1.slicer.viewer.MeshData.vertices: FloatArray get() {
    val buf = batches[0].geometry.duplicate()
    val arr = FloatArray(buf.capacity())
    buf.get(arr)
    return arr
}
private val com.u1.slicer.viewer.MeshData.extruderIndices: ByteArray get() {
    val buf = batches[0].materialIndices!!.duplicate()
    val arr = ByteArray(buf.capacity())
    buf.get(arr)
    return arr
}

