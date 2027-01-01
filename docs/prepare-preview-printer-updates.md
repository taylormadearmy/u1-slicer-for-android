# Prepare, Preview and Printer updates

## Quick start

| I want to… | Where to go |
| --- | --- |
| Find a stable side for a model | Prepare → select object → Rotation → Suggest a side to print on |
| Check what touches the bed | Preview → Inspect → Show first layer only |
| See if a spool will last | Preview → Check remaining filament |
| Estimate material cost | Check remaining filament → Estimate filament cost |
| Watch a recording | Printer → Timelapses → tap a recording |
| Compare two bed readings | Printer → Bed mesh → Compare, analyse or copy → Keep original as reference → Refresh |
| See what the printer has finished | Printer → Print history → Job details |

The printer tools need a configured Moonraker printer. They read data on demand. The status card keeps the pause, resume and cancel controls above these tools.

## Prepare

* Select a single object, open Rotation and choose **Suggest a side to print on**. This compares the six sides of the current preview, excludes orientations that exceed the build volume and prefers a shorter print when contact is equal. Review the estimated flat contact and height before applying. Check placement, supports and the first layer after rotation.
* The comparison needs one instance, one copy and no extra plate-wide transform. It measures triangles within 0.01 mm of an extreme face. Overlapping shells can overstate contact. Orca Auto-orient remains available for other angles.
* In **Settings → Filament Profiles**, expand a profile and tap **Edit**. Under **Flow & limits**, max volumetric speed limits how much plastic the nozzle extrudes per second (mm³/s). Flow ratio scales the amount extruded. The inherited values and their sources stay visible while you edit. Clear either field to inherit that setting again.
* In Prepare, select a saved profile from a filament's material menu to use its material, nozzle temperatures and any saved flow overrides for that row. This leaves the physical slot preset, bed temperature and cooling settings alone.
* Without an explicit override, matching project settings take priority, followed by the linked slot profile and default material profile. The U1 ignores imported project speed limits. When no value is supplied, the app looks for an Orca preset for the printer and nozzle, then falls back to a family or generic material preset. Unmatched nozzles below 0.4 mm use at most 2 mm³/s. Unknown materials fall back to 2 mm³/s and a ratio of 1.0. These are starting values, not measurements of your spool.

## Preview

* **Show first layer only** uses the first layer marked by the slicer and includes preview segments separated by Z hops. It skips the startup purge before that marker. If there is no marker or the preview retained no extrusion there, the shortcut stays hidden. **Show all** restores the model.

* Open **Check remaining filament** and enter the net weight left on each spool. The preview shows the estimated surplus or shortage. Values last for this preview only. The check needs a valid filament length table and matching weights, or a single active row with a total weight. Divide the available weight if one spool supplies several rows. Choose **Estimate filament cost** to enter a price per kilogram in the same currency for each spool. Partial totals show how many spools have a price.
* Use the play button to build up the preview layer by layer. Pause to inspect a layer or select **Show all**. Playback advances by preview layer and skips ahead in tall files. It does not simulate print time.
* **Inspect** shows the top visible layer. Step through its stored moves to see the original line number, feature, preview tool and XY endpoints. Each move includes its XY length and requested speed when known. Unsampled layers also show total travel and printing distances. Large previews can omit moves. Tap the layer range and choose **Find layer by G-code line** to isolate the layer of a stored XY move.
* First-layer peaks are requested linear extrusion feedrates from marked G-code. They exclude travel and extruder-only moves. For the U1, the engine targets 2.1 times the first-layer speed for infill. Printer acceleration and flow limits can reduce actual speed.
* Select a tool change to isolate its layer. Changes count transitions between extruding tools, excluding redundant selections and manual pause colours. The list retains the first 2,048 changes. The displayed line is the first extrusion on the new tool. G-code tool numbers can differ from physical slots.
* A Klipper compatibility notice identifies the first lines using M201, M203, M205 or M486. Check for firmware-specific macros. The app leaves those commands unchanged.

## Printer

