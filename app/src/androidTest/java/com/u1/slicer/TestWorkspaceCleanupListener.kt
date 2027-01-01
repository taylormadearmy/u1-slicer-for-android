package com.u1.slicer

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.runner.Description
import org.junit.runner.Result
import org.junit.runner.notification.RunListener
import java.io.File

/** Orchestrator kills each test process, but leaves its large model workspaces on disk. */
class TestWorkspaceCleanupListener : RunListener() {
    // The empty Compose test host can otherwise be stopped before its first
    // composition on an unattended test phone. Never unlock the device or
    // expose a production activity. Only opt in for synthetic UI fixtures.
    private val testHost = ActivityLifecycleCallback { activity, stage ->
        if (stage == Stage.CREATED && activity.javaClass == androidx.activity.ComponentActivity::class.java &&
            android.os.Build.VERSION.SDK_INT >= 27) {
            activity.setShowWhenLocked(true)
            activity.setTurnScreenOn(true)
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun testRunStarted(description: Description) {
        if (InstrumentationRegistry.getArguments().getString("showComposeFixtures") == "true") {
            ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(testHost)
        }
    }

    override fun testRunFinished(result: Result) {
        ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(testHost)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sessionId = DiagnosticsStore(context).sessionId
        for (root in listOf(context.filesDir, context.cacheDir)) {
            val workspace = File(root, "transient/$sessionId")
            check(workspace.deleteRecursively()) { "Could not remove test workspace $workspace" }
        }
    }
}
