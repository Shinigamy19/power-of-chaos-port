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
