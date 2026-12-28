package com.u1.slicer

import com.u1.slicer.network.UpdateChecker
import org.junit.Assert.*
import org.junit.Test

class AppInfoTest {
    private val now = DAY_MS * 100

    @Test fun remindersRequireFiveSuccessfulSlices() {
        assertFalse(supportDue(4, false, 0, now))
        assertTrue(supportDue(5, false, 0, now))
        assertFalse(supportDue(500, true, 0, now))
    }

    @Test fun remindersRespectThirtyFullDaysAndClockChanges() {
        assertFalse(supportDue(5, false, now + 1, now))
        assertFalse(supportDue(5, false, now - 30 * DAY_MS + 1, now))
        assertTrue(supportDue(5, false, now - 30 * DAY_MS, now))
        assertFalse(supportDue(5, true, now - 31 * DAY_MS, now))
    }

    @Test fun automaticUpdatesAreOptionalAndRateLimited() {
        assertFalse(updateDue(false, 0, now))
        assertTrue(updateDue(true, 0, now))
        assertFalse(updateDue(true, now - DAY_MS + 1, now))
        assertTrue(updateDue(true, now - DAY_MS, now))
        assertTrue(updateDue(true, now + DAY_MS, now))
    }

    @Test fun stableReleaseReplacesSameVersionBeta() {
        assertTrue(UpdateChecker.isNewer("6.0.0", "6.0.0-beta"))
        assertFalse(UpdateChecker.isNewer("6.0.0", "6.0.1-beta"))
        assertFalse(UpdateChecker.isNewer("6.0.0-beta", "6.0.0-beta"))
        assertFalse(UpdateChecker.isNewer("5.0.15", "5.0.15-v6-mainline-test"))
    }
}