* Configure an optional Moonraker API key in printer settings. A changed destination requires re-entering the key. Portable settings exports omit it. Keyed requests require the configured origin and do not follow redirects.
* **Bed mesh** reads the active Klipper grid on demand. Drag to rotate, pinch to zoom and tap for a value. Select **High** or **Low** to locate an extreme, or **Top view** to look straight down. The vertical scale is exaggerated. The chart prefers measured points and labels interpolated data when only that is available. Refresh reads the grid again without starting calibration. Use **Compare, analyse or copy** to see how much the bed rises on each axis, view deviations from a fitted plane or copy the displayed values as CSV. To compare two readings, keep the original as a reference, refresh and choose **Compare with reference**. The grid dimensions, coordinates and source type must match. Closing clears the reference. Screen readers can step between points using the next and previous point actions.
* **Timelapses** lists MP4, MKV and WebM recordings from the Moonraker timelapse root or its camera fallback. Search filenames or folders and sort by date, name or size. Play, pause and seek inside the app, or use the download icon to choose where to save a recording. Playback depends on device codec support. Seeking can be slow on servers without range support. The progress bar shows transferred bytes when the size is known. Cancelling or interrupting a save can leave a partial document.
* **Print history** shows up to 20 recent jobs plus totals when Moonraker provides them. Search names, filter by status or expand a job for details. Statistics for the selection stay separate from printer totals. Missing durations or lengths suppress incomplete sums.
* **Toolhead maintenance** appears on supported U1 firmware when the printer reports switch counts. Expand to see available retry, error and since-service counts. It never resets a counter.
* **Live 3D preview** is available for printing or paused Moonraker jobs with a reported file position and size up to 64 MiB. Opening it downloads a temporary copy of the G-code and follows the printer's byte position. Dotted blue lines mark future layers. The view includes the entire current layer and can lead the nozzle because of buffering, sampling and Z hops. The next tool comes from upcoming extrusion. Approximate minutes to that change appear when the slicer supplies decreasing M73 R estimates. Switch to the entire model and back with **Show full model** and **Follow print**.

## Usability review

* Prepare keeps the original file's filament numbers through colour mapping, sync and Preview. The remap list scrolls and tool choices wrap. Rotation controls identify their axis and show equivalent positive angles for negative imported rotations.
* Preview flags invalid entries and zero margin separately. The layer range picker includes repeated display labels. Source-line lookup works on retained XY moves only.
* Printer settings discard a late connection result after an address or credential edit. A login page returned with HTTP success no longer counts as a successful Moonraker test.
* Large-text checks cover selected compact layouts, including recording search, live preview and history details. The device tests exercise accessibility actions and labels. A full human TalkBack walkthrough, tablet layouts and real printer workflows remain unverified.

## Design references

These changes use the app's existing Kotlin, Compose and OpenGL infrastructure. The review looked at [Helix](https://github.com/FatBoy721/Helix), [Bridge Android](https://github.com/Dragg30000/bridge-android), [U1 Home](https://github.com/fustvmax-png/u1-home), [DuckySlicer](https://github.com/ashcastle/duckyslicer), [nissy34's Moonraker work](https://github.com/nissy34/u1-slicer-for-android/tree/claude/moonraker-api-auth-7zr7fm) and the Bambu cases in [argus081901-hash](https://github.com/argus081901-hash/u1-slicer-for-android/tree/fix/bambu-external-spool-profile) and [kurenn46-max](https://github.com/kurenn46-max/u1-slicer-for-android/tree/fix/a1mini-stl-petg).

Protocol references include [Klipper status objects](https://www.klipper3d.org/Status_Reference.html#bed_mesh) and [Moonraker file management](https://moonraker.readthedocs.io/en/latest/external_api/file_manager/).

## Verification on 30 December 2026

The integrated debug build passed 2,611 JVM tests, 671 independent Android tests on a Pixel 9a and eight native provenance tests. An additional device test passed separately on the same APK. It opened the mesh dialog, recovered from a missing grid, compared two readings, checked the high point and confirmed that closing cleared the reference. The mock server recorded only the four expected authenticated reads. Both Gradle suites reported zero failures, errors and skips. The packaged ARM64 library passed the 16 KB alignment and native extraction manifest checks. The native engine and JNI configuration signatures stayed unchanged.

The device run used Android Test Orchestrator with `showComposeFixtures=true` for synthetic test activities on the dedicated phone. It covered native slicing, including A1 Mini PETG, interactive mesh and orientation controls, OpenGL pixel readback for upcoming layers, filament shortage calculations and playback of a generated silent recording from a local test server. Network tests used simulated printer responses.

The independent run excludes tests marked `RequiresExternalFixture`. External upgrade and mock-host drivers, physical printer checks and a release installation were outside this run. Before release, compare the displayed grid and counters against a real U1, check the saved recording in the destination file picker and compare live layer tracking against a running job. No print was started.

Debug APK SHA-256 is `1D6E2C9482BF76C90BECD17FCD0F9AEB319760D086C0961FB30BFE026011ED90`.
