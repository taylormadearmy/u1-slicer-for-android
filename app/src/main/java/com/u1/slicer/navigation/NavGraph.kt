package com.u1.slicer.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.u1.slicer.aipaint.PaintDepth
import com.u1.slicer.SlicerViewModel
import com.u1.slicer.U1SlicerApplication
import com.u1.slicer.bambu.resolveTargetedSliceConfig
import com.u1.slicer.machine.resolveMachineSliceConfig
import com.u1.slicer.printer.PrinterViewModel
import com.u1.slicer.ui.AiPaintResultScreen
import com.u1.slicer.ui.CreateMixSlotDialog
import com.u1.slicer.ui.FilamentScreen
import com.u1.slicer.ui.GcodeViewer3DScreen
import com.u1.slicer.ui.MakerWorldBrowserScreen
import com.u1.slicer.ui.ModelViewerScreen
import com.u1.slicer.ui.ProcessProfilesScreen

object Routes {
    const val PREPARE = "prepare"
    const val PREVIEW = "preview"
    const val SETTINGS = "settings"
    const val PRINTER = "printer"
    const val FILAMENTS = "filaments"
    const val PROCESS_PROFILES = "process_profiles"
    const val JOBS = "jobs"
    const val GCODE_VIEWER_3D = "gcode_viewer_3d"
    const val MODEL_VIEWER = "model_viewer"
    const val MAKERWORLD_BROWSER = "makerworld_browser"
    const val AI_PAINT = "ai_paint"
}

