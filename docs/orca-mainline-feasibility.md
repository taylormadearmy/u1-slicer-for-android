# E4 · Mainline OrcaSlicer 2.5.4 feasibility

27 December 2026 · [Engine upgrade plan](plans/orca-engine-upgrade.md) · Source review only

**No-go for replacing the Snapmaker candidate this cycle.** Continue E1–E3 on 2.4.3. Mainline has a U1 preset and a mixer, but its default tower path misses the vendor's adhesion grouping and its mixer cannot consume the Android recipe directly. Only 2 of 20 Android file patches apply cleanly. Budget **25–45 engineering days** for a separate parity effort if a reproducible mainline benefit warrants it. Keep one runtime and the 2.2.4 catalogue pin.

This is an early decision on port cost. No native configure, build, slice, device test or performance comparison was performed. The build and paired-fixture portions of E4 remain open. Neither candidate's output is certified by this study.

## Verified inputs

Fetched the exact tag refs from both official GitHub repositories into an isolated bare repository. Both resolve to the expected prefixes and both root `version.inc` files agree with the tags. This verifies ref identity, without a signature or binary provenance claim.

| Ref used below | Commit | Evidence |
|---|---|---|
| M · [OrcaSlicer v2.5.4](https://github.com/OrcaSlicer/OrcaSlicer/tree/74449c731fb5ebcbb13dd950aa2016feef83a76c) | `74449c731fb5ebcbb13dd950aa2016feef83a76c` | `SoftFever_VERSION` 2.5.4 |
| S · [Snapmaker v2.4.3](https://github.com/Snapmaker/OrcaSlicer/tree/4e2cec3ab81a332c18b27d05e69ddbc63438189a) | `4e2cec3ab81a332c18b27d05e69ddbc63438189a` | `Snapmaker_VERSION` 2.4.3 |
| P · supplied `android-v6-243.bundle`, branch `android-v6-243` | `9a908c5de99bfe55efbbd9bdc261f1b32ab0b0fe` | Bundle requires S. Fetch succeeded with S present. 33 commits in S..P |
| Android host | `8935c075b10b1b868d005aaa807c9ad4e71f2b17` | [CMake](../app/src/main/cpp/CMakeLists.txt) and [bridge](../app/src/main/cpp/src/sapil_print.cpp) in this checkout. P is the engine bundle only |

### Size and replay evidence

* S → P across the repository changed 20 files (+1,258/−91), including +719/−39 in `GCode.cpp`. P → M under `src/libslic3r` changed 615 files (+136,077/−54,561). S → M alone changed 615 (+136,110/−53,512). These are endpoint differences across forks, including unrelated upstream work.
* Checking each aggregate S → P file diff independently against an index loaded from M gave **3 missing paths**, **15 context failures** and **2 clean** (`Thread.cpp`, `TriangleSelector.hpp`). The missing paths were `deps_src/clipper/clipper.cpp` and `src/libslic3r/MixedFilament.{cpp,hpp}`. Even the selector implementation failed. This measures textual portability, not the number of commits or behaviors requiring rewrites.
* P → M additions/deletions include `GCode.cpp` +8,474/−7,151, `GCode/ToolOrdering.cpp` +2,781/−893, `GCode/WipeTower2.cpp` +1,579/−3,487 and `Format/bbs_3mf.cpp` +1,478/−375. Review by behavior using the [migration inventory](orca-migration-inventory.md).

## U1 tool changes and material grouping

Engine paths below are relative to `src/libslic3r`. Line numbers refer to the pinned trees.

1. **Tower dispatch changes the meaning of the same setting.** P `Print.cpp` 3247, 3401, 3484–3487 selects WipeTower2 for non-Bambu and sends it adhesiveness categories. P `GCode/WipeTower2.cpp` 1546, 1842–1845 uses category blocks. M [Print.hpp](https://github.com/OrcaSlicer/OrcaSlicer/blob/74449c731fb5ebcbb13dd950aa2016feef83a76c/src/libslic3r/Print.hpp#L1353) forces Type1 for Bambu and otherwise reads `wipe_tower_type`, default Type2 (`PrintConfig.cpp` 7184–7193). M `Print.cpp` 5382–5384, 5539–5545 feeds categories to **Type1**, while Type2 starts at 5605. M `GCode/WipeTower.cpp` 4438 implements category lookup. No `filament_adhesiveness_category` reference occurs in M's WipeTower2 pair. Test a Type1 prototype against a Type2 grouping port before choosing. Switching globally would also change purge and tool planning.
2. **Tower entry needs an explicit equivalent.** P `GCode.cpp` 919, 977, 1016–1024 distinguishes wall-gap detours from direct XY travel after a non-priming change and updates last position. M has zero `wipe_tower_wall_gap` references in the core versus six files in P. Inspect M `GCode.cpp` 1217–1277 and the emitted path before accepting either tower. Compare Z lift, XY entry, return, plate offsets and near-edge bounds with gap off and on.
3. **Load/retract behavior remains unproven.** P's grouped change calls Change then Load (`GCode/WipeTower2.cpp` 1879–1885). M Type1 calls Unload, Change, Load (3559–3562 in `GCode/WipeTower.cpp`). M Type2 also has Unload and Load calls (1405–1414). Guards such as `m_semm` and ramming flags can suppress motion. Compare actual E deltas, retract recovery, temperatures and T commands for same-material colour swaps and PLA/PETG separately. Function names alone cannot establish a regression.
4. **Keep Android macro ownership.** M's [U1 base](https://github.com/OrcaSlicer/OrcaSlicer/blob/74449c731fb5ebcbb13dd950aa2016feef83a76c/resources/profiles/Snapmaker/machine/fdm_U1.json) uses Klipper, disables single-extruder multi-material, leaves change G-code empty and includes conditional T4/T5 temperature arguments in `PRINT_START`. Preserve the resolved four-slot Android start/end templates. Check initial tool, only used heaters, purge positions, object exclusion, one end sequence and no tool outside T0–T3. Conditional template text is no proof of emitted commands.

## ColorMix and projects

| Contract | Evidence and required work |
|---|---|
| Recipe and identity | Android `sapil_print.cpp` 1060–1066 writes one `mixed_filament_definitions` string. P references it in eight core files including `Format/bbs_3mf.cpp` 643. P `MixedFilament.cpp` 394–396, 505–507, 586 onward handles mode, fine lines and glaze. M has zero references. M `PrintConfig.cpp` 3559–3603 registers seven mixed-slot arrays and `Format/bbs_3mf.cpp` 273–274 defines XML tags. Preserve the original recipe and its t/f/i flags on round trip. Translate physical IDs, weights and virtual slots explicitly, including sparse indices and disabled rows. |
| Planning | M [ToolOrdering.cpp](https://github.com/OrcaSlicer/OrcaSlicer/blob/74449c731fb5ebcbb13dd950aa2016feef83a76c/src/libslic3r/GCode/ToolOrdering.cpp#L2333) resolves used mixed slots with component and sublayer ratios. P `GCode/ToolOrdering.cpp` 111–115, 884–896 registers all required tools for top solid infill and glazing before tower planning. Preserve this step for painted and object assignments. A layer-level resolution alone cannot guarantee within-line tool availability. |
| Extrusion | P `GCode.cpp` 4742, 5162, 5233 and 6862–6889 builds weighted sequences, splits lines and offsets ironing phase. Port Stripes, Proportional, 1.5 mm Bayer Dither, nozzle/2 fine lines and glaze together with the planned-tool gate. For 2–4 components verify actual role-specific extrusion, no virtual T commands, no unplanned component and unchanged output when disabled. Use the five mix suites in the inventory plus project restore. |

## Android headless integration

* Of **187** unique literal `LIBSLIC3R_DIR` C++ paths in the Android Orca core list (CMake lines 567–783), all exist in P and **five** are absent in M — `clipper.cpp`, `FilamentHotBedNozzleRules.cpp`, `GCode/PostProcessor.cpp`, `MixedFilament.cpp`, `filament_mixer.cpp`. Separately, both bundled Clipper1 sources at lines 315–320 are absent and `sapil_print.cpp` 21 includes the missing `libslic3r/clipper.hpp`. The optional WipeTowerHelper check at 1149 can skip its missing file. Reconcile Clipper2 types and repeat the finite/overflow fixtures before retiring Clipper1 fixes.
* Both projects request C++17. M [core CMake](https://github.com/OrcaSlicer/OrcaSlicer/blob/74449c731fb5ebcbb13dd950aa2016feef83a76c/src/libslic3r/CMakeLists.txt#L627) requests CGAL 6.2, OpenCV core, Assimp, OpenCASCADE, JPEG and Draco (627–629, 692–696), and links Clipper2 and TBB including tbbmalloc (764–795). SLVS is CAD-conditional. Android uses its own source list, serial wrappers and stubs. Audit versions and exclude unused importers before adding dependencies. Desktop requirements do not establish the minimal Android link set.
* Trace new units including `FilamentMixer.cpp`, `GCode/OrderingStrategies.cpp`, `WipePathHelpers.cpp` and `WipeTowerEstimate.cpp` through the link. Reconcile stubs, generated headers, preview parser and cancellation. Retest serial barrier behavior and retain JNI descriptors. M lacks P's `snapmaker_authored_profile` registration. Restore it before testing override precedence and the scoped legacy fallback (`sapil_print.cpp` 1141–1147).
* Compare selected-plate geometry, modifier types and file-to-physical mapping on Buzz, skull and Prusa fixtures. Keep generic snapshot fingerprints, slot limits, CC1 stock/COSMOS routes and opt-in Bambu separate. Check Klipper/Marlin macros and Bambu plate packaging with mocks. Include negative cross-target cases.

## Decision gates and remaining estimate

Estimates for one experienced contributor, assuming an accepted Snapmaker baseline and reusable fixtures. Excludes release and external testing waits.

| Work | Days | Stop condition |
|---|---:|---|
| Headless source/dependency adaptation and JNI smoke | 5–9 | No reproducible ARM64 Release link or single-tool slice with cancellation recovery |
| U1 towers, tool changes and macros | 5–9 | Unexplained movement, heating, grouping or tool differences |
| ColorMix planning, emission and persistence | 8–14 | Lost recipes, painted mapping drift or tower mismatch |
| Project, generic, Bambu and preview integration | 4–7 | Wrong plate, profile, artifact or preview |
| Paired regression, performance and packaging checks | 3–6 | Any unexplained regression under the plan's comparison protocol |

First try to reproduce a build-plate-only support-enforcer or bridge-gap defect on the accepted fork. Prefer an isolated fix with a regression fixture. Reopen the full port only for demonstrated benefits that justify the estimate. Start with a time-boxed link and four-tool tower experiment, then re-estimate before implementing ColorMix. Apply the plan's full E1–E3 gates before promotion.

## Reproduce the source checks

Use a disposable bare repository with the supplied bundle path in `BUNDLE`. Run inside that repository with Git Bash. The index is local to the study. No checkout is required.

```bash
git fetch --no-tags --depth=1 https://github.com/OrcaSlicer/OrcaSlicer.git refs/tags/v2.5.4:refs/e4/mainline
git fetch --no-tags --depth=1 https://github.com/Snapmaker/OrcaSlicer.git refs/tags/v2.4.3:refs/e4/snap
git fetch "$BUNDLE" refs/heads/android-v6-243:refs/e4/port
M=refs/e4/mainline S=refs/e4/snap P=refs/e4/port
git show-ref
git rev-list --count "$S..$P"
git diff --stat "$S" "$P"
git diff --numstat "$P" "$M" -- src/libslic3r
git diff --shortstat "$P" "$M" -- src/libslic3r
git read-tree "$M"
git diff --name-only "$S" "$P" | while read -r file; do
  git diff "$S" "$P" -- "$file" | git apply --cached --check - && echo "clean $file"
done
git grep -nE 'filament_adhesiveness_category|mixed_filament_definitions|wipe_tower_wall_gap' "$P" "$M" -- src/libslic3r
```

For the source count, extract unique uncommented lines beginning with literal `${LIBSLIC3R_DIR}/` after whitespace in the stated Android line range, retain .cpp paths, strip the variable prefix and compare case-sensitively with each `git ls-tree -r --name-only` listing under `src/libslic3r/`. This excludes separate targets and conditional additions.
