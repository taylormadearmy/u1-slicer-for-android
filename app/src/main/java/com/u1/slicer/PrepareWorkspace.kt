package com.u1.slicer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.u1.slicer.data.MachineKind
import com.u1.slicer.data.Printer
import com.u1.slicer.data.U1NozzleConfiguration
import com.u1.slicer.slice.isLocalSliceAvailable
import com.u1.slicer.ui.ObjectSelection

internal data class PrepareMachine(val name: String, val detail: String, val available: Boolean)

internal fun prepareMachine(
    printer: Printer?, profileName: String, nozzle: Float, profileError: Boolean, connected: Boolean,
): PrepareMachine {
    val bambu = printer?.bambu
    val model = bambu?.let { "Bambu " + it.model.name.replace('_', ' ') } ?: profileName
    val nickname = printer?.nickname?.takeIf { it.isNotBlank() }
    if (profileError || !isLocalSliceAvailable(printer)) {
        return PrepareMachine(nickname ?: "Printer", "Profile unavailable · Open Settings", false)
    }
    val diameter = when (printer?.machine) {
        null, MachineKind.SNAPMAKER_U1 -> (printer?.u1Nozzles ?: U1NozzleConfiguration())
            .diametersMm.distinct().joinToString(" / ")
        else -> (bambu?.nozzleDiameter ?: nozzle).toString()
    }
    val status = if (printer != null && connected) "Connected" else "Offline"
    return PrepareMachine(listOfNotNull(nickname, model).distinct().joinToString(" · "),
        "$status · $diameter mm", true)
}

@Composable
internal fun PrepareMachineSummary(machine: PrepareMachine, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Printer settings", onClick = onSettings)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Default.Print, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(machine.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(machine.detail, style = MaterialTheme.typography.bodySmall,
                color = if (machine.available) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
        }
        Icon(Icons.Default.Settings, "Printer settings")
    }
}

internal fun prepareScope(plate: Int, selection: ObjectSelection, name: String?, part: String?): String {
    val bed = if (plate > 0) "Plate $plate" else "Whole plate"
    val index = selection.objectIndex ?: return bed
    val obj = name?.takeIf { it.isNotBlank() } ?: "Object ${index + 1}"
    val volume = selection.volumeIndex ?: return "$bed › $obj"
    return "$bed › $obj › " + (part?.takeIf { it.isNotBlank() } ?: "Part ${volume + 1}")
}

internal enum class PrepareLayout { SIDE, STACK, SCROLL }

internal fun prepareLayout(width: Float, height: Float, fontScale: Float): PrepareLayout = when {
    width >= 760 && height >= 200 -> PrepareLayout.SIDE
    height >= 420 * fontScale.coerceAtLeast(1f) -> PrepareLayout.STACK
    else -> PrepareLayout.SCROLL
}

// Keep the viewer in one composition slot across window changes. Short windows
// scroll as one unit so the inspector always has room for the keyboard.
@Composable
internal fun PreparePanes(
    file: String, scope: String, selected: Int?, onDone: () -> Unit,
    viewer: @Composable () -> Unit, inspector: @Composable () -> Unit,
) {
    var expanded by rememberSaveable(file, selected) { mutableStateOf(true) }
    val scroll = rememberScrollState()
    val outer = rememberScrollState()
    var previous by rememberSaveable(file) { mutableStateOf(selected) }
    LaunchedEffect(file, selected) {
        if (previous != selected) {
            scroll.scrollTo(0)
            previous = selected
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mode = prepareLayout(maxWidth.value, maxHeight.value, androidx.compose.ui.platform.LocalDensity.current.fontScale)
        val side = mode == PrepareLayout.SIDE
        val short = mode == PrepareLayout.SCROLL
        val panelWidth = if (side) (maxWidth * .45f).coerceAtMost(520.dp) else maxWidth
        val bedWidth = if (side) maxWidth - panelWidth - 12.dp else maxWidth
        val bedHeight = when {
            side -> maxHeight
            short -> 300.dp
            expanded -> maxHeight * .48f
            else -> maxHeight - 64.dp
        }
        Box(Modifier.fillMaxSize().then(if (short) Modifier.verticalScroll(outer) else Modifier)) {
            Column(Modifier.width(bedWidth).height(bedHeight)) {
                Text(file, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 6.dp))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { viewer() }
            }
            Column(Modifier.align(Alignment.TopEnd).width(panelWidth)
                .padding(top = if (side) 0.dp else bedHeight)
                .then(if (short) Modifier else Modifier.fillMaxHeight())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(scope, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (selected != null) TextButton(onClick = onDone) { Text("Done") }
                    if (!side) IconButton(onClick = { expanded = !expanded }) {
                        Icon(if (expanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                            if (expanded) "Collapse inspector" else "Show inspector")
                    }
                }
                Column(Modifier.fillMaxWidth().then(when {
                    !side && !expanded -> Modifier.height(0.dp).verticalScroll(scroll)
                    short -> Modifier
                    else -> Modifier.verticalScroll(scroll)
                }), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    inspector()
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

internal fun prepareScaleTargets(index: Int, count: Int, individual: Boolean, singleSourceUnsplit: Boolean): List<Int> =
    if (!individual && singleSourceUnsplit && count > 1) (0 until count).toList() else listOf(index)


internal sealed interface PrepareDiscard {
    data object Clear : PrepareDiscard
    data class Switch(val plate: Int) : PrepareDiscard
}

internal fun preparePlateChange(current: Int, requested: Int): PrepareDiscard.Switch? =
    if (current == requested) null else PrepareDiscard.Switch(requested)
