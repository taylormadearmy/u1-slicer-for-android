package com.u1.slicer.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.u1.slicer.data.BackupOperation
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test

class BackupFeedbackTest {
    @get:Rule val compose = createComposeRule()

    @Test fun successAppearsOnlyAfterConfirmedImportFinishes() {
        val gate = CompletableDeferred<Unit>()
        lateinit var backup: BackupOperation
        compose.setContent {
            val scope = rememberCoroutineScope()
            backup = remember { BackupOperation(scope) }
            BackupFeedback(backup.status.collectAsState().value, "", backup::reset) {
                backup.confirm { gate.await() }
            }
        }
        compose.runOnIdle { backup.preview { """{"version":1,"printerUrl":"printer"}""".byteInputStream() } }
        compose.waitUntil(5000) { backup.status.value.preview != null }
        compose.onNodeWithText("Import").performClick()
        compose.onNodeWithText("Importing...").assertIsDisplayed()
        compose.onNodeWithText("Settings imported").assertDoesNotExist()
        gate.complete(Unit)
        compose.waitUntil(5000) { !backup.status.value.busy }
        compose.onNodeWithText("Settings imported").assertIsDisplayed()
    }
}
