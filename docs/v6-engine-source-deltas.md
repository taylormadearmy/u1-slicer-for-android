# Engine parity investigation

Keep 2.2.4 as default pending controlled slices. Both leading explanations originate in Snapmaker commit `b070bcfaff`, present in upstream 2.4.3 (`4e2cec3ab8`) before the Android patches. That establishes provenance, not print quality or causation. Compared the shipped gitlink `f3c6081993` with `9a908c5de9` under `src/libslic3r`. The [candidate](v6-engine-candidate.json) reports a dirty build, so the source comparison cannot certify the exact binary.

[Baseline](v6-engine-baseline.json) and candidate use `SlicingIntegrationTest.DEFAULT_CONFIG` (two walls, 15% gyroid, 0.2 mm layers). `EngineComparisonTest` counts every G0–G3 under the last feature comment, including travel and retraction. Counts alone establish neither deposited length nor polygon area.

## Benchy — test overhang slowdown first

Inner and outer walls account for 18,622 of 19,671 additional moves across 240 layers. Total filament falls 0.41% while estimated time rises 242 s. Arachne sources are unchanged. In candidate `GCode.cpp:9037–9089`, the overlap breakpoints change from 90/75/50/25/13/0% to 100/90/75/50/25/0%. Slowdown can now start on nearly supported walls. The estimator is limited to perimeters after layer one, so ordinary inner and outer wall labels can carry the change.

`GCode/ExtrusionProcessor.cpp:17–60` accepts speeds **equal to** the original speed when selecting a split threshold. At reference speed the first qualifying distance can shift from 0.1 wall widths to zero. The estimator samples at most 2 mm apart when enabled. A speed difference above 1 mm/s selects the processed point path (`GCode.cpp:9280,9467`). More paths can therefore emit extra points and slower feeds without adding walls.

* Verify resolved process values against Android `sapil_print.cpp:964–968` (enabled, 55/30/10/10 mm/s). The new 0% overlap key `overhang_totally_speed` defaults to 10 mm/s and is independent of an imported fourth speed. Test custom values and percent units before adding explicit profile mapping.
* Compare both engines with slowdown on/off, then change only the candidate overlap table back for diagnosis. Record pre-estimator vertices, variable-speed paths, positive-E XY length, E and feed by layer/role, separating wipes and travel. If the delta follows the table with stable deposition, retain upstream behavior. Fix Android vector selection if effective values differ.

## Tetrahedron — test when small regions become solid

Both runs have 48 layer markers and identical wall counts. Sparse moves rise 16 → 86, internal solid falls 644 → 566 and Internal Bridge falls 27 → 0. Filament falls 67.176 → 62.047 mm (7.63%). This warrants checking internal support.

Shipped `LayerRegion.cpp:248,590–686` enables wave expansion and promotes remaining sparse polygons ≤15 mm² (default) **after** expansion. Candidate line 241 switches that implementation off. The active offset-and-clip branch (710–1037) prioritizes solid surfaces. The threshold now runs in `prepare_fill_surfaces` (1073–1080), **before** shell discovery and external expansion (`PrintObject.cpp:521–572`). A larger region reduced to a small core can stay sparse. Losing a solid patch can also remove a later `bridge_over_infill` candidate (607). The new bridge clipping guard at 3069 requires multiple regions.

* Trace connected polygon areas by type and Z after preparation, shell discovery, external expansion and bridging. Test a taper crossing 15 mm², plus thresholds 0 and 15 and a 100% density control. Compare with unpatched 2.4.3 using identical effective settings.
* Isolate timing by moving promotion back after clipping in a diagnostic variant. Check for unsupported solid spans, gaps and overlapping fill. If late promotion restores necessary support, propose that targeted upstream fix with a taper regression test. If only Android diverges, compare resolved density, widths and threshold before changing geometry. Avoid compensating with a global density increase.
