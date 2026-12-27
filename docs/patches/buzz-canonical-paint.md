# Buzz plate 8 on Snapmaker 2.4.3

Apply from the Android repository root with the candidate Orca checkout at
`app/src/main/cpp/orcaslicer`. Use the private candidate branch. The shipped
gitlink points at a different revision.

```powershell
$orca = 'app/src/main/cpp/orcaslicer'
$patch = (Resolve-Path 'docs/patches/buzz-canonical-paint.patch').Path
if ((git -C $orca rev-parse HEAD) -ne '9a908c5de99bfe55efbbd9bdc261f1b32ab0b0fe') { throw 'Expected the 2.4.3 candidate' }
git -C $orca apply --check $patch
if ($LASTEXITCODE -ne 0) { throw 'Patch check failed' }
git -C $orca apply $patch
```

The Pixel trace reports three standalone T9 commands. Both versions of
GCodeWriter emit numeric tools with an optional comment. The trace contains
neither raw G-code nor filament usage, so it cannot establish why T5 vanished.

Plate 8 objects 5 and 22 each have 10,260 triangles, 6,674 painted with
`3C` (state 6, red). The default is filament 10 (white). B48 expands
filament_diameter to the 11-entry palette before Print::apply. PrintApply
registers state 6 directly, but the unpatched selector also returns those
triangles for state 2. That channel has no corresponding painted region.
Both shipped and candidate selectors have this ambiguity. The patch removes
the duplicate projection for wide palettes in both wall and strict surface
queries. It preserves the existing small-palette H2C fallback and ColorMix
exclusion. The switch remains process-wide as in the candidate.

Run the fork's Catch2 test tagged `[MMUPaint]` and rebuild the candidate
before rerunning `PreparePreviewViewModelTest#buzzLightyear_plate8_prepareAndPreviewColoursAgreeByRegionSize`
and `#buzzPlate8_parsedGcodeAndPalette_renderCanonicalRedAndWhite`.
Verify T5 and T9 and the existing red and blue consumption checks. If T5 is
still absent, capture all raw tool lines including comments and the filament
usage footer to distinguish export formatting from lost geometry.
