package com.u1.slicer.ui.printer

import android.app.Activity
import android.content.Intent
import android.provider.DocumentsContract
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.u1.slicer.data.HostType
import com.u1.slicer.data.Printer
import com.u1.slicer.network.MoonrakerTimelapses
import com.u1.slicer.network.TimelapseClip
import com.u1.slicer.network.TimelapseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.text.DateFormat
import java.util.Date

@Composable
internal fun TimelapseButton(printer: Printer, modifier: Modifier) {
    if (printer.hostType != HostType.MOONRAKER || printer.moonrakerUrl.isBlank()) return
    key(printer.id, printer.moonrakerUrl, printer.apiKey) {
        var open by rememberSaveable { mutableStateOf(false) }
        OutlinedButton(onClick = { open = true }, modifier = modifier) { Text("Timelapses") }
        if (open) {
            val client = remember { MoonrakerTimelapses(printer.moonrakerUrl, printer.apiKey) }
            TimelapseDialog(client) { open = false }
        }
    }
}

private val clipSaver = listSaver<TimelapseClip?, Any>(
    save = { if (it == null) emptyList() else listOf(it.root, it.path, it.bytes ?: -1L, it.modifiedSeconds) },
    restore = { TimelapseClip(it[0] as String, it[1] as String, (it[2] as Long).takeIf { n -> n > 0 }, it[3] as Long) },
)

@Composable
private fun TimelapseDialog(client: MoonrakerTimelapses, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var clips by remember { mutableStateOf<List<TimelapseClip>>(emptyList()) }
    var pending by rememberSaveable(stateSaver = clipSaver) { mutableStateOf<TimelapseClip?>(null) }
    var playing by remember { mutableStateOf<TimelapseClip?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var saveJob by remember { mutableStateOf<Job?>(null) }
    val saving = saveJob != null
    var progress by remember { mutableStateOf(MutableStateFlow<Pair<Long, Long>?>(null)) }
    var message by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(TimelapseSort.NEWEST) }
    val library = remember(clips, query, sort) { timelapseLibrary(clips, query, sort) }
    val listState = rememberLazyListState()
    LaunchedEffect(query, sort, refresh, saving, message) { listState.scrollToItem(0) }
    LaunchedEffect(refresh) {
        loading = true
        message = null
        try {
            clips = client.list()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            clips = emptyList()
            message = (e as? TimelapseException)?.message ?: "Could not read timelapses. Check the printer connection."
        } finally {
            loading = false
        }
    }
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val clip = pending
        pending = null
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null && clip != null) {
            if (uri.scheme != "content" || !DocumentsContract.isDocumentUri(context, uri)) {
                message = "Choose a writable document using the system file picker."
                return@rememberLauncherForActivityResult
            }
            val transfer = MutableStateFlow<Pair<Long, Long>?>(null)
            progress = transfer
            message = null
            val job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    client.download(clip, onProgress = { bytes, total -> transfer.value = bytes to total }) {
                        context.contentResolver.openOutputStream(uri, "w") ?: throw IOException()
                    }
                    message = "Saved ${clip.filename}"
                } catch (e: CancellationException) {
                    message = "Download cancelled. The file may be incomplete."
                    throw e
                } catch (e: Exception) {
                    message = (e as? TimelapseException)?.message ?: "Could not save the recording. The file may be incomplete."
                } finally {
                    saveJob = null
                }
            }
            saveJob = job
            job.start()
        }
    }
    playing?.let { clip ->
        TimelapsePlayer(client, clip) { playing = null }
        return
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Timelapses") },
        text = {
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 420.dp),
                state = listState,
            ) {
                if (clips.isNotEmpty() && !saving) item {
                    val focus = LocalFocusManager.current
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it; message = null },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("Search recordings") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                            trailingIcon = if (query.isEmpty()) null else {
                                {
                                    IconButton(onClick = {
                                        query = ""
                                        message = null
                                        focus.clearFocus()
                                    }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                    }
                                }
                            },
                        )
                        Box {
                            var expanded by remember { mutableStateOf(false) }
                            IconButton(onClick = { focus.clearFocus(); expanded = true }) {
                                Icon(Icons.Default.Sort, contentDescription = "Sort recordings")
                            }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                TimelapseSort.entries.forEach { option ->
                                    DropdownMenuItem(text = { Text(option.label) }, onClick = {
                                        sort = option
                                        message = null
                                        expanded = false
                                    })
                                }
                            }
                        }
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        when {
                            saving -> {
                                val bytes by progress.collectAsState()
                                val current = bytes
                                if (current == null) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                    Text("Starting download…")
                                } else {
                                    val (written, total) = current
                                    val fraction = written.toFloat() / total
                                    LinearProgressIndicator(progress = fraction, modifier = Modifier.fillMaxWidth())
                                    Text("Saving ${(fraction * 100).toInt()}% · ${Formatter.formatFileSize(context, written)} of ${Formatter.formatFileSize(context, total)}")
                                }
                                Text("Cancelling may leave a partial file.", style = MaterialTheme.typography.bodySmall)
                            }
                            loading -> Text("Looking for recordings…")
                            message != null -> Text(message.orEmpty())
                            clips.isEmpty() -> Text("No recordings found.")
                            library.clips.isEmpty() -> Text("No matching recordings.")
                            else -> {
                                val size = when {
                                    library.knownBytes == 0L -> "Size unknown"
                                    library.hasUnknownSizes -> "At least ${Formatter.formatFileSize(context, library.knownBytes)}"
                                    else -> Formatter.formatFileSize(context, library.knownBytes)
                                }
                                Text("${library.clips.size} of ${clips.size} · $size · ${sort.label}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if (!saving && !loading) {
                    items(library.clips, key = { it.path }) { clip ->
                        val available = pending == null
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                modifier = Modifier.weight(1f),
                                enabled = available,
                                onClick = { playing = clip },
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play")
                                Column(Modifier.fillMaxWidth()) {
                                    Text(clip.path)
                                    Text(
                                        listOfNotNull(
                                            clip.bytes?.let { Formatter.formatFileSize(context, it) } ?: "Size unknown",
                                            clip.modifiedSeconds.takeIf { it in 1..Long.MAX_VALUE / 1000 }?.let {
                                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it * 1000))
                                            },
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            IconButton(
                                enabled = available,
                                onClick = {
                                    pending = clip
                                    try {
                                        destination.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                            addCategory(Intent.CATEGORY_OPENABLE)
                                            type = clip.mimeType
                                            putExtra(Intent.EXTRA_TITLE, clip.filename)
                                        })
                                    } catch (_: android.content.ActivityNotFoundException) {
                                        pending = null
                                        message = "No file picker available."
                                    }
                                },
                            ) {
                                Icon(Icons.Default.Download, contentDescription = "Save ${clip.filename}")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (saving) saveJob?.cancel() else onDismiss() }) {
                Text(if (saving) "Cancel download" else "Close")
            }
        },
        dismissButton = { TextButton(onClick = { refresh++ }, enabled = !loading && !saving) { Text("Refresh") } },
    )
}
