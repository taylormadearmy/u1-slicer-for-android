package com.u1.slicer.aipaint

/** Edits use copy-on-write arrays and trees. Snapshots share the unchanged mesh. */
internal class PaintHistory {
    private val snapshots = ArrayDeque<AiPaintResultState>()
    private var startStroke = true

    fun beginStroke() {
        startStroke = true
    }

    fun record(before: AiPaintResultState, after: AiPaintResultState, stroke: Boolean = false): AiPaintResultState {
        if (!stroke || startStroke) {
            snapshots.addLast(before)
            if (snapshots.size > 50) snapshots.removeFirst()
        }
        startStroke = !stroke
        return after.copy(canUndo = true, hasUnsavedChanges = true)
    }

    fun undo(current: AiPaintResultState): AiPaintResultState? {
        val previous = snapshots.removeLastOrNull() ?: return null
        startStroke = true
        val restored = if (previous.source == current.source) previous else previous.switchedView()
        return restored.copy(
            paintedModelPath = current.paintedModelPath,
            highlightComponentId = null,
            canUndo = snapshots.isNotEmpty(),
        )
    }

    fun applied(state: AiPaintResultState, path: String): AiPaintResultState {
        // Reopening the applied painting can still undo to a prior, now unsaved version.
        for (i in snapshots.indices) snapshots[i] = snapshots[i].copy(hasUnsavedChanges = true)
        startStroke = true
        return state.copy(paintedModelPath = path, hasUnsavedChanges = false)
    }

    fun clear() {
        snapshots.clear()
        startStroke = true
    }
}

internal fun AiPaintResultState.switchedView(): AiPaintResultState {
    val next = alternateTree ?: return this
    return copy(
        tree = next,
        source = alternateSource ?: return this,
        triangleSegments = alternateTriangleSegments ?: return this,
        triangleRegions = buildSwitchedTriangleRegions(next, customSelections, triangleRegions.size),
        alternateTree = tree,
        alternateSource = source,
        alternateTriangleSegments = triangleSegments,
        highlightComponentId = null,
    )
}

internal fun AiPaintResultState.reassignCustomSelection(id: Int, slot: Int): AiPaintResultState? {
    val group = id == CustomSelections.GROUP_ID
    val target = if (group) null else customSelections.find { it.id == id } ?: return null
    val regions = triangleRegions.copyOf()
    // Replay is last-write-wins. Keep the most recently assigned stroke on top
    // when the user changes views, even if a later stroke overlapped it.
    val selected = if (target == null) customSelections else listOf(target)
    if (selected.all { it.slot == slot }) return this
    val updated = selected.map { selection ->
        selection.triangleIds.forEach { if (it in regions.indices) regions[it] = slot.toByte() }
        selection.copy(slot = slot)
    }
    val selections = if (group) updated else customSelections.filterNot { it.id == id } + updated
    return copy(customSelections = selections, triangleRegions = regions)
}
