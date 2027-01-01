package com.u1.slicer.network

import com.u1.slicer.data.HostType
import com.u1.slicer.data.Printer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

internal const val MAX_PRINT_FILE_BYTES = 64L * 1024 * 1024

private val encodedSeparatorOrDot = Regex("%(?:2e|2f|5c|00|25)", RegexOption.IGNORE_CASE)

/** Printer-provided paths must stay below the selected Moonraker file root. */
internal fun validateMoonrakerFilePath(path: String) {
    require(path.length <= 4096)
    require(path.none { it.isISOControl() || it == '\\' })
    require(!(path.length >= 2 && path[0].isLetter() && path[1] == ':'))
    require(path.split('/').none { it.isBlank() || it == "." || it == ".." })
    require(!encodedSeparatorOrDot.containsMatchIn(path))
}

/** Limit writes even for chunked responses. Check EOF rather than trusting Content-Length. */
internal fun InputStream.copyMoonrakerFile(output: OutputStream, expectedBytes: Long) {
    val buffer = ByteArray(64 * 1024)
    var remaining = expectedBytes
    while (remaining > 0) {
        val n = read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
        if (n < 0) throw IOException("Truncated file")
        output.write(buffer, 0, n)
        remaining -= n
    }
    if (read() >= 0) throw IOException("File larger than reported")
}

/** On success the caller owns the temporary file. Never use the printer's path on local storage. */
internal suspend fun downloadPrintFile(
    printer: Printer,
    filename: String,
    directory: File,
    expectedBytes: Long,
): File {
    require(printer.hostType == HostType.MOONRAKER)
    require(expectedBytes in 1..MAX_PRINT_FILE_BYTES)
    validateMoonrakerFilePath(filename)
    require(filename.substringAfterLast('.', "").lowercase() in setOf("gcode", "gco", "g"))
    val base = MoonrakerClient.normalizeUrl(printer.moonrakerUrl)
    val url = base.toHttpUrl().newBuilder().addPathSegments("server/files/gcodes").apply {
        filename.split('/').forEach { addPathSegment(it) }
    }.build()
    val client = OkHttpClient.Builder().withMoonrakerAuth(base, printer.apiKey)
        .followRedirects(false).followSslRedirects(false)
        .callTimeout(2, TimeUnit.MINUTES).build()
    return client.readMoonrakerFile(url, abandoned = { it.delete() }) { response ->
        if (response.code != 200) throw IOException("HTTP ${response.code}")
        val body = response.body ?: throw IOException("Missing G-code")
        if (body.contentType()?.subtype in setOf("html", "json")) throw IOException("Expected G-code")
        if (body.contentLength() >= 0 && body.contentLength() != expectedBytes) {
            throw IOException("G-code size changed")
        }
        val file = File.createTempFile("live-preview-", ".gcode", directory)
        try {
            file.outputStream().use { output ->
                body.byteStream().copyMoonrakerFile(output, expectedBytes)
            }
            file
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
    }
}

// Keep cancellation connected to the call throughout streaming, including after headers arrive.
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun <T> OkHttpClient.readMoonrakerFile(
    url: HttpUrl,
    abandoned: (T) -> Unit = {},
    read: (Response) -> T,
): T = suspendCancellableCoroutine { continuation ->
    val call = newCall(Request.Builder().url(url).build())
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            val result = runCatching {
                response.use {
                    if (!continuation.isActive) return
                    read(it)
                }
            }
            result.fold(
                onSuccess = { value -> continuation.resume(value) { abandoned(value) } },
                onFailure = { continuation.resumeWithException(it) },
            )
        }
    })
}
