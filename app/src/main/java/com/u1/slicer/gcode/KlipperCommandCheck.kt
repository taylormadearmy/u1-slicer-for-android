package com.u1.slicer.gcode

/** First executable occurrence of a Marlin command that may require a Klipper macro. */
data class KlipperCommandFinding(val command: String, val line: Int)

/** Bounded side calculation in the existing preview scan. Do not inspect comments or macro payloads. */
internal class KlipperCommandCheck {
    private val hits = linkedMapOf<String, Int>()

    fun observe(line: String, start: Int, lineNumber: Int) {
        if (hits.size == 4) return
        var i = start
        while (i < line.length && line[i].isWhitespace()) i++
        if (i < line.length && (line[i] == 'N' || line[i] == 'n')) {
            i++
            val numberStart = i
            while (i < line.length && line[i] in '0'..'9') i++
            if (i == numberStart) return
            while (i < line.length && line[i].isWhitespace()) i++
        }
        if (i + 4 > line.length || (line[i] != 'M' && line[i] != 'm')) return
        val command = when {
            line.startsWith("201", i + 1) -> "M201"
            line.startsWith("203", i + 1) -> "M203"
            line.startsWith("205", i + 1) -> "M205"
            line.startsWith("486", i + 1) -> "M486"
            else -> return
        }
        i += 4
        if (i < line.length) {
            val next = line[i]
            // Accept compact arguments (M205X5), but exclude M2050 and named macros.
            val compact = next.isLetter() && i + 1 < line.length && line[i + 1] in "+-.0123456789"
            if (!compact && !next.isWhitespace() && next !in ";(*") return
        }
        if (command !in hits) hits[command] = lineNumber
    }

    fun findings(): List<KlipperCommandFinding> = hits.map { (command, line) ->
        KlipperCommandFinding(command, line)
    }
}
