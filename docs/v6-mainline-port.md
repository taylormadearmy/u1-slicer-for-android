# Orca 2.5.4 Android source port

The v6 engine target starts from [OrcaSlicer v2.5.4](https://github.com/OrcaSlicer/OrcaSlicer/tree/74449c731fb5ebcbb13dd950aa2016feef83a76c). It covers the first headless source changes in the [feasibility study](orca-mainline-feasibility.md). The ARM64 candidate supports ColorMix, H2C paint and multi-tool slicing. The v6.0.0-beta.2 APK uses the checked-in 2.5.4 native library built from the patch stack below. The gitlink and printer catalogue remain on the older branch. Use the mainline build instructions here to rebuild the v6 library.

## Inputs and handoff

| Input | Identity |
| --- | --- |
| Android host tested | `0235ea31d0cb` plus local bridge fixes and pre-existing Bambu changes |
| Upstream base | `74449c731fb5ebcbb13dd950aa2016feef83a76c`, cached E4 ref `refs/e4/mainline`, root `version.inc` reports 2.5.4 |
| Reference Android delta | Snapmaker `4e2cec3ab81a332c18b27d05e69ddbc63438189a` through `9a908c5de99bfe55efbbd9bdc261f1b32ab0b0fe` in E4, reviewed as a behavioral reference only |
| Local branch | `android-v6-254` at `8ee457b7e217a4bb8eb908b8da387eae06a9c0f4` |
| Result tree | `9e475efad4ed22d394d590071c7afd89c0e667f0` |
| Incremental bundle SHA-256 | `a4eaf2729a2480029646b0997aef58805931079cb6f073706f1c63dd02b3f70d` |

## Replay

The [headless patch](patches/mainline-254-android.patch) followed by the H2C, tower, ColorMix, temperature and spool patches reproduces the compiled source tree from upstream without access to the private fork. Verified with a separate Git index. Run from the Android repository in Git Bash with a fresh target directory.

```bash
set -eu
patches="$PWD/docs/patches"
base=74449c731fb5ebcbb13dd950aa2016feef83a76c
target=app/.cxx/mainline/cpp/orcaslicer
test ! -e "$target"
git init "$target"
cd "$target"
git config core.longpaths true
git config core.autocrlf false
git fetch --depth=1 --no-tags https://github.com/OrcaSlicer/OrcaSlicer.git refs/tags/v2.5.4
test "$(git rev-parse 'FETCH_HEAD^{commit}')" = "$base"
git switch --detach "$base"
for part in 254-android h2c tower colormix mix-temperatures mix-spools; do
    git apply --index "$patches/mainline-$part.patch"
done
test "$(git write-tree)" = 9e475efad4ed22d394d590071c7afd89c0e667f0
git diff --cached --check
git commit -m "Apply Android multi-tool port to Orca 2.5.4"
```

This creates a local commit with its own identity. To restore exact historical provenance instead, verify the SHA-256 above and fetch branch `android-v6-254` from the local incremental bundle `app/.cxx/v6-mainline/android-v6-254-multi3.bundle` into the upstream checkout before applying any changes. The bundle already includes the patch.

## Patch ledger

| Commit | Change | Check during integration |
| --- | --- | --- |
| `d617ef64` | Use the serial TBB wrapper before oneAPI in PrintObject. Set the calling thread's C locale without waiting for workers. | Keep the host serial include directory first. Check repeated slicing, cancellation and locale recovery on ARM64. Other TBB APIs can still use workers. |
| `a9a1cb3a` | Exclude desktop STEP meshing, Assimp, Draco and exterior face detection. Count actual parts when splitting. Copy overlapping modifiers using transformed bounds before resetting the part offset. | Keep the host STEP header override. Exercise translated and rotated parts, shared modifiers, paint remapping and disconnected shells. Bounds can overlap more than one part. |
| `1e67b66f` | Use bundled Boost UUID MD5 for Android file and 3MF plate checksums. Fail on unreadable input. | Compare uppercase 32-character plate metadata with the archived G-code bytes, including multi-buffer files. Assumes host Boost 1.84 default digest ordering. |
| `4ad8601f` | Register the Android authored-profile string option. | Check embedded profile precedence, unmarked files and the scoped legacy fallback in the bridge. |
| `02594f89` | Initialize geometry and fake tower metadata, bound estimated-time formatting and report tree support range failures without negating the minimum coordinate. | Stage host `cpp/src/sapil_diagnostics.h` and its `cpp/include/sapil.h` beside the checkout and link diagnostics. Check bounds and time comments. |
| `e9f91c52` | Keep owned polygons on the no-libnoise Android path. Skip incompatible legacy fuzzy calls and retain layer context on perimeter failures while propagating cancellation. | Keep the host no-op grouping stub. Fuzzy skin remains unavailable. Test classic, Arachne, thin walls and cancellation. |
| `dd558030` | Make the negative build-volume sentinel signed on ARM64. | Check out-of-bounds handling. |
| `f37476a8` | Build flush colour conversion without desktop wxColour serialization. | Verify colour conversions before enabling multi-tool work. |
| `92f850de` | Use the host diagnostic header via the include path. | Verify generated runtime identity. |
| `a68de3fd` | Build the texture metadata codec without desktop texture baking. | Texture baking remains unavailable. |
| `4b1f6891` | Use the target selected by Android for Klipper object labels on U1, including the Marlin temperature fallback. | Test DEFINE, START and END markers and switching to a Marlin machine. |
| `65fbdbf2` | Limit H2C aliases to small unmixed palettes. | Check H2C Benchy, shoe and both wide Buzz plates. |
| `c01a9f4e` | Resolve tower categories, prime volumes and footprint for physical tools. | Check mixed components with and without a tower. |
| `617d7ed8` | Plan ColorMix surface modes, fine lines and ironing. | Check body cycling, surface extrusion and physical tool IDs. |
| `2896b428` | Export physical heater temperatures while retaining virtual planning slots. | Check coloured Benchy PETG support and interface metadata. |
| `8ee457b7` | Report physical diameter and density in the inventory header. | Exercise real-load blends through the Android ViewModel. |

## Android build

Use the project's NDK 26.1.10909125 Release configuration with Android API 26, ARM64, static libc++, and Ninja `-j1`. Use a fresh build directory and pass `-DORCA_MAINLINE_DIR=<absolute patched checkout>` and `-DORCA_MAINLINE_CGAL_INCLUDE=<absolute CGAL-6.2.1/include>`. The CGAL archive used here has SHA-256 `eebd737d9b7f0199647ba5c1f9f6c7a3d0651aacef9c2fd4dedc52da6c25edbe`. Keep the normal Android dependencies in the host tree.

Strip with NDK llvm-strip `--strip-unneeded` into `app/.cxx/v6-mainline/apk/jniLibs/arm64-v8a/libprusaslicer-jni.so`. Build with `./gradlew --init-script scripts/v6-candidate.gradle -Pv6Mainline=true assembleDebug assembleDebugAndroidTest`. The script disables release variants. Use the same flags for connected tests on the dedicated test phone. The debug APK shares the app ID with standard builds.

The pilot built with Clang 17.0.2 has 65 JNI exports and 28,925,448 stripped bytes. Its SHA-256 is `01e4ef242ae34b2cdae985fc36c9d48ea77aa2d02edd40f3b582257b561f6c91`. The library inside the APK matched byte for byte. The APK passed 16 KB LOAD and RELRO checks, dependency checks and extraction manifest validation. Local Android changes were present, so expect a dirty runtime label. The first pilot rejected painted, multi-tool, wipe tower and ColorMix jobs. The multi-tool candidate supersedes those restrictions.

The multi-tool build uses engine `8ee457b7` and a locally modified Android checkout. Its stripped library has 28,982,704 bytes, 65 JNI exports and SHA-256 `4d5066154596db1907b28ef6929a9a6c2be1b525d7a7db91719adf0680bc0571`. The archived debug APK has SHA-256 `e5f4ad3d78fcd2b1cbfc83dbe6b2c15bf8324dc791a3b73b603c40e74b6f52ca`. Its packaged library matched exactly. Both the native page-size checks and extraction manifest check passed.

The bridge expands the shared purge matrix per nozzle, sets one-based manual routing and maps source variant columns before adding virtual recipes. Explicit Smart Paint depth zero becomes one layer. Missing depth settings remain inherited. Virtual planning temperatures stay out of the physical temperature list in exported G-code.

## Pixel verification

The initial single-tool build passed six smoke tests. Expanding to 38 tests found one failure. Raw U1 STL output lacked Klipper object definitions because its temperature fallback uses Marlin. The Android bridge now sets the U1 label flag after profile merging. Only object definition, start and end commands use that flag. The corrected build passed [40 selected tests](v6-engine-experiments.md) including the original failure, U1 to Marlin switching in one process, A1 Mini, temperatures, support generation, cancellation, repeatability, imported assignments and bridge controls.

The first 55-test multi-tool run passed 52 cases including Buzz plates 8 and 9. It skipped paint depth and failed H2C remapping and PETG support. After the bridge and heater changes, 18 focused tests passed without skips, covering both failures, depth, painted mixes, surface modes and wipe towers.

The initial full Pixel run passed 601 of 618 cases. All 17 failures passed on focused reruns after correcting the generic and raw U1 import paths, limiting raw plate filtering to confirmed multi-plate projects, matching H2D nozzle preferences and exporting physical inventory. The raw dual-material cube extruded on T0 and T1. The fish extruded on T0 and T1 with a T3 base.

## Integrated verification on December 28

The second run on the dedicated Android 17 Pixel 9a passed **618 of 618** independent tests with strict bridge parity enabled. The runner reported zero failures, errors or skips. The JVM run passed 2,489 tests with no skips. Eight native provenance tests passed.

Using the same archived debug APK and matching test APK, the full project batch passed all **37 scenarios**. These include 27 U1 files, seven offline H2D files, two Smart Paint round trips and the upload-only printer wizard. All three local mock-host tests passed, including separate start-request checks against mocks only.

Both published APK fixtures (4.0.4 and 4.0.5) matched their expected hashes and signing certificate. Upgrade and reinstall checks passed for printer data, profile identity, saved jobs, credentials and slicing. The fixture driver restored the candidate and verified all 171 pre-upgrade test files byte for byte. No physical print, firmware operation, publication or remote push took place.

## Outstanding work

* Mainline already initializes instance and object IDs and checks empty painted polygons. Its Clipper2 path needs independent finite and overflow tests. The Clipper1 arithmetic patches do not apply.
* Native H2D planning uses the profile's preferred alternating nozzle assignment. Final packaging checks nozzle reach and explicit routing. This does not establish physical printer compatibility.
