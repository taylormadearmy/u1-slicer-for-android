package com.u1.slicer.network

import com.u1.slicer.data.HostType
import com.u1.slicer.data.Printer
import com.u1.slicer.ui.printer.historyDuration
import com.u1.slicer.ui.printer.historyFilament
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

class MoonrakerHistoryTest {
    private fun MockWebServer.printer() =
        Printer("u1", "Studio", moonrakerUrl = url("/prefix/").toString(), apiKey = " secret ")

    @Test fun readsOnlyHistoryAndDiscardsPrivateMetadata() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":{"count":2,"jobs":[
                {"filename":"private/customer.gcode","status":"completed","user":"private",
                 "metadata":{"note":"private","layer_count":45,"estimated_time":75.5},
                 "start_time":1615764496.5,"end_time":1615764573.5,"print_duration":63.5,
                 "total_duration":77,"filament_used":1824.25},
                {"filename":"private\\part.gcode","status":"cancelled","filament_used":0}
            ]}}"""))
            server.enqueue(MockResponse().setBody("""{"result":{"job_totals":{
                "total_jobs":9,"total_print_time":11348.79,"total_filament_used":11615.7,
                "longest_print":4834,"total_time":13000}}}"""))
            val result = loadPrinterHistory(server.printer())
            assertEquals(listOf(
                PrinterJob("customer.gcode", "Completed", 1615764496500, 63, 1824.25,
                    1615764573500, 77, 75, 45),
                PrinterJob("part.gcode", "Cancelled", null, null, 0.0)
            ), result.recent)
            assertEquals(PrinterTotals(9, 11348, 11615.7, 4834), result.totals)
            assertEquals(2, server.requestCount)
            for (endpoint in listOf("list?limit=20&order=desc", "totals")) {
                val request = server.takeRequest()
                assertEquals("/prefix/server/history/$endpoint", request.path)
                assertEquals("GET", request.method)
                assertEquals("secret", request.getHeader("X-Api-Key"))
            }
        }
    }

    @Test fun filtersBasenamesAndCountsOnlyKnownFinishedJobs() {
        val ok = PrinterJob("Widget.gcode", "Completed", null, 42, 300.0)
        val failed = ok.copy(filename = "widget-old.gcode", outcome = "Failed", printSeconds = 5)
        val active = ok.copy(outcome = "In progress", printSeconds = null)
        val unknown = ok.copy(filename = "other.gcode", outcome = "Unknown status", filamentMm = null)
        val history = PrinterHistory(listOf(ok, failed, active, unknown), PrinterTotals(400, 70000, 40000.0, 500))
        val all = history.selectJobs("", null)
        assertEquals(2, all.finished)
        assertEquals(1, all.completed)
        assertNull(all.printSeconds)
        assertNull(all.filamentMm)
        assertEquals(HistorySelection(listOf(ok, failed, active), 1, 2, null, 900.0),
            history.selectJobs(" WIDGET ", null))
        assertEquals(HistorySelection(listOf(failed), 0, 1, 5, 300.0),
            history.selectJobs("widget", "Failed"))
        assertEquals(HistorySelection(emptyList(), 0, 0, null, null), history.selectJobs("old", "Completed"))
        val huge = PrinterHistory(listOf(ok, ok.copy(printSeconds = Long.MAX_VALUE)), null)
        assertNull(huge.selectJobs("", null).printSeconds)
    }

    @Test fun ignoresContradictoryAndUnavailableDetails() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":{"jobs":[
                {"filename":"x","status":"error","start_time":500,"end_time":400,
                 "print_duration":10,"total_duration":8,"metadata":{"layer_count":1.2,"estimated_time":-1}},
                {"filename":"y","status":"in_progress","end_time":700,"metadata":{"layer_count":0}}
            ]}}"""))
            server.enqueue(MockResponse().setResponseCode(404))
            assertEquals(listOf(
                PrinterJob("x", "Failed", 500000, 10, null),
                PrinterJob("y", "In progress", null, null, null),
            ), loadPrinterHistory(server.printer()).recent)
        }
    }

    @Test fun skipsMalformedEntriesAndDoesNotInventMeasurements() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":{"jobs":[null,{},{"filename":"dir/"},
                {"filename":"x.gcode","status":"private","print_duration":-1,"filament_used":"NaN","start_time":-4}
            ]}}"""))
            server.enqueue(MockResponse().setBody("""{"result":{"job_totals":{
                "total_jobs":1.5,"total_print_time":0,"total_filament_used":-1}}}"""))
            val result = loadPrinterHistory(server.printer())
            assertEquals(PrinterJob("x.gcode", "Unknown status", null, null, null), result.recent.single())
            assertEquals(PrinterTotals(null, 0, null, null), result.totals)
        }
    }

    @Test fun enforcesLimitAndSupportsPrintersWithoutTotals() = runTest {
        MockWebServer().use { server ->
            val jobs = (1..40).joinToString { """{"filename":"$it.gcode","status":"in_progress"}""" }
            server.enqueue(MockResponse().setBody("""{"result":{"jobs":[$jobs]}}"""))
            server.enqueue(MockResponse().setResponseCode(404))
            val history = loadPrinterHistory(server.printer())
            assertEquals(20, history.recent.size)
            assertEquals("20.gcode", history.recent.last().filename)
            assertEquals("In progress", history.recent.first().outcome)
            assertNull(history.totals)
        }
    }

    @Test fun distinguishesEmptyFromUnavailableAndDoesNotExposeServerErrors() = runTest {
        MockWebServer().use { server ->
            for ((code, message) in listOf(401 to "API key", 403 to "API key", 404 to "unavailable")) {
                server.enqueue(MockResponse().setResponseCode(code).setBody("private"))
                val error = runCatching { loadPrinterHistory(server.printer()) }.exceptionOrNull()
                assertTrue(error is HistoryUnavailable)
                assertTrue(error!!.message!!.contains(message))
                assertFalse(error.message!!.contains("private"))
            }
            server.enqueue(MockResponse().setBody("""{"result":{"jobs":[]}}"""))
            server.enqueue(MockResponse().setBody("""{"result":{"job_totals":{}}}"""))
            assertEquals(PrinterHistory(emptyList(), null), loadPrinterHistory(server.printer()))
        }
    }

    @Test fun refusesRedirectsAndOversizedResponses() = runTest {
        MockWebServer().use { server ->
            MockWebServer().use { other ->
                other.enqueue(MockResponse().setResponseCode(404))
                server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/")))
                assertTrue(runCatching { loadPrinterHistory(server.printer()) }.exceptionOrNull() is IOException)
                assertEquals(0, other.requestCount)
                server.enqueue(MockResponse().setChunkedBody("x".repeat(2097153), 8192))
                assertTrue(runCatching { loadPrinterHistory(server.printer()) }.exceptionOrNull() is HistoryUnavailable)
            }
        }
    }

    @Test fun rejectsOtherTransportsAndAmbiguousAddressesBeforeSendingCredentials() = runTest {
        MockWebServer().use { server ->
            val printer = server.printer()
            server.enqueue(MockResponse().setResponseCode(404))
            for (invalid in listOf(
                printer.copy(hostType = HostType.OCTOPRINT),
                printer.copy(moonrakerUrl = ""),
                printer.copy(moonrakerUrl = printer.moonrakerUrl + "?private=yes"),
                printer.copy(moonrakerUrl = printer.moonrakerUrl + "#private"),
            )) {
                assertTrue(runCatching { loadPrinterHistory(invalid) }.exceptionOrNull() is IllegalArgumentException)
            }
            assertEquals(0, server.requestCount)
        }
    }

    @Test fun cancellingOptionalTotalsDoesNotPublishHistory() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":{"jobs":[]}}"""))
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            var published = false
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                loadPrinterHistory(server.printer())
                published = true
            }
            withContext(Dispatchers.IO) {
                repeat(2) { assertNotNull(server.takeRequest(5, TimeUnit.SECONDS)) }
            }
            job.cancelAndJoin()
            assertFalse(published)
        }
    }

    @Test fun formatsPrintTimeAndFilamentUnits() {
        assertEquals("0s", historyDuration(0))
        assertEquals("1m 3s", historyDuration(63))
        assertEquals("25h 7m", historyDuration(90420))
        assertEquals("%.1f mm".format(12.3), historyFilament(12.3))
        assertEquals("%.2f m".format(1.0), historyFilament(1000.0))
        assertEquals("%.2f m".format(2.25), historyFilament(2250.0))
    }
}
