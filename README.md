# Your One Slicer for Android

[![License: AGPL v3](https://img.shields.io/badge/License-AGPL_v3-blue.svg)](https://www.gnu.org/licenses/agpl-3.0)

Native Android slicer for the **Snapmaker U1** and supported rectangular-bed FDM printers, powered by [OrcaSlicer 2.5.4](https://github.com/OrcaSlicer/OrcaSlicer/tree/v2.5.4). The U1 remains the default. Selected Bambu Lab printers use a separate opt-in beta path.

Built with Kotlin, Jetpack Compose, and OrcaSlicer's C++ engine via JNI — no server required, everything runs on-device.

Current release: [`v5.0.15`](https://github.com/taylormadearmy/u1-slicer-for-android/releases/tag/v5.0.15) (`versionCode 515`)
v5.0.15 fixes a background model-loading crash, reduces temporary storage use for large 3MF imports, and resolves custom filament parents with multi-word names. The isolated v5.0.7-rc1 release was withdrawn; its tag is reserved and must not be reused.

**This has been fully "vibe" coded using AI. A lot of effort has gone into adding as many unit, instrumented and manaual e2e tests as as possible which are run before every release, but use at your own risk.**

## Security

Security reports should be handled privately. See [SECURITY.md](SECURITY.md) for the preferred reporting flow.

## Features

- **Estimated print finish time (v5.0.6)**: the Printer screen shows an approximate completion clock time using the phone's timezone and 12/24-hour preference, with tomorrow/date labels for longer jobs. The estimate appears after the first minute and 1% progress and is hidden while paused.
- **Multi-printer profiles (v5.0.1)**: browse the eligible subset of a pinned `taylormadearmy/OrcaSlicer` v2.2.4 source catalogue containing 326 models across 56 usable vendors, or import an `.orca_printer` bundle. Eligibility checks require rectangular FDM geometry, 1 to 4 physical slots, and Klipper or Marlin G-code. Upload uses Moonraker, OctoPrint, or PrusaLink when the selected transport supports it.
- **Elegoo Centauri Carbon 1 beta**: its experimental add route uses the dedicated Elegoo transport and bundled machine profile. Carbon 2 is not supported. Physical CC1 compatibility remains unverified.
- **Experimental CC1 with COSMOS firmware**: a separate Add Printer option selects the bundled COSMOS 26.07+ profile and Moonraker, with HTTP port 80 as its default. This preset is for a 0.4 mm nozzle without AFC/CANVAS. Existing generic printers can select **Use COSMOS profile for CC1** in Edit. Reslice old jobs after changing the firmware profile; stock CC1 commands are incompatible with COSMOS. A user verified COSMOS operation; AFC/CANVAS is excluded.

- **STL and 3MF slicing** — single-color, multi-color (up to 4 extruders), and paint-based (SEMM)
- **Bambu support (early beta, opt-in)** — native slicing, monitoring, camera, upload and print flows for A1 Mini, A1, P1P, P1S, X1C, X1E and H2D; imported safe process/filament settings are preserved while target-owned machine and protocol fields are replaced
- **Smart Paint** — one-tap multi-colour segmentation via a 6-stage cascade with optional AI-driven region naming (see [below](#smart-paint))
- **3D model viewer** — OpenGL ES 3.0, drag-to-place models on bed, scale, copies
- **3D G-code viewer** — per-layer toolpath rendering with Gouraud shading; feature-type color mode (outer wall, infill, support, etc.)
- **Wipe tower auto-positioning** — evaluates 8 candidates, picks spot with most clearance
- **Moonraker connectivity** — send G-code directly to your printer; remote screen support for paxx12 extended firmware
- **Slicer overrides** — per-job control over layer height, infill, support, shell layers, surface patterns, speeds, wipe tower, and more
- **U1 nozzle sizes** — configure each installed toolhead as 0.2, 0.4, 0.6 or 0.8 mm using Edit nozzles on Prepare, or Settings → Printers → Edit. Nozzle-specific layer and line-width defaults follow the heads used by the job. All used heads, including supports and ColorMix components, must have the same size; unused heads can differ. Saved G-code retains nozzle requirements and incompatible export mappings require reslicing.
- **Bambu nozzle sizes** — select 0.2, 0.4, 0.6 or 0.8 mm in Settings → Printers → Edit. Slicing defaults and exported project metadata follow the selected size. Imported process settings must fit the nozzle; incompatible layer heights or line widths require a compatible process or explicit override. H2D currently requires the same diameter on both hotends. Additional nozzle sizes have not been physically validated.
- **MakerWorld integration** — share models from Bambu Handy to slice locally
- **Filament library** — manage profiles with temps, retraction, flow ratio, max volumetric speed, fan curves, pressure advance, and 10+ other OrcaSlicer per-filament settings. Imports Bambu Studio filament profile JSONs and resolves the `inherits` chain against bundled BBL / generic parents (v2.8.0)
- **Process profile import** — Settings → Process Profiles imports OrcaSlicer `.orca_process` / `.json` files; the active profile's keys layer between bundled Snapmaker defaults and Prepare-screen overrides at slice time (v2.8.0)
- **Settings backup/restore** — export and import all app settings as JSON
- **Background slicing** — foreground service keeps slicing alive when app is backgrounded
- **Auto-resume** (v2.6.0): If Android closes the app while you have a model loaded, sliced, or being edited, a "Resume <name>?" banner appears on next launch to restore your session. Sliced sessions resume on the Preview tab instantly; the model loads in the background for editing.
- **ColorMix** — blend 2–4 physical extruder filaments into a single virtual mix slot. The top surface splits per printed line across the mix components for visible colour mixing. Three top-surface modes per mix: Stripes (per-line round-robin), Proportional (weighted within-line boundary), and Dither (1.5 mm Bayer halftone dashes). Optional fine-line mode (nozzle/2 line width) and ironing glaze (force-ironing pass split across components). Works with both object/part assignment and Smart Paint. Wipe-tower-safe.

- **Adaptive layer height** — keep a 3MF's variable layers, turn them off, or generate a Detail, Balanced, or Fast adaptive profile for a single-tool job
- **File-colour remapping** — map each imported 3MF colour to a physical U1 extruder or a saved ColorMix recipe before slicing
- **Multi-object editing** — select already-separated 3MF objects, move them independently, and delete individual objects while keeping session restore intact
- **Camera selection** — choose the physical print camera when a Moonraker printer exposes more than one compatible snapshot feed

### Bambu support

Bambu support is disabled by default. Open **Settings > Printers > Add**, then enable **Experimental printer support** to show the Bambu LAN route. Real-hardware print validation has been completed on H2D and A1 Mini; the other supported targets have configuration, protocol, native slicing, artifact and regression coverage but have not been physically tested by the developer. Firmware and LAN-mode requirements vary by printer generation.

Use a trusted network the first time you connect after installing or updating to this version. The app remembers the first TLS public key it sees for each printer serial and service (MQTT, FTPS and camera). Saved printers enrol automatically. Changing the IP address or access code does not clear trust. If a key changes, check the printer identity, IP and network before using **Settings > Printers > Edit > Reset printer trust**. This clears all saved keys for that serial. Reconnect on a trusted network. Legacy plaintext camera streams have no TLS key to verify.

### Add another printer

Open **Settings**, select **Add** under **Printers**, and choose **Snapmaker U1**. To add another model, enable **Experimental printer support** in the Add Printer dialog. This reveals Bambu LAN, the OrcaSlicer catalogue, and `.orca_printer` import. The wizard resolves inherited Orca JSON, validates the machine before saving it, and caches the resolved profile for offline use. Each printer keeps its own profile and physical slot count.

![Add Printer dialog with experimental printer support enabled](docs/images/multi-printer-wizard.png)

The v5.0.1 release supports rectangular beds, standard single-extruder and independent multi-extruder machines, and up to four physical slots. Delta and circular beds, shared-extruder multi-material systems, SDCP and Duet transports, and more than four physical extruders are deferred. ColorMix and Smart Paint mix encoding remain available only on four-slot printers.

### Smart Paint

Tap **Smart Paint** on the Prepare screen and the model is split into up to 4 paintable regions automatically. Smart Paint runs a cascade and takes the first stage that produces useful regions:

1. **Painted (from the file)** — uses paint data already baked into MMU-style 3MFs (OrcaSlicer / Bambu Studio exports). No computation — the creator's intent is preserved.
2. **Per-volume** — multi-volume 3MFs (e.g. Bambu Studio designs with per-volume extruder assignments) split along their volume boundaries.
3. **Per-object** — multi-object plates get one region per object.
4. **Triangle indices** — legacy paint formats with per-triangle extruder hints.
5. **Topology** — dihedral-angle flood-fill on the raw mesh: sharp creases become region boundaries (hull ↔ deck, body ↔ limbs). Oversized smooth components get spatial K-means subdivision so a goat's body splits into face/neck/legs by proximity.
6. **Height bands** — fallback: 12 equal-height slices. Always succeeds; useful for Hueforge tiles and props with no sharp features.

After the auto-segmentation you can tap regions to assign slots, fix mistakes with **tap-to-paint** or the **Lasso** (draw a closed polygon, everything inside commits to the selected slot), or toggle **Painted ↔ Regions** to see your work against the segmentation tree.

Optional **AI region naming** sends 4 angle screenshots to a vision LLM so generic "Region 1/2/3" labels become semantic ("head", "wing", "base"). The segmentation itself is local and deterministic — only the naming is AI-driven, and it's optional. Supported providers: Pollinations (anonymous, free, optional key for higher rate limits), Google Gemini (free 1k/day), OpenRouter, Claude, OpenAI.

## Architecture

```
┌──────────────────────────────────────────┐
│           Android UI (Compose)           │
│     MainActivity / SlicerViewModel       │
├──────────────────┬───────────────────────┤
│  NativeLibrary   │   Data Classes        │
│   (JNI Bridge)   │  SliceConfig/Result   │
├──────────────────┴───────────────────────┤
│          SAPIL (C++ JNI Layer)           │
│  sapil_model / sapil_print / sapil_config│
├──────────────────────────────────────────┤
│       OrcaSlicer 2.5.4 Core         │
│     libslic3r (Print/GCode/Model)       │
├──────────────────────────────────────────┤
│  Native Deps (Boost/TBB/CGAL/...)       │
│        Cross-compiled for ARM64          │
└──────────────────────────────────────────┘
```

- **MVVM**: SlicerViewModel (StateFlow) + Compose UI
- **DI**: Manual via AppContainer
- **Persistence**: Room DB (filaments, jobs) + DataStore (settings)
- **Network**: OkHttp transports for Moonraker, OctoPrint, PrusaLink, and Elegoo CC1, plus the separate Bambu LAN path
- **Native**: Snapmaker Orca C++ via JNI — pre-built `.so` in `jniLibs/`
- **3D**: OpenGL ES 3.0 via GLSurfaceView

## Building

The native `.so` is pre-built and committed to `app/src/main/jniLibs/arm64-v8a/`. Normal builds do not require the NDK.

```bash
./gradlew installDebug    # Build and install on connected device
./gradlew assembleDebug   # Build APK only
```

**Requirements**: Android SDK 34, JDK 17, Kotlin 1.9.22. Gradle daemon may OOM — use `--no-daemon` if builds fail.

## Testing

```bash
./gradlew testDebugUnitTest              # 2627 JVM unit tests
./gradlew connectedDebugAndroidTest      # 685 independent device tests (ARM64 required)
```

**3323 total tests** covering G-code parsing/validation, feature-type tagging, 3MF sanitization, STL parsing, U1 and Bambu slicing integration, imported-profile preservation, printer protocols, Room DAOs, placement layout, native paint-state decoding, multi-plate canonical filament lists, ColorMix top-surface mixing, and more. There are 2627 JVM tests and 696 device tests. The default device run includes 685 tests; another 11 require upgrade or mock-host fixtures.

Instrumented tests use [Android Test Orchestrator](https://developer.android.com/training/testing/instrumented-tests/androidx-test-libraries/runner#use-android) to run each test in its own process — prevents native memory accumulation across slicing tests.

## Project Structure

| Directory | Description |
|-----------|-------------|
| `app/src/main/java/` | Kotlin source — UI, ViewModel, data, network, viewers |
| `app/src/main/cpp/` | Native C++ — SAPIL JNI layer + OrcaSlicer submodule |
| `app/src/main/cpp/extern/tbb_serial/` | TBB serial shims for ARM64 (fixes SEMM data races) |
| `app/src/main/assets/orca_profiles/` | Snapmaker U1 printer/filament/process profiles |
| `app/src/main/jniLibs/` | Pre-built native `.so` (ARM64) |
| `app/src/test/` | JVM unit tests |
| `app/src/androidTest/` | On-device instrumented tests + test 3MF/STL assets |

## Native Rebuild

The native `.so` must be built with **NDK 26** (Clang 17). NDK 25 or older produces
different code generation in OrcaSlicer's paint segmentation, causing degraded
multi-colour output (B62). Verify with: `llvm-readelf -p .comment libprusaslicer-jni.so`
— must show `clang version 17`.

**Quick rebuild** (existing build directory):

Verify that the cache uses NDK 26, `CMAKE_BUILD_TYPE=Release`, and `ANDROID_STL=c++_static` before rebuilding.

```bash
ninja -j1    # in app/.cxx/Release/<hash>/arm64-v8a/
llvm-strip --strip-unneeded libprusaslicer-jni.so
cp libprusaslicer-jni.so app/src/main/jniLibs/arm64-v8a/
./gradlew clean installDebug
```

**Fresh build** (no existing build directory):

```bash
NDK=<path-to-ndk-26.1.10909125>
cmake -Happ/src/main/cpp \
  -DCMAKE_SYSTEM_NAME=Android -DANDROID_PLATFORM=android-26 \
  -DANDROID_ABI=arm64-v8a -DANDROID_NDK="$NDK" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DCMAKE_BUILD_TYPE=Release -DSLICER_BACKEND=orca \
  -DANDROID_STL=c++_static -GNinja \
  -B<build-dir>
ninja -j1 -C <build-dir>
```

Validate the packaged APK with `python scripts/validate-native-page-size.py <apk> --aapt D:/Android/Sdk/build-tools/35.0.0/aapt.exe`.

Use `-j1` — higher parallelism OOMs on most machines. See `CLAUDE.md` for full details.

If new functionality depends on native C++ changes, it is OK to rebuild the `.so` and ship the refreshed binary. Don't leave required native changes source-only.

## Credits

- [Snapmaker Orca / OrcaSlicer](https://github.com/SoftFever/OrcaSlicer) — Core slicing engine (AGPL-3.0)
- [PrusaSlicer](https://github.com/prusa3d/PrusaSlicer) — Upstream slicer (AGPL-3.0)

## License

This project is licensed under the [GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0-or-later).
