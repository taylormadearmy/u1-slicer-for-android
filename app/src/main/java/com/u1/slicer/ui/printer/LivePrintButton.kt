package com.u1.slicer.ui.printer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.u1.slicer.data.MachineKind
import com.u1.slicer.data.Printer
import com.u1.slicer.gcode.LivePrintPreview
import com.u1.slicer.gcode.parseLivePrint
import com.u1.slicer.machine.MachineFamily
import com.u1.slicer.network.MAX_PRINT_FILE_BYTES
import com.u1.slicer.network.PrinterStatus
import com.u1.slicer.network.downloadPrintFile
import com.u1.slicer.viewer.GcodeViewerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun LivePrintButton(printer: Printer, status: PrinterStatus, width: Float, depth: Float) {
    val size = status.fileSize ?: return
    val position = status.filePosition ?: return
    if ((!status.isPrinting && !status.isPaused) || size !in 1..MAX_PRINT_FILE_BYTES ||
        position !in 0..size || status.filename.substringAfterLast('.', "").lowercase() !in setOf("gcode", "gco", "g")) return
    key(printer.id, printer.moonrakerUrl, printer.apiKey, status.filename, size, width, depth) {
        var show by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { show = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Live 3D preview")
        }
        if (show) {
            val cache = LocalContext.current.cacheDir
            var preview by remember { mutableStateOf<LivePrintPreview?>(null) }
            var failed by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                try {
                    preview = withContext(Dispatchers.IO) {
                        val file = downloadPrintFile(printer, status.filename, cache, size)
                        try { parseLivePrint(file, width, depth) } finally { file.delete() }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                }
            }
            AlertDialog(
                onDismissRequest = { show = false },
                title = { Text("Live preview · ${status.progressPercent}%") },
                text = {
                    val current = preview
                    when {
                        failed -> Text("Could not preview this file. Check that it is still available and contains supported G-code.")
                        current == null -> Column {
                            LinearProgressIndicator()
                            Text("Reading G-code from printer…")
                        }
                        else -> LivePrintChart(current, position, printer.machine == MachineKind.SNAPMAKER_U1, status.isPaused)
                    }
                },
                confirmButton = { TextButton(onClick = { show = false }) { Text("Close") } }
            )
        }
    }
}

@Composable
internal fun LivePrintChart(preview: LivePrintPreview, position: Long, u1: Boolean, paused: Boolean) {
    val current = preview.layerAt(position)
    val gcode = preview.gcode
    val next = preview.nextChange(position)
    var full by remember { mutableStateOf(false) }
    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (current == null) Text("Waiting for the first preview move")
        else Text("Z %.2f mm".format(gcode.layers[current].z))
        if (next != null) {
            val minutes = if (paused) null else preview.minutesUntilChange(position)
            val eta = minutes?.let { " · ~${it} min" }.orEmpty()
            Text("Next extrusion tool  T${next.to} · Line ${next.line}$eta")
        }
        val through = if (full) null else current ?: -1
        AndroidView(
            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().padding(horizontal = 12.dp)
                .aspectRatio(1f)
                .semantics { contentDescription = if (full) "Full 3D model" else "Live 3D model" },
            factory = { context ->
                GcodeViewerView(context).apply {
                    setBedProfile(gcode.bedWidth, gcode.bedHeight, null,
                        if (u1) MachineFamily.SNAPMAKER else MachineFamily.GENERIC)
                    renderer.liveThroughLayer = through
                    setGcode(gcode)
                }
            },
            update = {
                it.renderer.liveThroughLayer = through
                it.requestRender()
            },
        )
        Text(if (full) "Full model. Large files are sampled and tools may share colours."
            else "Dotted blue shows upcoming layers. Progress is approximate and follows the file position.",
            style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { full = !full }) { Text(if (full) "Follow print" else "Show full model") }
    }
}
