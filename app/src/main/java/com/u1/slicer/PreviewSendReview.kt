package com.u1.slicer

import com.u1.slicer.SlicerViewModel.SlicerState
import com.u1.slicer.data.Printer
import com.u1.slicer.printer.BambuProjectDescriptor
import com.u1.slicer.slice.SliceArtifact

/** Capture the reviewed result by identity. A later slice may reuse the same output path. */
internal class PreviewSendReview(
    private val state: SlicerState,
    private val artifact: SliceArtifact?,
    private val printer: Printer?,
    val embedded: BambuProjectDescriptor?,
) {
    fun references(path: String): Boolean = when (state) {
        is SlicerState.SliceComplete -> path.isNotBlank() && path == state.result.gcodePath
        is SlicerState.ModelLoaded -> path.isBlank() && embedded != null
        else -> false
    }

    fun matches(
        current: SlicerState,
        output: SliceArtifact?,
        destination: Printer?,
        stale: Boolean,
        project: BambuProjectDescriptor?,
    ): Boolean {
        if (printer == null || printer != destination || state !== current) return false
        return when (state) {
            is SlicerState.SliceComplete -> !stale && embedded == null && artifact === output
            is SlicerState.ModelLoaded -> embedded != null && embedded == project
            else -> false
        }
    }
}
