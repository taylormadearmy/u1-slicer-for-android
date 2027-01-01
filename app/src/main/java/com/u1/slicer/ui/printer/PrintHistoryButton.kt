package com.u1.slicer.ui.printer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.u1.slicer.data.HostType
import com.u1.slicer.data.Printer
import com.u1.slicer.network.HistoryUnavailable
import com.u1.slicer.network.PrinterHistory
import com.u1.slicer.network.PrinterJob
import com.u1.slicer.network.selectJobs
import com.u1.slicer.network.loadPrinterHistory
import kotlinx.coroutines.CancellationException
import java.text.DateFormat
import java.util.Date

internal fun historyDuration(seconds: Long): String = when {
    seconds < 60 -> "${seconds}s"
    seconds < 3600 -> "${seconds / 60}m ${seconds % 60}s"
    else -> "${seconds / 3600}h ${seconds / 60 % 60}m"
}

internal fun historyFilament(mm: Double): String =
    if (mm < 1000) "%.1f mm".format(mm) else "%.2f m".format(mm / 1000)

@Composable
internal fun PrintHistoryButton(printer: Printer, modifier: Modifier) {
    if (printer.hostType != HostType.MOONRAKER || printer.moonrakerUrl.isBlank()) return
    key(printer.id, printer.moonrakerUrl, printer.apiKey) {
        var open by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { open = true }, modifier = modifier) { Text("Print history") }
        if (open) PrintHistoryDialog(printer) { open = false }
    }
}

@Composable
private fun PrintHistoryDialog(printer: Printer, close: () -> Unit) {
    var revision by remember { mutableIntStateOf(0) }
    var history by remember(revision) { mutableStateOf<PrinterHistory?>(null) }
    var error by remember(revision) { mutableStateOf<String?>(null) }
    LaunchedEffect(revision) {
        try {
            history = loadPrinterHistory(printer)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = (failure as? HistoryUnavailable)?.message
                ?: "Could not read print history. Check the printer connection."
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Printer history") },
        text = {
            val result = history
            when {
                error != null -> Text(error.orEmpty())
                result == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> HistoryList(result)
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
        dismissButton = {
            TextButton(onClick = { revision++ }, enabled = history != null || error != null) { Text("Refresh") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryList(result: PrinterHistory) {
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    var search by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val selection = remember(result, search, outcome) { result.selectJobs(search, outcome) }
    var expanded by remember(selection) { mutableIntStateOf(-1) }
    LazyColumn(
        Modifier.fillMaxWidth().heightIn(max = 420.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text("Printer totals", style = MaterialTheme.typography.titleMedium)
                val totals = result.totals
                if (totals == null) Text("Totals unavailable")
                totals?.jobs?.let { Text("Jobs  $it") }
                totals?.printSeconds?.let { Text("Print time  ${historyDuration(it)}") }
                totals?.filamentMm?.let { Text("Filament  ${historyFilament(it)}") }
                totals?.longestPrintSeconds?.let { Text("Longest print  ${historyDuration(it)}") }
            }
        }
        item {
            if (result.recent.isEmpty()) Text("No recent jobs found.")
            else Column {
                Text("Recent jobs", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = search, onValueChange = { search = it.take(256) },
                    label = { Text("Search filenames") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(Modifier.fillMaxWidth()) {
                    Box {
                        TextButton(onClick = { menu = true }) { Text(outcome ?: "All statuses") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            (listOf<String?>(null) + result.recent.map { it.outcome }.distinct()).forEach { status ->
                                DropdownMenuItem(text = { Text(status ?: "All statuses") },
                                    onClick = { outcome = status; menu = false })
                            }
                        }
                    }
                    if (search.isNotEmpty() || outcome != null) {
                        TextButton(onClick = { search = ""; outcome = null }) { Text("Clear") }
                    }
                }
                if (selection.jobs.isEmpty()) Text("No matching jobs.")
                else {
                    Text("Showing ${selection.jobs.size} of ${result.recent.size} recent jobs")
                    if (selection.finished > 0) {
                        Text("${selection.completed} of ${selection.finished} finished jobs completed")
                    }
                    val sums = listOfNotNull(selection.printSeconds?.let(::historyDuration),
                        selection.filamentMm?.let(::historyFilament))
                    if (sums.isNotEmpty()) Text("Shown jobs · " + sums.joinToString(" · "))
                }
            }
        }
        itemsIndexed(selection.jobs) { index, job ->
            Column {
                Text(job.filename, style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull(job.outcome, job.startedMillis?.let { date.format(Date(it)) })
                    .joinToString(" · "))
                val stats = listOfNotNull(job.printSeconds?.let(::historyDuration),
                    job.filamentMm?.let(::historyFilament))
                if (stats.isNotEmpty()) Text(stats.joinToString(" · "))
                if (job.endedMillis != null || job.elapsedSeconds != null ||
                    job.estimatedSeconds != null || job.layers != null) {
                    TextButton(
                        onClick = { expanded = if (expanded == index) -1 else index },
                        modifier = Modifier.semantics {
                            contentDescription = "Job details for ${job.filename}"
                            stateDescription = if (expanded == index) "Expanded" else "Collapsed"
                        },
                    ) {
                        Text(if (expanded == index) "Hide details" else "Job details")
                    }
                    if (expanded == index) JobDetails(job, date)
                }
            }
        }
    }
}

@Composable
private fun JobDetails(job: PrinterJob, date: DateFormat) {
    job.endedMillis?.let { Text("Ended  ${date.format(Date(it))}") }
    job.elapsedSeconds?.let { Text("Elapsed including pauses  ${historyDuration(it)}") }
    job.estimatedSeconds?.let { Text("Slicer estimate  ${historyDuration(it)}") }
    job.layers?.let { Text("Model layers  $it") }
}
