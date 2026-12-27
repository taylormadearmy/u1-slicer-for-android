# Pixel 9a engine comparison and feature builds

## Final Pixel verification on 27 December 2026

A fresh JVM execution passed 2,488 tests with no skips. All eight native provenance tests passed.

| Engine | Independent tests run | Failed | Skipped | Local debug APK under `app/build/outputs/v6/` |
| --- | ---: | ---: | ---: | --- |
| Snapmaker 2.4.3 with palette, tower and late conversion patches | 614 | 0 | 0 | `u1-slicer-v6-243-combined-debug.apk` |
| Mainline 2.5.4 with U1 object labels | 40 selected | 0 | 0 | `u1-slicer-v6-254-labels-debug.apk` |

Both runs used the dedicated Pixel 9a, Android Test Orchestrator and strict bridge parity. The 40 selected tests overlap the full suite. The mainline run also includes pilot-only rejection and recovery tests. External fixture tests and physical print quality remain unverified. Both APKs include the existing local app edits, passed native packaging validation and matched the corresponding stripped library byte for byte. APK SHA-256 values are `7605620af3672d8c38f8b58e616f25406e98881f76d713208efb0d8474e17ce9` and `4bc9802b0374155e28e3f378a9aca487107627499bb46f4653cca8f35d3fe830` respectively. The standard support debug APK was restored afterwards.

Both final builds reproduced the 22 and 35 bridge segments on the two tapers. The [control data](v6-taper-controls.json) identifies the final engines as `combined` and `labels`. Benchy had 240 layers on both builds. The time estimates were 2,427 seconds for combined Snapmaker and 2,123 for mainline, compared with 2,166 shipped. These estimates do not establish physical print speed or quality. Keep the shipped binary as the default pending review of the deposition changes and controlled print validation.

## Follow-up regression run

The original Snapmaker 2.4.3 feature build passed 602 of 612 independent tests with no skips. Three failures affected Buzz plates 8 and 9. Seven affected ColorMix body, top-surface and ironing extrusion. The [trace patch](patches/painted-mix-243-trace.patch) was used for diagnosis only.

The new fully painted badge control used four physical slots and an equal mix of slots 3 and 4. With the tower off, T2 appeared eight times and T3 seven times. With the tower on, the planner still requested both tools but emitted only the first T2. The filament footer confirmed zero consumption on T3. The tool-change snippet existed but the tower block lacked its replacement marker.

Orca initializes each tool with the first adhesiveness category when a profile provides a short list. Tower planning instead used zero for missing entries. Planning and emission then disagreed about which block to use. The [tower patch](patches/tower-categories-243.patch) applies the same per-tool lookup in both places. It also supplies entries for direct category indexing. The badge now matches the shipped command counts with and without a tower. All 17 targeted tests passed, including every failure from the first run. The [wide palette patch](patches/buzz-canonical-paint.patch) was also present, so the Buzz results do not isolate its contribution.

### Small-region controls

The [measurements](v6-taper-controls.json) include library hashes and per-role paths from the Pixel. Each row shows internal bridge segments for a 10 mm taper at 15% infill, a 14 mm taper at 15%, and a 10 mm taper at 100%.

| Library | 10 mm | 14 mm | Solid control |
| --- | ---: | ---: | ---: |
| Shipped | 22 | 35 | 0 |
| 2.4.3 with tower fix | 0 | 0 | 0 |
| 2.4.3 with late conversion alone | 22 | 35 | 0 |
| Mainline 2.5.4 before the object-label change | 22 | 35 | 0 |

The [late conversion patch](patches/late-infill-243.patch) evaluates small islands after external surface expansion. Both restored tapers used 2.23 and 2.27 mm of bridge filament respectively. Solid infill path lengths still differ. These are software measurements, with no physical print-quality result.

### Replay the combined candidate

Start at the [Android port](orca-v6-port.md) commit `9a908c5de99bfe55efbbd9bdc261f1b32ab0b0fe` in an isolated fork. Apply the wide palette, tower and late conversion patches in that order with `git apply --index`. Verified that `git write-tree` returns `2e9986b7620c41d585f99e73bf3c6c85f9c49aa2`, the tree of `91e583911ac6c9a4a674c0c9f0ab62b7d46802b3`. The local incremental bundle `app/.cxx/v6-mainline/android-v6-243-combined.bundle` has SHA-256 `6bf39d5e27cfd86bebbc410907a660c0ec6dc9b4dcc830c80774d79d7954a097` and requires `4e2cec3ab81a332c18b27d05e69ddbc63438189a`.

Use the current host JNI bridge with NDK 26 Release, ARM64 and static libc++. Enable `-Pandroid.testInstrumentationRunnerArguments.requireBridgeParity=true` for the combined build. The [mainline pilot](v6-mainline-port.md) is separate.

## Earlier feature builds

