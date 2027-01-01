package com.u1.slicer.network

import com.u1.slicer.data.Printer
import com.u1.slicer.data.PrintersConfig
import com.u1.slicer.data.SettingsBackup
import com.u1.slicer.printer.DefaultPrinterTransportFactory
import com.u1.slicer.printer.PrinterRepository
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

class MoonrakerAuthTest {
    @Test
    fun normalizedApiOriginPreservesLanNamesAndExplicitHttpsPorts() {
        assertEquals("http://print_room:7125", MoonrakerClient.normalizeUrl("print_room"))
        assertEquals("https://printer.local:443", MoonrakerClient.normalizeUrl("HTTPS://printer.local:443/"))
    }

    @Test
    fun savedKeyReachesDraftAndActiveTransportButNotPortableBackup() = runTest {
        MockWebServer().use { server ->
            val printer = Printer(
                id = "u1", nickname = "U1",
                moonrakerUrl = server.url("/proxy/").toString(), apiKey = "private-key",
            )
            val saved = Printer.fromJsonObject(Printer.toJsonObject(printer))
            assertEquals(printer, saved)
            val backup = SettingsBackup.export(SettingsBackup.BackupData(
                null, null, PrintersConfig(listOf(saved), saved.id), null,
            ))
            assertFalse(backup.contains("private-key"))
            assertNull(requireNotNull(SettingsBackup.import(backup).printersConfig).active.apiKey)
            val factory = DefaultPrinterTransportFactory()
            for (key in listOf("private-key", "replacement", null)) {
                val draft = saved.copy(apiKey = key)
                assertEquals(key != saved.apiKey, PrinterRepository.shouldRecreateTransport(saved, draft))
                server.enqueue(MockResponse().setBody("""{"result":{"klippy_connected":true}}"""))
                assertNull(factory.create(draft).testConnection())
                val request = server.takeRequest()
                assertEquals("/proxy/server/info", request.path)
                assertEquals(key, request.getHeader("X-Api-Key"))
            }
        }
    }

    @Test
    fun connectionChecksServerInfoEvenIfKlippyIsOfflineAndRejectsLoginPages() = runTest {
        MockWebServer().use { server ->
            val client = MoonrakerClient().apply { configure(server.url("/").toString(), null) }
            for (info in listOf(
                """{"klippy_connected":false}""",
                """{"klippy_state":"startup"}""",
                """{"moonraker_version":"v0.9.0"}""",
                """{"api_version":[1,4,0]}""",
            )) {
                server.enqueue(MockResponse().setBody("""{"result":$info}"""))
                assertNull(client.testConnection())
            }
            for (body in listOf(
                "<html>private login page</html>", "", "{}", """{"result":{}}""",
                """{"result":{"klippy_connected":"unknown"}}""",
                """{"error":{"message":"private"},"result":{"klippy_connected":true}}""",
                " ".repeat(1024 * 1024) + """{"result":{"klippy_connected":true}}""",
            )) {
                server.enqueue(MockResponse().setBody(body))
                val error = requireNotNull(client.testConnection())
                assertTrue(error.contains("Moonraker"))
                assertFalse(error.contains("private"))
            }
        }
    }

    @Test
    fun commandsUploadsAndCameraUpgradeCarryTheTrimmedKey() = runTest {
        MockWebServer().use { server ->
            val client = MoonrakerClient().apply { configure(server.url("/").toString(), "  token  ") }
            server.enqueue(MockResponse().setBody("{}"))
            server.enqueue(MockResponse().setBody("{}"))
            server.enqueue(MockResponse().setResponseCode(403))
            assertTrue(client.pausePrint())
            val file = File.createTempFile("moonraker-test", ".gcode")
            try {
                file.writeText("; local mock only")
                assertTrue(client.uploadGcode(file, "test.gcode"))
            } finally {
                file.delete()
            }
            client.wakeCamera()
            for (path in listOf("/printer/print/pause", "/server/files/upload", "/websocket")) {
                val request = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
                assertEquals(path, request.path)
                assertEquals("token", request.getHeader("X-Api-Key"))
            }
        }
    }

    @Test
    fun keyedRequestsNeverFollowRedirectsOrSendKeysToSeparateCameraPorts() = runTest {
        MockWebServer().use { printer ->
            MockWebServer().use { camera ->
                val url = printer.url("/").toString()
                val target = camera.url("/snapshot")
                printer.enqueue(MockResponse().setResponseCode(302).addHeader("Location", target))
                camera.enqueue(MockResponse().setBody("snapshot"))
                val client = MoonrakerClient().apply { configure(url, "key") }
                assertNotNull(client.testConnection())
                assertEquals(0, camera.requestCount)
                assertEquals("key", printer.takeRequest().getHeader("X-Api-Key"))
                val snapshots = OkHttpClient.Builder().withMoonrakerAuth(url, "key").build()
                snapshots.newCall(Request.Builder().url(target).build()).execute().use {
                    assertTrue(it.isSuccessful)
                }
                assertNull(camera.takeRequest().getHeader("X-Api-Key"))
                printer.enqueue(MockResponse().setBody("snapshot"))
                snapshots.newCall(Request.Builder().url(printer.url("/snapshot")).build()).execute().close()
                assertEquals("key", printer.takeRequest().getHeader("X-Api-Key"))
            }
        }
    }

    @Test
    fun rejectedAndMalformedKeysGiveActionableErrorsWithoutExposingSecrets() = runTest {
        MockWebServer().use { server ->
            val url = server.url("/").toString()
            val client = MoonrakerClient()
            for (code in listOf(401, 403)) {
                server.enqueue(MockResponse().setResponseCode(code).setBody("private-token"))
                client.configure(url, if (code == 401) "   " else "private-token")
                val error = requireNotNull(client.testConnection())
                assertTrue(error.contains("API key"))
                assertFalse(error.contains("private-token"))
                assertEquals(if (code == 401) null else "private-token", server.takeRequest().getHeader("X-Api-Key"))
            }
            client.configure(url, "private-token\nInjected: bad")
            assertEquals("Invalid Moonraker API key", client.testConnection())
            assertEquals(2, server.requestCount)
        }
    }
}
