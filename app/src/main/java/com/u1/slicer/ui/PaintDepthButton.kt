package com.u1.slicer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.u1.slicer.aipaint.PaintDepth

@Composable
internal fun PaintDepthButton(initial: PaintDepth, process: PaintDepth, onChange: (PaintDepth) -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("Depth") }
    if (!open) return

    var draft by remember(initial) { mutableStateOf(initial) }
    var linked by remember { mutableStateOf(true) }
    val (top, bottom) = draft.effective(process)
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Paint depth") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("More layers help light colours cover dark material, but can use more filament.")
                Text("Effective depth in layers", style = MaterialTheme.typography.titleSmall)
                DepthRow("Top", top) { draft = draft.change(it, editTop = true, linked = linked) }
                DepthRow("Bottom", bottom) { draft = draft.change(it, editTop = false, linked = linked) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Link changes", Modifier.weight(1f))
                    Switch(checked = linked, onCheckedChange = { linked = it })
                }
                if (linked && top != bottom) Text("Changing either value will set both depths.")
                if (draft.top == 0 || draft.bottom == 0) Text("Orca prints one surface layer for a saved depth of zero.")
            }
        },
        confirmButton = { TextButton(onClick = { onChange(draft); open = false }) { Text("Done") } },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
    )
}

@Composable
private fun DepthRow(label: String, layers: Int, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        TextButton(
            modifier = Modifier.semantics { contentDescription = "Decrease $label depth" },
            enabled = layers > 1,
            onClick = { change(layers - 1) },
        ) { Text("\u2212") }
        Text(layers.toString())
        TextButton(
            modifier = Modifier.semantics { contentDescription = "Increase $label depth" },
            enabled = layers < Int.MAX_VALUE,
            onClick = { change(layers + 1) },
        ) { Text("+") }
    }
}
