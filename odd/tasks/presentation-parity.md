# Presentation parity backlog

Objective: close the remaining presentation and timing gaps against the original
executables, one verified item at a time. Branch: master. Delivery: work-unit commits.
Test runner: Godot headless (`--headless --path .`), plus play testing for visuals the
trace oracle cannot see.

## Specs

- S1. Every item matches the original executable's observed tick counts and input rules,
  supported by address-level evidence in the code comments and confirmed by play testing
  when it is visual.
- S2. No original game data is added: only port code changes.
- S3. Engine memory is read through `Duel` accessors (see `restructure.md`), never raw
  addresses from scenes.
- S4. The trace oracle (`tests/duel_trace.gd`) must stay identical after engine-side
  changes; presentation-only changes are validated by running a duel and by play testing.

## Tasks

### Done

- [x] Field spell change strobe and spurious center flash: Kaiba's wipe material stays
  applied, the wipe shaders sample once, counters get the original offsets (+8 Yugi, +16
  Kaiba), terrain 0 lasts 48 frames outside Joey, and the center flash is Yugi-only.
- [x] Joey's OK window answers 1 (`43f120`/`43f630`/`43e280`): effects such as the Flute of
  Summoning Dragon (`587f90`) keep offering cards while `a558b4` is non-zero.
- [x] List detail panel waits four still pointer queries (`Y42d8f0` signals only,
  `Y4378a0` opens): Yugi, `loc == -1`, `mode == 1`. Quick candidate changes do not repaint.
- [x] Destiny board lasts 177 ticks in Kaiba (`Ka43e760` starts at -4, `Ka43c000` adds 4
  before the first draw, `Ka439770` is still busy at 704; 177 reaches 708 and frees it).
- [x] Dialog details: position preview also for Joey, the discard selector accepts the press
  on the last opening tick (Yugi), Kaiba's six-tick glide gate skips OK and Yes/No windows,
  and one pixel of real motion interrupts the cursor glide.
- [x] Kaiba `reaction09`: `401e40` checks the type after choosing a voice; only traps get a
  portrait and own-voice cards play clips.

### Pending presentation timing (`ui/duel/duel_presentation.gd`)

- [ ] With a group 2 portrait active only group 2 advances; group 1 tribute marks pause
  until the table returns (`Y437...`/`Ka437f80`/`Jo448a50`).
- [ ] LP popup advances on its creation tick, so the LP reaction starts exactly at +32
  (`Y404270`/`Ka4045a0` step 1; `Ka405c10` step 3).
- [ ] Every tick sounds even when several advance in one step without redrawing.
- [ ] Yugi: music returns 32 ticks after the last voice; the mask stays until `404070`
  releases the order.
- [ ] Kaiba: the summon portrait returns to the music track by LP without waiting for
  another damage event (`5116` -> `5149`).
- [ ] Joey: mailbox command timings (`70`, `71`, `a5`): 8 ticks, only the last step waits.
- [ ] Joey: the `-1` notice from `4811f0` is created one tick before `03`; 66 ticks from
  `03` to the draw.
- [ ] Start banner: table darkens at +101, first piece sounds at +109 (Joey emits at +100).
- [ ] Exodia hand: case 2 lasts 80 ticks, piece 4 starts at +66 (`Y406a30`/`Ka406cf0`);
  `406a30` creates `401bc0` without restarting the voice.
- [ ] Exodia keeps the table at 50% until victory; in Joey the curtain event arrives one
  tick before the first increment.
- [ ] Kaiba board letters: smoke/letter origin (`smoke_top`), skeleton alpha, and the ink
  mask shader with Kaiba's own 32 px origin (`Ka43c000`, `Ka43c1c5`, `Ka43c526`).

### Blocked

- [ ] Exodia opening: skip the black curtain when the event carries `opening_ticks`.
  Blocked: this engine does not emit that field yet; it needs an engine-side change first.

### Portraits and reactions

- [ ] Joey: 32 ticks for type 21 monsters (`416bc0` draws 8..256; Waboku seed 7 shows the
  portrait in [568,600)). `portrait_ticks` is not implemented.
- [ ] Kaiba `reaction09`: `401e40` checks the type after choosing a voice; only traps create
  `40f3e0`. Own-voice cards use clips without a portrait.

### Dialogs (`ui/duel/duel_dialog_window.gd`)

- [ ] Ritual window rises half its height so it does not cover your monster row
  (`Y4326a0`/`Ka432be0`/`Jo441780`).
