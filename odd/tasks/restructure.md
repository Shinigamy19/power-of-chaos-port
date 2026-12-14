# Restructure by layers

Objective: give the port its own architecture, layer by layer, with the suite green at
every step. Branch: master. Delivery: work-unit commits. Test runner: Godot headless
(`--headless --path . --script res://tests/<test>.gd`).

## Specs

- S1. The scene layer describes engine state with domain names (`Duel` accessors); it does
  not read memory addresses (`_duel.m.u16(0xa...)`) or call port-internal routines
  (`_duel.f53eda0()`) for state that has a domain meaning.
- S2. Accessors keep the exact values the scene read before: this layer is a pure
  restructure and does not change behavior.
- S3. The known adapter discrepancy is documented, not silently changed: Joey's
  `JoeyPresentationAdapter` never assigns the native engine memory to `m`, so scene reads
  through `_duel.m` use the adapter's own image for Joey. Unifying it is a separate task.
- S4. Every slice ends with the existing suites green (`launcher_ui_test`,
  `native_font_test`, `lan_duel_test` when resources allow, and a headless duel run).

## Tasks

- T1. Add the scene-facing accessor section to `Duel` (`state_counter`, `result_flags`,
  `turn_player`, `phase`, `outcome`, `session_lost`, `turn_state`, `queue_count`,
  `hand_count`, `deck_count`, `duel_flags`, `pointer_flags`, `card_at`, `pump_network`) and
  migrate `scenes/duel/normal_duel.gd`. (this slice)
- T2. Document and decide the Joey adapter memory discrepancy (S3).
- T3. Migrate the remaining scene peeks (`duel_affect`, `duel_card_stats`, `replay_viewer`,
  `tutorial_lesson`).
- T4. Group the top-level folders by role (engine, ui, platform) once T1-T3 are stable.
- T5. Engine layer: only with a concrete functional reason; renames for resemblance alone
  are rejected (they change form, not logic, and carry regression risk).
