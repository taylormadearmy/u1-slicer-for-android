# From first launch to a repeat job

Source review of the working tree at `95ed8c0e`, including in-progress printer changes. References below start at `app/src/main/java/com/u1/slicer/`. Findings describe code paths. Layout, comprehension and task speed still need observation on devices. Priorities reflect the potential cost of a mistake, then how often a workflow is likely to be used.

Keep the five familiar destinations, offline slicing, session recovery, distinct printer capabilities and explicit experimental opt-in. Make three facts visible throughout a job — which machine the user is working with, which version of the plate they are viewing and what the next action will do.

## P0 — Prevent loss and mistaken actions

### 1. Give recovery a precise scope

**Evidence.** `ui/SettingsScreen.kt` lines 703–723 calls Reset App State directly. Its caption describes generated files and recovery markers. `SlicerViewModel.resetAppState` recursively deletes both files and cache directories and kills the process. The durable model described by `data/SliceJob.sourcePath` lives under files/jobs. The UI cannot reliably deliver its post-reset message.

**Change.** Replace this action with “Clear temporary slicing files”. Inventory generated files and allowlist only disposable paths. Preserve saved models, profiles, settings, job output, current work and unrelated app data. Show what will be removed and whether a restart is required before confirmation. Defer cleanup while slicing or sending. Keep deletion of saved jobs in Jobs.

**Pass when** backed by a temporary filesystem fixture with saved sources, job output, DataStore, recovery state, unknown files and disposable previews. Cancel leaves everything intact. Confirm removes only the named previews or temporary files, reports partial failure and leaves a saved model editable after restart. Exercise this with synthetic data only.

### 2. Make backup results truthful and private by default

**Evidence.** `ui/SettingsScreen.kt` lines 643–686 sets “Settings imported” immediately after launching work. `SlicerViewModel.importBackup` catches failures and logs them. The export path passes MakerWorld cookies into `data/SettingsBackup.kt`, which can write them into JSON. Export and Share Diagnostics sit in the same section.

**Change.** Show a preview of what will merge or replace existing data. Validate before writing, then report completion, partial changes or failure from the actual operation. Keep the file picker and stream work responsive. Exclude sign-in data and connection secrets from portable exports by default, explain which accounts need reconnecting and handle older backups explicitly. Separate diagnostics from backups.

**Pass when** invalid JSON, revoked file access, a failed write and a cancelled picker never produce success. Reimporting a valid backup preserves profile links without duplicates. A fixture containing unique dummy credentials and cookies leaves none in the default exported file or messages. Extend `SettingsBackupTest` with round trips and add an asynchronous UI test.

### 3. Tie every send to the displayed artifact and destination

**Evidence.** `MainActivity.kt` lines 3062–3116 checks capabilities and artifact compatibility, then independently draws a stale-slice banner. The action bar does not include `sliceStale` in its enablement. `ui/PrinterScreen.kt` lines 350–407 can direct users to “Print” after upload even though Preview uses several labels and some transports only upload. The existing `PrinterViewModel.switchActivePrinter` invalidation is worth preserving.

**Change.** Derive Preview actions and the final confirmation from the same decision. For changed live plates, prioritize “Slice again” and prevent sending the obsolete output. Allow inspection of the prior result with a clear label. Treat saved jobs and embedded projects as separate sources with their own checks. Show destination nickname, profile/nozzle, plate or filename, and the actual tool mapping where supported. Use “Upload only” with “Doesn’t start the printer”. Use “Review print” before a final “Start print on [name]”. Keep distinct project formats and transport-specific mapping steps. Recheck identity, capabilities and freshness at commit time.

**Pass when** a settings edit after slicing, a target switch mid-dialog, a lost connection and a double tap cannot send outdated output or duplicate a request. An upload-only mock records exactly one upload and zero starts. Its receipt names the file and destination and offers only supported next steps. Simulate start requests exclusively through fakes. Extend `SliceStalenessTest`, `PrinterViewModelTest` and Compose coverage for U1, generic upload-only, Bambu with missing slots and experimental stock CC1.

## P1 — Make routine journeys shorter

### 4. Surface the machine before import

`MainActivity.kt` lines 2040–2071 and 2665–2754 give prominent space to support and two MakerWorld paths. The empty plate has a fixed 300 dp height. The useful session resume banner already precedes it. Replace the support subtitle with a tappable machine summary, for example “Snapmaker U1 · 0.4 mm · Offline” when those values are known. Show a mixed-nozzle summary for heterogeneous tools. Distinguish an assumed default profile from a paired printer. Keep “Open model” immediately available, group both MakerWorld routes under “Browse MakerWorld” with their explanations and move support to About. Size by content.

**Pass when** a fresh offline user can open a local file in one action without network setup, a returning user can resume without opening a picker, and a new printer owner can reach setup directly. A user arriving via Android Open With must see the selected profile before slicing without a mandatory tour.

### 5. Unify setup and recovery

`ui/printer/PrintersSettingsCard.kt` lines 171–251 owns add choices. `ui/machine/PrinterWizardScreen.kt` lines 58–101 steps through vendor, model, variant and connection. `ui/PrinterScreen.kt` lines 886–910 offers static directions to Settings when disconnected. The active selector describes monitoring even though it changes the saved active machine.

