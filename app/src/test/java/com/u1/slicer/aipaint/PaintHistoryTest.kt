package com.u1.slicer.aipaint

import org.junit.Assert.*
import org.junit.Test

class PaintHistoryTest {
    private val history = PaintHistory()
    private val leaf = AiRegionNode(
        region = AiRegion(0, "Body", "#ffffff"),
        nodeSource = SegmentationSource.VOLUME,
        triangleIds = intArrayOf(0, 1),
    )
    private val initial = AiPaintResultState(
        tree = listOf(leaf),
        source = SegmentationSource.VOLUME,
        paintedModelPath = "old.3mf",
        sourceModelPath = "source.3mf",
        triangleRegions = byteArrayOf(0, 0),
        alternateTree = listOf(leaf.copy(region = leaf.region.copy(slot = 2))),
        alternateSource = SegmentationSource.TOPOLOGY,
        alternateTriangleSegments = intArrayOf(0, 0),
    )
    private val stroke = CustomSelection(CustomSelections.GROUP_ID + 1, 4, intArrayOf(1))

    @Test fun emptyStrokeDoesNotDirtyOrConsumeUndo() {
        history.beginStroke()
        assertNull(history.undo(initial))
        assertFalse(initial.hasUnsavedChanges)
        val singleView = initial.copy(alternateTree = null)
        assertSame(singleView, singleView.switchedView())
    }

    @Test fun oneUndoRemovesAllStrokeSamplesEvenAfterChangingView() {
        history.beginStroke()
        val first = history.record(initial, initial.copy(
            customSelections = listOf(stroke), triangleRegions = byteArrayOf(0, 4),
        ), stroke = true)
        val second = history.record(first, first.copy(
            customSelections = listOf(stroke, stroke.copy(id = stroke.id + 1, triangleIds = intArrayOf(0))),
            triangleRegions = byteArrayOf(4, 4),
        ), stroke = true).switchedView()
        assertTrue(second.hasUnsavedChanges)
        assertArrayEquals(byteArrayOf(4, 4), second.triangleRegions)
        val undone = history.undo(second)!!
        assertEquals(SegmentationSource.TOPOLOGY, undone.source)
        assertArrayEquals(byteArrayOf(2, 2), undone.triangleRegions)
        assertTrue(undone.customSelections.isEmpty())
        assertFalse(undone.hasUnsavedChanges)
        assertFalse(undone.canUndo)
        assertArrayEquals(byteArrayOf(0, 0), undone.switchedView().triangleRegions)
    }

    @Test fun applyMarksCleanAndUndoRestoresTreeWithoutLosingAppliedPath() {
        val assigned = history.record(initial, initial.copy(
            tree = listOf(leaf.copy(region = leaf.region.copy(slot = 3))),
            triangleRegions = byteArrayOf(3, 3),
        ))
        assertTrue(assigned.hasUnsavedChanges)
        val saved = history.applied(assigned, "new.3mf")
        assertFalse(saved.hasUnsavedChanges)
        assertTrue(saved.canUndo)
        val restored = history.undo(saved)!!
        assertEquals("new.3mf", restored.paintedModelPath)
        assertEquals(0, restored.tree.single().region.slot)
        assertArrayEquals(initial.triangleRegions, restored.triangleRegions)
        assertTrue(restored.hasUnsavedChanges)
        assertFalse(restored.canUndo)
    }

    @Test fun boundedHistoryAndNewSessionHaveIndependentDirtyState() {
        var state = initial
        repeat(51) { state = history.record(state, state.copy()) }
        repeat(50) { state = history.undo(state)!! }
        assertTrue(state.hasUnsavedChanges)
        assertFalse(state.canUndo)
        history.record(state, state.copy())
        history.clear()
        assertNull(history.undo(initial))
    }

    @Test fun customAssignmentsStaySeparateFromModelAndSurviveViewChanges() {
        val painted = initial.copy(customSelections = listOf(stroke), triangleRegions = byteArrayOf(0, 4))
        assertSame(painted, painted.reassignCustomSelection(stroke.id, stroke.slot))
        val overlap = painted.copy(customSelections = listOf(stroke, stroke.copy(id = stroke.id + 1, slot = 3)))
        assertArrayEquals(byteArrayOf(2, 1), overlap.reassignCustomSelection(stroke.id, 1)!!.switchedView().triangleRegions)
        assertNull(painted.reassignCustomSelection(0, 1))
        assertNull(painted.reassignCustomSelection(-1, 1))
        val edited = painted.reassignCustomSelection(stroke.id, 1)!!
        assertArrayEquals(byteArrayOf(0, 1), edited.triangleRegions)
        assertArrayEquals(byteArrayOf(2, 1), edited.switchedView().triangleRegions)
        assertEquals(3, edited.reassignCustomSelection(CustomSelections.GROUP_ID, 3)!!.customSelections.single().slot)
        assertArrayEquals(byteArrayOf(0, 4), painted.triangleRegions)
    }
}
