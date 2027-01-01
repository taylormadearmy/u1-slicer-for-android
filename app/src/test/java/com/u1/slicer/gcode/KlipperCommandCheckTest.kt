package com.u1.slicer.gcode

import com.u1.slicer.machine.GcodeFlavor
import com.u1.slicer.slice.SlicerTarget
import com.u1.slicer.ui.klipperCompatibilitySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class KlipperCommandCheckTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun previewReportsFirstHitsInFileOrderWithoutChangingTheFileEvenWhenSampled() {
        val text = listOf(
            "; first line", "  m205X2.5", "G1 X1 Y1 E1", "M201 X3000", "M205 X4",
            "N006M486 S-1*4", "\t n34  m203 X500", "M203 Y500", "G1 X3 Y5 E2",
        ).joinToString("\n")
        val file = temp.newFile().apply { writeText(text) }
        val parsed = GcodeParser.parse(file, 270f, 270f, maxMoves = 1)
        assertTrue(parsed.isPreviewSimplified)
        assertEquals(
            listOf(
                KlipperCommandFinding("M205", 2), KlipperCommandFinding("M201", 4),
                KlipperCommandFinding("M486", 6), KlipperCommandFinding("M203", 7),
            ),
            parsed.klipperCommands,
        )
        assertEquals(text, file.readText())
    }

    @Test fun ignoresSimilarCommandsMacroNamesPayloadsCommentsAndMalformedNumbers() {
        val check = KlipperCommandCheck()
        listOf(
            "", " ", "; M201 X5", "\t;M203", "(M205)", "G1 X5 ;M486", "M204 S500", "M2010",
            "M205.1", "M205_CUSTOM", "M205XY", "M117 M203", "NM201", "N12 ; M201", "SET_GCODE_VARIABLE VALUE=M203",
        ).forEachIndexed { i, line -> check.observe(line, 0, i + 1) }
        assertTrue(check.findings().isEmpty())
    }

    @Test fun acceptsBareCommandsCommentsChecksumsAndCompactNegativeArguments() {
        val check = KlipperCommandCheck()
        listOf("M201", "M203;speed", "N4 M205*45", "M486S-1").forEachIndexed { i, line ->
            check.observe(line, 0, i + 1)
        }
        assertEquals(listOf("M201", "M203", "M205", "M486"), check.findings().map { it.command })
    }

    @Test fun summaryRequiresFindingsAndAKlipperProfileAndExcludesBambuAndMarlin() {
        val hits = listOf(KlipperCommandFinding("M205", 12), KlipperCommandFinding("M486", 42))
        val u1 = SlicerTarget.SnapmakerU1
        assertNull(klipperCompatibilitySummary(u1, GcodeFlavor.KLIPPER, emptyList()))
        for (target in SlicerTarget.values()) {
            assertNull(klipperCompatibilitySummary(target, GcodeFlavor.MARLIN, hits))
            assertNull(klipperCompatibilitySummary(target, GcodeFlavor.OTHER, hits))
            val result = klipperCompatibilitySummary(target, GcodeFlavor.KLIPPER, hits)
            if (target in setOf(u1, SlicerTarget.GenericKlipper, SlicerTarget.ElegooCentauriCarbon)) {
                assertEquals("M205 (line 12) · M486 (line 42)", result)
            } else assertNull(result)
        }
    }
}
