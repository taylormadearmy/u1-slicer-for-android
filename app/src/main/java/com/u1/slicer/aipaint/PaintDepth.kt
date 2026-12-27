package com.u1.slicer.aipaint

import com.u1.slicer.slice.SlicerTarget

/** Missing keys inherit the process profile. Smart Paint stores zero for surface-only. */
data class PaintDepth(val top: Int? = null, val bottom: Int? = null) {
    fun effective(process: PaintDepth = PaintDepth()) = Pair(
        (top ?: process.top ?: 4).coerceAtLeast(1),
        (bottom ?: process.bottom ?: 3).coerceAtLeast(1),
    )

    fun change(layers: Int, editTop: Boolean, linked: Boolean): PaintDepth {
        require(layers >= 1)
        return if (linked) PaintDepth(layers, layers)
        else if (editTop) copy(top = layers) else copy(bottom = layers)
    }

    fun settings() = buildMap {
        top?.let { put(TOP, it.toString()) }
        bottom?.let { put(BOTTOM, it.toString()) }
    }

    companion object {
        const val TOP = "top_color_penetration_layers"
        const val BOTTOM = "bottom_color_penetration_layers"

        fun supported(target: SlicerTarget, version: String) =
            target == SlicerTarget.SnapmakerU1 && (version.startsWith("Snapmaker Orca 2.4.3 (") ||
                version.startsWith("Mainline Orca 2.5.4 ("))

        fun read(settings: Map<String, Any>?): PaintDepth {
            fun layers(key: String) = settings?.get(key)?.toString()?.trim()?.toIntOrNull()?.takeIf { it >= 0 }
            return PaintDepth(layers(TOP), layers(BOTTOM))
        }
    }
}
