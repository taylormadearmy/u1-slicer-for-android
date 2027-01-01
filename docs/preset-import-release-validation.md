# Preset import release validation

Updated 2026-12-08. Publication is not authorized by this checklist.

## Emulator checks

Device: U1_API34_GoogleApis, Android 14, emulator-5554.

Executed debug instrumented classes:

- com.u1.slicer.ui.FilamentCardTest
- com.u1.slicer.ui.FilamentMappingLayoutTest
- com.u1.slicer.ui.printer.PrinterEditDialogInstrumentedTest
- com.u1.slicer.ui.printer.PrintCompletionRowTest
- com.u1.slicer.ui.printer.PrinterCompletionScreenTest
- com.u1.slicer.ui.printer.U1PrepareSettingsTest

Compose component tests require the debug test activity. Their results do not certify the signed release APK.

## Pending approved phone checks

Run these when the approved ARM64 regression Pixel is free. Do not use a Neatframe.

1. Run the full confidence sweep with scripts/run-confidence-check.ps1 on the explicitly selected approved phone. Preserve its status and evidence. Include the new FilamentCardTest alongside the curated instrumented set. The sweep includes native slicing, preview, state restore, geometry, printer profile, and Smoke-7 app flows.
2. Run scripts/run-release-native-regression.ps1 against the exact release APK and matching release instrumentation APK. The driver requires approved Pixel 5A101JEBF24790, debug APKs for restoration, and a checksum-verified settings backup. Follow its preservation procedure. Build release instrumentation with -PinstrumentedBuildType=release.
3. Run upgrade and mock-host fixture drivers for the tests marked RequiresExternalFixture. These are excluded from the default device suite. Use the fixture driver and backup procedure appropriate to each class.
4. Verify real SAF multiple selection and ZIP/Orca imports using exported filament and process presets. Include inherited profiles split across documents, a missing parent, malformed input, existing filament names, and a mixed selection. Verify failed batches leave libraries unchanged. Restart the app and verify the expanded-card preference persists.
5. Check printer upload and mapping with Upload Only or Map & Upload. Starting a physical print requires separate explicit permission.
6. After an exact release candidate is prepared, perform its browser/Files installation with Play Protect enabled on the approved phone. Record exact APK hash and completed-install evidence through scripts/release.py record-install. ADB installation and emulator results do not satisfy this gate. Follow docs/release-checks.md.

No phone checks have been scheduled automatically. This file is the saved follow-up list.

## Emulator result

28 tests ran: 26 passed and 2 failed. Both failures are in PrinterCompletionScreenTest, which timed out waiting for mocked printer status in report(). They are unresolved and must not be counted as passing or dismissed as emulator limitations. The new FilamentCardTest and the other five selected classes passed.

Preserved XML and summary: .audit/preset-import-emulator-20261208/. The Gradle connected test task failed. The mock-status polling failures need diagnosis before release; rerun them on the approved phone as well. No assertions or timeouts were weakened.

## Combined validation, 2026-12-14

Both the preset changes and Prepare append-colour fix are uncommitted in the shared main working tree, based on 534263bc. No branch merge is required. PrepareAppendState.kt and its six JVM tests are part of this combined source.

The combined Gradle debug check succeeded. Its current JVM results contain 2,423 tests with zero failures, errors, or skips. Debug app and instrumentation APKs built successfully. A clean release app and matching release instrumentation build is in progress.

Next device run: confirm the approved Pixel identity, preserve its settings before installation, run the full independent instrumented suite, rerun both PrinterCompletionScreenTest failures, then run confidence Smoke-7 and the Grinch two-plate append case in both orders. Verify four used colours before slicing and after slicing, preserve slot mappings, and exclude unused orange. Exercise SAF batch/archive imports and saved collapsed-card preference. Run exact release native regression and upgrade/mock-host drivers with their required backups and fixtures. Retain the browser/Files Play Protect check for the final gated candidate.

## Pixel run started, 2026-12-14

Approved Pixel 9a 5A101JEBF24790 connected. Device-panel startup failed twice; user explicitly authorized ADB fallback. Original 5.0.12 APK and durable data are preserved under .audit/combined-release-20261214 with SHA-256 hashes. Both previously failing PrinterCompletionScreenTest methods and both FilamentCardTest methods passed on the Pixel without changes.

Full independent Orchestrator suite is running. The remaining-checks runner waits for its final summary, stops if that summary is not fully passing, then runs exact-release native regression, mock-host fixtures, v4.0.4 and v4.0.5 upgrade drivers, and both U1 and Bambu app E2E batches. Its finally block restores the original APK and byte-verifies restored durable data. Evidence and stage errors are recorded in .audit/combined-release-20261214. This is an active run, not completed release certification. Actual Grinch loading-order inspection, SAF multi-selection/import inspection, and final gated Play Protect installation remain separate follow-ups.

## Full Pixel suite completed

All 581 independent tests passed on 2026-12-14, with zero failures and skips. The first release stage stopped before native testing because the release test APK installation returned INSTALL_FAILED_INSUFFICIENT_STORAGE. The cleanup restored the original app and byte-verified all 100 durable files.

The phone had 1.7 GB available. Removing only the disposable instrumentation package freed about 400 MB. The release-native driver now removes the prior instrumentation variant before installing its replacement, including during debug restoration. The retry successfully installed both release APKs. Remaining checks continue under remaining-checks-retry1.log with a fresh release-native-retry1 evidence directory. No user jobs or other apps were removed to free space.

## E2E results and isolated reruns

The full app E2E batch completed with 35 passes and two failures: Foldy coaster changed app process during loading; F1 calendar reported ENOENT for a cache streamClean temporary file during loading. These failures are preserved in e2e/ and e2e-artifacts/. Low storage was observed earlier, but cache eviction is a hypothesis, not a proven cause.

Both failed scenarios passed in isolated reruns without app source changes. Each rerun also passed both automatic Smart Paint add-ons: three passes, zero failures per rerun. The isolated runner restored the original APK and byte-verified all 100 durable app files. The original app remains stopped. A clean complete E2E batch and diagnosis of the original transient failures remain outstanding before declaring release readiness. Manual Grinch/SAF checks and final release installer gate remain outstanding.

## Pixel failure investigation

- Foldy coaster requested LOAD_FILE in PID 21593 at 18:07:22.619. Android recorded a crash in that PID at 18:07:22.692 and another in PID 22003 two seconds later. Both report ForegroundServiceStartNotAllowedException in LongOpService.onStartCommand at line 58. Dispatch catches synchronous failures only. Handle denied promotion in the service itself and test background transitions, preserving the watchdog protection for successful starts.
- F1 started loading at 18:34:33. Android entered low storage at 18:34:40 with 43,380,736 bytes available. At 18:34:45 the cache path was missing. The next storage sample showed 3,685,400,576 bytes free. ProfileEmbedder.streamCleanEntry closes the temporary output and reopens it by name to copy into the ZIP. Cache eviction is strongly supported, though no deletion trace identifies the remover. Test unlinking during the write and keep one file descriptor open through the copy. Also test insufficient space during writes.
- Evidence is in .audit/combined-release-20261214/foldy-crash.txt and f1-storage.txt alongside the original TestCmd logs. All six 4.0.4 and three 4.0.5 upgrade driver steps reported OK. The isolated rerun status file has been corrected to distinguish it from a full pass.
