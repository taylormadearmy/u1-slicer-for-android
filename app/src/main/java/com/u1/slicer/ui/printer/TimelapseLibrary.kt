package com.u1.slicer.ui.printer

import com.u1.slicer.network.TimelapseClip

internal enum class TimelapseSort(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    LARGEST("Largest first"),
    NAME("Name A–Z"),
}

internal data class TimelapseLibrary(
    val clips: List<TimelapseClip>,
    val knownBytes: Long,
    val hasUnknownSizes: Boolean,
)

/** Search the relative path, including folders. Unknown dates and sizes always sort last. */
internal fun timelapseLibrary(
    clips: List<TimelapseClip>,
    query: String,
    sort: TimelapseSort,
): TimelapseLibrary {
    val needle = query.trim()
    val byName = compareBy<TimelapseClip, String>(String.CASE_INSENSITIVE_ORDER) { it.filename }
        .thenBy { it.path }
    val comparator = when (sort) {
        TimelapseSort.NEWEST -> compareByDescending<TimelapseClip> { it.modifiedSeconds }.then(byName)
        TimelapseSort.OLDEST -> compareBy<TimelapseClip> { it.modifiedSeconds.takeIf { date -> date > 0 } ?: Long.MAX_VALUE }
            .then(byName)
        TimelapseSort.LARGEST -> compareByDescending<TimelapseClip> { it.bytes }.then(byName)
        TimelapseSort.NAME -> byName
    }
    val matching = clips.filter { it.path.contains(needle, ignoreCase = true) }.sortedWith(comparator)
    var bytes = 0L
    var unknown = false
    for (clip in matching) {
        if (clip.bytes == null || clip.bytes > Long.MAX_VALUE - bytes) unknown = true
        else bytes += clip.bytes
    }
    return TimelapseLibrary(matching, bytes, unknown)
}
