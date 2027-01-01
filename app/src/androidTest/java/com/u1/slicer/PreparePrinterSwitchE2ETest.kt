package com.u1.slicer

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.u1.slicer.data.*
import com.u1.slicer.printer.PrinterViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class PreparePrinterSwitchE2ETest {
    @get:Rule val compose = createComposeRule()

    @Test fun switchingLoadedPlateKeepsScaleAndBlocksOldToolpath() = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as U1SlicerApplication
        val container = app.container
        val repo = container.printersRepository
        val saved = withTimeout(15_000) { repo.config.first { it != null } }!!
        val first = Printer("fixture-a", "First fixture")
        val second = Printer("fixture-b", "Second fixture",
            u1Nozzles = U1NozzleConfiguration().withDiameter(0, 0.6f))
        val bambu = Printer("fixture-c", "Bambu fixture", PrinterKind.BAMBU_LAN,
            bambu = BambuConfig("192.0.2.1", "12345678", "serial", BambuModel.A1_MINI, 0.4f))
        val model = File.createTempFile("switch-test-", ".stl", app.cacheDir)
        val store = ViewModelStore()
        val screen = mutableStateOf("prepare")
        var slicer: SlicerViewModel? = null
        try {
            repo.replace(PrintersConfig(listOf(first, second, bambu), first.id))
            val vm = SlicerViewModel(app).also { slicer = it; store.put("slice", it) }
            val printers = PrinterViewModel(app).also { store.put("printer", it) }
            instrumentation.context.assets.open("tetrahedron.stl").use { input ->
                model.outputStream().use(input::copyTo)
            }
            vm.loadModelFromFile(model)
            withTimeout(30_000) { vm.state.first { it is SlicerViewModel.SlicerState.ModelLoaded } }
            val scale = SlicerViewModel.ModelScale(1.2f, 1.2f, 1.2f)
            vm.setModelScale(scale)
            vm.setSelectedExtruder(0)
            vm.startSlicing()
            val result = withTimeout(90_000) { vm.state.first {
                it is SlicerViewModel.SlicerState.SliceComplete || it is SlicerViewModel.SlicerState.Error
            } }
            assertTrue(result.toString(), result is SlicerViewModel.SlicerState.SliceComplete)
            assertFalse(vm.sliceStale.value)
            val output = File((result as SlicerViewModel.SlicerState.SliceComplete).result.gcodePath)
            val head = output.useLines { it.take(60).toList() }
            assertFalse("Unexpected U1 limits: ${head.take(26).map { it.take(100) }}",
                head.any { it.substringBefore(' ') in setOf("M201", "M203", "M205") })
            assertTrue("U1 heat commands missing", output.useLines { lines ->
                lines.any { it.startsWith("M104 S") || it.startsWith("M109 S") || it.startsWith("PRINT_START") }
            })
            val exported = File.createTempFile("u1-limits-", ".gcode", app.cacheDir)
            try {
                assertTrue(vm.prepareSliceExport(output, exported))
                for (file in listOf(output, exported)) {
                    val check = com.u1.slicer.gcode.KlipperCommandCheck()
                    file.useLines { lines -> lines.forEachIndexed { i, line -> check.observe(line, 0, i + 1) } }
                    assertEquals(emptyList<com.u1.slicer.gcode.KlipperCommandFinding>(), check.findings())
                }
            } finally {
                exported.delete()
            }
            compose.setContent {
                MaterialTheme {
                    when (screen.value) {
                        "prepare" -> PrepareScreen(vm, printers, onPickFile = {}, onNavigatePrepare = {},
                            onNavigatePreview = {}, onNavigateSettings = {}, onNavigatePrinter = {},
                            onNavigateJobs = {}, onNavigateModelViewer = {}, onExportSanitized3mf = {},
                            onExportSanitizedEmbedded3mf = {}, onCopyModelDebugSummary = {},
                            sharedPreviewCameraState = null, onSharedPreviewCameraStateChange = {})
                        "preview" -> PreviewScreen(vm, printers, {}, {}, {}, {}, onNavigateJobs = {},
                            onNavigateGcodeViewer3D = {}, onShareGcode = {}, onSaveGcode = {},
                            sharedPreviewCameraState = null, onSharedPreviewCameraStateChange = {})
                    }
                }
            }
            compose.onNodeWithText("First fixture", substring = true).performClick()
            compose.onNodeWithText("Beta").performClick()
            compose.onNodeWithText("Close").performClick()
            compose.onNodeWithText("First fixture").assertIsSelected()
            assertFalse(vm.sliceStale.value)
            compose.onNodeWithText("Second fixture").performClick()
            withTimeout(15_000) {
                repo.config.first { it?.activeId == second.id }
                vm.sliceStale.first { it }
                vm.prepareConfig.first { it.getOrNull()?.nozzleDiameter == 0.6f }
            }
            compose.onNodeWithText("Second fixture", substring = true).assertIsDisplayed()
            assertEquals(scale, vm.modelScale.value)
            assertTrue(vm.state.value is SlicerViewModel.SlicerState.SliceComplete)
            compose.runOnIdle { screen.value = "preview" }
            compose.onNodeWithText("Previous slice. The plate or settings changed.").assertIsDisplayed()
            compose.onNodeWithText("Map & Print").assertIsNotEnabled()
            compose.onNodeWithText("Upload Only").assertIsNotEnabled()
        } finally {
            screen.value = "done"
            instrumentation.runOnMainSync { slicer?.clearModel(); store.clear() }
            repo.replace(saved)
            for (job in container.sliceJobDao.getAll().first().filter { it.modelName == model.name }) {
                container.sliceJobDao.delete(job)
                File(job.gcodePath).delete()
                job.sourcePath?.let { File(it).delete() }
            }
            model.delete()
        }
    }
}
