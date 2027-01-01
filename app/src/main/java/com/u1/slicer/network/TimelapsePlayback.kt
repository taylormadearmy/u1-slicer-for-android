package com.u1.slicer.network

import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.io.IOException

/**
 * One progressive recording. The decoder can request offsets but never supplies
 * a URL or headers. Keep printer credentials and network error details outside
 * the player, whose diagnostics may be logged by Media3.
 */
internal class TimelapsePlayback(
    private val client: OkHttpClient,
    private val url: HttpUrl,
    private val listedSize: Long?,
) {
    @Volatile private var current: Call? = null
    @Volatile private var released = false

    fun release() {
        released = true
        current?.cancel()
    }

    /** Called on Media3's loading thread. A regular GET is also valid for a server without Range. */
    fun open(position: Long): TimelapseStream {
        if (released) throw IOException("Playback closed")
        if (position < 0 || (listedSize != null && position > listedSize)) {
            throw IOException("Position outside recording")
        }
        if (position == listedSize) return TimelapseStream(ByteArray(0).inputStream(), 0)
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
            .apply { if (position != 0L) header("Range", "bytes=$position-") }.build()
        val call = client.newCall(request)
        current = call
        if (released) throw IOException("Playback closed")
        val response = try {
            call.execute()
        } catch (_: IOException) {
            throw IOException("Cannot open recording")
        }
        try {
            val body = response.body ?: throw IOException()
            if (body.contentType()?.type == "text" || body.contentType()?.subtype == "json") throw IOException()
            val length = body.contentLength()
            val size = when (response.code) {
                206 -> {
                    val range = CONTENT_RANGE.matchEntire(response.header("Content-Range").orEmpty())
                        ?.groupValues ?: throw IOException()
                    val total = range[3].toLongOrNull() ?: throw IOException()
                    if (total <= position || range[1].toLongOrNull() != position ||
                        range[2].toLongOrNull() != total - 1 || (listedSize != null && total != listedSize) ||
                        (length >= 0 && length != total - position)
                    ) throw IOException()
                    total
                }
                200 -> {
                    if (length >= 0 && (length <= position || (listedSize != null && length != listedSize))) {
                        throw IOException()
                    }
                    if (position > 0) body.source().skip(position)
                    listedSize ?: length.takeIf { it >= 0 }
                }
                else -> throw IOException()
            }
            return TimelapseStream(body.byteStream(), size?.minus(position))
        } catch (_: IOException) {
            response.close()
            throw IOException("Recording unavailable or changed")
        }
    }

    private companion object {
        val CONTENT_RANGE = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)", RegexOption.IGNORE_CASE)
    }
}

internal class TimelapseStream(val input: InputStream, val remaining: Long?)
