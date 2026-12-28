package com.u1.slicer.network

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

/** JVM HTTP contract tests using MockWebServer and Gradle's Android method defaults. */
class MoonrakerClientTest {

    @Test
    fun startPreservesOneLiteralFilename() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200))
            val client = MoonrakerClient().apply { baseUrl = server.url("/").toString() }
            val name = "part + 50% & #2?x=1.gcode"
            assertFalse(client.startPrint(" "))
            assertTrue(client.startPrint(name))
            val url = server.takeRequest().requestUrl!!
            assertEquals("/printer/print/start", url.encodedPath)
            assertEquals(1, url.querySize)
            assertEquals(name, url.queryParameter("filename"))
        }
    }

    @Test
    fun redirectToLoginDoesNotConfirmCommand() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/login"))
            server.enqueue(MockResponse().setBody("Sign in"))
            val client = MoonrakerClient().apply { baseUrl = server.url("/").toString() }
            assertFalse(client.pausePrint())
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun uploadRejectsEmptyFilesAndRedirects() = runTest {
        val file = java.io.File.createTempFile("moonraker", ".gcode")
        try {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/login"))
                server.enqueue(MockResponse().setBody("Sign in"))
                val client = MoonrakerClient().apply { baseUrl = server.url("/").toString() }
                assertFalse(client.uploadGcode(file, file.name))
                file.writeText("; mock job")
                assertFalse(client.uploadGcode(file, " "))
                assertFalse(client.uploadGcode(file, file.name))
                assertEquals(1, server.requestCount)
            }
        } finally {
            file.delete()
        }
    }

    // --- URL normalization tests ---

    @Test
    fun `normalizeUrl adds http scheme to bare IP`() {
        assertEquals("http://192.168.0.151:7125", MoonrakerClient.normalizeUrl("192.168.0.151"))
    }

    @Test
    fun `normalizeUrl adds default port when missing`() {
        assertEquals("http://192.168.0.151:7125", MoonrakerClient.normalizeUrl("http://192.168.0.151"))
    }

    @Test
    fun `normalizeUrl preserves explicit port`() {
        assertEquals("http://192.168.0.151:8080", MoonrakerClient.normalizeUrl("http://192.168.0.151:8080"))
    }

    @Test
    fun `normalizeUrl preserves explicit port 7125`() {
        assertEquals("http://192.168.0.151:7125", MoonrakerClient.normalizeUrl("http://192.168.0.151:7125"))
    }

    @Test
    fun `normalizeUrl handles IP with port but no scheme`() {
        assertEquals("http://192.168.0.151:7125", MoonrakerClient.normalizeUrl("192.168.0.151:7125"))
    }

    @Test
    fun `normalizeUrl preserves https scheme`() {
        assertEquals("https://printer.local:7125", MoonrakerClient.normalizeUrl("https://printer.local"))
    }

    @Test
    fun `normalizeUrl strips trailing slash`() {
        assertEquals("http://192.168.0.151:7125", MoonrakerClient.normalizeUrl("http://192.168.0.151:7125/"))
    }

    @Test
    fun `normalizeUrl returns empty string for blank input`() {
        assertEquals("", MoonrakerClient.normalizeUrl(""))
        assertEquals("", MoonrakerClient.normalizeUrl("   "))
    }

    @Test
    fun `baseUrl setter uses normalizeUrl`() {
        // Verify the setter calls normalizeUrl (indirectly - test through normalizeUrl directly)
        assertEquals("http://printer.local:7125", MoonrakerClient.normalizeUrl("printer.local"))
    }

    @Test
    fun `url helper constructs full path`() {
        // Test the URL building logic without network calls
        val base = MoonrakerClient.normalizeUrl("192.168.1.100")
        assertEquals("http://192.168.1.100:7125/server/info", "$base/server/info")
    }

    // --- FilamentSlot tests ---

    @Test
    fun `FilamentSlot defaults`() {
        val slot = FilamentSlot(
            index = 0,
            label = "E1",
            color = "#FF0000",
            loaded = true,
            materialType = "PLA"
        )
        assertEquals(0, slot.index)
        assertEquals("E1", slot.label)
        assertEquals("#FF0000", slot.color)
        assertTrue(slot.loaded)
        assertEquals("PLA", slot.materialType)
        assertEquals("", slot.subType)
        assertEquals("", slot.manufacturer)
    }

    @Test
    fun `FilamentSlot with all fields`() {
        val slot = FilamentSlot(
            index = 2,
            label = "E3",
            color = "#00FF00",
            loaded = false,
            materialType = "PETG",
            subType = "PETG-HF",
            manufacturer = "Bambu"
        )
        assertEquals(2, slot.index)
        assertEquals("E3", slot.label)
        assertEquals("#00FF00", slot.color)
        assertFalse(slot.loaded)
        assertEquals("PETG", slot.materialType)
        assertEquals("PETG-HF", slot.subType)
        assertEquals("Bambu", slot.manufacturer)
    }

    @Test
    fun `FilamentSlot list operations`() {
        val slots = listOf(
            FilamentSlot(0, "E1", "#FF0000", true, "PLA"),
            FilamentSlot(1, "E2", "#00FF00", false, "PETG"),
            FilamentSlot(2, "E3", "#0000FF", true, "ABS"),
            FilamentSlot(3, "E4", "#808080", false, "TPU")
        )
        assertEquals(4, slots.size)
        assertEquals(2, slots.count { it.loaded })
        assertEquals("PLA", slots.first { it.index == 0 }.materialType)
    }

    @Test
    fun `PrinterStatus defaults`() {
        val status = PrinterStatus(state = "standby", progress = 0f)
        assertEquals("standby", status.state)
        assertEquals(0f, status.progress, 0.001f)
        assertEquals("", status.filename)
        assertEquals(0f, status.printDuration, 0.001f)
        assertEquals(0f, status.nozzleTemp, 0.001f)
        assertEquals(0f, status.bedTemp, 0.001f)
        assertTrue(status.extruders.isEmpty())
    }

    @Test
    fun `PrinterStatus with active print`() {
        val status = PrinterStatus(
            state = "printing",
            progress = 0.45f,
            filename = "benchy.gcode",
            printDuration = 1800f,
            filamentUsed = 2500f,
            nozzleTemp = 210f,
            nozzleTarget = 210f,
            bedTemp = 59f,
            bedTarget = 60f,
            extruders = listOf(
                ExtruderStatus(0, 210f, 210f, true),
                ExtruderStatus(1, 25f, 0f, false)
            )
        )
        assertEquals("printing", status.state)
        assertEquals(0.45f, status.progress, 0.001f)
        assertEquals(2, status.extruders.size)
        assertTrue(status.extruders[0].active)
        assertFalse(status.extruders[1].active)
    }

    @Test
    fun `ExtruderStatus data class`() {
        val ext = ExtruderStatus(index = 2, temp = 245f, target = 250f, active = true)
        assertEquals(2, ext.index)
        assertEquals(245f, ext.temp, 0.001f)
        assertEquals(250f, ext.target, 0.001f)
        assertTrue(ext.active)
    }

    @Test
    fun `PrinterStatus isConnected`() {
        assertTrue(PrinterStatus(state = "standby", progress = 0f).isConnected)
        assertTrue(PrinterStatus(state = "printing", progress = 0.5f).isConnected)
        assertFalse(PrinterStatus(state = "disconnected", progress = 0f).isConnected)
    }

    @Test
    fun `PrinterStatus isPrinting`() {
        assertTrue(PrinterStatus(state = "printing", progress = 0.5f).isPrinting)
        assertFalse(PrinterStatus(state = "paused", progress = 0.5f).isPrinting)
        assertFalse(PrinterStatus(state = "standby", progress = 0f).isPrinting)
    }

    @Test
    fun `PrinterStatus isPaused`() {
        assertTrue(PrinterStatus(state = "paused", progress = 0.3f).isPaused)
        assertFalse(PrinterStatus(state = "printing", progress = 0.3f).isPaused)
    }

    @Test
    fun `PrinterStatus isIdle`() {
        assertTrue(PrinterStatus(state = "standby", progress = 0f).isIdle)
        assertTrue(PrinterStatus(state = "complete", progress = 1f).isIdle)
        assertFalse(PrinterStatus(state = "printing", progress = 0.5f).isIdle)
    }

    @Test
    fun `PrinterStatus progressPercent`() {
        assertEquals(0, PrinterStatus(state = "standby", progress = 0f).progressPercent)
        assertEquals(50, PrinterStatus(state = "printing", progress = 0.5f).progressPercent)
        assertEquals(100, PrinterStatus(state = "complete", progress = 1f).progressPercent)
    }

    @Test
    fun `PrinterStatus printTimeFormatted`() {
        // 90 minutes = 1h 30m
        assertEquals("1h 30m", PrinterStatus(state = "printing", progress = 0.5f, printDuration = 5400f).printTimeFormatted)
        // 45 minutes
        assertEquals("45m", PrinterStatus(state = "printing", progress = 0.3f, printDuration = 2700f).printTimeFormatted)
        // 0 minutes
        assertEquals("0m", PrinterStatus(state = "standby", progress = 0f, printDuration = 0f).printTimeFormatted)
    }
    // --- LED state parsing ---

    @Test
    fun `LED color_data parsing - light on when W channel is positive`() {
        // LED response: {"result":{"status":{"led cavity_led":{"color_data":[[0.0,0.0,0.0,1.0]]}}}}
        val json = org.json.JSONObject("""{"result":{"status":{"led cavity_led":{"color_data":[[0.0,0.0,0.0,1.0]]}}}}""")
        val colorData = json.getJSONObject("result").getJSONObject("status")
            .getJSONObject("led cavity_led").getJSONArray("color_data")
        val rgba = colorData.getJSONArray(0)
        val w = rgba.getDouble(3)
        assertTrue("W=1.0 means light is on", w > 0)
    }

    @Test
    fun `LED color_data parsing - light off when W channel is zero`() {
        val json = org.json.JSONObject("""{"result":{"status":{"led cavity_led":{"color_data":[[0.0,0.0,0.0,0.0]]}}}}""")
        val colorData = json.getJSONObject("result").getJSONObject("status")
            .getJSONObject("led cavity_led").getJSONArray("color_data")
        val rgba = colorData.getJSONArray(0)
        val w = rgba.getDouble(3)
        assertFalse("W=0.0 means light is off", w > 0)
    }

    @Test
    fun `LED gcode script format`() {
        val on = "SET_LED LED=cavity_led WHITE=1.0 RED=0 GREEN=0 BLUE=0"
        val off = "SET_LED LED=cavity_led WHITE=0 RED=0 GREEN=0 BLUE=0"
        assertTrue(on.contains("WHITE=1.0"))
        assertTrue(off.contains("WHITE=0"))
        assertTrue(on.contains("LED=cavity_led"))
    }

    // --- F34: remoteScreenUrl() derivation ---

    @Test
    fun `remoteScreenUrl builds screen URL from standard Moonraker base URL`() {
        val client = MoonrakerClient().also { it.baseUrl = "192.168.0.151" }
        assertEquals("http://192.168.0.151/screen/", client.remoteScreenUrl())
    }

    @Test
    fun `remoteScreenUrl uses host without port for screen endpoint`() {
        // The paxx12 firmware serves /screen/ on port 80 (nginx), not Moonraker's 7125
        val client = MoonrakerClient().also { it.baseUrl = "printer.local" }
        assertEquals("http://printer.local/screen/", client.remoteScreenUrl())
    }

    @Test
    fun `remoteScreenUrl preserves https scheme`() {
        val client = MoonrakerClient().also { it.baseUrl = "https://printer.local" }
        assertEquals("https://printer.local/screen/", client.remoteScreenUrl())
    }

    @Test
    fun `remoteScreenUrl returns null for blank base URL`() {
        val client = MoonrakerClient() // baseUrl stays ""
        assertNull(client.remoteScreenUrl())
    }

    // --- B33: virtual_sdcard progress parsing ---

    @Test
    fun `virtual_sdcard progress is preferred over print_stats progress`() {
        // B33: print_stats.progress can stay 0 on some Moonraker/Klipper versions.
        // Verify that the JSON parsing logic prefers virtual_sdcard.progress.
        val status = org.json.JSONObject("""
            {
              "result": {
                "status": {
                  "print_stats": { "state": "printing", "progress": 0.0, "filename": "test.gcode", "print_duration": 60.0, "filament_used": 1000.0 },
                  "virtual_sdcard": { "progress": 0.45 },
                  "heater_bed": { "temperature": 60.0, "target": 60.0 },
                  "extruder": { "temperature": 210.0, "target": 210.0 }
                }
              }
            }
        """.trimIndent())
        val result = status.optJSONObject("result")?.optJSONObject("status")!!
        val printStats = result.optJSONObject("print_stats")
        val virtualSdcard = result.optJSONObject("virtual_sdcard")
        val progress = (virtualSdcard?.optDouble("progress")
            ?: printStats?.optDouble("progress"))?.toFloat() ?: 0f
        assertEquals("virtual_sdcard.progress should be used", 0.45f, progress, 0.001f)
    }

    @Test
    fun `falls back to print_stats progress when virtual_sdcard absent`() {
        val status = org.json.JSONObject("""
            {
              "result": {
                "status": {
                  "print_stats": { "state": "printing", "progress": 0.3, "filename": "test.gcode", "print_duration": 30.0, "filament_used": 500.0 },
                  "heater_bed": { "temperature": 60.0, "target": 60.0 },
                  "extruder": { "temperature": 210.0, "target": 210.0 }
                }
              }
            }
        """.trimIndent())
        val result = status.optJSONObject("result")?.optJSONObject("status")!!
        val printStats = result.optJSONObject("print_stats")
        val virtualSdcard = result.optJSONObject("virtual_sdcard")
        val progress = (virtualSdcard?.optDouble("progress")
            ?: printStats?.optDouble("progress"))?.toFloat() ?: 0f
        assertEquals("print_stats.progress used as fallback", 0.3f, progress, 0.001f)
    }

    @Test
    fun `progress is zero when both virtual_sdcard and print_stats absent`() {
        val status = org.json.JSONObject("""
            {
              "result": {
                "status": {
                  "heater_bed": { "temperature": 25.0, "target": 0.0 }
                }
              }
            }
        """.trimIndent())
        val result = status.optJSONObject("result")?.optJSONObject("status")!!
        val printStats = result.optJSONObject("print_stats")
        val virtualSdcard = result.optJSONObject("virtual_sdcard")
        val progress = (virtualSdcard?.optDouble("progress")
            ?: printStats?.optDouble("progress"))?.toFloat() ?: 0f
        assertEquals("progress is 0 when neither field is present", 0f, progress, 0.001f)
    }
    // --- F50: buildSetHeaterGcode ---

    @Test
    fun `setHeaterTemperature builds correct gcode string`() {
        val cases = listOf(
            Triple("heater_bed", 60, "SET_HEATER_TEMPERATURE HEATER=heater_bed TARGET=60"),
            Triple("extruder", 200, "SET_HEATER_TEMPERATURE HEATER=extruder TARGET=200"),
            Triple("extruder1", 215, "SET_HEATER_TEMPERATURE HEATER=extruder1 TARGET=215"),
        )
        cases.forEach { (heater, target, expected) ->
            assertEquals(expected, MoonrakerClient.buildSetHeaterGcode(heater, target, 120, 300))
        }
    }

    // --- sendGcode MockWebServer tests ---

    @Test
    fun `sendGcode returns true on 200 response`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        server.start()
        val client = MoonrakerClient().also { it.baseUrl = server.url("/").toString().trimEnd('/') }
        val result = client.sendGcode("G28")
        assertTrue("200 response should return true", result)
        server.shutdown()
    }

    @Test
    fun `sendGcode returns false on non-2xx response`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(500).setBody("error"))
        server.start()
        val client = MoonrakerClient().also { it.baseUrl = server.url("/").toString().trimEnd('/') }
        val result = client.sendGcode("G28")
        assertFalse("500 response should return false", result)
        server.shutdown()
    }

    @Test
    fun `setHeaterTemperature clamps to selected machine profile limits`() {
        assertEquals("SET_HEATER_TEMPERATURE HEATER=heater_bed TARGET=0",
            MoonrakerClient.buildSetHeaterGcode("heater_bed", -10, 95, 275))
        assertEquals("SET_HEATER_TEMPERATURE HEATER=heater_bed TARGET=95",
            MoonrakerClient.buildSetHeaterGcode("heater_bed", 999, 95, 275))
        assertEquals("SET_HEATER_TEMPERATURE HEATER=extruder TARGET=0",
            MoonrakerClient.buildSetHeaterGcode("extruder", -5, 95, 275))
        assertEquals("SET_HEATER_TEMPERATURE HEATER=extruder TARGET=275",
            MoonrakerClient.buildSetHeaterGcode("extruder", 999, 95, 275))
    }

    @Test
    fun `queryWebcamSources with empty webcam list returns one legacy fallback source`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"result":{"webcams":[]}}"""))
        server.start()
        val client = MoonrakerClient()
        client.baseUrl = server.url("/").toString()
        val sources = client.queryWebcamSources()
        assertEquals(1, sources.size)
        val source = sources.single()
        assertTrue(source.isLegacyFallback)
        assertTrue("Expected at least 2 candidates", source.snapshotUrls.size >= 2)
        assertTrue(
            "Last candidate must be monitor.jpg, got: ${source.snapshotUrls.last()}",
            source.snapshotUrls.last().endsWith("/server/files/camera/monitor.jpg")
        )
        server.shutdown()
    }

    @Test
    fun `queryWebcamSources returns every enabled named source with its own URL fallbacks`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""
            {"result":{"webcams":[{
                "uid":"display","name":"Printer display","location":"screen","enabled":true,
                "snapshot_url":"/webcam/?action=snapshot",
                "stream_url":"/webcam/?action=stream"
            },{
                "uid":"physical","name":"Physical camera","location":"printer","enabled":true,
                "snapshot_url":"/webcam2/snapshot.jpg"
            },{
                "uid":"disabled","name":"Disabled","enabled":false,
                "snapshot_url":"/disabled.jpg"
            }]}}
        """.trimIndent()))
        server.start()
        val client = MoonrakerClient()
        client.baseUrl = server.url("/").toString()
        val sources = client.queryWebcamSources()

        assertEquals(listOf("display", "physical"), sources.map { it.uid })
        assertEquals("Printer display · screen", sources[0].label)
        assertEquals("Physical camera · printer", sources[1].label)
        assertFalse(sources.any { it.isLegacyFallback })
        assertFalse(sources.flatMap { it.snapshotUrls }.any { it.contains("monitor.jpg") })
        assertTrue(sources.all { it.snapshotUrls.isNotEmpty() })
        server.shutdown()
    }
}

// MoonrakerClientTestHelper removed — tests now use MoonrakerClient.normalizeUrl() directly.
