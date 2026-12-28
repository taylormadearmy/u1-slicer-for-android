package com.u1.slicer

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.u1.slicer.network.UpdateChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal const val DAY_MS = 86_400_000L

internal fun supportDue(slices: Int, muted: Boolean, last: Long, now: Long): Boolean =
    !muted && slices >= 5 && (last == 0L || now - last >= 30 * DAY_MS)

internal fun updateDue(enabled: Boolean, last: Long, now: Long): Boolean =
    enabled && (last == 0L || now < last || now - last >= DAY_MS)

internal sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class Available(val version: String, val downloadUrl: String, val releaseUrl: String) : UpdateCheckState
    data object UpToDate : UpdateCheckState
    data object Error : UpdateCheckState
}

@Composable
internal fun appInfo() = (LocalContext.current.applicationContext as U1SlicerApplication).container.appInfo

internal class AppInfo(private val prefs: android.content.SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("app_info", Context.MODE_PRIVATE))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var muted by mutableStateOf(prefs.getBoolean("muted", false))
        private set
    var showHighlights by mutableStateOf(!prefs.getBoolean("seen_v6", false))
        private set
    var automatic by mutableStateOf(prefs.getBoolean("auto", true))
        private set
    var update by mutableStateOf<UpdateCheckState>(cachedRelease() ?: UpdateCheckState.Idle)
        private set

    private fun cachedRelease(): UpdateCheckState.Available? {
        val version = prefs.getString("version", null) ?: return null
        if (!UpdateChecker.isNewer(version, BuildConfig.VERSION_NAME)) return null
        return UpdateCheckState.Available(version, prefs.getString("download", null) ?: return null,
            prefs.getString("notes", "").orEmpty())
    }

    fun recordSlice() {
        prefs.edit().putInt("slices", (prefs.getInt("slices", 0) + 1).coerceAtMost(5)).apply()
    }

    fun claimReminder(): Boolean {
        val now = System.currentTimeMillis()
        if (!supportDue(prefs.getInt("slices", 0), muted, prefs.getLong("lastPrompt", 0), now)) return false
        prefs.edit().putLong("lastPrompt", now).apply()
        return true
    }

    fun mute() {
        muted = true
        prefs.edit().putBoolean("muted", true).apply()
    }

    fun dismissHighlights() {
        showHighlights = false
        prefs.edit().putBoolean("seen_v6", true).apply()
    }

    fun automaticChecks(enabled: Boolean) {
        automatic = enabled
        prefs.edit().putBoolean("auto", enabled).apply()
        if (enabled) check()
    }

    fun check(manual: Boolean = false) {
        if (update == UpdateCheckState.Checking) return
        val now = System.currentTimeMillis()
        val key = "checked_" + BuildConfig.VERSION_NAME
        if (!manual && !updateDue(automatic, prefs.getLong(key, 0), now)) return
        val previous = cachedRelease()
        update = UpdateCheckState.Checking
        prefs.edit().putLong(key, now).apply()
        scope.launch {
            UpdateChecker.checkForUpdate(BuildConfig.VERSION_NAME).fold(
                onSuccess = { release ->
                    prefs.edit().putString("version", release?.version).putString("download", release?.downloadUrl)
                        .putString("notes", release?.releaseUrl).apply()
                    update = cachedRelease() ?: UpdateCheckState.UpToDate
                },
                onFailure = {
                    update = previous ?: if (manual) UpdateCheckState.Error else UpdateCheckState.Idle
                },
            )
        }
    }
}
