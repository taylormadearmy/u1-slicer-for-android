package com.u1.slicer.ui

import com.u1.slicer.gcode.GcodeParser
import com.u1.slicer.slice.alignSingleNozzleFilamentUsage
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FilamentSupplyTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun summaryOnlyReportsValidChecksAndWarnsAboutInvalidEntriesAndExactWeights() {
        val needs = mapOf(1 to BigDecimal("50"), 3 to BigDecimal("100"))
        assertNull(filamentSupplySummary(needs, mapOf(0 to "8", 1 to "")))
        assertEquals(FilamentSupplySummary("0 of 2 checked · 1 invalid", true),
            filamentSupplySummary(needs, mapOf(3 to "oops")))
        assertEquals(FilamentSupplySummary("1 of 2 checked · 1 short · 1 invalid", true),
            filamentSupplySummary(needs, mapOf(1 to "20", 3 to "-1")))
        assertEquals(FilamentSupplySummary("2 of 2 checked · 0 short · 1 with no margin", true),
            filamentSupplySummary(needs, mapOf(1 to "50", 3 to "150")))
        assertEquals(FilamentSupplySummary("2 of 2 checked · 0 short", false),
            filamentSupplySummary(needs, mapOf(1 to "51", 3 to "150")))
    }

    @Test fun pricePerKgUsesRequiredGramsAndPreservesSparseSpoolIds() {
        val needs = mapOf(1 to BigDecimal("250"), 3 to BigDecimal("100"))
        val costs = filamentCosts(needs, mapOf(0 to "99", 1 to " 21,50 ", 3 to "0"))
        assertEquals(setOf(1, 3), costs.keys)
        assertEquals("5.38", displayFilamentCost(costs.getValue(1)))
        assertEquals("0.00", displayFilamentCost(costs.getValue(3)))
        assertEquals("Estimated filament cost 5.38", filamentCostSummary(costs, needs.size))
    }

    @Test fun unpricedAndInvalidRowsNeverCountAsFree() {
        val needs = mapOf(1 to BigDecimal("50"), 3 to BigDecimal("200"))
        assertNull(filamentCostSummary(filamentCosts(needs, emptyMap()), needs.size))
        for (price in listOf("", " ", "-1", "NaN", "5.789", "Infinity", "£10", "2e4", "2,000")) {
            val costs = filamentCosts(needs, mapOf(1 to "20", 3 to price))
            assertEquals(mapOf(1 to BigDecimal("1.000")), costs)
            assertEquals("Partial filament cost 1.00 · 1 of 2 priced", filamentCostSummary(costs, needs.size))
        }
    }

    @Test fun sumBeforeRoundingAndDistinguishSmallNonzeroAmountsFromFree() {
        val needs = mapOf(0 to BigDecimal("0.20"), 1 to BigDecimal("0.20"))
        val costs = filamentCosts(needs, mapOf(0 to "20", 1 to "20"))
        assertEquals("<0.01", displayFilamentCost(costs.getValue(0)))
        assertEquals("Estimated filament cost 0.01", filamentCostSummary(costs, needs.size))
    }

    private fun parse(body: String, pauses: Boolean = false) = GcodeParser.parse(
        temp.newFile().apply { writeText(body) }, 270f, 270f, colorSegmentsByPausePrint = pauses,
    )

    @Test fun sparseFooterIdentitiesSurviveAndReportedWeightsWinOverTotalAndLengthAssumptions() {
        val parsed = parse("""
            ; filament used [g] = 0, 12.42, 0, 1.07
            ; total filament used [g] = 13.49
            ; filament used [mm] = 0, 5000, 0.00, 500
        """.trimIndent())
        assertEquals(listOf(0f, 12.42f, 0f, 1.07f), parsed.perExtruderFilamentGrams)
        assertEquals(
            mapOf(1 to BigDecimal("12.42"), 3 to BigDecimal("1.07")),
            filamentNeeds(parsed.perExtruderFilamentMm, parsed.perExtruderFilamentGrams, 14f),
        )
    }

    @Test fun missingMalformedOrMisalignedFooterDoesNotGuessWhichSpoolWasUsed() {
        for (weights in listOf("0, 2", "0, 1, 2", "0, -2, 0", "0, x, 2", "0, NaN, 0", "0, 1e99, 0", "0, 0, 0")) {
            val parsed = parse("; filament used [mm] = 0, 100, 0\n; filament used [g] = $weights\n")
            assertTrue(weights, parsed.perExtruderFilamentGrams.isEmpty())
        }
        assertTrue(parse("; filament used [g] = 10\n").perExtruderFilamentGrams.isEmpty())
        assertTrue(parse("; filament used [mm] = 100\n; filament used [g] = 10", true).perExtruderFilamentGrams.isEmpty())
    }

    @Test fun invalidLengthNeverShiftsASpoolIntoAnEarlierRow() {
        for (bad in listOf("bad", "", "-1", "NaN", "Infinity")) {
            val parsed = parse("T2\nG1 X1 E1\n; filament used [mm] = 0, $bad, 100\n; filament used [g] = 0, 0, 2")
            assertFalse(parsed.hasFilamentFooterOrder)
            assertTrue(parsed.perExtruderFilamentGrams.isEmpty())
            assertEquals(listOf(1f), parsed.perExtruderFilamentMm)
        }
        assertTrue(parse("; filament used [mm] = 0, 0, 100").hasFilamentFooterOrder)
    }

    @Test fun remappedSingleNozzleUsesSourceFilamentNumber() {
        val parsed = parse("; filament used [mm] = 1800\n; filament used [g] = 6.23")
        val lengths = alignSingleNozzleFilamentUsage(parsed.perExtruderFilamentMm, 2, 4)
        val grams = alignSingleNozzleFilamentUsage(parsed.perExtruderFilamentGrams, 2, 4)
        assertEquals(mapOf(2 to BigDecimal("6.23")), filamentNeeds(lengths, grams, 6.23f))
    }

    @Test fun totalOnlyUsedForOneActiveRowAndRoundedUpToTheNextHundredth() {
        assertEquals(mapOf(2 to BigDecimal("8.16")), filamentNeeds(listOf(0f, 0f, 1f), emptyList(), 8.151f))
        assertTrue(filamentNeeds(listOf(2f, 3f), emptyList(), 42f).isEmpty())
        assertTrue(filamentNeeds(listOf(0f), emptyList(), 42f).isEmpty())
        assertTrue(filamentNeeds(listOf(10f), emptyList(), Float.POSITIVE_INFINITY).isEmpty())
        assertTrue(filamentNeeds(listOf(Float.NaN), listOf(5f), 42f).isEmpty())
        assertTrue(filamentNeeds(listOf(2f, 0f), listOf(0f, 3f), 42f).isEmpty())
    }

    @Test fun compareGramsExactlyIncludingDecimalCommaAndZero() {
        val required = BigDecimal("12.20")
        assertEquals(BigDecimal("-12.20"), filamentMargin("0", required))
        assertEquals(BigDecimal("0.00"), filamentMargin("12,2", required))
        assertEquals(BigDecimal("1.80"), filamentMargin(" 14 ", required))
        assertEquals(BigDecimal("-0.01"), filamentMargin("12.19", required))
        assertEquals(BigDecimal("-11.70"), filamentMargin(".5", required))
        listOf("", " ", "1,000", "10g", "-0.01", "1.2.3", "1e3", "NaN", "10.", "Infinity", "10000000").forEach {
            assertNull(it, filamentMargin(it, required))
        }
    }
}
