package com.u1.slicer.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class BedMesh(
    val heights: List<List<Float>>,
    val profile: String,
    val interpolated: Boolean,
    val bounds: Bounds?,
) {
    data class Bounds(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float)
    val rows = heights.size
    val columns = heights.first().size
    val low = heights.minOf { it.min() }
    val high = heights.maxOf { it.max() }
    fun fraction(z: Float) = if (high == low) 0.5f else (z - low) / (high - low)
}

internal fun parseBedMesh(root: JSONObject): BedMesh? {
    val data = root.optJSONObject("result")?.optJSONObject("status")?.optJSONObject("bed_mesh")
        ?: return null
    fun JSONArray.coordinate(i: Int) = (opt(i) as? Number)?.toFloat()?.takeIf { it.isFinite() }
    fun matrix(name: String): List<List<Float>>? {
        val grid = data.optJSONArray(name) ?: return null
        val width = grid.optJSONArray(0)?.length() ?: return null
        if (width !in 2..101 || grid.length() !in 2..101) return null
        return List(grid.length()) { row ->
            val values = grid.optJSONArray(row) ?: return null
            if (values.length() != width) return null
            List(width) { col -> values.coordinate(col)?.takeIf { it in -100f..100f } ?: return null }
        }
    }
    fun bounds(): BedMesh.Bounds? {
        val min = data.optJSONArray("mesh_min") ?: return null
        val max = data.optJSONArray("mesh_max") ?: return null
        return BedMesh.Bounds(
            min.coordinate(0) ?: return null, min.coordinate(1) ?: return null,
            max.coordinate(0) ?: return null, max.coordinate(1) ?: return null,
        ).takeIf { it.maxX - it.minX in 0.01f..100000f && it.maxY - it.minY in 0.01f..100000f }
    }
    val probes = matrix("probed_matrix")
    val heights = probes ?: matrix("mesh_matrix") ?: return null
    return BedMesh(heights, data.optString("profile_name").take(80), probes == null, bounds())
}

internal class BedMeshRequest(url: String, apiKey: String?) {
    private val base = MoonrakerClient.normalizeUrl(url)
    private val client = OkHttpClient.Builder().withMoonrakerAuth(base, apiKey)
        .callTimeout(15, TimeUnit.SECONDS).build()
    private val call = client.newCall(Request.Builder().url("$base/printer/objects/query?bed_mesh").build())

    fun cancel() = call.cancel()

    suspend fun fetch(): BedMesh? = withContext(Dispatchers.IO) {
        call.execute().use { response ->
            if (response.code == 404) return@withContext null
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException()
            if (source.request(1024L * 1024)) throw IOException("Unexpected mesh response size")
            parseBedMesh(JSONObject(source.readUtf8()))
        }
    }
}
