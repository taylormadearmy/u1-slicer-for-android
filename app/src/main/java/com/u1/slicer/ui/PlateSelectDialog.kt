package com.u1.slicer.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.u1.slicer.bambu.ThreeMfInfo
import com.u1.slicer.bambu.ThreeMfObject
import com.u1.slicer.bambu.ThreeMfPlate

private val plateColors = listOf(
    Color(0xFFE87A00),
    Color(0xFF4FC3F7),
    Color(0xFF66BB6A),
    Color(0xFFEF5350),
    Color(0xFFAB47BC),
    Color(0xFFFFCA28),
)

@Composable
fun PlateSelectDialog(
    plates: List<ThreeMfPlate>,
    bedSizeXmm: Float,
    bedSizeYmm: Float,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    info: ThreeMfInfo? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Default.Layers, null, tint = MaterialTheme.colorScheme.primary)
        },
        title = {
            Text("Select Plate (${plates.size})", fontWeight = FontWeight.Bold)
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(plates) { plateIndex, plate ->
                    val color = plateColors[plateIndex % plateColors.size]
                    val objectsOnPlate = info?.objects?.filter { obj ->
                        plate.objectIds.contains(obj.objectId)
                    } ?: emptyList()

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(plate.plateId) },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        plate.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                    Text(
                                        if (plate.objectIds.size == 1) "1 object" else "${plate.objectIds.size} objects",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                    if (objectsOnPlate.isNotEmpty()) {
                                        Text(
                                            "${objectsOnPlate.sumOf { it.triangles }} triangles",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                                        )
                                    }
                                    // Per-plate filament indicator: chip strip showing
                                    // which file filaments this plate uses (file-filament
                                    // index, 1-based, matching the Prepare filament list).
                                    // For older Bambu plates that don't carry plateFilamentMap,
                                    // derive on demand from the plate's objects' per-volume
                                    // extruder data so the chip strip shows up regardless.
                                    if (info != null) {
                                        // v2.0.0 systematic fix (slip_slide_spin
                                        // plate 3): plate.filamentIndices can
                                        // undercount when paint data declares
                                        // more colours than the plate metadata
                                        // lists. Use the union of every
                                        // available signal. Plate selector is
                                        // pre-load — no native data — so we
                                        // accept that some plates may overcount
                                        // (e.g. Shashibo plate 5 shows 3 chips
                                        // for a 2-filament print because the
                                        // object's per-object default extruder
                                        // is included; the slicer ignores it
                                        // post-load. Post-load Prepare and
                                        // Slice Summary use native + gcode and
                                        // show the correct count).
                                        @Suppress("DEPRECATION")
                                        val effectiveFilaments =
                                            (plate.filamentIndices +
                                                plate.paintExtruderStates +
                                                plate.layerToolExtruders +
                                                derivePlateFilamentIndices(plate, info))
                                                .filter { it > 0 }
                                                .toSet()
                                        if (effectiveFilaments.isNotEmpty()) {
                                            Spacer(Modifier.height(6.dp))
                                            FilamentIndicatorChips(
                                                filamentIndices = effectiveFilaments.sorted(),
                                                detectedColors = info.detectedColors,
                                            )
                                        }
                                    }
                                }
                                Text(
                                    "#${plate.plateId}",
                                    color = color,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            }

                            // Plate preview canvas
                            Spacer(Modifier.height(8.dp))
                            PlateThumbnail(
                                plate = plate,
                                allPlates = plates,
                                objects = info?.objects ?: emptyList(),
                                highlightColor = color,
                                bedSizeXmm = bedSizeXmm,
                                bedSizeYmm = bedSizeYmm,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(100.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun PlateThumbnail(
    plate: ThreeMfPlate,
    allPlates: List<ThreeMfPlate>,
    @Suppress("UNUSED_PARAMETER") objects: List<ThreeMfObject>,
    highlightColor: Color,
    bedSizeXmm: Float,
    bedSizeYmm: Float,
    modifier: Modifier = Modifier
) {
    // Show extracted PNG thumbnail if available (Bambu 3MF plates)
    val bitmap = remember(plate.thumbnailBytes) {
        plate.thumbnailBytes?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = modifier.background(Color(0xFF737E90), RoundedCornerShape(8.dp)).padding(4.dp),
            contentScale = ContentScale.Fit
        )
        return
    }

    Canvas(modifier = modifier) {
        val padding = 8f

        val availW = (size.width - padding * 2).coerceAtLeast(0f)
        val availH = (size.height - padding * 2).coerceAtLeast(0f)
        val scale = minOf(availW / bedSizeXmm, availH / bedSizeYmm)

        val offsetX = padding + (availW - bedSizeXmm * scale) / 2
        val offsetY = padding + (availH - bedSizeYmm * scale) / 2

        // Bed background — lighter for better contrast
        drawRect(
            color = Color(0xFF1E1E2E),
            topLeft = Offset(offsetX, offsetY),
            size = Size(bedSizeXmm * scale, bedSizeYmm * scale)
        )

        // Bed border
        drawRect(
            color = Color(0xFF555577),
            topLeft = Offset(offsetX, offsetY),
            size = Size(bedSizeXmm * scale, bedSizeYmm * scale),
            style = Stroke(width = 1.5f)
        )

        // Grid lines every 50mm
        val gridStep = 50f * scale
        var gx = gridStep
        while (gx < bedSizeXmm * scale) {
            drawLine(
                Color(0xFF2A2A40),
                Offset(offsetX + gx, offsetY),
                Offset(offsetX + gx, offsetY + bedSizeYmm * scale),
                strokeWidth = 0.5f
            )
            gx += gridStep
        }
        var gy = gridStep
        while (gy < bedSizeYmm * scale) {
            drawLine(
                Color(0xFF2A2A40),
                Offset(offsetX, offsetY + gy),
                Offset(offsetX + bedSizeXmm * scale, offsetY + gy),
                strokeWidth = 0.5f
            )
            gy += gridStep
        }

        // Draw other plates' objects as dim shapes
        for (otherPlate in allPlates) {
            if (otherPlate.plateId == plate.plateId) continue
            drawPlateObject(
                offsetX, offsetY, scale, bedSizeYmm,
                otherPlate.translationX, otherPlate.translationY,
                Color(0xFF333355), 0.3f
            )
        }

        // Draw this plate's object(s) highlighted
        drawPlateObject(
            offsetX, offsetY, scale, bedSizeYmm,
            plate.translationX, plate.translationY,
            highlightColor, 0.8f
        )
    }
}

/**
 * Derive the file-filament-index set used on a plate from the plate's
 * object-level data, for older Bambu file formats that don't carry the
 * `plateFilamentMap` JSON entry that populates [ThreeMfPlate.filamentIndices]
 * directly.
 *
 * Walks each object on the plate and unions:
 * - `objectPartExtruders[objectId]` — the per-volume extruder set for
 *   compound objects (one `<object>` with many `<part>` children, each on
 *   a different extruder).
 * - `objectExtruderMap[objectId]` — the object-level default extruder.
 *
 * Returns 1-based extruder indices, matching the contract of
 * [ThreeMfPlate.filamentIndices]. Empty when the plate's objects lack
 * extruder metadata entirely (single-colour or unrecognised layout).
 */
@Suppress("DEPRECATION")
internal fun derivePlateFilamentIndices(
    plate: ThreeMfPlate,
    info: ThreeMfInfo,
): Set<Int> {
    val result = mutableSetOf<Int>()
    for (objectId in plate.objectIds) {
        val perPart = info.objectPartExtruders[objectId]
        if (!perPart.isNullOrEmpty()) {
            result += perPart.filter { it > 0 }
        } else {
            info.objectExtruderMap[objectId]?.takeIf { it > 0 }?.let { result += it }
        }
    }
    return result
}

/**
 * Per-plate filament indicator — small chip strip that shows the file-
 * filament indices (1-based, matching the Prepare filament list) used on
 * a given plate, with the file's declared colour swatch and the index
 * number. Mirrors the per-object view in desktop Bambu Studio /
 * OrcaSlicer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilamentIndicatorChips(
    filamentIndices: List<Int>,
    detectedColors: List<String>,
) {
    FlowRow(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            "Filaments:",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
        )
        filamentIndices.forEach { idx1Based ->
            // detectedColors is 0-indexed; filamentIndices are 1-based.
            val hex = detectedColors.getOrNull(idx1Based - 1).orEmpty()
            val swatchColor = parseHexColor(hex.ifBlank { "#808080" })
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        RoundedCornerShape(8.dp),
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(swatchColor, CircleShape)
                        .border(
                            0.5.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            CircleShape,
                        ),
                )
                Text(
                    idx1Based.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                )
            }
        }
    }
}

private fun DrawScope.drawPlateObject(
    offsetX: Float, offsetY: Float, scale: Float, bedSizeYmm: Float,
    tx: Float, ty: Float,
    color: Color, alpha: Float
) {
    // Estimate object size — use a default 50mm square for visibility
    val objSize = 50f * scale
    // Transform: tx,ty are in mm from bed origin. Y is flipped for Canvas (0 at top)
    val cx = offsetX + tx * scale
    val cy = offsetY + (bedSizeYmm - ty) * scale

    val left = cx - objSize / 2
    val top = cy - objSize / 2

    // Filled rectangle
    drawRect(
        color = color.copy(alpha = alpha * 0.5f),
        topLeft = Offset(left, top),
        size = Size(objSize, objSize)
    )
    // Border
    drawRect(
        color = color.copy(alpha = alpha),
        topLeft = Offset(left, top),
        size = Size(objSize, objSize),
        style = Stroke(width = 2f)
    )
}
