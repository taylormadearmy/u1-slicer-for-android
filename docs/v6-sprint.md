# v6 development checkpoint

## Current v6 target

Use [mainline Orca 2.5.4](v6-mainline-port.md) for v6. The candidate build now defaults to this engine. Run `./gradlew --init-script scripts/v6-candidate.gradle assembleDebug` after staging the library as described in the port instructions. Ordinary builds retain the shipping binary. The earlier Snapmaker builds below are historical comparisons.

The December 28 Pixel 9a run passed all 618 independent tests, all 37 batch E2E scenarios, three mock-host tests and both published upgrade paths. All 2,489 JVM tests and eight provenance tests passed. The debug APK remains installed on the dedicated phone. No physical printer was exercised.

See the [follow-up Pixel tests and feature builds](v6-engine-experiments.md) for the newer local APKs, overhang and bridge experiments, infill, support advice and Smart Paint depth.

Integration branch `sprint/v6-integration` starts at `95ed8c0e`. The original checkout contains unrelated in-progress Bambu TLS work, README edits and a preset validation note. Keep these out of sprint commits. Builds here include those local changes.

## Scope

- [UX milestones](plans/android-ux-roadmap.md) with [workspace](ux-workspace-review.md) and [journey](ux-journey-review.md) reviews.
- [Engine milestones](plans/orca-engine-upgrade.md) and [fork inventory](orca-migration-inventory.md).
- Parallel worktrees for engine provenance and migration, recovery and backup, and Prepare. Integrate reviewed commits individually. Keep the existing binary until engine parity is established.
- No release, remote push or physical print. Device runs use the approved Pixel 9a only.

## Baseline

Gradle reused cached JVM results. On the Pixel 9a running Android 17, NativeLibrarySymbolTest and NativeLibraryCorrectnessTest ran successfully (26 tests). A discovery timeout on the unrelated x86 emulator did not prevent the targeted run.

## Integrated milestones

| Commit | Change |
|---|---|
| `bbae8012` | Bind approval to the preview and printer, reject stale output, retain history on missing file, search jobs and confirm deletion |
| `90d0199d`, `be3f056c` | Restrict cleanup to abandoned scratch files, preview imports and exclude sign-in data |
| `9ff689f3` | Suggest unsaved 50/50 blends of different colours with matching material names. The user still confirms creation. |
| `9fee2145` | Machine summary, adaptive Prepare inspector, scoped transforms and discard protection |
| `c7a0d93f` | Catalogue search, step recovery, sampled preview explanation, shared layer intervals and direct layer entry |
| `d02f19c7` through `8935c075` | Source provenance, native build integration and [Snapmaker port ledger](orca-v6-port.md). The packaged engine remains unchanged. |
| `cd4ce77a` | Protect Smart Paint drafts, undo edits across views, separate slot selection from preset changes |
| `b37b322f`, `b0614c32`, `75fc0f78` | Search settings, inspect sources, validate numeric drafts, preserve fractional values and confirm reset |
| `7a55fee7`, `1d1bdb23` | Prioritize printer setup, expose headings, label printer actions and confirm removal |
| `ea413354` | [Mainline 2.5.4 feasibility](orca-mainline-feasibility.md). Keep the U1 fork while mainline tower grouping and mixer semantics diverge. |
| `845afd83` | [Pixel fixture measurements](v6-engine-baseline.json) from the current packaged binary |

2,455 JVM tests passed through Prepare, then 2,456 including catalogue search. The latter also compiled the Android tests. Five native provenance tests passed. Early runs that overlapped source edits and APK packaging failed during test compilation and DEX caching. Use one packaging operation at a time per checkout.

## Integrated verification

At the printer safeguards checkpoint the full JVM suite passed 2,473 tests. The Pixel 9a ran these targeted groups over successive builds. Counts overlap. No physical printer was used.

