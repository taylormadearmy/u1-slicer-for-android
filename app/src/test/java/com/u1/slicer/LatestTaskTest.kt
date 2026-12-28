package com.u1.slicer

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LatestTaskTest {
    @Test fun replacingPreviewSuppressesOldResultEvenWhenAlreadyQueued() = runTest {
        val task = LatestTask()
        val parsed = CompletableDeferred<String>()
        val results = mutableListOf<String>()
        task.launch(this) { results.add(parsed.await()) }
        testScheduler.runCurrent()
        parsed.complete("old")
        task.launch(this) { results.add("new") }
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("new"), results)
    }

    @Test fun resetDoesNotTurnCancelledPaintingIntoAnError() = runTest {
        val task = LatestTask()
        val pending = CompletableDeferred<Unit>()
        var state = "running"
        task.launch(this) {
            try {
                pending.await()
                state = "painted"
            } catch (error: Exception) {
                ensureActive()
                state = "error"
            }
        }
        testScheduler.runCurrent()
        task.cancel()
        state = "idle"
        testScheduler.advanceUntilIdle()
        assertEquals("idle", state)
    }
}