@Composable
fun U1NavGraph(
    navController: NavHostController,
    viewModel: SlicerViewModel,
    printerViewModel: PrinterViewModel,
    @Suppress("UNUSED_PARAMETER") onPickFile: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onSaveGcode: () -> Unit,
    prepareContent: @Composable () -> Unit,
    previewContent: @Composable () -> Unit,
    printerContent: @Composable () -> Unit,
    jobsContent: @Composable () -> Unit,
    settingsContent: @Composable () -> Unit
) {
    NavHost(navController = navController, startDestination = Routes.PREPARE) {
        composable(Routes.PREPARE) {
            prepareContent()
        }
        composable(Routes.PREVIEW) {
            previewContent()
        }
        composable(Routes.SETTINGS) {
            settingsContent()
        }
        composable(Routes.PRINTER) {
            printerContent()
        }
        composable(Routes.FILAMENTS) {
            val expandProfiles by viewModel.expandFilamentProfiles.collectAsState()
            val filaments by viewModel.filaments.collectAsState(initial = emptyList())
            val extruderPresets by viewModel.extruderPresets.collectAsState()
            val activeMachineProfile by viewModel.activeMachineProfile.collectAsState()
            val importedMixRecipe by viewModel.importedMixRecipeState.collectAsState()
            val mixRecipeSource by viewModel.mixRecipeSource.collectAsState()
            val target by viewModel.effectiveSliceTarget.collectAsState()
            val printer by viewModel.activePrinterForSlicing.collectAsState()
            val project by viewModel.sourceConfig.collectAsState()
            val flows = androidx.compose.runtime.remember(target, printer, activeMachineProfile, project, extruderPresets, filaments) {
                viewModel.filamentFlows()
            }
            FilamentScreen(
                flows = flows,
                expandProfilesByDefault = expandProfiles,
                onExpandProfilesByDefault = viewModel::setExpandFilamentProfiles,
                filaments = filaments,
                onAdd = { viewModel.addFilament(it) },
                onUpdate = { viewModel.updateFilament(it) },
                onDelete = { viewModel.deleteFilament(it) },
                onApply = {
                    viewModel.applyFilament(it)
                    navController.popBackStack()
                },
                onSetDefault = { viewModel.setDefaultFilament(it) },
                onImport = { viewModel.importFilaments(it) },
                onBack = { navController.popBackStack() },
                // M3 Phase A: wire the mix-slot manager + presets so the
                // Filaments screen can render mix rows and open the dialog.
                mixedFilamentManager = viewModel.mixedFilamentManager,
                extruderPresets = extruderPresets,
                slotCount = activeMachineProfile.extruderCount.coerceIn(1, 4),
                importedMixRecipe = importedMixRecipe,
                mixRecipeSource = mixRecipeSource,
                onCreateEditableMixCopy = { viewModel.createEditableImportedMixCopy() },
                onRevertToImportedMixRecipe = { viewModel.revertToImportedMixRecipe() },
            )
        }
        composable(Routes.JOBS) {
            jobsContent()
        }
        composable(Routes.PROCESS_PROFILES) {
            val cfg by viewModel.processProfilesConfig.collectAsState()
            ProcessProfilesScreen(
                profiles = cfg.profiles,
                activeId = cfg.activeId,
                onImport = { uris -> viewModel.importProcessProfilesFromDocuments(uris) },
                onSetActive = { viewModel.setActiveProcessProfile(it) },
                onRename = { id, name -> viewModel.renameProcessProfile(id, name) },
                onDelete = { viewModel.deleteProcessProfile(it) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.GCODE_VIEWER_3D) {
            val sliceConfig by viewModel.config.collectAsState()
            val sliceTarget by viewModel.effectiveSliceTarget.collectAsState()
            val activeMachineProfile by viewModel.activeMachineProfile.collectAsState()
            val targetMachineConfig = if (sliceTarget == com.u1.slicer.slice.SlicerTarget.SnapmakerU1) {
                resolveMachineSliceConfig(activeMachineProfile, sliceConfig)
            } else {
                resolveTargetedSliceConfig(sliceTarget, sliceConfig)
            }
            val parsedGcode by viewModel.parsedGcode.collectAsState()
            val extruderColors by viewModel.activeExtruderColors.collectAsState()
            val colorMapping by viewModel.colorMapping.collectAsState()
            val threeMfInfo by viewModel.threeMfInfo.collectAsState()
            val slicerState by viewModel.state.collectAsState()
            val resolvedFilamentColors by viewModel.resolvedFilamentColors.collectAsState()
            val canonicalFilamentColors by viewModel.canonicalFilamentColors.collectAsState()
            val previewLayerRange by viewModel.previewLayerRange.collectAsState()
            // B142b: mix slices use physical-slot tool space — slot palette, no mapping.
            val sliceMixToolSpace by viewModel.sliceMixToolSpace.collectAsState()
            val slotPaletteWithMixBlends by viewModel.slotPaletteWithMixBlends.collectAsState()
            val slicerLayerCount = (slicerState as? com.u1.slicer.SlicerViewModel.SlicerState.SliceComplete)?.result?.totalLayers ?: 0
            if (parsedGcode != null) {
                // B48: H2C models (>4 model colours) — slicer's T0-T3 are physical
                // slot indices. Don't pass model→slot colorMapping to G-code preview.
                // Normal painted models (<=4 colours) still need the mapping.
                val isH2c = threeMfInfo?.hasPaintData == true &&
                    (colorMapping?.distinct()?.size ?: 0) >= 4 &&
                    (colorMapping?.size ?: 0) > (colorMapping?.distinct()?.size ?: 0)
                val gcodeColorMapping = if (isH2c || sliceMixToolSpace) null else colorMapping
                GcodeViewer3DScreen(
                    parsedGcode = parsedGcode!!,
                    extruderColors = extruderColors,
                    bedSizeXmm = targetMachineConfig.bedSizeX,
                    bedSizeYmm = targetMachineConfig.bedSizeY,
                    bedStlAsset = activeMachineProfile.bedStlAsset,
                    machineFamily = activeMachineProfile.family,
                    slotCount = activeMachineProfile.extruderCount.coerceIn(1, 4),
                    colorMapping = gcodeColorMapping,
                    slicerLayerCount = slicerLayerCount,
                    // Bug 1 class sibling fix (post-v2.0.0-validation):
                    // gcode body emits T<canonical-fileIndex>; palette
                    // must be canonical-aligned. Pre-fix used
                    // resolvedFilamentColors (plate-narrowed) which
                    // misindexed for multi-plate Bambu fileIdx > 0.
                    // B142b: mix slices override to the slot-space palette.
                    resolvedFilamentColors = if (sliceMixToolSpace) slotPaletteWithMixBlends
                    else canonicalFilamentColors
                        .takeIf { it.isNotEmpty() }
                        ?: resolvedFilamentColors,
                    // B129: remember the layer-slider position across navigation
                    // (e.g. when the user leaves to move/rotate the model) so it
                    // doesn't reset to the top. Reset only happens on a new slice.
                    initialLayerRange = previewLayerRange,
                    onLayerRangeChange = { lo, hi -> viewModel.setPreviewLayerRange(lo, hi) },
                    onBack = { navController.popBackStack() }
                )
            }
        }
        composable(Routes.MODEL_VIEWER) {
            val sliceConfig by viewModel.config.collectAsState()
            val sliceTarget by viewModel.effectiveSliceTarget.collectAsState()
            val activeMachineProfile by viewModel.activeMachineProfile.collectAsState()
            val targetMachineConfig = if (sliceTarget == com.u1.slicer.slice.SlicerTarget.SnapmakerU1) {
                resolveMachineSliceConfig(activeMachineProfile, sliceConfig)
            } else {
                resolveTargetedSliceConfig(sliceTarget, sliceConfig)
            }
            val modelPath = viewModel.currentModelPath
            if (modelPath != null) {
                ModelViewerScreen(
                    modelFilePath = modelPath,
                    bedSizeXmm = targetMachineConfig.bedSizeX,
                    bedSizeYmm = targetMachineConfig.bedSizeY,
                    bedStlAsset = activeMachineProfile.bedStlAsset,
                    machineFamily = activeMachineProfile.family,
                    onBack = { navController.popBackStack() }
                )
            }
        }
        composable(Routes.MAKERWORLD_BROWSER) {
            MakerWorldBrowserScreen(
                viewModel = viewModel,
                onModelDownloaded = {
                    navController.popBackStack(Routes.PREPARE, inclusive = false)
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.AI_PAINT) {
            val container = (navController.context.applicationContext as U1SlicerApplication).container
            val aiVm = container.aiPaintViewModel
            val uiState by aiVm.uiState.collectAsState()
            val activeMachineProfile by viewModel.activeMachineProfile.collectAsState()
            // M3-Phase-B/F1: wire the slot ceiling so mix slots (ids ≥ numPhysical)
            // are accepted by the three paint guards in AiPaintViewModel. SideEffect
            // runs synchronously each recomposition, keeping the lambda fresh whenever
            // the active mix set changes.
            val numPhysical = activeMachineProfile.extruderCount.coerceIn(1, 4)
            val mixesAvailable = numPhysical == com.u1.slicer.aipaint.SegmentationCascade.TARGET_SLOTS
            SideEffect {
                aiVm.slotCeiling = {
                    if (numPhysical == com.u1.slicer.aipaint.SegmentationCascade.TARGET_SLOTS) {
                        numPhysical + viewModel.mixedFilamentManager.activeMixCount(numPhysical)
                    } else {
                        numPhysical
                    }
                }
            }
            // fix37: build the full 4-slot palette from the user's extruder presets directly.
            // viewModel.activeExtruderColors is filtered by `usedSlots` (which slots the loaded
            // model actually uses) so on a single-colour plate it leaves other profile slots
            // blank. The presets carry the full active-profile palette.
            val extruderPresets by viewModel.extruderPresets.collectAsState()
            val filamentColours = remember(extruderPresets, numPhysical) {
                (0 until numPhysical).map { i ->
                    extruderPresets.firstOrNull { it.index == i }?.color
                        ?.takeIf { it.isNotBlank() }
                        ?: com.u1.slicer.data.ExtruderPreset.DEFAULT_COLORS[i]
                }
            }
            // M3-Phase-B/F2: the painted-3MF writer appends one filament_colour entry per
            // active mix (in MixSlotOrdering order) so triangles painted to a mix slot resolve
            // to a real canonical filament instead of collapsing. Naive-blend the two
            // components' loaded colours for the display swatch. Declared after filamentColours
            // so the provider lambda can capture it.
            SideEffect {
                aiVm.mixDisplayColoursProvider = {
                    if (mixesAvailable) {
                        viewModel.mixedFilamentManager.activeOrder(numPhysical).map { row ->
                            com.u1.slicer.aipaint.FilamentMixPredictor.predict(
                                row.components.map { filamentColours.getOrNull(it - 1) ?: "#888888" },
                                row.weights
                            )
                        }
                    } else {
                        emptyList()
                    }
                }
            }

            // B114: launch the painted-3MF serialization off the click handler so an
            // axolotl-sized model (880k tris taking 5-8s to write) doesn't hang the
            // main thread and trigger Android's ANR dialog.
            val finalizeScope = rememberCoroutineScope()
            val printer by printerViewModel.activePrinter.collectAsState()
            var applying by remember { mutableStateOf(false) }
            var applyFailed by remember { mutableStateOf(false) }
            val projectMixes by viewModel.mixedFilamentManager.projectMixes.collectAsState()
            val libraryMixes by viewModel.mixedFilamentManager.libraryMixes.collectAsState()
            // Task 7: OpenPrintTag filament library state for the slot colour dialog's Library tab.
            val libraryState by viewModel.libraryState.collectAsState()
            val libraryFavourites by viewModel.libraryFavourites.collectAsState()
            val libraryRecents by viewModel.libraryRecents.collectAsState()
            // fix #2 (M4): canonical filament count drives the mix-slot base so mix ids never
            // collide with a canonical file-filament index when the file declares >4 filaments.
            val canonicalFilamentList by viewModel.canonicalFilamentList.collectAsState()
            val canonicalCount = canonicalFilamentList?.size ?: numPhysical

            // C1a (M3-Phase-B): mix-slot dialog state for per-region SectionedSlotPicker.
            var createMixOpen by remember { mutableStateOf(false) }
            var editMixRow by remember { mutableStateOf<com.u1.slicer.data.MixedFilamentRow?>(null) }

            if (mixesAvailable && (createMixOpen || editMixRow != null)) {
                val physicalColours = remember(extruderPresets, numPhysical) {
                    (0 until numPhysical).map { i ->
                        val hex = extruderPresets.firstOrNull { it.index == i }?.color
                            ?.takeIf { it.isNotBlank() }
                            ?: com.u1.slicer.data.ExtruderPreset.DEFAULT_COLORS[i]
                        androidx.compose.ui.graphics.Color(
                            runCatching { android.graphics.Color.parseColor(hex) }
                                .getOrDefault(android.graphics.Color.GRAY)
                        )
                    }
                }
                CreateMixSlotDialog(
                    physicalFilamentColours = physicalColours,
                    physicalFilamentLabels = (0 until numPhysical).map { "E${it + 1}" },
                    editingRow = editMixRow,
                    suggestedPairs = com.u1.slicer.ui.suggestedMixPairs(extruderPresets, projectMixes + libraryMixes),
                    onConfirmN = { components, weights, mode, topMixMode, fineTopLines, ironingGlaze ->
                        val editing = editMixRow
                        if (editing != null) {
                            viewModel.editMixN(editing.id, components, weights, mode, topMixMode, fineTopLines, ironingGlaze)
                        } else {
                            viewModel.createMixN(components, weights, mode, topMixMode, fineTopLines, ironingGlaze)
                        }
                    },
                    onDelete = editMixRow?.let { row ->
                        { viewModel.mixedFilamentManager.delete(row.id) }
                    },
                    onDismiss = {
                        createMixOpen = false
                        editMixRow = null
                    },
                )
            }

            val target by viewModel.effectiveSliceTarget.collectAsState()
            val source by viewModel.sourceConfig.collectAsState()
            val process by viewModel.activeProcessProfile.collectAsState()
            val engine = remember { viewModel.nativeLib.getCoreVersion() }
            val depthEnabled = PaintDepth.supported(target, engine)
            val imported = remember(source) { PaintDepth.read(source) }
            val editing = uiState is com.u1.slicer.aipaint.AiPaintUiState.Result
            var top by rememberSaveable(imported, target, editing) { mutableStateOf(imported.top) }
            var bottom by rememberSaveable(imported, target, editing) { mutableStateOf(imported.bottom) }
            val depth = PaintDepth(top, bottom)

            AiPaintResultScreen(
                paintDepth = depth.takeIf { depthEnabled },
                processDepth = PaintDepth.read(process?.keys),
                depthChanged = depthEnabled && depth != imported,
                onDepthChange = {
                    top = it.top
                    bottom = it.bottom
                },
                uiState = uiState,
                bedSizeXmm = activeMachineProfile.bedSizeX,
                bedSizeYmm = activeMachineProfile.bedSizeY,
                bedStlAsset = activeMachineProfile.bedStlAsset,
                machineFamily = activeMachineProfile.family,
                filamentColours = filamentColours,
                projectMixes = if (mixesAvailable) projectMixes else emptyList(),
                libraryMixes = if (mixesAvailable) libraryMixes else emptyList(),
                numPhysical = numPhysical,
                canonicalCount = canonicalCount,
                printerName = printer?.nickname ?: "Active printer",
                applying = applying,
                applyFailed = applyFailed,
                onDismissApplyError = { applyFailed = false },
                onUsePainting = {
                    if (applying) return@AiPaintResultScreen
                    applying = true
                    finalizeScope.launch {
                        try {
                            val finalPath = checkNotNull(aiVm.finalizePainting(if (depthEnabled) depth else imported))
                            val originalDisplayName = (uiState as? com.u1.slicer.aipaint.AiPaintUiState.Result)
                                ?.state?.sourceDisplayName
                            viewModel.loadModelFromFile(java.io.File(finalPath), preserveDisplayName = originalDisplayName)
                            navController.popBackStack(Routes.PREPARE, inclusive = false)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            android.util.Log.e("AiPaint", "Could not apply painting", error)
                            applyFailed = true
                        } finally {
                            applying = false
                        }
                    }
                },
                onRedo = {
                    val sourcePath = viewModel.currentModelPath ?: return@AiPaintResultScreen
                    aiVm.redo(sourcePath, viewModel.nativeLib)
                },
                onBack = {
                    aiVm.reset()
                    navController.popBackStack()
                },
                onNavigateSettings = { navController.navigate(Routes.SETTINGS) },
                onMoveComponent = { componentId, toRegion -> aiVm.moveComponent(componentId, toRegion) },
                onHighlightComponent = { componentId -> aiVm.highlightComponent(componentId) },
                onUpdateRegionColour = { regionId, hex -> aiVm.updateRegionColour(regionId, hex) },
                onPaintTriangles = { triIds, toRegion -> aiVm.paintTriangles(triIds, toRegion) },
                onBrushStrokeStart = { aiVm.beginUndoCheckpoint() },
                onUndo = { aiVm.undo() },
                onSetSegmentSlot = { segmentId, newSlot -> aiVm.setSegmentSlot(segmentId, newSlot) },
                onCommitSelection = { triIds, toSlot -> aiVm.commitSelection(triIds, toSlot) },
                onSwitchToAlternate = { aiVm.switchToAlternate() },
                onSetSlotColor = { slot, hex -> viewModel.setSlotColor(slot, hex) },
                libraryState = libraryState,
                libraryFavourites = libraryFavourites,
                libraryRecents = libraryRecents,
                onToggleLibraryFavourite = { slug -> viewModel.toggleLibraryFavourite(slug) },
                onPickLibraryFilament = { slot, entry -> viewModel.applyLibraryPick(slot, entry) },
                onImportLibraryProfile = { slot, entry -> viewModel.importLibraryProfileForSlot(slot, entry) },
                onRetryLibrary = { viewModel.retryLibraryLoad() },
                onCreateMix = if (mixesAvailable) ({ createMixOpen = true }) else null,
                onEditMix = { row -> editMixRow = row },
            )
        }
    }
}
