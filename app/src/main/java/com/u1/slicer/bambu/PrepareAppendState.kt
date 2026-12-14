package com.u1.slicer.bambu

import com.u1.slicer.data.CanonicalFilamentList

/** Refresh the bed-wide display after append; source plate metadata remains in the file cache. */
internal fun prepareInfoAfterAppend(
    previous: ThreeMfInfo,
    nativeState: NativePlateState,
    canonical: CanonicalFilamentList,
): ThreeMfInfo {
    val used = (nativeState.usedExtruders +
        if (previous.hasLayerToolChanges) previous.usedExtruderIndices else emptySet())
        .filter { it > 0 }.toSortedSet()
    val colors = used.mapNotNull { extruder ->
        val index = canonical.paintStateMap[extruder] ?: (extruder - 1)
        canonical.filaments.getOrNull(index)?.color
    }
    return previous.copy(
        // The bed now spans source plates. Their filamentIndices no longer describe it.
        plates = emptyList(),
        detectedColors = colors.ifEmpty { previous.detectedColors },
        detectedExtruderCount = maxOf(previous.detectedExtruderCount, used.maxOrNull() ?: 1),
        usedExtruderIndices = used,
        volumeExtruders = nativeState.objects.flatMap { obj ->
            obj.volumes.map { if (it.extruder > 0) it.extruder else obj.objectExtruder }
        }.filter { it > 0 }.toSet(),
        objectExtruderMap = nativeState.buildObjectExtruderMap(),
        hasPaintData = nativeState.hasPaintData,
    )
}

/** Expand a plate's compact mapping without moving its already assigned filaments. */
internal fun colorMappingAfterAppend(
    previous: ThreeMfInfo,
    current: ThreeMfInfo,
    mapping: List<Int>,
    canonicalSize: Int,
    slotCount: Int,
): List<Int> {
    if (mapping.size == canonicalSize) return mapping
    val oldIndices = previous.usedExtruderIndices.filter { it in 1..canonicalSize }.sorted().map { it - 1 }
    val keys = if (oldIndices.size == mapping.size) oldIndices else mapping.indices.toList()
    val assigned = keys.zip(mapping).toMap().toMutableMap()
    current.usedExtruderIndices.sorted().forEach { extruder ->
        val index = extruder - 1
        if (index in 0 until canonicalSize && index !in assigned) {
            assigned[index] = (0 until slotCount).firstOrNull { it !in assigned.values } ?: 0
        }
    }
    return List(canonicalSize) { assigned[it] ?: 0 }
}
