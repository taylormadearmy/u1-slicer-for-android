package com.u1.slicer.network

import android.util.Log
import com.u1.slicer.printer.WebcamSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * HTTP client for Moonraker API (Klipper web interface).
 * Used to communicate with Snapmaker U1 printer.
 *
 * Ported from u1-slicer-bridge: moonraker.py
 */
class MoonrakerClient {
    private val TAG = "MoonrakerClient"

    private fun buildClient(apiKey: String?) = OkHttpClient.Builder()
        .withMoonrakerAuth(baseUrl, apiKey)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    // A redirect to a login page must never count as an accepted upload or command.
    private fun buildCommandClient(client: OkHttpClient) = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    var baseUrl: String = ""
        set(value) {
            field = normalizeUrl(value)
        }

    private var client = buildClient(null)
    private var commandClient = buildCommandClient(client)

    internal fun configure(address: String, apiKey: String?) {
        baseUrl = address
        client = buildClient(apiKey)
        commandClient = buildCommandClient(client)
    }

    /**
     * Query every snapshot-capable Moonraker webcam. Each source keeps its own
     * URL variants so endpoint failure cannot select a different camera.
     */
    suspend fun queryWebcamSources(): List<WebcamSource> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext emptyList()
        val monitorUrl = "$baseUrl/server/files/camera/monitor.jpg"
        try {
            val request = Request.Builder().url(url("/server/webcams/list")).get().build()
            val response = client.newCall(request).execute()
            val body = response.body?.string()
            response.close()
            if (response.isSuccessful && body != null) {
                val webcams = org.json.JSONObject(body)
                    .getJSONObject("result")
                    .getJSONArray("webcams")
                val sources = buildList {
                    for (index in 0 until webcams.length()) {
                        val cam = webcams.optJSONObject(index) ?: continue
                        if (!cam.optBoolean("enabled", true)) continue
                        val uid = cam.optString("uid", "").trim()
                        val rawUrl = cam.optString("snapshot_url", "")
                            .ifBlank { cam.optString("snapshotUrl", "") }
                        if (uid.isBlank() || rawUrl.isBlank()) continue
                        val primary = resolveWebcamUrl(rawUrl, keepPort = false)
                        val alternate = resolveWebcamUrl(rawUrl, keepPort = true)
                        val snapshotUrls = listOfNotNull(
                            primary.ifBlank { null },
                            alternate.takeIf { it.isNotBlank() && it != primary },
                        )
                        if (snapshotUrls.isEmpty()) continue
                        add(
                            WebcamSource(
                                uid = uid,
                                name = cam.optString("name", "Camera ${index + 1}").ifBlank { "Camera ${index + 1}" },
                                location = cam.optString("location", ""),
                                service = cam.optString("service", ""),
                                snapshotUrls = snapshotUrls,
                            )
                        )
                    }
                }
                if (sources.isNotEmpty()) {
                    Log.d(TAG, "Discovered ${sources.size} webcam source(s): ${sources.map { it.uid }}")
                    return@withContext sources
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Webcam list unavailable, using legacy fallback: ${e.message}")
        }
        // Legacy fallback: mjpeg-streamer style + monitor.jpg. This is one source,
        // not two selectable cameras.
        listOf(
            WebcamSource(
                uid = LEGACY_WEBCAM_UID,
                name = "Camera",
                location = "",
                service = "legacy",
                snapshotUrls = listOf("$baseUrl/webcam/?action=snapshot", monitorUrl),
                isLegacyFallback = true,
            )
        )
    }

    /**
     * Wake the printer's camera keepalive stream by opening a WebSocket connection
     * and sending camera.start_monitor. Fire-and-forget: returns before the WebSocket
     * handshake completes; the message is sent asynchronously on OkHttp's dispatcher thread.
     * Used to ensure the camera monitor.jpg endpoint is freshly populated.
     */
    suspend fun wakeCamera() = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext
        try {
            val wsUrl = when {
                baseUrl.startsWith("https://") -> "wss://" + baseUrl.removePrefix("https://")
                else -> "ws://" + baseUrl.removePrefix("http://")
            } + "/websocket"
            val request = Request.Builder().url(wsUrl).build()
            client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send("""{"jsonrpc":"2.0","id":1000,"method":"camera.start_monitor","params":{"domain":"lan","interval":0}}""")
                    webSocket.close(1000, null)
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    Log.d(TAG, "wakeCamera failed: ${t.message}")
                }
            })
        } catch (e: Exception) {
            Log.d(TAG, "wakeCamera failed: ${e.message}")
        }
    }

    /** Resolve a possibly-relative webcam URL against baseUrl. Mirrors bridge's _resolve_moonraker_url(). */
    private fun resolveWebcamUrl(value: String, keepPort: Boolean): String {
        if (value.isBlank()) return ""
        // Already absolute
        if (value.startsWith("http://") || value.startsWith("https://")) return value
        // Relative — resolve against base, optionally stripping the port
        return try {
            val base = java.net.URI(baseUrl)
            val host = if (keepPort) base.host + (if (base.port != -1) ":${base.port}" else "")
                       else base.host
            "${base.scheme}://$host/${value.trimStart('/')}"
        } catch (_: Exception) {
            "$baseUrl/${value.trimStart('/')}"
        }
    }

    companion object {
        const val LEGACY_WEBCAM_UID = "__legacy_moonraker_camera__"
        /** Normalizes a printer URL: adds http:// scheme and :7125 port if missing. */
        fun normalizeUrl(raw: String): String {
            var url = raw.trim()
            if (url.isBlank()) return ""
            // Add scheme if missing
            url = when {
                url.startsWith("http://", ignoreCase = true) -> "http://" + url.substringAfter("://")
                url.startsWith("https://", ignoreCase = true) -> "https://" + url.substringAfter("://")
                else -> "http://$url"
            }
            // Add default Moonraker port if no port present
            try {
                val uri = java.net.URI(url)
                if (uri.port == -1) {
                    // Insert :7125 before any path
                    val path = if (uri.rawPath.isNullOrEmpty()) "" else uri.rawPath
                    // URI.host can be null for LAN names containing underscores.
                    // Never turn an invalid name into a request for a host named "null".
                    val host = uri.host ?: uri.rawAuthority?.takeIf { ':' !in it && '@' !in it }
                    if (!host.isNullOrEmpty()) url = "${uri.scheme}://$host:7125$path"
                }
            } catch (_: Exception) { /* keep as-is */ }
            return url.trimEnd('/')
        }

        /**
         * Build a SET_HEATER_TEMPERATURE G-code string clamped to the selected machine profile.
         */
        internal fun buildSetHeaterGcode(
            heater: String,
            targetC: Int,
            maxBedTemperatureC: Int,
            maxNozzleTemperatureC: Int,
        ): String {
            val isBed = heater == "heater_bed"
            val clamped = targetC.coerceIn(
                0,
                if (isBed) maxBedTemperatureC else maxNozzleTemperatureC,
            )
            return "SET_HEATER_TEMPERATURE HEATER=$heater TARGET=$clamped"
        }
    }

    private fun url(path: String): String = "$baseUrl$path"

    /**
     * Test connection to the printer.
     * @return null on success, or a human-readable error string on failure.
     */
    suspend fun testConnection(): String? = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext "No URL configured"
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            return@withContext "URL must start with http:// or https://"
        }
        try {
            val request = Request.Builder().url(url("/server/info")).get().build()
            client.newCall(request).execute().use { response ->
                val code = response.code
                when {
                    code == 401 || code == 403 -> "HTTP $code — check the Moonraker API key in printer settings"
                    !response.isSuccessful -> "HTTP $code — is Moonraker running on this address?"
                    isMoonrakerInfo(response.body) -> null
                    else -> "Expected Moonraker server information. Check the printer URL and port."
                }
            }
        } catch (e: java.net.ConnectException) {
            "Connection refused — check IP and port (Moonraker default: 7125)"
        } catch (e: java.net.SocketTimeoutException) {
            "Timed out — check printer is on and reachable"
        } catch (e: java.net.UnknownHostException) {
            "Unknown host — check URL"
        } catch (e: Exception) {
            Log.w(TAG, "Connection test failed: ${e.message}")
            e.message?.take(100) ?: "Connection failed"
        }
    }

    /** Web frontends and proxy login pages can return HTTP 200 for every path. */
    private fun isMoonrakerInfo(body: ResponseBody?): Boolean {
        if (body == null || body.source().request(1024L * 1024 + 1)) return false
        val envelope = try {
            JSONObject(body.string())
        } catch (_: org.json.JSONException) {
            return false
        }
        if (!envelope.isNull("error")) return false
        val info = envelope.optJSONObject("result") ?: return false
        // Klippy can be disconnected while Moonraker itself is healthy.
        return info.opt("klippy_connected") is Boolean ||
            !(info.opt("klippy_state") as? String).isNullOrBlank() ||
            !(info.opt("moonraker_version") as? String).isNullOrBlank() ||
            (info.optJSONArray("api_version")?.length() ?: 0) > 0
    }

    /**
     * Returns the URL to the paxx12 extended-firmware remote screen endpoint, or null if
     * the host cannot be determined from [baseUrl].
     * The screen is served by nginx on port 80 (not Moonraker's 7125).
     */
    fun remoteScreenUrl(): String? {
        if (baseUrl.isBlank()) return null
        return try {
            val uri = java.net.URI(baseUrl)
            "${uri.scheme}://${uri.host}/screen/"
        } catch (_: Exception) { null }
    }

    /**
     * Probes `http://<host>/screen/` (paxx12 extended firmware).
     * @return true if the endpoint responds with HTTP 2xx, false otherwise.
     */
    suspend fun probeRemoteScreen(): Boolean = withContext(Dispatchers.IO) {
        val screenUrl = remoteScreenUrl() ?: return@withContext false
        try {
            val shortClient = OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .build()
            val response = shortClient.newCall(Request.Builder().url(screenUrl).get().build()).execute()
            val ok = response.isSuccessful
            response.close()
            ok
        } catch (_: Exception) { false }
    }

    /**
     * Get printer status: temps, state, progress.
     */
    suspend fun getStatus(): PrinterStatus = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext PrinterStatus(state = "disconnected", progress = 0f)
        try {
            val queryParams = "print_stats&virtual_sdcard&heater_bed&extruder&extruder1&extruder2&extruder3"
            val request = Request.Builder()
                .url(url("/printer/objects/query?$queryParams"))
                .get().build()
            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                response.close()
                return@withContext PrinterStatus(state = "error", progress = 0f)
            }

            val json = JSONObject(response.body?.string() ?: "{}")
            response.close()
            val result = json.optJSONObject("result")?.optJSONObject("status")
                ?: return@withContext PrinterStatus(state = "standby", progress = 0f)

            val printStats = result.optJSONObject("print_stats")
            val virtualSdcard = result.optJSONObject("virtual_sdcard")
            val heaterBed = result.optJSONObject("heater_bed")
            val extruder = result.optJSONObject("extruder")

            val extruders = (0..3).mapNotNull { i ->
                val head = (if (i == 0) extruder else result.optJSONObject("extruder$i"))
                    ?: return@mapNotNull null
                val target = head.optDouble("target", 0.0)
                ExtruderStatus(
                    index = i,
                    temp = head.optDouble("temperature", 0.0).toFloat(),
                    target = target.toFloat(),
                    active = target > 0,
                    maintenance = parseToolheadMaintenance(head),
                )
            }

            // Prefer virtual_sdcard.progress — it tracks actual file read position and
            // stays accurate throughout the print.  print_stats.progress can stick at 0
            // on some Moonraker/Klipper builds (B33).  Fall back to print_stats.progress
            // if virtual_sdcard is absent (older firmware).
            val progress = (virtualSdcard?.optDouble("progress")?.takeIf { it.isFinite() }
                ?: printStats?.optDouble("progress")?.takeIf { it.isFinite() })?.toFloat() ?: 0f
            val fileSize = virtualSdcard?.opt("file_size")?.toString()?.toLongOrNull()?.takeIf { it > 0 }
            val filePosition = virtualSdcard?.opt("file_position")?.toString()?.toLongOrNull()
                ?.takeIf { it >= 0 && (fileSize == null || it <= fileSize) }
            PrinterStatus(
                state = printStats?.optString("state", "standby") ?: "standby",
                progress = progress,
                filePosition = filePosition,
                fileSize = fileSize,
                filename = printStats?.optString("filename", "") ?: "",
                printDuration = printStats?.optDouble("print_duration", 0.0)?.toFloat() ?: 0f,
                filamentUsed = printStats?.optDouble("filament_used", 0.0)?.toFloat() ?: 0f,
                nozzleTemp = extruder?.optDouble("temperature", 0.0)?.toFloat() ?: 0f,
                nozzleTarget = extruder?.optDouble("target", 0.0)?.toFloat() ?: 0f,
                bedTemp = heaterBed?.optDouble("temperature", 0.0)?.toFloat() ?: 0f,
                bedTarget = heaterBed?.optDouble("target", 0.0)?.toFloat() ?: 0f,
                extruders = extruders
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to get status: ${e.message}")
            PrinterStatus(state = "disconnected", progress = 0f)
        }
    }

    /**
     * Query per-extruder filament information from the printer.
     * Primary source: print_task_config (Snapmaker U1 firmware).
     * Fallback: AFC (Automatic Filament Changer) Klipper objects.
     * Returns null if neither source is available.
     */
    suspend fun queryFilamentSlots(): List<FilamentSlot>? = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext null
        // Try print_task_config first (native Snapmaker U1 source)
        val fromTask = queryPrintTaskConfig()
        if (!fromTask.isNullOrEmpty()) return@withContext fromTask
        // Fallback to AFC
        queryAfcSlots()
    }

    private fun queryPrintTaskConfig(): List<FilamentSlot>? {
        return try {
            val request = Request.Builder()
                .url(url("/printer/objects/query?print_task_config=&filament_detect="))
                .get().build()
            val response = client.newCall(request).execute()
            if (!response.isSuccessful) { response.close(); return null }
            val json = JSONObject(response.body?.string() ?: "{}")
            response.close()

            val status = json.optJSONObject("result")?.optJSONObject("status") ?: return null
            val ptc = status.optJSONObject("print_task_config") ?: return null

            val colors = ptc.optJSONArray("filament_color_rgba")
            val types = ptc.optJSONArray("filament_type")
            val subTypes = ptc.optJSONArray("filament_sub_type")
            val vendors = ptc.optJSONArray("filament_vendor")
            val exist = ptc.optJSONArray("filament_exist")

            if (colors == null || colors.length() == 0) return null

            val slots = mutableListOf<FilamentSlot>()
            for (i in 0 until colors.length()) {
                val rgba = colors.optString(i, "")
                val loaded = exist?.optInt(i, 0) != 0
                slots.add(FilamentSlot(
                    index = i,
                    label = "E${i + 1}",
                    color = normalizeRgbaHex(rgba),
                    loaded = loaded,
                    materialType = normalizeMaterialType(types?.optString(i, "PLA") ?: "PLA"),
                    subType = subTypes?.optString(i, "") ?: "",
                    manufacturer = vendors?.optString(i, "") ?: ""
                ))
            }
            slots.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            Log.w(TAG, "print_task_config query failed: ${e.message}")
            null
        }
    }

    private fun queryAfcSlots(): List<FilamentSlot>? {
        return try {
            // Discover AFC objects via /printer/objects/list
            val listReq = Request.Builder().url(url("/printer/objects/list")).get().build()
            val listResp = client.newCall(listReq).execute()
            if (!listResp.isSuccessful) { listResp.close(); return null }
            val listJson = JSONObject(listResp.body?.string() ?: "{}")
            listResp.close()

            val objects = listJson.optJSONObject("result")?.optJSONArray("objects") ?: return null
            val afcObjects = mutableListOf<String>()
            for (i in 0 until objects.length()) {
                val name = objects.optString(i)
                if (name.startsWith("AFC_stepper ") || name.startsWith("AFC ")) {
                    afcObjects.add(name)
                }
            }
            if (afcObjects.isEmpty()) return null

            // Query all AFC objects at once
            val queryStr = afcObjects.joinToString("&") { java.net.URLEncoder.encode(it, "UTF-8") + "=" }
            val afcReq = Request.Builder().url(url("/printer/objects/query?$queryStr")).get().build()
            val afcResp = client.newCall(afcReq).execute()
            if (!afcResp.isSuccessful) { afcResp.close(); return null }
            val afcJson = JSONObject(afcResp.body?.string() ?: "{}")
            afcResp.close()

            val afcStatus = afcJson.optJSONObject("result")?.optJSONObject("status") ?: return null
            val slots = mutableListOf<FilamentSlot>()
            var idx = 0
            for (objName in afcObjects) {
                val obj = afcStatus.optJSONObject(objName) ?: continue
                val color = obj.optString("color", "").let {
                    if (it.isNotBlank()) "#${it.uppercase().trimStart('#')}" else "#808080"
                }
                val material = normalizeMaterialType(obj.optString("material", "PLA"))
                val loaded = obj.optBoolean("load_state", false) ||
                             obj.optString("status", "") == "Loaded"
                val laneNum = objName.substringAfterLast(" ").filter { it.isDigit() }
                slots.add(FilamentSlot(
                    index = idx++,
                    label = if (laneNum.isNotEmpty()) "E$laneNum" else "E${idx}",
                    color = color,
                    loaded = loaded,
                    materialType = material
                ))
            }
            slots.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            Log.w(TAG, "AFC query failed: ${e.message}")
            null
        }
    }

    /** Convert Bambu RGBA hex (e.g. "E72F1DFF") to #RRGGBB */
    private fun normalizeRgbaHex(rgba: String): String {
        val cleaned = rgba.trimStart('#').uppercase()
        return when {
            cleaned.length == 8 -> "#${cleaned.take(6)}"  // RRGGBBAA → #RRGGBB
            cleaned.length == 6 -> "#$cleaned"
            else -> "#808080"
        }
    }

    /** Normalize material type strings to canonical forms */
    private fun normalizeMaterialType(raw: String): String {
        return when (raw.uppercase().trim()) {
            "PLA+", "PLA PLUS", "PLAP" -> "PLA"
            "PET-G", "PETG-", "PETG+" -> "PETG"
            "ABS+", "ABS PLUS" -> "ABS"
            "FLEX", "TPU95A", "TPU87A" -> "TPU"
            "HIPS-", "HIPS+" -> "HIPS"
            else -> raw.trim().ifEmpty { "PLA" }
        }
    }

    /**
     * Upload a G-code file to the printer.
     */
    suspend fun uploadGcode(file: File, filename: String): Boolean = withContext(Dispatchers.IO) {
        if (filename.isBlank() || !file.isFile || file.length() == 0L) return@withContext false
        try {
            val fileSizeMb = file.length() / (1024 * 1024)
            val timeout = maxOf(30L, minOf(300L, fileSizeMb))

            val uploadClient = commandClient.newBuilder()
                .writeTimeout(timeout, TimeUnit.SECONDS)
                .readTimeout(timeout, TimeUnit.SECONDS)
                .build()

            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", filename,
                    file.asRequestBody("application/octet-stream".toMediaType()))
                .build()

            val request = Request.Builder()
                .url(url("/server/files/upload"))
                .post(body)
                .build()

            val response = uploadClient.newCall(request).execute()
            val ok = response.isSuccessful
            response.close()
            Log.i(TAG, "Upload ${if (ok) "success" else "failed"}: $filename")
            ok
        } catch (e: Exception) {
            Log.e(TAG, "Upload failed: ${e.message}")
            false
        }
    }

    /**
     * Start printing a previously uploaded file.
     */
    suspend fun startPrint(filename: String): Boolean = withContext(Dispatchers.IO) {
        filename.isNotBlank() && postCommand("/printer/print/start", filename)
    }

    suspend fun pausePrint(): Boolean = withContext(Dispatchers.IO) {
        postCommand("/printer/print/pause")
    }

    suspend fun resumePrint(): Boolean = withContext(Dispatchers.IO) {
        postCommand("/printer/print/resume")
    }

    suspend fun cancelPrint(): Boolean = withContext(Dispatchers.IO) {
        postCommand("/printer/print/cancel")
    }

    suspend fun getLedState(): Boolean? = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext null
        try {
            val request = Request.Builder()
                .url(url("/printer/objects/query?led%20cavity_led"))
                .get().build()
            val response = client.newCall(request).execute()
            val body = response.body?.string()
            response.close()
            if (!response.isSuccessful || body == null) return@withContext null
            val result = JSONObject(body).optJSONObject("result")?.optJSONObject("status")
            val ledObj = result?.optJSONObject("led cavity_led") ?: return@withContext null
            val colorData = ledObj.optJSONArray("color_data")
            if (colorData != null && colorData.length() > 0) {
                val rgba = colorData.getJSONArray(0)
                // W channel is index 3 for RGBW
                val w = if (rgba.length() > 3) rgba.getDouble(3) else 0.0
                w > 0
            } else null
        } catch (e: Exception) {
            Log.d(TAG, "LED state query failed: ${e.message}")
            null
        }
    }

    suspend fun setLed(on: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext false
        val white = if (on) "1.0" else "0"
        val script = "SET_LED LED=cavity_led WHITE=$white RED=0 GREEN=0 BLUE=0"
        try {
            val body = JSONObject().put("script", script).toString()
                .toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url(url("/printer/gcode/script"))
                .post(body)
                .build()
            val response = commandClient.newCall(request).execute()
            val ok = response.isSuccessful
            response.close()
            ok
        } catch (e: Exception) {
            Log.w(TAG, "Set LED failed: ${e.message}")
            false
        }
    }

    /**
     * Send an arbitrary G-code script to the printer via Moonraker's /printer/gcode/script endpoint.
     */
    suspend fun sendGcode(gcode: String): Boolean = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext false
        try {
            val body = org.json.JSONObject().put("script", gcode).toString()
                .toRequestBody("application/json".toMediaType())
            val response = commandClient.newCall(
                Request.Builder().url("$baseUrl/printer/gcode/script").post(body).build()
            ).execute()
            val ok = response.isSuccessful
            response.close()
            ok
        } catch (e: Exception) {
            Log.w(TAG, "sendGcode failed: ${e.message}")
            false
        }
    }

    /**
     * Set a heater to a target temperature using Klipper's SET_HEATER_TEMPERATURE command.
     * @param heater  Klipper heater name: "heater_bed", "extruder", "extruder1", etc.
     * @param targetC Target temperature in Celsius (clamped to safe range).
     */
    suspend fun setHeaterTemperature(
        heater: String,
        targetC: Int,
        maxBedTemperatureC: Int,
        maxNozzleTemperatureC: Int,
    ): Boolean = sendGcode(
        buildSetHeaterGcode(heater, targetC, maxBedTemperatureC, maxNozzleTemperatureC)
    )

    private fun postCommand(path: String, filename: String? = null): Boolean {
        return try {
            val endpoint = url(path).toHttpUrl().newBuilder()
            if (filename != null) endpoint.addQueryParameter("filename", filename)
            val request = Request.Builder()
                .url(endpoint.build())
                .post(ByteArray(0).toRequestBody(null))
                .build()
            commandClient.newCall(request).execute().use { it.isSuccessful }
        } catch (e: Exception) {
            Log.w(TAG, "Command failed ($path): ${e.message}")
            false
        }
    }
}