| Group | Passed |
|---|---:|
| Original JNI symbols and correctness | 26 |
| Prepare and Preview view model, job deletion, missing profile and mapping layout | 29 |
| Workspace, backup, mapping layout and engine fixtures | 14 |
| Smart Paint, recovery, ColorMix, generic machines, job migration and workspace | 51 |
| Printer editing, removal and workspace after final changes | 27 |

On the Pixel, tapping the offline machine summary opened the printer list directly. The debug APK at `app/build/outputs/v6/u1-slicer-v6-sprint-debug.apk` passed the page-size and native extraction checks. It keeps version 5.0.15 (515) and the existing JNI library. SHA-256 is `5c85775824a34857fe13187ae87d1dc0ea44f3eaeaaa2640116ee4f93e00b79f`.

Run `com.u1.slicer.slicing.EngineComparisonTest` on both APKs and capture the three `V6EngineComparison` JSON records from the test device log. Compare by fixture. Timing varies across runs. Command digests exclude comments and blank lines. These are single-extruder tests and no explicit tool changes occurred in the baseline. The raw multipart import auto-centred geometry outside the bed and logged a relative extrusion warning. It exercises the bridge only and must never be printed. Compare production 3MF processing, multi-tool, tower, ColorMix and printer macros separately before promotion.

## 2.4.3 candidate decision

**Keep the shipped engine as the default.** The isolated candidate passed 106 targeted tests on the Pixel 9a in 30 minutes after fixing motion option types and incomplete filament flow tables. This includes the 29 JNI and comparison tests and the 77 extended tests, with no skips. Both builds subsequently passed stable-name Benchy and repeatability tests. This is a subset of the Android suite. No upgrade, physical printer or Play Protect test was performed.

The separate test APK is `app/build/outputs/v6/u1-slicer-v6-orca-243-test-debug.apk` (SHA-256 `d6f1091776000ff45c416bab161cb478d1c9e8b658947a049892c0b48399aa18`). It shares the normal app ID. After verification the original-engine sprint APK was reinstalled on the Pixel. The [port ledger](orca-v6-port.md) records the native hashes and build process.

Compare [shipped](v6-engine-baseline.json) and [candidate](v6-engine-candidate.json) records. The STL measurements use stable asset names to prevent random names entering exclusion commands. Each engine produced identical command hashes on consecutive tetrahedron slices. The multipart record predates the extra feature and fan counters. Measurements are single runs, unsuitable for performance claims.

| Fixture | Layers on both | Motion commands, shipped → candidate | Filament mm | Estimated print seconds |
|---|---:|---:|---:|---:|
| Benchy | 240 | 143,778 → 163,449 | 3,941.48 → 3,925.15 | 2,166 → 2,408 |
| Multipart button | 15 | 1,173,405 → 1,265,937 | 30,414.62 → 30,359.25 | 19,871 → 20,653 |
| Tetrahedron | 50 | 1,276 → 1,241 | 67.18 → 62.05 | 107 → 104 |

Benchy outer and inner wall sections account for 18,622 of the 19,671 additional motion commands. M106 count fell from 218 to 3 with identical effective channel, speed and layer transitions on Benchy. The tetrahedron also retained the same fan sequence. Its internal bridge section disappeared and sparse infill motion rose from 16 to 86. Review wall segmentation, bridge classification and estimated times before accepting these geometry changes. Repeat performance measurements under matched thermal conditions. Retain separate checks for tool selection, actual temperatures, start and end macros, and tower safety. Do not promote the private fork gitlink or enable engine-specific settings before approval of the deltas.

## Native build handoff

The isolated checkout is `C:/Users/kevin/.t3/worktrees/u1-slicer-for-android/t3-351034cb-0ad16cb1b10c3fdb`. Its fork HEAD is `9a908c5de99bfe55efbbd9bdc261f1b32ab0b0fe` and its private recovery bundle is `app/.cxx/android-v6-243.bundle`. No remote branch has been created. The candidate build is in that worktree under `app/.cxx/port`. The clean archived baseline build is in the integration checkout under `app/.cxx/v6-baseline`. Keep both unstripped libraries for debugging and compare only stripped copies.