- Reuse the same setup entry from the machine summary, Printer and Settings. Keep the experimental switch and detailed support warnings. Explain stock CC1 versus COSMOS before selection. Preserve dedicated Bambu and U1 paths.
- Add type-ahead filtering to each eligible catalogue list, a step indicator and Back that preserves non-secret inputs and scroll position. Show bed size, nozzle, available transport and supported operations before saving. Distinguish profile download failure from printer validation failure. Do not imply an uncached profile can be fetched offline.
- Offer “Add printer”, “Retry” or “Edit connection” based on observed state. Never infer bad credentials from a generic timeout. State that switching changes the active slicing and send target and leaves running prints alone. Return to the calling screen with the plate intact.

**Pass when** a user can recover after a failed profile fetch without repeating prior selections, correct an address without losing a model and distinguish unsupported models from an empty filter. Verify experimental routes stay hidden until enabled. Extend `PrinterWizardViewModelTest`, `PrinterWizardVariantListTest` and `PrinterWizardToSliceTest` with fixture profiles.

### 6. Put live status ahead of the camera

In `ui/PrinterScreen.kt` camera content begins around line 415 and connected status around line 574. `resolveStatusBadge` already handles some stale previous-job states. Place printer name, job, progress, connection freshness and supported controls before the camera. Distinguish “Uploaded”, “Start requested”, “Printing” and “Status unknown”. Only claim active printing on matching telemetry. On timeout, give a status check instead of an automatic start retry. Keep the last confirmed observation visibly dated, disable unsafe controls and separate a camera failure from a lost printer connection.

**Pass when** fake sequences cover a previous completed job, delayed acknowledgement, job mismatch, disconnect, reconnect, paused state and a camera-only failure. No sequence shows the wrong printer’s live controls. Users can find job progress without scrolling past video, and an upload receipt never implies printing.

### 7. Make Settings edits predictable

`ui/SettingsScreen.kt` lines 91–159 stages numeric values with `remember(config)`, falls back to old values on parse errors and exposes an icon-only Save. Plate and bed changes in the overrides section call setters directly. About precedes Printer and profiles. Group settings into Printers, Profiles and defaults, Integrations, Backup and recovery, then About. Deep-link to a section and preserve the existing single-top tab behavior in `MainActivity.kt` lines 508–517.

Give each editable group one save model. For staged defaults, show “Save changes”, mark unsaved fields, validate units and allowed ranges inline, and support Save, Discard or Stay when leaving. Label immediate actions. Explain whether a default applies to future models or overrides this plate. Protect drafts across rotation and unrelated configuration emissions.

**Pass when** an invalid field receives focus and blocks save, decimal commas round-trip correctly, and tab changes, system Back and rotation never silently lose an edit. Test imported 3MF values against explicit overrides and verify the resulting Preview freshness.

### 8. Make history usable for repeat work

`ui/JobsScreen.kt` lines 95–202 lists six statistics, two icon actions, Share and immediate Delete. `data/SliceJob.kt` already carries target, fingerprint and mass information for applicable jobs. In `MainActivity.kt` lines 770–793 reopening navigates to Prepare even on missing-source paths.

Lead with model, date, compatible machine, estimated time and material mass when known. Expand for details. Name “View G-code” and “Edit source” explicitly. Add filename search, distinguish missing source from missing output and offer relink where appropriate. Confirm individual deletion or defer file removal until Undo expires. Navigate only after a successful reopen. Preserve existing compatibility checks and never guess a legacy job’s target.

**Pass when** duplicate names, legacy rows, missing files and a switched printer are distinguishable. A failed reopen leaves the user in Jobs with their filter and current plate intact. A historical artifact cannot bypass the normal send review. Empty history links back to Prepare.

## Accessibility and validation across all work

Treat these as acceptance criteria for each change. The source suggests risks, especially the fixed empty plate, horizontal printer chips, six-stat job cards and small edit affordance at `ui/PrinterScreen.kt` lines 1538–1550. Measure actual touch bounds before concluding an icon is too small.

- Check 320 dp compact width, landscape with keyboard, expanded width, light and dark themes and 100%, 150% and 200% text. Allow summaries and action rows to wrap or stack. Keep primary actions reachable with at least 48 dp touch targets.
- With TalkBack and switch access, announce selected printer, slot number, material and colour in words, connection state and unavailable action reasons. Name repeated actions by job or heater. Preserve the hex field and object list as alternatives to gesture canvases. Announce state transitions once and avoid announcing every progress tick.
- Add Compose semantics and focus-order checks alongside JVM decision tests. Run instrumented checks on approved ARM64 test phones with fake transports. Use simulated commands for printer controls. Offline success does not validate physical printer compatibility.
- Observe a first-time offline user, a returning U1 owner and a multi-printer user attempting the same journeys before and after changes. Record unaided completion, wrong turns, time to locate the machine, ability to predict upload versus start, and recovery after a failed connection. Include a large-text or screen-reader session. Any unintended start request, wrong target or lost saved file blocks rollout. Establish a baseline before claiming a speed improvement.
