package com.u1.slicer.gcode

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class U1MachineLimitsTest {
    @Test fun onlyCompleteGeneratedEnvelopeIsCommented() {
        val block = "M201 X20000 Y20000 Z500 E5000\r\nM203 X500 Y500 Z20 E30\r\n" +
            "M204 P20000 R5000 T20000\r\nM205 X9.00 Y9.00 Z3.00 E2.50 ; sets the jerk limits, mm/sec\r\n"
        val file = File.createTempFile("limits", ".gcode")
        try {
            val header = "; PETG · 235°C\r\nM73 P0 R1\r\n"
            val body = "M104 S235\nM109 S235\nM205 X4\n"
            file.writeText(header + block + body)
            repeat(2) { omitU1MarlinLimits(file) }
            assertEquals(header + block.replace("M201 ", ";M201").replace("M203 ", ";M203")
                .replace("M205 ", ";M205") + body, file.readText())
            for (original in listOf(header + body, "PRINT_START\n" + block, block.substringBefore("M205"))) {
                file.writeText(original)
                omitU1MarlinLimits(file)
                assertEquals(original, file.readText())
            }
        } finally {
            file.delete()
        }
    }
}
