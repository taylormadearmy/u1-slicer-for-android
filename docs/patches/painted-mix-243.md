# Painted mix on Orca 2.4.3

Compared 979316c02c with shipped f3c6081993. Both Benchy tests fail the body check before testing top surfaces. The badge checks only top tools for the mix, so its pass does not establish body alternation.

- With four physical tools and one enabled mix, PrintApply registers channel 5 and its components. The new H2C predicate disables folding for 4/5, as shipped did.
- PrintObjectSlice still disables collapse for every enabled mix. The new matching-parent branch requires collapse. The new parent preservation shortcut runs only without a foreign assignment. A valid channel 5 target distinct from the writer's slot 1 parent sets assigned_extruder before this shortcut.
- ToolOrdering still passes layerCount to resolve_mixed and registers top components separately. MixedFilamentManager::resolve retains the layer cycle. A forced change to collapse or top registration lacks evidence.

The accompanying diagnostic patch applies to the Orca submodule at 979316c02c. Filter Android logs for PaintMix243. For the fully painted fixture expect state5 and target5 before same-layer expansion, nonempty channel 5 with collapse=0, region wall and solid 5, and resolved wall IDs 3 and 4 across layers. Collected IDs are one-based. The G-code plan uses T2 and T3. If both reach that plan, inspect emitted tool commands and role markers against the test parser. The trace samples the first six layers and does not change routing.
