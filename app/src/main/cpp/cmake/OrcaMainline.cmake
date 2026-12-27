# Delta from the Snapmaker headless list at upstream v2.5.4. Keep explicit
# paths so missing engine files fail generation instead of silently dropping out.
set_property(SOURCE "${LIBSLIC3R_DIR}/Support/TreeSupport3D.cpp"
    APPEND PROPERTY INCLUDE_DIRECTORIES "${CMAKE_CURRENT_SOURCE_DIR}/src")

list(REMOVE_ITEM LIBSLIC3R_CORE_SOURCES
    ${LIBSLIC3R_DIR}/FilamentHotBedNozzleRules.cpp
    ${LIBSLIC3R_DIR}/GCode/PostProcessor.cpp
    ${LIBSLIC3R_DIR}/MixedFilament.cpp
    ${LIBSLIC3R_DIR}/clipper.cpp
    ${LIBSLIC3R_DIR}/filament_mixer.cpp
)

# Keep Android stubs for FuzzySkin, STEP, SVG and PNG. Omit desktop CAD,
# Assimp/Draco importers, OpenCV texture processing and SLA hollowing.
list(APPEND LIBSLIC3R_CORE_SOURCES
    ${PRUSA_DIR}/src/slic3r/Utils/ColorSpaceConvert.cpp
    # Android compiles only the project's texture metadata codec.
    ${LIBSLIC3R_DIR}/TextureDisplacement.cpp
    ${LIBSLIC3R_DIR}/BeltBrim.cpp
    ${LIBSLIC3R_DIR}/BeltGCode.cpp
    ${LIBSLIC3R_DIR}/BeltPurge.cpp
    ${LIBSLIC3R_DIR}/BeltSliceStrategy.cpp
    ${LIBSLIC3R_DIR}/BeltTransform.cpp
    ${LIBSLIC3R_DIR}/ClipperZUtils.cpp
    ${LIBSLIC3R_DIR}/ColorDecomposeRecipe.cpp
    ${LIBSLIC3R_DIR}/ConnectedBodies.cpp
    ${LIBSLIC3R_DIR}/ContourZ.cpp
    ${LIBSLIC3R_DIR}/ExclusionVolumeGeometry.cpp
    ${LIBSLIC3R_DIR}/FilamentGroup.cpp
    ${LIBSLIC3R_DIR}/FilamentGroupUtils.cpp
    ${LIBSLIC3R_DIR}/FilamentMixer.cpp
    ${LIBSLIC3R_DIR}/Fill/AdaptiveInfillField.cpp
    ${LIBSLIC3R_DIR}/Fill/FillCornerSmoothing.cpp
    ${LIBSLIC3R_DIR}/Fill/FillSpiralInset.cpp
    ${LIBSLIC3R_DIR}/FlushVolPredictor.cpp
    ${LIBSLIC3R_DIR}/Format/AssembleList.cpp
    ${LIBSLIC3R_DIR}/GCode/BeltBackTransform.cpp
    ${LIBSLIC3R_DIR}/GCode/BeltKinematics.cpp
    ${LIBSLIC3R_DIR}/GCode/ElegooGCodeProcessorHelper.cpp
    ${LIBSLIC3R_DIR}/GCode/ExclusionVolumePathCheck.cpp
    ${LIBSLIC3R_DIR}/GCode/ExclusionVolumeTravelAvoidance.cpp
    ${LIBSLIC3R_DIR}/GCode/GCodeStatistics.cpp
    ${LIBSLIC3R_DIR}/GCode/MachineFrameTransform.cpp
    ${LIBSLIC3R_DIR}/GCode/MachineKinematics.cpp
    ${LIBSLIC3R_DIR}/GCode/OrderingStrategies.cpp
    ${LIBSLIC3R_DIR}/GCode/PreciseSeam.cpp
    ${LIBSLIC3R_DIR}/GCode/SeamContour.cpp
    ${LIBSLIC3R_DIR}/GCode/TimelapsePosPicker.cpp
    ${LIBSLIC3R_DIR}/GCode/ToolOrderUtils.cpp
    ${LIBSLIC3R_DIR}/GCode/WipePathHelpers.cpp
    ${LIBSLIC3R_DIR}/GCode/WipeTowerEstimate.cpp
    ${LIBSLIC3R_DIR}/Geometry/ArcWelder.cpp
    ${LIBSLIC3R_DIR}/IMEXArrange.cpp
    ${LIBSLIC3R_DIR}/IMEXHelpers.cpp
    ${LIBSLIC3R_DIR}/IMEXZones.cpp
    ${LIBSLIC3R_DIR}/InstanceLock.cpp
    ${LIBSLIC3R_DIR}/LayOnFace.cpp
    ${LIBSLIC3R_DIR}/MaterialType.cpp
    ${LIBSLIC3R_DIR}/MultiNozzleUtils.cpp
    ${LIBSLIC3R_DIR}/PresetCacheFormat.cpp
    ${LIBSLIC3R_DIR}/PublishSettings.cpp
    ${LIBSLIC3R_DIR}/Support/BeltFloorContext.cpp
    ${LIBSLIC3R_DIR}/TriangleMeshDeal.cpp
)
target_sources(libslic3r_cgal PRIVATE ${LIBSLIC3R_DIR}/MeshRepair.cpp)
