# Prepare, Smart Paint and Preview

This is a source review of the Android workflow. The code paths below are observable. The usability risks and proposed targets need device and user validation. No runtime, accessibility or performance measurements are implied. Source references are relative to `app/src/main/java/com/u1/slicer/`.

## First delivery · Keep the right job and protect edits

### P0 · Give every slice and send action the same readiness rules

In `MainActivity.kt`, Prepare checks `isLocalSliceAvailable`, while Preview's empty state offers **Slice Now** for any loaded model. The view model then raises an error for an unsupported profile. In Preview, the completed action bar checks artifact compatibility and printer capabilities. A separate bottom banner checks `sliceStale`. These controls can give conflicting guidance. This establishes a UI risk, without proving that a stale print has reached a printer.

1. Compute one readiness decision for the current action from existing profile, settings, artifact and capability checks. Keep separate outcomes for local slicing, inspecting a previous result, uploading and starting. Preserve the dedicated embedded Bambu project and Jobs history paths.
2. If the profile is missing, offer **Choose machine profile** from both tabs, returning to the same plate. For invalid settings, link to the first offending field. Keep the last successful preview inspectable with a persistent **Previous slice** label.
3. For changed inputs, replace the live send controls with **Slice again** and a reason such as “Object moved since slicing”. Retain explicit **Save previous G-code** for compatible local files. Recheck the artifact and target when confirming a send, including after mapping. Keep printer and nozzle checks in the underlying send path.
4. Distinguish “upload” from “start” in plain language and show the destination printer, plate and file type. Use a stacked layout when the labels cannot fit. The current equal-width actions use 13 sp, one line and no wrapping in `SliceCompleteActionBar`.

**Acceptance.** Slice, then change a pose, override, printer, nozzle or plate separately. Neither send action can submit outdated output through the current workspace. A freshly sliced compatible file restores only supported actions. A historical file keeps its own identity. Cover missing profile, offline export, embedded 3MF, no AMS data and cancelled slicing with a fake transport. Assert zero start requests on upload, cancellation and stale confirmation.

### P0 · Make loss of work an explicit decision

The Prepare toolbar calls `clearModel()` outside Idle. That method clears the native model, preview and selection. `ui/EditPanel.kt` calls `deleteObject` directly, including when the native layer will refuse deletion of the last object. Smart Paint's toolbar Back resets the paint view model, and its refresh icon reruns the pipeline (`navigation/NavGraph.kt`, `aipaint/AiPaintViewModel.kt`).

- While slicing, expose the existing **Cancel slicing** path and wait for cancellation to finish before enabling Clear. For edited plates, name the file and plate in a discard prompt. For Delete, show the target object and confirm before native mutation. Explain the last-object restriction before tapping. Defer native undo until replay can restore object indices, component assignments and positions reliably.
- Route toolbar Back, system Back and rerun through the same dirty-paint decision. Offer **Keep editing** and **Discard painting** when leaving. For rerun, explicitly say which edits will be replaced. Keep the existing stroke undo and the preservation of custom selections across Parts and Regions.
- Replace ambiguous **Try Again** in `ErrorCard` with the actual action. Prepare opens a file picker and Preview returns to Prepare. Give profile, model and slice failures distinct recovery routes. Offer diagnostics separately from recovery.

**Acceptance.** Cancel each destructive action and compare the model, object selection, edits and preview with their prior state. Repeat with two objects sharing a filament, an edited lasso selection, rotation during a prompt and repeated Back. Clean exits need no extra prompt.

## Second delivery · Keep the model and editing scope visible

### P1 · A workspace built around the bed

`PrepareScreen` currently stacks the viewer, object browser, edit panel, file row, print setup, transforms and configuration in a scrolling column. The file and plate label competes with two chips and can ellipsize. Existing selection rules correctly hide bed-wide transforms while editing an object. Keep that behavior and the persistent Slice action.

| Area | Compact phone | Expanded window |
| --- | --- | --- |
| Context | Separate file and plate line above the bed, with active printer and nozzle immediately available | Same information in a single header when it fits |
| Model | Keep the bed visible above a collapsible inspector. Allow full-height forms with a clear return to the bed | Bed beside the inspector |
| Inspector | Objects, Filaments and Slice settings. Show a selected object or part by name, with **Done** to return to the plate | Same controls and selection, with a persistent object list when space allows |
| Action | One primary action reflecting readiness. Keep **Preview embedded G-code** distinct from reslicing | Same decision and wording |

Start by extracting the existing sections while preserving the viewer instance and camera. Avoid two concurrent GL surfaces during window resizing. Keep the object list as a non-gesture route for selecting overlapping parts. Add editable degree fields and ±90° steps alongside the per-axis sliders in `ui/EditPanel.kt`. Today they display rounded degrees, while scale already accepts numeric entry. Commit an edit on Done, retain fractional precision, and mark the current slice stale once per committed change.

**Acceptance.** Select the second of three objects, rotate it exactly 22.5°, assign one part, then return to the plate. Verify the other objects' poses and colours remain unchanged. Confirm scope is visible before every edit, including after resizing. Check long filenames, an imported grouped plate, a mix and a one-slot machine.

