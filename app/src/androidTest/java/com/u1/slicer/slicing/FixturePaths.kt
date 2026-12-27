package com.u1.slicer.slicing

import kotlin.math.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Only for the metric, absolute XY and relative E comparison fixtures. */
internal class FixturePaths {
    private var x = 0.0
    private var y = 0.0
    private var relativeE = false
    private val paths = sortedMapOf<String, Totals>()

    class Totals {
        var segments = 0
        var arcs = 0
        var length = 0.0
        var filament = 0.0
    }

    fun accept(command: String, role: String) {
        val op = command.substringBefore(' ')
        when (op) {
            "M83" -> relativeE = true
            "G91", "G20", "M82" -> error("Unsupported fixture mode $op")
            "G0", "G1", "G2", "G3", "G92" -> Unit
            else -> return
        }
        var nx = x
        var ny = y
        var e = 0.0
        var i = 0.0
        var j = 0.0
        for (part in command.split(' ')) {
            when (part.firstOrNull()) {
                'X' -> nx = part.drop(1).toDouble()
                'Y' -> ny = part.drop(1).toDouble()
                'E' -> e = part.drop(1).toDouble()
                'I' -> i = part.drop(1).toDouble()
                'J' -> j = part.drop(1).toDouble()
                'R' -> error("Radius arcs require a separate oracle")
            }
        }
        val arc = op == "G2" || op == "G3"
        if (op != "G92" && e > 0 && (arc || nx != x || ny != y)) {
            check(relativeE)
            val totals = paths.getOrPut(role) { Totals() }
            totals.segments++
            totals.filament += e
            totals.length += if (arc) {
                totals.arcs++
                val radius = hypot(i, j)
                check(radius > 0)
                val delta = atan2(ny - y - j, nx - x - i) - atan2(-j, -i)
                val sweep = if (op == "G2") -delta else delta
                radius * (if (sweep <= 0) sweep + 2 * PI else sweep)
            } else hypot(nx - x, ny - y)
        }
        x = nx
        y = ny
    }

    fun report() = JSONObject().apply {
        for ((role, t) in paths) put(role, JSONObject()
            .put("segments", t.segments).put("arcs", t.arcs)
            .put("xyMm", round(t.length * 100) / 100)
            .put("filamentMm", round(t.filament * 100) / 100))
    }
}

class FixturePathsTest {
    @Test fun ignoresTravelResetsAndUnretractsAndMeasuresBothArcDirections() {
        val p = FixturePaths()
        listOf("M83", "G92 X10 Y10 E1", "G0 X0 Y0", "G1 E-1", "G1 E1",
            "G1 X3 Y4 E.25", "G2 X4 Y3 J-1 E.5", "G3 X3 Y4 I-1 E.75")
            .forEach { p.accept(it, "Wall") }
        val wall = p.report().getJSONObject("Wall")
        assertEquals(3, wall.getInt("segments"))
        assertEquals(2, wall.getInt("arcs"))
        assertEquals(5 + PI, wall.getDouble("xyMm"), 0.005)
        assertEquals(1.5, wall.getDouble("filamentMm"), 0.001)
    }
}
