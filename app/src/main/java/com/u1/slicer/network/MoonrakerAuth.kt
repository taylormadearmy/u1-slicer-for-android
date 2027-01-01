package com.u1.slicer.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.IOException

/**
 * Shared by the API, camera wake WebSocket and snapshot polling. A webcam may
 * be on another port or even another machine. Never forward X-Api-Key to it.
 * OkHttp retains custom headers across redirects, so a keyed client must not
 * follow them. An application interceptor also covers WebSocket upgrades.
 */
internal fun OkHttpClient.Builder.withMoonrakerAuth(
    printerUrl: String,
    apiKey: String?,
): OkHttpClient.Builder {
    val key = apiKey?.trim().orEmpty()
    if (key.isEmpty()) return this
    val origin = MoonrakerClient.normalizeUrl(printerUrl).toHttpUrlOrNull()
    return followRedirects(false).followSslRedirects(false).addInterceptor { chain ->
        val request = chain.request()
        val url = request.url
        if (origin != null && url.scheme == origin.scheme &&
            url.host == origin.host && url.port == origin.port
        ) {
            // Never let OkHttp format an invalid header value into an exception.
            if (key.any { it !in '!'..'~' }) throw IOException("Invalid Moonraker API key")
            chain.proceed(request.newBuilder().header("X-Api-Key", key).build())
        } else {
            chain.proceed(request)
        }
    }
}
