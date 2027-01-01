package com.u1.slicer.ui.printer

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.u1.slicer.data.Printer
import com.u1.slicer.data.U1NozzleConfiguration

@Composable
fun U1PrepareNozzleSettings(
    printer: Printer?,
    onSave: (Printer) -> Unit,
    onTest: suspend (Printer) -> String?,
    onNavigateSettings: () -> Unit,
) {
    var editing by remember(printer?.id) { mutableStateOf(false) }
    val nozzles = printer?.u1Nozzles ?: U1NozzleConfiguration()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            nozzleSummary(nozzles.diametersMm),
            modifier = Modifier.weight(1f).padding(end = 4.dp),
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(modifier = Modifier.widthIn(max = 144.dp),
            onClick = { if (printer == null) onNavigateSettings() else editing = true }) {
            Text("Edit nozzles")
        }
    }
    if (editing && printer != null) {
        PrinterEditDialog(printer, onSave = onSave, onTest = onTest, onDismiss = { editing = false })
    }
}

internal fun nozzleSummary(sizes: List<Float>): String {
    if (sizes.isEmpty()) return "Nozzles"
    if (sizes.all { it == sizes.first() }) return "All nozzles · ${sizes.first()} mm"
    return sizes.mapIndexed { i, size -> "E${i + 1}\u00a0$size\u00a0mm" }.joinToString("  ")
}
