// Coin toss effect (effect actions 0xe0 / 0xe1, `duel/effect/coin.txt`).
//
// DECODED from the shipped Yugi_Pc.exe, not from footage: the draw routine at 0x43afb0 was run in a
// small x86 emulator (tools/decode/emu.py) with a recording renderer, and this model reproduces its
// blit list tick by tick (tests/coin-fx.test.ts replays tests/fixtures/coin-trace.json).
//
// One tick is 1/30 s and advances the exe's counter by 8, from -128 up to (n + 4) * 128 (96 ticks, 3.2 s, for one coin):
//   counter < 0      the coin rests on the card that tossed it, fading in over 8 ticks
//   0 .. 255         it flies to the centre of the field, spinning (14-frame strip) and growing 1x -> 2x -> 1x
//   256 ..           it lies at the centre; a ripple (256..319), then, when the call was right, a glint sweeps
//                    the coin (320..447) and five sparkles play (384..), and the coin fades out (576..632)
// `heads` is the face the coin lands on (the exe's bit: set = frame 6, the rings; clear = frame 13, the
// Millennium Puzzle); `matched` (the exe compares the landed face with the call) switches the glint and
// sparkles on. Which face is Heads is an ASSUMPTION: bit = (result 0 == Heads).

export const COIN_TICK_MS = 1000 / 30;
/** The effect lasts until the counter reaches (n + 4) * 128: 96 ticks for one coin, 128 for Barrel Dragon's three. */
export const coinTicks = (n: number): number => 16 * (n + 5);
const FIRST_COUNTER = -128;
const COUNTER_STEP = 8;

export const COIN_FRAME_W = 40; // coin_rotate.bmp: 14 frames of 40x40
export const COIN_SHADOW = 42; // coin_sha: 4 frames of 42x42
export const COIN_SPARK = 14; // coin_kirari: 4 frames of 14x14
export const COIN_RIPPLE = 64; // coin_ripple: one 64x64 image
export const COIN_REF_W = 69; // coin_ref.bmp: 69x40 diagonal band, swept across the coin through coin_mask

export type CoinSprite = 'rot' | 'sha' | 'rip' | 'kir' | 'glint';

export interface CoinOp {
  sprite: CoinSprite;
  /** Top-left and size of the destination, in the effect's coordinate space. */
  x: number;
  y: number;
  w: number;
  h: number;
  /** Source frame index inside the strip (0 for single images); for `glint` the sweep offset instead. */
  frame: number;
  /** 0..1. */
  alpha: number;
}

export interface CoinPoint {
  x: number;
  y: number;
}

/** round(cos(i * 2pi / 512) * 65536), the table at 0xa0f2c0 shared by every duel effect. */
const COS = Array.from({ length: 512 }, (_, i) => Math.round(Math.cos((i * 2 * Math.PI) / 512) * 65536));

/** The exe divides with truncation toward zero after adding `(sign & 0xff)`; this is `(v + bias) >> 8`. */
const sar8 = (v: number): number => (v + (v < 0 ? 0xff : 0)) >> 8;

const SPARK_FRAMES = [3, 2, 1, 0, 0, 1, 2, 3];

/** Counter value of a tick. */
export const coinCounter = (tick: number): number => FIRST_COUNTER + COUNTER_STEP * tick;

/**
 * The blits of one tick, in draw order, for a toss of `faces.length` coins (1 for the coin cards, 3 for
 * Barrel Dragon). `from` is where the coins sit (the tossing card's centre) and `to` the centre of the
 * field (the exe's (525, 300)); coin k launches 128 counter units after coin k - 1 and lands 100 px to
 * its right. `faces[k]` is the face coin k lands on (true = Heads) and `calledHeads` the call: the coins
 * that land on the called face get the glint and the sparkles.
 */
export function coinFrame(tick: number, from: CoinPoint, to: CoinPoint, faces: boolean[], calledHeads: boolean): CoinOp[] {
  const n = faces.length;
  if (tick < 0 || tick >= coinTicks(n)) return [];
  const ops: CoinOp[] = [];
  for (let k = 0; k < n; k++) {
    const land = { x: to.x + Math.trunc((100 - 100 * n) / 2) + 100 * k, y: to.y };
    const counter = coinCounter(tick);
    // The glint, the sparkles and the fade-out run on the time left to the end of the whole effect.
    ops.push(...coinOps(counter - 128 * k, counter - (n + 4) * 128, k, from, land, faces[k], faces[k] === calledHeads));
  }
  return ops;
}

