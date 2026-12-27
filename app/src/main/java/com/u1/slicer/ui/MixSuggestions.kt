package com.u1.slicer.ui

import com.u1.slicer.data.ExtruderPreset
import com.u1.slicer.data.MixedFilamentRow

/** Slot numbers in recipes are one-based. Do not invent colours for unconfigured tools. */
internal fun suggestedMixPairs(
    presets: List<ExtruderPreset>,
    existing: List<MixedFilamentRow>,
): List<List<Int>> {
    val slots = presets.distinctBy { it.index }.filter {
        it.index in 0..3 && it.color.isNotBlank() && it.materialType.isNotBlank() &&
            !it.materialType.trim().equals("Empty", ignoreCase = true)
    }.sortedBy { it.index }
    val saved = existing.filter { it.weights == listOf(50, 50) }.map { it.components.sorted() }.toSet()
    return buildList {
        for ((index, first) in slots.withIndex()) {
            for (second in slots.drop(index + 1)) {
                if (!first.materialType.trim().equals(second.materialType.trim(), ignoreCase = true)) continue
                if (first.color.equals(second.color, ignoreCase = true)) continue
                val pair = listOf(first.index + 1, second.index + 1)
                if (pair !in saved) add(pair)
            }
        }
    }
}
