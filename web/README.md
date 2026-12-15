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
peer. The duel session that would play over it (and the LAN menu entry) is not
wired yet.

