# Android UX review and delivery plan

27 December 2026 · Working tree based on `95ed8c0e` · Proposal

**Start with three ways users can lose trust in a job.** Clearing temporary state can remove saved source files. Import can report success before it finishes. Preview can offer a send while warning that the plate changed. Fix those on the current engine while [engine baseline work](orca-engine-upgrade.md) runs in parallel. Then make the model, selected printer and effective settings easier to see together.

The [journey review](../ux-journey-review.md) covers first use, navigation, printer setup, monitoring, history, backup and accessibility. The [workspace review](../ux-workspace-review.md) covers Prepare, selection, editing, Smart Paint, overrides, slicing and Preview. Both include source references and test cases. The [existing wizard image](../images/multi-printer-wizard.png) shows an earlier layout with About above printers and an experimental switch inside Add printer. Recheck layout on the current build. These are findings from code and repository evidence. No live usability study or device reproduction has been conducted.

## How a job should feel

Keep Prepare, Preview, Printer, Jobs and Settings. A person who opens a 3MF from Android should immediately see the plate, machine and nozzle, even if they have never connected a printer. An offline user can slice and save. A connected user can tell which machine will receive the result and whether it will start moving.

| Moment | What the user sees | Primary action |
|---|---|---|
| Empty workspace | Active profile, connection state, resume card if available | Open model or resume by name |
| Multi-plate file | File, plate number and thumbnail, units and selected machine | Choose plate |
| Editing | Bed stays visible with selection such as “Plate 2 › Body › Left ear”. The inspector reflects that scope. | Done returns to the plate |
| Checking settings | “Layer height 0.16 mm · File” and a filter for changes. A conflicting override shows the value it replaces. | Fix a named issue or slice |
| Slicing | Stage, elapsed time and cancellation state. Keep progress indeterminate where no reliable fraction exists. | Cancel slicing |
| Result | Time, grams per spool, layer range, warnings, destination and artifact identity | Save G-code offline or choose Upload only / Review print where supported |
| Model changed | “Previous slice · Left ear moved”. The old result remains inspectable. | Slice again |
| Uploaded | “Uploaded to Workshop U1. Printing has not started.” | View printer or return to the plate |
| Returning later | Jobs distinguishes editable source, saved output and missing files | Edit source or view G-code |

These are examples of proposed copy. Derive reasons from recorded changes and fall back to “Plate changed” when a precise reason is unavailable.

## Implementation order

Effort ranges are planning estimates in engineering days for one contributor. Device studies and engine work are separate. Each row can ship independently once its checks pass.

| Order | Work and location | Done when |
|---|---|---|
| U0a · 1–2 days | Replace broad reset in [SlicerViewModel](../../app/src/main/java/com/u1/slicer/SlicerViewModel.kt#L8686) with confirmed cleanup of known temporary files. | Synthetic saved sources, presets, DataStore and in-progress work survive cleanup and restart. Failures are visible. |
| U0b · 2–3 days | Make [backup and restore](../../app/src/main/java/com/u1/slicer/ui/SettingsScreen.kt#L643) report the operation result. Preview changes and exclude session credentials from portable exports. | Cancel, invalid input, interrupted import and failed write never display success. Validate with dummy data. |
| U0c · 3–5 days | Centralize readiness across Prepare, Preview, mapping, confirmation and dispatch. Protect unsaved edits when clearing, deleting or rerunning paint. | The decision table below passes using fake transports. System Back and toolbar Back agree. |
| U1 · 3–5 days | Add a reusable machine summary, direct setup entry, filtered catalogue and connection recovery. Bring printer and profile controls above About. | Offline import still takes one primary action. Switching machine preserves the plate and rechecks compatibility. Unsupported features explain why. |
| U2 · 5–9 days | Prototype the bed with a collapsible inspector on phones and side panel on wide screens. Separate selection, painting and preset editing. | One object can be transformed and painted without changing siblings or a printer preset. Rotation and resizing retain selection, camera and drafts. |
| U3 · 4–7 days | Show effective setting sources, changed-only filter and inline validation. Keep layer range across fullscreen transitions and indicate sampled previews. | Displayed values match resolved inputs. Preview controls leave export bytes untouched. New engine controls reuse this presentation. |
| U4 · 3–5 days | Improve printer status, upload receipts, Jobs search, reopen failures and recoverable deletion. | People can distinguish uploaded, printing, paused, disconnected and last-known status. Missing files do not clear current work. |

### One decision for the live plate

Keep freshness, compatibility, connectivity and capability separate. Capture the plate revision, artifact ID and destination at review time. Revalidate at dispatch and reject repeated submissions. Use the existing profile fingerprints and mapping rules. A printer nickname is display text only.

| Condition | Expected behavior |
|---|---|
| Missing explicit machine binding | Offer profile repair and keep edits. Never silently select U1. |
| Valid profile, offline | Allow local slicing and supported export. Explain how to connect for upload. |
| Edited since slicing | Label the old preview and block live send until resliced. Preserve deliberate local export of the previous result. |
| Different printer selected during mapping | Close or invalidate the pending confirmation. Show the new target and require fresh review even if compatible. |
| Fresh compatible result, upload-only transport | Offer only upload. A fake transport records one upload and zero starts. |
| Fresh compatible result, start supported | Show target, plate, nozzle and mapping before an explicit start action. Test with fakes only. |
| Historical job or embedded project | Validate that artifact and its target separately. Never borrow freshness from the open plate. |

## Validate the redesign before replacing the current layout

1. Record baseline task results on a fixed build. Recruit a small formative group covering first-time users, experienced U1 owners, other printer owners and assistive technology users. Use the same models and mock destinations, alternate build order, and use equivalent tasks to reduce learning effects.
2. Ask participants to open a local model offline, select plate 2, rotate only the second object, assign a mix, explain a file-supplied value, inspect layers 40–45, change a setting, upload only and reopen yesterday's job. Introduce a disconnected printer and a missing source. Ask what will happen before each send.
3. Measure unaided completions, wrong edits, wrong destination, unexpected start requests, time, Back taps and recovery success per task. Record anonymized counts locally. Exclude filenames, credentials, model content and printer addresses from reports.
4. Block rollout on any unintended start, wrong destination, silent loss or inaccessible primary action. Proposed improvement target is 20% less median time for finding an override and reopening a job, with no drop in unaided completion. Use a larger follow-up if the initial group is inconclusive. Check both themes, large text, TalkBack, switch access, keyboard, compact and expanded layouts throughout.

Keep layout changes reversible while comparing builds on the same engine. Land the safety checks independently of that switch. Integrate paint depth and tower settings only after engine parity and U3. Suggested mixes can be prototyped during U2. Multi-plate totals need durable per-plate results before the UI can present a reliable estimate.
