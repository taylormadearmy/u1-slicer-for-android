package com.u1.slicer.gcode

import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Klipper's virtual SD position counts bytes, including UTF-8 comments and CRLF. */
internal class LivePrintPreview(
    val gcode: ParsedGcode,
    private val layerOffsets: IntArray,
    private val changeOffsets: IntArray,
    private val timeMarks: List<TimeMark>,
) {
    fun layerAt(position: Long): Int? {
        val index = layerOffsets.binarySearch(position.toInt())
        return (if (index >= 0) index else -index - 2).takeIf { it >= 0 }
    }

    fun nextChange(position: Long): ToolTransition? {
        val index = changeOffsets.binarySearch(position.toInt())
        return gcode.insights?.transitions?.getOrNull(if (index >= 0) index else -index - 1)
    }

    /** Difference between normal-mode M73 R estimates, never byte speed. */
    fun minutesUntilChange(position: Long): Int? {
        val index = changeOffsets.binarySearch(position.toInt())
        val next = changeOffsets.getOrNull(if (index >= 0) index else -index - 1) ?: return null
        fun remaining(offset: Int): Int? {
            val i = timeMarks.binarySearchBy(offset) { it.offset }
            return timeMarks.getOrNull(if (i >= 0) i else -i - 2)?.minutes
        }
        val now = remaining(position.toInt()) ?: return null
        val then = remaining(next) ?: return null
        return (now - then).takeIf { it > 0 }
    }
}

internal data class TimeMark(val offset: Int, val minutes: Int)

private val remainingMinutes = Regex("""\sR(\d{1,6})(?=\s|$)""")

internal suspend fun parseLivePrint(file: File, width: Float, depth: Float): LivePrintPreview {
    val context = currentCoroutineContext()
    // Only the index exists during parsing. Discard it after retaining one offset
    // per non-empty layer and tool transition. Bound input before readLine().
    val starts = IntArray(minOf(4_000_000L, file.length() + 1).toInt())
    var lines = 1
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        var cursor = 0
        var previousCR = false
        while (true) {
            context.ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            for (i in 0 until n) {
                cursor++
                val byte = buffer[i].toInt()
                if (byte == 10 && previousCR) {
                    starts[lines - 1] = cursor
                } else if (byte == 10 || byte == 13) {
                    require(lines < starts.size)
                    starts[lines++] = cursor
                } else {
                    require(byte != 0 && cursor - starts[lines - 1] <= 65536)
                }
                previousCR = byte == 13
            }
        }
    }
    val marks = mutableListOf<TimeMark>()
    var validTimeline = true
    val parsed = GcodeParser.parse(file, width, depth, maxMoves = 150_000, maxLayers = 20_000,
        liveExtrusionsOnly = true,
        checkActive = { context.ensureActive() },
        onTimeEstimate = { line, command ->
            val minutes = remainingMinutes.find(command.substringBefore(';'))?.groupValues?.get(1)?.toInt()
            if (validTimeline && minutes != null && marks.lastOrNull()?.minutes != minutes) {
                if (marks.size >= 10_000 || minutes > (marks.lastOrNull()?.minutes ?: Int.MAX_VALUE)) {
                    validTimeline = false
                    marks.clear()
                } else marks += TimeMark(starts[line - 1], minutes)
            }
        })
    val visible = parsed.layers.filter { layer -> layer.moves.any { it.type == MoveType.EXTRUDE } }
    require(visible.isNotEmpty())
    val changes = parsed.insights?.transitions.orEmpty()
    return LivePrintPreview(
        parsed.copy(layers = visible),
        IntArray(visible.size) { starts[visible[it].moves.first().lineNumber - 1] },
        IntArray(changes.size) { starts[changes[it].line - 1] },
        marks,
    )
}
