package com.u1.slicer.network

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class MoonrakerTimelapsesTest {
    @Test
    fun progressIsBoundedAndCompletionFollowsSuccessfulClose() = runTest {
        MockWebServer().use { server ->
            val client = MoonrakerTimelapses(server.url("/").toString(), null)
            val clip = TimelapseClip("camera", "clip.mp4", null, 0)
            val body = "v".repeat(300000)
            server.enqueue(MockResponse().setBody(body))
            val output = object : ByteArrayOutputStream() {
                var closed = false
                override fun close() { closed = true }
            }
            val events = mutableListOf<Long>()
            client.download(clip, onProgress = { written, total ->
                assertEquals(body.length.toLong(), total)
                assertEquals(output.size().toLong(), written)
                assertEquals(written == total, output.closed)
                events.add(written)
            }) { output }
            assertEquals(0L, events.first())
            assertEquals(body.length.toLong(), events.last())
            assertTrue(events.size in 3..101)
            assertTrue(events.zipWithNext().all { (a, b) -> a < b })
        }
    }

    @Test
    fun failedCloseAndUnexpectedTrailingDataNeverReportCompletion() = runTest {
        MockWebServer().use { server ->
            val client = MoonrakerTimelapses(server.url("/").toString(), null)
            val clip = TimelapseClip("camera", "clip.mp4", 4, 0)
            server.enqueue(MockResponse().setBody("data"))
            server.enqueue(MockResponse().setChunkedBody("data-extra", 3))
            repeat(2) { attempt ->
                val progress = mutableListOf<Long>()
                val failure = runCatching {
                    client.download(clip, onProgress = { written, _ -> progress.add(written) }) {
                        object : ByteArrayOutputStream() {
                            override fun close() { if (attempt == 0) throw IOException("Disk full") }
                        }
                    }
                }.exceptionOrNull()
                assertTrue(failure is IOException)
                assertEquals(0L, progress.first())
                assertTrue(progress.all { it < 4L })
            }
        }
    }

    @Test
    fun invalidEpochSecondsDoNotSortAsLatestOrOverflowTheDisplayedDate() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":[{"name":"camera"}]}"""))
            server.enqueue(MockResponse().setBody("""{"result":[
                {"path":"overflow.mp4","modified":9223372036854775807},
                {"path":"negative.mp4","modified":-10},
                {"path":"valid.mp4","modified":123.4}
            ]}"""))
            val clips = MoonrakerTimelapses(server.url("/").toString(), null).list()
            assertEquals(listOf(123L, 0L, 0L), clips.map { it.modifiedSeconds })
            assertEquals("valid.mp4", clips.first().path)
        }
    }

    @Test
    fun listPrefersStandardAliasFiltersAndOrdersVideos() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":[{"name":"camera"},{"name":"timelapse"}]}"""))
            server.enqueue(MockResponse().setBody("""{"result":[
                {"path":"old.webm","modified":100.3},
                {"path":"test.jpg","size":8},
                {"path":"../secret.mp4"},
                {"path":"records/print.MP4","size":42,"modified":112.1},
                {"path":"records/print.MP4","size":42,"modified":112.1},
                {"path":"not-ready.mp4","size":0},
                {"path":"tmp/movie.mkv","modified":105}
            ]}"""))
            val clips = MoonrakerTimelapses(server.url("/prefix/").toString(), "token").list()
            assertEquals(listOf("print.MP4", "movie.mkv", "old.webm"), clips.map { it.filename })
            assertEquals(listOf("video/mp4", "video/x-matroska", "video/webm"), clips.map { it.mimeType })
            assertEquals(42L, clips.first().bytes)
            assertNull(clips.last().bytes)
            for (path in listOf("/prefix/server/files/roots", "/prefix/server/files/list?root=timelapse")) {
                val request = server.takeRequest()
                assertEquals("GET", request.method)
                assertEquals("token", request.getHeader("X-Api-Key"))
                assertEquals(path, request.path)
            }
        }
    }

    @Test
    fun cameraFallbackDownloadsLiteralSegmentsAndClosesDestination() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"result":[{"name":"camera"}]}"""))
            server.enqueue(MockResponse().setBody("""{"result":[{"path":"folder/A ?#% +.mp4","size":4}]}"""))
            server.enqueue(MockResponse().setChunkedBody("clip", 2))
            val client = MoonrakerTimelapses(server.url("/").toString(), "token")
            val clip = client.list().single()
            assertEquals("camera", clip.root)
            val output = object : ByteArrayOutputStream() {
                var closed = false
                override fun close() { closed = true }
            }
            client.download(clip) { output }
            assertEquals("clip", output.toString())
            assertTrue(output.closed)
            server.takeRequest()
            assertEquals("/server/files/list?root=camera", server.takeRequest().path)
            val request = server.takeRequest()
            assertEquals("token", request.getHeader("X-Api-Key"))
            assertEquals(listOf("server", "files", "camera", "folder", "A ?#% +.mp4"), request.requestUrl!!.pathSegments)
            assertNull(request.requestUrl!!.query)
        }
    }

    @Test
    fun untrustedNamesCannotEscapeVideoRoots() {
        for (path in listOf("/x.mp4", "../x.mp4", "dir/./x.mp4", "a//x.mp4", "a\\x.mp4", "x\n.mp4", "test.gcode", "mp4")) {
            assertThrows(IllegalArgumentException::class.java) { TimelapseClip("camera", path, null, 0) }
        }
        assertThrows(IllegalArgumentException::class.java) { TimelapseClip("config", "x.mp4", null, 0) }
    }

    @Test
    fun unsupportedPrinterIsDifferentFromEmptyFolderAndAuthErrors() = runTest {
        MockWebServer().use { server ->
            val client = MoonrakerTimelapses(server.url("/").toString(), null)
            server.enqueue(MockResponse().setBody("""{"result":[{"name":"gcodes"}]}"""))
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setBody("""{"result":[{"name":"timelapse"}]}"""))
            server.enqueue(MockResponse().setBody("""{"result":[]}"""))
            assertTrue(runCatching { client.list() }.exceptionOrNull()?.message.orEmpty().contains("folder"))
            assertTrue(runCatching { client.list() }.exceptionOrNull()?.message.orEmpty().contains("API key"))
            assertTrue(client.list().isEmpty())
            assertEquals(4, server.requestCount)
            assertNull(server.takeRequest().getHeader("X-Api-Key"))
        }
    }

    @Test
    fun failedAndChangedVideosDoNotOverwriteFilesOrReportSuccess() = runTest {
        MockWebServer().use { server ->
            val client = MoonrakerTimelapses(server.url("/").toString(), null)
            val clip = TimelapseClip("camera", "record.mp4", 10, 0)
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/login"))
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().addHeader("Content-Type", "text/html").setBody("0123456789"))
            server.enqueue(MockResponse().setBody("short"))
            server.enqueue(MockResponse().setChunkedBody("short", 3))
            server.enqueue(MockResponse().setChunkedBody("1234567890extra", 3))
            server.enqueue(MockResponse().setChunkedBody("unknown", 3))
            repeat(4) {
                val error = runCatching { client.download(clip) { error("Destination opened") } }.exceptionOrNull()
                assertTrue(error is TimelapseException)
            }
            val output = ByteArrayOutputStream()
            val error = runCatching { client.download(clip) { output } }.exceptionOrNull()
            assertTrue(error is IOException)
            assertEquals("short", output.toString())
            output.reset()
            val overrun = runCatching { client.download(clip) { output } }.exceptionOrNull()
            assertTrue(overrun is IOException)
            assertEquals("1234567890", output.toString())
            val missing = runCatching {
                client.download(clip.copy(bytes = null)) { error("Destination opened") }
            }.exceptionOrNull()
            assertTrue(missing is TimelapseException)
        }
    }

    @Test
    fun cancellingDuringBodyTransferClosesOutput() = runBlocking {
        MockWebServer().use { server ->
            val client = MoonrakerTimelapses(server.url("/").toString(), null)
            server.enqueue(MockResponse().setBody("a".repeat(1000)).throttleBody(1, 250, TimeUnit.MILLISECONDS))
            val opened = CountDownLatch(1)
            val closed = CountDownLatch(1)
            val job = launch(kotlinx.coroutines.Dispatchers.IO) {
                client.download(TimelapseClip("camera", "record.mp4", 1000, 0)) {
                    opened.countDown()
                    object : ByteArrayOutputStream() {
                        override fun close() { closed.countDown() }
                    }
                }
            }
            try {
                assertTrue(opened.await(5, TimeUnit.SECONDS))
            } finally {
                job.cancelAndJoin()
            }
            assertTrue(closed.await(5, TimeUnit.SECONDS))
            assertTrue(job.isCancelled)
        }
    }
}
