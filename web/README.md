# Power of Chaos — web port

TypeScript browser port of the Power of Chaos card game: the duel engine, the
UI and the asset/content pipeline, all in plain TypeScript with no runtime
dependencies. Vitest covers the logic; a small Node server serves the built app.

## Requirements

- Node.js 22.6 or newer (24 recommended). The extractor runs `.ts` files
  directly through Node's type stripping (`--experimental-strip-types`; enabled
  by default from 22.18).
- The original game installed locally only if you want to regenerate assets or
  the card catalog (see [Content pipeline](#content-pipeline)).
- `npm install` (or `npm ci` for the locked versions) once to get the dev
  dependencies (TypeScript, Vitest).

## Scripts

| Script | What it does |
|---|---|
| `npm test` | Runs the Vitest suite (`vitest run`). Works on a clean checkout: when `src/generated/content.ts` is missing, the suite uses the synthetic fixture in `tests/fixtures/content.ts` (see [Content pipeline](#content-pipeline)). |
| `npm run build` | Type-checks the project (`tsc --noEmit`). Needs `src/generated/content.ts`, so run `npm run extract` first on a clean checkout. |
| `npm run serve` | Serves the project root on <http://localhost:8093/> (any port can be passed: `npm run serve -- 9000`) with `no-store`, so a rebuilt bundle is never cached. |
| `npm run extract` | Reads the installed `Data.dat` archives and writes the game assets plus the generated card catalog (see [Content pipeline](#content-pipeline)). |
| `npm run observe:frames` | Pulls comparison frames from the original game videos with ffmpeg into `tools/observe/originals/` (gitignored, ~7 MB). Needs ffmpeg and the source videos. |
| `npm run observe:build` | Compiles the observation harness (`tsc -p tsconfig.harness.json`) into `dist-harness/`. |

## Content pipeline

The card catalog and artwork are extracted from the installed game data, not
committed:

1. Set `POC_INSTALL_DIR` if the game is not in its default location.
2. Run `npm run extract` (optionally `npm run extract -- --game yugi` or
   `--chrome-only`).

The extractor writes:

- `assets/<game>/...` — decoded PNG art, chrome, audio and tutorial files.
- `src/generated/content.ts` — cards, per-game pools, art ids, player/CPU decks.

Both outputs are **gitignored** because they are regenerable and contain the
original game's content. Never commit them.

Because `src/generated/content.ts` is absent on a clean checkout, tests resolve
that one import to `tests/fixtures/content.ts` (wired in `vitest.config.ts`): a
small synthetic catalog with fake cards and an empty asset map, so the suite can
run without the game. When the real catalog exists, the tests use it unchanged.
A handful of tests that assert the real card data or the extracted asset
bundles are skipped in that case, with `[needs extracted assets]` in their name
(see `tests/fixtures/real-content.ts`). The fixture is test scaffolding only;
`npm run build` still needs the real generated file.

## Layout

- `src/` — duel engine, effects, UI and content accessors.
- `tests/` — Vitest suites and fixtures.
- `tools/` — extractor (`tools/extract/`), dev server and observation harness.
- `index.html` — entry page for the served app.

## Online rooms

`src/room-relay.ts` is the browser client for the room relay in `server/`: it
builds the relay URLs, lists waiting rooms and speaks the `room`/`peer`/`bye`
control protocol over a WebSocket, forwarding every other frame verbatim to the
peer.

`src/online-session.ts` is the duel session that plays over it:

- **Handshake**: the host shares the duel seed, its duelist and its deck in a
  `hello`; the guest answers with its own duelist and deck. Both peers then
  build the same seeded duel from both explicit decks (`newDuelFromDecks`).
- **Action relay**: only inputs travel. One action is sent per input window,
  owned by the turn player, or by the window owner while a response window is
  open; the peer applies exactly the same engine call.
- **Desync guard**: after every action each peer sends a digest of the duel
  state (players, board, windows, pending choices and the RNG position). The
  first mismatch stops the session.

`src/lobby.ts` is the lobby in front of it and the `LAN` entry of the Joey duel
menu opens it: name and duelist (its saved deck is what the handshake sends),
relay address, room list and join, host/join, janken for the opening player,
then the session starts and hands the board to the duel screen. The lobby also
carries the relay events: waiting for a rival, the rival's name, and the
desync/error messages. Room frames and session frames share the room: lobby
frames are `{"t":"lobby",...}`, everything else belongs to the session and is
buffered until it exists.

Online duels relay every action the duel UI can produce: card popup actions,
response windows and their zone/target pickers (boost, two-pronged, self-target,
flip target, hand target), tribute summons, ritual tributes, Monster Reborn and
the Spear Cretin chooser, the 1448/962 option pick, offered monsters, continuous
trap activation and fusion material selection with its confirm. The session also
carries the engine calls the UI never makes: `response` (activateResponse) and
`resumeActivation` (resumePendingActivation). The response window itself is
still dormant in the engine (no effect carries the ResponseWindow timing), so
`response` only maps the engine's answer for now, and `resumeActivation` resumes
a pending activation once its prompt is closed; the `forceCoinResults` test
hook stays out of the session.

The lobby keeps the player name and relay address in localStorage, offers a
rematch after a finished duel (both peers must agree and then run a new janken
with a new seed), and returns to the connect step after a room drops: the relay
deletes a room, so a connection cannot be resumed, only made again. The layout
of the lobby screen lives in `lan-layout.ts`, so its geometry is checked by
tests; colors, fonts and contrast still need a browser.

The engine keys players by `Game`, so both duelists must pick different
characters.



