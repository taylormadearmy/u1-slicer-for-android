package com.u1.slicer

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun CoffeeButton(compact: Boolean = false, onOpen: () -> Unit = {}) {
    val context = LocalContext.current
    Button(
        onClick = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BMAC_URL)))
                onOpen()
            } catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(context, "No browser available to open Buy Me a Coffee", Toast.LENGTH_LONG).show()
            }
        },
        modifier = if (compact) Modifier.padding(horizontal = 8.dp)
            .semantics { contentDescription = "Buy Me a Coffee" } else Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFDD00), contentColor = Color.Black),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(if (compact) "☕" else "☕  Buy Me a Coffee", fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun SupportOptions() {
    val info = appInfo()
    CoffeeButton()
    if (!info.muted) {
        TextButton(onClick = info::mute) { Text("Already supported? Turn off reminders") }
    } else {
        Text("Thank you! Support reminders are off.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun SupportReminder(upload: Boolean = false, info: AppInfo = appInfo()) {
    var visible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!visible) visible = info.claimReminder() }
    if (!visible || info.muted) return
    if (upload) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Thanks for using Your One Slicer!", modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = Color.White)
            CoffeeButton(compact = true) { visible = false }
            IconButton(onClick = { visible = false }) { Icon(Icons.Default.Close, "Maybe later", tint = Color.White) }
        }
        TextButton(onClick = info::mute) { Text("Turn off support reminders", color = Color.White) }
        return
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Enjoying Your One Slicer?",
                style = MaterialTheme.typography.titleMedium)
            Text("If the app has made printing easier, a coffee helps me test more printers and build new features.",
                style = MaterialTheme.typography.bodyMedium)
            CoffeeButton { visible = false }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { visible = false }, modifier = Modifier.weight(1f)) { Text("Maybe later") }
                TextButton(onClick = info::mute, modifier = Modifier.weight(1f)) { Text("Don’t ask again") }
            }
            TextButton(onClick = info::mute) { Text("Already supported? Thank you!") }
        }
    }
}

@Composable
internal fun V6Highlights(home: Boolean = false) {
    val info = appInfo()
    var open by rememberSaveable { mutableStateOf(false) }
    if (!home || info.showHighlights) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { open = true; if (home) info.dismissHighlights() }) { Text("What’s new in v6") }
            if (home) IconButton(onClick = info::dismissHighlights) {
                Icon(Icons.Default.Close, "Dismiss v6 highlights")
            }
        }
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("What’s new in v6") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("OrcaSlicer 2.5.4", fontWeight = FontWeight.Bold)
                Text("Try Crosshatch, TPMS-D and TPMS-FK infill. Search slicing settings or show only the ones you changed.")
                Text("Prepare and Smart Paint", fontWeight = FontWeight.Bold)
                Text("Switch printers without closing your plate. Undo paint edits across views and get a warning before discarding them.")
                Text("More printer options", fontWeight = FontWeight.Bold)
                Text("Explore Bambu LAN, Centauri Carbon 1 and compatible Orca profiles. Tap a Beta badge for model-specific guidance.")
                Text("Backup and restore", fontWeight = FontWeight.Bold)
                Text("Preview a backup before restoring it. Connection credentials stay out of the backup.")
                SupportOptions()
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } },
    )
}
