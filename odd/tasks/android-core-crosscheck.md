# Android core cross-check

Question: does what the Android port's C++ core decodes have real use in the Godot port,
or does it cover gaps we still have?

Method: collect the original executable addresses cited by `android/core` (comments,
headers, tests) and check each one against the Godot engine: a `_unported(...)` stub in
`engine/core/duel_decl.gd` / `engine/joey/joey_decl.gd` is not proof of a gap, because the
`duel_port_*.gd` / `joey_port_*.gd` files override them. Every cited address was checked
for an override.

## Result

- 99 distinct addresses checked; all 99 already have a Godot port implementation
  (examples: `0x5770d0` standby in `duel_port_m.gd:213`; `0x559cf0` Fissure in
  `duel_port_i.gd:882`; `0x54f4c0` mill in `duel_port_g.gd:866`).
- 0 remaining address-level gaps. The Android core is mostly parallel work.
- 17 cited addresses are interiors or case labels of routines whose entry point is
  ported (e.g. `0x577236` beside the ported `0x5770d0` walk): not gaps, but unverified.

## Where the Android core is still useful

- Auditing partial ports: `_unported(...)` survives inside port files, e.g.
  `engine/core/duel_port_j.gd:440` (`0x55d3e0`) and `engine/joey/joey_port_f.gd:253+`.
  Note: `0x55d3e0` is the handler of Giant Germ (`0x45a`) and Nimble Momonga (`0x45b`),
  which our branch already covers with their dialogs; the stub only catches unknown ids.
- Card semantics with no name match in `engine/`: Ground Collapse (`1320`), DNA Surgery
  (`1145`), The Regulation of Tribe (`1146`) and Waboku - they may be covered inside
  ported handlers, so the Android tests are a way to confirm each rule.
- Its `effects_test.cpp` cases are reusable expected behavior for our own tests.

## Limits

Address literals in Android comments are decoder notes, not proof of complete
implementations; an entry point being ported does not prove every branch is; and the
Joey/Yugi executables are assumed to share address meanings.
