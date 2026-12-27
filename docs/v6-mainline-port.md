# Orca 2.5.4 Android source port

This private experiment starts from [OrcaSlicer v2.5.4](https://github.com/OrcaSlicer/OrcaSlicer/tree/74449c731fb5ebcbb13dd950aa2016feef83a76c). It covers the first headless source changes in the [feasibility study](orca-mainline-feasibility.md). Compilation, linking and runtime parity remain unverified. The production gitlink, native library and catalogue stay unchanged.

## Inputs and handoff

| Input | Identity |
| --- | --- |
| Android host inspected | `7a50ba489e8cefbabd584bcc332c37c917f2623a` |
| Upstream base | `74449c731fb5ebcbb13dd950aa2016feef83a76c`, cached E4 ref `refs/e4/mainline`, root `version.inc` reports 2.5.4 |
| Reference Android delta | Snapmaker `4e2cec3ab81a332c18b27d05e69ddbc63438189a` through `9a908c5de99bfe55efbbd9bdc261f1b32ab0b0fe` in E4, reviewed as a behavioral reference only |
| Local branch | `android-v6-254` at `e9f91c52df77940e9986e557a50d648ac21060a7` |
| Result tree | `26f8723ca8af6b956782fc9cef15db1149dc3125` |
| Incremental bundle SHA-256 | `be26dddd821fc8a63cdb3cb6a481cbf97cc7c52726f1611d8f8044b353756e76` |

The originating worktree is `C:\Users\kevin\.t3\worktrees\u1-slicer-for-android\t3-429bea7c-412a2ef772856c7a`. Its ignored `app/.cxx/mainline/` directory contains the independent checkout at `cpp/orcaslicer` and the private bundle `android-v6-254.bundle`. The checkout fetched objects locally with no persistent alternate or remote. Preserve the bundle before disposing of the worktree. The host commit alone does not contain the engine changes.

## Replay

Run in Git Bash with the supplied bundle at the indicated path and a **fresh** target directory. The only prerequisite commit is the upstream base. The original checkout used the local E4 cache of the tag.

```bash
set -eu
bundle="$PWD/app/.cxx/mainline/android-v6-254.bundle"
echo "be26dddd821fc8a63cdb3cb6a481cbf97cc7c52726f1611d8f8044b353756e76  $bundle" | sha256sum -c -
base=74449c731fb5ebcbb13dd950aa2016feef83a76c
target=app/.cxx/mainline/cpp/orcaslicer
test ! -e "$target"
git init "$target"
cd "$target"
git config core.longpaths true
git config core.autocrlf false
git fetch --depth=1 --no-tags https://github.com/OrcaSlicer/OrcaSlicer.git refs/tags/v2.5.4
test "$(git rev-parse 'FETCH_HEAD^{commit}')" = "$base"
git bundle verify "$bundle"
git fetch "$bundle" refs/heads/android-v6-254:refs/heads/android-v6-254
git switch android-v6-254
test "$(git rev-parse HEAD)" = e9f91c52df77940e9986e557a50d648ac21060a7
test "$(git rev-parse 'HEAD^{tree}')" = 26f8723ca8af6b956782fc9cef15db1149dc3125
git diff --check "$base" HEAD
```

Verified the bundle against E4, fetched it into a separate bare repository with E4 objects available, and checked six commits, the result tree and a clean whitespace diff. No native build or device tests ran here.

## Patch ledger

| Commit | Change | Check during integration |
| --- | --- | --- |
| `d617ef64` | Use the serial TBB wrapper before oneAPI in PrintObject. Set the calling thread's C locale without waiting for workers. | Keep the host serial include directory first. Check repeated slicing, cancellation and locale recovery on ARM64. Other TBB APIs can still use workers. |
| `a9a1cb3a` | Exclude desktop STEP meshing, Assimp, Draco and exterior face detection. Count actual parts when splitting. Copy overlapping modifiers using transformed bounds before resetting the part offset. | Keep the host STEP header override. Exercise translated and rotated parts, shared modifiers, paint remapping and disconnected shells. Bounds can overlap more than one part. |
| `1e67b66f` | Use bundled Boost UUID MD5 for Android file and 3MF plate checksums. Fail on unreadable input. | Compare uppercase 32-character plate metadata with the archived G-code bytes, including multi-buffer files. Assumes host Boost 1.84 default digest ordering. |
| `4ad8601f` | Register the Android authored-profile string option. | Check embedded profile precedence, unmarked files and the scoped legacy fallback in the bridge. |
| `02594f89` | Initialize geometry and fake tower metadata, bound estimated-time formatting and report tree support range failures without negating the minimum coordinate. | Stage host `cpp/src/sapil_diagnostics.h` and its `cpp/include/sapil.h` beside the checkout and link diagnostics. Check bounds and time comments. |
| `e9f91c52` | Keep owned polygons on the no-libnoise Android path. Skip incompatible legacy fuzzy calls and retain layer context on perimeter failures while propagating cancellation. | Keep the host no-op grouping stub. Fuzzy skin remains unavailable. Test classic, Arachne, thin walls and cancellation. |

## Outstanding work

* Reconcile host CMake sources, dependencies, generated headers, stubs and JNI with this tree. Verify NDK 26 ARM64 Release and link before attempting parity tests.
* Mainline already initializes instance and object IDs and checks empty painted polygons. Its Clipper2 path needs independent finite and overflow tests. The Clipper1 arithmetic patches do not apply.
* Leave ColorMix, H2C folding and tower behavior for coordinated tool planning and segmentation work. Mainline's slot arrays require a physical versus virtual ID decision before folding states 5–8.
* The donor F71 override emits Klipper object definitions for every Android flavor. Mainline still dispatches by flavor here. Verify the U1 fallback with no embedded profile and retain generic Marlin and Bambu behavior before choosing a target-specific override.
