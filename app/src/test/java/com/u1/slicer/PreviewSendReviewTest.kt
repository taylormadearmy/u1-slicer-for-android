package com.u1.slicer

import com.u1.slicer.SlicerViewModel.SlicerState
import com.u1.slicer.data.ModelInfo
import com.u1.slicer.data.Printer
import com.u1.slicer.data.SliceResult
import com.u1.slicer.printer.BambuProjectDescriptor
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewSendReviewTest {
    private val printer = Printer("one", "Workshop")
    private val result = SlicerState.SliceComplete(
        SliceResult(true, false, "", "plate.gcode", 1, 1f, 1f, 1f)
    )
    private val review = PreviewSendReview(result, null, printer, null)

    @Test fun invalidatesChangedOrReplacedResultEvenAtSamePath() {
        assertTrue(review.references("plate.gcode"))
        assertFalse(review.references("other.gcode"))
        assertFalse(review.references(""))
        assertTrue(review.matches(result, null, printer, false, null))
        assertFalse(review.matches(result, null, printer, true, null))
        assertFalse(review.matches(result.copy(), null, printer, false, null))
        assertFalse(review.matches(SlicerState.Idle, null, printer, false, null))
    }

    @Test fun invalidatesChangedDestinationEvenWithSameNickname() {
        assertFalse(review.matches(result, null, printer.copy(id = "two"), false, null))
        assertFalse(review.matches(result, null, printer.copy(moonrakerUrl = "other"), false, null))
        assertFalse(review.matches(result, null, null, false, null))
    }

    @Test fun embeddedProjectUsesItsOwnPlateInsteadOfLiveSliceFreshness() {
        val loaded = SlicerState.ModelLoaded(ModelInfo("p", "3mf", 1f, 1f, 1f, 1, 1, true))
        val project = BambuProjectDescriptor(File("p.3mf"), "p", 1, "plate_1.gcode")
        val embedded = PreviewSendReview(loaded, null, printer, project)
        assertTrue(embedded.references(""))
        assertFalse(embedded.references("plate.gcode"))
        assertTrue(embedded.matches(loaded, null, printer, true, project.copy()))
        assertFalse(embedded.matches(loaded, null, printer, false, project.copy(selectedPlateId = 2)))
        assertFalse(embedded.matches(loaded, null, printer, false, null))
    }
}
