package com.u1.slicer.network

import com.u1.slicer.data.HostType
import com.u1.slicer.data.Printer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.TimeUnit

class MoonrakerPrintFileTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun virtualSdByteCountersAreOptionalExactAndBounded() = runTest {
        MockWebServer().use { server ->
            val client = MoonrakerClient().apply { baseUrl = server.url("/").toString() }
            suspend fun status(sd: String): PrinterStatus {
                server.enqueue(MockResponse().setBody("""
                    {"result":{"status":{"print_stats":{"state":"printing","progress":0.5},"virtual_sdcard":$sd}}}
                """.trimIndent()))
                return client.getStatus()
            }
            val active = status("""{"file_size":"4000000001","file_position":3000000000,"progress":0.75}""")
            assertEquals(4000000001L, active.fileSize)
            assertEquals(3000000000L, active.filePosition)
            assertEquals(0.75f, active.progress, 0.0001f)
            val start = status("""{"file_size":100,"file_position":0}""")
            assertEquals(0L, start.filePosition)
            assertEquals(0.5f, start.progress, 0.0001f)
            assertNull(status("""{"file_size":1,"file_position":2}""").filePosition)
            assertNull(status("""{"file_size":1,"file_position":0.4}""").filePosition)
            for (sd in listOf("null", "{}", """{"file_size":0,"file_position":-1}""")) {
                val unknown = status(sd)
                assertNull(unknown.fileSize)
                assertNull(unknown.filePosition)
            }
        }
    }

    @Test
    fun liveGcodeUsesReadOnlyAuthenticatedRequestAndUniqueLocalFiles() = runTest {
        MockWebServer().use { server ->
            val printer = Printer("id", "U1", moonrakerUrl = server.url("/prefix").toString(), apiKey = "test")
            val filename = "parts/Plate 50% + #?é.GCODE"
            val source = "; layer\nG1 X3 Y2\n"
            val files = List(2) {
                server.enqueue(MockResponse().setChunkedBody(source, 4))
                downloadPrintFile(printer, filename, temp.root, source.length.toLong())
            }
            assertNotEquals(files[0], files[1])
            files.forEach {
                assertEquals(source, it.readText())
                assertEquals(temp.root, it.parentFile)
                assertTrue(it.delete())
                val request = server.takeRequest()
                assertEquals("GET", request.method)
                assertEquals("test", request.getHeader("X-Api-Key"))
                assertEquals(listOf("prefix", "server", "files", "gcodes", "parts", filename.substringAfter('/')),
                    request.requestUrl!!.pathSegments)
                assertNull(request.requestUrl!!.query)
            }
        }
    }

    @Test
    fun invalidSizeHostAndFilePathsAreRejectedBeforeContactingPrinter() = runTest {
        MockWebServer().use { server ->
            val printer = Printer("id", "U1", moonrakerUrl = server.url("/").toString())
            suspend fun reject(name: String, size: Long = 12, p: Printer = printer) {
                val error = runCatching { downloadPrintFile(p, name, temp.root, size) }.exceptionOrNull()
                assertTrue(name, error is IllegalArgumentException)
            }
            for (name in listOf("", ".hidden.txt", "firmware.cfg", "/x.gcode", "a//x.gcode", "gcode",
                "../x.gcode", "a/../x.gcode", "a/./x.gcode", "https://host/x.gcode", "c:/x.gcode",
                "x\n.gcode", "a\\x.gcode", "%2e%2E/x.gcode", "a%2fx.gcode", "a%252Fx.gcode")) reject(name)
            for (size in listOf(-1L, 0L, MAX_PRINT_FILE_BYTES + 1)) reject("x.gcode", size)
            reject("x.gcode", p = printer.copy(hostType = HostType.OCTOPRINT))
            assertEquals(0, server.requestCount)
            assertTrue(temp.root.listFiles()!!.isEmpty())
        }
    }

    @Test
    fun redirectsNonGcodeAndMismatchedLengthsLeaveNoTemporaryFiles() = runTest {
        MockWebServer().use { server ->
            val printer = Printer("id", "U1", moonrakerUrl = server.url("/").toString())
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/login"))
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().addHeader("Content-Type", "text/html").setBody("html"))
            server.enqueue(MockResponse().setBody("oversize"))
            server.enqueue(MockResponse().setChunkedBody("oversize", 2))
            server.enqueue(MockResponse().setChunkedBody("x", 1))
            repeat(6) {
                val error = runCatching { downloadPrintFile(printer, "x.gcode", temp.root, 4) }.exceptionOrNull()
                assertTrue(error is IOException)
                assertTrue(temp.root.listFiles()!!.isEmpty())
            }
            assertEquals(6, server.requestCount)
        }
    }

    @Test
    fun cancellingAnActiveDownloadRemovesThePartialFile() = runBlocking {
        MockWebServer().use { server ->
            val printer = Printer("id", "U1", moonrakerUrl = server.url("/").toString())
            server.enqueue(MockResponse().setBody("a".repeat(500)).throttleBody(1, 250, TimeUnit.MILLISECONDS))
            val job = launch(Dispatchers.IO) { downloadPrintFile(printer, "x.gcode", temp.root, 500) }
            try {
                kotlinx.coroutines.withTimeout(5000) {
                    while (temp.root.listFiles()!!.none { it.length() > 0 }) kotlinx.coroutines.delay(10)
                }
            } finally {
                job.cancelAndJoin()
            }
            kotlinx.coroutines.withTimeout(5000) {
                while (temp.root.listFiles()!!.isNotEmpty()) kotlinx.coroutines.delay(10)
            }
            assertTrue(job.isCancelled)
        }
    }
}
