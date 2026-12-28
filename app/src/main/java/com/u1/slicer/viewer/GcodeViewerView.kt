package com.u1.slicer.viewer

import android.content.Context
import android.view.MotionEvent
import com.u1.slicer.gcode.ParsedGcode
import com.u1.slicer.machine.MachineFamily

class GcodeViewerView(context: Context) : BaseGLViewerView(context) {

    val renderer = GcodeRenderer(context)
    override val camera: Camera get() = renderer.camera

    init {
        setEGLContextClientVersion(3)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun setGcode(gcode: ParsedGcode) {
        renderer.uploads.submit(gcode)
        requestRender()
    }

    fun setBedProfile(
        sizeXmm: Float,
        sizeYmm: Float,
        bedStlAsset: String?,
        machineFamily: MachineFamily,
    ) {
        renderer.pendingBedProfile.set(BedRenderProfile(sizeXmm, sizeYmm, bedStlAsset, machineFamily))
        requestRender()
    }

    fun setExtruderColors(hexColors: List<String>) {
        renderer.pendingExtruderColors.set(hexColors)
        requestRender()
    }

    fun setLayerRange(min: Int, max: Int) {
        renderer.minLayer = min
        renderer.maxLayer = max
        requestRender()
    }

    fun setShowTravel(show: Boolean) {
        renderer.showTravel = show
        requestRender()
    }

    fun setFeatureColorMode(enabled: Boolean) {
        renderer.pendingColorMode.set(enabled)
        requestRender()
    }

    fun setOnContentReady(listener: (() -> Unit)?) {
        renderer.onContentReady = listener
    }

    fun applyCameraState(state: CameraViewState) {
        renderer.preserveRestoredCameraOnSurfaceInit = true
        renderer.preserveCameraOnNextUpload = true
        renderer.camera.restore(state)
        requestRender()
    }
}
