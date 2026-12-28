package com.u1.slicer.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class BackupOperationTest {
    private suspend fun BackupOperation.finished() = withTimeout(5000) { status.first { !it.busy } }

    @Test fun previewAndConfirmationWaitForCompletion() = runBlocking {
        val operation = BackupOperation(this)
        val json = """{"version":1,"printerUrl":"http://dummy-user:dummy-pass@printer/?key=dummy-key","makerWorldCookies":"dummy-cookie"}"""
        operation.preview { json.byteInputStream() }
        val preview = requireNotNull(operation.finished().preview)
        assertEquals("http://printer/", preview.data.printersConfig!!.active.moonrakerUrl)
        assertNull(preview.data.makerWorldCookies)
        assertFalse(preview.summary.contains("dummy"))
        operation.reset()
        operation.confirm { fail("Cancelled preview applied") }
        assertEquals(BackupStatus(), operation.status.value)
        operation.preview { json.byteInputStream() }
        operation.finished()
        val gate = CompletableDeferred<Unit>()
        operation.confirm { gate.await() }
        assertTrue(operation.status.value.busy)
        assertEquals("Importing...", operation.status.value.message)
        gate.complete(Unit)
        assertEquals("Settings imported", operation.finished().message)
        operation.reset()
        assertEquals("", operation.status.value.message)
        operation.preview { json.byteInputStream() }
        operation.finished()
        operation.confirm { throw IOException("dummy-secret") }
        assertTrue(operation.finished().message.contains("Some changes"))
        assertFalse(operation.status.value.message.contains("dummy"))
    }

    @Test fun invalidFilesRevokedAccessAndFailedWritesNeverSucceed() = runBlocking {
        val operation = BackupOperation(this)
        for (json in listOf(
            "bad", """{"version":3}""", """{"version":3,"printerUrl":"x","processProfiles":[{}]}""",
            """{"version":3,"sliceConfig":{"layerHeight":"bad"}}""",
            """{"version":3,"slicingOverrides":{"layerHeight":{"mode":"bad"}}}""",
            """{"version":3,"slicingOverrides":{"layerHeight":{"mode":"OVERRIDE","value":"bad"}}}""",
            """{"version":3,"printerUrl":"x"} garbage""",
        )) {
            operation.preview { json.byteInputStream() }
            assertTrue(operation.finished().message.contains("No changes"))
            assertNull(operation.status.value.preview)
        }
        operation.preview { throw SecurityException("dummy-secret") }
        assertTrue(operation.finished().message.contains("No changes"))
        operation.export({ null }) { "data" }
        assertTrue(operation.finished().message.contains("failed"))
        operation.export({ object : ByteArrayOutputStream() {
            override fun close() { throw IOException("dummy-secret") }
        } }) { "data" }
        assertTrue(operation.finished().message.contains("failed"))
        assertFalse(operation.status.value.message.contains("dummy"))
        val out = ByteArrayOutputStream()
        operation.export({ out }) { "data" }
        assertEquals("Settings exported", operation.finished().message)
        assertEquals("data", out.toString())
    }

    @Test fun currentSettingsPassPreviewValidation() {
        val json = SettingsBackup.export(SliceConfig(), SlicingOverrides(), "", emptyList(), emptyList())
        assertTrue(RestorePlan.parse(json).summary.contains("Replace slicing defaults"))
    }

    @Test fun repeatedRestoreRelinksAllPrintersByNameWithoutDuplicates() = runBlocking {
        val profile = FilamentProfile(23, "Blue", "PLA", 210, 60, 1f, 45f)
        val presets = listOf(ExtruderPreset(0, "#0000FF", "PLA", 23))
        val printers = listOf(
            Printer("a", "A", moonrakerUrl = "http://dummy-user:dummy-pass@printer/?key=dummy-key", extruderPresets = presets),
            Printer("b", "B", kind = PrinterKind.OCTOPRINT, host = PrintHostConfig("http://octo", "dummy-api"), extruderPresets = presets),
            Printer("c", "C", kind = PrinterKind.BAMBU_LAN, bambu = BambuConfig("printer", "dummy-code", "dummy-serial", BambuModel.A1)),
        )
        val json = SettingsBackup.export(SettingsBackup.BackupData(null, null,
            PrintersConfig(printers, "a"), listOf(profile), makerWorldCookies = "dummy-cookie"))
        assertFalse(json.contains("dummy"))
        val existing = mutableListOf<FilamentProfile>()
        repeat(2) {
            val plan = RestorePlan.parse(json)
            val restored = plan.mergeFilaments(existing) {
                existing.add(it.copy(id = 98))
                98L
            }!!
            assertEquals(1, existing.size)
            assertEquals(listOf(98L, 98L), restored.printers.take(2).map { it.extruderPresets.single().filamentProfileId })
        }
    }
}
