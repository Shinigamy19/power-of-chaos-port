# Observation harness

Deterministic comparison harness: original PC captures vs the web port, with a
runtime state snapshot. It exists because the browser tab used to be in the
background, so `requestAnimationFrame` was paused and live screenshots/reflexes
were impossible. The harness never relies on rAF — every render is explicit.

## Layout

- `extract-original.mjs` — pulls frames from the original MKVs with ffmpeg.
  Writes `originals/*.png` (1280x720, nearest-neighbour upscale from 800x600)
  and `originals/manifest.json`. Regenerable, no new npm deps.
- `harness-entry.ts` — compiled by `tsconfig.harness.json` into
  `dist-harness/tools/observe/harness-entry.js`. Imports the real `src/` modules
  (no copies), drives duel state on demand and exposes `window.__H`.
- `harness.html` — viewer served at `http://localhost:8093/tools/observe/harness.html`.
- `originals/` — generated frames (gitignored; ~7 MB, regenerate with `observe:frames`).

## Build / regenerate

```bash
npm run observe:frames    # ffmpeg -> originals/
npm run observe:build     # tsc -p tsconfig.harness.json -> dist-harness/
```

Then open `http://localhost:8093/tools/observe/harness.html`.

## `window.__H` API

| Method | Purpose |
|---|---|
| `boot(game=0)` | Fresh duel via the real `startDuel`; returns a state snapshot. |
| `step(cmd, args)` | Drive one action, render synchronously, return snapshot. |
| `snapshot()` | Current phase/turn/LP/field/hand/ST/grave/window/fx/log as JSON. |
| `originals()` | Load and return the frame manifest. |
| `original(id)` | Draw an original frame into the original canvas. |
| `compare('side' \| 'blend')` | Draw port + original into one canvas; return a data URL. |
| `captureChunks('port' \| 'comparison', size)` | Base64 in chunks (avoids tool payload limits). |

### `step` commands

`render`, `phase`, `endTurn`, `battle`, `main2`, `summon <cardId> [attack|defense]`,
`set <cardId>`, `setST <cardId>`, `attack <attackerId> [targetId]`,
`ai`, `aiN <count>`, `dicefx <tick>` (approximate die, face 4), `vijafx <tick>` (approximate Destiny Board overlay), `click <x> <y>`, `hover <x> <y>`, `key <key>`,
`rpsview <choose|pickHold|reveal|turn>`, `rpsTick [dt]`.

Note: `attack` takes a **card id**, not a field index — passing an index is
rejected by the engine (`res:false`).

## What it proves / does not prove

- Proves: the port renders deterministically without rAF; original frames are
  directly comparable side by side; duel state is inspectable at any step.
- Does not prove: audio (no device output), and the Android-side runtime diff
  (the Android engine has no JSON dumper — a `state dump` command would have to
  be added to its test binary first). This harness deliberately does not touch
  Android code (a concurrent PR is open there).
