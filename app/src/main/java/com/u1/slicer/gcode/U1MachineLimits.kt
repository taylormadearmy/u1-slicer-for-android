package com.u1.slicer.gcode

import java.io.File
import java.io.RandomAccessFile

// Orca's raw-model fallback uses Marlin to retain M104/M109. Recognise only its
// complete machine envelope, before user start G-code. Klipper handles M204.
private val marlinEnvelope = Regex(
    """(?m)^M201 X\d+ Y\d+ Z\d+ E\d+\r?\n""" +
        """M203 X\d+ Y\d+ Z\d+ E\d+\r?\n""" +
        """M204 P\d+ R\d+ T\d+\r?\n""" +
        """M205 X[\d.]+ Y[\d.]+ Z[\d.]+ E[\d.]+ ; sets the jerk limits, mm/sec\r?$"""
)

internal fun omitU1MarlinLimits(file: File) {
    RandomAccessFile(file, "rw").use { output ->
        val bytes = ByteArray(minOf(output.length(), 65536L).toInt())
        output.readFully(bytes)
        // Single-byte decoding preserves byte offsets even with UTF-8 comments.
        val head = bytes.toString(Charsets.ISO_8859_1)
        val block = marlinEnvelope.find(head) ?: return
        // Orca may insert progress and object declarations before the limits.
        val prefix = head.take(block.range.first)
        if (prefix.lineSequence().any { line ->
                val code = line.substringBefore(';').trim()
                code.isNotEmpty() && code.substringBefore(' ') !in setOf("M73", "EXCLUDE_OBJECT_DEFINE")
            }) return
        // Keep line numbers, byte offsets and all other commands intact.
        for (code in listOf("M201", "M203", "M205")) {
            output.seek((block.range.first + block.value.indexOf(code)).toLong())
            output.writeBytes(";$code")
        }
    }
}
