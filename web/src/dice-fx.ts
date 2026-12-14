// Dice roll effect (action 0xe4, `duel/effect/dice.txt`).
//
// DECODED, not approximated: the draw routine 0x43aab0 from the shipped
// Yugi_Pc.exe is replayed in tools/decode/dice_trace.py for all six faces;
// this module replays that trace tick by tick (same pattern as coin-fx.ts).
// What the exe gives: 128 ticks @30 Hz (counter -256 -> 0x300), the sprite
// order from dice.txt, every blit's destination, strip frame and alpha, and
// the face in [this+0x14] (verified: face 6 selects `decide6`).
// The earlier "unwritten stack local at 0x43adbd" was an emulator setup bug:
// the draw is a thiscall with the renderer `R` as its single stack argument,
// and the blit stubs take 6/7 args (three were already on the stack).
// Multiple dice reuse the one-die trace with a horizontal offset (assumption;
// the engine only ever rolls one die).

import { DICE_TRACE, DICE_SPRITES } from './dice-trace-data.js';

export const DICE_TICK_MS = 1000 / 30;
/** -256 + 8*t reaches 0x300 at t = 128: 128 ticks at 30 Hz. */
export const DICE_TICKS = 128;
const FIRST_COUNTER = -0x100;
const COUNTER_STEP = 8;

/** Frame counts from dice.txt, cross-checked against the shipped PNG widths. */
export const DICE_FRAMES = { random: 6, shadow: 6, spin: 16, shadow2: 4, faces: 6 } as const;

const SPRITE_NAMES = ['random', 'shadow', 'shadow2', 'spin2453', 'spin5621',
                      'shadow2b', 'sha', 'decide'] as const;
export type DieSprite = typeof SPRITE_NAMES[number];

export interface DieOp {
  sprite: DieSprite;
  /** Top-left in virtual-frame pixels. */
  x: number;
  y: number;
  w: number;
  h: number;
  /** Strip frame index; for `decide` it is the face 1..6. */
  frame: number;
  alpha: number;
}

/** Counter of a tick, or null once the effect has ended. */
export function diceCounter(tick: number): number | null {
  if (tick < 0 || tick >= DICE_TICKS) return null;
  return FIRST_COUNTER + COUNTER_STEP * tick;
}

/** Sheet, frame index and frame width for a die op (real dice.txt art). */
export function dieSheet(op: DieOp): { asset: string; frame: number; sheetW: number } {
  switch (op.sprite) {
    case 'random': return { asset: 'effect/dice_random.png', frame: op.frame, sheetW: 45 };
    case 'shadow': return { asset: 'effect/dice_shadow.png', frame: op.frame, sheetW: 48 };
    case 'shadow2':
    case 'shadow2b': return { asset: 'effect/dice_shadow2.png', frame: op.frame, sheetW: 38 };
    case 'spin2453': return { asset: 'effect/dice_ani_2453.png', frame: op.frame, sheetW: 32 };
    case 'spin5621': return { asset: 'effect/dice_ani_5621.png', frame: op.frame, sheetW: 32 };
    case 'sha': return { asset: 'effect/dice_dci_sha.png', frame: 0, sheetW: 41 };
    case 'decide': return { asset: `effect/dice_decide${op.frame}.png`, frame: 0, sheetW: 32 };
  }
}

/** Every blit of one tick, replayed from the exe draw trace for `result` (1..6). */
export function diceFrame(tick: number, faces: number[], result: number): DieOp[] {
  if (faces.length === 0 || diceCounter(tick) === null) return [];
  const face = Math.max(1, Math.min(DICE_FRAMES.faces, Math.round(result))) - 1;
  const trace = DICE_TRACE[face]?.[tick] ?? [];
  const ops: DieOp[] = [];
  for (let k = 0; k < faces.length; k++) {
    for (const [code, x, y, frame, alpha] of trace) {
      const sprite = SPRITE_NAMES[Math.min(code, SPRITE_NAMES.length - 1)];
      const [, , w, h] = DICE_SPRITES[code];
      ops.push({
        sprite, x: x + k * 52, y, w, h,
        frame: code >= 7 ? code - 6 : frame,
        alpha: alpha / 256,
      });
    }
  }
  return ops;
}
