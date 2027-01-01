package com.u1.slicer.ui.printer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.u1.slicer.data.HostType
import com.u1.slicer.data.MachineKind
import com.u1.slicer.data.Printer
import com.u1.slicer.network.PrinterStatus

internal fun showToolheadMaintenance(printer: Printer?, status: PrinterStatus): Boolean =
    printer?.machine == MachineKind.SNAPMAKER_U1 && printer.hostType == HostType.MOONRAKER &&
        status.isConnected && status.extruders.any { it.maintenance != null }

@Composable
internal fun ToolheadMaintenanceCard(printer: Printer?, status: PrinterStatus) {
    if (!showToolheadMaintenance(printer, status)) return
    var expanded by rememberSaveable(printer?.id) { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    .clickable(role = Role.Button, onClickLabel = if (expanded) "Hide counters" else "Show counters") {
                        expanded = !expanded
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Toolhead maintenance",
                    modifier = Modifier.weight(1f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                )
            }
            if (expanded) {
                for (head in status.extruders) {
                    val counts = head.maintenance ?: continue
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text("E${head.index + 1}   ·   Total switches  ${counts.switches}",
                            fontWeight = FontWeight.Medium)
                        val details = listOfNotNull(
                            counts.switchesSinceMaintenance?.let { "Since maintenance  $it" },
                            counts.retries?.let { "Retries  $it" },
                            counts.errors?.let { "Errors  $it" },
                        )
                        if (details.isNotEmpty()) {
                            Text(details.joinToString("   ·   "), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
