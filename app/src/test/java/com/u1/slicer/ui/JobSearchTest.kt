package com.u1.slicer.ui

import com.u1.slicer.data.SliceJob
import org.junit.Assert.assertEquals
import org.junit.Test

class JobSearchTest {
    private val job = SliceJob(
        id = 3, modelName = "Badge.3mf", gcodePath = "output.gcode", totalLayers = 12,
        estimatedTimeSeconds = 100f, estimatedFilamentMm = 5f, layerHeight = 0.2f,
        fillDensity = 0.2f, nozzleTemp = 220, bedTemp = 60, supportEnabled = false, filamentType = "PLA"
    )
    private val jobs = listOf(job, job.copy(id = 2, modelName = "Gear.stl"), job.copy(id = 1))

    @Test fun matchesByNameKeepingOrderAndDistinctJobs() {
        assertEquals(listOf(3L, 1L), filterJobs(jobs, "  BADge ").map { it.id })
        assertEquals(jobs, filterJobs(jobs, " "))
        assertEquals(emptyList<SliceJob>(), filterJobs(jobs, "output.gcode"))
    }
}
