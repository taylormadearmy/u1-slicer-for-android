package com.u1.slicer.network

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class TimelapsePlaybackTest {
    private val clip = TimelapseClip("timelapse", "sub/part ?#1.mp4", 6, 1)

    @Test fun loadAndSeekAlwaysUseTheSameAuthenticatedClip() {
        MockWebServer().use { server ->
            val playback = MoonrakerTimelapses(server.url("/proxy").toString(), "secret").playback(clip)
            server.enqueue(MockResponse().setBody("123456"))
            server.enqueue(MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 3-5/6").setBody("456"))
            server.enqueue(MockResponse().setChunkedBody("123456", 1))
            for (offset in listOf(0L, 3L, 2L)) {
                val stream = playback.open(offset)
                assertEquals(6L - offset, stream.remaining)
                assertEquals("123456".drop(offset.toInt()), stream.input.bufferedReader().use { it.readText() })
                val request = server.takeRequest()
                assertEquals("secret", request.getHeader("X-Api-Key"))
                assertEquals("identity", request.getHeader("Accept-Encoding"))
                assertEquals(if (offset == 0L) null else "bytes=$offset-", request.getHeader("Range"))
                assertEquals(listOf("proxy", "server", "files", "timelapse", "sub", "part ?#1.mp4"),
                    request.requestUrl!!.pathSegments)
                assertNull(request.requestUrl!!.query)
            }
            assertEquals(0L, playback.open(6).remaining)
            assertThrows(IOException::class.java) { playback.open(7) }
            assertThrows(IOException::class.java) { playback.open(-1) }
            playback.release()
            assertThrows(IOException::class.java) { playback.open(0) }
            assertEquals(3, server.requestCount)
        }
    }

    @Test fun authRedirectsAndInvalidRangeResponsesAreRejectedWithoutForwardingSecrets() {
        MockWebServer().use { server ->
            MockWebServer().use { other ->
                val playback = MoonrakerTimelapses(server.url("/").toString(), "secret").playback(clip)
                other.enqueue(MockResponse().setBody("123456"))
                server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", other.url("/login")))
                server.enqueue(MockResponse().setResponseCode(401).setBody("secret"))
                server.enqueue(MockResponse().setBody("123456").setHeader("Content-Type", "text/html"))
                server.enqueue(MockResponse().setBody("changed"))
                for (range in listOf("", "bytes 1-5/6", "bytes 3-5/8", "bytes 3-4/6", "bytes 3-5/6")) {
                    server.enqueue(MockResponse().setResponseCode(206)
                        .addHeader("Content-Range", range).setBody("45"))
                }
                repeat(9) {
                    val failure = assertThrows(IOException::class.java) { playback.open(3) }
                    assertFalse(failure.toString().contains("secret"))
                    assertFalse(failure.toString().contains("http"))
                }
                assertEquals(0, other.requestCount)
                assertEquals(9, server.requestCount)
            }
        }
    }
}
