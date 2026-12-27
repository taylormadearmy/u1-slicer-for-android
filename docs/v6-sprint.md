# v6 development checkpoint

Integration branch `sprint/v6-integration` starts at `95ed8c0e`. The original checkout contains unrelated in-progress Bambu TLS work, README edits and a preset validation note. Keep these out of sprint commits. Builds here include those local changes.

## Scope

- [UX milestones](plans/android-ux-roadmap.md) with [workspace](ux-workspace-review.md) and [journey](ux-journey-review.md) reviews.
- [Engine milestones](plans/orca-engine-upgrade.md) and [fork inventory](orca-migration-inventory.md).
- Parallel worktrees for engine provenance and migration, recovery and backup, and Prepare. Integrate reviewed commits individually. Keep the existing binary until engine parity is established.
- No release, remote push or physical print. Device runs use the approved Pixel 9a only.

## Baseline

Gradle reused cached JVM results. On the Pixel 9a running Android 17, NativeLibrarySymbolTest and NativeLibraryCorrectnessTest ran successfully (26 tests). A discovery timeout on the unrelated x86 emulator did not prevent the targeted run.