The default build still uses the original JNI library. The 2.4.3 build is for testing. Both use the same app ID and include unrelated local Bambu work present in the checkout. Neither diagnostic change below is enabled in either build.

## Local verification

At `fa516c26`, the completed changes passed 2,487 JVM tests. Final Android 17 runs on the Pixel 9a passed 35 targeted candidate tests and 24 standard tests, with zero skips or failures. These overlap and are a subset of the device suite. Both APKs passed 16 KB LOAD/RELRO, extraction manifest and packaged library hash checks. The candidate exports 65 JNI methods and uses NDK 26 Release with Clang 17.0.2. The standard APK was reinstalled after instrumentation.

Local files under `app/build/outputs/v6/` and their SHA-256 values

| Debug APK | SHA-256 |
|---|---|
| `u1-slicer-v6-support-debug.apk` | `9c611c9b2f65442a345649351f07e720fb1bfd7d7d92b7f6b5ddb277f5cceaac` |
| `u1-slicer-v6-243-features-debug.apk` | `a834f1afe811b2a485c2b925a70234180522557429bc54986eac729675a43956` |

No physical print, upgrade, release signing or Play Protect validation was performed.

## Controlled comparisons

The [source investigation](v6-engine-source-deltas.md) suggested two independent tests. The [measurements](v6-deposition.json) identify each stripped library by SHA-256 because the diagnostic variants report the same runtime version as the candidate. The dirty version string identifies the isolated native checkout, where the integration bridge was copied for compilation. The fork remains at `9a908c5de99b`.

Run `EngineComparisonTest#benchy` and `#tetrahedron` on each build. Capture JSON from `V6EngineComparison` and `V6FixturePaths`. The latter counts positive relative E moves with XY travel under the most recent feature comment. Length is projected onto XY. It excludes stationary unretractions and travel, and accounts for I/J arcs. The two STL fixtures use absolute metric XY and relative E. The raw multipart fixture is outside this parser's scope.

### Overhang slowdown

In a diagnostic copy of `libslic3r/GCode.cpp`, replace only the overlap levels 100/90/75/50/25/0 with 90/75/50/25/13/0. Keep all speed settings and other code unchanged. Relink with NDK 26 Release and rerun Benchy.

| Benchy | Shipped | 2.4.3 | 2.4.3 with old thresholds |
|---|---:|---:|---:|
| Motion commands | 143,778 | 163,449 | 150,362 |
| Inner wall extrusion segments | 36,180 | 38,990 | 38,095 |
| Outer wall extrusion segments | 27,771 | 34,102 | 31,017 |
| Inner wall XY mm | 29,935.58 | 29,935.58 | 29,935.58 |
| Outer wall XY mm | 32,410.18 | 32,410.18 | 32,410.18 |
| Estimated print seconds | 2,166 | 2,408 | 2,177 |

The threshold change accounts for 231 of the 242 additional estimated seconds. Inner and outer wall filament combined differs by only 0.01 mm. Equal lengths do not establish identical spatial paths or print quality. Retain the upstream table pending overhang quality evaluation.

### Small-region conversion

In a separate diagnostic copy of `libslic3r/LayerRegion.cpp`, move the small-region conversion block from `prepare_fill_surfaces` to immediately after the active external surface branch assigns `std::move(new_surfaces)` to the region. Read spiral mode from the print config there. Keep the original area threshold and density condition. Run the tetrahedron with the candidate overlap table.

| Tetrahedron XY mm | Shipped | 2.4.3 | 2.4.3 with late conversion |
|---|---:|---:|---:|
| Internal bridge | 42.60 | 0 | 42.60 |
| Internal solid infill | 609.65 | 476.95 | 604.91 |
| Sparse infill | 8.44 | 45.66 | 8.44 |

All 22 internal bridge segments return. The solid path remains 4.74 mm shorter and total motion commands rise from 1,276 shipped to 1,328 in this experiment. A production change would need area-threshold, multi-region, spiral and 100% density cases, plus inspection for unsupported spans. This test alone cannot establish which treatment prints better.

## Feature checks

- With features merged, both STL command hashes matched the [earlier candidate](v6-engine-candidate.json) exactly at default settings.
- The U1 badge used layer 14 on top and layer 0 on the bottom at depths 0/1. At 4/3 the tools extruded on layers 11–14 and 0–2. The same test verified ColorMix top extrusion. Depth is project-specific and available only on U1 with 2.4.3.
- All 12 patterns passed raw STL and embedded 3MF checks on the candidate. Each check requires both the selected pattern in the G-code configuration and deposited sparse infill. The legacy raw STL bridge only supports five choices. Global pickers use that smaller set on the shipped engine.
- Prepare advises on Lightning support bases and explicit mixed support and interface materials. Corrections change persistent overrides and are never applied automatically. An intentional separate interface material can be left as selected.
