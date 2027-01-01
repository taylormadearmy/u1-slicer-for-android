package com.u1.slicer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.u1.slicer.SlicerViewModel
import com.u1.slicer.data.PerObjectPose
import com.u1.slicer.model.BedContactComparison
import com.u1.slicer.model.compareBedContact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun BedContactButton(viewModel: SlicerViewModel, pose: PerObjectPose) {
    val objects by viewModel.perObjectPoses.collectAsState()
    val offsets by viewModel.loadTimeInstanceOffsets.collectAsState()
    val copies by viewModel.copyCount.collectAsState()
    val scale by viewModel.modelScale.collectAsState()
    val rotation by viewModel.modelRotation.collectAsState()
    val machine by viewModel.activeMachineProfile.collectAsState()
    val version by viewModel.modelAddVersion.collectAsState()
    // The cached mesh covers the whole plate. Only use it if a single object
    // owns all triangles and no extra bed-wide transform will be applied.
    if (objects.size != 1 || objects[0] != pose || offsets.size != 2 || copies != 1 ||
        scale != SlicerViewModel.ModelScale() || rotation != SlicerViewModel.ModelRotation() ||
        machine.id == "unavailable") return

    var show by remember(version, pose, machine) { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Suggest a side to print on")
    }
    if (!show) return
    val mesh = remember(version) { viewModel.cachedPrepareMesh }
    var loading by remember { mutableStateOf(true) }
    var comparison by remember { mutableStateOf<BedContactComparison?>(null) }
    LaunchedEffect(mesh) {
        if (mesh != null && viewModel.cachedPrepareMeshPath == viewModel.previewModelPath &&
            (mesh.sceneHandle == 0L || mesh.retainNativeScene())) {
            try {
                comparison = withContext(Dispatchers.Default) {
                    compareBedContact(mesh, pose, machine.bedSizeX, machine.bedSizeY, machine.maxPrintHeight)
                }
            } finally {
                if (mesh.sceneHandle != 0L) mesh.release(viewModel.nativeLib)
            }
        }
        loading = false
    }
    BedContactDialog(loading, comparison, onClose = { show = false }) { target ->
        show = false
        if (viewModel.modelAddVersion.value == version && viewModel.cachedPrepareMesh === mesh &&
            viewModel.activeMachineProfile.value == machine && viewModel.selection.value.objectIndex == 0) {
            viewModel.setObjectRotation(0, target.rotXDeg, target.rotYDeg, target.rotZDeg)
        }
    }
}

@Composable
internal fun BedContactDialog(
    loading: Boolean,
    comparison: BedContactComparison?,
    onClose: () -> Unit,
    onApply: (PerObjectPose) -> Unit,
) {
    val best = comparison?.best
    val suggest = best != null && best.pose != comparison.current.pose
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Which side goes down?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    loading -> Text("Checking six sides of the preview…")
                    comparison == null -> Text("A complete preview without modifier volumes is needed.")
                    best == null -> Text("No flat side fits the build volume. Try Auto-orient or adjust the scale.")
                    else -> {
                        val current = comparison.current
                        Text("Current   %.1f mm² on bed, %.1f mm tall".format(current.area, current.height))
                        if (suggest) {
                            Text("Suggested   %.1f mm² on bed, %.1f mm tall".format(best.area, best.height))
                            Text("Rotation   X %.1f°   Y %.1f°   Z %.1f°".format(
                                best.pose.rotXDeg, best.pose.rotYDeg, best.pose.rotZDeg))
                        } else {
                            Text("Keep this side down. It already has the best estimated contact.")
                        }
                        Text("\nOf the six sides, this one gives the most flat contact with the bed. If two sides tie, the shorter height wins. Check placement and supports before slicing.")
                    }
                }
            }
        },
        confirmButton = {
            if (suggest) TextButton(onClick = { onApply(requireNotNull(best).pose) }) { Text("Apply rotation") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(if (suggest) "Cancel" else "Close") } },
    )
}
