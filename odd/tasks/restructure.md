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
- T3. (done) Migrated every scene read with a domain meaning: `duel_affect` no longer does
  address math (its `_zone` duplicate is gone) and uses `zone_index`, `zone_flags`,
  `zone_link_count/target/kind` and `zone_extra`; `duel_card_stats` uses `card_stats`;
  `duel_presentation` uses `lp`, `hand_count`, `zone_index`, `zone_flags`, `card_at`,
  `moving_card_owner` and `moving_card_flags` (only the +0x90 byte remains, its meaning not
  yet established); `replay_viewer` and `tutorial_lesson` use `hand_count`, `lp` and
  `deck_count`.
- T4. (done, f353f9e) `duel/` moved to `engine/` and `scenes/` to `ui/`, with every
  `res://` reference updated and the global class cache regenerated.
- T5. Document the architecture (`docs/ARCHITECTURE.md`) and keep the engine layer for a
  concrete functional reason; renames for resemblance alone are rejected (they change
  form, not logic, and carry regression risk).
