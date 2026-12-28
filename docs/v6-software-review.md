# v6 software review, 28 December 2026

The review covered the Android app, native bridge and mainline patches, profile catalogue, test workflows and build integration. Neon reviewed imports and persistence. Astra reviewed lifecycle and rendering, native toolpaths, transport and validation. This was a risk-based review of project code. It does not certify every line of upstream Orca or bundled third-party dependencies.

## Findings and fixes

* Model imports now serialize workspace writes, close input streams around the copy and cancel obsolete work. Preview and paint work cannot publish stale results after replacement. Session recovery preserves edited objects, colour mappings, blends and adaptive layers.
* 3MF writing uses locale-independent decimal notation. Plate filtering works when metadata comes first, and duplicate model settings are avoided. Remapping handles reversed XML attributes and the default tool. Empty STL input is rejected.
* Recovery handles explicit JSON nulls, validates slicing overrides and removes URL credentials without rewriting path characters. Profile loading supports legacy single-head snapshots and inherited values.
* Moonraker preserves literal filenames, rejects empty uploads and refuses redirects for uploads and commands. Status queries remain separate.
* Native validation rejects invalid support assignments and missing virtual slots. The initial check also rejected compact imports. The first Pixel run exposed 11 failures. A later H2D export exposed a desktop blend library with no active virtual tools. The final check preserves Orca source-colour projection for compact embedded targets, generic single-head projects and painted H2D imports. Active mix slots still undergo validation. Compact projection can merge source colours.
* The regression driver can enforce strict bridge parity, repeat selected cases before the full run and verify the restore stream before resetting disposable data. Temporary device archives are cleaned up on failure.

## Final evidence

The v6 candidate used mainline 2.5.4, NDK 26 Release, 65 JNI exports and static libc++. The APK passed 16 KB alignment and extraction checks. It included existing local Bambu work that remains outside the review commits.

| Check | Result |
| --- | --- |
| JVM | 2,508 passed, zero skipped |
| Android lint | Zero errors, 20 warnings |
| Python and PowerShell | 25 Python tests and five PowerShell checks passed |
| Profile validation | Four snapshots, zero warnings or errors |
| Pixel 9a, Android 17 | 619 independent tests passed with strict bridge parity, zero skips. The 46 focused reruns overlap this count |
| Mock hosts | Three passed |
| Upgrade and reinstall | 4.0.4 and 4.0.5 passed |
| End to end | 37 passed including offline H2D, Smart Paint and upload-only wizard |
| Restore | 171 original files matched byte for byte |

APK SHA-256 `743686e80dac5bcaf82d052e67708f5b5d898c3c68944a9e7cce314d302c1f8c`.
JNI SHA-256 `a146e37b49084bee79b6b8c04482209346eb2afbc6b7223583fa21cd6537e759`.

Local evidence lives under `app/build/test-progress/review-v6/verified`. Keep device backups and raw diagnostics private. The Compose runtime lint registry was incompatible with the installed lint API, so its checks were skipped. Other warnings include Compose modifier conventions, deprecated SDK guards and icon resources. Physical print quality and production packaging remain unverified. No physical print or publication took place.
