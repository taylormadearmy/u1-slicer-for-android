package com.u1.slicer.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TemporarySlicesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun cleanupPreservesDurableAndLiveFilesAndReportsFailures() {
        val cache = folder.newFolder("cache")
        val keep = listOf("files/jobs/source.stl", "files/jobs/result.gcode", "files/datastore/settings",
            "files/machine_profiles/preset.json", "files/session", "cache/transient/work.3mf",
            "cache/unknown.gcode", "cache/validation-machine-abc.json", "cache/project-filaments-1.3mf")
        keep.forEach { File(folder.root, it).apply { parentFile.mkdirs(); writeText("saved") } }
        val old = File(cache, "validation-machine-123.gcode").apply { writeText("old"); setLastModified(10000) }
        val locked = File(cache, "project-filaments-123.3mf").apply { writeText("old"); setLastModified(10000) }
        assertTrue(clearTemporarySlices(cache, 20000, { true }).contains("Retry"))
        assertTrue(old.exists())
        val result = clearTemporarySlices(cache, 20000, { false }) { it != locked && it.delete() }
        assertEquals("Cleared 1 temporary files. Could not remove 1.", result)
        assertFalse(old.exists())
        assertTrue(locked.exists())
        keep.forEach { assertEquals("saved", File(folder.root, it).readText()) }
        File(folder.root, keep.first()).appendText(" edited")
        assertEquals("saved edited", File(folder.root, keep.first()).readText())
    }
}
