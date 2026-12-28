package com.u1.slicer

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.u1.slicer.ui.SettingsScreen
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AppInfoUiTest {
    @get:Rule val compose = createComposeRule()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as U1SlicerApplication
    private val prefs = app.getSharedPreferences("app_info_test", Context.MODE_PRIVATE)

    @Test fun settingsStartsWithVersionUpdatesAndSupport() {
        val store = ViewModelStore()
        try {
            val vm = SlicerViewModel(app).also { store.put("slicer", it) }
            compose.setContent { MaterialTheme { SettingsScreen(vm) } }
            for (label in listOf("v${BuildConfig.VERSION_NAME}", "Check for Updates", "☕  Buy Me a Coffee")) {
                compose.onNodeWithText(label).assertIsDisplayed()
            }
            compose.onNodeWithText("What’s new in v6").assertIsDisplayed().performClick()
            compose.onNodeWithText("Prepare and Smart Paint").assertIsDisplayed()
            compose.onNodeWithText("Done").performClick()
            compose.onNodeWithText("Check for Updates").assertIsDisplayed()
        } finally {
            compose.runOnIdle { store.clear() }
        }
    }

    @Test fun laterSurvivesRestartAndSuppressesUploadPrompt() = dismiss("Maybe later", false)
    @Test fun supporterOptOutPersists() = dismiss("Already supported? Thank you!", true)
    @Test fun neverAskPersists() = dismiss("Don’t ask again", true)
    @Test fun uploadOnlyAllowsPermanentOptOut() = dismiss("Turn off support reminders", true, true)

    private fun dismiss(label: String, permanent: Boolean, upload: Boolean = false) {
        prefs.edit().clear().commit()
        val info = AppInfo(prefs)
        repeat(4) { info.recordSlice() }
        assertFalse(info.claimReminder())
        info.recordSlice()
        compose.setContent { MaterialTheme { SupportReminder(upload, info) } }
        compose.onNodeWithText(label).assertIsDisplayed().performClick()
        compose.onNodeWithText(label).assertDoesNotExist()
        val reopened = AppInfo(prefs)
        assertEquals(permanent, reopened.muted)
        assertFalse(reopened.claimReminder())
        prefs.edit().putLong("lastPrompt", System.currentTimeMillis() - 31 * DAY_MS).commit()
        assertEquals(!permanent, reopened.claimReminder())
    }
}
