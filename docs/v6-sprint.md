# v6 development checkpoint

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

2,455 JVM tests passed through Prepare, then 2,456 including catalogue search. The latter also compiled the Android tests. Five native provenance tests passed. Early runs that overlapped source edits and APK packaging failed during test compilation and DEX caching. Use one packaging operation at a time per checkout.

## Native build handoff

The isolated checkout is `C:/Users/kevin/.t3/worktrees/u1-slicer-for-android/t3-351034cb-0ad16cb1b10c3fdb`. Its fork HEAD is `9a908c5de99bfe55efbbd9bdc261f1b32ab0b0fe` and its private recovery bundle is `app/.cxx/android-v6-243.bundle`. No remote branch has been created. The full Release build writes to `app/.cxx/port-full.log`. Check for an active Ninja process before resuming with `D:/Android/Sdk/cmake/3.22.1/bin/ninja.exe -j1 -C app/.cxx/port`. Never run concurrent native builds. Baseline build directory is `app/.cxx/e0/build`. Keep both unstripped libraries for debugging and compare only stripped copies.
