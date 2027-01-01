package com.u1.slicer.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream

internal data class TimelapseClip(
    val root: String,
    val path: String,
    val bytes: Long?,
    val modifiedSeconds: Long,
) {
    val filename get() = path.substringAfterLast('/')
    val mimeType get() = when (filename.substringAfterLast('.').lowercase()) {
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        else -> throw IllegalArgumentException("Unsupported video format")
    }

    init {
        require(root == "timelapse" || root == "camera")
        validateMoonrakerFilePath(path)
        require(filename.substringAfterLast('.', "").lowercase() in setOf("mp4", "mkv", "webm"))
    }
}

/** Only these fixed public messages should be shown. Provider and network errors may include URLs. */
internal class TimelapseException(message: String) : IOException(message)

internal class MoonrakerTimelapses(address: String, apiKey: String?) {
    private val base = MoonrakerClient.normalizeUrl(address).toHttpUrlOrNull()
    private val client = OkHttpClient.Builder().withMoonrakerAuth(address, apiKey)
        .followRedirects(false).followSslRedirects(false).build()

    private fun files() = (base ?: throw TimelapseException("Check the printer address."))
        .newBuilder().addPathSegments("server/files")

    suspend fun list(): List<TimelapseClip> {
        val roots = metadata(files().addPathSegment("roots").build())
        val available = (0 until roots.length()).map { roots.optJSONObject(it)?.optString("name") }
        // PAXX can expose the same recordings in both roots. Prefer the standard alias.
        val root = when {
            "timelapse" in available -> "timelapse"
            "camera" in available -> "camera"
            else -> throw TimelapseException("This printer does not expose a timelapse folder.")
        }
        val entries = metadata(files().addPathSegment("list").addQueryParameter("root", root).build())
        return (0 until entries.length()).mapNotNull { index ->
            val item = entries.optJSONObject(index) ?: return@mapNotNull null
            val path = item.opt("path") as? String ?: return@mapNotNull null
            val size = item.optLong("size", -1)
            if (size == 0L) return@mapNotNull null
            try {
                val modified = item.optLong("modified", 0).takeIf { it in 1..Long.MAX_VALUE / 1000 } ?: 0L
                TimelapseClip(root, path, size.takeIf { it > 0 }, modified)
            } catch (_: IllegalArgumentException) {
                null // Cover images, temporary files and malformed paths.
            }
        }.distinctBy { it.path }.sortedByDescending { it.modifiedSeconds }
    }

    private suspend fun metadata(url: HttpUrl): JSONArray = get(url) { body ->
        if (body.source().request(4L * 1024 * 1024 + 1)) {
            throw TimelapseException("The printer returned too many files to list.")
        }
        JSONObject(body.string()).getJSONArray("result")
    }

    private fun clipUrl(clip: TimelapseClip): HttpUrl =
        files().addPathSegment(clip.root).apply {
            clip.path.split('/').forEach { addPathSegment(it) }
        }.build()

    fun playback(clip: TimelapseClip) = TimelapsePlayback(client, clipUrl(clip), clip.bytes)

    /** The destination opens only after a successful response and closes on every exit. */
    suspend fun download(
        clip: TimelapseClip,
        onProgress: (written: Long, total: Long) -> Unit = { _, _ -> },
        openDestination: () -> OutputStream,
    ) {
        get(clipUrl(clip)) { body ->
            if (body.contentType()?.type == "text" || body.contentType()?.subtype == "json") {
                throw TimelapseException("The printer did not return a video.")
            }
            val expected = body.contentLength().takeIf { it >= 0 }
            if (expected == 0L || (expected != null && clip.bytes != null && expected != clip.bytes)) {
                throw TimelapseException("The recording changed. Refresh and try again.")
            }
            val size = clip.bytes ?: expected ?: throw TimelapseException("The printer did not report a video size.")
            openDestination().use { output ->
                onProgress(0, size)
                val tracked = object : FilterOutputStream(output) {
                    private var written = 0L
                    private var previousPercent = 0
                    override fun write(buffer: ByteArray, offset: Int, length: Int) {
                        out.write(buffer, offset, length)
                        written += length
                        val percent = (written.toDouble() / size * 100).toInt()
                        if (percent > previousPercent && percent < 100) {
                            previousPercent = percent
                            onProgress(written, size)
                        }
                    }
                }
                body.byteStream().copyMoonrakerFile(tracked, size)
            }
            // Only report completion after EOF, length validation and closing the provider.
            onProgress(size, size)
        }
    }

    private suspend fun <T> get(url: HttpUrl, read: (ResponseBody) -> T): T =
        client.readMoonrakerFile(url) {
            when (it.code) {
                200 -> read(it.body ?: throw TimelapseException("Empty printer response."))
                401, 403 -> throw TimelapseException("Check the Moonraker API key in printer settings.")
                else -> throw TimelapseException("Printer returned HTTP ${it.code}.")
            }
        }
}
