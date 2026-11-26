// Dice roll effect (effect action 0xe4, `duel/effect/dice.txt`).
//
// APPROXIMATION — NOT A DECODE OF THE ORIGINAL DRAW ROUTINE.
// Decoded from the shipped Yugi_Pc.exe (odd/analysis/animations.md:362-370):
//   - dice object: ctor 0x43dcf0, step 0x438fb0, draw 0x43aab0, result in DAT_00a14f22;
//   - timing: counter starts at -256 (0xffffff00), +8 per 30 Hz tick while < 0x300,
//     i.e. 128 ticks = 4.27 s;
//   - art in dice.txt and its real PNG dimensions in assets/<game>/fx/effect:
//     dice_random (6 frames, 270x46 => 45 px), dice_shadow (6, 288x48 => 48 px),
//     dice_ani_2453 / dice_ani_5621 (16 each, 512x39 => 32 px), dice_shadow2
//     (4, 152x43 => 38 px), dice_decide1..6 (32x35), dice_dci_sha (41x44).
// INFERRED (documented so it is never mistaken for exe evidence):
//   - the on-screen positions and the exact split of the strips over 128 ticks.
// The draw routine was replayed in tools/decode/emu.py but jumps to data at
// 0x43adbd (`call [eax+0x4c]`, unwritten stack local), so no blit list was recovered.

export const DICE_TICK_MS = 1000 / 30;
/** -256 + 8*t reaches 0x300 at t = 128: 128 ticks at 30 Hz. */
export const DICE_TICKS = 128;
const FIRST_COUNTER = -0x100;
const COUNTER_STEP = 8;

/** Frame counts from dice.txt, cross-checked against the shipped PNG widths. */
export const DICE_FRAMES = { random: 6, shadow: 6, spin: 16, shadow2: 4, faces: 6 } as const;
/** Inferred placement in the 800x600 virtual frame (same centre as coin/shuffle). */
export const DICE_CX = 525;
export const DICE_CY = 300;
export const DIE_W = 32;
export const DIE_H = 35;
export const DIE_SHADOW_H = 14;

export type DieSprite = 'shadow' | 'spinA' | 'spinB' | 'sha' | 'decide';

export interface DieOp {
  sprite: DieSprite;
  /** Top-left in virtual-frame pixels. */
  x: number;
  y: number;
  w: number;
  h: number;
  /** Strip frame index; `decide` uses the 1..6 face. */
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
    case 'shadow': return { asset: 'effect/dice_shadow.png', frame: op.frame, sheetW: 48 };
    case 'spinA': return { asset: 'effect/dice_ani_2453.png', frame: op.frame, sheetW: 32 };
    case 'spinB': return { asset: 'effect/dice_ani_5621.png', frame: op.frame, sheetW: 32 };
    case 'sha': return { asset: 'effect/dice_dci_sha.png', frame: 0, sheetW: 41 };
    case 'decide': return { asset: `effect/dice_decide${op.frame}.png`, frame: 0, sheetW: 32 };
  }
}

/**
 * Approximate blits of one tick for a roll of `faces.length` dice.
 * `result` (1..6) is the face each die lands on (the exe reads DAT_00a14f22;
 * here the engine injects the roll). Positions and the strip split are inferred.
 */
export function diceFrame(tick: number, faces: number[], result: number): DieOp[] {
  if (faces.length === 0 || diceCounter(tick) === null) return [];
  const ops: DieOp[] = [];
  // Inferred: the last 16 ticks settle on the decided face; before that the dice spin.
  const settleAt = DICE_TICKS - DICE_FRAMES.spin;
  const face = Math.max(1, Math.min(DICE_FRAMES.faces, result));
  for (let k = 0; k < faces.length; k++) {
    const x = DICE_CX - DIE_W / 2 + k * (DIE_W + 12);
    const y = DICE_CY - DIE_H / 2;
    if (tick < settleAt) {
      ops.push({ sprite: 'shadow', x, y: y + DIE_H, w: DIE_W, h: DIE_SHADOW_H,
                 frame: Math.floor(tick / DICE_TICKS * DICE_FRAMES.shadow) % DICE_FRAMES.shadow, alpha: 1 });
      ops.push({ sprite: k % 2 === 0 ? 'spinA' : 'spinB', x, y, w: DIE_W, h: DIE_H,
                 frame: tick % DICE_FRAMES.spin, alpha: 1 });
    } else {
      ops.push({ sprite: 'sha', x, y: y + DIE_H, w: DIE_W, h: DIE_SHADOW_H, frame: 0, alpha: 1 });
      ops.push({ sprite: 'decide', x, y, w: DIE_W, h: DIE_H, frame: face, alpha: 1 });
    }
  }
  return ops;
}
