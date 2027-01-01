package com.u1.slicer.gcode

/** A transition between tools actually extruding, before preview stride sampling. */
data class ToolTransition(val layerIndex: Int, val line: Int, val from: Int, val to: Int)

data class PrintInsights(
    val wallPeak: Float?,
    val infillPeak: Float?,
    val transitions: List<ToolTransition>,
    val transitionCount: Int,
    val firstLayerRange: IntRange? = null,
)

/** Collect only aggregate speeds and a bounded tool history, never additional move objects. */
internal class PrintInsightsBuilder {
    var feed = 0f
        private set
    private var wall = 0f
    private var infill = 0f
    private var markedLayers = 0
    private var firstStored = -1
    private var lastStored = -1
    private var previous = -1
    private var count = 0
    private val changes = mutableListOf<ToolTransition>()

    fun layerMarker() { markedLayers++ }

    // One physical layer can span multiple preview layers due to Z hops.
    // A sampled preview must have something visible before offering a shortcut.
    fun storedExtrusion(layer: Int) {
        if (markedLayers != 1) return
        if (firstStored < 0) firstStored = layer
        lastStored = layer
    }

    fun feedrate(mmPerMinute: Float) {
        feed = if (mmPerMinute.isFinite() && mmPerMinute > 0) mmPerMinute / 60f else 0f
    }

    fun extrusion(layer: Int, line: Int, tool: Int, feature: Byte) {
        if (previous != tool) {
            if (previous >= 0) {
                count++
                if (changes.size < 2048) changes += ToolTransition(layer, line, previous, tool)
            }
            previous = tool
        }
        // Z hops create additional preview layers. Only trust explicit slicer layer markers.
        if (markedLayers != 1 || feed <= 0f) return
        when (feature) {
            FeatureType.OUTER_WALL, FeatureType.INNER_WALL -> wall = maxOf(wall, feed)
            FeatureType.SPARSE_INFILL, FeatureType.SOLID_INFILL, FeatureType.BOTTOM_SURFACE ->
                infill = maxOf(infill, feed)
        }
    }

    fun build() = PrintInsights(wall.takeIf { it > 0f }, infill.takeIf { it > 0f }, changes, count,
        if (firstStored < 0) null else firstStored..lastStored)
}