### P1 · Separate painting from printer configuration

`InlineModelPreview` uses a wand emoji for Smart Paint. In `ui/AiPaintResultScreen.kt` tapping a palette slot chooses paint during brush or lasso mode and otherwise opens an editor. `SlicerViewModel.setSlotColor` updates the active printer's preset. A user trying to colour one part can therefore affect future projects.

- Label the entry **Smart Paint** or **Edit painting**, with an accessible name in compact layouts. Show the active tool and selected slot as text alongside colour. Make swatch selection consistent and give **Edit printer slot** its own explicit action with the printer name and persistence scope.
- Keep the model highlight and region list synchronized. Use contextual hints for brush, lasso and region selection. Give Undo a spoken action name. Move **Run again** away from Undo and **Apply painting**. Show an applying state until finalization succeeds, then return to the original model name.
- Retain the existing mix cost warning. Fold naming failures and unmatched colours into expandable details when they would obscure the region list. Preserve a useful manual path if AI naming fails.

**Acceptance.** A user can assign a region, undo, select a mix, switch views and apply without changing a printer preset. Verify deliberate preset edits survive reopening. Test with similar swatch colours, TalkBack, no network and a large painted model.

## Third delivery · Make the slice explainable

### P1 · Show effective values and where they came from

`ui/SlicingOverridesUI.kt` already has per-section counts, a reset and File / Orca / Override controls. The same accordion appears in Settings and Prepare. `saveSlicingOverrides` writes to the settings repository. Numeric fields pass each parseable intermediate value upstream. In `ConfigCard`, a configuration error hides layer height but still shows infill and support from the fallback configuration.

1. Make Layer, Infill and Support shortcuts to their fields. Add **Modified only** and search across collapsed sections. Each row shows the effective value, unit and source, with source selection on demand. Explain the fallback when a file omits a setting. Use the same resolver as the slice operation. If a value cannot be established, show “Unavailable” with a reason.
2. State persistence scope before editing. Initially preserve current storage behavior. For a later project-only mode, define precedence, migration and session restore first. Keep reset scope explicit and preserve flow calibration as the existing reset does.
3. Keep incomplete text local, validate at commit and block slicing while a visible draft is invalid. Support decimal commas and periods. Show unavailable feature reasons from current machine, tool and mix rules. Require these details for each new engine setting before exposing it.

**Acceptance.** Test a plain STL, a 3MF supplying values, a missing file key, an explicit Orca default and a user override. Compare displayed values with the resolved slice inputs. Check clearing a field, entering a decimal, navigating away and resetting settings. No intermediate value silently replaces the intended one.

### P1 · Make preview fidelity and layer selection unambiguous

`PreviewScreen` uses a short toast for simplified G-code. `InlineGcodePreview` takes only the upper bound of a shared range and sends zero as its lower bound. The full-screen viewer exposes both bounds. A user inspecting a narrow range can lose context when returning inline.

- Keep **Simplified preview** visible in both viewers with details about sampled geometry. Distinguish display sampling from a change to exported G-code. Show a useful status if parsing is pending or unavailable.
- Show the active layer interval and add direct layer entry and single-step controls. Preserve both bounds between views until **Show all layers** or a new artifact. Reuse the existing display-layer conversion and wait for GL content readiness. If several display layers map to one sample, disclose the nearest available layer.
- Use the existing summary for time, material and tower consumption. Pair colours with identifiers and material names. Separate file colours from physical tools where mapping happens later. Keep the mix-specific physical-tool path.

**Acceptance.** Inspect layers 40–45, return inline, rotate, reopen and verify the same range. Test the first and final layers, a one-layer file, a sampled file, a new Jobs artifact and a multi-plate model with a high file colour index. Exported bytes must be unchanged by viewer controls.

## Validation and sequencing

Run readiness and discard fixes on the current engine first. Introduce the workspace layout behind a reversible UI switch and compare identical files on the same engine. Validate new engine controls separately so a change in output can be traced to its cause.

- **Automated** — Table-test readiness, draft parsing, source attribution and layer conversion. Extend coverage alongside `PreparePreviewViewModelTest`, `SmartPaintLoadStateTest` and `PrepareSceneCompletionTest`. Add Compose tests for scope, recovery, focus order and large text. Use mock upload and start handlers throughout.
- **Device** — Check a 320 dp wide window, landscape with keyboard, an expanded window, default and 200% font scaling, both themes, 48 dp touch targets, and TalkBack. Check peak memory, frame stalls and camera continuity before and after the layout change using the same large painted 3MF.
- **Usability** — Observe first-time and experienced users on the current build, then a counterbalanced prototype. Ask them to identify the active plate, rotate one part, paint without editing a preset, explain the effective layer height, inspect a layer interval and upload only to a mock printer. Record unaided completion, wrong-scope actions, time and backtracking. Proposed release gates are zero unintended starts or discarded edits and no regression in unaided completion. Use the baseline to set timing targets.
