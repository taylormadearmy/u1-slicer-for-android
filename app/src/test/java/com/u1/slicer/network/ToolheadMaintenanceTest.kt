package com.u1.slicer.network

import com.u1.slicer.data.HostType
import com.u1.slicer.data.MachineKind
import com.u1.slicer.data.Printer
import com.u1.slicer.ui.printer.showToolheadMaintenance
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolheadMaintenanceTest {
    @Test fun standardPollIncludesOptionalCountersWithoutExtraRequestsOrReindexing() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""
                {"result":{"status":{
                  "print_stats":{"state":"printing"},
                  "extruder":{"temperature":202,"target":205,"switch_count":635,
                              "last_maintenance_count":610,"retry_count":3,"error_count":0},
                  "extruder2":{"temperature":30,"target":0},
                  "extruder3":{"switch_count":"4000000000","last_maintenance_count":0}
                }}}
            """.trimIndent()))
            val client = MoonrakerClient().apply { baseUrl = server.url("/").toString() }
            val status = client.getStatus()
            assertEquals(1, server.requestCount)
            val query = server.takeRequest().requestUrl!!
            assertEquals("/printer/objects/query", query.encodedPath)
            assertTrue(query.queryParameterNames.containsAll(listOf("extruder", "extruder1", "extruder2", "extruder3")))
            assertTrue(status.isPrinting)
            assertEquals(listOf(
                ExtruderStatus(0, 202f, 205f, true, ToolheadMaintenance(635, 25, 3, 0)),
                ExtruderStatus(2, 30f, 0f),
                ExtruderStatus(3, 0f, 0f, false, ToolheadMaintenance(4000000000L, 4000000000L, null, null)),
            ), status.extruders)
        }
    }

    @Test fun invalidOrMissingSwitchCountDoesNotCreateMaintenanceData() {
        assertNull(parseToolheadMaintenance(JSONObject().put("retry_count", 42)))
        for (bad in listOf(JSONObject.NULL, true, -1, 8.7, "x", "9223372036854775808")) {
            assertNull(parseToolheadMaintenance(JSONObject().put("switch_count", bad)))
        }
    }

    @Test fun resetsAndMalformedOptionalFieldsDoNotInventCounts() {
        val data = JSONObject("""{"switch_count":0,"last_maintenance_count":10,"retry_count":-1,"error_count":"?"}""")
        assertEquals(ToolheadMaintenance(0, null, null, null), parseToolheadMaintenance(data))
        assertEquals(ToolheadMaintenance(0, 0, null, null),
            parseToolheadMaintenance(data.put("last_maintenance_count", 0)))
    }

    @Test fun visibleOnlyForConnectedU1OverMoonrakerWithCounters() {
        val printer = Printer("u1", "U1")
        val head = ExtruderStatus(1, 0f, 0f, maintenance = ToolheadMaintenance(0, null, null, null))
        val status = PrinterStatus("standby", 0f, extruders = listOf(head))
        assertTrue(showToolheadMaintenance(printer, status))
        assertFalse(showToolheadMaintenance(null, status))
        assertFalse(showToolheadMaintenance(printer.copy(machine = MachineKind.GENERIC_KLIPPER), status))
        assertFalse(showToolheadMaintenance(printer.copy(hostType = HostType.OCTOPRINT), status))
        assertFalse(showToolheadMaintenance(printer, status.copy(state = "disconnected")))
        assertFalse(showToolheadMaintenance(printer, status.copy(extruders = listOf(head.copy(maintenance = null)))))
        assertFalse(showToolheadMaintenance(printer, status.copy(extruders = emptyList())))
    }
}
