package com.u1.slicer.network

import org.json.JSONObject

/** U1 firmware includes these in the existing full extruder objects query. */
internal fun parseToolheadMaintenance(head: JSONObject): ToolheadMaintenance? {
    fun counter(key: String) = head.opt(key)?.toString()?.toLongOrNull()?.takeIf { it >= 0 }

    val switches = counter("switch_count") ?: return null
    // A firmware reset can leave an older service marker above the current total.
    val lastService = counter("last_maintenance_count")?.takeIf { it <= switches }
    return ToolheadMaintenance(
        switches = switches,
        switchesSinceMaintenance = lastService?.let { switches - it },
        retries = counter("retry_count"),
        errors = counter("error_count"),
    )
}
