package com.u1.slicer.network

import com.u1.slicer.data.HostType
import com.u1.slicer.data.Printer
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val RECENT_LIMIT = 20

internal data class PrinterJob(
    val filename: String,
    val outcome: String,
    val startedMillis: Long?,
    val printSeconds: Long?,
    val filamentMm: Double?,
    val endedMillis: Long? = null,
    val elapsedSeconds: Long? = null,
    val estimatedSeconds: Long? = null,
    val layers: Int? = null,
)

internal data class HistorySelection(
    val jobs: List<PrinterJob>,
    val completed: Int,
    val finished: Int,
    val printSeconds: Long?,
    val filamentMm: Double?,
)

/** Keep the printer's counters separate from the subset loaded in this dialog. */
internal fun PrinterHistory.selectJobs(query: String, outcome: String?): HistorySelection {
    val search = query.trim()
    val jobs = recent.filter {
        (outcome == null || it.outcome == outcome) && it.filename.contains(search, ignoreCase = true)
    }
    val finished = jobs.count { it.outcome != "In progress" && it.outcome != "Unknown status" }
    // A missing measurement would make a sum look more precise than the source data.
    val durations = jobs.mapNotNull { it.printSeconds }
    val lengths = jobs.mapNotNull { it.filamentMm }
    val seconds = durations.takeIf { it.isNotEmpty() && it.size == jobs.size }
        ?.sumOf { it.toBigInteger() }?.takeIf { it.bitLength() <= 63 }?.toLong()
    val filament = lengths.takeIf { it.isNotEmpty() && it.size == jobs.size }?.sum()?.takeIf { it.isFinite() }
    return HistorySelection(jobs, jobs.count { it.outcome == "Completed" }, finished,
        seconds, filament)
}

internal data class PrinterTotals(
    val jobs: Long?,
    val printSeconds: Long?,
    val filamentMm: Double?,
    val longestPrintSeconds: Long?,
)

internal data class PrinterHistory(val recent: List<PrinterJob>, val totals: PrinterTotals?)

/** Only use fixed messages. HTTP bodies and parsing exceptions can contain private metadata. */
internal class HistoryUnavailable(message: String) : IOException(message)

private fun JSONObject.amount(key: String): Double? =
    (opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() && it >= 0 && it < Long.MAX_VALUE }

private fun JSONObject.timestamp(key: String) =
    amount(key)?.times(1000)?.takeIf { it > 0 && it < Long.MAX_VALUE }?.toLong()

private fun recentJobs(result: JSONObject): List<PrinterJob> {
    val jobs = result.getJSONArray("jobs")
    return (0 until minOf(jobs.length(), RECENT_LIMIT)).mapNotNull { index ->
        val job = jobs.optJSONObject(index) ?: return@mapNotNull null
        val filename = (job.opt("filename") as? String)
            ?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.take(256)?.filterNot { it.isISOControl() }
            ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val outcome = when (job.optString("status")) {
            "completed" -> "Completed"
            "in_progress" -> "In progress"
            "cancelled" -> "Cancelled"
            "error" -> "Failed"
            "klippy_shutdown" -> "Printer shutdown"
            "klippy_disconnect" -> "Disconnected"
            "interrupted" -> "Interrupted"
            else -> "Unknown status"
        }
        val start = job.timestamp("start_time")
        val duration = job.amount("print_duration")?.toLong()
        val metadata = job.optJSONObject("metadata")
        PrinterJob(
            filename, outcome,
            start, duration,
            job.amount("filament_used"),
            job.timestamp("end_time")?.takeIf { outcome != "In progress" && (start == null || it >= start) },
            job.amount("total_duration")?.toLong()?.takeIf { duration == null || it >= duration },
            metadata?.amount("estimated_time")?.toLong()?.takeIf { it > 0 },
            metadata?.amount("layer_count")?.takeIf { it in 1.0..Int.MAX_VALUE.toDouble() && it % 1.0 == 0.0 }?.toInt(),
        )
    }
}

private fun printerTotals(result: JSONObject): PrinterTotals? {
    val totals = result.optJSONObject("job_totals") ?: return null
    return PrinterTotals(
        totals.amount("total_jobs")?.takeIf { it % 1.0 == 0.0 }?.toLong(),
        totals.amount("total_print_time")?.toLong(),
        totals.amount("total_filament_used"),
        totals.amount("longest_print")?.toLong(),
    ).takeUnless { it.jobs == null && it.printSeconds == null && it.filamentMm == null && it.longestPrintSeconds == null }
}

/** Read-only endpoints from https://moonraker.readthedocs.io/en/latest/external_api/history/ */
internal suspend fun loadPrinterHistory(printer: Printer): PrinterHistory {
    require(printer.hostType == HostType.MOONRAKER && printer.moonrakerUrl.isNotBlank())
    val address = MoonrakerClient.normalizeUrl(printer.moonrakerUrl)
    val base = address.toHttpUrl()
    require(base.username.isEmpty() && base.password.isEmpty() && base.query == null && base.fragment == null)
    val client = OkHttpClient.Builder().withMoonrakerAuth(address, printer.apiKey)
        .followRedirects(false).followSslRedirects(false)
        .callTimeout(15, TimeUnit.SECONDS).build()

    suspend fun <T> read(url: HttpUrl, parse: (JSONObject) -> T): T =
        client.readMoonrakerFile(url) { response ->
            when (response.code) {
                401, 403 -> throw HistoryUnavailable("Check the Moonraker API key in printer settings.")
                404, 405 -> throw HistoryUnavailable("Print history is unavailable on this printer.")
                200 -> Unit
                else -> throw IOException()
            }
            val body = response.body ?: throw IOException()
            if (body.source().request(2L * 1024 * 1024 + 1)) {
                throw HistoryUnavailable("The printer returned too much history to display.")
            }
            parse(JSONObject(body.string()).getJSONObject("result"))
        }

    val jobs = read(base.newBuilder().addPathSegments("server/history/list")
        .addQueryParameter("limit", RECENT_LIMIT.toString()).addQueryParameter("order", "desc")
        .build(), ::recentJobs)
    // Some firmware exposes the job list without aggregate counters.
    val totals = try {
        read(base.newBuilder().addPathSegments("server/history/totals").build(), ::printerTotals)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
    return PrinterHistory(jobs, totals)
}
