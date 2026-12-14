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

- T1. (done, 1252c19) Add the scene-facing accessor section to `Duel` and migrate
  `ui/duel/normal_duel.gd`.
- T2. (decided) Keep the adapter's `m` semantics for this layer: unifying it changes Joey's
  runtime reads, so it needs a functional task with Joey LAN testing. Recorded, not changed.
- T3. (partially done) Migrated the domain reads in `duel_affect`, `duel_card_stats`,
  `replay_viewer` and `tutorial_lesson` (`zone_index`, `zone_flags`, `lp`, `hand_count`,
  `deck_count`). Remaining reads walk card entries by address (link lists at +0x88, +8+l*2,
  +0x48, the +0x8f bit and the local stat buffer): they need a card-view API of their own.
- T4. Group the top-level folders by role (engine, ui, platform) once T1-T3 are stable.
- T5. Engine layer: only with a concrete functional reason; renames for resemblance alone
  are rejected (they change form, not logic, and carry regression risk).
