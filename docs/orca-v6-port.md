# Snapmaker 2.4.3 isolated port, 27 December 2026

This isolated ARM64 candidate has linked and run on a Pixel 9a. The Android gitlink and default packaged JNI library remain at the baseline. See [sprint verification](v6-sprint.md) for the remaining output differences.

## Observations

Android base `95ed8c0ef0300d331770872a0fce852ce53c9c6b` pins `f3c6081993c9b7b7b704b22d0f15ec8019f3c5b3`. The cached debug and release APKs both contain that checkout's **binary bytes**. Their app source revisions are unknown. The checked-in library has 65 JNI exports for 65 Kotlin declarations, Clang 17.0.2 and ELF build ID `5b74c20e52527298b0cc4310f93c86e7fbcbd918`. It reports a legacy 2.2.4 string. The fork source says 2.3.3. Neither observation establishes the binary's source revision.

[Observed APK and dependency hashes](orca-v6-observations.json) cover the archived files and the available prebuilt cache. The cache is an input to this experiment. Its historical use has not been established. The parent was already at `207a17c2` with local changes when inspected. Its submodule was clean at the same gitlink. Keep the archived files private under `app/.cxx/e0`.

## Reproduce the source comparison

The [official latest release](https://github.com/Snapmaker/OrcaSlicer/releases/tag/v2.4.3) returned v2.4.3 at kickoff. The following commands run inside the isolated fork.

```sh
git fetch --no-tags https://github.com/Snapmaker/OrcaSlicer.git refs/tags/v2.4.3:refs/vendor/snapmaker/v2.4.3
git rev-parse 'refs/vendor/snapmaker/v2.4.3^{commit}'
# 4e2cec3ab81a332c18b27d05e69ddbc63438189a
git merge-base f3c6081993 refs/vendor/snapmaker/v2.4.3
# 9921461fc99745ac22ef331c7720383aabc04987
git range-diff 9921461fc9..f3c6081993 4e2cec3..82f45707d1
```

The local branch `android-v6-243` replays the same 31 subjects in order and changes the same 18 files. Range-diff pairs the identical 1.5 mm dither edits out of order. Commit order and the final default are preserved. The modifier split appears as a removal and addition because upstream now attaches each modifier once. On Android the port preserves the previous per-part behavior and subsequent bounds filter. Test spanning modifiers before considering the vendor behavior.

Other conflict decisions preserve the mask guard inside the shared append helper, retain upstream rib and outer-wall fields alongside initialized tower dimensions, keep cached instance names with Android exclusion commands, and reuse upstream's atomic include. Additional fork commits `8a3fe99285` and `9a908c5de9` move EVP out of the public header and use the cached Boost UUID MD5 implementation for Android file checksums. A host harness substituted standard streams and filesystem calls and matched Python for 0, 3, 65536 and 131328 bytes. Verify the real Android I/O path separately.

## Build and acceptance

Use the NDK 26.1.10909125 Release configuration from AGENTS.md with CMake 3.22.1 and Ninja, API 26, ARM64, static C++ and one job. Configure each checkout separately. Use the prebuilt cache via `-DEXTERN_DIR=D:/projects/u1-native-deps-cache/extern` and copy its stub directories to the local extern directory. The serial TBB shims must come from this checkout. The existing setup script restores the gitlink, so run it only before selecting the private fork branch.

CMake reads the fork version files and checks them against each other. The file-format version stays `01.10.01.50`. The catalogue remains `v2.2.4`. Run these commands from the Android root with Python 3.11+ and a configured build directory.

```sh
python scripts/test_native_provenance.py
ninja -C app/.cxx/port -j1 orca_identity
ninja -C app/.cxx/port -j1
python scripts/native_provenance.py --build app/.cxx/port --deps D:/projects/u1-native-deps-cache/extern --artifact app/.cxx/port/libprusaslicer-jni.so --output app/.cxx/port/observations.json
```

Compare the generated `engine-source.json` runtime field with JNI and diagnostics on the candidate. The observation command records the current checkout, so archive the build-time manifest before changing revisions. Only compare stripped copies. Keep unstripped symbols. Require an independent clean baseline build, artifact and output comparisons, device fixtures, static APK validation and publication of the fork commit before integrating the gitlink.

The headless build now includes extrusion processing, the tower helper, project schema and the filament color library. The first link exposed six missing color symbols from PresetBundle. Linking the upstream implementation fixed them. The desktop allowlist, preset flow variants, SSWCP protocol and mesh processing units are excluded.

## Device build

Place the stripped candidate at `app/.cxx/v6-test/jniLibs/arm64-v8a/libprusaslicer-jni.so`. Use `./gradlew --init-script scripts/v6-candidate.gradle -Pv6Mainline=false assembleDebug`. This opt-in script disables release variants and directs output into `app/.cxx/v6-test/build`. Verify that the hash of the APK library matches the input and validate native page size before running targeted tests with the same init script. The package ID is unchanged. Restore the normal debug build on the test phone after the run.

The clean baseline from `f3c6081993` rebuilt to 22,766,392 bytes. Only bytes 736 through 755 differ from the checked-in binary. They are the GNU build ID payload, as verified with llvm-readelf. The rebuilt ID is `fd1c7d0b30e23bef80c80d78525a6c5832e6d620`. This establishes equivalent stripped code and data despite the old JNI version label.

The first candidate passed all 26 JNI tests but could not slice because the new process schema expects vector options. The bridge now consults the schema for 23 motion defaults. Process values use a standard flow variant shared by the tools. Filament flow metadata is separate. Older profiles omit the desktop-generated tables, which caused temperature headers to lose all but the first value. The bridge expands singleton standard metadata to the number of filaments and preserves explicit multi-variant tables. Two independent-tool and two PETG support tests caught this issue. All four passed after the fix alongside four additional checks.

The revised 23,248,488-byte candidate has 65 JNI exports, Clang 17.0.2 and SHA-256 `c8a33e1bdd4e75baec4cc9308becaf19523ac99d52df779fefda1c02312cd108`. The isolated Android checkout reports `467d4f04fadb` plus local CMake and bridge edits. The fork reports `9a908c5de99b`. Keep the dirty marker until the candidate can be built from published source.

## Patch ledger

Status describes source replay only. The Pixel tests exercise a subset of the patches.

| Old | Port | Status | Patch |
| --- | --- | --- | --- |
| `3670945c6f` | `3b0630f3d4` | adapted | fix: widen sprintf buf[128] to buf[256] in run_post_process() |
| `d2ac4ecdf2` | `852f9acf12` | retained | fix: skip TBB thread pool barrier on Android (serial shim compatibility) |
| `26ccd89495` | `eb4346bcee` | retained | fix: harden Clipper1 against NaN/Inf coordinates + diagnostic logging (Android) |
| `abf4f5ce62` | `190ca50454` | retained | fix(I2): clamp large-but-finite IntersectPoint q to Clipper hiRange on Android |
| `ca51a3c752` | `9395fb3326` | retained | fix: guard Clipper IntersectPoint and Round against ARM64 int64 overflow |
| `86424e89e0` | `ad8be0dd3d` | adapted | fix: initialise uninitialised PrintObject/FakeWipeTower/Print members to prevent LLONG_MIN Clipper coords |
| `a386de6daf` | `24f65038cb` | retained | fix: fold H2C paint states 5-8 → 1-4 for Snapmaker U1 4-extruder limit |
| `19a1dbe63d` | `e104a4a657` | retained | fix(triangle-selector): drop H2C fold from multi-state get_facets |
| `10ed70a1f6` | `6d4189a024` | retained | docs(triangle-selector): explain single-state get_facets retains H2C fold |
| `a4611d1f12` | `433fcb89a9` | adapted | fix(F71): emit EXCLUDE_OBJECT_DEFINE for all gflavors on Android |
| `9d6c160a76` | `e45efc5ea0` | adapted | fix(M3-B): suppress H2C paint-state fold when virtual mix filaments are active |
| `43d79bb327` | `4674f52b0a` | retained | feat(colormix): within-layer top-surface mix split routed via by-tool islands |
| `0d0edd773d` | `e13e4418de` | retained | fix(colormix): only split top surfaces when all mix tools are planned in the layer |
| `5a002e4076` | `3ebaa61669` | retained | refactor(colormix): dedupe split/routing machinery + review polish |
| `ae237449b3` | `478f6f6719` | retained | fix(colormix): k_min_direction_segment_len cannot be constexpr (runtime SCALING_FACTOR) |
| `4a5db7fa93` | `b71b0cb909` | retained | feat(colormix): parse per-row top-surface mode/fine/glaze tokens |
| `35df36de36` | `cb5c3b8eef` | retained | feat(colormix): proportional + dither top-surface modes |
| `0acfda8290` | `3507c0bd53` | retained | feat(colormix): fine top lines + ironing glaze region overrides and routing |
| `abe137cc25` | `fd160d5cfa` | retained | perf(colormix): cache per-filament component shares in gcode export |
| `307bec4b19` | `49e63b133b` | retained | fix(colormix): ordinal Bayer dither — spatial cells went blocky at fixture scale |
| `d0e703ce5a` | `c80ecc29ab` | retained | fix(colormix): restore 1.5mm dither dash — 1.0 was tuned to a diluted metric |
| `b0aa6e1f19` | `d3e3c1f115` | retained | fix(colormix): 1.0mm dither dash — 1.5mm measured 1.47x on the mix-tool gate (needs 2x) |
| `32eac5e913` | `dd8d7b9ccc` | retained | fix(colormix): 1.5mm dither dash default (run-length gate replaces count ratio) |
| `b9b4e44d61` | `75338d5cc0` | retained | fix(B145): count mix component tools so single-object mix keeps its prime tower |
| `978e3f2d47` | `5c8689b3ae` | retained | fix(B146): keep mix filament id for painted top-surface mix regions so the within-layer split fires |
| `e29830e644` | `817a68a104` | retained | fix(B147): broaden B146 collapse-prevention to all enabled painted mixes (STRIPES + fine_top_lines were excluded) |
| `2c8a5385bc` | `3ecce87cdb` | retained | fix: honor top-surface mix mode off |
| `4354147934` | `2e41e1cd65` | adapted | Fix mesh splitting for modifiers |
| `34552d1939` | `e44fa2a47e` | retained | Fix split crash and modifier bounds |
| `2535da4cbd` | `0d612db11b` | retained | Harden Android perimeter generation |
| `f3c6081993` | `82f45707d1` | retained | feat(config): register authored profile marker |
