package com.u1.slicer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/** Replace pending work before it can resume on Main and publish obsolete UI state. */
internal class LatestTask {
    private val current = AtomicReference<Job?>()

    fun launch(scope: CoroutineScope, block: suspend CoroutineScope.() -> Unit) {
        val next = scope.launch(start = CoroutineStart.LAZY, block = block)
        current.getAndSet(next)?.cancel()
        next.invokeOnCompletion { current.compareAndSet(next, null) }
        next.start()
    }

    fun cancel() {
        current.getAndSet(null)?.cancel()
    }
}
