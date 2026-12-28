package com.u1.slicer.ui.printer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.u1.slicer.data.MachineKind
import com.u1.slicer.data.Printer

internal fun Printer.hasBetaSupport(): Boolean = when (machine) {
    MachineKind.SNAPMAKER_U1 -> false
    MachineKind.GENERIC_KLIPPER, MachineKind.GENERIC_MARLIN -> {
        val profile = machineProfile
        val vendor = profile?.settings?.get("vendor")?.toString()?.trim()
        when {
            !vendor.isNullOrBlank() && !vendor.equals("Generic", true) -> !vendor.equals("Snapmaker", true)
            profile != null -> !profile.name.trim().substringBefore(' ').equals("Snapmaker", true)
            else -> machineProfileId?.startsWith("snapmaker-", ignoreCase = true) != true
        }
    }
    else -> true
}

@Composable
internal fun PrinterBetaBadge(printer: Printer?) {
    if (printer == null || !remember(printer) { printer.hasBetaSupport() }) return
    var open by remember(printer.id) { mutableStateOf(false) }
    Surface(
        onClick = { open = true },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.padding(horizontal = 4.dp),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Beta", style = MaterialTheme.typography.labelMedium)
            Icon(Icons.Outlined.Info, "About support for ${printer.nickname}", Modifier.size(16.dp))
        }
    }
    if (open) {
        val detail = when (printer.machine) {
            MachineKind.BAMBU -> "End-to-end testing covers the H2D and A1 Mini. Check filament mapping before printing."
            MachineKind.ELEGOO_CENTAURI_CARBON -> "This connection is for stock Centauri Carbon 1 firmware. COSMOS uses a separate Moonraker profile."
            else -> "Check that the bed size, nozzle and start G-code match your machine."
        }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Beta support for ${printer.nickname}") },
            text = { Text("Printer support is still being tested. $detail\n\nReview the preview and generated G-code before printing.") },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
        )
    }
}