- [ ] Coin window: 16 blink ticks before closing (`Y430b30`/`Ka4310f0`/`Jo440f70`).
- [ ] Keyboard confirm: the 16 ticks of `410030` count after the press tick.
- [ ] OK and Yes/No accepted once the opening completes even while the cursor moves
  (`Ka430370`; Waboku `258`, kaiba_flip `39`).
- [ ] Polymerization notice click ownership (yugi-showcase2: 5622 belongs to the opening,
  5634 confirms).
- [ ] Joey: the opening click is ignored (Gravity Bind, presses +6/+18); a click on your own
  row under the dialog border is accepted (ritual, 369,352 at tick 1623).
- [ ] One pixel of real movement interrupts the cursor glide (`45ff70` compares both
  integer coordinates).
- [ ] Level stars aligned to the inner left border; the last ones read `0xa15fe1` with
  level 2.
- [ ] Question text centered between the frame borders; Kaiba keeps the blank context
  space.

### Result and flow

- [ ] `_commit_result` in `normal_duel`; do not advance to the Side Deck or grant rewards
  while the previous duel is still active.
- [ ] Save retry dialog (`save_retry_dialog.gd`) and `_save_progress(accepting_reward)`.

### Launcher

- [ ] `cloud_dialog`, `continue_duel` and `resource_import_dialog` adjustments.
- [ ] `duel_start_shade.gdshader` tweak.

## Log

- L1. User request: compare the latest upstream release and port what is missing.
- L2. First slice: list preview debounce and destiny board timing ported; the Exodia
  opening item blocked on an engine field; the rest listed above for later sessions.

## Mapped from the latest reference pass (duel_presentation)

Each mapped hunk was verified against our file. Status: A = absent, P = partial.

1. Chain-busy query wiring (`chain_objects_busy_query` in `reset()`) - A.
2. Joey: op 0x79 explosion does not block the overlay loop - A.
3. `_joey_counted` modes (`summon`, `special`, `chain_disable`) and Joey `next_turn`
   busy release when the command is 3 - P.
4. Joey busy: special op 0xa5 joins 0x70/0x71 - P.
5. Early release in `busy()` for `lp_hold` (ops 0x42/0x43, step 1), Kaiba
   `reaction_flip` voice, `destiny_board`, Exodia tail (2 ticks in Joey, 1 otherwise)
   and Joey `portrait_native` at frame 32 - A.
6. 0xe9 fusion reaction: Joey waits one tick and silent voices have zero duration - P.
7. Reaction portrait enqueue rules (voice duration when muted, Yugi 0xe6 shortcut,
   `native_lifetime` 32/33, `cmd_c5` immediate draw) - P.
8. Joey fusion rival voice is `joey_13`, not `joey_12` - A.
9. `opening_ticks` machinery (destiny board 8, cmd 0x05 8/9, `_begin` frame offset, shade
   draw) - A. Needs the engine field first (see Blocked).
10. cmd 0x08: Joey grave blink and `card_blink` exclusions - P.
11. cmd 0x1f `hand_reveal` and its render branch - A.
12. `destroy_effect` 0x79 as an overlay with its sound - A.
13. `_exodia_hand`: ghost start +2 and `wait_voice` - P.
14. Battle counter clamp (0x80) and state-4 ticking to 0x1ff - P.
15. Pause sacrifice marks while a group-2 portrait is active - A.
16. Portrait overlay outlives `native_lifetime` while the voice plays - A.
17. `skip_creation_draw` erase, timed sounds for shuffle/coin/dice/exodia/destiny board
    and `_effect_frame()` (Joey coin/dice and Kaiba coin draw one tick ahead) - P.
18. `_restore_yugi_duel_music`, `music_restored` flag for fusion/portrait, summon portrait
    +32 - A.
19. Kaiba `m_summon` music resume after the portrait - A.
20. `_active_finished`: `exodia_hand` full frames and `portrait_ticks` - P.
21. Joey 0x8e grave move: extra 31-tick wait - A.
22. `_begin` demo-shade conditions widened (Yugi summon/gofu/fusion, Joey fusion) - P.
23. `_begin` banner shade for op 0x04 in every game - P.
24. `_summon_exit_material` snapshot for the summon-portrait exit - A.
25. `_render` margin alpha: Exodia no longer brightens (fusion only) - P.
26. `_draw_card_blink` grave-pile branch - A.
27. `_draw_hand_card_blink(p, i, revealed)` - P.

Items 18 and 24 depend on the music helper; 9 depends on the engine `opening_ticks`
field. The rest are self-contained but visual: apply one at a time and play test.