/** One coin at its own counter `d`; `e` is the counter minus the end of the effect (always negative). */
function coinOps(d: number, e: number, k: number, from: CoinPoint, to: CoinPoint, heads: boolean, matched: boolean): CoinOp[] {
  const ops: CoinOp[] = [];
  if (d <= -128) return ops; // the routine skips the very first counter value
  const face = heads ? 6 : 13;
  const half = COIN_FRAME_W / 2;
  if (d < 256) {
    if (d <= 0) {
      // resting on the card
      const x = from.x - half;
      const y = from.y - half;
      const fadeIn = Math.min(256, (d + 128) * 4) / 256; // fades in over the first 8 ticks
      ops.push({ sprite: 'sha', x, y, w: COIN_SHADOW, h: COIN_SHADOW, frame: 0, alpha: fadeIn });
      ops.push({ sprite: 'rot', x, y, w: COIN_FRAME_W, h: COIN_FRAME_W, frame: 6, alpha: fadeIn });
      return ops;
    }
    const cx = sar8(from.x * (256 - d) + to.x * d);
    const cy = sar8(from.y * (256 - d) + to.y * d);
    const h = COS[((d & 0xff) - 0x80) & 0x1ff] >> 7;
    const scale = (h >> 1) + 0x100;
    const size = sar8(COIN_FRAME_W * scale);
    const turns = heads ? 5 * 14 : 4 * 14 + 7;
    const f = (sar8(turns * d) + 6) % 14;
    const lift = (h * 25) >> 7;
    const off = (h * 25) >> 8;
    ops.push({
      sprite: 'sha',
      x: cx - COIN_SHADOW / 2 + off,
      y: cy - COIN_SHADOW / 2 + off,
      w: COIN_SHADOW,
      h: COIN_SHADOW,
      frame: [1, 2, 3, 3, 2, 1, 0][f % 7],
      alpha: 1,
    });
    ops.push({ sprite: 'rot', x: cx - (size >> 1), y: cy - lift - (size >> 1), w: size, h: size, frame: f, alpha: 1 });
    return ops;
  }

  // landed
  const x = to.x - half;
  const y = to.y - half;
  const fade = e > -64 ? Math.min(256, -e * 4) / 256 : 1;
  ops.push({ sprite: 'sha', x, y, w: COIN_SHADOW, h: COIN_SHADOW, frame: 0, alpha: fade });
  ops.push({ sprite: 'rot', x, y, w: COIN_FRAME_W, h: COIN_FRAME_W, frame: face, alpha: fade });
  if (d < 320) {
    const w = COIN_RIPPLE + ((d - 256) >> 1);
    ops.push({ sprite: 'rip', x: to.x - (w >> 1), y: to.y - (w >> 1), w, h: w, frame: 0, alpha: ((320 - d) * 4) / 256 });
  }
  if (matched) {
    if (e >= -320 && e < -192) {
      const ofs = (((COIN_REF_W + COIN_FRAME_W) * (e + 320) * 2) >> 8) - COIN_REF_W;
      ops.push({ sprite: 'glint', x, y, w: COIN_FRAME_W, h: COIN_FRAME_W, frame: ofs, alpha: 1 });
    }
    for (let j = 0; j < 5; j++) {
      const t = e + 256 - 16 * j;
      if (t < 0 || t >= 64) continue;
      ops.push({
        sprite: 'kir',
        x: to.x - 27 + 10 * j,
        y: to.y - 27 + 5 * ((3 * j + 2 * k) & 7),
        w: COIN_SPARK,
        h: COIN_SPARK,
        frame: SPARK_FRAMES[t >> 3],
        alpha: 1,
      });
    }
  }
  return ops;
}

/** The exe plays the toss sound once, when the coin leaves the card (counter == 0). */
export const COIN_SOUND_TICK = 16;
