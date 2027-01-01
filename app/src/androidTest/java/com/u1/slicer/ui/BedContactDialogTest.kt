package com.u1.slicer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.u1.slicer.data.PerObjectPose
import com.u1.slicer.model.BedContact
import com.u1.slicer.model.BedContactComparison
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BedContactDialogTest {
    @get:Rule val compose = createComposeRule()
    private val current = BedContact(10.0, 30f, PerObjectPose())
    private val best = BedContact(30.0, 10f, PerObjectPose(rotXDeg = 90f))
    private var applied: PerObjectPose? = null
    private var dismissed = false

    private fun show(suggested: BedContact?) {
        compose.setContent {
            MaterialTheme {
                BedContactDialog(false, BedContactComparison(current, suggested), { dismissed = true }) {
                    applied = it
                }
            }
        }
    }

    @Test fun applyingRequiresExplicitAction() {
        show(best)
        compose.onNodeWithText("Suggested", substring = true).assertIsDisplayed()
        assertNull(applied)
        compose.onNodeWithText("Apply rotation").performClick()
        compose.runOnIdle { assertEquals(best.pose, applied) }
    }

    @Test fun dismissLeavesPoseAlone() {
        show(best)
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(dismissed); assertNull(applied) }
    }

    @Test fun noChangeWhenCurrentIsBest() {
        show(current)
        compose.onNodeWithText("Apply rotation").assertDoesNotExist()
        compose.onNodeWithText("Keep this side", substring = true).assertIsDisplayed()
    }
}
